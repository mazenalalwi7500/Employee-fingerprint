package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LocationManagerUtils
import com.example.data.local.AppDatabase
import com.example.data.model.*
import com.example.util.SystemNotificationHelper
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.*

enum class VerificationState {
    IDLE, SCANNING_BIOMETRICS, CHECKING_GEOFENCE, SUCCESS, ERROR
}

data class CloudBranchLocation(
    val id: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int
)

data class WorkShiftItem(
    val id: String,
    val name: String,
    val startTime: String,
    val endTime: String
)

data class DayWorkSchedule(
    val dayKey: String, // "saturday", "sunday", "monday", "tuesday", "wednesday", "thursday", "friday"
    val dayNameAr: String, // "السبت", "الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة"
    val dayNameEn: String, // "Saturday", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday"
    val isWorkday: Boolean, // true if work day, false if holiday/عطلة
    val startTime: String, // "08:00 AM"
    val endTime: String, // "12:00 PM"
    val hoursCount: Int = 4, // 4 ساعات
    val shiftName: String = "الفترة الصباحية"
)

fun getDefaultAcademicSchedule(): List<DayWorkSchedule> = listOf(
    DayWorkSchedule(
        dayKey = "saturday",
        dayNameAr = "السبت",
        dayNameEn = "Saturday",
        isWorkday = true,
        startTime = "08:00 AM",
        endTime = "12:00 PM",
        hoursCount = 4,
        shiftName = "الفترة الصباحية"
    ),
    DayWorkSchedule(
        dayKey = "sunday",
        dayNameAr = "الأحد",
        dayNameEn = "Sunday",
        isWorkday = false,
        startTime = "--:--",
        endTime = "--:--",
        hoursCount = 0,
        shiftName = "عطلة"
    ),
    DayWorkSchedule(
        dayKey = "monday",
        dayNameAr = "الإثنين",
        dayNameEn = "Monday",
        isWorkday = true,
        startTime = "08:00 AM",
        endTime = "12:00 PM",
        hoursCount = 4,
        shiftName = "الفترة الصباحية"
    ),
    DayWorkSchedule(
        dayKey = "tuesday",
        dayNameAr = "الثلاثاء",
        dayNameEn = "Tuesday",
        isWorkday = false,
        startTime = "--:--",
        endTime = "--:--",
        hoursCount = 0,
        shiftName = "عطلة"
    ),
    DayWorkSchedule(
        dayKey = "wednesday",
        dayNameAr = "الأربعاء",
        dayNameEn = "Wednesday",
        isWorkday = true,
        startTime = "08:00 AM",
        endTime = "12:00 PM",
        hoursCount = 4,
        shiftName = "الفترة الصباحية"
    ),
    DayWorkSchedule(
        dayKey = "thursday",
        dayNameAr = "الخميس",
        dayNameEn = "Thursday",
        isWorkday = false,
        startTime = "--:--",
        endTime = "--:--",
        hoursCount = 0,
        shiftName = "عطلة"
    ),
    DayWorkSchedule(
        dayKey = "friday",
        dayNameAr = "الجمعة",
        dayNameEn = "Friday",
        isWorkday = false,
        startTime = "--:--",
        endTime = "--:--",
        hoursCount = 0,
        shiftName = "عطلة"
    )
)

fun getShortEmployeeName(fullName: String): String {
    val trimmed = fullName.trim()
    if (trimmed.isBlank()) return "الموظف"
    val clean = trimmed.replace(Regex("^(م\\.|د\\.|أ\\.|مهندس|دكتور|أستاذ)\\s*"), "").trim()
    val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts[0]} ${parts[1]}"
        parts.isNotEmpty() -> parts[0]
        else -> "الموظف"
    }
}

fun formatDisplayTimeAr(time: String): String {
    val trimmed = time.trim()
    if (trimmed.isBlank() || trimmed == "--:--") return "--:--"
    if (trimmed.contains("AM", ignoreCase = true)) {
        val clean = trimmed.replace(Regex("(?i)AM"), "").trim()
        return "$clean ص"
    }
    if (trimmed.contains("PM", ignoreCase = true)) {
        val clean = trimmed.replace(Regex("(?i)PM"), "").trim()
        return "$clean م"
    }
    if (trimmed.contains("ص") || trimmed.contains("م")) return trimmed
    val parts = trimmed.split(":")
    if (parts.size >= 2) {
        val h = parts[0].toIntOrNull() ?: 8
        val m = parts[1]
        return if (h < 12) {
            val displayH = if (h == 0) 12 else h
            String.format(Locale.US, "%02d:%s ص", displayH, m)
        } else {
            val displayH = if (h == 12) 12 else h - 12
            String.format(Locale.US, "%02d:%s م", displayH, m)
        }
    }
    return trimmed
}

fun getTodayDayKey(): String {
    val cal = Calendar.getInstance()
    return when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.SATURDAY -> "saturday"
        Calendar.SUNDAY -> "sunday"
        Calendar.MONDAY -> "monday"
        Calendar.TUESDAY -> "tuesday"
        Calendar.WEDNESDAY -> "wednesday"
        Calendar.THURSDAY -> "thursday"
        Calendar.FRIDAY -> "friday"
        else -> "saturday"
    }
}

fun parseWeeklyScheduleFlexible(raw: Any?): List<DayWorkSchedule> {
    if (raw == null) return emptyList()
    val defaultList = getDefaultAcademicSchedule()
    val defaultMap = defaultList.associateBy { it.dayKey }.toMutableMap()

    fun updateDay(key: String, map: Map<*, *>) {
        val normalizedKey = when (key.lowercase()) {
            "sat", "saturday", "السبت" -> "saturday"
            "sun", "sunday", "الأحد", "الاحد" -> "sunday"
            "mon", "monday", "الإثنين", "الاثنين" -> "monday"
            "tue", "tues", "tuesday", "الثلاثاء" -> "tuesday"
            "wed", "wednesday", "الأربعاء", "الاربعاء" -> "wednesday"
            "thu", "thursday", "الخميس" -> "thursday"
            "fri", "friday", "الجمعة" -> "friday"
            else -> key.lowercase()
        }
        val existing = defaultMap[normalizedKey] ?: return
        val enabled = (map["enabled"] as? Boolean)
            ?: (map["isWorkday"] as? Boolean)
            ?: (map["active"] as? Boolean)
            ?: (map["status"]?.toString()?.contains("مفعل") == true)
            ?: existing.isWorkday
        val start = map["startTime"]?.toString() ?: map["start"]?.toString() ?: existing.startTime
        val end = map["endTime"]?.toString() ?: map["end"]?.toString() ?: existing.endTime
        val hours = (map["hours"] as? Number)?.toInt()
            ?: (map["hoursCount"] as? Number)?.toInt()
            ?: if (enabled) 4 else 0
        val shiftName = map["shiftName"]?.toString() ?: map["period"]?.toString() ?: if (enabled) "الفترة الصباحية" else "عطلة"

        defaultMap[normalizedKey] = existing.copy(
            isWorkday = enabled,
            startTime = if (enabled) start else "--:--",
            endTime = if (enabled) end else "--:--",
            hoursCount = hours,
            shiftName = shiftName
        )
    }

    if (raw is List<*>) {
        raw.forEach { item ->
            val m = item as? Map<*, *> ?: return@forEach
            val dayKey = m["day"]?.toString()
                ?: m["dayKey"]?.toString()
                ?: m["dayNameEn"]?.toString()
                ?: m["dayNameAr"]?.toString()
                ?: ""
            if (dayKey.isNotBlank()) {
                updateDay(dayKey, m)
            }
        }
    } else if (raw is Map<*, *>) {
        raw.forEach { (k, v) ->
            val m = v as? Map<*, *> ?: return@forEach
            updateDay(k.toString(), m)
        }
    }

    // Return in Saturday -> Friday order
    return listOf("saturday", "sunday", "monday", "tuesday", "wednesday", "thursday", "friday").mapNotNull {
        defaultMap[it]
    }
}

data class EmployeeRequestItem(
    val id: String,
    val requestType: String, // "إجازة", "مهمة عمل خارجية", "عذر تأخير"
    val date: String,
    val reason: String,
    val status: String, // "قيد المراجعة", "مقبول", "مرفوض"
    val adminNote: String = ""
)

data class EmployeeNotificationItem(
    val id: String,
    val title: String,
    val message: String,
    val sender: String,
    val timestamp: String,
    val type: String, // "personal", "leave_update", "announcement", "shift_reminder"
    val isRead: Boolean = false,
    val isUrgent: Boolean = false
)

data class PunchFeedbackGreeting(
    val id: Long = System.currentTimeMillis(),
    val isCheckOut: Boolean,
    val employeeFullName: String,
    val orgName: String,
    val branchName: String,
    val timeStr: String,
    val shiftTitle: String,
    val isLate: Boolean = false,
    val lateMinutes: Int = 0,
    val headline: String,
    val warmMessage: String
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val currentDeviceId: String = Settings.Secure.getString(
        application.contentResolver,
        Settings.Secure.ANDROID_ID
    ) ?: "UNKNOWN"
    val currentDeviceModel: String = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    private val db = AppDatabase.getDatabase(application)
    private val firestore = FirebaseFirestore.getInstance()
    private val sharedPrefs = application.getSharedPreferences("prism_trust_prefs", Context.MODE_PRIVATE)

    private var orgCapitalListener: ListenerRegistration? = null
    private var orgLowerListener: ListenerRegistration? = null
    private var latestCapitalOrgDoc: DocumentSnapshot? = null
    private var latestLowerOrgDoc: DocumentSnapshot? = null
    private var branchesListener: ListenerRegistration? = null
    private var announcementsListener: ListenerRegistration? = null
    private var attendanceListener: ListenerRegistration? = null
    private var requestsListener: ListenerRegistration? = null
    private var employeeProfileListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null

    val employeeShifts = MutableStateFlow<List<WorkShiftItem>>(emptyList())
    val employeeWeeklySchedule = MutableStateFlow<List<DayWorkSchedule>>(getDefaultAcademicSchedule())
    val employeeWorkSystem = MutableStateFlow("نظام الساعات ( 12 س / أسبوعياً )")
    val todayCompletedSessionsCount = MutableStateFlow(0)

    private val _firestoreNotifications = MutableStateFlow<List<EmployeeNotificationItem>>(emptyList())
    private val _readNotificationIds = MutableStateFlow<Set<String>>(emptySet())

    val organizations: StateFlow<List<OrganizationEntity>> = db.organizationDao().getAllOrganizations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employees: StateFlow<List<EmployeeEntity>> = db.employeeDao().getAllEmployees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allLocalAttendanceRecords: StateFlow<List<AttendanceRecordEntity>> = db.attendanceDao().getAllAttendanceRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cloudAttendanceRecords = MutableStateFlow<List<AttendanceRecordEntity>>(emptyList())

    val loggedInEmployeeName = MutableStateFlow("")
    val loggedInEmployeeCode = MutableStateFlow("")

    // يعرض فقط سجلات الموظف المسجل دخوله حالياً (من السحابة + الكاش المحلي) بدون أي سجلات تجريبية لموظفين آخرين
    val attendanceRecords: StateFlow<List<AttendanceRecordEntity>> = combine(
        _cloudAttendanceRecords,
        allLocalAttendanceRecords,
        loggedInEmployeeCode
    ) { cloudList, localList, empCode ->
        val filteredLocal = if (empCode.isNotBlank()) {
            localList.filter { it.employeeCode.equals(empCode, ignoreCase = true) }
        } else {
            emptyList()
        }
        if (cloudList.isNotEmpty()) {
            val cloudKeys = cloudList.map { "${it.date}_${it.checkInTime}" }.toSet()
            val unsyncedLocal = filteredLocal.filter { "${it.date}_${it.checkInTime}" !in cloudKeys }
            cloudList + unsyncedLocal
        } else {
            filteredLocal
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Selection State
    private val _selectedOrg = MutableStateFlow<OrganizationEntity?>(null)
    val selectedOrg: StateFlow<OrganizationEntity?> = _selectedOrg.asStateFlow()

    // Attendance Punching State
    private val _verificationState = MutableStateFlow(VerificationState.IDLE)
    val verificationState: StateFlow<VerificationState> = _verificationState.asStateFlow()

    private val _verificationMessage = MutableStateFlow("")
    val verificationMessage: StateFlow<String> = _verificationMessage.asStateFlow()

    private val _punchFeedbackGreeting = MutableStateFlow<PunchFeedbackGreeting?>(null)
    val punchFeedbackGreeting: StateFlow<PunchFeedbackGreeting?> = _punchFeedbackGreeting.asStateFlow()

    fun dismissPunchFeedbackGreeting() {
        _punchFeedbackGreeting.value = null
    }

    private val _isMockLocationDetected = MutableStateFlow(false)
    val isMockLocationDetected: StateFlow<Boolean> = _isMockLocationDetected.asStateFlow()

    // Real GPS / Location State
    private val _branchLat = MutableStateFlow(15.350000)
    val branchLat: StateFlow<Double> = _branchLat.asStateFlow()

    private val _branchLng = MutableStateFlow(44.200000)
    val branchLng: StateFlow<Double> = _branchLng.asStateFlow()

    private val _deviceLat = MutableStateFlow(15.350250)
    val deviceLat: StateFlow<Double> = _deviceLat.asStateFlow()

    private val _deviceLng = MutableStateFlow(44.200180)
    val deviceLng: StateFlow<Double> = _deviceLng.asStateFlow()

    private val _geofenceRadiusMeters = MutableStateFlow(300)
    val geofenceRadiusMeters: StateFlow<Int> = _geofenceRadiusMeters.asStateFlow()

    private val _simulatedDistanceMeters = MutableStateFlow(
        calculateDistanceMeters(15.350000, 44.200000, 15.350250, 44.200180)
    )
    val simulatedDistanceMeters: StateFlow<Int> = _simulatedDistanceMeters.asStateFlow()

    private val _isCheckedIn = MutableStateFlow(false)
    val isCheckedIn: StateFlow<Boolean> = _isCheckedIn.asStateFlow()

    // Multi-Branch & White-Label Tenant Branding State
    val joinCodeInput = MutableStateFlow("")
    val joinedOrgCode = MutableStateFlow("")
    val joinedOrgName = MutableStateFlow("")
    val joinedBranchName = MutableStateFlow("المقر الرئيسي")
    val activeOrgType = MutableStateFlow("")
    val activeOrgBadge = MutableStateFlow("منظومة التوثيق البيومتري والجغرافي")
    val orgPrimaryColorHex = MutableStateFlow<String?>(null)
    val orgLogoBase64 = MutableStateFlow<String?>(null)
    val orgSubscriptionEnd = MutableStateFlow("")
    val orgIsLifetime = MutableStateFlow(false)
    val orgIsActive = MutableStateFlow(true)
    val orgAnnouncement = MutableStateFlow("")
    val workScheduleText = MutableStateFlow("08:00 ص - 04:00 م")
    val orgWorkStartTime = MutableStateFlow("08:00")
    val orgWorkEndTime = MutableStateFlow("16:00")
    val orgGracePeriodMinutes = MutableStateFlow(15)

    // Feature Flags controlled by System Owner (Master Admin)
    val featureAllowLeaveRequests = MutableStateFlow(true)
    val featureAllowMultipleLocations = MutableStateFlow(true)
    val featureStrictDeviceBinding = MutableStateFlow(true)
    val featureAllowAnnouncements = MutableStateFlow(true)

    private val _orgBranches = MutableStateFlow<List<CloudBranchLocation>>(emptyList())
    val orgBranches: StateFlow<List<CloudBranchLocation>> = _orgBranches.asStateFlow()

    private val _selectedBranchId = MutableStateFlow<String?>(null)
    val selectedBranchId: StateFlow<String?> = _selectedBranchId.asStateFlow()

    // Employee Requests (Leaves / Excuses / External Missions)
    private val _employeeRequests = MutableStateFlow<List<EmployeeRequestItem>>(emptyList())
    val employeeRequests: StateFlow<List<EmployeeRequestItem>> = _employeeRequests.asStateFlow()

    private val _requestSubmissionMessage = MutableStateFlow("")
    val requestSubmissionMessage: StateFlow<String> = _requestSubmissionMessage.asStateFlow()

    // Dedicated Employee Notifications (Personal & Organization-wide)
    val employeeNotifications: StateFlow<List<EmployeeNotificationItem>> = combine(
        _firestoreNotifications,
        _employeeRequests,
        employeeShifts,
        employeeWeeklySchedule,
        combine(_readNotificationIds, joinedOrgName, loggedInEmployeeName) { readIds, orgName, empName ->
            Triple(readIds, orgName, empName)
        }
    ) { fsNotifs, reqs, shifts, weeklySchedule, (readIds, orgName, empFullName) ->
        val list = mutableListOf<EmployeeNotificationItem>()
        val actualOrgName = orgName.ifBlank { joinedOrgCode.value.ifBlank { "مؤسستك" } }
        val shortName = getShortEmployeeName(empFullName.ifBlank { "زميلنا العزيز" })
        val todayKey = getTodayDayKey()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        // 1. FireStore direct personal messages and announcements
        fsNotifs.forEach { notif ->
            list.add(notif.copy(isRead = readIds.contains(notif.id) || notif.isRead))
        }

        // 2. Synthesized request status notifications (from leave/excuse requests approved or rejected in web dashboard)
        reqs.forEach { req ->
            val reqTypeLabel = if (req.requestType.contains("إجازة") || req.requestType.contains("اجازة")) "الإجازة" else req.requestType
            if (req.status == "مقبول" || req.status == "معتمد") {
                val notifId = "req_approved_${req.id}"
                val title = "اعتماد طلب $reqTypeLabel"
                val message = "تم قبول طلب $reqTypeLabel المقدم بتاريخ (${req.date}) بنجاح من قبل $actualOrgName." +
                        if (req.adminNote.isNotBlank()) " ملاحظة: ${req.adminNote}" else ""
                list.add(
                    EmployeeNotificationItem(
                        id = notifId,
                        title = title,
                        message = message,
                        sender = actualOrgName,
                        timestamp = req.date,
                        type = "leave_update",
                        isRead = readIds.contains(notifId),
                        isUrgent = false
                    )
                )
            } else if (req.status == "مرفوض") {
                val notifId = "req_rejected_${req.id}"
                val title = "تنبيه بشأن طلب $reqTypeLabel"
                val message = "تم رفض طلب $reqTypeLabel المقدم بتاريخ (${req.date}) من قبل $actualOrgName." +
                        if (req.adminNote.isNotBlank()) " السبب: ${req.adminNote}" else ""
                list.add(
                    EmployeeNotificationItem(
                        id = notifId,
                        title = title,
                        message = message,
                        sender = actualOrgName,
                        timestamp = req.date,
                        type = "leave_update",
                        isRead = readIds.contains(notifId),
                        isUrgent = false
                    )
                )
            }
        }

        // 3. Personalized Daily Shift & Work Schedule Notifications (بناءً على جدول الساعات المعتمد للموظف من المؤسسة)
        val todaySchedule = weeklySchedule.find { it.dayKey.equals(todayKey, ignoreCase = true) }
            ?: weeklySchedule.firstOrNull { it.isWorkday }
            ?: DayWorkSchedule(todayKey, "السبت", "Saturday", true, "08:00 AM", "12:00 PM", 4, "الفترة الصباحية")

        if (todaySchedule.isWorkday) {
            val shiftPeriodName = shifts.firstOrNull()?.name ?: todaySchedule.shiftName
            val shiftStartTime = formatDisplayTimeAr(shifts.firstOrNull()?.startTime ?: todaySchedule.startTime)
            val shiftEndTime = formatDisplayTimeAr(shifts.firstOrNull()?.endTime ?: todaySchedule.endTime)

            // إشعار بدء الدوام الميداني
            val startNotifId = "shift_start_today_${todayIso}_${todaySchedule.dayKey}"
            list.add(
                EmployeeNotificationItem(
                    id = startNotifId,
                    title = "تذكير بموعد الدوام • $actualOrgName",
                    message = "تذكير زميلي الفاضل $shortName اليوم ${todaySchedule.dayNameAr} بدأ فترتك ($shiftPeriodName) في تمام الساعة $shiftStartTime لدى $actualOrgName. يُرجى التواجد لتسجيل بصمة الحضور.",
                    sender = actualOrgName,
                    timestamp = "اليوم $shiftStartTime",
                    type = "shift_reminder",
                    isRead = readIds.contains(startNotifId),
                    isUrgent = false
                )
            )

            // إشعار انتهاء فترة العمل والانصراف
            val endNotifId = "shift_end_today_${todayIso}_${todaySchedule.dayKey}"
            list.add(
                EmployeeNotificationItem(
                    id = endNotifId,
                    title = "انتهاء فترة العمل • $actualOrgName",
                    message = "انتهت فترة عملك، شكراً لك على تواجدك وعملك الجاد لدى $actualOrgName، نرجو عدم نسيان تأكيد بصمة الانصراف.",
                    sender = actualOrgName,
                    timestamp = "اليوم $shiftEndTime",
                    type = "shift_reminder",
                    isRead = readIds.contains(endNotifId),
                    isUrgent = false
                )
            )
        } else {
            // إشعار العطلة والراحة الأسبوعية
            val holidayNotifId = "shift_holiday_today_${todayIso}_${todaySchedule.dayKey}"
            list.add(
                EmployeeNotificationItem(
                    id = holidayNotifId,
                    title = "جدول الدوام • يوم راحة أسبوعية",
                    message = "طاب يومك زميلي الفاضل $shortName، اليوم ${todaySchedule.dayNameAr} عطلة رسمية ومسجل كيوم راحة أسبوعية لدى $actualOrgName.",
                    sender = actualOrgName,
                    timestamp = "اليوم",
                    type = "shift_reminder",
                    isRead = readIds.contains(holidayNotifId),
                    isUrgent = false
                )
            )
        }

        list.sortedByDescending { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotificationsCount: StateFlow<Int> = employeeNotifications.map { list ->
        list.count { !it.isRead }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _postedSystemNotificationIds = mutableSetOf<String>()

    init {
        // إنشاء قناة الإشعارات الخاصة بالتطبيق
        SystemNotificationHelper.createNotificationChannel(application)

        // رصد الإشعارات والقرارات الإدارية وعرضها كإشعار نظام حي في أعلى شاشة الهاتف
        viewModelScope.launch {
            employeeNotifications.collect { items ->
                items.forEach { item ->
                    if (!item.isRead && !_postedSystemNotificationIds.contains(item.id)) {
                        _postedSystemNotificationIds.add(item.id)
                        val numericId = (item.id.hashCode() and 0x7FFFFFFF) % 1000000
                        SystemNotificationHelper.showSystemNotification(
                            context = application,
                            notificationId = numericId,
                            title = item.title,
                            message = item.message,
                            subText = item.sender
                        )
                    }
                }
            }
        }
    }

    // إشعار تجريبي فوري لبدء الدوام الصباحي وفق طلب المستخدم
    fun triggerShiftStartTestNotification() {
        val currentOrg = joinedOrgName.value.ifBlank { joinedOrgCode.value.ifBlank { "مؤسستك" } }
        val shortName = getShortEmployeeName(loggedInEmployeeName.value.ifBlank { "زميلنا العزيز" })
        val todayKey = getTodayDayKey()
        val schedule = employeeWeeklySchedule.value.find { it.dayKey.equals(todayKey, ignoreCase = true) }
            ?: employeeWeeklySchedule.value.firstOrNull { it.isWorkday }
            ?: DayWorkSchedule(todayKey, "السبت", "Saturday", true, "08:00 AM", "12:00 PM", 4, "الفترة الصباحية")
        val startTime = formatDisplayTimeAr(schedule.startTime)

        SystemNotificationHelper.showSystemNotification(
            context = getApplication(),
            notificationId = 10101,
            title = "تذكير بموعد الدوام • $currentOrg",
            message = "تذكير زميلي الفاضل $shortName اليوم ${schedule.dayNameAr} بدأ فترتك (${schedule.shiftName}) في تمام الساعة $startTime لدى $currentOrg. يُرجى التواجد لتسجيل بصمة الحضور.",
            subText = currentOrg
        )
    }

    // إشعار تجريبي فوري لانتهاء فترة العمل والانصراف
    fun triggerShiftEndTestNotification() {
        val currentOrg = joinedOrgName.value.ifBlank { joinedOrgCode.value.ifBlank { "مؤسستك" } }
        SystemNotificationHelper.showSystemNotification(
            context = getApplication(),
            notificationId = 10102,
            title = "انتهاء فترة العمل • $currentOrg",
            message = "انتهت فترة عملك، شكراً لك على تواجدك وعملك الجاد لدى $currentOrg، نرجو عدم نسيان تأكيد بصمة الانصراف.",
            subText = currentOrg
        )
    }

    // إشعار تجريبي فوري لاعتماد الإجازة
    fun triggerLeaveApprovalTestNotification() {
        val currentOrg = joinedOrgName.value.ifBlank { joinedOrgCode.value.ifBlank { "مؤسستك" } }
        val testId = (System.currentTimeMillis() % 100000).toInt()
        SystemNotificationHelper.showSystemNotification(
            context = getApplication(),
            notificationId = testId,
            title = "اعتماد طلب الإجازة",
            message = "تم قبول طلب الإجازة المقدم بنجاح من قبل $currentOrg.",
            subText = currentOrg
        )
    }

    fun triggerTestSystemNotification() {
        triggerShiftStartTestNotification()
    }

    fun markNotificationAsRead(id: String) {
        _readNotificationIds.value = _readNotificationIds.value + id
    }

    fun markAllNotificationsAsRead() {
        val allIds = employeeNotifications.value.map { it.id }.toSet()
        _readNotificationIds.value = _readNotificationIds.value + allIds
    }

    private fun readDoubleFlexible(mapOrDoc: Any?, vararg keys: String): Double? {
        for (key in keys) {
            val raw = when (mapOrDoc) {
                is DocumentSnapshot -> mapOrDoc.get(key)
                is Map<*, *> -> mapOrDoc[key]
                else -> null
            }
            when (raw) {
                is Number -> return raw.toDouble()
                is String -> raw.toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun readStringFlexible(mapOrDoc: Any?, vararg keys: String): String? {
        for (key in keys) {
            val raw = when (mapOrDoc) {
                is DocumentSnapshot -> mapOrDoc.get(key)
                is Map<*, *> -> mapOrDoc[key]
                else -> null
            }
            if (raw is String && raw.isNotBlank()) return raw.trim()
        }
        return null
    }

    fun setOrganizationByCode(code: String, empName: String = "", empCode: String = "") {
        val trimmedCode = code.trim().uppercase()
        if (trimmedCode.isBlank()) return

        joinedOrgCode.value = trimmedCode
        val cachedOrgName = sharedPrefs.getString("orgName", "") ?: ""
        if (cachedOrgName.isNotBlank() && joinedOrgName.value.isBlank()) {
            joinedOrgName.value = cachedOrgName
        }
        if (empName.isNotBlank()) loggedInEmployeeName.value = empName
        if (empCode.isNotBlank()) loggedInEmployeeCode.value = empCode

        viewModelScope.launch {
            // الاستماع المتزامن لكلتا المجموعتين Organizations (لوحة المالك) و organizations (لوحة الموارد البشرية) ودمج حقولهما لحظياً
            try {
                suspend fun resolveDocId(collectionName: String): String {
                    try {
                        val directDoc = firestore.collection(collectionName).document(trimmedCode).get().await()
                        if (directDoc.exists()) return directDoc.id
                        for (field in listOf("orgCode", "code", "joinCode")) {
                            val q = firestore.collection(collectionName).whereEqualTo(field, trimmedCode).limit(1).get().await()
                            if (!q.isEmpty) return q.documents.first().id
                        }
                    } catch (_: Exception) {
                    }
                    return trimmedCode
                }

                val capitalDocId = resolveDocId("Organizations")
                val lowerDocId = resolveDocId("organizations")

                latestCapitalOrgDoc = null
                latestLowerOrgDoc = null

                orgCapitalListener?.remove()
                orgCapitalListener = firestore.collection("Organizations").document(capitalDocId)
                    .addSnapshotListener { snapshot, error ->
                        if (error == null) {
                            latestCapitalOrgDoc = snapshot?.takeIf { it.exists() }
                            applyMergedOrganizationSnapshots(latestCapitalOrgDoc, latestLowerOrgDoc, trimmedCode)
                        }
                    }

                orgLowerListener?.remove()
                orgLowerListener = firestore.collection("organizations").document(lowerDocId)
                    .addSnapshotListener { snapshot, error ->
                        if (error == null) {
                            latestLowerOrgDoc = snapshot?.takeIf { it.exists() }
                            applyMergedOrganizationSnapshots(latestCapitalOrgDoc, latestLowerOrgDoc, trimmedCode)
                        }
                    }

                // الاستماع للفروع المتعددة إذا كانت المؤسسة لديها عدة فروع في مجموعة branches
                branchesListener?.remove()
                branchesListener = firestore.collection("branches")
                    .whereEqualTo("orgCode", trimmedCode)
                    .addSnapshotListener { querySnapshot, _ ->
                        if (querySnapshot != null && !querySnapshot.isEmpty) {
                            val dynamicBranches = querySnapshot.documents.mapNotNull { doc ->
                                val lat = readDoubleFlexible(doc, "latitude", "lat") ?: return@mapNotNull null
                                val lng = readDoubleFlexible(doc, "longitude", "lng") ?: return@mapNotNull null
                                val rad = readDoubleFlexible(doc, "radiusMeters", "radius")?.toInt() ?: 300
                                val bName = readStringFlexible(doc, "name", "locationName", "branchName", "title") ?: "فرع معتمد"
                                val bAddr = readStringFlexible(doc, "address", "description") ?: bName
                                CloudBranchLocation(
                                    id = doc.id,
                                    name = bName,
                                    address = bAddr,
                                    latitude = lat,
                                    longitude = lng,
                                    radiusMeters = rad
                                )
                            }
                            if (dynamicBranches.isNotEmpty()) {
                                mergeAndSelectNearestBranch(dynamicBranches)
                            }
                        }
                    }

                // الاستماع للتعاميم الإدارية في مجموعة announcements الخاصة بالمؤسسة
                announcementsListener?.remove()
                announcementsListener = firestore.collection("announcements")
                    .whereEqualTo("orgCode", trimmedCode)
                    .addSnapshotListener { querySnapshot, _ ->
                        if (!featureAllowAnnouncements.value) {
                            orgAnnouncement.value = ""
                            return@addSnapshotListener
                        }
                        if (querySnapshot != null && !querySnapshot.isEmpty) {
                            val latestDoc = querySnapshot.documents.lastOrNull()
                            if (latestDoc != null) {
                                val title = readStringFlexible(latestDoc, "title", "subject") ?: ""
                                val msg = readStringFlexible(latestDoc, "message", "content", "body", "text") ?: ""
                                val combined = if (title.isNotBlank() && msg.isNotBlank()) "$title: $msg" else (msg.ifBlank { title })
                                if (combined.isNotBlank()) {
                                    orgAnnouncement.value = combined
                                }
                            }
                        }
                    }

                // الاستماع لسجل حضور الموظف الحقيقي والملف الشخصي والفترات من Firestore
                if (empCode.isNotBlank()) {
                    listenToEmployeeAttendance(empCode.trim().uppercase(), trimmedCode)
                    listenToEmployeeRequests(empCode.trim().uppercase(), trimmedCode)
                    listenToEmployeeProfile(empCode.trim().uppercase(), trimmedCode)
                    listenToEmployeeNotifications(empCode.trim().uppercase(), trimmedCode)
                }

                // تحديث موقع الـ GPS الفعلي فور الدخول
                fetchRealLocation()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun applyMergedOrganizationSnapshots(
        capitalDoc: DocumentSnapshot?,
        lowerDoc: DocumentSnapshot?,
        fallbackCode: String
    ) {
        val docs = listOfNotNull(capitalDoc, lowerDoc)
        if (docs.isEmpty()) return

        fun readStrFromDocs(vararg keys: String): String? =
            docs.firstNotNullOfOrNull { readStringFlexible(it, *keys) }

        fun readDblFromDocs(vararg keys: String): Double? =
            docs.firstNotNullOfOrNull { readDoubleFlexible(it, *keys) }

        val subMap = docs.firstNotNullOfOrNull { it.get("subscription") as? Map<*, *> }
        val featuresMap = docs.firstNotNullOfOrNull { it.get("features") as? Map<*, *> }

        val resolvedOrgName = readStrFromDocs("name", "orgName", "organizationName") ?: fallbackCode
        joinedOrgName.value = resolvedOrgName
        if (resolvedOrgName.isNotBlank() && resolvedOrgName != fallbackCode) {
            sharedPrefs.edit().putString("orgName", resolvedOrgName).apply()
        }
        activeOrgType.value = readStrFromDocs("orgType", "type", "category") ?: ""
        orgPrimaryColorHex.value = readStrFromDocs("themeColor", "primaryColor", "color")
        orgLogoBase64.value = readStrFromDocs("logo", "logoBase64", "logoUrl")

        val isLifetime = docs.firstNotNullOfOrNull { it.getBoolean("isLifetime") }
            ?: (subMap?.get("isLifetime") as? Boolean)
            ?: docs.any {
                val lt = (it.getString("licenseType") ?: it.getString("planType") ?: "").lowercase()
                lt == "lifetime" || lt.contains("مدى الحياة") || lt.contains("مملوك")
            } || ((subMap?.get("type") as? String ?: subMap?.get("planName") as? String ?: "").lowercase().let {
                it.contains("lifetime") || it.contains("مدى الحياة") || it.contains("مملوك")
            })
        orgIsLifetime.value = isLifetime

        val rawSubEnd = readStrFromDocs("subscriptionEnd")
            ?: readStringFlexible(subMap, "endDate", "subscriptionEnd")
            ?: ""
        orgSubscriptionEnd.value = if (isLifetime) {
            "ترخيص مدى الحياة (مملوك بالكامل)"
        } else {
            rawSubEnd
        }

        // قراءة التفعيلات والخواص الممنوحة للمؤسسة من مالك النظام (features)
        featureAllowLeaveRequests.value = (featuresMap?.get("allowLeaveRequests") as? Boolean)
            ?: docs.firstNotNullOfOrNull { it.getBoolean("allowLeaveRequests") }
            ?: true
        featureAllowMultipleLocations.value = (featuresMap?.get("allowMultipleLocations") as? Boolean)
            ?: docs.firstNotNullOfOrNull { it.getBoolean("allowMultipleLocations") }
            ?: true
        featureStrictDeviceBinding.value = (featuresMap?.get("strictDeviceBinding") as? Boolean)
            ?: docs.firstNotNullOfOrNull { it.getBoolean("strictDeviceBinding") }
            ?: true
        featureAllowAnnouncements.value = (featuresMap?.get("allowAnnouncements") as? Boolean)
            ?: docs.firstNotNullOfOrNull { it.getBoolean("allowAnnouncements") }
            ?: true

        val subStatus = readStringFlexible(subMap, "status")?.lowercase() ?: ""
        val docStatus = readStrFromDocs("status")?.lowercase() ?: ""
        val boolActive = docs.firstNotNullOfOrNull { it.getBoolean("isActive") } ?: true
        orgIsActive.value = boolActive && docStatus != "suspended" && subStatus != "suspended"

        val docAnnouncement = readStrFromDocs("announcement", "urgentAnnouncement", "notice", "broadcastMessage")
        val hasAnnouncementField = docs.any {
            it.contains("announcement") || it.contains("urgentAnnouncement") || it.contains("notice") || it.contains("broadcastMessage")
        }
        if (!featureAllowAnnouncements.value) {
            orgAnnouncement.value = ""
        } else if (!docAnnouncement.isNullOrBlank()) {
            orgAnnouncement.value = docAnnouncement
        } else if (hasAnnouncementField) {
            orgAnnouncement.value = ""
        }

        val start = readStrFromDocs("workStartTime", "startTime")
        val end = readStrFromDocs("workEndTime", "endTime")
        val grace = readDblFromDocs("gracePeriodMinutes", "gracePeriod", "lateGraceMinutes")?.toInt()
        if (grace != null && grace >= 0) {
            orgGracePeriodMinutes.value = grace
        }
        if (start != null) orgWorkStartTime.value = start
        if (end != null) orgWorkEndTime.value = end
        if (start != null && end != null) {
            workScheduleText.value = if (orgGracePeriodMinutes.value > 0) {
                "$start - $end (سماح ${orgGracePeriodMinutes.value} د)"
            } else {
                "$start - $end"
            }
        }

        // قراءة النطاق الجغرافي الرئيسي من أي من الوثيقتين (يدعم geofenceLat/geofenceLng والحقول المباشرة أو الكائن المتداخل geofence)
        val geofenceMap = docs.firstNotNullOfOrNull { it.get("geofence") as? Map<*, *> }
        val lat = readDblFromDocs("geofenceLat", "latitude", "lat")
            ?: readDoubleFlexible(geofenceMap, "geofenceLat", "latitude", "lat")
        val lng = readDblFromDocs("geofenceLng", "longitude", "lng")
            ?: readDoubleFlexible(geofenceMap, "geofenceLng", "longitude", "lng")
        val radius = (readDblFromDocs("geofenceRadius", "radiusMeters", "radius")
            ?: readDoubleFlexible(geofenceMap, "geofenceRadius", "radiusMeters", "radius"))?.toInt()
        val locName = readStrFromDocs("locationName", "branchName", "siteName", "geofenceName")
            ?: readStringFlexible(geofenceMap, "name", "locationName", "branchName")
            ?: "المقر الرئيسي - ${joinedOrgName.value}"

        val extractedBranches = mutableListOf<CloudBranchLocation>()
        if (lat != null && lng != null) {
            extractedBranches.add(
                CloudBranchLocation(
                    id = "MAIN_BRANCH",
                    name = locName,
                    address = readStrFromDocs("address", "locationAddress") ?: locName,
                    latitude = lat,
                    longitude = lng,
                    radiusMeters = radius ?: 300
                )
            )
        }

        // دعم مصفوفة الفروع داخل مستند المؤسسة (branches أو locations أو geofences) إذا كانت ميزة تعدد المواقع مفعلة
        if (featureAllowMultipleLocations.value) {
            val rawBranchesList = docs.firstNotNullOfOrNull {
                (it.get("branches") ?: it.get("locations") ?: it.get("geofences")) as? List<*>
            }
            rawBranchesList?.forEachIndexed { index, item ->
                val bMap = item as? Map<*, *> ?: return@forEachIndexed
                val bLat = readDoubleFlexible(bMap, "latitude", "lat") ?: return@forEachIndexed
                val bLng = readDoubleFlexible(bMap, "longitude", "lng") ?: return@forEachIndexed
                val bRad = readDoubleFlexible(bMap, "radiusMeters", "radius")?.toInt() ?: (radius ?: 300)
                val bName = readStringFlexible(bMap, "name", "locationName", "branchName") ?: "فرع #${index + 1}"
                val bAddr = readStringFlexible(bMap, "address", "description") ?: bName
                extractedBranches.add(
                    CloudBranchLocation(
                        id = "BRANCH_$index",
                        name = bName,
                        address = bAddr,
                        latitude = bLat,
                        longitude = bLng,
                        radiusMeters = bRad
                    )
                )
            }
        } else {
            // إذا تم إيقاف تعدد الفروع، نكتفي بالمقر الرئيسي فقط
            _orgBranches.value = extractedBranches.filter { it.id == "MAIN_BRANCH" }
        }

        if (extractedBranches.isNotEmpty()) {
            mergeAndSelectNearestBranch(extractedBranches)
        }
    }

    private fun mergeAndSelectNearestBranch(newBranches: List<CloudBranchLocation>) {
        val currentMap = if (featureAllowMultipleLocations.value) {
            _orgBranches.value.associateBy { it.id }.toMutableMap()
        } else {
            mutableMapOf()
        }
        newBranches.forEach { branch ->
            if (featureAllowMultipleLocations.value || branch.id == "MAIN_BRANCH" || currentMap.isEmpty()) {
                currentMap[branch.id] = branch
            }
        }
        val allBranches = currentMap.values.toList()
        _orgBranches.value = allBranches

        // اختيار الفرع المحدد من قِبل الموظف أو أقرب فرع تلقائياً بناءً على إحداثيات GPS الحالية
        val chosen = allBranches.firstOrNull { it.id == _selectedBranchId.value }
            ?: allBranches.minByOrNull {
                calculateDistanceMeters(it.latitude, it.longitude, _deviceLat.value, _deviceLng.value)
            }
            ?: allBranches.first()

        applyActiveBranch(chosen)
    }

    fun selectBranchLocation(branch: CloudBranchLocation) {
        _selectedBranchId.value = branch.id
        applyActiveBranch(branch)
    }

    private fun applyActiveBranch(branch: CloudBranchLocation) {
        _selectedBranchId.value = branch.id
        joinedBranchName.value = branch.name
        _branchLat.value = branch.latitude
        _branchLng.value = branch.longitude
        _geofenceRadiusMeters.value = branch.radiusMeters
        _simulatedDistanceMeters.value = calculateDistanceMeters(
            branch.latitude,
            branch.longitude,
            _deviceLat.value,
            _deviceLng.value
        )
    }

    private fun listenToEmployeeAttendance(empCode: String, orgCode: String) {
        attendanceListener?.remove()
        attendanceListener = firestore.collection("attendance_records")
            .whereEqualTo("orgCode", orgCode)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                val todayStr = SimpleDateFormat("EEEE - dd MMMM yyyy", Locale("ar")).format(Date())
                val todayIsoStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

                val matchedDocs = snapshot.documents.filter { doc ->
                    val docEmp = doc.getString("employeeCode") ?: doc.getString("employeeId") ?: doc.getString("empCode") ?: ""
                    docEmp.equals(empCode, ignoreCase = true)
                }

                val list = matchedDocs.mapIndexed { idx, doc ->
                    val type = doc.getString("type") ?: "CHECK_IN"
                    val dateVal = doc.getString("dateAr") ?: doc.getString("date") ?: todayStr
                    val checkIn = doc.getString("checkInTime")
                        ?: doc.getString("time")
                        ?: "--:--"
                    val checkOut = doc.getString("checkOutTime") ?: "--:--"
                    val dist = readDoubleFlexible(doc, "distanceMeters", "distance")?.toInt() ?: 0
                    val bName = doc.getString("branchName")
                        ?: doc.getString("locationName")
                        ?: joinedBranchName.value.ifBlank { "المقر الرئيسي" }
                    val rawStatus = doc.getString("statusAr") ?: doc.getString("status") ?: ""
                    val statusText = when (rawStatus.lowercase()) {
                        "present" -> "حضور منتظم"
                        "late" -> "حضور متأخر"
                        "checked_out" -> "حضور وانصراف مكتمل"
                        "" -> if (type == "CHECK_OUT" || checkOut != "--:--") "حضور وانصراف مكتمل" else "حضور منتظم"
                        else -> rawStatus
                    }

                    AttendanceRecordEntity(
                        id = (idx + 1).toLong(),
                        employeeId = 1L,
                        employeeName = doc.getString("employeeName") ?: loggedInEmployeeName.value,
                        employeeCode = empCode,
                        orgName = doc.getString("orgName") ?: joinedOrgName.value,
                        branchName = bName,
                        checkInTime = checkIn,
                        checkOutTime = checkOut,
                        date = dateVal,
                        status = statusText,
                        geofenceStatus = doc.getString("geofenceStatus") ?: "داخل النطاق (${dist}م)",
                        verificationMethod = doc.getString("verificationMethod") ?: "بصمة حيوية + GPS",
                        distanceMeters = dist,
                        deviceModel = doc.getString("deviceModel") ?: currentDeviceModel
                    )
                }.reversed()

                _cloudAttendanceRecords.value = list
                val todayRecords = list.filter { it.date == todayStr || it.date == todayIsoStr }
                val hasOpenToday = todayRecords.any { it.checkOutTime == "--:--" }
                val completedToday = todayRecords.filter { it.checkOutTime != "--:--" }
                todayCompletedSessionsCount.value = completedToday.size
                _isCheckedIn.value = hasOpenToday
            }
    }

    private fun applyEmployeeProfileSnapshot(doc: DocumentSnapshot) {
        // 1. تحديث اسم الموظف الرسمي المسجل تلقائياً من السحابة
        val name = doc.getString("fullName")
            ?: doc.getString("name")
            ?: doc.getString("employeeName")
        if (!name.isNullOrBlank()) {
            loggedInEmployeeName.value = name.trim()
            sharedPrefs.edit().putString("empName", name.trim()).apply()
        }

        // 2. تحديث نظام العمل والساعات (مثل: نظام الساعات 12 س / أسبوعياً)
        val system = doc.getString("workSystem")
            ?: doc.getString("workHoursSystem")
            ?: doc.getString("system")
        if (!system.isNullOrBlank()) {
            employeeWorkSystem.value = system
        }

        // 3. قراءة جدول نصاب الساعات والأيام المعتمدة أسبوعياً
        val rawSchedule = doc.get("weeklySchedule")
            ?: doc.get("schedule")
            ?: doc.get("days")
            ?: doc.get("workSchedule")
        val parsedDays = parseWeeklyScheduleFlexible(rawSchedule)
        if (parsedDays.isNotEmpty()) {
            employeeWeeklySchedule.value = parsedDays
        }

        // 4. قراءة الفترات الخاصة بالموظف
        val rawShifts = (doc.get("shifts") as? List<*>) ?: (doc.get("workShifts") as? List<*>)
        if (rawShifts != null) {
            val parsed = rawShifts.mapIndexedNotNull { idx, item ->
                val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
                val sName = map["name"]?.toString() ?: map["period"]?.toString() ?: map["title"]?.toString() ?: "الفترة ${idx + 1}"
                val start = map["startTime"]?.toString() ?: map["start"]?.toString() ?: "08:00 AM"
                val end = map["endTime"]?.toString() ?: map["end"]?.toString() ?: "12:00 PM"
                WorkShiftItem(id = (idx + 1).toString(), name = sName, startTime = start, endTime = end)
            }
            if (parsed.isNotEmpty()) {
                employeeShifts.value = parsed
            }
        }

        // إذا لم تكن هناك فترات محددة مباشرة، نشتق فترة اليوم من جدول الأيام المعتمدة
        val todayKey = getTodayDayKey()
        val todayItem = employeeWeeklySchedule.value.find { it.dayKey.equals(todayKey, ignoreCase = true) }
        if (todayItem != null && todayItem.isWorkday && employeeShifts.value.isEmpty()) {
            employeeShifts.value = listOf(
                WorkShiftItem(
                    id = "today_auto",
                    name = todayItem.shiftName,
                    startTime = todayItem.startTime,
                    endTime = todayItem.endTime
                )
            )
        }
    }

    private fun listenToEmployeeProfile(empCode: String, orgCode: String) {
        employeeProfileListener?.remove()
        val savedEmpDocPath = sharedPrefs.getString("empDocPath", null)?.trim()
        if (!savedEmpDocPath.isNullOrBlank()) {
            employeeProfileListener = firestore.document(savedEmpDocPath)
                .addSnapshotListener { doc, _ ->
                    if (doc != null && doc.exists()) {
                        applyEmployeeProfileSnapshot(doc)
                    }
                }
            return
        }

        val cleanOrg = orgCode.uppercase().removePrefix("PT-").removePrefix("PT_").trim()
        employeeProfileListener = firestore.collection("employees")
            .whereEqualTo("employeeCode", empCode)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null || snapshot.isEmpty) return@addSnapshotListener
                val matchedDoc = snapshot.documents.firstOrNull { d ->
                    val dOrg = (d.getString("orgCode")
                        ?: d.getString("organizationCode")
                        ?: d.getString("joinCode")
                        ?: d.getString("orgId")
                        ?: "").trim().uppercase()
                    val cleanDOrg = dOrg.removePrefix("PT-").removePrefix("PT_").trim()
                    dOrg.isEmpty() || dOrg == orgCode.uppercase() || cleanDOrg == cleanOrg
                } ?: snapshot.documents.first()
                applyEmployeeProfileSnapshot(matchedDoc)
            }
    }

    private fun listenToEmployeeRequests(empCode: String, orgCode: String) {
        requestsListener?.remove()
        requestsListener = firestore.collection("leave_requests")
            .whereEqualTo("orgCode", orgCode)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                val items = snapshot.documents.filter { doc ->
                    val docEmp = doc.getString("employeeId") ?: doc.getString("employeeCode") ?: doc.getString("empCode") ?: ""
                    docEmp.equals(empCode, ignoreCase = true)
                }.map { doc ->
                    val rawStatus = doc.getString("statusAr") ?: doc.getString("status") ?: "قيد المراجعة"
                    val translatedStatus = when (rawStatus.trim().lowercase()) {
                        "approved", "مقبول", "معتمد" -> "مقبول"
                        "rejected", "مرفوض" -> "مرفوض"
                        "pending", "قيد المراجعة" -> "قيد المراجعة"
                        else -> rawStatus
                    }
                    EmployeeRequestItem(
                        id = doc.id,
                        requestType = doc.getString("requestType") ?: doc.getString("type") ?: "طلب إداري",
                        date = doc.getString("date") ?: doc.getString("startDate") ?: "",
                        reason = doc.getString("reason") ?: "",
                        status = translatedStatus,
                        adminNote = doc.getString("adminNote") ?: ""
                    )
                }.reversed()
                _employeeRequests.value = items
            }
    }

    private fun listenToEmployeeNotifications(empCode: String, orgCode: String) {
        notificationsListener?.remove()
        notificationsListener = firestore.collection("notifications")
            .whereEqualTo("orgCode", orgCode)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                val notifs = snapshot.documents.mapNotNull { doc ->
                    val target = doc.getString("target") ?: doc.getString("recipient") ?: "all"
                    val targetEmp = doc.getString("targetEmployeeCode")
                        ?: doc.getString("employeeCode")
                        ?: doc.getString("employeeId")
                        ?: ""

                    val isForThisEmp = target.equals("all", ignoreCase = true) ||
                            targetEmp.isBlank() ||
                            targetEmp.equals(empCode, ignoreCase = true)

                    if (!isForThisEmp) return@mapNotNull null

                    val title = doc.getString("title") ?: doc.getString("subject") ?: "إشعار إداري"
                    val message = doc.getString("message") ?: doc.getString("content") ?: doc.getString("body") ?: ""
                    val sender = doc.getString("sender") ?: joinedOrgName.value.ifBlank { "إدارة المؤسسة" }
                    val timeStr = doc.getString("timestampStr") ?: doc.getString("date") ?: "الآن"
                    val isPersonal = targetEmp.equals(empCode, ignoreCase = true) || target.equals("personal", ignoreCase = true)
                    val type = if (isPersonal) "personal" else (doc.getString("type") ?: "announcement")
                    val isUrgent = doc.getBoolean("isUrgent") ?: false

                    EmployeeNotificationItem(
                        id = doc.id,
                        title = title,
                        message = message,
                        sender = sender,
                        timestamp = timeStr,
                        type = type,
                        isRead = false,
                        isUrgent = isUrgent
                    )
                }
                _firestoreNotifications.value = notifs
            }
    }

    fun submitEmployeeRequest(requestType: String, reason: String) {
        if (reason.isBlank()) {
            _requestSubmissionMessage.value = "يرجى كتابة سبب الطلب أو التوضيح"
            return
        }
        viewModelScope.launch {
            val dateStr = SimpleDateFormat("yyyy-MM-dd • hh:mm a", Locale("ar")).format(Date())
            val isoToday = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val empCode = loggedInEmployeeCode.value
            val empName = loggedInEmployeeName.value
            val orgCode = joinedOrgCode.value
            val orgName = joinedOrgName.value

            val newItem = EmployeeRequestItem(
                id = UUID.randomUUID().toString(),
                requestType = requestType,
                date = dateStr,
                reason = reason.trim(),
                status = "قيد المراجعة"
            )
            _employeeRequests.value = listOf(newItem) + _employeeRequests.value
            _requestSubmissionMessage.value = "تم إرسال طلبك بنجاح، بانتظار الموافقة"

            try {
                val payload = hashMapOf(
                    "employeeId" to empCode,
                    "employeeCode" to empCode,
                    "employeeName" to empName,
                    "orgCode" to orgCode,
                    "orgName" to orgName,
                    "requestType" to requestType,
                    "type" to requestType,
                    "reason" to reason.trim(),
                    "date" to dateStr,
                    "startDate" to isoToday,
                    "endDate" to isoToday,
                    "status" to "pending",
                    "statusAr" to "قيد المراجعة",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "timestamp" to FieldValue.serverTimestamp()
                )
                firestore.collection("leave_requests").add(payload).await()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            delay(3500)
            _requestSubmissionMessage.value = ""
        }
    }

    fun selectOrganization(org: OrganizationEntity) {
        _selectedOrg.value = org
    }

    fun updateDeviceLocationFromRealGPS(lat: Double, lng: Double) {
        _deviceLat.value = lat
        _deviceLng.value = lng

        // إذا كان لدى المؤسسة عدة فروع ولم يثبت الموظف فرعاً يدوياً، نختار تلقائياً أقرب فرع له!
        val branches = _orgBranches.value
        if (branches.size > 1) {
            val nearest = branches.minByOrNull {
                calculateDistanceMeters(it.latitude, it.longitude, lat, lng)
            }
            if (nearest != null) {
                _branchLat.value = nearest.latitude
                _branchLng.value = nearest.longitude
                _geofenceRadiusMeters.value = nearest.radiusMeters
                joinedBranchName.value = nearest.name
                _selectedBranchId.value = nearest.id
            }
        }

        _simulatedDistanceMeters.value = calculateDistanceMeters(
            _branchLat.value, _branchLng.value, lat, lng
        )
    }

    private fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
        val r = 6371e3
        val f1 = lat1 * Math.PI / 180
        val f2 = lat2 * Math.PI / 180
        val df = (lat2 - lat1) * Math.PI / 180
        val dl = (lon2 - lon1) * Math.PI / 180
        val a = Math.sin(df / 2) * Math.sin(df / 2) +
                Math.cos(f1) * Math.cos(f2) *
                Math.sin(dl / 2) * Math.sin(dl / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return (r * c).toInt()
    }

    fun verifyGeofenceBeforeBiometrics(onGeofencePassed: () -> Unit) {
        viewModelScope.launch {
            _verificationState.value = VerificationState.CHECKING_GEOFENCE
            _verificationMessage.value = "جاري قراءة إحداثيات الأقمار الصناعية (GPS) ومقارنتها بموقع المؤسسة قبل فتح البصمة..."

            val locationManager = LocationManagerUtils(getApplication())
            val location = locationManager.getCurrentLocation()

            if (location != null) {
                updateDeviceLocationFromRealGPS(location.latitude, location.longitude)
                val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    location.isMock
                } else {
                    @Suppress("DEPRECATION")
                    location.isFromMockProvider
                }
                _isMockLocationDetected.value = isMock
            } else {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "تم منع فتح البصمة: يرجى تفعيل خدمة الموقع (GPS) ومنح الصلاحية للتطبيق أولاً"
                delay(4000)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            if (_isMockLocationDetected.value) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "تم حظر فتح البصمة أمنياً! تم رصد برنامج تزييف موقع (Mock GPS) على هاتفك."
                try {
                    firestore.collection("security_alerts").add(
                        hashMapOf(
                            "employeeId" to loggedInEmployeeCode.value,
                            "employeeCode" to loggedInEmployeeCode.value,
                            "employeeName" to loggedInEmployeeName.value,
                            "orgCode" to joinedOrgCode.value,
                            "alertType" to "MOCK_LOCATION",
                            "severity" to "high",
                            "status" to "pending",
                            "description" to "تم رصد تشغيل تطبيق تزييف موقع (Mock Location Provider) أثناء محاولة الحضور",
                            "isResolved" to false,
                            "lat" to _deviceLat.value,
                            "lng" to _deviceLng.value,
                            "latitude" to _deviceLat.value,
                            "longitude" to _deviceLng.value,
                            "deviceFingerprint" to currentDeviceId,
                            "deviceId" to currentDeviceId,
                            "deviceModel" to currentDeviceModel,
                            "timestamp" to FieldValue.serverTimestamp()
                        )
                    )
                } catch (_: Exception) {
                }
                delay(4500)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            val distance = _simulatedDistanceMeters.value
            val radius = _geofenceRadiusMeters.value
            val isInside = distance <= radius
            val activeBranchTitle = joinedBranchName.value.ifBlank { "المقر الرئيسي" }

            if (!isInside) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "تم منع فتح البصمة: أنت خارج النطاق الجغرافي لـ ($activeBranchTitle) بمسافة ${distance}م (النطاق المسموح: ${radius}م)."
                delay(4500)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            _verificationState.value = VerificationState.SCANNING_BIOMETRICS
            _verificationMessage.value = "تم التأكد من وجودك داخل النطاق (${distance}م).. يرجى وضع بصمتك الآن"
            onGeofencePassed()
        }
    }

    fun onBiometricCancelledOrFailed(reason: String = "تم إلغاء المصادقة البيومترية") {
        viewModelScope.launch {
            _verificationState.value = VerificationState.ERROR
            _verificationMessage.value = reason
            delay(3000)
            _verificationState.value = VerificationState.IDLE
            _verificationMessage.value = ""
        }
    }

    fun performBiometricCheckIn(skipGeofenceRecheck: Boolean = false) {
        viewModelScope.launch {
            if (!skipGeofenceRecheck) {
                _verificationState.value = VerificationState.CHECKING_GEOFENCE
                _verificationMessage.value = "جاري قراءة إحداثيات الأقمار الصناعية (GPS) والتحقق من النطاق..."

                val locationManager = LocationManagerUtils(getApplication())
                val location = locationManager.getCurrentLocation()

                if (location != null) {
                    updateDeviceLocationFromRealGPS(location.latitude, location.longitude)
                    val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        location.isMock
                    } else {
                        @Suppress("DEPRECATION")
                        location.isFromMockProvider
                    }
                    _isMockLocationDetected.value = isMock
                } else {
                    _verificationState.value = VerificationState.ERROR
                    _verificationMessage.value = "فشل: يرجى تفعيل خدمة الموقع (GPS) ومنح الصلاحية للتطبيق"
                    delay(4000)
                    _verificationState.value = VerificationState.IDLE
                    _verificationMessage.value = ""
                    return@launch
                }

                // حظر صارم وفوري إذا تم اكتشاف برنامج تزييف موقع (Fake GPS / Mock Location)
                if (_isMockLocationDetected.value) {
                    _verificationState.value = VerificationState.ERROR
                    _verificationMessage.value = "تم حظر العملية أمنياً! تم رصد برنامج تزييف موقع (Mock GPS) على هاتفك."
                    try {
                        firestore.collection("security_alerts").add(
                            hashMapOf(
                                "employeeId" to loggedInEmployeeCode.value,
                                "employeeCode" to loggedInEmployeeCode.value,
                                "employeeName" to loggedInEmployeeName.value,
                                "orgCode" to joinedOrgCode.value,
                                "alertType" to "MOCK_LOCATION",
                                "severity" to "high",
                                "status" to "pending",
                                "description" to "تم رصد تشغيل تطبيق تزييف موقع (Mock Location Provider) أثناء محاولة الحضور",
                                "isResolved" to false,
                                "lat" to _deviceLat.value,
                                "lng" to _deviceLng.value,
                                "latitude" to _deviceLat.value,
                                "longitude" to _deviceLng.value,
                                "deviceFingerprint" to currentDeviceId,
                                "deviceId" to currentDeviceId,
                                "deviceModel" to currentDeviceModel,
                                "timestamp" to FieldValue.serverTimestamp()
                            )
                        )
                    } catch (_: Exception) {
                    }
                    delay(4500)
                    _verificationState.value = VerificationState.IDLE
                    _verificationMessage.value = ""
                    return@launch
                }
            }

            val distance = _simulatedDistanceMeters.value
            val radius = _geofenceRadiusMeters.value
            val isInside = distance <= radius
            val activeBranchTitle = joinedBranchName.value.ifBlank { "المقر الرئيسي" }

            if (!isInside) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "فشل: أنت خارج نطاق ($activeBranchTitle) بمسافة ${distance}م (النطاق المسموح: ${radius}م)."
                delay(4500)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            _verificationState.value = VerificationState.SCANNING_BIOMETRICS
            _verificationMessage.value = "تم التحقق بنجاح.. جاري تسجيل الحضور..."
            delay(900)

            val now = SimpleDateFormat("hh:mm:ss a", Locale("ar")).format(Date())
            val dateStr = SimpleDateFormat("EEEE - dd MMMM yyyy", Locale("ar")).format(Date())
            val isoDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val currentEmpName = loggedInEmployeeName.value
            val currentEmpCode = loggedInEmployeeCode.value
            val currentOrgCode = joinedOrgCode.value
            val currentOrgName = joinedOrgName.value

            val todayRecord = db.attendanceDao().getTodayRecord(currentEmpCode, dateStr)
            val cloudOpenRecord = _cloudAttendanceRecords.value.firstOrNull {
                (it.date == dateStr || it.date == isoDateStr) && it.checkOutTime == "--:--"
            }
            val type = if (_isCheckedIn.value || (todayRecord != null && todayRecord.checkOutTime == "--:--") || cloudOpenRecord != null) {
                "CHECK_OUT"
            } else {
                "CHECK_IN"
            }

            val preservedCheckInTime = todayRecord?.checkInTime ?: cloudOpenRecord?.checkInTime ?: now

            // حساب التأخير تلقائياً بناءً على وقت بدء الدوام وفترة السماح المحددة في وثيقة المؤسسة
            val lateDiffMinutes = if (type == "CHECK_IN") {
                calculateLateMinutes(orgWorkStartTime.value, orgGracePeriodMinutes.value)
            } else 0
            val isLateCheckIn = type == "CHECK_IN" && lateDiffMinutes > 0

            val statusLabel = when {
                type == "CHECK_OUT" -> "حضور وانصراف مكتمل"
                isLateCheckIn -> "حضور متأخر (${lateDiffMinutes} د)"
                else -> "حضور منتظم"
            }
            val statusCode = when {
                type == "CHECK_OUT" -> "checked_out"
                isLateCheckIn -> "late"
                else -> "present"
            }
            val geofenceLabel = "داخل النطاق (${distance}م)"
            val todayRecords = _cloudAttendanceRecords.value.filter {
                (it.date == dateStr || it.date == isoDateStr)
            }
            val todayCompletedCount = todayRecords.count { it.checkOutTime != "--:--" }
            val sessionIndex = if (type == "CHECK_IN") todayCompletedCount + 1 else maxOf(1, todayCompletedCount)
            val currentShift = employeeShifts.value.getOrNull(sessionIndex - 1)
            val shiftTitle = currentShift?.name ?: (if (sessionIndex > 1) "الفترة $sessionIndex" else "الدوام الأساسي")

            val dailyDocId = if (sessionIndex <= 1) {
                "${currentOrgCode}_${currentEmpCode}_${isoDateStr}"
            } else {
                "${currentOrgCode}_${currentEmpCode}_${isoDateStr}_shift${sessionIndex}"
            }

            // حفظ وتحديث السجل اليومي الموحد في Firestore بكل الحقول المتوافقة مع جداول لوحة تحكم الويب (attendance_records & attendance & attendance_logs)
            try {
                val recordData = hashMapOf<String, Any?>(
                    "employeeId" to currentEmpCode,
                    "employeeCode" to currentEmpCode,
                    "empCode" to currentEmpCode,
                    "employeeName" to currentEmpName,
                    "name" to currentEmpName,
                    "orgCode" to currentOrgCode,
                    "orgId" to currentOrgCode,
                    "orgName" to currentOrgName,
                    "branchName" to activeBranchTitle,
                    "locationName" to activeBranchTitle,
                    "type" to type,
                    "date" to isoDateStr,
                    "dateAr" to dateStr,
                    "isoDate" to isoDateStr,
                    "dateISO" to isoDateStr,
                    "time" to now,
                    "checkInTime" to (if (type == "CHECK_IN") now else preservedCheckInTime),
                    "checkOutTime" to (if (type == "CHECK_OUT") now else "--:--"),
                    "sessionNumber" to sessionIndex,
                    "shiftNumber" to sessionIndex,
                    "shiftName" to shiftTitle,
                    "period" to shiftTitle,
                    "status" to statusCode,
                    "statusAr" to statusLabel,
                    "locationStatus" to geofenceLabel,
                    "geofenceStatus" to geofenceLabel,
                    "isWithinGeofence" to true,
                    "isInsideGeofence" to true,
                    "distanceMeters" to distance,
                    "distance" to distance,
                    "latitude" to _deviceLat.value,
                    "lat" to _deviceLat.value,
                    "longitude" to _deviceLng.value,
                    "lng" to _deviceLng.value,
                    "isMockLocation" to false,
                    "verificationMethod" to "بصمة حيوية + GPS",
                    "deviceFingerprint" to currentDeviceId,
                    "deviceId" to currentDeviceId,
                    "deviceModel" to currentDeviceModel,
                    "lateMinutes" to lateDiffMinutes,
                    "isLate" to isLateCheckIn,
                    "timestamp" to FieldValue.serverTimestamp()
                )
                if (type == "CHECK_IN") {
                    recordData["checkInTimestamp"] = FieldValue.serverTimestamp()
                    recordData["createdAt"] = FieldValue.serverTimestamp()
                } else {
                    recordData["checkOutTimestamp"] = FieldValue.serverTimestamp()
                }

                val targetCollections = listOf("attendance_records", "attendance", "attendance_logs")
                for (colName in targetCollections) {
                    firestore.collection(colName)
                        .document(dailyDocId)
                        .set(recordData, SetOptions.merge())
                        .await()

                    // إذا كان هناك سجل مفتوح لنفس اليوم، نحدث وقت الانصراف فيه أيضاً لمنع بقائه مفتوحاً
                    if (type == "CHECK_OUT") {
                        val openSnap = firestore.collection(colName)
                            .whereEqualTo("employeeCode", currentEmpCode)
                            .whereEqualTo("checkOutTime", "--:--")
                            .get()
                            .await()
                        for (doc in openSnap.documents) {
                            doc.reference.update(
                                mapOf(
                                    "checkOutTime" to now,
                                    "type" to "CHECK_OUT",
                                    "status" to "checked_out",
                                    "statusAr" to "حضور وانصراف مكتمل",
                                    "checkOutTimestamp" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val greeting = buildMotivationalPunchGreeting(
                isCheckOut = type == "CHECK_OUT",
                empFullName = currentEmpName,
                empCode = currentEmpCode,
                orgName = currentOrgName,
                orgCode = currentOrgCode,
                branchName = activeBranchTitle,
                timeStr = now,
                shiftTitle = shiftTitle,
                isLate = isLateCheckIn,
                lateMinutes = lateDiffMinutes
            )

            if (type == "CHECK_OUT") {
                val openLocal = db.attendanceDao().getTodayRecord(currentEmpCode, dateStr)
                if (openLocal != null && openLocal.checkOutTime == "--:--") {
                    db.attendanceDao().updateCheckOutTime(
                        id = openLocal.id,
                        checkOutTime = now,
                        status = "حضور وانصراف مكتمل"
                    )
                }
                _isCheckedIn.value = false
                _verificationState.value = VerificationState.SUCCESS
                _verificationMessage.value = "${greeting.headline} • ${greeting.warmMessage}"
                _punchFeedbackGreeting.value = greeting
            } else {
                val newRecord = AttendanceRecordEntity(
                    employeeId = 1,
                    employeeName = currentEmpName,
                    employeeCode = currentEmpCode,
                    orgName = currentOrgName,
                    branchName = activeBranchTitle,
                    checkInTime = now,
                    checkOutTime = "--:--",
                    date = dateStr,
                    status = statusLabel,
                    geofenceStatus = geofenceLabel,
                    verificationMethod = "بصمة حيوية + GPS",
                    distanceMeters = distance,
                    deviceModel = currentDeviceModel
                )
                db.attendanceDao().insertAttendanceRecord(newRecord)
                _isCheckedIn.value = true
                _verificationState.value = VerificationState.SUCCESS
                _verificationMessage.value = "${greeting.headline} • ${greeting.warmMessage}"
                _punchFeedbackGreeting.value = greeting
            }

            delay(3500)
            _verificationState.value = VerificationState.IDLE
            _verificationMessage.value = ""
        }
    }

    private fun buildMotivationalPunchGreeting(
        isCheckOut: Boolean,
        empFullName: String,
        empCode: String,
        orgName: String,
        orgCode: String,
        branchName: String,
        timeStr: String,
        shiftTitle: String,
        isLate: Boolean,
        lateMinutes: Int
    ): PunchFeedbackGreeting {
        val displayEmp = empFullName.trim().ifBlank { empCode.ifBlank { "زميلنا العزيز" } }
        val displayOrg = orgName.trim().ifBlank { orgCode.ifBlank { "مؤسستك" } }
        val variantIndex = ((System.currentTimeMillis() / 1000L) % 4L).toInt().coerceAtLeast(0)

        val (headline, warmMessage) = if (isCheckOut) {
            when (variantIndex) {
                0 -> "يعطيك ألف عافية يا $displayEmp!" to
                    "شكراً لك على عملك الجاد وجهودك المخلصة اليوم في $displayOrg. نتمنى لك نهاية يوم سعيدة وراحة هنيئة."
                1 -> "شكراً لعطائك اليوم يا $displayEmp!" to
                    "تم توثيق انصرافك بأمان من $branchName. تقديرنا لعملك المتفاني في $displayOrg، استمتع بوقتك وبقيتك السعيدة!"
                2 -> "نهاية يوم سعيدة يا $displayEmp!" to
                    "أنجزت يومك بكل كفاءة وإخلاص لدى $displayOrg. شكراً لك على تعبك وجهدك، وعودة آمنة ومريحة إلى منزلك."
                else -> "أحسنت العمل اليوم يا $displayEmp!" to
                    "شكراً لالتزامك وتفانيك في $displayOrg. نتمنى لك مساءً هادئاً مليئاً بالراحة والسرور، نلقاك على خير!"
            }
        } else if (isLate) {
            "أهلاً بوصولك يا $displayEmp!" to
                "تم تسجيل حضورك بأمان لدى $displayOrg في $branchName. نتمنى لك يوماً هادئاً، ميسّراً، ومليئاً بالإنجاز والتوفيق."
        } else {
            when (variantIndex) {
                0 -> "أهلاً بك يا $displayEmp!" to
                    "شكراً لالتزامك وحضورك في الموعد لدى $displayOrg. نتمنى لك يوماً مريحاً وموفقاً ومليئاً بالنجاح."
                1 -> "بداية موفقة يا $displayEmp!" to
                    "يسعدنا تواجدك اليوم في $displayOrg ($branchName). حضورك يصنع فرقاً جميلاً، بالتوفيق في مهامك اليوم!"
                2 -> "يوم سعيد ومثمر يا $displayEmp!" to
                    "تم تسجيل حضورك بنجاح في $displayOrg. شكراً لانضباطك المستمر، ونسأل الله لك التوفيق والراحة في عملك."
                else -> "مرحباً يا $displayEmp!" to
                    "وجودك في الموعد يعكس تميزك والتزامك في $displayOrg. نتمنى لك ساعات عمل يسيرة ومليئة بالعطاء والسعادة."
            }
        }

        return PunchFeedbackGreeting(
            id = System.currentTimeMillis(),
            isCheckOut = isCheckOut,
            employeeFullName = displayEmp,
            orgName = displayOrg,
            branchName = branchName,
            timeStr = timeStr,
            shiftTitle = shiftTitle,
            isLate = isLate,
            lateMinutes = lateMinutes,
            headline = headline,
            warmMessage = warmMessage
        )
    }

    private fun calculateLateMinutes(workStartTime: String, gracePeriodMinutes: Int): Int {
        return try {
            val cleaned = workStartTime.trim().split(" ").firstOrNull() ?: return 0
            val parts = cleaned.split(":")
            if (parts.size < 2) return 0
            val startHour = parts[0].toIntOrNull() ?: return 0
            val startMinute = parts[1].toIntOrNull() ?: return 0

            val cal = Calendar.getInstance()
            val currentMinutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val allowedMinutesOfDay = startHour * 60 + startMinute + gracePeriodMinutes.coerceAtLeast(0)

            (currentMinutesOfDay - allowedMinutesOfDay).coerceAtLeast(0)
        } catch (_: Exception) {
            0
        }
    }

    fun exportDataToCsv(records: List<AttendanceRecordEntity>) {
        viewModelScope.launch {
            try {
                val csvHeader = "الرقم,اسم الموظف,الرقم الوظيفي,المؤسسة,الموقع/الفرع,التاريخ,وقت الحضور,وقت الانصراف,حالة النطاق\n"
                val stringBuilder = java.lang.StringBuilder()
                stringBuilder.append(csvHeader)
                records.forEach { record ->
                    stringBuilder.append("${record.id},${record.employeeName},${record.employeeCode},${record.orgName},${record.branchName},${record.date},${record.checkInTime},${record.checkOutTime},${record.geofenceStatus}\n")
                }

                val dir = File(getApplication<Application>().cacheDir, "exports")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, "attendance_export_${System.currentTimeMillis()}.csv")
                val writer = FileWriter(file)
                writer.append(stringBuilder.toString())
                writer.flush()
                writer.close()

                val uri = FileProvider.getUriForFile(
                    getApplication<Application>(),
                    "${getApplication<Application>().packageName}.fileprovider",
                    file
                )

                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                val chooser = Intent.createChooser(intent, "تصدير كشف الدوام").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                getApplication<Application>().startActivity(chooser)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun fetchRealLocation() {
        viewModelScope.launch {
            val locationManager = LocationManagerUtils(getApplication())
            val location = locationManager.getCurrentLocation()
            if (location != null) {
                updateDeviceLocationFromRealGPS(location.latitude, location.longitude)
                val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    location.isMock
                } else {
                    @Suppress("DEPRECATION")
                    location.isFromMockProvider
                }
                _isMockLocationDetected.value = isMock
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        orgCapitalListener?.remove()
        orgLowerListener?.remove()
        branchesListener?.remove()
        announcementsListener?.remove()
        attendanceListener?.remove()
        requestsListener?.remove()
        employeeProfileListener?.remove()
        notificationsListener?.remove()
    }
}
