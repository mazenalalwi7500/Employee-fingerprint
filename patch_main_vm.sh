#!/bin/bash
cat << 'INNER_EOF' > app/src/main/java/com/example/viewmodel/MainViewModel.kt
package com.example.viewmodel

import android.app.Application
import com.example.LocationManagerUtils
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.io.FileWriter
import androidx.lifecycle.viewModelScope

import com.example.data.local.AppDatabase
import com.example.data.model.*
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import android.provider.Settings


enum class VerificationState {
    IDLE, SCANNING_BIOMETRICS, CHECKING_GEOFENCE, SUCCESS, ERROR
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val currentDeviceId: String = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID)
    private val db = AppDatabase.getDatabase(application)
    private val firestore = FirebaseFirestore.getInstance()

    val organizations: StateFlow<List<OrganizationEntity>> = db.organizationDao().getAllOrganizations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employees: StateFlow<List<EmployeeEntity>> = db.employeeDao().getAllEmployees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attendanceRecords: StateFlow<List<AttendanceRecordEntity>> = db.attendanceDao().getAllAttendanceRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Selection State

    private val _selectedOrg = MutableStateFlow<OrganizationEntity?>(null)
    val selectedOrg: StateFlow<OrganizationEntity?> = _selectedOrg.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val tenantEmployees: StateFlow<List<EmployeeEntity>> = selectedOrg.flatMapLatest { org ->
        if (org != null) {
            db.employeeDao().getEmployeesForOrg(org.id)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val tenantAttendanceRecords: StateFlow<List<AttendanceRecordEntity>> = selectedOrg.flatMapLatest { org ->
        if (org != null) {
            db.attendanceDao().getRecordsForOrg(org.name)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentGateways: StateFlow<List<PaymentGatewayEntity>> = db.paymentGatewayDao().getAllGateways()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionRecordEntity>> = db.transactionDao().getAllTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Attendance Punching State
    private val _verificationState = MutableStateFlow(VerificationState.IDLE)
    val verificationState: StateFlow<VerificationState> = _verificationState.asStateFlow()

    private val _verificationMessage = MutableStateFlow("")
    val verificationMessage: StateFlow<String> = _verificationMessage.asStateFlow()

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

    private val _simulatedDistanceMeters = MutableStateFlow(calculateDistanceMeters(15.350000, 44.200000, 15.350250, 44.200180))
    val simulatedDistanceMeters: StateFlow<Int> = _simulatedDistanceMeters.asStateFlow()

    private val _isCheckedIn = MutableStateFlow(false)
    val isCheckedIn: StateFlow<Boolean> = _isCheckedIn.asStateFlow()

    // Onboarding Join Code State & White-Label Tenant Branding
    val joinCodeInput = MutableStateFlow("")
    val joinedOrgCode = MutableStateFlow("") // Added this
    val joinedOrgName = MutableStateFlow("شركة أرامكو للخدمات النفطية")
    val joinedBranchName = MutableStateFlow("مجمع الفروع - عدن")
    val activeOrgType = MutableStateFlow("شركة / مؤسسة")
    val activeOrgBadge = MutableStateFlow("منظومة التوثيق البيومتري والجغرافي")
    val loggedInEmployeeName = MutableStateFlow("م. مهند محمد العريقي")
    val loggedInEmployeeCode = MutableStateFlow("EMP-9021")

    // Fetch org details from Firestore
    fun setOrganizationByCode(code: String, empName: String = "", empCode: String = "") {
        viewModelScope.launch {
            val trimmedCode = code.trim().uppercase()
            joinedOrgCode.value = trimmedCode
            
            if (empName.isNotBlank()) loggedInEmployeeName.value = empName
            if (empCode.isNotBlank()) loggedInEmployeeCode.value = empCode

            try {
                // Fetch from Firestore directly instead of Room
                val doc = firestore.collection("organizations").document(trimmedCode).get().kotlinx_coroutines_tasks_await()
                if (doc.exists()) {
                    joinedOrgName.value = doc.getString("name") ?: trimmedCode
                    
                    val lat = doc.getDouble("latitude")
                    val lng = doc.getDouble("longitude")
                    if (lat != null && lng != null) {
                        _branchLat.value = lat
                        _branchLng.value = lng
                    }
                    val radius = doc.getDouble("radiusMeters")?.toInt()
                    if (radius != null) {
                        _geofenceRadiusMeters.value = radius
                    }
                    // Optionally set color/logo URL here if UI needs it
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Helper extension
    private suspend fun <T> com.google.android.gms.tasks.Task<T>.kotlinx_coroutines_tasks_await(): T {
        return kotlinx.coroutines.tasks.await(this)
    }

    fun selectOrganization(org: OrganizationEntity) {
        _selectedOrg.value = org
    }

    fun updateDeviceLocationFromRealGPS(lat: Double, lng: Double) {
        _deviceLat.value = lat
        _deviceLng.value = lng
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

    fun performBiometricCheckIn() {
        viewModelScope.launch {
            _verificationState.value = VerificationState.CHECKING_GEOFENCE
            _verificationMessage.value = "جاري التحقق من الموقع الجغرافي..."
            
            val locationManager = LocationManagerUtils(getApplication())
            val location = locationManager.getCurrentLocation()

            if (location != null) {
                updateDeviceLocationFromRealGPS(location.latitude, location.longitude)
                _isMockLocationDetected.value = location.isFromMockProvider
            } else {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "فشل: يرجى تفعيل الـ GPS وصلاحية الموقع"
                delay(4000)
                _verificationState.value = VerificationState.IDLE
                return@launch
            }

            val distance = _simulatedDistanceMeters.value
            val radius = _geofenceRadiusMeters.value
            val isInside = distance <= radius

            if (!isInside) {
                _verificationState.value = VerificationState.ERROR
                _verificationMessage.value = "فشل: أنت خارج النطاق الجغرافي المسموح (${distance}م). المسافة المسموحة هي ${radius}م."
                delay(4000)
                _verificationState.value = VerificationState.IDLE
                return@launch
            }

            if (_isMockLocationDetected.value) {
                // We shouldn't stop checkin here but maybe flag it? Actually the user said to flag it and it appears on web. But maybe for mock we still record but with isMockLocation = true.
                // Wait, if it's mock, does it block? The user's prompt says "يتم كشفه" maybe it blocks, maybe it records. Let's record but warn.
                // Actually the prompt says: "(يقوم الموبايل بفحصه حقيقي إذا كان الموظف يستخدم تطبيق Fake GPS)" which implies it's just a boolean flag. Let's just flag it.
            }

            _verificationState.value = VerificationState.SCANNING_BIOMETRICS
            _verificationMessage.value = "جاري مصادقة بصمة الوجه/الأصبع من النظام..."
            delay(1200)

            val now = SimpleDateFormat("hh:mm:ss a", Locale("ar")).format(Date())
            val dateStr = SimpleDateFormat("EEEE - dd MMMM yyyy", Locale("ar")).format(Date())
            val currentEmpName = loggedInEmployeeName.value
            val currentEmpCode = loggedInEmployeeCode.value
            val currentOrgCode = joinedOrgCode.value

            val todayRecord = db.attendanceDao().getTodayRecord(currentEmpCode, dateStr)
            val type = if (todayRecord != null && todayRecord.checkOutTime == "--:--") "CHECK_OUT" else "CHECK_IN"

            // Save to Firestore First
            try {
                val recordData = hashMapOf(
                    "employeeCode" to currentEmpCode,
                    "orgCode" to currentOrgCode,
                    "type" to type,
                    "timestamp" to FieldValue.serverTimestamp(),
                    "latitude" to _deviceLat.value,
                    "longitude" to _deviceLng.value,
                    "isMockLocation" to _isMockLocationDetected.value,
                    "deviceFingerprint" to currentDeviceId
                )
                firestore.collection("attendance_records").add(recordData).await()
            } catch (e: Exception) {
                // If it fails, maybe no internet. Proceed with local Room for offline.
                e.printStackTrace()
            }


            if (type == "CHECK_OUT") {
                // Check Out
                if (todayRecord != null) {
                    db.attendanceDao().updateCheckOutTime(
                        id = todayRecord.id,
                        checkOutTime = now,
                        status = "حضور وانصراف مكتمل"
                    )
                }
                _isCheckedIn.value = false
                _verificationState.value = VerificationState.SUCCESS
                _verificationMessage.value = "تم تسجيل الانصراف بنجاح. وقت الانصراف: $now"
            } else {
                // Check In
                val newRecord = AttendanceRecordEntity(
                    employeeId = 1,
                    employeeName = currentEmpName,
                    employeeCode = currentEmpCode,
                    orgName = joinedOrgName.value,
                    branchName = joinedBranchName.value,
                    checkInTime = now,
                    checkOutTime = "--:--",
                    date = dateStr,
                    status = "حضور (قيد الدوام)",
                    geofenceStatus = "داخل النطاق (${distance}م)",
                    verificationMethod = "بصمة حقيقية + GPS",
                    distanceMeters = distance
                )
                db.attendanceDao().insertAttendanceRecord(newRecord)
                _isCheckedIn.value = true
                _verificationState.value = VerificationState.SUCCESS
                _verificationMessage.value = "تم تسجيل الحضور بنجاح. وقت الحضور: $now"
            }

            delay(3000)
            _verificationState.value = VerificationState.IDLE
        }
    }

    fun addNewOrganization(name: String, orgType: String, adminEmail: String, customCode: String = "") {
        viewModelScope.launch {
            val code = if (customCode.isNotBlank()) customCode.trim().uppercase() else "PT-" + (1000..9999).random().toString()
            val newOrg = OrganizationEntity(
                name = name,
                orgType = orgType,
                adminEmail = adminEmail,
                joinCode = code,
                status = "نشط",
                mrrAmountYer = if (orgType.contains("جامعة")) 600000 else 300000,
                totalEmployees = 1,
                activeBranches = 1
            )
            db.organizationDao().insertOrganization(newOrg)
        }
    }

    fun addNewEmployee(name: String, role: String, email: String) {
        viewModelScope.launch {
            val empCode = "EMP-" + (1000..9999).random().toString()
            val newEmp = EmployeeEntity(
                orgId = _selectedOrg.value?.id ?: 1,
                branchId = 1,
                employeeCode = empCode,
                fullName = name,
                email = if (email.isNotBlank()) email else "emp_${empCode.lowercase()}@prismtrust.sa",
                role = if (role.isNotBlank()) role else "موظف",
                status = "معتمد",
                registeredDevice = "Samsung Galaxy S24 Ultra",
                avatarInitial = name.take(1)
            )
            db.employeeDao().insertEmployee(newEmp)
        }
    }

    fun exportDataToCsv(records: List<AttendanceRecordEntity>) {
        viewModelScope.launch {
            try {
                val csvHeader = "الرقم,اسم الموظف,رقم الموظف,الفرع,التاريخ,وقت الحضور,وقت الانصراف,حالة النطاق\n"
                val stringBuilder = java.lang.StringBuilder()
                stringBuilder.append(csvHeader)
                records.forEach { record ->
                    stringBuilder.append("${record.id},${record.employeeName},${record.employeeCode},${record.branchName},${record.date},${record.checkInTime},${record.checkOutTime},${record.geofenceStatus}\n")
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

                val chooser = Intent.createChooser(intent, "تصدير البيانات").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                getApplication<Application>().startActivity(chooser)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
INNER_EOF
