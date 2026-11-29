#!/bin/bash
cat << 'INNER_EOF' > app/src/main/java/com/example/viewmodel/AuthViewModel.kt
package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed class AuthUiState {
    object Idle : AuthUiState()
    object Loading : AuthUiState()
    data class Success(val user: FirebaseUser?, val orgCode: String, val employeeCode: String, val employeeName: String) : AuthUiState()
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

    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private val _currentUser = MutableStateFlow<FirebaseUser?>(null)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    init {
        checkLoggedInState()
    }

    private fun checkLoggedInState() {
        val user = auth.currentUser
        val savedOrgCode = sharedPrefs.getString("orgCode", null)
        val savedEmpCode = sharedPrefs.getString("empCode", null)
        val savedEmpName = sharedPrefs.getString("empName", "الموظف") ?: "الموظف"
        
        if (user != null && savedOrgCode != null && savedEmpCode != null) {
            _currentUser.value = user
            _authState.value = AuthUiState.Success(user, savedOrgCode, savedEmpCode, savedEmpName)
        } else {
            _currentUser.value = null
            _authState.value = AuthUiState.Idle
        }
    }

    fun onOrgCodeChange(code: String) {
        _orgCode.value = code
    }

    fun onEmpCodeChange(newCode: String) {
        _empCode.value = newCode
    }

    /**
     * تسجيل دخول الموظف باستخدام كود المؤسسة والرقم الوظيفي،
     * وفقاً لهيكلية قاعدة البيانات الموحدة للموبايل والويب.
     */
    fun signInEmployeeWithOrgCode() {
        val code = _orgCode.value.trim().uppercase()
        val emp = _empCode.value.trim().uppercase()

        if (code.isBlank()) {
            _authState.value = AuthUiState.Error("يرجى إدخال رمز المؤسسة")
            return
        }
        if (emp.isBlank()) {
            _authState.value = AuthUiState.Error("يرجى إدخال الرقم الوظيفي")
            return
        }

        val deviceId = Settings.Secure.getString(getApplication<Application>().contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE"
        val email = "${emp.lowercase()}@${code.lowercase()}.prismtrust.sa"
        val password = code // The organization code is the password

        viewModelScope.launch {
            _authState.value = AuthUiState.Loading
            try {
                // 1. Authenticate with Firebase Email/Password
                val authResult = auth.signInWithEmailAndPassword(email, password).await()
                val user = authResult.user
                
                if (user == null) {
                    _authState.value = AuthUiState.Error("فشل في المصادقة. تأكد من صحة البيانات.")
                    return@launch
                }

                // 2. Check Organization in Firestore
                val orgDoc = firestore.collection("organizations").document(code).get().await()
                if (!orgDoc.exists()) {
                    // Fallback to uppercase or other casing if needed, but schema says document ID is orgCode
                    _authState.value = AuthUiState.Error("رمز المؤسسة غير صحيح أو غير مسجل في النظام")
                    return@launch
                }

                // 3. Check Employee in Firestore (collection is 'employees')
                val empDoc = firestore.collection("employees").document(emp).get().await()
                if (!empDoc.exists()) {
                    _authState.value = AuthUiState.Error("الرقم الوظيفي غير مسجل")
                    return@launch
                }

                // Verify employee belongs to this organization
                val empOrgCode = empDoc.getString("orgCode") ?: ""
                if (empOrgCode != code) {
                    _authState.value = AuthUiState.Error("هذا الموظف لا يتبع لهذه المؤسسة")
                    return@launch
                }

                val savedDeviceId = empDoc.getString("deviceFingerprint") ?: ""

                // 4. Check Device ID Locking
                if (savedDeviceId.isEmpty()) {
                    // First time login, save Device ID
                    firestore.collection("employees").document(emp)
                        .update("deviceFingerprint", deviceId).await()
                } else if (savedDeviceId != deviceId) {
                    // Locked to another device
                    _authState.value = AuthUiState.Error("لا يمكنك تسجيل الدخول من جهاز آخر. تواصل مع الإدارة لفك الارتباط.")
                    return@launch
                }

                // Fetch Employee Name if available
                val empName = empDoc.getString("name") ?: "الموظف $emp"

                // Save to SharedPreferences
                sharedPrefs.edit().apply {
                    putString("orgCode", code)
                    putString("empCode", emp)
                    putString("empName", empName)
                    apply()
                }

                _currentUser.value = user
                _authState.value = AuthUiState.Success(
                    user = user,
                    orgCode = code,
                    employeeCode = emp,
                    employeeName = empName
                )
            } catch (e: Exception) {
                e.printStackTrace()
                val msg = e.message ?: ""
                _authState.value = AuthUiState.Error("فشل الدخول، تأكد من البيانات والاتصال بالإنترنت: $msg")
            }
        }
    }

    fun signOut() {
        try {
            auth.signOut()
        } catch (e: Exception) {
            // Ignore if Firebase not fully initialized
        }
        sharedPrefs.edit().clear().apply()
        _currentUser.value = null
        _authState.value = AuthUiState.Idle
    }

    fun resetAuthState() {
        _authState.value = AuthUiState.Idle
    }

    fun injectTestDataToFirebase() {
        // Disabled since we use real data now, but can still create dummy data if needed
        viewModelScope.launch {
            _authState.value = AuthUiState.Loading
            try {
                // 1. Create Organization
                val orgCode = "PT-SABA88"
                val orgData = hashMapOf(
                    "code" to orgCode,
                    "name" to "عيادات سابا - الفرع الرئيسي",
                    "latitude" to 24.7135517,
                    "longitude" to 46.6752957,
                    "radiusMeters" to 300.0,
                    "primaryColor" to "#FF007F"
                )
                firestore.collection("organizations").document(orgCode).set(orgData).await()

                // 2. Create Employee
                val empCode = "EMP-101"
                val email = "${empCode.lowercase()}@${orgCode.lowercase()}.prismtrust.sa"
                val empData = hashMapOf(
                    "employeeCode" to empCode,
                    "name" to "أحمد محمود",
                    "orgCode" to orgCode,
                    "email" to email,
                    "deviceFingerprint" to ""
                )
                firestore.collection("employees").document(empCode).set(empData).await()
                
                // Note: We need to create the user in Firebase Auth if it doesn't exist.
                // Usually the Web Admin does this. Since we can't easily create users with email/password from Android without logging them in, 
                // we'll just show an instruction.
                
                _orgCode.value = orgCode
                _empCode.value = empCode
                _authState.value = AuthUiState.Error("تم تهيئة قواعد البيانات! لكن يجب إنشاء الحساب ($email) بكلمة مرور ($orgCode) في واجهة Firebase Authentication يدوياً.")
            } catch (e: Exception) {
                _authState.value = AuthUiState.Error("فشل الإنشاء: ${e.message}")
            }
        }
    }
}
INNER_EOF
