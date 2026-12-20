package com.chery.eq7.launcher.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.TurnSignal
import com.chery.eq7.launcher.model.VehicleSnapshot

/**
 * Single source of truth for real-time vehicle telemetry.
 * Strictly zero simulated/mock values. Expires stale readings automatically back to null.
 */
class VehicleDataRepository(
    private val context: Context,
    private val settings: SettingsStore,
    private val listener: (VehicleSnapshot) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val fieldTimes = mutableMapOf<String, Long>()
    private var running = false

    val tripTracker = TripTracker(context)

    var vhalMapping: VhalMappingConfig.Mapping = VhalMappingConfig.load(context)
        private set

    var snapshot = VehicleSnapshot()
        private set

    private val stalenessWatchdog = object : Runnable {
        override fun run() {
            if (!running) return
            expireStaleFields()
            tripTracker.onTelemetryTick(snapshot)
            mainHandler.postDelayed(this, 1000L)
        }
    }

    val carApi = CarApiDataSource(context, vhalMapping) { update ->
        val now = System.currentTimeMillis()
        synchronized(this) {
            update.speedKmh?.let { fieldTimes["speedVhal"] = now }
            update.powerKw?.let { fieldTimes["powerKw"] = now }
            update.pedalPercent?.let { fieldTimes["pedalPct"] = now }
            update.batteryPercent?.let { fieldTimes["batteryPct"] = now }
            update.batteryCapacityKwh?.let { fieldTimes["batteryCap"] = now }
            update.rangeKm?.let { fieldTimes["rangeKm"] = now }
            update.gear?.let { fieldTimes["gear"] = now }
            update.turnSignal?.let { fieldTimes["turn"] = now }
            update.outsideTempC?.let { fieldTimes["temp"] = now }
            update.tireFlKpa?.let { fieldTimes["fl"] = now }
            update.tireFrKpa?.let { fieldTimes["fr"] = now }
            update.tireRlKpa?.let { fieldTimes["rl"] = now }
            update.tireRrKpa?.let { fieldTimes["rr"] = now }
            update.driveModeRaw?.let { fieldTimes["driveRaw"] = now }
            update.regenLevelRaw?.let { fieldTimes["regenRaw"] = now }
            update.batteryTempC?.let { fieldTimes["battTemp"] = now }
            update.hvVoltageV?.let { fieldTimes["hvVolt"] = now }
            update.hvCurrentA?.let { fieldTimes["hvCurr"] = now }
            update.odometerKm?.let { fieldTimes["odo"] = now }
            update.doorsOpenMask?.let { fieldTimes["doors"] = now }
            update.isCharging?.let { fieldTimes["charging"] = now }
            update.chargePowerKw?.let { fieldTimes["chargeKw"] = now }

            val derivedPedal = update.pedalPercent ?: update.powerKw?.let { kw ->
                if (kw <= 0f) 0f else ((kw / settings.maxMotorPowerKw.toFloat()) * 100f).coerceIn(0f, 100f)
            }
            if (derivedPedal != null) fieldTimes["pedalPct"] = now

            val newSpeed = update.speedKmh
                ?: if (snapshot.speedSource == "GPS") snapshot.speedKmh else snapshot.speedKmh
            val newSpeedSrc = if (update.speedKmh != null) "VHAL" else snapshot.speedSource

            snapshot = snapshot.copy(
                vhalConnected = update.vhalConnected,
                rawStatusMessage = update.statusMessage,
                speedKmh = newSpeed,
                speedSource = newSpeedSrc,
                powerKw = update.powerKw ?: snapshot.powerKw,
                pedalPercent = derivedPedal ?: snapshot.pedalPercent,
                batteryPercent = update.batteryPercent ?: snapshot.batteryPercent,
                batteryCapacityKwh = update.batteryCapacityKwh ?: snapshot.batteryCapacityKwh,
                rangeKm = update.rangeKm ?: snapshot.rangeKm,
                gear = update.gear ?: snapshot.gear,
                turnSignal = update.turnSignal ?: snapshot.turnSignal,
                outsideTempC = update.outsideTempC ?: snapshot.outsideTempC,
                tireFlKpa = update.tireFlKpa ?: snapshot.tireFlKpa,
                tireFrKpa = update.tireFrKpa ?: snapshot.tireFrKpa,
                tireRlKpa = update.tireRlKpa ?: snapshot.tireRlKpa,
                tireRrKpa = update.tireRrKpa ?: snapshot.tireRrKpa,
                driveModeRaw = update.driveModeRaw ?: snapshot.driveModeRaw,
                regenLevelRaw = update.regenLevelRaw ?: snapshot.regenLevelRaw,
                batteryTempC = update.batteryTempC ?: snapshot.batteryTempC,
                hvVoltageV = update.hvVoltageV ?: snapshot.hvVoltageV,
                hvCurrentA = update.hvCurrentA ?: snapshot.hvCurrentA,
                odometerKm = update.odometerKm ?: snapshot.odometerKm,
                doorsOpenMask = update.doorsOpenMask ?: snapshot.doorsOpenMask,
                isCharging = update.isCharging ?: snapshot.isCharging,
                chargePowerKw = update.chargePowerKw ?: snapshot.chargePowerKw,
                networkLabel = readNetworkLabel(),
                lastUpdatedMs = now
            )
        }
        publish()
    }

    private val gps = GpsDataSource(context) { gpsSpeed, bearing, lat, lon, locked ->
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (locked) {
                fieldTimes["gps"] = now
                if (gpsSpeed != null) fieldTimes["speedGps"] = now
                if (bearing != null) fieldTimes["bearing"] = now
            }
            val useGpsSpeed = snapshot.speedSource != "VHAL" && gpsSpeed != null
            snapshot = snapshot.copy(
                speedKmh = if (useGpsSpeed) gpsSpeed else snapshot.speedKmh,
                speedSource = if (useGpsSpeed) "GPS" else snapshot.speedSource,
                bearingDeg = bearing ?: snapshot.bearingDeg,
                latitude = lat ?: snapshot.latitude,
                longitude = lon ?: snapshot.longitude,
                gpsLocked = locked,
                networkLabel = readNetworkLabel(),
                lastUpdatedMs = now
            )
        }
        publish()
    }

    fun start() {
        if (running) return
        running = true
        snapshot = snapshot.copy(networkLabel = readNetworkLabel())
        publish()
        carApi.start()
        gps.start()
        mainHandler.post(stalenessWatchdog)
    }

    fun stop() {
        running = false
        mainHandler.removeCallbacks(stalenessWatchdog)
        carApi.stop()
        gps.stop()
    }

    fun refreshPermissions() {
        gps.start()
    }

    fun reloadVhalMapping(): VhalMappingConfig.Mapping {
        vhalMapping = VhalMappingConfig.load(context)
        carApi.reloadMapping(vhalMapping)
        return vhalMapping
    }

    private fun expireStaleFields() {
        val now = System.currentTimeMillis()
        val fastMs = settings.staleTimeoutSec * 1000L
        val slowMs = maxOf(fastMs * 6L, 30_000L)
        val gpsMs = maxOf(fastMs, 10_000L)

        var changed = false
        synchronized(this) {
            fun expired(key: String, maxAgeMs: Long): Boolean {
                val ts = fieldTimes[key] ?: return true
                return (now - ts) > maxAgeMs
            }

            var s = snapshot

            if (s.speedSource == "VHAL" && expired("speedVhal", fastMs)) {
                if (!expired("speedGps", gpsMs)) {
                    s = s.copy(speedSource = "GPS")
                } else {
                    s = s.copy(speedKmh = null, speedSource = "NONE")
                }
                changed = true
            } else if (s.speedSource == "GPS" && expired("speedGps", gpsMs)) {
                s = s.copy(speedKmh = null, speedSource = "NONE")
                changed = true
            }

            if (s.powerKw != null && expired("powerKw", fastMs)) {
                s = s.copy(powerKw = null); changed = true
            }
            if (s.pedalPercent != null && expired("pedalPct", fastMs)) {
                s = s.copy(pedalPercent = null); changed = true
            }
            if (s.turnSignal != TurnSignal.NONE && expired("turn", fastMs)) {
                s = s.copy(turnSignal = TurnSignal.NONE); changed = true
            }
            if (s.gpsLocked && expired("gps", gpsMs)) {
                s = s.copy(gpsLocked = false); changed = true
            }
            if (s.bearingDeg != null && expired("bearing", gpsMs)) {
                s = s.copy(bearingDeg = null); changed = true
            }
            if (s.batteryPercent != null && expired("batteryPct", slowMs)) {
                s = s.copy(batteryPercent = null); changed = true
            }
            if (s.rangeKm != null && expired("rangeKm", slowMs)) {
                s = s.copy(rangeKm = null); changed = true
            }
            if (s.gear != GearState.UNKNOWN && expired("gear", slowMs)) {
                s = s.copy(gear = GearState.UNKNOWN); changed = true
            }
            if (s.outsideTempC != null && expired("temp", slowMs)) {
                s = s.copy(outsideTempC = null); changed = true
            }
            if (s.tireFlKpa != null && expired("fl", slowMs)) {
                s = s.copy(tireFlKpa = null); changed = true
            }
            if (s.tireFrKpa != null && expired("fr", slowMs)) {
                s = s.copy(tireFrKpa = null); changed = true
            }
            if (s.tireRlKpa != null && expired("rl", slowMs)) {
                s = s.copy(tireRlKpa = null); changed = true
            }
            if (s.tireRrKpa != null && expired("rr", slowMs)) {
                s = s.copy(tireRrKpa = null); changed = true
            }
            if (s.batteryTempC != null && expired("battTemp", slowMs)) {
                s = s.copy(batteryTempC = null); changed = true
            }
            if (s.hvVoltageV != null && expired("hvVolt", slowMs)) {
                s = s.copy(hvVoltageV = null); changed = true
            }
            if (s.hvCurrentA != null && expired("hvCurr", slowMs)) {
                s = s.copy(hvCurrentA = null); changed = true
            }
            if (s.odometerKm != null && expired("odo", slowMs)) {
                s = s.copy(odometerKm = null); changed = true
            }
            if (s.doorsOpenMask != null && expired("doors", slowMs)) {
                s = s.copy(doorsOpenMask = null); changed = true
            }
            if (s.isCharging != null && expired("charging", slowMs)) {
                s = s.copy(isCharging = null); changed = true
            }
            if (s.chargePowerKw != null && expired("chargeKw", fastMs)) {
                s = s.copy(chargePowerKw = null); changed = true
            }

            val net = readNetworkLabel()
            if (net != s.networkLabel) {
                s = s.copy(networkLabel = net); changed = true
            }

            if (changed) snapshot = s
        }
        if (changed) publish()
    }

    private fun readNetworkLabel(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return "NO NET"
            val caps = cm.getNetworkCapabilities(active) ?: return "NO NET"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/CELL"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
                else -> "NET"
            }
        } catch (_: Throwable) {
            "NO NET"
        }
    }

    private fun publish() {
        mainHandler.post { listener(snapshot) }
    }
}
