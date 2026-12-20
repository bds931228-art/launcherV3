package com.chery.eq7.launcher.util

import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.ThemeScheduleMode
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Resolves effective DAY/NIGHT theme using manual setting, local clock hours,
 * or approximate NOAA solar sunrise/sunset computed from real GPS coordinates.
 */
object SunSchedule {

    fun resolveTheme(
        mode: ThemeScheduleMode,
        manualTheme: AppTheme,
        dayStartHour: Int,
        nightStartHour: Int,
        lat: Double?,
        lon: Double?,
        now: Calendar = Calendar.getInstance()
    ): AppTheme {
        return when (mode) {
            ThemeScheduleMode.MANUAL -> manualTheme
            ThemeScheduleMode.TIME -> resolveByClock(dayStartHour, nightStartHour, now)
            ThemeScheduleMode.GPS_SUN -> {
                if (lat != null && lon != null) {
                    resolveBySun(lat, lon, now) ?: resolveByClock(dayStartHour, nightStartHour, now)
                } else {
                    resolveByClock(dayStartHour, nightStartHour, now)
                }
            }
        }
    }

    fun describeSunWindow(lat: Double?, lon: Double?, now: Calendar = Calendar.getInstance()): String? {
        if (lat == null || lon == null) return null
        val tzOffsetHours = now.timeZone.getOffset(now.timeInMillis) / 3_600_000.0
        val rise = computeSunHour(lat, lon, now, tzOffsetHours, true) ?: return null
        val set = computeSunHour(lat, lon, now, tzOffsetHours, false) ?: return null
        return "${fmtHour(rise)} - ${fmtHour(set)}"
    }

    private fun fmtHour(h: Double): String {
        val hh = h.toInt().coerceIn(0, 23)
        val mm = ((h - hh) * 60.0).toInt().coerceIn(0, 59)
        return "%02d:%02d".format(hh, mm)
    }

    private fun resolveByClock(dayStart: Int, nightStart: Int, now: Calendar): AppTheme {
        val h = now.get(Calendar.HOUR_OF_DAY)
        val isDay = if (dayStart <= nightStart) {
            h in dayStart until nightStart
        } else {
            h >= dayStart || h < nightStart
        }
        return if (isDay) AppTheme.DAY else AppTheme.NIGHT
    }

    private fun resolveBySun(lat: Double, lon: Double, now: Calendar): AppTheme? {
        val tzOffsetHours = now.timeZone.getOffset(now.timeInMillis) / 3_600_000.0
        val sunrise = computeSunHour(lat, lon, now, tzOffsetHours, isSunrise = true) ?: return null
        val sunset = computeSunHour(lat, lon, now, tzOffsetHours, isSunrise = false) ?: return null
        val curHour = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0
        return if (curHour in sunrise..sunset) AppTheme.DAY else AppTheme.NIGHT
    }

    private fun computeSunHour(
        lat: Double,
        lon: Double,
        cal: Calendar,
        tzOffsetHours: Double,
        isSunrise: Boolean
    ): Double? {
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR).toDouble()
        val lngHour = lon / 15.0
        val t = dayOfYear + ((if (isSunrise) 6.0 else 18.0) - lngHour) / 24.0
        val m = (0.9856 * t) - 3.289
        var l = m + (1.916 * sin(m.toRad())) + (0.020 * sin(2 * m.toRad())) + 282.634
        l = wrap360(l)
        var ra = Math.toDegrees(kotlin.math.atan(0.91764 * tan(l.toRad())))
        ra = wrap360(ra)
        val lQuad = floor(l / 90.0) * 90.0
        val raQuad = floor(ra / 90.0) * 90.0
        ra = (ra + (lQuad - raQuad)) / 15.0
        val sinDec = 0.39782 * sin(l.toRad())
        val cosDec = cos(kotlin.math.asin(sinDec))
        val zenithCos = cos(90.833.toRad())
        val cosH = (zenithCos - (sinDec * sin(lat.toRad()))) / (cosDec * cos(lat.toRad()))
        if (cosH > 1.0 || cosH < -1.0) return null
        val hDeg = if (isSunrise) 360.0 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))
        val h = hDeg / 15.0
        val localMean = h + ra - (0.06571 * t) - 6.622
        var utc = localMean - lngHour
        utc = ((utc % 24.0) + 24.0) % 24.0
        var local = utc + tzOffsetHours
        local = ((local % 24.0) + 24.0) % 24.0
        return local
    }

    private fun wrap360(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0
    private fun Double.toRad(): Double = this * PI / 180.0
}
