package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed class AuthUiState {
    object Idle : AuthUiState()
    object Loading : AuthUiState()
    data class Success(
        val user: FirebaseUser?,
        val orgCode: String,
        val employeeCode: String,
        val employeeName: String
    ) : AuthUiState()
    data class Error(val message: String) : AuthUiState()
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val firestore: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val sharedPrefs = application.getSharedPreferences("prism_trust_prefs", Context.MODE_PRIVATE)

    private val _orgCode = MutableStateFlow("")
    val orgCode: StateFlow<String> = _orgCode.asStateFlow()

    private val _empCode = MutableStateFlow("")
    val empCode: StateFlow<String> = _empCode.asStateFlow()

    private val _previewOrgName = MutableStateFlow<String?>(null)
    val previewOrgName: StateFlow<String?> = _previewOrgName.asStateFlow()

    private val _previewPrimaryColor = MutableStateFlow<String?>(null)
    val previewPrimaryColor: StateFlow<String?> = _previewPrimaryColor.asStateFlow()

    private val _previewOrgLogo = MutableStateFlow<String?>(null)
    val previewOrgLogo: StateFlow<String?> = _previewOrgLogo.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private val _currentUser = MutableStateFlow<FirebaseUser?>(null)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private var orgPreviewJob: Job? = null

    init {
        checkLoggedInState()
    }

    /**
     * تحويل الأرقام العربية المشرقية (٠١٢٣٤٥٦٧٨٩) إلى أرقام إنجليزية نظامية،
     * وإزالة الفراغات والعلامات الخفية (Unicode LTR/RTL marks)
     */
    private fun normalizeInput(raw: String): String {
        return raw.trim()
            .replace("\u200E", "")
            .replace("\u200F", "")
            .map { ch ->
                when (ch) {
                    '٠' -> '0'
                    '١' -> '1'
                    '٢' -> '2'
                    '٣' -> '3'
                    '٤' -> '4'
                    '٥' -> '5'
                    '٦' -> '6'
                    '٧' -> '7'
                    '٨' -> '8'
                    '٩' -> '9'
                    else -> ch
                }
            }.joinToString("").trim()
    }

    private fun cleanOrgCode(raw: String): String {
        return normalizeInput(raw)
            .uppercase()
            .removePrefix("PT-")
            .removePrefix("PT_")
            .trim()
    }

    private fun checkLoggedInState() {
        val isLoggedIn = sharedPrefs.getBoolean("isLoggedIn", false)
        val savedOrgCode = sharedPrefs.getString("orgCode", null)
        val savedEmpCode = sharedPrefs.getString("empCode", null)
        val savedEmpName = sharedPrefs.getString("empName", "الموظف") ?: "الموظف"
        val savedPass = sharedPrefs.getString("password", "") ?: ""

        if (isLoggedIn && !savedOrgCode.isNullOrBlank() && !savedEmpCode.isNullOrBlank()) {
            _orgCode.value = savedOrgCode
            _empCode.value = savedEmpCode
            _password.value = savedPass
            _currentUser.value = auth.currentUser
            _authState.value = AuthUiState.Success(auth.currentUser, savedOrgCode, savedEmpCode, savedEmpName)
        } else {
            _currentUser.value = null
            _authState.value = AuthUiState.Idle
        }
    }

    fun onOrgCodeChange(code: String) {
        _orgCode.value = code
        if (_authState.value is AuthUiState.Error) {
            _authState.value = AuthUiState.Idle
        }
        val trimmed = normalizeInput(code).uppercase()
        orgPreviewJob?.cancel()
        if (trimmed.length >= 3) {
            orgPreviewJob = viewModelScope.launch {
                delay(350)
                try {
                    val docs = findOrganizationDocs(trimmed)
                    if (docs.isNotEmpty()) {
                        _previewOrgName.value = docs.firstNotNullOfOrNull { it.getString("name")?.takeIf { s -> s.isNotBlank() } ?: it.getString("orgName")?.takeIf { s -> s.isNotBlank() } }
                        _previewPrimaryColor.value = docs.firstNotNullOfOrNull { it.getString("themeColor")?.takeIf { s -> s.isNotBlank() } ?: it.getString("primaryColor")?.takeIf { s -> s.isNotBlank() } }
                        _previewOrgLogo.value = docs.firstNotNullOfOrNull { it.getString("logo")?.takeIf { s -> s.isNotBlank() } ?: it.getString("logoBase64")?.takeIf { s -> s.isNotBlank() } ?: it.getString("logoUrl")?.takeIf { s -> s.isNotBlank() } }
                    } else {
                        _previewOrgName.value = null
                        _previewPrimaryColor.value = null
                        _previewOrgLogo.value = null
                    }
                } catch (_: Exception) {
                    _previewOrgName.value = null
                    _previewOrgLogo.value = null
                }
            }
        } else {
            _previewOrgName.value = null
            _previewPrimaryColor.value = null
            _previewOrgLogo.value = null
        }
    }

    fun onEmpCodeChange(newCode: String) {
        _empCode.value = newCode
        if (_authState.value is AuthUiState.Error) {
            _authState.value = AuthUiState.Idle
        }
    }

    fun onPasswordChange(newPass: String) {
        _password.value = newPass
        if (_authState.value is AuthUiState.Error) {
            _authState.value = AuthUiState.Idle
        }
    }

    private suspend fun findOrganizationDocs(code: String): List<DocumentSnapshot> {
        val normalized = normalizeInput(code).uppercase()
        val orgCollections = listOf("Organizations", "organizations")
        val fieldsToCheck = listOf("orgCode", "code", "joinCode", "id", "orgId")
        val candidateCodes = mutableSetOf(normalized)
        if (normalized.startsWith("PT-")) {
            candidateCodes.add(normalized.removePrefix("PT-"))
        } else {
            candidateCodes.add("PT-$normalized")
        }

        val foundDocs = mutableListOf<DocumentSnapshot>()
        val seenIds = mutableSetOf<String>()

        for (col in orgCollections) {
            for (candidate in candidateCodes) {
                try {
                    val directDoc = firestore.collection(col).document(candidate).get().await()
                    if (directDoc.exists() && directDoc.id !in seenIds) {
                        foundDocs.add(directDoc)
                        seenIds.add(directDoc.id)
                    }
                } catch (_: Exception) {
                }
                for (field in fieldsToCheck) {
                    try {
                        val query = firestore.collection(col)
                            .whereEqualTo(field, candidate)
                            .limit(1)
                            .get()
                            .await()
                        for (doc in query.documents) {
                            if (doc.exists() && doc.id !in seenIds) {
                                foundDocs.add(doc)
                                seenIds.add(doc.id)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return foundDocs
    }

    /**
     * بحث فائق المرونة عن وثيقة الموظف في Firestore:
     * 1. يدعم الأرقام العربية والإنجليزية (مثل ١٠١ و 101).
     * 2. يدعم كتابة الرقم بدون أو مع بادئة EMP- (مثل 101 أو EMP-101).
     * 3. يبحث في المجموعات الرئيسية (employees, Employees) وفي المجموعات الفرعية داخل المؤسسة (Organizations/{org}/employees).
     * 4. يدعم مطابقة الحقول كـ String و Long (في حال تم حفظ الرقم في لوحة الويب كـ Number).
     * 5. استرجاع قائمة موظفي المؤسسة ومطابقتهم داخلياً كحل شامل يمنع أي فشل في البحث.
     */
    private suspend fun findEmployeeDoc(
        empCodeRaw: String,
        orgCodeRaw: String,
        orgDocs: List<DocumentSnapshot>
    ): DocumentSnapshot? {
        val empCode = normalizeInput(empCodeRaw).uppercase()
        val orgCode = normalizeInput(orgCodeRaw).uppercase()
        val orgDocIds = orgDocs.map { it.id.uppercase() }.toSet()
        val cleanOrg = cleanOrgCode(orgCode)

        // تجهيز كل الاحتمالات الممكنة للرقم الوظيفي
        val candidateCodes = mutableSetOf<String>()
        candidateCodes.add(empCode)

        val stripped = empCode.removePrefix("EMP-")
            .removePrefix("EMP_")
            .removePrefix("EMP")
            .removePrefix("E-")
            .trim()
        if (stripped.isNotEmpty()) {
            candidateCodes.add(stripped)
            candidateCodes.add("EMP-$stripped")
            candidateCodes.add("EMP_$stripped")
            candidateCodes.add("EMP$stripped")
            stripped.toIntOrNull()?.let { num ->
                candidateCodes.add(num.toString())
                candidateCodes.add("EMP-%03d".format(num))
                candidateCodes.add("EMP-%04d".format(num))
            }
        }

        val empCollections = listOf("employees", "Employees")
        val fieldsToCheck = listOf("employeeId", "employeeCode", "empCode", "code", "id", "empId", "badgeNumber")

        fun matchesOrg(doc: DocumentSnapshot): Boolean {
            val docOrg = (doc.getString("orgCode")
                ?: doc.getString("organizationCode")
                ?: doc.getString("joinCode")
                ?: doc.getString("orgId")
                ?: "").trim().uppercase()
            if (docOrg.isEmpty()) return true
            val cleanDocOrg = cleanOrgCode(docOrg)
            return docOrg == orgCode || docOrg in orgDocIds || cleanDocOrg == cleanOrg
        }

        // 1. فحص المجموعات الفرعية داخل وثائق المؤسسة (Organizations/{org}/employees)
        for (orgDoc in orgDocs) {
            for (subColName in listOf("employees", "Employees")) {
                val subCol = orgDoc.reference.collection(subColName)
                for (cand in candidateCodes) {
                    try {
                        val subDirect = subCol.document(cand).get().await()
                        if (subDirect.exists()) return subDirect
                    } catch (_: Exception) {
                    }
                    for (field in fieldsToCheck) {
                        try {
                            val qStr = subCol.whereEqualTo(field, cand).limit(1).get().await()
                            if (!qStr.isEmpty) return qStr.documents.first()
                            val candLong = cand.toLongOrNull()
                            if (candLong != null) {
                                val qLong = subCol.whereEqualTo(field, candLong).limit(1).get().await()
                                if (!qLong.isEmpty) return qLong.documents.first()
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }

        // 2. فحص المجموعات الرئيسية (employees و Employees)
        for (col in empCollections) {
            val colRef = firestore.collection(col)

            // Direct ID & Composite ID
            for (cand in candidateCodes) {
                try {
                    val directDoc = colRef.document(cand).get().await()
                    if (directDoc.exists() && matchesOrg(directDoc)) return directDoc
                } catch (_: Exception) {
                }
                for (orgCandidate in listOf(orgCode, cleanOrg)) {
                    try {
                        val compositeDoc1 = colRef.document("${orgCandidate}_$cand").get().await()
                        if (compositeDoc1.exists()) return compositeDoc1
                        val compositeDoc2 = colRef.document("${cand}_$orgCandidate").get().await()
                        if (compositeDoc2.exists()) return compositeDoc2
                    } catch (_: Exception) {
                    }
                }
            }

            // Field Queries
            for (field in fieldsToCheck) {
                for (cand in candidateCodes) {
                    try {
                        val queryStr = colRef.whereEqualTo(field, cand).get().await()
                        val matchStr = queryStr.documents.firstOrNull { matchesOrg(it) }
                        if (matchStr != null) return matchStr

                        val candLong = cand.toLongOrNull()
                        if (candLong != null) {
                            val queryLong = colRef.whereEqualTo(field, candLong).get().await()
                            val matchLong = queryLong.documents.firstOrNull { matchesOrg(it) }
                            if (matchLong != null) return matchLong
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }

        // 3. البحث الاحتياطي الشامل (Fallback In-Memory Matching)
        for (orgTarget in listOf(orgCode, cleanOrg, "PT-$cleanOrg")) {
            for (col in empCollections) {
                try {
                    val orgEmployees = firestore.collection(col)
                        .whereEqualTo("orgCode", orgTarget)
                        .get()
                        .await()
                    for (doc in orgEmployees.documents) {
                        val docId = normalizeInput(doc.id).uppercase()
                        val docEmpId = normalizeInput(doc.getString("employeeId") ?: doc.get("employeeId")?.toString() ?: "").uppercase()
                        val docEmpCode = normalizeInput(doc.getString("employeeCode") ?: doc.get("employeeCode")?.toString() ?: "").uppercase()
                        val docCode = normalizeInput(doc.getString("code") ?: doc.get("code")?.toString() ?: "").uppercase()

                        val matched = candidateCodes.any { c ->
                            docId == c || docEmpId == c || docEmpCode == c || docCode == c ||
                                    docId.endsWith("_$c") || docId.startsWith("${c}_")
                        }
                        if (matched) return doc
                    }
                } catch (_: Exception) {
                }
            }
        }

        // 4. فحص المجموعات الفرعية كـ Fallback بالاستعلام عن كل موظفي الفرع
        for (orgDoc in orgDocs) {
            for (subColName in listOf("employees", "Employees")) {
                try {
                    val allSubEmployees = orgDoc.reference.collection(subColName).get().await()
                    for (doc in allSubEmployees.documents) {
                        val docId = normalizeInput(doc.id).uppercase()
                        val docEmpId = normalizeInput(doc.getString("employeeId") ?: doc.get("employeeId")?.toString() ?: "").uppercase()
                        val docEmpCode = normalizeInput(doc.getString("employeeCode") ?: doc.get("employeeCode")?.toString() ?: "").uppercase()

                        if (candidateCodes.any { c -> docId == c || docEmpId == c || docEmpCode == c }) {
                            return doc
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        return null
    }

    /**
     * تسجيل دخول الموظف باستخدام رمز المؤسسة والرقم الوظيفي وكلمة المرور،
     * متوافق 100% مع لوحة تحكم الموارد البشرية ولوحة المالك على الويب.
     */
    fun signInEmployeeWithOrgCode() {
        val code = normalizeInput(_orgCode.value).uppercase()
        val emp = normalizeInput(_empCode.value).uppercase()
        val enteredPass = _password.value.trim()

        if (code.isBlank()) {
            _authState.value = AuthUiState.Error("يرجى إدخال رمز المؤسسة")
            return
        }
        if (emp.isBlank()) {
            _authState.value = AuthUiState.Error("يرجى إدخال الرقم الوظيفي")
            return
        }

        val deviceId = Settings.Secure.getString(
            getApplication<Application>().contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "UNKNOWN_DEVICE"
        val deviceModelName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val email = "${emp.lowercase()}@${code.lowercase()}.prismtrust.sa"
        val candidatePasswords = mutableListOf<String>()
        if (enteredPass.isNotEmpty()) candidatePasswords.add(enteredPass)
        candidatePasswords.addAll(listOf(code, emp, "${emp}_${code}", "123456"))

        viewModelScope.launch {
            _authState.value = AuthUiState.Loading
            try {
                // 1. محاولة المصادقة في Firebase Auth (متوافق مع secondaryAuth في لوحة الـ HR)
                var firebaseUser: FirebaseUser? = auth.currentUser
                var signedIn = false
                for (pwd in candidatePasswords) {
                    try {
                        val authResult = auth.signInWithEmailAndPassword(email, pwd).await()
                        firebaseUser = authResult.user
                        signedIn = true
                        break
                    } catch (_: Exception) {
                    }
                }
                if (!signedIn) {
                    try {
                        val createResult = auth.createUserWithEmailAndPassword(email, if (enteredPass.isNotEmpty()) enteredPass else code).await()
                        firebaseUser = createResult.user
                    } catch (_: Exception) {
                        try {
                            val anonResult = auth.signInAnonymously().await()
                            firebaseUser = anonResult.user
                        } catch (_: Exception) {
                        }
                    }
                }

                // 2. التحقق من وجود المؤسسة وحالة اشتراكها في Firestore (من Organizations و organizations معاً)
                val orgDocs = findOrganizationDocs(code)
                if (orgDocs.isEmpty()) {
                    _authState.value = AuthUiState.Error("رمز المنشأة ($code) غير مسجل في التطبيق. يرجى التحقق من الرمز.")
                    return@launch
                }

                val subMap = orgDocs.firstNotNullOfOrNull { it.get("subscription") as? Map<*, *> }
                val subStatus = (subMap?.get("status") as? String)?.trim() ?: ""
                val orgStatus = orgDocs.firstNotNullOfOrNull { it.getString("status")?.trim() } ?: "نشط"
                val isOrgActive = orgDocs.firstNotNullOfOrNull { it.getBoolean("isActive") } ?: true
                if (!isOrgActive ||
                    orgStatus in listOf("معلق", "موقوف", "غير نشط", "suspended", "inactive") ||
                    subStatus in listOf("معلق", "موقوف", "غير نشط", "suspended", "inactive", "expired")
                ) {
                    _authState.value = AuthUiState.Error("عذراً، اشتراك هذه المؤسسة موقوف حالياً من قِبل مالك النظام.")
                    return@launch
                }

                val featuresMap = orgDocs.firstNotNullOfOrNull { it.get("features") as? Map<*, *> }
                val isLifetime = orgDocs.firstNotNullOfOrNull { it.getBoolean("isLifetime") }
                    ?: (subMap?.get("isLifetime") as? Boolean)
                    ?: orgDocs.any {
                        val lt = (it.getString("licenseType") ?: it.getString("planType") ?: "").lowercase()
                        lt == "lifetime" || lt.contains("مدى الحياة") || lt.contains("مملوك")
                    } || ((subMap?.get("type") as? String ?: subMap?.get("planName") as? String ?: "").lowercase().let {
                        it.contains("lifetime") || it.contains("مدى الحياة") || it.contains("مملوك")
                    })

                val subscriptionEnd = orgDocs.firstNotNullOfOrNull {
                    it.getString("subscriptionEnd")?.trim()?.takeIf { s -> s.isNotEmpty() }
                } ?: (subMap?.get("endDate") as? String)?.trim() ?: ""
                if (!isLifetime && subscriptionEnd.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
                    val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                    if (subscriptionEnd < todayStr) {
                        _authState.value = AuthUiState.Error("عذراً، انتهى اشتراك المؤسسة السنوي بتاريخ ($subscriptionEnd). يرجى تجديد الاشتراك.")
                        return@launch
                    }
                }

                // 3. التحقق من وجود الموظف في مجموعة employees أو مجموعات المؤسسة الفرعية
                val empDoc = findEmployeeDoc(emp, code, orgDocs)
                if (empDoc == null || !empDoc.exists()) {
                    _authState.value = AuthUiState.Error("الرقم الوظيفي ($emp) غير مسجل في التطبيق. يرجى التحقق والمحاولة مرة أخرى.")
                    return@launch
                }

                // التحقق من تبعية الموظف للمؤسسة
                val empOrgCode = (empDoc.getString("orgCode")
                    ?: empDoc.getString("organizationCode")
                    ?: empDoc.getString("joinCode")
                    ?: empDoc.getString("orgId")
                    ?: "").trim().uppercase()
                val orgDocIds = orgDocs.map { it.id.uppercase() }.toSet()
                val cleanDocOrg = cleanOrgCode(empOrgCode)
                val cleanInputOrg = cleanOrgCode(code)

                if (empOrgCode.isNotEmpty() && empOrgCode != code && empOrgCode !in orgDocIds && cleanDocOrg != cleanInputOrg) {
                    _authState.value = AuthUiState.Error("هذا الرقم الوظيفي غير مسجل في التطبيق لهذا الحساب. يرجى التحقق من البيانات.")
                    return@launch
                }

                // التحقق من حالة حساب الموظف إذا كان موقوفاً من الـ HR
                val empStatus = (empDoc.getString("status") ?: "نشط").trim()
                val empIsActive = empDoc.getBoolean("isActive") ?: true
                if (!empIsActive || empStatus in listOf("موقوف", "غير نشط", "suspended", "inactive")) {
                    _authState.value = AuthUiState.Error("تم إيقاف هذا الحساب الوظيفي. يرجى مراجعة الإدارة")
                    return@launch
                }

                // 4. نظام كلمة المرور الخاصة بالموظف
                val savedPassword = (empDoc.getString("password") ?: empDoc.getString("pass") ?: empDoc.getString("empPassword") ?: "").trim()
                if (savedPassword.isEmpty()) {
                    // الموظف ليس لديه كلمة مرور مسجلة بعد:
                    if (enteredPass.isBlank()) {
                        _authState.value = AuthUiState.Error("يرجى كتابة كلمة المرور الخاصة بك للمتابعة.")
                        return@launch
                    } else {
                        // حفظ كلمة المرور التي اختارها الموظف في وثيقة Firestore بشكل دائم
                        try {
                            empDoc.reference.set(
                                mapOf(
                                    "password" to enteredPass,
                                    "hasCustomPassword" to true,
                                    "passwordSetAt" to FieldValue.serverTimestamp()
                                ),
                                SetOptions.merge()
                            ).await()
                        } catch (_: Exception) {
                        }
                    }
                } else {
                    // الموظف لديه كلمة مرور سابقة:
                    if (enteredPass.isBlank()) {
                        _authState.value = AuthUiState.Error("يرجى إدخال كلمة المرور الخاصة بك للمتابعة.")
                        return@launch
                    }
                    if (savedPassword != enteredPass) {
                        _authState.value = AuthUiState.Error("كلمة المرور غير صحيحة. يرجى إدخال كلمة المرور الصحيحة الخاصة بك.")
                        return@launch
                    }
                }

                val empName = empDoc.getString("name")
                    ?: empDoc.getString("fullName")
                    ?: empDoc.getString("employeeName")
                    ?: "الموظف $emp"

                // 5. فحص قفل بصمة الجهاز (Device ID Locking) المتوافق 100% مع لوحة الـ HR
                val strictDeviceBinding = (featuresMap?.get("strictDeviceBinding") as? Boolean)
                    ?: orgDocs.firstNotNullOfOrNull { it.getBoolean("strictDeviceBinding") }
                    ?: true

                val savedBoundDeviceId = (empDoc.getString("boundDeviceId") ?: "").trim()
                val savedFingerprint = (empDoc.getString("deviceFingerprint") ?: "").trim()
                val savedDeviceId = (empDoc.getString("deviceId") ?: "").trim()
                val activeBoundDevice = when {
                    savedBoundDeviceId.isNotEmpty() -> savedBoundDeviceId
                    savedFingerprint.isNotEmpty() -> savedFingerprint
                    else -> savedDeviceId
                }

                val unboundValues = setOf("", "null", "none", "غير مرتبط", "غير مسجل", "UNBOUND", "RESET")
                if (activeBoundDevice in unboundValues || !strictDeviceBinding) {
                    empDoc.reference.set(
                        mapOf(
                            "boundDeviceId" to deviceId,
                            "deviceId" to deviceId,
                            "deviceFingerprint" to deviceId,
                            "deviceModel" to deviceModelName,
                            "deviceName" to deviceModelName,
                            "registeredDevice" to deviceModelName
                        ),
                        SetOptions.merge()
                    ).await()
                } else if (activeBoundDevice != deviceId) {
                    try {
                        firestore.collection("security_alerts").add(
                            hashMapOf(
                                "orgCode" to code,
                                "employeeId" to emp,
                                "employeeCode" to emp,
                                "employeeName" to empName,
                                "alertType" to "DEVICE_MISMATCH",
                                "description" to "محاولة تسجيل دخول من هاتف غير مصرح به ($deviceModelName)",
                                "severity" to "high",
                                "status" to "pending",
                                "isResolved" to false,
                                "deviceFingerprint" to deviceId,
                                "deviceId" to deviceId,
                                "deviceModel" to deviceModelName,
                                "timestamp" to FieldValue.serverTimestamp()
                            )
                        )
                    } catch (_: Exception) {
                    }
                    _authState.value = AuthUiState.Error(
                        "هذا الحساب مقترن بجهاز آخر. يُرجى مراجعة إدارة التطبيق لفك الاقتران."
                    )
                    return@launch
                }

                // 6. حفظ بيانات الجلسة الدائمة في ذاكرة الهاتف (SharedPreferences) بشكل فوري متزامن (commit)
                sharedPrefs.edit()
                    .putString("orgCode", code)
                    .putString("empCode", emp)
                    .putString("empName", empName)
                    .putString("password", enteredPass)
                    .putString("empDocPath", empDoc.reference.path)
                    .putBoolean("isLoggedIn", true)
                    .commit()

                _currentUser.value = firebaseUser
                _authState.value = AuthUiState.Success(
                    user = firebaseUser,
                    orgCode = code,
                    employeeCode = emp,
                    employeeName = empName
                )
            } catch (e: Exception) {
                e.printStackTrace()
                val msg = e.localizedMessage ?: "خطأ غير معروف"
                _authState.value = AuthUiState.Error("تعذر الاتصال بقاعدة البيانات السحابية: $msg")
            }
        }
    }

    /**
     * تغيير كلمة المرور للموظف من داخل التطبيق وحفظها سحابياً ومحلياً
     */
    fun changePassword(
        currentPass: String,
        newPass: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val code = normalizeInput(_orgCode.value).uppercase()
                val emp = normalizeInput(_empCode.value).uppercase()
                val trimmedNew = newPass.trim()
                if (trimmedNew.length < 4) {
                    onResult(false, "يجب أن تتكون كلمة المرور الجديدة من 4 خانات على الأقل")
                    return@launch
                }
                val orgDocs = findOrganizationDocs(code)
                val empDoc = findEmployeeDoc(emp, code, orgDocs)
                if (empDoc == null) {
                    onResult(false, "تعذر العثور على وثيقة الموظف في السحابة")
                    return@launch
                }
                val savedPassword = (empDoc.getString("password") ?: empDoc.getString("pass") ?: "").trim()
                if (savedPassword.isNotEmpty() && savedPassword != currentPass.trim()) {
                    onResult(false, "كلمة المرور الحالية غير صحيحة")
                    return@launch
                }
                empDoc.reference.set(
                    mapOf(
                        "password" to trimmedNew,
                        "hasCustomPassword" to true,
                        "passwordUpdatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()

                sharedPrefs.edit().putString("password", trimmedNew).commit()
                _password.value = trimmedNew
                onResult(true, "تم تحديث كلمة المرور بنجاح وحفظها بشكل دائم!")
            } catch (e: Exception) {
                onResult(false, "فشل حفظ كلمة المرور: ${e.localizedMessage}")
            }
        }
    }

    fun signOut() {
        try {
            auth.signOut()
        } catch (_: Exception) {
        }
        sharedPrefs.edit().clear().commit()
        _currentUser.value = null
        _authState.value = AuthUiState.Idle
    }

    fun resetAuthState() {
        _authState.value = AuthUiState.Idle
    }
}
