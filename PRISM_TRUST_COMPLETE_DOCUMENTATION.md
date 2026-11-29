# التوثيق الهندسي الشامل لمنظومة Prism Trust (تطبيق الموظف + منصة المؤسسة + منصة المالك)

> **تاريخ التوثيق:** 2026-11-29  
> **اسم المشروع في Firebase:** `prism-trust`  
> **معرّف تطبيق الأندرويد (`applicationId`):** `com.aistudio.prismtrust.p8x49`

---

## 1. الحالة الحالية للنظام: هل هو جاهز 100% الآن؟

**الإجابة الصريحة:** **لا، المنظومة ليست مكتملة بنسبة 100% بعد** عند النظر إليها ككل، وذلك لسببين واضحين:

1. **على مستوى المنصات الثلاث (System Scope):**
   * **تطبيق الموظف (Android):** موجود ومبني هنا ويُترجم ويعمل بنجاح (`Build succeeded`) ومتصل فعلياً بـ Firebase المشروع `prism-trust`.
   * **لوحة تحكم المؤسسة (Organization HR Web Dashboard):** مشروع ويب مستقل **غير موجود ككود تشغيل داخل هذه المساحة** (توجد له وثيقة متطلبات فقط).
   * **لوحة تحكم مالك النظام (Master SaaS Super Admin Web Dashboard):** مشروع ويب مستقل **غير موجود ككود تشغيل داخل هذه المساحة**.
2. **على مستوى كود تطبيق الأندرويد نفسه (يعمل بنسبة ~90%–95% عند توفر الإنترنت، مع 4 ملاحظات برمجية وأمنية حالية):**
   * **مشكلة الأوفلاين في `MainViewModel.performBiometricCheckIn`:** الدالة تستخدم `.set(...).await()` و`.get().await()` مع Firestore؛ وفي مكتبة Firestore انتظار `.await()` للكتابة يتوقف حتى يستجيب السيرفر السحابي، مما قد يعلّق شاشة التحقق عند *"جاري تسجيل الحضور..."* إذا انقطع الإنترنت لحظة البصمة، قبل الوصول للحفظ المحلي في Room.
   * **تجاوز البصمة على الأجهزة غير الداعمة (`EmployeeAppScreen.kt`):** إذا كان الجهاز لا يملك بصمة أو قفل شاشة مفعّل (`canAuth != BIOMETRIC_SUCCESS`)، يمرر الكود الحضور مباشرة بدون بصمة.
   * **تخزين كلمات المرور كنص صريح (`AuthViewModel.kt`):** تُحفظ وتُقارن كلمة مرور الموظف كنص صريح داخل حقل `password` في Firestore و`SharedPreferences`، مع وجود محاولات دخول افتراضية وبديل `signInAnonymously()`.
   * **ملاحظة استعلام الملف الشخصي (`MainViewModel.listenToEmployeeProfile`):** يستمع فقط للحقل `employeeCode`؛ فإن سجّلت لوحة الويب الموظف بحقل `employeeId` فقط فلن يتحدث جدول الساعات لحظياً (رغم أن شاشة الدخول `AuthViewModel` تدعم جميع الصيغ).

---

## 2. مكونات المنظومة الثلاث وما يوجد داخل كل منصة

يتكون نظام **Prism Trust** من **ثلاث منصات مستقلة في الواجهة، مشتركة في قاعدة البيانات السحابية المركزية (Firebase Firestore & Auth)**:

### أولاً: تطبيق الموبايل للموظف (Employee Mobile App — Android) [موجود هنا]
* **التقنيات المستخدمة:** Kotlin، Jetpack Compose، Material Design 3، Google Play Services Location (GPS)، AndroidX `BiometricPrompt`، Firebase Auth & Firestore (مع تفعيل Persistence)، Room Database، Coil، FileProvider.
* **الشاشات والوظائف الموجودة داخله:**
  1. **شاشة تسجيل الدخول والهوية المؤسسية (`LoginScreen` + `AuthViewModel`):**
     * إدخال **كود المؤسسة (`orgCode`)** + **الرقم الوظيفي (`empCode`)** + **كلمة المرور**.
     * **White-Labeling فوري:** بمجرد كتابة كود المؤسسة (من 3 أحرف فأكثر)، يجلب التطبيق اسم المؤسسة ولونها الأساسي (`themeColor`) وشعارها (`logo`/`logoUrl`/`logoBase64`) ويعرضها فوراً في شاشة الدخول.
     * تطبيع الأرقام العربية المشرقية (`٠١٢٣...`) وتحويلها لأرقام إنجليزية ودعم صيغ مثل `101` أو `EMP-101` أو `PT-SABA`.
     * فحص حالة المؤسسة واشتراكها (نشط/موقوف/منتهي الصلاحية/مدى الحياة) وفحص حالة الموظف (`status`/`isActive`).
     * **قفل الجهاز (`strictDeviceBinding`):** ربط الحساب بمعرّف الجهاز الفريد (`Settings.Secure.ANDROID_ID`) وموديله (`Build.MANUFACTURER + Build.MODEL`) ومنع الدخول من هاتف آخر مع إرسال بلاغ أمني فوري.
  2. **تبويب البصمة والرادار (`HomePunchTabContent`):**
     * رادار GPS حي يحسب المسافة المترية بمعادلة **Haversine** بين موقع الهاتف وأقرب فرع أو الفرع المختار.
     * فحص وكشف برامج تزييف الموقع (**Mock Location Anti-Spoofing**) عبر `location.isMock` / `isFromMockProvider`.
     * التحقق المزدوج: لا تفتح نافذة البصمة (`BiometricPrompt`) إلا بعد التأكد من سلامة الـ GPS والوجود داخل دائرة النطاق (`geofenceRadius`).
     * دعم **تعدد الفترات اليومية (Multi-Shift)** وتسجيل الحضور والانصراف، مع احتساب **دقائق التأخير (`lateMinutes`)** تلقائياً مقارنة بـ `workStartTime` + `gracePeriodMinutes`.
     * عرض بنر التعاميم العاجلة (`orgAnnouncement`)، وزر **مركز الإشعارات (`NotificationCenterDialog`)** مع إشعارات نظام أندرويد حية عبر `SystemNotificationHelper`.
  3. **تبويب سجل الدوام (`AttendanceHistoryTabContent`):**
     * دمج وعرض السجلات السحابية (`_cloudAttendanceRecords`) مع السجلات المحلية المخزنة في Room (`AttendanceRecordEntity`).
     * تصدير السجل كملف **CSV** ومشاركته عبر `FileProvider`.
  4. **تبويب الفروع والطلبات (`BranchesAndRequestsTabContent`):**
     * عرض كافة فروع المؤسسة (إذا فُعّلت ميزة `allowMultipleLocations`) وإمكانية التبديل اليدوي أو اختيار الأقرب تلقائياً.
     * نموذج تقديم الطلبات الإدارية (**إجازة**، **مهمة عمل خارجية**، **عذر تأخير**) ومتابعة حالتها (`قيد المراجعة`، `مقبول`، `مرفوض`) مع ملاحظة الإدارة (`adminNote`).
  5. **تبويب البطاقة الرقمية والملف الشخصي (`DigitalBadgeProfileTabContent`):**
     * بطاقة هوية رقمية تحمل شعار واسم المؤسسة، بيانات الموظف، الجهاز المعتمد، نوع الترخيص وتاريخ انتهائه.
     * نافذة **جدول الدوام ونصاب الساعات الأسبوعي (`WeeklyScheduleDialog`)** للأيام السبعة من السبت للجمعة.
     * إمكانية **تغيير كلمة المرور** وحفظها سحابياً في Firestore ومحلياً في `SharedPreferences`، وزر تسجيل الخروج.

---

### ثانياً: لوحة تحكم المؤسسة والموارد البشرية (Organization HR Web Dashboard) [منصة ويب منفصلة]
* **المستخدم:** مدير الموارد البشرية (HR Admin) أو مدير الفرع داخل كل مؤسسة (مثل جامعة سبأ).
* **ما يوجد داخلها (وظائفها ومسؤولياتها):**
  1. **بوابة دخول الإدارة:** تسجيل دخول مدير المؤسسة عبر Firebase Auth وربطه بـ `orgCode` الخاص بمؤسسته فقط (عزل المستأجرين).
  2. **شاشة المراقبة المباشرة والإحصائيات:** عداد الحاضرين، المتأخرين، الغائبين، ونسبة الالتزام اليومي عبر الاستماع المباشر لمجموعات الحضور.
  3. **إدارة الموظفين والأجهزة:**
     * إضافة/تعديل/إيقاف موظف (`status: active / suspended`)، وتعيين نظام العمل (`workSystem`) والورديات (`shifts`) وجدول الأيام والساعات الأسبوعي (`weeklySchedule`).
     * **زر فك اقتران الهاتف:** مسح حقول `boundDeviceId` / `deviceId` / `deviceFingerprint` (أو ضبطها على `"RESET"` / `""`) ليتمكن الموظف من الدخول من هاتف جديد.
  4. **خريطة النطاقات الجغرافية والفروع (Geofencing Map):**
     * رسم دائرة النطاق الجغرافي للمقر الرئيسي (`geofenceLat`, `geofenceLng`, `geofenceRadius`) وإضافة/تعديل الفروع المتعددة في `branches` أو مصفوفة `branches/locations` داخل وثيقة المؤسسة.
     * ضبط وقت بدء الدوام (`workStartTime`) ونهايته (`workEndTime`) وفترة السماح (`gracePeriodMinutes`).
  5. **إدارة الطلبات والإجازات:** مراجعة طلبات `leave_requests` القادمة من تطبيق الموظف وتحديث حالتها (`approved` / `rejected`) وإرفاق `adminNote`.
  6. **التعاميم والإشعارات الموجهة:** نشر تعاميم عامة في `announcements` أو إرسال تنبيهات عاجلة/شخصية في `notifications` (لكل الموظفين أو لـ `targetEmployeeCode` محدد).
  7. **مركز التنبيهات الأمنية والتقارير:** استعراض وبث تنبيهات `security_alerts` (تزييف GPS أو محاولة دخول من جهاز غير مصرح به) وإغلاقها (`isResolved`)، وتصدير تقارير الحضور بصيغ Excel/PDF.

---

### ثالثاً: لوحة تحكم مالك النظام العام (Master SaaS Super Admin Dashboard) [منصة ويب منفصلة]
* **المستخدم:** مالك منظومة Prism Trust ومزود الخدمة السحابية.
* **ما يوجد داخلها (وظائفها ومسؤولياتها):**
  1. **إدارة المؤسسات والمستأجرين (Tenants Management):**
     * تسجيل مؤسسة جديدة (جامعة، شركة، مستشفى...) وتوليد كود الانضمام الفريد (`orgCode` مثل `SABA-UNIV` أو `PT-8X49`).
     * تخصيص الهوية الابتدائية للمؤسسة (`name`, `orgType`, `themeColor`, `logo`/`logoUrl`).
  2. **إدارة الاشتراكات والتراخيص (Subscriptions & Licensing):**
     * تحديد نوع الترخيص (`isLifetime` مدى الحياة أو اشتراك سنوي `subscriptionEnd` بصيغة `YYYY-MM-DD`).
     * تفعيل أو تعليق خدمة المؤسسة كاملة (`isActive: true/false` أو `status: "suspended"` / `subscription.status`). بمجرد التعليق، يُمنع موظفو تلك المؤسسة فوراً من الدخول في تطبيق الأندرويد.
  3. **إدارة صلاحيات الميزات (Feature Flags):** تفعيل أو تعطيل خصائص لكل مؤسسة على حدة عبر كائن `features`:
     * `allowLeaveRequests` (السماح بطلبات الإجازة والاستئذان)
     * `allowMultipleLocations` (تعدد الفروع الجغرافية)
     * `strictDeviceBinding` (إلزامية قفل الحساب بهاتف واحد)
     * `allowAnnouncements` (تفعيل شريط التعاميم الإدارية)
  4. **لوحة تحليلات الـ SaaS المركزية:** متابعة عدد المؤسسات النشطة، إجمالي المستخدمين، الإيرادات الشهرية/السنوية (MRR)، ومراقبة حالة الأمان العامة عبر النظام.

---

## 3. ما يتم مشاركته بين المنصات الثلاث (العقد السحابي المشترك في Firestore)

تتواصل المنصات الثلاث عبر **قاعدة بيانات Firebase Firestore واحدة** وبنية موحدة مرنة. هذا هو العقد الدقيق للبيانات المشتركة كما يقرأها ويكتبها التطبيق فعلياً:

| المجموعة (Collection) | مَن يكتب فيها؟ | مَن يقرأ منها؟ | الحقول المشتركة المعتمدة في الكود |
| :--- | :--- | :--- | :--- |
| **`Organizations`** و **`organizations`** | المالك (الاشتراك/الميزات/الهوية) + المؤسسة (النطاق/أوقات الدوام/التعاميم) | تطبيق الموظف (Listener مزدوج يدمج المجموعتين لحظياً) | `orgCode`, `name`, `orgType`, `themeColor`, `logo` / `logoUrl` / `logoBase64`, `isActive`, `status`, `isLifetime`, `subscriptionEnd`, `subscription: {status, endDate, isLifetime, planName}`, `features: {allowLeaveRequests, allowMultipleLocations, strictDeviceBinding, allowAnnouncements}`, `geofenceLat`, `geofenceLng`, `geofenceRadius`, `locationName`, `workStartTime`, `workEndTime`, `gracePeriodMinutes`, `branches` |
| **`branches`** | لوحة المؤسسة (HR) | تطبيق الموظف (`branchesListener`) | `orgCode`, `name` / `branchName`, `address`, `latitude`/`lat`, `longitude`/`lng`, `radiusMeters`/`radius` |
| **`employees`** (أو `Employees` أو الفرعية `Organizations/{org}/employees`) | لوحة المؤسسة (إنشاء الموظف وفك الجهاز وتعديل الجدول) + تطبيق الموظف (ربط `boundDeviceId` لأول مرة وتحديث `password`) | تطبيق الموظف (`AuthViewModel` + `employeeProfileListener`) + لوحة المؤسسة | `orgCode`, `employeeCode`/`employeeId`, `fullName`/`name`, `password`, `status` (`نشط`/`موقوف`), `isActive`, `boundDeviceId`, `deviceId`, `deviceFingerprint`, `deviceModel`, `workSystem`, `weeklySchedule` (مصفوفة/خريطة 7 أيام)، `shifts` |
| **`attendance_records`** + **`attendance`** + **`attendance_logs`** | تطبيق الموظف (يكتب بصيغة موحدة في الثلاث مجموعات لتوافق أي نسخة ويب) | لوحة المؤسسة (التقارير والبث الحي) + تطبيق الموظف (`attendanceListener`) | معرف الوثيقة: `${orgCode}_${empCode}_${YYYY-MM-DD}` (وللفترات الإضافية `_shiftN`)<br>الحقول: `orgCode`, `orgName`, `employeeCode`, `employeeId`, `employeeName`, `branchName`, `type` (`CHECK_IN` / `CHECK_OUT`), `date` (`YYYY-MM-DD`), `dateAr`, `checkInTime`, `checkOutTime`, `sessionNumber`, `shiftName`, `status` (`present`/`late`/`checked_out`), `statusAr`, `distanceMeters`, `latitude`, `longitude`, `isWithinGeofence`, `isMockLocation`, `verificationMethod`, `lateMinutes`, `isLate`, `deviceId`, `deviceModel`, `timestamp` |
| **`leave_requests`** | تطبيق الموظف (إنشاء الطلب) + لوحة المؤسسة (الاعتماد/الرفض + `adminNote`) | تطبيق الموظف (`requestsListener`) + لوحة المؤسسة | `orgCode`, `orgName`, `employeeId`, `employeeCode`, `employeeName`, `requestType` (`إجازة` / `مهمة عمل خارجية` / `عذر تأخير`), `reason`, `date`, `startDate`, `endDate`, `status` (`pending`/`approved`/`rejected`), `statusAr`, `adminNote`, `timestamp` |
| **`announcements`** | لوحة المؤسسة (HR) | تطبيق الموظف (`announcementsListener`) | `orgCode`, `title`/`subject`, `message`/`content`/`body` |
| **`notifications`** | لوحة المؤسسة (أو المالك) | تطبيق الموظف (`notificationsListener`) | `orgCode`, `target` (`all`/`personal`), `targetEmployeeCode` / `employeeCode`, `title`, `message`, `sender`, `type`, `isUrgent`, `timestampStr` |
| **`security_alerts`** | تطبيق الموظف (تلقائياً عند رصد خطر) | لوحة المؤسسة + لوحة المالك | `orgCode`, `employeeId`, `employeeCode`, `employeeName`, `alertType` (`MOCK_LOCATION` / `DEVICE_MISMATCH`), `severity` (`high`), `status` (`pending`), `isResolved`, `description`, `latitude`, `longitude`, `deviceId`, `deviceModel`, `timestamp` |

> **ملاحظة حول Firebase Authentication:** يستخدم التطبيق صيغة بريد موحد خلف الكواليس للموظفين هي:  
> `${employeeCode}@${orgCode}.prismtrust.sa` (بأحرف صغيرة) لكي يتطابق مع ما تنشئه لوحة الـ HR عبر Firebase Auth.

---

## 4. كيف تتم العمليات والتواصل بين المنصات الثلاث خطوة بخطوة (End-to-End Workflows)

### العملية الأولى: تسجيل مؤسسة جديدة وتفعيلها (المالك ➔ المؤسسة ➔ الموظف)
1. يدخل **مالك النظام** إلى لوحته وينشئ وثيقة للمؤسسة في `Organizations` بكود فريد مثل `SABA-UNIV`، ويحدد نوع الترخيص (`isLifetime` أو `subscriptionEnd`) ويفعّل الميزات في `features`.
2. يدخل **مدير الموارد البشرية (HR)** للوحة المؤسسة بنفس كود المنشأة: يحدد إحداثيات المقر ونصف القطر على الخريطة، ويضيف الفروع، وأوقات الدوام (`workStartTime`, `gracePeriodMinutes`)، ويضيف الموظفين وجداول ساعاتهم في `employees`.
3. عند فتح **الموظف** لتطبيق الأندرويد وكتابة كود `SABA-UNIV`: يستعلم التطبيق من `Organizations`/`organizations`، يقرأ الاسم والشعار واللون، ويتحقق من صلاحية الاشتراك. إذا أوقف المالك الاشتراك، يرفض التطبيق الدخول برسالة فورية: *"اشتراك هذه المؤسسة موقوف حالياً من قِبل مالك النظام"*.

### العملية الثانية: تسجيل الدخول وقفل بصمة الجهاز (`Device Binding`)
1. يُدخل الموظف رقمه الوظيفي وكلمة المرور. يتحقق التطبيق من وجود الموظف في `employees` (أو داخل المجموعة الفرعية للمؤسسة) وأن حسابه `نشط`.
2. يفحص التطبيق حقل `boundDeviceId`:
   * **إذا كان فارغاً أو `"RESET"` أو تم تعطيل القفل الصارم:** يكتب التطبيق معرّف الهاتف الحالي (`ANDROID_ID`) واسم الموديل في وثيقة الموظف تلقائياً، ويرتبط الحساب بهذا الهاتف للأبد.
   * **إذا كان مقترناً بجهاز آخر مختلف:** يمنع التطبيق الدخول فوراً ويرسل وثيقة إلى `security_alerts` بنوع `DEVICE_MISMATCH` لتظهر لدى الـ HR، ولا يُفتح الحساب على الهاتف الجديد إلا بعد ضغط الـ HR على **"فك اقتران الجهاز"** من لوحة الويب.

### العملية الثالثة: دورة تسجيل الحضور والانصراف (التحقق المزدوج والبث اللحظي)
1. يفتح الموظف الشاشة الرئيسية؛ يعمل مستمعون لحظيون (`SnapshotListeners`) لجلب أحدث إحداثيات الفروع وأوقات العمل.
2. يضغط الموظف زر البصمة ➔ يستدعي التطبيق `verifyGeofenceBeforeBiometrics`:
   * يطلب أحدث موقع GPS حقيقي عبر `FusedLocationProviderClient`.
   * **فحص التزييف:** إذا تبيّن أن `isMock == true`، يمنع فتح البصمة فوراً ويرسل إنذار `MOCK_LOCATION` مع الإحداثيات المزيفة إلى `security_alerts`.
   * **فحص المسافة:** يحسب المسافة إلى المقر/الفرع المختار؛ إذا كانت أكبر من `geofenceRadius` يمنع فتح البصمة ويعرض المسافة المتبقية.
3. بعد اجتياز الـ GPS، يفتح التطبيق نافذة البصمة البيومترية (`BiometricPrompt`).
4. عند نجاح البصمة:
   * يحدد التطبيق هل الحركة **حضور (`CHECK_IN`)** أم **انصراف (`CHECK_OUT`)** ورقم الفترة (`sessionNumber`).
   * يحسب التأخير بالدقائق مقارنة بوقت بدء الدوام وفترة السماح.
   * يرسل السجل الموحد إلى `attendance_records` و`attendance` و`attendance_logs` في Firestore + يحفظ نسخة في قاعدة **Room** المحلية.
   * يظهر السجل **فوراً في نفس اللحظة** في جدول البث الحي على لوحة تحكم الموارد البشرية.

### العملية الرابعة: دورة الطلبات الإدارية والإشعارات والتعاميم
1. **من الموظف إلى المؤسسة:** يرسل الموظف طلب إجازة أو عذر تأخير من تبويب الطلبات ➔ يُكتب في `leave_requests` بحالة `pending`.
2. **من المؤسسة إلى الموظف:** يراجع الـ HR الطلب على الويب ويغير حالته إلى `approved` أو `rejected` مع كتابة `adminNote`.
3. **الاستجابة التلقائية في هاتف الموظف:** يلتقط `requestsListener` التعديل لحظياً، ويولّد التطبيق تلقائياً إشعاراً داخل مركز الإشعارات ويطلقه كـ **إشعار أندرويد رسمي في شريط النظام الأعلى** عبر `SystemNotificationHelper` (وينطبق نفس الأمر على تعاميم `announcements` والرسائل الشخصية في `notifications` وتنبيهات بداية ونهاية الوردية المشتقة من `weeklySchedule`).
