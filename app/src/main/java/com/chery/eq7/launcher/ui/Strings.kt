package com.chery.eq7.launcher.ui

import com.chery.eq7.launcher.model.CenterTab
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.ThemeScheduleMode
import com.chery.eq7.launcher.model.TpmsUnit
import com.chery.eq7.launcher.model.UiScale
import java.util.Locale

object Strings {
    private fun t(lang: Language, ar: String, en: String): String =
        if (lang == Language.AR) ar else en

    fun pedalTitle(l: Language) = t(l, "الضغط", "PEDAL")
    fun chargeTitle(l: Language) = t(l, "الشحن", "CHARGE")
    fun clockTitle(l: Language) = t(l, "الساعة", "CLOCK")
    fun compassTitle(l: Language) = t(l, "البوصلة", "COMPASS")
    fun speedTitle(l: Language) = t(l, "السرعة", "SPEED")

    fun leftWidgetName(l: Language, w: LeftWidget) = when (w) {
        LeftWidget.PEDAL -> pedalTitle(l)
        LeftWidget.CHARGE -> chargeTitle(l)
        LeftWidget.CLOCK -> clockTitle(l)
        LeftWidget.COMPASS -> compassTitle(l)
    }

    fun tabLabel(l: Language, tab: CenterTab) = when (tab) {
        CenterTab.NAV -> t(l, "خرائط", "NAV")
        CenterTab.CAM -> t(l, "كاميرا", "CAM")
        CenterTab.TRIP -> t(l, "رحلة", "TRIP")
        CenterTab.TPMS -> t(l, "إطارات", "TPMS")
        CenterTab.ALERTS -> t(l, "تشخيص", "ALERTS")
        CenterTab.MUSIC -> t(l, "صوت", "MUSIC")
        CenterTab.PHOTOS -> t(l, "صور", "PHOTOS")
        CenterTab.SLEEP -> t(l, "سكون", "SLEEP")
        CenterTab.SETTINGS -> t(l, "إعدادات", "SETTINGS")
    }

    fun driveModeLabel(l: Language, mode: DriveMode) = when (mode) {
        DriveMode.ECO -> t(l, "إيكو", "ECO")
        DriveMode.NORMAL -> t(l, "عادي", "NORMAL")
        DriveMode.SPORT -> t(l, "سبورت", "SPORT")
        DriveMode.ONE_PEDAL -> t(l, "ضغطة واحدة", "ONE-PEDAL")
    }

    fun uiScaleLabel(l: Language) = t(l, "حجم الأيقونات والكتابة", "TEXT & ICON SIZE")

    fun uiScaleOptionLabel(l: Language, scale: UiScale) = when (scale) {
        UiScale.NORMAL -> t(l, "طبيعي", "NORMAL")
        UiScale.LARGE -> t(l, "كبير", "LARGE")
        UiScale.XLARGE -> t(l, "كبير جداً", "X-LARGE")
        UiScale.LARGEST -> t(l, "أكبر", "LARGEST")
    }

    fun scheduleModeLabel(l: Language, mode: ThemeScheduleMode) = when (mode) {
        ThemeScheduleMode.MANUAL -> t(l, "يدوي", "MANUAL")
        ThemeScheduleMode.TIME -> t(l, "بالساعة", "TIME")
        ThemeScheduleMode.GPS_SUN -> t(l, "الشمس GPS", "GPS SUN")
    }

    fun formatTpms(kpa: Float?, unit: TpmsUnit): String {
        if (kpa == null) return "-- ${unit.suffix}"
        return when (unit) {
            TpmsUnit.KPA -> String.format(Locale.US, "%.0f kPa", kpa)
            TpmsUnit.BAR -> String.format(Locale.US, "%.2f bar", kpa / 100f)
            TpmsUnit.PSI -> String.format(Locale.US, "%.1f psi", kpa * 0.1450377f)
        }
    }

    fun formatDuration(sec: Long): String {
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun noData(l: Language) = t(l, "لا توجد بيانات", "NO SIGNAL")
    fun waitCar(l: Language) = t(l, "في انتظار بيانات السيارة", "WAITING FOR VEHICLE DATA")
    fun powerLimit(l: Language, kw: Int) = t(l, "حد ${kw} kW", "LIMIT ${kw} kW")
    fun speedLimit(l: Language, kmh: Int) = t(l, "حد $kmh", "LIMIT $kmh")
    fun regen(l: Language) = t(l, "شحن عكسي", "REGEN")

    fun settingsHeader(l: Language) = t(l, "الإعدادات", "SETTINGS")
    fun themeLabel(l: Language) = t(l, "الوضع", "THEME")
    fun themeScheduleLabel(l: Language) = t(l, "تبديل الثيم التلقائي", "AUTO THEME SCHEDULE")
    fun dayHourLabel(l: Language) = t(l, "بداية النهار", "DAY START HOUR")
    fun nightHourLabel(l: Language) = t(l, "بداية الليل", "NIGHT START HOUR")
    fun startTabLabel(l: Language) = t(l, "التبويب الافتراضي", "START TAB")
    fun night(l: Language) = t(l, "ليلي", "NIGHT")
    fun day(l: Language) = t(l, "نهاري", "DAY")
    fun gaugeModeLabel(l: Language) = t(l, "نمط العدادات", "GAUGES")
    fun digital(l: Language) = t(l, "ديجتال", "DIGITAL")
    fun numeric(l: Language) = t(l, "رقمية", "NUMERIC")
    fun langLabel(l: Language) = t(l, "اللغة", "LANGUAGE")
    fun speedAlertLabel(l: Language) = t(l, "تنبيه السرعة", "SPEED ALERT")
    fun pedalAlertLabel(l: Language) = t(l, "تنبيه الضغط", "PEDAL ALERT")
    fun audioAlertLabel(l: Language) = t(l, "التنبيه الصوتي", "AUDIO CHIMES")
    fun tpmsUnitLabel(l: Language) = t(l, "وحدة ضغط الإطارات", "TPMS UNIT")
    fun tpmsMinLabel(l: Language) = t(l, "الحد الأدنى للإطارات", "TPMS LOW (kPa)")
    fun tpmsMaxLabel(l: Language) = t(l, "الحد الأعلى للإطارات", "TPMS HIGH (kPa)")
    fun staleTimeoutLabel(l: Language) = t(l, "مهلة انتهاء الإشارة (ث)", "SIGNAL TIMEOUT (SEC)")
    fun maxPowerLabel(l: Language) = t(l, "قدرة المحرك القصوى (kW)", "MAX MOTOR POWER (kW)")
    fun driveModeLabelTitle(l: Language) = t(l, "وضع القيادة", "DRIVE MODE")
    fun navAppLabel(l: Language) = t(l, "تطبيق الخرائط", "NAV APP")
    fun camSlotsLabel(l: Language) = t(l, "تعيين الكاميرات", "CAMERA SLOTS")
    fun camLeftLabel(l: Language) = t(l, "يسار", "LEFT")
    fun camRightLabel(l: Language) = t(l, "يمين", "RIGHT")
    fun camRearLabel(l: Language) = t(l, "خلفية", "REAR")
    fun rearOnRevLabel(l: Language) = t(l, "كاميرا خلفية عند R", "AUTO REAR CAM ON R")
    fun backupLabel(l: Language) = t(l, "نسخ الإعدادات", "SETTINGS BACKUP")
    fun exportBtn(l: Language) = t(l, "تصدير", "EXPORT")
    fun importBtn(l: Language) = t(l, "استيراد", "IMPORT")
    fun vhalMapBtn(l: Language) = t(l, "خريطة VHAL", "VHAL MAP")
    fun crashLogBtn(l: Language) = t(l, "سجل الأعطال", "CRASH LOG")
    fun toolsLabel(l: Language) = t(l, "أدوات التشخيص", "DIAGNOSTIC TOOLS")
    fun chooseApp(l: Language) = t(l, "اختر تطبيقاً", "SELECT APP")
    fun on(l: Language) = t(l, "تشغيل", "ON")
    fun off(l: Language) = t(l, "إيقاف", "OFF")
    fun close(l: Language) = t(l, "إغلاق", "CLOSE")
    fun clear(l: Language) = t(l, "مسح", "CLEAR")
    fun autoDefault(l: Language) = t(l, "تلقائي", "AUTO")

    fun navTitle(l: Language) = t(l, "الخرائط المباشرة (مدمجة)", "LIVE EMBEDDED NAVIGATION")
    fun navEmbedBtn(l: Language) = t(l, "تشغيل الخرائط بالداخل", "LAUNCH INSIDE PANEL")
    fun navControlsBtn(l: Language) = t(l, "إعدادات الخريطة", "MAP MENU")
    fun navCloseMapBtn(l: Language) = t(l, "إغلاق الخريطة", "CLOSE MAP")
    fun navNotSelected(l: Language) = t(
        l,
        "اختر تطبيق خرائط مثبت (مثل Waze أو Organic Maps أو OsmAnd) ليُعرض هنا مباشرةً.",
        "Pick an installed navigation app (Waze, Organic Maps, OsmAnd, etc.) to embed live inside this center panel."
    )
    fun navAdbHint(l: Language) = t(
        l,
        "لتفعيل النوافذ المدمجة على Android 9:\nadb shell settings put global enable_freeform_support 1\nadb shell settings put global force_resizable_activities 1",
        "To enable Freeform embedding on Android 9:\nadb shell settings put global enable_freeform_support 1\nadb shell settings put global force_resizable_activities 1"
    )

    fun scanVhal(l: Language) = t(l, "فحص خصائص VHAL", "SCAN VHAL")
    fun saveVhal(l: Language) = t(l, "حفظ التقرير", "EXPORT LOG")
    fun diagTitle(l: Language) = t(l, "تشخيص المركبة", "VHAL DIAGNOSTICS")
    fun cameraNoSignal(l: Language) = t(l, "لا توجد إشارة كاميرا متاحة", "NO LIVE CAMERA SIGNAL")
    fun cameraRearOverlay(l: Language) = t(l, "الكاميرا الخلفية (R)", "REAR CAMERA (R)")
    fun grantCamPerm(l: Language) = t(l, "صلاحية الكاميرا", "CAMERA PERM")
    fun tpmsTitle(l: Language) = t(l, "ضغط الإطارات الحقيقي", "LIVE TIRE PRESSURE")
    fun tpmsAlertMsg(l: Language) = t(l, "تنبيه: أحد الإطارات خارج النطاق الآمن", "ALERT: Tire pressure out of range")
    fun tpmsOkMsg(l: Language) = t(l, "الضغط ضمن الحدود المضبوطة", "Pressure within configured range")
    fun tpmsWaitingMsg(l: Language) = t(l, "في انتظار إشارة مستشعرات الإطارات", "Waiting for live TPMS sensors")
    fun tripTitle(l: Language) = t(l, "بيانات الرحلة الحية", "LIVE TRIP TELEMETRY")
    fun tripReset(l: Language) = t(l, "تصفير وأرشفة", "RESET & ARCHIVE")
    fun tripHistory(l: Language) = t(l, "سجل الرحلات", "TRIP HISTORY")
    fun tripChartEmpty(l: Language) = t(l, "لا توجد عينات طاقة حية بعد", "NO LIVE POWER DATA YET")
    fun musicTitle(l: Language) = t(l, "التحكم بالصوت (النظام)", "SYSTEM MEDIA CONTROL")
    fun musicNoSession(l: Language) = t(l, "لا يوجد مشغل وسائط نشط حالياً", "No active media session")
    fun musicPlaying(l: Language) = t(l, "قيد التشغيل", "PLAYING")
    fun musicPaused(l: Language) = t(l, "متوقف مؤقتاً", "PAUSED")
    fun enableMediaListener(l: Language) = t(l, "تفعيل قراءة الوسائط", "ENABLE MEDIA ACCESS")
    fun photosTitle(l: Language) = t(l, "معرض الصور والخلفيات", "PHOTOS & WALLPAPERS")
    fun photosSubtitle(l: Language) = t(l, "اختر صورة خلفية محلية للصور أو وضع السكون أو افتح معرض النظام.", "Pick a local image for Photos or Sleep mode, or open Gallery.")
    fun pickPhotosBg(l: Language) = t(l, "خلفية الصور", "PHOTOS BG")
    fun pickSleepBg(l: Language) = t(l, "خلفية السكون", "SLEEP BG")
    fun resetWallpapers(l: Language) = t(l, "افتراضي", "RESET")
    fun openGallery(l: Language) = t(l, "معرض النظام", "GALLERY")
    fun sleepTitle(l: Language) = t(l, "وضع السكون — المس للاستيقاظ", "SLEEP MODE — TAP TO WAKE")
}
