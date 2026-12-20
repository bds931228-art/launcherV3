package com.chery.eq7.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.CenterTab
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.GaugeStyle
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.ThemeScheduleMode
import com.chery.eq7.launcher.model.TpmsUnit
import com.chery.eq7.launcher.model.UiScale
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("chery_eq7_settings", Context.MODE_PRIVATE)

    var language: Language
        get() = runCatching { Language.valueOf(prefs.getString("lang", Language.AR.name)!!) }
            .getOrDefault(Language.AR)
        set(value) = prefs.edit().putString("lang", value.name).apply()

    var gaugeStyle: GaugeStyle
        get() = runCatching { GaugeStyle.valueOf(prefs.getString("gauge_style", GaugeStyle.DIGITAL.name)!!) }
            .getOrDefault(GaugeStyle.DIGITAL)
        set(value) = prefs.edit().putString("gauge_style", value.name).apply()

    var appTheme: AppTheme
        get() = runCatching { AppTheme.valueOf(prefs.getString("theme", AppTheme.NIGHT.name)!!) }
            .getOrDefault(AppTheme.NIGHT)
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var themeScheduleMode: ThemeScheduleMode
        get() = runCatching {
            ThemeScheduleMode.valueOf(prefs.getString("theme_schedule", ThemeScheduleMode.MANUAL.name)!!)
        }.getOrDefault(ThemeScheduleMode.MANUAL)
        set(value) = prefs.edit().putString("theme_schedule", value.name).apply()

    var dayStartHour: Int
        get() = prefs.getInt("day_start_hour", 6).coerceIn(0, 23)
        set(value) = prefs.edit().putInt("day_start_hour", value.coerceIn(0, 23)).apply()

    var nightStartHour: Int
        get() = prefs.getInt("night_start_hour", 18).coerceIn(0, 23)
        set(value) = prefs.edit().putInt("night_start_hour", value.coerceIn(0, 23)).apply()

    var driveMode: DriveMode
        get() = runCatching { DriveMode.valueOf(prefs.getString("drive_mode", DriveMode.NORMAL.name)!!) }
            .getOrDefault(DriveMode.NORMAL)
        set(value) = prefs.edit().putString("drive_mode", value.name).apply()

    var leftWidget: LeftWidget
        get() = runCatching { LeftWidget.valueOf(prefs.getString("left_widget", LeftWidget.PEDAL.name)!!) }
            .getOrDefault(LeftWidget.PEDAL)
        set(value) = prefs.edit().putString("left_widget", value.name).apply()

    var defaultStartTab: CenterTab
        get() = runCatching {
            val v = CenterTab.valueOf(prefs.getString("start_tab", CenterTab.NAV.name)!!)
            if (v == CenterTab.SLEEP) CenterTab.NAV else v
        }.getOrDefault(CenterTab.NAV)
        set(value) = prefs.edit().putString("start_tab", if (value == CenterTab.SLEEP) CenterTab.NAV.name else value.name).apply()

    var uiScale: UiScale
        get() = runCatching { UiScale.valueOf(prefs.getString("ui_scale", UiScale.NORMAL.name)!!) }
            .getOrDefault(UiScale.NORMAL)
        set(value) = prefs.edit().putString("ui_scale", value.name).apply()

    var speedAlertEnabled: Boolean
        get() = prefs.getBoolean("speed_alert_on", true)
        set(value) = prefs.edit().putBoolean("speed_alert_on", value).apply()

    var speedAlertThreshold: Int
        get() = prefs.getInt("speed_alert_kmh", 120).coerceIn(40, 180)
        set(value) = prefs.edit().putInt("speed_alert_kmh", value.coerceIn(40, 180)).apply()

    var pedalAlertEnabled: Boolean
        get() = prefs.getBoolean("pedal_alert_on", true)
        set(value) = prefs.edit().putBoolean("pedal_alert_on", value).apply()

    var pedalAlertKw: Int
        get() = prefs.getInt("pedal_alert_kw", 40).coerceIn(10, 160)
        set(value) = prefs.edit().putInt("pedal_alert_kw", value.coerceIn(10, 160)).apply()

    var audioAlertsEnabled: Boolean
        get() = prefs.getBoolean("audio_alerts_on", true)
        set(value) = prefs.edit().putBoolean("audio_alerts_on", value).apply()

    var tpmsUnit: TpmsUnit
        get() = runCatching { TpmsUnit.valueOf(prefs.getString("tpms_unit", TpmsUnit.KPA.name)!!) }
            .getOrDefault(TpmsUnit.KPA)
        set(value) = prefs.edit().putString("tpms_unit", value.name).apply()

    var tpmsMinKpa: Int
        get() = prefs.getInt("tpms_min_kpa", 200).coerceIn(140, 260)
        set(value) = prefs.edit().putInt("tpms_min_kpa", value.coerceIn(140, 260)).apply()

    var tpmsMaxKpa: Int
        get() = prefs.getInt("tpms_max_kpa", 290).coerceIn(220, 360)
        set(value) = prefs.edit().putInt("tpms_max_kpa", value.coerceIn(220, 360)).apply()

    var staleTimeoutSec: Int
        get() = prefs.getInt("stale_timeout_sec", 6).coerceIn(2, 30)
        set(value) = prefs.edit().putInt("stale_timeout_sec", value.coerceIn(2, 30)).apply()

    var navPackage: String?
        get() = prefs.getString("nav_package", null)
        set(value) = prefs.edit().putString("nav_package", value).apply()

    // Separate camera assignments (falls back to legacy camera_id if present)
    var cameraLeftId: String?
        get() = prefs.getString("camera_left_id", prefs.getString("camera_id", null))
        set(value) = prefs.edit().putString("camera_left_id", value).apply()

    var cameraRightId: String?
        get() = prefs.getString("camera_right_id", prefs.getString("camera_id", null))
        set(value) = prefs.edit().putString("camera_right_id", value).apply()

    var cameraRearId: String?
        get() = prefs.getString("camera_rear_id", prefs.getString("camera_id", null))
        set(value) = prefs.edit().putString("camera_rear_id", value).apply()

    var rearCamOnReverse: Boolean
        get() = prefs.getBoolean("rear_cam_on_reverse", true)
        set(value) = prefs.edit().putBoolean("rear_cam_on_reverse", value).apply()

    var maxMotorPowerKw: Int
        get() = prefs.getInt("max_motor_kw", 155).coerceIn(80, 300)
        set(value) = prefs.edit().putInt("max_motor_kw", value.coerceIn(80, 300)).apply()

    var activeTripSlot: String
        get() = if (prefs.getString("active_trip_slot", "A") == "B") "B" else "A"
        set(value) = prefs.edit().putString("active_trip_slot", if (value == "B") "B" else "A").apply()

    var photosWallpaperPath: String?
        get() = prefs.getString("photos_wallpaper_path", null)
        set(value) = prefs.edit().putString("photos_wallpaper_path", value).apply()

    var sleepWallpaperPath: String?
        get() = prefs.getString("sleep_wallpaper_path", null)
        set(value) = prefs.edit().putString("sleep_wallpaper_path", value).apply()

    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("version", 3)
        obj.put("lang", language.name)
        obj.put("gauge_style", gaugeStyle.name)
        obj.put("theme", appTheme.name)
        obj.put("theme_schedule", themeScheduleMode.name)
        obj.put("day_start_hour", dayStartHour)
        obj.put("night_start_hour", nightStartHour)
        obj.put("drive_mode", driveMode.name)
        obj.put("left_widget", leftWidget.name)
        obj.put("start_tab", defaultStartTab.name)
        obj.put("ui_scale", uiScale.name)
        obj.put("speed_alert_on", speedAlertEnabled)
        obj.put("speed_alert_kmh", speedAlertThreshold)
        obj.put("pedal_alert_on", pedalAlertEnabled)
        obj.put("pedal_alert_kw", pedalAlertKw)
        obj.put("audio_alerts_on", audioAlertsEnabled)
        obj.put("tpms_unit", tpmsUnit.name)
        obj.put("tpms_min_kpa", tpmsMinKpa)
        obj.put("tpms_max_kpa", tpmsMaxKpa)
        obj.put("stale_timeout_sec", staleTimeoutSec)
        obj.put("nav_package", navPackage ?: JSONObject.NULL)
        obj.put("camera_left_id", cameraLeftId ?: JSONObject.NULL)
        obj.put("camera_right_id", cameraRightId ?: JSONObject.NULL)
        obj.put("camera_rear_id", cameraRearId ?: JSONObject.NULL)
        obj.put("rear_cam_on_reverse", rearCamOnReverse)
        obj.put("max_motor_kw", maxMotorPowerKw)
        obj.put("active_trip_slot", activeTripSlot)
        obj.put("photos_wallpaper_path", photosWallpaperPath ?: JSONObject.NULL)
        obj.put("sleep_wallpaper_path", sleepWallpaperPath ?: JSONObject.NULL)
        return obj
    }

    fun applyFromJson(obj: JSONObject) {
        fun optStr(k: String): String? =
            if (obj.has(k) && !obj.isNull(k)) obj.optString(k).takeIf { it.isNotBlank() } else null

        optStr("lang")?.let { runCatching { language = Language.valueOf(it) } }
        optStr("gauge_style")?.let { runCatching { gaugeStyle = GaugeStyle.valueOf(it) } }
        optStr("theme")?.let { runCatching { appTheme = AppTheme.valueOf(it) } }
        optStr("theme_schedule")?.let { runCatching { themeScheduleMode = ThemeScheduleMode.valueOf(it) } }
        if (obj.has("day_start_hour")) dayStartHour = obj.optInt("day_start_hour", dayStartHour)
        if (obj.has("night_start_hour")) nightStartHour = obj.optInt("night_start_hour", nightStartHour)
        optStr("drive_mode")?.let { runCatching { driveMode = DriveMode.valueOf(it) } }
        optStr("left_widget")?.let { runCatching { leftWidget = LeftWidget.valueOf(it) } }
        optStr("start_tab")?.let { runCatching { defaultStartTab = CenterTab.valueOf(it) } }
        optStr("ui_scale")?.let { runCatching { uiScale = UiScale.valueOf(it) } }
        if (obj.has("speed_alert_on")) speedAlertEnabled = obj.optBoolean("speed_alert_on", speedAlertEnabled)
        if (obj.has("speed_alert_kmh")) speedAlertThreshold = obj.optInt("speed_alert_kmh", speedAlertThreshold)
        if (obj.has("pedal_alert_on")) pedalAlertEnabled = obj.optBoolean("pedal_alert_on", pedalAlertEnabled)
        if (obj.has("pedal_alert_kw")) pedalAlertKw = obj.optInt("pedal_alert_kw", pedalAlertKw)
        if (obj.has("audio_alerts_on")) audioAlertsEnabled = obj.optBoolean("audio_alerts_on", audioAlertsEnabled)
        optStr("tpms_unit")?.let { runCatching { tpmsUnit = TpmsUnit.valueOf(it) } }
        if (obj.has("tpms_min_kpa")) tpmsMinKpa = obj.optInt("tpms_min_kpa", tpmsMinKpa)
        if (obj.has("tpms_max_kpa")) tpmsMaxKpa = obj.optInt("tpms_max_kpa", tpmsMaxKpa)
        if (obj.has("stale_timeout_sec")) staleTimeoutSec = obj.optInt("stale_timeout_sec", staleTimeoutSec)
        if (obj.has("nav_package")) navPackage = optStr("nav_package")
        if (obj.has("camera_left_id")) cameraLeftId = optStr("camera_left_id")
        if (obj.has("camera_right_id")) cameraRightId = optStr("camera_right_id")
        if (obj.has("camera_rear_id")) cameraRearId = optStr("camera_rear_id")
        if (obj.has("rear_cam_on_reverse")) rearCamOnReverse = obj.optBoolean("rear_cam_on_reverse", rearCamOnReverse)
        if (obj.has("max_motor_kw")) maxMotorPowerKw = obj.optInt("max_motor_kw", maxMotorPowerKw)
        optStr("active_trip_slot")?.let { activeTripSlot = it }
        if (obj.has("photos_wallpaper_path")) photosWallpaperPath = optStr("photos_wallpaper_path")
        if (obj.has("sleep_wallpaper_path")) sleepWallpaperPath = optStr("sleep_wallpaper_path")
    }
}
