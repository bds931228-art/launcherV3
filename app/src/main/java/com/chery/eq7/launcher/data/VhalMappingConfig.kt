package com.chery.eq7.launcher.data

import android.content.Context
import com.chery.eq7.launcher.model.VhalFieldRule
import org.json.JSONObject
import java.io.File

/**
 * Loads/saves customizable VHAL property mappings from vhal_map.json.
 * Allows mapping proprietary Chery eQ7 vendor IDs discovered by VhalScanner
 * without recompiling the APK.
 */
object VhalMappingConfig {
    const val FILE_NAME = "vhal_map.json"

    data class Mapping(
        val speedKmh: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.PERF_VEHICLE_SPEED, 0, 3.6f, 0f, false),
        val powerKw: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.EV_BATTERY_INSTANTANEOUS_CHARGE_RATE, 0, 0.000001f, 0f, true),
        val batteryLevel: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.EV_BATTERY_LEVEL, 0, 1f, 0f, false),
        val batteryCapacityWh: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.INFO_EV_BATTERY_CAPACITY, 0, 1f, 0f, false),
        val rangeKm: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.RANGE_REMAINING, 0, 0.001f, 0f, false),
        val gear: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.GEAR_SELECTION, 0, 1f, 0f, false),
        val turnSignal: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.TURN_SIGNAL_STATE, 0, 1f, 0f, false),
        val outsideTempC: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.ENV_OUTSIDE_TEMPERATURE, 0, 1f, 0f, false),
        val tirePressure: VhalFieldRule = VhalFieldRule(true, CarApiDataSource.TIRE_PRESSURE, 0, 1f, 0f, false),
        // Optional vendor properties (disabled / null until discovered on real car)
        val pedalPercent: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val driveMode: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val regenLevel: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val batteryTempC: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val hvVoltageV: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val hvCurrentA: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val odometerKm: VhalFieldRule = VhalFieldRule(true, 0x11600204, 0, 1f, 0f, false),
        val doorsOpenMask: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val isCharging: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false),
        val chargePowerKw: VhalFieldRule = VhalFieldRule(false, null, 0, 1f, 0f, false)
    )

    fun mapFile(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, FILE_NAME)
    }

    fun load(context: Context): Mapping {
        val file = mapFile(context)
        if (!file.exists()) return Mapping()
        return runCatching {
            val root = JSONObject(file.readText())
            val d = Mapping()
            Mapping(
                speedKmh = parseRule(root, "speedKmh", d.speedKmh),
                powerKw = parseRule(root, "powerKw", d.powerKw),
                batteryLevel = parseRule(root, "batteryLevel", d.batteryLevel),
                batteryCapacityWh = parseRule(root, "batteryCapacityWh", d.batteryCapacityWh),
                rangeKm = parseRule(root, "rangeKm", d.rangeKm),
                gear = parseRule(root, "gear", d.gear),
                turnSignal = parseRule(root, "turnSignal", d.turnSignal),
                outsideTempC = parseRule(root, "outsideTempC", d.outsideTempC),
                tirePressure = parseRule(root, "tirePressure", d.tirePressure),
                pedalPercent = parseRule(root, "pedalPercent", d.pedalPercent),
                driveMode = parseRule(root, "driveMode", d.driveMode),
                regenLevel = parseRule(root, "regenLevel", d.regenLevel),
                batteryTempC = parseRule(root, "batteryTempC", d.batteryTempC),
                hvVoltageV = parseRule(root, "hvVoltageV", d.hvVoltageV),
                hvCurrentA = parseRule(root, "hvCurrentA", d.hvCurrentA),
                odometerKm = parseRule(root, "odometerKm", d.odometerKm),
                doorsOpenMask = parseRule(root, "doorsOpenMask", d.doorsOpenMask),
                isCharging = parseRule(root, "isCharging", d.isCharging),
                chargePowerKw = parseRule(root, "chargePowerKw", d.chargePowerKw)
            )
        }.getOrDefault(Mapping())
    }

    fun exportTemplate(context: Context, mapping: Mapping = Mapping()): Result<String> {
        return runCatching {
            val root = JSONObject()
            root.put("_comment", "Chery eQ7 VHAL property override map. Use hex ('0x11600207') or int propertyId. Set enabled=true once confirmed via VhalScanner.")
            root.put("speedKmh", ruleToJson(mapping.speedKmh))
            root.put("powerKw", ruleToJson(mapping.powerKw))
            root.put("batteryLevel", ruleToJson(mapping.batteryLevel))
            root.put("batteryCapacityWh", ruleToJson(mapping.batteryCapacityWh))
            root.put("rangeKm", ruleToJson(mapping.rangeKm))
            root.put("gear", ruleToJson(mapping.gear))
            root.put("turnSignal", ruleToJson(mapping.turnSignal))
            root.put("outsideTempC", ruleToJson(mapping.outsideTempC))
            root.put("tirePressure", ruleToJson(mapping.tirePressure))
            root.put("pedalPercent", ruleToJson(mapping.pedalPercent))
            root.put("driveMode", ruleToJson(mapping.driveMode))
            root.put("regenLevel", ruleToJson(mapping.regenLevel))
            root.put("batteryTempC", ruleToJson(mapping.batteryTempC))
            root.put("hvVoltageV", ruleToJson(mapping.hvVoltageV))
            root.put("hvCurrentA", ruleToJson(mapping.hvCurrentA))
            root.put("odometerKm", ruleToJson(mapping.odometerKm))
            root.put("doorsOpenMask", ruleToJson(mapping.doorsOpenMask))
            root.put("isCharging", ruleToJson(mapping.isCharging))
            root.put("chargePowerKw", ruleToJson(mapping.chargePowerKw))
            val file = mapFile(context)
            file.writeText(root.toString(2))
            file.absolutePath
        }
    }

    fun activeVendorCount(m: Mapping): Int = listOf(
        m.pedalPercent, m.driveMode, m.regenLevel, m.batteryTempC,
        m.hvVoltageV, m.hvCurrentA, m.doorsOpenMask, m.isCharging, m.chargePowerKw
    ).count { it.enabled && it.propertyId != null }

    private fun parseRule(root: JSONObject, key: String, fallback: VhalFieldRule): VhalFieldRule {
        val obj = root.optJSONObject(key) ?: return fallback
        val id = parsePropertyId(obj, "propertyId", fallback.propertyId)
        return VhalFieldRule(
            enabled = obj.optBoolean("enabled", fallback.enabled),
            propertyId = id,
            areaId = obj.optInt("areaId", fallback.areaId),
            scale = obj.optDouble("scale", fallback.scale.toDouble()).toFloat(),
            offset = obj.optDouble("offset", fallback.offset.toDouble()).toFloat(),
            invertSign = obj.optBoolean("invertSign", fallback.invertSign)
        )
    }

    private fun parsePropertyId(obj: JSONObject, key: String, fallback: Int?): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key) ?: return fallback
        return when (raw) {
            is Number -> raw.toInt()
            is String -> {
                val s = raw.trim()
                if (s.startsWith("0x", ignoreCase = true)) {
                    runCatching { java.lang.Long.parseLong(s.substring(2), 16).toInt() }.getOrDefault(fallback)
                } else {
                    s.toIntOrNull() ?: fallback
                }
            }
            else -> fallback
        }
    }

    private fun ruleToJson(r: VhalFieldRule): JSONObject {
        val obj = JSONObject()
        obj.put("enabled", r.enabled)
        obj.put("propertyId", r.propertyId?.let { "0x" + it.toUInt().toString(16).uppercase() } ?: JSONObject.NULL)
        obj.put("areaId", r.areaId)
        obj.put("scale", r.scale.toDouble())
        obj.put("offset", r.offset.toDouble())
        obj.put("invertSign", r.invertSign)
        return obj
    }
}
