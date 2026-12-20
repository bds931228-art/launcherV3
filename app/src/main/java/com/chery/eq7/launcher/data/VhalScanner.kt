package com.chery.eq7.launcher.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Inspects real Android Automotive CarPropertyManager properties across all area IDs
 * so proprietary Chery eQ7 vendor IDs can be mapped cleanly via vhal_map.json.
 */
object VhalScanner {
    private val knownNames = mapOf(
        0x11600207 to "PERF_VEHICLE_SPEED",
        0x11600204 to "PERF_ODOMETER",
        0x11400400 to "GEAR_SELECTION",
        0x11400401 to "CURRENT_GEAR",
        0x11400408 to "TURN_SIGNAL_STATE",
        0x11600308 to "RANGE_REMAINING",
        0x11600309 to "EV_BATTERY_LEVEL",
        0x11600106 to "INFO_EV_BATTERY_CAPACITY",
        0x1160030C to "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE",
        0x1120030B to "EV_CHARGE_PORT_CONNECTED",
        0x1120030A to "EV_CHARGE_PORT_OPEN",
        0x11600703 to "ENV_OUTSIDE_TEMPERATURE",
        0x17600309 to "TIRE_PRESSURE",
        0x16200B00 to "DOOR_POS",
        0x16200B02 to "DOOR_LOCK",
        0x15400500 to "HVAC_FAN_SPEED",
        0x15600503 to "HVAC_TEMPERATURE_SET",
        0x11200407 to "PARKING_BRAKE_ON",
        0x11400409 to "IGNITION_STATE"
    )

    fun scanAllProperties(carApi: CarApiDataSource): String {
        val pm = carApi.propertyManager
            ?: return "CarPropertyManager not connected.\nRun this on the Chery eQ7 head unit with android.car service active."

        val sb = StringBuilder()
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("=== Chery eQ7 Real VHAL Property Dump ($ts) ===")
        return try {
            val configs = pm.javaClass.getMethod("getPropertyList").invoke(pm) as? List<*>
            if (configs.isNullOrEmpty()) {
                sb.appendLine("No properties returned by getPropertyList().")
                return sb.toString()
            }
            val getProp = runCatching {
                pm.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            }.getOrNull()

            val vendorCount = configs.count { cfg ->
                val id = runCatching { cfg?.javaClass?.getMethod("getPropertyId")?.invoke(cfg) as Int }.getOrNull() ?: 0
                (id ushr 28) == 0x2
            }
            sb.appendLine("Total properties exposed: ${configs.size} (Vendor: $vendorCount)")
            sb.appendLine("--------------------------------------------")

            for (cfg in configs) {
                if (cfg == null) continue
                val id = runCatching { cfg.javaClass.getMethod("getPropertyId").invoke(cfg) as Int }.getOrNull() ?: continue
                val access = runCatching { cfg.javaClass.getMethod("getAccess").invoke(cfg) }.getOrNull()
                val areas = runCatching {
                    cfg.javaClass.getMethod("getAreaIds").invoke(cfg) as? IntArray
                }.getOrNull() ?: intArrayOf(0)
                val safeAreas = if (areas.isEmpty()) intArrayOf(0) else areas
                val vals = safeAreas.joinToString(", ") { area ->
                    val rawVal = runCatching {
                        val cpv = getProp?.invoke(pm, id, area)
                        cpv?.javaClass?.getMethod("getValue")?.invoke(cpv)
                    }.getOrNull()
                    "a$area=${rawVal ?: "N/A"}"
                }
                val hex = "0x" + id.toUInt().toString(16).uppercase(Locale.US)
                val tag = knownNames[id] ?: if ((id ushr 28) == 0x2) "VENDOR" else "STD"
                sb.appendLine("$hex [$tag] | access=$access | $vals")
            }
            sb.toString()
        } catch (t: Throwable) {
            sb.appendLine("Scan failed: ${t.javaClass.simpleName}: ${t.message}")
            sb.toString()
        }
    }

    fun exportToFile(context: Context, content: String): String {
        return try {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val file = File(dir, "chery_eq7_vhal_dump.txt")
            file.writeText(content)
            file.absolutePath
        } catch (t: Throwable) {
            "Export error: ${t.message}"
        }
    }
}
