package com.chery.eq7.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.TurnSignal
import com.chery.eq7.launcher.model.VhalFieldRule
import com.chery.eq7.launcher.util.CrashLogger
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.math.abs

/**
 * Event-driven reflection wrapper around Android 9 (API 28) android.car.Car / CarPropertyManager.
 * Reads values directly from onChangeEvent callbacks to minimize IPC overhead, supports custom
 * vendor property mapping via vhal_map.json, and emits strictly real non-mock data.
 */
class CarApiDataSource(
    private val context: Context,
    @Volatile var mapping: VhalMappingConfig.Mapping,
    private val onUpdate: (CarSnapshotUpdate) -> Unit
) {
    data class CarSnapshotUpdate(
        val vhalConnected: Boolean,
        val statusMessage: String,
        val speedKmh: Float? = null,
        val powerKw: Float? = null,
        val pedalPercent: Float? = null,
        val batteryPercent: Float? = null,
        val batteryCapacityKwh: Float? = null,
        val rangeKm: Float? = null,
        val gear: GearState? = null,
        val turnSignal: TurnSignal? = null,
        val outsideTempC: Float? = null,
        val tireFlKpa: Float? = null,
        val tireFrKpa: Float? = null,
        val tireRlKpa: Float? = null,
        val tireRrKpa: Float? = null,
        val driveModeRaw: String? = null,
        val regenLevelRaw: String? = null,
        val batteryTempC: Float? = null,
        val hvVoltageV: Float? = null,
        val hvCurrentA: Float? = null,
        val odometerKm: Float? = null,
        val doorsOpenMask: Int? = null,
        val isCharging: Boolean? = null,
        val chargePowerKw: Float? = null
    )

    companion object {
        private const val TAG = "CheryEQ7CarAPI"

        // Standard AOSP VehiclePropertyIds (Android 9 / API 28 VHAL 2.0)
        const val PERF_VEHICLE_SPEED = 0x11600207
        const val PERF_ODOMETER = 0x11600204
        const val GEAR_SELECTION = 0x11400400
        const val CURRENT_GEAR = 0x11400401
        const val TURN_SIGNAL_STATE = 0x11400408
        const val RANGE_REMAINING = 0x11600308
        const val EV_BATTERY_LEVEL = 0x11600309
        const val INFO_EV_BATTERY_CAPACITY = 0x11600106
        const val EV_BATTERY_INSTANTANEOUS_CHARGE_RATE = 0x1160030C
        const val ENV_OUTSIDE_TEMPERATURE = 0x11600703
        const val TIRE_PRESSURE = 0x17600309

        // VehicleAreaWheel bitmasks
        const val WHEEL_LEFT_FRONT = 0x01
        const val WHEEL_RIGHT_FRONT = 0x02
        const val WHEEL_LEFT_REAR = 0x04
        const val WHEEL_RIGHT_REAR = 0x08

        // VehicleGear bitmasks
        const val GEAR_NEUTRAL = 0x0001
        const val GEAR_REVERSE = 0x0002
        const val GEAR_PARK = 0x0004
        const val GEAR_DRIVE = 0x0008

        // VehicleTurnSignal
        const val TURN_NONE = 0x00
        const val TURN_RIGHT = 0x01
        const val TURN_LEFT = 0x02
    }

    private var carInstance: Any? = null
    var propertyManager: Any? = null
        private set

    private var getPropertyMethod: Method? = null
    private var unregisterMethod: Method? = null
    private var listenerProxy: Any? = null
    private var listenerRegistered = false

    @Volatile
    private var batteryCapacityWh: Float? = null
    private var pollThread: HandlerThread? = null
    private var pollHandler: Handler? = null
    private var started = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            try {
                val car = carInstance ?: return
                val getCarManager = car.javaClass.getMethod("getCarManager", String::class.java)
                val pm = getCarManager.invoke(car, "property")
                propertyManager = pm
                if (pm == null) {
                    emitStatus(false, "CarPropertyManager unavailable")
                    return
                }
                cachePropertyMethods(pm)
                listenerRegistered = registerDynamicListener(pm)
                startPolling()
                val msg = if (listenerRegistered) {
                    "VHAL Connected (Event-driven)"
                } else {
                    "VHAL Connected (Polling fallback)"
                }
                CrashLogger.appendMessage(context, TAG, msg)
                emitStatus(true, msg)
            } catch (t: Throwable) {
                Log.w(TAG, "Car service setup failed", t)
                CrashLogger.appendMessage(context, TAG, "Setup failed: ${t.message}")
                emitStatus(false, "VHAL error: ${t.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            propertyManager = null
            listenerRegistered = false
            stopPolling()
            emitStatus(false, "Car VHAL disconnected")
        }
    }

    fun start() {
        if (started) return
        started = true
        try {
            val carClass = Class.forName("android.car.Car")
            val createCar = carClass.getMethod(
                "createCar",
                Context::class.java,
                ServiceConnection::class.java
            )
            carInstance = createCar.invoke(null, context, serviceConnection)
            val connectMethod = carClass.getMethod("connect")
            connectMethod.invoke(carInstance)
        } catch (_: ClassNotFoundException) {
            emitStatus(false, "android.car service not present on this device")
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to bind android.car", t)
            CrashLogger.appendMessage(context, TAG, "Bind unavailable: ${t.javaClass.simpleName}: ${t.message}")
            emitStatus(false, "Car bind unavailable: ${t.javaClass.simpleName}")
        }
    }

    fun stop() {
        started = false
        stopPolling()
        try {
            val pm = propertyManager
            val proxy = listenerProxy
            if (pm != null && proxy != null) {
                runCatching { unregisterMethod?.invoke(pm, proxy) }
            }
            listenerProxy = null
            listenerRegistered = false
            carInstance?.javaClass?.getMethod("disconnect")?.invoke(carInstance)
        } catch (_: Throwable) {
        }
        carInstance = null
        propertyManager = null
    }

    fun reloadMapping(newMapping: VhalMappingConfig.Mapping) {
        mapping = newMapping
        batteryCapacityWh = null
        val pm = propertyManager ?: return
        val oldProxy = listenerProxy
        if (oldProxy != null) {
            runCatching { unregisterMethod?.invoke(pm, oldProxy) }
            listenerProxy = null
        }
        listenerRegistered = registerDynamicListener(pm)
        pollOnce()
    }

    private fun cachePropertyMethods(pm: Any) {
        getPropertyMethod = runCatching {
            pm.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        }.getOrNull()
        unregisterMethod = pm.javaClass.methods.firstOrNull {
            it.name == "unregisterListener" && it.parameterTypes.size == 1
        }
    }

    private fun trackedPropertyIds(): List<Int> {
        val m = mapping
        val set = linkedSetOf<Int>()
        fun add(r: VhalFieldRule) {
            if (r.enabled && r.propertyId != null) set.add(r.propertyId)
        }
        add(m.speedKmh)
        add(m.powerKw)
        add(m.batteryLevel)
        add(m.batteryCapacityWh)
        add(m.rangeKm)
        add(m.gear)
        if (m.gear.enabled) set.add(CURRENT_GEAR)
        add(m.turnSignal)
        add(m.outsideTempC)
        add(m.tirePressure)
        add(m.pedalPercent)
        add(m.driveMode)
        add(m.regenLevel)
        add(m.batteryTempC)
        add(m.hvVoltageV)
        add(m.hvCurrentA)
        add(m.odometerKm)
        add(m.doorsOpenMask)
        add(m.isCharging)
        add(m.chargePowerKw)
        return set.toList()
    }

    private fun registerDynamicListener(pm: Any): Boolean {
        val ids = trackedPropertyIds()
        return try {
            val listenerClass =
                Class.forName("android.car.hardware.property.CarPropertyManager\$CarPropertyEventListener")
            val proxy = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass)
            ) { _, method, args ->
                if (method.name == "onChangeEvent" && !args.isNullOrEmpty()) {
                    val cpv = args[0]
                    if (cpv != null) {
                        handleSinglePropertyEvent(cpv)
                    }
                }
                null
            }
            val reg = pm.javaClass.getMethod(
                "registerListener",
                listenerClass,
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType
            )
            var count = 0
            for (id in ids) {
                val ok = runCatching { reg.invoke(pm, proxy, id, 0f) }.isSuccess
                if (ok) count++
            }
            listenerProxy = proxy
            count > 0
        } catch (t: Throwable) {
            Log.i(TAG, "Event listener fallback to polling: ${t.message}")
            false
        }
    }

    private fun handleSinglePropertyEvent(cpv: Any) {
        val propId = runCatching { cpv.javaClass.getMethod("getPropertyId").invoke(cpv) as Int }.getOrNull() ?: return
        val areaId = runCatching { cpv.javaClass.getMethod("getAreaId").invoke(cpv) as Int }.getOrDefault(0)
        val raw = runCatching { cpv.javaClass.getMethod("getValue").invoke(cpv) }.getOrNull() ?: return
        val m = mapping

        var speed: Float? = null
        var power: Float? = null
        var pedal: Float? = null
        var battPct: Float? = null
        var battCapKwh: Float? = null
        var range: Float? = null
        var gear: GearState? = null
        var turn: TurnSignal? = null
        var tempC: Float? = null
        var fl: Float? = null
        var fr: Float? = null
        var rl: Float? = null
        var rr: Float? = null
        var driveRaw: String? = null
        var regenRaw: String? = null
        var battTemp: Float? = null
        var hvVolt: Float? = null
        var hvCurr: Float? = null
        var odo: Float? = null
        var doors: Int? = null
        var charging: Boolean? = null
        var chargeKw: Float? = null

        if (matches(m.speedKmh, propId)) {
            speed = applyNumericRule(raw, m.speedKmh)?.let { abs(it) }
        }
        if (matches(m.powerKw, propId)) {
            power = applyNumericRule(raw, m.powerKw)
        }
        if (matches(m.batteryCapacityWh, propId)) {
            batteryCapacityWh = applyNumericRule(raw, m.batteryCapacityWh)
            battCapKwh = batteryCapacityWh?.let { if (it > 500f) it / 1000f else it }
        }
        if (matches(m.batteryLevel, propId)) {
            battPct = parseBatteryPercent(raw, m.batteryLevel)
        }
        if (matches(m.rangeKm, propId)) {
            range = parseRangeKm(raw, m.rangeKm)
        }
        if (matches(m.gear, propId) || (m.gear.enabled && propId == CURRENT_GEAR)) {
            gear = parseGear(raw)
        }
        if (matches(m.turnSignal, propId)) {
            turn = parseTurn(raw)
        }
        if (matches(m.outsideTempC, propId)) {
            tempC = applyNumericRule(raw, m.outsideTempC)
        }
        if (matches(m.tirePressure, propId)) {
            val kpa = applyNumericRule(raw, m.tirePressure)
            when (areaId) {
                WHEEL_LEFT_FRONT -> fl = kpa
                WHEEL_RIGHT_FRONT -> fr = kpa
                WHEEL_LEFT_REAR -> rl = kpa
                WHEEL_RIGHT_REAR -> rr = kpa
            }
        }
        if (matches(m.pedalPercent, propId)) {
            pedal = applyNumericRule(raw, m.pedalPercent)?.coerceIn(0f, 100f)
        }
        if (matches(m.driveMode, propId)) {
            driveRaw = raw.toString()
        }
        if (matches(m.regenLevel, propId)) {
            regenRaw = raw.toString()
        }
        if (matches(m.batteryTempC, propId)) {
            battTemp = applyNumericRule(raw, m.batteryTempC)
        }
        if (matches(m.hvVoltageV, propId)) {
            hvVolt = applyNumericRule(raw, m.hvVoltageV)
        }
        if (matches(m.hvCurrentA, propId)) {
            hvCurr = applyNumericRule(raw, m.hvCurrentA)
        }
        if (matches(m.odometerKm, propId)) {
            odo = applyNumericRule(raw, m.odometerKm)
        }
        if (matches(m.doorsOpenMask, propId)) {
            doors = asInt(raw)
        }
        if (matches(m.isCharging, propId)) {
            charging = asBool(raw)
        }
        if (matches(m.chargePowerKw, propId)) {
            chargeKw = applyNumericRule(raw, m.chargePowerKw)
        }

        if (speed == null && power == null && pedal == null && battPct == null && battCapKwh == null &&
            range == null && gear == null && turn == null && tempC == null &&
            fl == null && fr == null && rl == null && rr == null &&
            driveRaw == null && regenRaw == null && battTemp == null &&
            hvVolt == null && hvCurr == null && odo == null && doors == null &&
            charging == null && chargeKw == null
        ) return

        onUpdate(
            CarSnapshotUpdate(
                vhalConnected = true,
                statusMessage = if (listenerRegistered) "VHAL Live (Event)" else "VHAL Live (Poll)",
                speedKmh = speed,
                powerKw = power,
                pedalPercent = pedal,
                batteryPercent = battPct,
                batteryCapacityKwh = battCapKwh,
                rangeKm = range,
                gear = gear,
                turnSignal = turn,
                outsideTempC = tempC,
                tireFlKpa = fl,
                tireFrKpa = fr,
                tireRlKpa = rl,
                tireRrKpa = rr,
                driveModeRaw = driveRaw,
                regenLevelRaw = regenRaw,
                batteryTempC = battTemp,
                hvVoltageV = hvVolt,
                hvCurrentA = hvCurr,
                odometerKm = odo,
                doorsOpenMask = doors,
                isCharging = charging,
                chargePowerKw = chargeKw
            )
        )
    }

    private fun startPolling() {
        if (pollThread != null) return
        pollThread = HandlerThread("chery-vhal-poll").also { it.start() }
        pollHandler = Handler(pollThread!!.looper)
        val runnable = object : Runnable {
            override fun run() {
                if (!started) return
                pollOnce()
                // Light heartbeat when event-driven listener is active; faster fallback when not
                val interval = if (listenerRegistered) 1000L else 250L
                pollHandler?.postDelayed(this, interval)
            }
        }
        pollHandler?.post(runnable)
    }

    private fun stopPolling() {
        pollHandler?.removeCallbacksAndMessages(null)
        pollHandler = null
        pollThread?.quitSafely()
        pollThread = null
    }

    private fun readPropertyRaw(propId: Int, areaId: Int = 0): Any? {
        val pm = propertyManager ?: return null
        val getter = getPropertyMethod ?: return null
        return try {
            val cpv = getter.invoke(pm, propId, areaId) ?: return null
            val getValue = cpv.javaClass.getMethod("getValue")
            getValue.invoke(cpv)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readRuleRaw(rule: VhalFieldRule, areaOverride: Int? = null): Any? {
        if (!rule.enabled || rule.propertyId == null) return null
        return readPropertyRaw(rule.propertyId, areaOverride ?: rule.areaId)
    }

    private fun matches(rule: VhalFieldRule, propId: Int): Boolean =
        rule.enabled && rule.propertyId != null && rule.propertyId == propId

    private fun applyNumericRule(raw: Any?, rule: VhalFieldRule): Float? {
        val v = asFloat(raw) ?: return null
        var res = v * rule.scale + rule.offset
        if (rule.invertSign) res = -res
        return if (res.isNaN() || res.isInfinite()) null else res
    }

    private fun parseBatteryPercent(raw: Any?, rule: VhalFieldRule): Float? {
        val v = applyNumericRule(raw, rule) ?: return null
        val cap = batteryCapacityWh
        return when {
            cap != null && cap > 100f && v > 100f -> ((v / cap) * 100f).coerceIn(0f, 100f)
            cap != null && cap > 100f && rule.scale == 1f && v <= cap && v >= 0f && cap > 5000f && v > 100f ->
                ((v / cap) * 100f).coerceIn(0f, 100f)
            v in 0f..100f -> v
            else -> null
        }
    }

    private fun parseRangeKm(raw: Any?, rule: VhalFieldRule): Float? {
        val rawFloat = asFloat(raw) ?: return null
        return if (rule.scale == 0.001f) {
            if (rawFloat > 1500f) rawFloat / 1000f else rawFloat
        } else {
            applyNumericRule(raw, rule)
        }
    }

    private fun parseGear(raw: Any?): GearState? = when (asInt(raw)) {
        GEAR_PARK -> GearState.P
        GEAR_REVERSE -> GearState.R
        GEAR_NEUTRAL -> GearState.N
        GEAR_DRIVE -> GearState.D
        else -> null
    }

    private fun parseTurn(raw: Any?): TurnSignal? = when (asInt(raw)) {
        TURN_LEFT -> TurnSignal.LEFT
        TURN_RIGHT -> TurnSignal.RIGHT
        TURN_NONE -> TurnSignal.NONE
        else -> null
    }

    private fun asFloat(raw: Any?): Float? = when (raw) {
        is Float -> if (raw.isNaN() || raw.isInfinite()) null else raw
        is Double -> if (raw.isNaN() || raw.isInfinite()) null else raw.toFloat()
        is Int -> raw.toFloat()
        is Long -> raw.toFloat()
        is Short -> raw.toFloat()
        else -> null
    }

    private fun asInt(raw: Any?): Int? = when (raw) {
        is Int -> raw
        is Long -> raw.toInt()
        is Short -> raw.toInt()
        is Float -> raw.toInt()
        is Boolean -> if (raw) 1 else 0
        else -> null
    }

    private fun asBool(raw: Any?): Boolean? = when (raw) {
        is Boolean -> raw
        is Int -> raw != 0
        is Long -> raw != 0L
        is Float -> raw != 0f
        else -> null
    }

    private fun pollOnce() {
        if (propertyManager == null) return
        val m = mapping

        if (batteryCapacityWh == null) {
            batteryCapacityWh = applyNumericRule(readRuleRaw(m.batteryCapacityWh), m.batteryCapacityWh)
        }
        val battCapKwh = batteryCapacityWh?.let { if (it > 500f) it / 1000f else it }

        val speedKmh = applyNumericRule(readRuleRaw(m.speedKmh), m.speedKmh)?.let { abs(it) }
        val powerKw = applyNumericRule(readRuleRaw(m.powerKw), m.powerKw)
        val pedalPct = applyNumericRule(readRuleRaw(m.pedalPercent), m.pedalPercent)?.coerceIn(0f, 100f)
        val batteryPct = parseBatteryPercent(readRuleRaw(m.batteryLevel), m.batteryLevel)
        val rangeKm = parseRangeKm(readRuleRaw(m.rangeKm), m.rangeKm)

        val gearRaw = readRuleRaw(m.gear) ?: if (m.gear.enabled) readPropertyRaw(CURRENT_GEAR) else null
        val gear = parseGear(gearRaw)
        val turn = parseTurn(readRuleRaw(m.turnSignal))
        val tempC = applyNumericRule(readRuleRaw(m.outsideTempC), m.outsideTempC)

        val fl = applyNumericRule(readRuleRaw(m.tirePressure, WHEEL_LEFT_FRONT), m.tirePressure)
        val fr = applyNumericRule(readRuleRaw(m.tirePressure, WHEEL_RIGHT_FRONT), m.tirePressure)
        val rl = applyNumericRule(readRuleRaw(m.tirePressure, WHEEL_LEFT_REAR), m.tirePressure)
        val rr = applyNumericRule(readRuleRaw(m.tirePressure, WHEEL_RIGHT_REAR), m.tirePressure)

        val driveRaw = readRuleRaw(m.driveMode)?.toString()
        val regenRaw = readRuleRaw(m.regenLevel)?.toString()
        val battTemp = applyNumericRule(readRuleRaw(m.batteryTempC), m.batteryTempC)
        val hvVolt = applyNumericRule(readRuleRaw(m.hvVoltageV), m.hvVoltageV)
        val hvCurr = applyNumericRule(readRuleRaw(m.hvCurrentA), m.hvCurrentA)
        val odo = applyNumericRule(readRuleRaw(m.odometerKm), m.odometerKm)
        val doors = asInt(readRuleRaw(m.doorsOpenMask))
        val charging = asBool(readRuleRaw(m.isCharging))
        val chargeKw = applyNumericRule(readRuleRaw(m.chargePowerKw), m.chargePowerKw)

        onUpdate(
            CarSnapshotUpdate(
                vhalConnected = true,
                statusMessage = if (listenerRegistered) "VHAL Live (Event)" else "VHAL Live (Poll)",
                speedKmh = speedKmh,
                powerKw = powerKw,
                pedalPercent = pedalPct,
                batteryPercent = batteryPct,
                batteryCapacityKwh = battCapKwh,
                rangeKm = rangeKm,
                gear = gear,
                turnSignal = turn,
                outsideTempC = tempC,
                tireFlKpa = fl,
                tireFrKpa = fr,
                tireRlKpa = rl,
                tireRrKpa = rr,
                driveModeRaw = driveRaw,
                regenLevelRaw = regenRaw,
                batteryTempC = battTemp,
                hvVoltageV = hvVolt,
                hvCurrentA = hvCurr,
                odometerKm = odo,
                doorsOpenMask = doors,
                isCharging = charging,
                chargePowerKw = chargeKw
            )
        )
    }

    private fun emitStatus(connected: Boolean, msg: String) {
        onUpdate(CarSnapshotUpdate(vhalConnected = connected, statusMessage = msg))
    }
}
