package com.chery.eq7.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.chery.eq7.launcher.model.SavedTripRecord
import com.chery.eq7.launcher.model.TripStats
import com.chery.eq7.launcher.model.VehicleSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/**
 * Accumulates real Trip A & Trip B telemetry strictly from live sensors (zero simulated values).
 * Also maintains a rolling power kW history buffer for PowerHistoryChartView.
 */
class TripTracker(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("chery_eq7_trips", Context.MODE_PRIVATE)
    private val historyFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "chery_eq7_trip_history.json")

    private var tripA = loadSlot("A")
    private var tripB = loadSlot("B")
    private var lastSampleMs: Long = 0L

    private val maxHistorySamples = 90
    private val powerRing = ArrayDeque<Float>(maxHistorySamples)

    fun statsFor(slot: String): TripStats = if (slot == "B") tripB else tripA

    fun powerHistory(): List<Float> = powerRing.toList()

    fun onTelemetryTick(snapshot: VehicleSnapshot) {
        val now = System.currentTimeMillis()
        snapshot.powerKw?.let { kw ->
            if (powerRing.size >= maxHistorySamples) powerRing.removeFirst()
            powerRing.addLast(kw)
        }

        if (lastSampleMs == 0L) {
            lastSampleMs = now
            return
        }
        val dtSec = (now - lastSampleMs) / 1000.0
        lastSampleMs = now
        // Guard against long background pauses or clock jumps
        if (dtSec <= 0.05 || dtSec > 5.0) return

        val spd = snapshot.speedKmh
        val kw = snapshot.powerKw

        if (spd == null && kw == null) return

        tripA = integrate(tripA, spd, kw, dtSec)
        tripB = integrate(tripB, spd, kw, dtSec)

        // Persist lightly whenever real movement or energy occurred
        if ((spd != null && spd >= 0.5f) || (kw != null && abs(kw) >= 0.5f)) {
            saveSlot("A", tripA)
            saveSlot("B", tripB)
        }
    }

    private fun integrate(cur: TripStats, spd: Float?, kw: Float?, dtSec: Double): TripStats {
        val moving = spd != null && spd >= 0.5f
        val distInc = if (moving) spd!! * (dtSec / 3600.0) else 0.0
        val maxSpd = if (spd != null && spd > cur.maxSpeedKmh) spd else cur.maxSpeedKmh
        var consumed = cur.energyConsumedKwh
        var regen = cur.energyRegenKwh
        if (kw != null) {
            val kwh = abs(kw.toDouble()) * (dtSec / 3600.0)
            if (kw >= 0f) consumed += kwh else regen += kwh
        }
        val hasActivity = moving || (kw != null && abs(kw) >= 0.3f)
        return cur.copy(
            distanceKm = cur.distanceKm + distInc,
            elapsedSec = cur.elapsedSec + if (hasActivity) dtSec.toLong().coerceAtLeast(1L) else 0L,
            movingSec = cur.movingSec + if (moving) dtSec.toLong().coerceAtLeast(1L) else 0L,
            maxSpeedKmh = maxSpd,
            energyConsumedKwh = consumed,
            energyRegenKwh = regen
        )
    }

    fun reset(slot: String, archiveIfNonEmpty: Boolean = true) {
        val cur = statsFor(slot)
        if (archiveIfNonEmpty && (cur.distanceKm >= 0.1 || cur.energyConsumedKwh >= 0.05)) {
            archive(slot, cur)
        }
        val fresh = TripStats()
        if (slot == "B") {
            tripB = fresh
            saveSlot("B", fresh)
        } else {
            tripA = fresh
            saveSlot("A", fresh)
        }
    }

    fun archive(slot: String, stats: TripStats = statsFor(slot)) {
        runCatching {
            val arr = if (historyFile.exists()) JSONArray(historyFile.readText()) else JSONArray()
            val obj = JSONObject().apply {
                put("ts", System.currentTimeMillis())
                put("slot", slot)
                put("distanceKm", stats.distanceKm)
                put("elapsedSec", stats.elapsedSec)
                put("maxSpeedKmh", stats.maxSpeedKmh.toDouble())
                put("avgSpeedKmh", stats.avgSpeedKmh?.toDouble() ?: JSONObject.NULL)
                put("consumedKwh", stats.energyConsumedKwh)
                put("regenKwh", stats.energyRegenKwh)
                put("efficiencyKwhPer100", stats.efficiencyKwhPer100Km?.toDouble() ?: JSONObject.NULL)
            }
            arr.put(obj)
            // Keep latest 50 trip records
            val trimmed = JSONArray()
            val start = (arr.length() - 50).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            historyFile.writeText(trimmed.toString(2))
        }
    }

    fun loadHistory(): List<SavedTripRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(historyFile.readText())
            val out = mutableListOf<SavedTripRecord>()
            for (i in arr.length() - 1 downTo 0) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    SavedTripRecord(
                        timestampMs = o.optLong("ts"),
                        slot = o.optString("slot", "A"),
                        distanceKm = o.optDouble("distanceKm", 0.0),
                        elapsedSec = o.optLong("elapsedSec", 0L),
                        maxSpeedKmh = o.optDouble("maxSpeedKmh", 0.0).toFloat(),
                        avgSpeedKmh = if (o.isNull("avgSpeedKmh")) null else o.optDouble("avgSpeedKmh").toFloat(),
                        consumedKwh = o.optDouble("consumedKwh", 0.0),
                        regenKwh = o.optDouble("regenKwh", 0.0),
                        efficiencyKwhPer100 = if (o.isNull("efficiencyKwhPer100")) null else o.optDouble("efficiencyKwhPer100").toFloat()
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun clearHistory() {
        runCatching { if (historyFile.exists()) historyFile.delete() }
    }

    private fun loadSlot(slot: String): TripStats {
        val p = "trip_${slot}_"
        return TripStats(
            distanceKm = prefs.getString("${p}dist", "0.0")?.toDoubleOrNull() ?: 0.0,
            elapsedSec = prefs.getLong("${p}elapsed", 0L),
            movingSec = prefs.getLong("${p}moving", 0L),
            maxSpeedKmh = prefs.getFloat("${p}maxSpd", 0f),
            energyConsumedKwh = prefs.getString("${p}cons", "0.0")?.toDoubleOrNull() ?: 0.0,
            energyRegenKwh = prefs.getString("${p}regen", "0.0")?.toDoubleOrNull() ?: 0.0
        )
    }

    private fun saveSlot(slot: String, s: TripStats) {
        val p = "trip_${slot}_"
        prefs.edit()
            .putString("${p}dist", s.distanceKm.toString())
            .putLong("${p}elapsed", s.elapsedSec)
            .putLong("${p}moving", s.movingSec)
            .putFloat("${p}maxSpd", s.maxSpeedKmh)
            .putString("${p}cons", s.energyConsumedKwh.toString())
            .putString("${p}regen", s.energyRegenKwh.toString())
            .apply()
    }
}
