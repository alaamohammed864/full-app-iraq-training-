# قائمة تجهيز وإطلاق المتجر (Google Play Release Checklist)

**التطبيق:** التعليم العراقي (`IraqiEducationPlatform`)  
**المعرّف الحزمي (`applicationId`):** `com.aistudio.iraqiedu.qmzvtx`  
**الإصدار:** `versionCode = 1` • `versionName = "1.0"`  
**المطوّر:** علاء محمد صالح (العراق – البصرة) — © 2026 جميع الحقوق محفوظة.

---

## 1. إعدادات متجر Google Play (Store Listing)
- **اسم التطبيق (<= 30 حرفاً):** `التعليم العراقي` (15 حرفاً، خالٍ من الرموز التعبيرية والشعارات الترويجية المخالفة).
- **الوصف المختصر (<= 80 حرفاً):**
  `منصة المناهج والكتب الوزارية والاختبارات التفاعلية لطلبة العراق.`
- **التصنيف المقترح:** التعليم (`Education`).
- **البريد الإلكتروني الرسمي للمطوّر:** يُستكمل ببريد الدعم الرسمي عند النشر في Play Console.
- **رابط سياسة الخصوصية العام:** يُنشر ملف `/public/privacy-policy.html` على HTTPS في استضافة الإنتاج ويُربط في Play Console (`docs/PRIVACY_POLICY_AR.md` متطابق معه وداخل التطبيق).

## 2. الأصول الرسومية المطلوبة
- **أيقونة التطبيق التكيفية (`Adaptive Icon`):**
  - `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` و`ic_launcher_round.xml`
  - جميع الدقات من `mdpi` إلى `xxxhdpi` بصيغة PNG جاهزة (مع مطابقة أيقونة 512×512 من `img_launcher_crest_1796275506385.jpg` عند الرفع للمتجر).
- **شاشة البداية (`Splash Screen`):**
  - سمة النظام `@style/Theme.MyApplication` (`themes.xml`) + شاشة البداية التفاعلية (`OnboardingScreens.kt`).
- **صور المتجر ولافتة العرض (`Feature Graphic / Drawables`):**
  - `app/src/main/res/drawable/img_hero_banner_1796275506044.jpg`
  - `app/src/main/res/drawable/img_trophy_banner_1796275507212.jpg`
  - `app/src/main/res/drawable/img_subject_science_1796275507212.jpg`
  - `app/src/main/res/drawable/img_subject_humanities_1796275507299.jpg`

## 3. أمان البيانات والامتثال لسياسات Google Play (`Data Safety & Policy`)
- **الأذونات (`AndroidManifest.xml`):**
  - `android.permission.INTERNET` و`android.permission.ACCESS_NETWORK_STATE` فقط (أذونات عادية وقت التثبيت).
  - لا توجد أذونات تخزين (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_IMAGES`)؛ اختيار الصورة الشخصية يتم حصراً عبر `Android Photo Picker`.
  - لا توجد أذونات موقع جغرافي أو نوافذ منبثقة أو تحميل أكواد خارجية ديناميكية (`DCL`).
- **حماية القاصرين (`Families / Minors Safety`):**
  - إخفاء الاسم الحقيقي افتراضياً في الترتيب العام (`hideNameOnLeaderboard = true`).
  - منع نشر الهاتف أو البريد أو البيانات الشخصية في قوائم المتصدرين، وتنقية الألقاب تلقائياً.
  - توفير خيار تصفير التقدم فقط أو الحذف الفوري الكامل للحساب وجميع بياناته من `ProfileSettingsScreen`.
- **تشفير البيانات والنسخ الاحتياطي:**
  - تشفير كلمات المرور عبر `PBKDF2WithHmacSHA256` بـ 100,000 دورة.
  - استثناء ملفات الجلسات وكلمات المرور في `backup_rules.xml` و`data_extraction_rules.xml`.
  - فرض `HTTPS` في الإنتاج عبر `network_security_config.xml`.

## 4. البناء والتوقيع (`APK` و`AAB`)
- **الحزم المحلية المتوفرة:**
  - `APK` اختباري مدمج: `.build-outputs/app-debug.apk` و`app/build/outputs/apk/debug/`
  - `AAB` اختباري: يُولَّد عبر `gradle :app:bundleDebug` في `app/build/outputs/bundle/debug/app-debug.aab`.
- **توقيع الإصدار النهائي (`Release APK / AAB`):**
  - إعداد `signingConfigs.release` مضبوط في `app/build.gradle.kts` ليقرأ:
    - مسار المفتاح من `KEYSTORE_PATH` أو `${rootDir}/my-upload-key.jks`
    - كلمات المرور من `STORE_PASSWORD` و`KEY_PASSWORD` (`upload` alias).
  - متطلب متبقٍ قبل الرفع الفعلي إلى Google Play Console: تزويد ملف `my-upload-key.jks` ومتغيرات البيئة `STORE_PASSWORD` و`KEY_PASSWORD` ثم تشغيل `gradle :app:bundleRelease` (أو عبر إعدادات التصدير/Signing في AI Studio).

## 5. دعم iOS المشترك (`/ios`)
- مجلد `/ios` يحتوي حزمة `Swift Package` (`Package.swift`) وعميل شبكة متوافق تماماً مع `contracts/openapi/v1/api-spec.yaml` (`IraqiEduApiClient.swift`, `Models.swift`, `IraqiEduSwiftUIApp.swift`) ويتصل مباشرة بنفس الخادم الخلفي (`/backend/api_server.py`).
