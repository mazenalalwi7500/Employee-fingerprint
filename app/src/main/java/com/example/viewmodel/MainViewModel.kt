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
import com.google.firebase.firestore.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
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

fun createNeutralWeekTemplate(): List<DayWorkSchedule> = listOf(
    DayWorkSchedule("saturday", "السبت", "Saturday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("sunday", "الأحد", "Sunday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("monday", "الإثنين", "Monday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("tuesday", "الثلاثاء", "Tuesday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("wednesday", "الأربعاء", "Wednesday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("thursday", "الخميس", "Thursday", false, "--:--", "--:--", 0, "غير محدد"),
    DayWorkSchedule("friday", "الجمعة", "Friday", false, "--:--", "--:--", 0, "غير محدد")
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
    val defaultList = createNeutralWeekTemplate()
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
            ?: 0
        val shiftName = map["shiftName"]?.toString() ?: map["period"]?.toString() ?: if (enabled) "دوام معتمد" else "عطلة"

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
    private var orgLowerQueryListener: ListenerRegistration? = null
    private var latestCapitalOrgDoc: DocumentSnapshot? = null
    private var latestLowerOrgDoc: DocumentSnapshot? = null
    private var branchesListener: ListenerRegistration? = null
    private var orgSubBranchesListener: ListenerRegistration? = null
    private var orgCapSubBranchesListener: ListenerRegistration? = null
    private var announcementsListener: ListenerRegistration? = null
    private var attendanceListener: ListenerRegistration? = null
    private var requestsListener: ListenerRegistration? = null
    private var employeeProfileListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null

    private var activeCapitalDocId: String = ""
    private var activeLowerDocId: String = ""
    private var activeBranchMatchCodes: List<String> = emptyList()
    private var isManualBranchSelection: Boolean = false

    private var orgDocExtractedBranches: List<CloudBranchLocation> = emptyList()
    private var collectionExtractedBranches: List<CloudBranchLocation> = emptyList()
    private var subcollectionExtractedBranches: List<CloudBranchLocation> = emptyList()
    private var capSubcollectionExtractedBranches: List<CloudBranchLocation> = emptyList()

    val employeeShifts = MutableStateFlow<List<WorkShiftItem>>(emptyList())
    val employeeWeeklySchedule = MutableStateFlow<List<DayWorkSchedule>>(emptyList())
    val employeeWorkSystem = MutableStateFlow("")
    val todayCompletedSessionsCount = MutableStateFlow(0)

    private val _firestoreNotifications = MutableStateFlow<List<EmployeeNotificationItem>>(emptyList())
    private val _readNotificationIds = MutableStateFlow<Set<String>>(emptySet())
    private val _deletedNotificationIds = MutableStateFlow<Set<String>>(emptySet())

    private data class NotificationMergeContext(
        val readIds: Set<String>,
        val deletedIds: Set<String>,
        val orgName: String,
        val empName: String
    )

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

    // Real GPS / Location State (populated exclusively from Firestore branch config & real device GPS)
    private val _branchLat = MutableStateFlow(0.0)
    val branchLat: StateFlow<Double> = _branchLat.asStateFlow()

    private val _branchLng = MutableStateFlow(0.0)
    val branchLng: StateFlow<Double> = _branchLng.asStateFlow()

    private val _deviceLat = MutableStateFlow(0.0)
    val deviceLat: StateFlow<Double> = _deviceLat.asStateFlow()

    private val _deviceLng = MutableStateFlow(0.0)
    val deviceLng: StateFlow<Double> = _deviceLng.asStateFlow()

    private val _geofenceRadiusMeters = MutableStateFlow(0)
    val geofenceRadiusMeters: StateFlow<Int> = _geofenceRadiusMeters.asStateFlow()

    private val _simulatedDistanceMeters = MutableStateFlow(-1)
    val simulatedDistanceMeters: StateFlow<Int> = _simulatedDistanceMeters.asStateFlow()

    private val _isCheckedIn = MutableStateFlow(false)
    val isCheckedIn: StateFlow<Boolean> = _isCheckedIn.asStateFlow()

    // Multi-Branch & White-Label Tenant Branding State
    val joinCodeInput = MutableStateFlow("")
    val joinedOrgCode = MutableStateFlow("")
    val joinedOrgName = MutableStateFlow("")
    val joinedBranchName = MutableStateFlow("")
    val activeOrgType = MutableStateFlow("")
    val activeOrgBadge = MutableStateFlow("منظومة التوثيق البيومتري والجغرافي")
    val orgPrimaryColorHex = MutableStateFlow<String?>(null)
    val orgLogoBase64 = MutableStateFlow<String?>(null)
    val orgSubscriptionEnd = MutableStateFlow("")
    val orgIsLifetime = MutableStateFlow(false)
    val orgIsActive = MutableStateFlow(true)
    val orgAnnouncement = MutableStateFlow("")
    val workScheduleText = MutableStateFlow("")
    val orgWorkStartTime = MutableStateFlow("")
    val orgWorkEndTime = MutableStateFlow("")
    val orgGracePeriodMinutes = MutableStateFlow(0)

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
        combine(_readNotificationIds, _deletedNotificationIds, joinedOrgName, loggedInEmployeeName) { readIds, deletedIds, orgName, empName ->
            NotificationMergeContext(readIds, deletedIds, orgName, empName)
        }
    ) { fsNotifs, reqs, shifts, weeklySchedule, ctx ->
        val readIds = ctx.readIds
        val deletedIds = ctx.deletedIds
        val orgName = ctx.orgName
        val empFullName = ctx.empName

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

        // 3. Personalized Daily Shift & Work Schedule Notifications (من جدول الساعات الفعلي للموظف فقط)
        val todaySchedule = weeklySchedule.find { it.dayKey.equals(todayKey, ignoreCase = true) }

        if (todaySchedule != null && todaySchedule.isWorkday) {
            val shiftPeriodName = shifts.firstOrNull()?.name ?: todaySchedule.shiftName
            val shiftStartTime = formatDisplayTimeAr(shifts.firstOrNull()?.startTime ?: todaySchedule.startTime)
            val shiftEndTime = formatDisplayTimeAr(shifts.firstOrNull()?.endTime ?: todaySchedule.endTime)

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
        } else if (todaySchedule != null) {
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

        list.filterNot { deletedIds.contains(it.id) }.sortedByDescending { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotificationsCount: StateFlow<Int> = employeeNotifications.map { list ->
        list.count { !it.isRead }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _postedSystemNotificationIds = Collections.synchronizedSet(mutableSetOf<String>())

    init {
        // إنشاء قناة الإشعارات الخاصة بالتطبيق
        SystemNotificationHelper.createNotificationChannel(application)

        // رصد الإشعارات والقرارات الإدارية وعرضها كإشعار نظام حي في أعلى شاشة الهاتف (مع حفظ ما تم إرساله لمنع التكرار)
        viewModelScope.launch {
            employeeNotifications.collect { items ->
                if (loggedInEmployeeCode.value.isBlank()) return@collect
                var addedAny = false
                items.forEach { item ->
                    if (!item.isRead && !_postedSystemNotificationIds.contains(item.id)) {
                        _postedSystemNotificationIds.add(item.id)
                        addedAny = true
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
                if (addedAny) {
                    sharedPrefs.edit()
                        .putStringSet(notifPrefsKey("posted_sys"), HashSet(_postedSystemNotificationIds))
                        .apply()
                }
            }
        }
    }

    private fun notifPrefsKey(suffix: String): String {
        val org = joinedOrgCode.value.ifBlank { "default" }
        val emp = loggedInEmployeeCode.value.ifBlank { "default" }
        return "notif_${suffix}_${org}_${emp}"
    }

    private fun loadSavedNotificationStates() {
        val savedRead = sharedPrefs.getStringSet(notifPrefsKey("read"), emptySet()) ?: emptySet()
        val savedDeleted = sharedPrefs.getStringSet(notifPrefsKey("deleted"), emptySet()) ?: emptySet()
        val savedPosted = sharedPrefs.getStringSet(notifPrefsKey("posted_sys"), emptySet()) ?: emptySet()
        _postedSystemNotificationIds.clear()
        _postedSystemNotificationIds.addAll(savedPosted)
        _readNotificationIds.value = savedRead.toSet()
        _deletedNotificationIds.value = savedDeleted.toSet()
    }

    fun markNotificationAsRead(id: String) {
        val updated = _readNotificationIds.value + id
        _readNotificationIds.value = updated
        sharedPrefs.edit().putStringSet(notifPrefsKey("read"), HashSet(updated)).apply()
    }

    fun markAllNotificationsAsRead() {
        val allIds = employeeNotifications.value.map { it.id }.toSet()
        val updated = _readNotificationIds.value + allIds
        _readNotificationIds.value = updated
        sharedPrefs.edit().putStringSet(notifPrefsKey("read"), HashSet(updated)).apply()
    }

    fun deleteNotification(id: String) {
        val updated = _deletedNotificationIds.value + id
        _deletedNotificationIds.value = updated
        sharedPrefs.edit().putStringSet(notifPrefsKey("deleted"), HashSet(updated)).apply()
    }

    fun deleteAllNotifications() {
        val allIds = employeeNotifications.value.map { it.id }.toSet()
        val updated = _deletedNotificationIds.value + allIds
        _deletedNotificationIds.value = updated
        sharedPrefs.edit().putStringSet(notifPrefsKey("deleted"), HashSet(updated)).apply()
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
        loadSavedNotificationStates()

        viewModelScope.launch {
            // الاستماع المتزامن لكلتا المجموعتين Organizations (لوحة المالك) و organizations (لوحة الموارد البشرية) ودمج حقولهما لحظياً
            try {
                suspend fun resolveDocId(collectionName: String): String {
                    val candidates = listOf(
                        trimmedCode,
                        trimmedCode.removePrefix("PT-"),
                        "PT-${trimmedCode.removePrefix("PT-")}"
                    ).distinct()
                    try {
                        for (candidate in candidates) {
                            val directDoc = firestore.collection(collectionName).document(candidate).get().await()
                            if (directDoc.exists()) return directDoc.id
                        }
                        for (candidate in candidates) {
                            for (field in listOf("orgCode", "code", "joinCode", "id", "orgId")) {
                                val q = firestore.collection(collectionName).whereEqualTo(field, candidate).limit(1).get().await()
                                if (!q.isEmpty) return q.documents.first().id
                            }
                        }
                    } catch (_: Exception) {
                    }
                    return trimmedCode
                }

                val capitalDocId = resolveDocId("Organizations")
                val lowerDocId = resolveDocId("organizations")
                val branchMatchCodes = listOf(
                    trimmedCode,
                    trimmedCode.removePrefix("PT-"),
                    lowerDocId,
                    capitalDocId
                ).distinct()

                activeCapitalDocId = capitalDocId
                activeLowerDocId = lowerDocId
                activeBranchMatchCodes = branchMatchCodes
                isManualBranchSelection = false

                latestCapitalOrgDoc = null
                latestLowerOrgDoc = null
                orgDocExtractedBranches = emptyList()
                collectionExtractedBranches = emptyList()
                subcollectionExtractedBranches = emptyList()
                capSubcollectionExtractedBranches = emptyList()

                fun attachLowerSubBranchesListener(targetOrgDocId: String) {
                    orgSubBranchesListener?.remove()
                    orgSubBranchesListener = firestore.collection("organizations")
                        .document(targetOrgDocId)
                        .collection("branches")
                        .addSnapshotListener { querySnapshot, _ ->
                            if (querySnapshot != null) {
                                subcollectionExtractedBranches = querySnapshot.documents.mapNotNull { doc ->
                                    parseBranchFromAnySource(doc, "SUB_${doc.id}", "فرع معتمد")
                                }
                                rebuildActiveBranches()
                            }
                        }
                }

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
                        if (error == null && snapshot != null && snapshot.exists()) {
                            latestLowerOrgDoc = snapshot
                            applyMergedOrganizationSnapshots(latestCapitalOrgDoc, latestLowerOrgDoc, trimmedCode)
                        }
                    }

                // مستمع استعلامي احتياطي على organizations لاكتشاف أي وثيقة محدثة حتى لو تغيّر معرف المستند أو أُنشئ لاحقاً من لوحة المؤسسة
                orgLowerQueryListener?.remove()
                orgLowerQueryListener = firestore.collection("organizations")
                    .whereIn("orgCode", branchMatchCodes.take(10))
                    .addSnapshotListener { querySnapshot, error ->
                        if (error == null && querySnapshot != null && !querySnapshot.isEmpty) {
                            val matchedDoc = querySnapshot.documents.firstOrNull { it.exists() }
                            if (matchedDoc != null) {
                                if (matchedDoc.id != activeLowerDocId) {
                                    activeLowerDocId = matchedDoc.id
                                    attachLowerSubBranchesListener(matchedDoc.id)
                                }
                                latestLowerOrgDoc = matchedDoc
                                applyMergedOrganizationSnapshots(latestCapitalOrgDoc, latestLowerOrgDoc, trimmedCode)
                            }
                        }
                    }

                // الاستماع للفروع المتعددة إذا كانت المؤسسة لديها عدة فروع في مجموعة branches
                branchesListener?.remove()
                branchesListener = firestore.collection("branches")
                    .whereIn("orgCode", branchMatchCodes.take(10))
                    .addSnapshotListener { querySnapshot, _ ->
                        if (querySnapshot != null) {
                            collectionExtractedBranches = querySnapshot.documents.mapNotNull { doc ->
                                parseBranchFromAnySource(doc, doc.id, "فرع معتمد")
                            }
                            rebuildActiveBranches()
                        }
                    }

                // الاستماع أيضاً للمجموعات الفرعية organizations/{id}/branches و Organizations/{id}/branches
                attachLowerSubBranchesListener(lowerDocId)
                orgCapSubBranchesListener?.remove()
                orgCapSubBranchesListener = firestore.collection("Organizations")
                    .document(capitalDocId)
                    .collection("branches")
                    .addSnapshotListener { querySnapshot, _ ->
                        if (querySnapshot != null) {
                            capSubcollectionExtractedBranches = querySnapshot.documents.mapNotNull { doc ->
                                parseBranchFromAnySource(doc, "CAP_SUB_${doc.id}", "فرع معتمد")
                            }
                            rebuildActiveBranches()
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

    private fun parseBranchFromAnySource(
        source: Any?,
        branchId: String,
        defaultName: String,
        fallbackRadius: Int = 300
    ): CloudBranchLocation? {
        val nestedGeo = when (source) {
            is DocumentSnapshot -> (source.get("geofence") ?: source.get("location") ?: source.get("coordinates") ?: source.get("center")) as? Map<*, *>
            is Map<*, *> -> (source["geofence"] ?: source["location"] ?: source["coordinates"] ?: source["center"]) as? Map<*, *>
            else -> null
        }
        val lat = readDoubleFlexible(source, "geofenceLat", "centerLat", "latitude", "lat")
            ?: readDoubleFlexible(nestedGeo, "geofenceLat", "centerLat", "latitude", "lat")
            ?: return null
        val lng = readDoubleFlexible(source, "geofenceLng", "centerLng", "longitude", "lng")
            ?: readDoubleFlexible(nestedGeo, "geofenceLng", "centerLng", "longitude", "lng")
            ?: return null
        if (lat == 0.0 && lng == 0.0) return null

        val rad = (readDoubleFlexible(source, "geofenceRadius", "radiusMeters", "radius")
            ?: readDoubleFlexible(nestedGeo, "geofenceRadius", "radiusMeters", "radius"))?.toInt()
            ?: fallbackRadius
        val name = readStringFlexible(source, "name", "locationName", "branchName", "siteName", "geofenceName", "title")
            ?: readStringFlexible(nestedGeo, "name", "locationName", "branchName")
            ?: defaultName
        val addr = readStringFlexible(source, "address", "locationAddress", "description") ?: name
        return CloudBranchLocation(
            id = branchId,
            name = name,
            address = addr,
            latitude = lat,
            longitude = lng,
            radiusMeters = rad.coerceAtLeast(10)
        )
    }

    private fun applyMergedOrganizationSnapshots(
        capitalDoc: DocumentSnapshot?,
        lowerDoc: DocumentSnapshot?,
        fallbackCode: String
    ) {
        // أولوية الإدارة التنفيذية (organizations) لإعدادات المقر والدوام والهوية، وأولوية مالك النظام (Organizations) للاشتراك والصلاحيات
        val hrFirstDocs = listOfNotNull(lowerDoc, capitalDoc)
        val adminFirstDocs = listOfNotNull(capitalDoc, lowerDoc)
        if (hrFirstDocs.isEmpty()) return

        fun readStrFromDocs(sourceDocs: List<DocumentSnapshot>, vararg keys: String): String? =
            sourceDocs.firstNotNullOfOrNull { readStringFlexible(it, *keys) }

        fun readDblFromDocs(sourceDocs: List<DocumentSnapshot>, vararg keys: String): Double? =
            sourceDocs.firstNotNullOfOrNull { readDoubleFlexible(it, *keys) }

        val subMap = adminFirstDocs.firstNotNullOfOrNull { it.get("subscription") as? Map<*, *> }
        val featuresMap = adminFirstDocs.firstNotNullOfOrNull { it.get("features") as? Map<*, *> }

        val resolvedOrgName = readStrFromDocs(hrFirstDocs, "name", "orgName", "organizationName") ?: fallbackCode
        joinedOrgName.value = resolvedOrgName
        if (resolvedOrgName.isNotBlank() && resolvedOrgName != fallbackCode) {
            sharedPrefs.edit().putString("orgName", resolvedOrgName).apply()
        }
        activeOrgType.value = readStrFromDocs(hrFirstDocs, "orgType", "type", "category") ?: ""
        orgPrimaryColorHex.value = readStrFromDocs(hrFirstDocs, "themeColor", "primaryColor", "color")
        orgLogoBase64.value = readStrFromDocs(hrFirstDocs, "logo", "logoBase64", "logoUrl")

        val isLifetime = adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("isLifetime") }
            ?: (subMap?.get("isLifetime") as? Boolean)
            ?: adminFirstDocs.any {
                val lt = (it.getString("licenseType") ?: it.getString("planType") ?: "").lowercase()
                lt == "lifetime" || lt.contains("مدى الحياة") || lt.contains("مملوك")
            } || ((subMap?.get("type") as? String ?: subMap?.get("planName") as? String ?: "").lowercase().let {
                it.contains("lifetime") || it.contains("مدى الحياة") || it.contains("مملوك")
            })
        orgIsLifetime.value = isLifetime

        val rawSubEnd = readStrFromDocs(adminFirstDocs, "subscriptionEnd")
            ?: readStringFlexible(subMap, "endDate", "subscriptionEnd")
            ?: ""
        orgSubscriptionEnd.value = if (isLifetime) {
            "ترخيص مدى الحياة (مملوك بالكامل)"
        } else {
            rawSubEnd
        }

        // قراءة التفعيلات والخواص الممنوحة للمؤسسة من مالك النظام (features)
        featureAllowLeaveRequests.value = (featuresMap?.get("allowLeaveRequests") as? Boolean)
            ?: adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("allowLeaveRequests") }
            ?: true
        featureAllowMultipleLocations.value = (featuresMap?.get("allowMultipleLocations") as? Boolean)
            ?: adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("allowMultipleLocations") }
            ?: true
        featureStrictDeviceBinding.value = (featuresMap?.get("strictDeviceBinding") as? Boolean)
            ?: adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("strictDeviceBinding") }
            ?: true
        featureAllowAnnouncements.value = (featuresMap?.get("allowAnnouncements") as? Boolean)
            ?: adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("allowAnnouncements") }
            ?: true

        val subStatus = readStringFlexible(subMap, "status")?.lowercase() ?: ""
        val docStatus = readStrFromDocs(adminFirstDocs, "status")?.lowercase() ?: ""
        val boolActive = adminFirstDocs.firstNotNullOfOrNull { it.getBoolean("isActive") } ?: true
        orgIsActive.value = boolActive && docStatus != "suspended" && subStatus != "suspended"

        val docAnnouncement = readStrFromDocs(hrFirstDocs, "announcement", "urgentAnnouncement", "notice", "broadcastMessage")
        val hasAnnouncementField = hrFirstDocs.any {
            it.contains("announcement") || it.contains("urgentAnnouncement") || it.contains("notice") || it.contains("broadcastMessage")
        }
        if (!featureAllowAnnouncements.value) {
            orgAnnouncement.value = ""
        } else if (!docAnnouncement.isNullOrBlank()) {
            orgAnnouncement.value = docAnnouncement
        } else if (hasAnnouncementField) {
            orgAnnouncement.value = ""
        }

        val start = readStrFromDocs(hrFirstDocs, "workStartTime", "startTime")
        val end = readStrFromDocs(hrFirstDocs, "workEndTime", "endTime")
        val grace = readDblFromDocs(hrFirstDocs, "gracePeriodMinutes", "gracePeriod", "lateGraceMinutes")?.toInt()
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

        // قراءة النطاق الجغرافي الرئيسي بأولوية لوحة المؤسسة (organizations) ثم لوحة المالك (Organizations)
        val mainBranch = hrFirstDocs.firstNotNullOfOrNull { doc ->
            parseBranchFromAnySource(
                source = doc,
                branchId = "MAIN_BRANCH",
                defaultName = "المقر الرئيسي - ${joinedOrgName.value}"
            )
        }

        val extractedBranches = mutableListOf<CloudBranchLocation>()
        if (mainBranch != null) {
            extractedBranches.add(mainBranch)
        }

        // دعم مصفوفة الفروع داخل مستند المؤسسة (branches أو locations أو geofences) بأولوية لوحة المؤسسة
        if (featureAllowMultipleLocations.value) {
            val rawBranchesList = hrFirstDocs.firstNotNullOfOrNull {
                ((it.get("branches") ?: it.get("locations") ?: it.get("geofences")) as? List<*>)
                    ?.takeIf { list -> list.isNotEmpty() }
            }
            rawBranchesList?.forEachIndexed { index, item ->
                val bMap = item as? Map<*, *> ?: return@forEachIndexed
                val parsed = parseBranchFromAnySource(
                    source = bMap,
                    branchId = "BRANCH_$index",
                    defaultName = "فرع #${index + 1}",
                    fallbackRadius = mainBranch?.radiusMeters ?: 300
                ) ?: return@forEachIndexed
                extractedBranches.add(parsed)
            }
        }

        orgDocExtractedBranches = extractedBranches
        rebuildActiveBranches()
    }

    private fun rebuildActiveBranches() {
        val combined = if (featureAllowMultipleLocations.value) {
            val map = linkedMapOf<String, CloudBranchLocation>()
            orgDocExtractedBranches.forEach { map[it.id] = it }
            collectionExtractedBranches.forEach { map[it.id] = it }
            subcollectionExtractedBranches.forEach { map[it.id] = it }
            capSubcollectionExtractedBranches.forEach { map[it.id] = it }
            map.values.toList()
        } else {
            val mainOnly = orgDocExtractedBranches.filter { it.id == "MAIN_BRANCH" }
            if (mainOnly.isNotEmpty()) mainOnly
            else (collectionExtractedBranches + subcollectionExtractedBranches + capSubcollectionExtractedBranches + orgDocExtractedBranches).take(1)
        }

        _orgBranches.value = combined
        if (combined.isEmpty()) return

        // اختيار الفرع المحدد يدوياً أو أقرب فرع تلقائياً بناءً على إحداثيات GPS الحالية
        val hasDeviceFix = _deviceLat.value != 0.0 || _deviceLng.value != 0.0
        val manualBranch = if (isManualBranchSelection) {
            combined.firstOrNull { it.id == _selectedBranchId.value }
        } else null

        val chosen = manualBranch
            ?: if (hasDeviceFix && combined.size > 1) {
                combined.minByOrNull {
                    calculateDistanceMeters(it.latitude, it.longitude, _deviceLat.value, _deviceLng.value)
                }
            } else {
                combined.firstOrNull { it.id == _selectedBranchId.value }
            }
            ?: combined.first()

        applyActiveBranch(chosen)
    }

    fun selectBranchLocation(branch: CloudBranchLocation) {
        isManualBranchSelection = true
        _selectedBranchId.value = branch.id
        applyActiveBranch(branch)
    }

    private fun applyActiveBranch(branch: CloudBranchLocation) {
        _selectedBranchId.value = branch.id
        joinedBranchName.value = branch.name
        _branchLat.value = branch.latitude
        _branchLng.value = branch.longitude
        _geofenceRadiusMeters.value = branch.radiusMeters
        val hasDeviceFix = _deviceLat.value != 0.0 || _deviceLng.value != 0.0
        _simulatedDistanceMeters.value = if (hasDeviceFix) {
            calculateDistanceMeters(
                branch.latitude,
                branch.longitude,
                _deviceLat.value,
                _deviceLng.value
            )
        } else {
            -1
        }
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
                        geofenceStatus = doc.getString("geofenceStatus") ?: "داخل مقر العمل",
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

        val hasBranchFix = _branchLat.value != 0.0 || _branchLng.value != 0.0
        _simulatedDistanceMeters.value = if (hasBranchFix) {
            calculateDistanceMeters(_branchLat.value, _branchLng.value, lat, lng)
        } else {
            -1
        }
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

    private suspend fun syncOrganizationLocationFromServer() {
        val orgCode = joinedOrgCode.value
        if (orgCode.isBlank()) return
        withTimeoutOrNull(2500L) {
            try {
                if (activeLowerDocId.isNotBlank()) {
                    val lowerDoc = firestore.collection("organizations")
                        .document(activeLowerDocId)
                        .get(Source.SERVER)
                        .await()
                    if (lowerDoc.exists()) {
                        latestLowerOrgDoc = lowerDoc
                    }
                }
                if (activeBranchMatchCodes.isNotEmpty()) {
                    val lowerQuery = firestore.collection("organizations")
                        .whereIn("orgCode", activeBranchMatchCodes.take(10))
                        .get(Source.SERVER)
                        .await()
                    val matchedLower = lowerQuery.documents.firstOrNull { it.exists() }
                    if (matchedLower != null) {
                        activeLowerDocId = matchedLower.id
                        latestLowerOrgDoc = matchedLower
                    }
                }
                if (activeCapitalDocId.isNotBlank()) {
                    val capDoc = firestore.collection("Organizations")
                        .document(activeCapitalDocId)
                        .get(Source.SERVER)
                        .await()
                    if (capDoc.exists()) {
                        latestCapitalOrgDoc = capDoc
                    }
                }
                if (activeBranchMatchCodes.isNotEmpty()) {
                    val branchesSnap = firestore.collection("branches")
                        .whereIn("orgCode", activeBranchMatchCodes.take(10))
                        .get(Source.SERVER)
                        .await()
                    collectionExtractedBranches = branchesSnap.documents.mapNotNull { doc ->
                        parseBranchFromAnySource(doc, doc.id, "فرع معتمد")
                    }
                }
                if (activeLowerDocId.isNotBlank()) {
                    val subSnap = firestore.collection("organizations")
                        .document(activeLowerDocId)
                        .collection("branches")
                        .get(Source.SERVER)
                        .await()
                    subcollectionExtractedBranches = subSnap.documents.mapNotNull { doc ->
                        parseBranchFromAnySource(doc, "SUB_${doc.id}", "فرع معتمد")
                    }
                }
                applyMergedOrganizationSnapshots(latestCapitalOrgDoc, latestLowerOrgDoc, orgCode)
            } catch (_: Exception) {
            }
        }
    }

    fun verifyGeofenceBeforeBiometrics(onGeofencePassed: () -> Unit) {
        viewModelScope.launch {
            _verificationState.value = VerificationState.CHECKING_GEOFENCE
            _verificationMessage.value = "جاري التحقق من موقعك مقارنة بمقر العمل..."

            syncOrganizationLocationFromServer()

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

            val hasBranchConfig = (_branchLat.value != 0.0 || _branchLng.value != 0.0) && _geofenceRadiusMeters.value > 0
            if (!hasBranchConfig) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "لم يتم تحديد الموقع الجغرافي لمقر العمل من لوحة الإدارة بعد."
                delay(4000)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            val distance = _simulatedDistanceMeters.value
            val radius = _geofenceRadiusMeters.value
            val isInside = distance in 0..radius
            val activeBranchTitle = joinedBranchName.value.ifBlank { "المقر الرئيسي" }

            if (!isInside) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "أنت لست في الموقع الصحيح من مقر العمل ($activeBranchTitle). يُرجى التواجد داخل مقر العمل لتسجيل البصمة."
                delay(4500)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            _verificationState.value = VerificationState.SCANNING_BIOMETRICS
            _verificationMessage.value = "تم التحقق من تواجدك في مقر العمل.. يرجى وضع بصمتك الآن"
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
                _verificationMessage.value = "جاري التحقق من موقعك مقارنة بمقر العمل..."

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

            val hasBranchConfig = (_branchLat.value != 0.0 || _branchLng.value != 0.0) && _geofenceRadiusMeters.value > 0
            if (!hasBranchConfig) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "لم يتم تحديد الموقع الجغرافي لمقر العمل من لوحة الإدارة بعد."
                delay(4000)
                _verificationState.value = VerificationState.IDLE
                _verificationMessage.value = ""
                return@launch
            }

            val distance = _simulatedDistanceMeters.value
            val radius = _geofenceRadiusMeters.value
            val isInside = distance in 0..radius
            val activeBranchTitle = joinedBranchName.value.ifBlank { "المقر الرئيسي" }

            if (!isInside) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "أنت لست في الموقع الصحيح من مقر العمل ($activeBranchTitle). يُرجى التواجد داخل مقر العمل لتسجيل البصمة."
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
            val geofenceLabel = "داخل مقر العمل"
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
            syncOrganizationLocationFromServer()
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
        orgLowerQueryListener?.remove()
        branchesListener?.remove()
        orgSubBranchesListener?.remove()
        orgCapSubBranchesListener?.remove()
        announcementsListener?.remove()
        attendanceListener?.remove()
        requestsListener?.remove()
        employeeProfileListener?.remove()
        notificationsListener?.remove()
    }
}
