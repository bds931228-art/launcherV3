# Chery eQ7 Cockpit Launcher — v3.0.0

واجهة قمرة قيادة أندرويد متكاملة لشاشة سيارة **Chery eQ7** (Android 9 Automotive / API 28)، مبنية بلغة Kotlin بدون أي بيانات وهمية أو محاكاة (100% Real VHAL / GPS / Camera2 / MediaSession).

## الجديد في الإصدار v3.0.0
- **خريطة VHAL قابلة للتعديل (`vhal_map.json`)**: ربط معرفات Vendor الخاصة بشيري (نمط القيادة، الريجن، حرارة البطارية، الجهد والتيار، الأبواب، الشحن، العداد الكلي، نسبة الدواسة) دون إعادة بناء APK، مع حوار تصدير قالب وإعادة تحميل مباشرة من داخل الإعدادات وتشخيص VHAL.
- **بيانات الرحلة الحقيقية (`TripTracker`) + منحنى الطاقة (`PowerHistoryChartView`)**: عدادان منفصلان (`TRIP A` / `TRIP B`) لحساب المسافة، الزمن، متوسط وأقصى سرعة، الطاقة المستهلكة والمسترجعة (kWh)، والكفاءة (`kWh/100km`) مع أرشفة الرحلات.
- **كاميرات مستقلة (يسار / يمين / خلفية)**: تعيين معرف كاميرا مستقل لكل جهة + تشغيل الكاميرا الخلفية تلقائياً داخل اللوحة الوسطى عند التعشيق على `R` + معاينة يدوية وفحص `Camera2` و `V4L2`.
- **تبديل الثيم التلقائي (`SunSchedule`)**: يدوي (`MANUAL`)، بالساعة (`TIME`)، أو حسب شروق وغروب الشمس عبر إحداثيات GPS الفعلية (`GPS_SUN`).
- **تنبيهات صوتية ذكية (`AlertAudioPlayer`)**: نغمات تحذير للسرعة، الضغط (kW)، وضغط الإطارات (TPMS) مع مهلة تهدئة (cooldown) وخيار تشغيل/إيقاف.
- **التحكم الفعلي بالوسائط (`MediaControlManager`)**: قراءة اسم المقطع والفنان والألبوم وغلاف الألبوم وحالة التشغيل من `MediaSessionManager` عبر `MediaNotificationListener`.
- **خرائط مدمجة مستمرة (`NavEmbedManager`)**: الحفاظ على `ActivityView` حياً عند التنقل بين التبويبات دون إعادة تحميل الخريطة.
- **TPMS مرن**: التبديل بين `kPa` / `bar` / `psi` وتعديل الحدين الأدنى والأعلى مع تنبيه لوني وصوتي.
- **معرض الصور والخلفيات + وضع السكون**: اختيار خلفيات محلية من الجهاز للصور ووضع السكون (OLED) مع ساعة وتاريخ ونسبة البطارية.
- **حماية واستقرار**: سجل أعطال محلي (`CrashLogger`) + مهلة انتهاء الإشارات القديمة (`staleTimeoutSec`) + نسخ واستيراد الإعدادات بصيغة JSON (`SettingsBackupManager`).

## البناء السريع (Build APK)
### عبر GitHub Actions (موصى به)
1. ارفع محتويات مجلد `chery-eq7-launcher` إلى مستودع GitHub.
2. افتح تبويب **Actions** وسيتم بناء ملف APK تلقائياً عبر `.github/workflows/build-apk.yml`.
3. حمّل `app-debug.apk` من Artifacts.

### عبر Android Studio / Gradle
- `compileSdk 33`, `minSdk 28`, `targetSdk 28`, `Java 17`.
- افتح مجلد `chery-eq7-launcher` واضغط **Build > Build APK(s)**.

## أوامر ADB المفيدة على Android 9
```bash
# تفعيل النوافذ المدمجة للخرائط
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1

# منح صلاحية قراءة الوسائط (استبدل الحزمة بـ .debug لنسخة التجربة)
adb shell cmd notification allow_listener com.chery.eq7.launcher/.media.MediaNotificationListener
```
