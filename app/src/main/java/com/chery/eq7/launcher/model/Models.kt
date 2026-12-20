package com.chery.eq7.launcher.model

import android.graphics.Bitmap
import android.graphics.drawable.Drawable

enum class Language { AR, EN }

enum class GaugeStyle { DIGITAL, NUMERIC }

enum class AppTheme { NIGHT, DAY }

enum class ThemeScheduleMode { MANUAL, TIME, GPS_SUN }

enum class DriveMode { ECO, NORMAL, SPORT, ONE_PEDAL }

enum class LeftWidget { PEDAL, CHARGE, CLOCK, COMPASS }

enum class TpmsUnit(val suffix: String) {
    KPA("kPa"),
    BAR("bar"),
    PSI("psi")
}

enum class UiScale(
    val textScale: Float,
    val iconScale: Float,
    val padScale: Float,
    val barHeightScale: Float,
    val gaugeTextScale: Float
) {
    NORMAL(1.00f, 1.00f, 1.00f, 1.00f, 1.00f),
    LARGE(1.14f, 1.12f, 1.06f, 1.08f, 1.10f),
    XLARGE(1.28f, 1.24f, 1.12f, 1.16f, 1.18f),
    LARGEST(1.42f, 1.36f, 1.18f, 1.24f, 1.26f)
}

enum class CenterTab {
    NAV, CAM, TRIP, TPMS, ALERTS, MUSIC, PHOTOS, SLEEP, SETTINGS
}

enum class TurnSignal { NONE, LEFT, RIGHT }

enum class GearState { P, R, N, D, UNKNOWN }

/**
 * Strictly nullable real telemetry snapshot.
 * null means NO REAL SENSOR DATA has been received (or data expired after timeout).
 * Zero simulated or mock values anywhere.
 */
data class VehicleSnapshot(
    val speedKmh: Float? = null,
    val speedSource: String = "NONE",
    val powerKw: Float? = null,          // positive = discharge (pedal), negative = regen/charge
    val pedalPercent: Float? = null,     // 0..100 from vendor VHAL or derived from real kW
    val batteryPercent: Float? = null,   // 0..100
    val batteryCapacityKwh: Float? = null, // from VHAL INFO_EV_BATTERY_CAPACITY (Wh->kWh)
    val rangeKm: Float? = null,
    val gear: GearState = GearState.UNKNOWN,
    val turnSignal: TurnSignal = TurnSignal.NONE,
    val outsideTempC: Float? = null,
    val bearingDeg: Float? = null,       // real GPS bearing (0..360)
    val latitude: Double? = null,        // real GPS lat (for sunrise/sunset theme schedule)
    val longitude: Double? = null,       // real GPS lon
    val tireFlKpa: Float? = null,
    val tireFrKpa: Float? = null,
    val tireRlKpa: Float? = null,
    val tireRrKpa: Float? = null,
    // Optional vendor / mapped VHAL fields (only populated if configured or exposed)
    val driveModeRaw: String? = null,
    val regenLevelRaw: String? = null,
    val batteryTempC: Float? = null,
    val hvVoltageV: Float? = null,
    val hvCurrentA: Float? = null,
    val odometerKm: Float? = null,
    val doorsOpenMask: Int? = null,
    val isCharging: Boolean? = null,
    val chargePowerKw: Float? = null,
    val vhalConnected: Boolean = false,
    val gpsLocked: Boolean = false,
    val networkLabel: String = "NO NET",
    val lastUpdatedMs: Long = 0L,
    val rawStatusMessage: String = "Waiting for vehicle service"
)

data class NavAppOption(
    val label: String,
    val packageName: String,
    val isKnownNav: Boolean,
    val icon: Drawable? = null
)

data class TripStats(
    val distanceKm: Double = 0.0,
    val elapsedSec: Long = 0L,
    val movingSec: Long = 0L,
    val maxSpeedKmh: Float = 0f,
    val energyConsumedKwh: Double = 0.0,
    val energyRegenKwh: Double = 0.0
) {
    val avgSpeedKmh: Float?
        get() = if (movingSec >= 5L && distanceKm > 0.01) {
            (distanceKm / (movingSec / 3600.0)).toFloat()
        } else null

    val efficiencyKwhPer100Km: Float?
        get() = if (distanceKm >= 0.05 && (energyConsumedKwh > 0.0 || energyRegenKwh > 0.0)) {
            (((energyConsumedKwh - energyRegenKwh) / distanceKm) * 100.0).toFloat()
        } else null
}

data class SavedTripRecord(
    val timestampMs: Long,
    val slot: String,
    val distanceKm: Double,
    val elapsedSec: Long,
    val maxSpeedKmh: Float,
    val avgSpeedKmh: Float?,
    val consumedKwh: Double,
    val regenKwh: Double,
    val efficiencyKwhPer100: Float?
)

data class MediaTrackInfo(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val appLabel: String? = null,
    val packageName: String? = null,
    val isPlaying: Boolean = false,
    val albumArt: Bitmap? = null,
    val activeSessionCount: Int = 0,
    val listenerEnabled: Boolean = false
)

data class VhalFieldRule(
    val enabled: Boolean = true,
    val propertyId: Int? = null,
    val areaId: Int = 0,
    val scale: Float = 1f,
    val offset: Float = 0f,
    val invertSign: Boolean = false
)
