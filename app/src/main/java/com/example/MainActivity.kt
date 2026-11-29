package com.example

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.screens.EmployeeAppScreen
import com.example.ui.theme.DarkBg
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.AuthViewModel
import com.example.ui.screens.LoginScreen

class MainActivity : FragmentActivity() {

    private val mainViewModel: MainViewModel by viewModels()
    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // تفعيل التخزين المؤقت وحفظ العمليات أوفلاين (Offline Persistence) وفق توصيات الأداء
        try {
            val settings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(true)
                .build()
            com.google.firebase.firestore.FirebaseFirestore.getInstance().firestoreSettings = settings
        } catch (_: Exception) {
            // يتم تجاهلها إذا تم ضبط الإعدادات مسبقاً
        }

        setContent {
            MyApplicationTheme {
                // Force RTL Layout Direction for Arabic Native Support
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Scaffold(
                        containerColor = DarkBg,
                        modifier = Modifier.fillMaxSize()
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            val authState by authViewModel.authState.collectAsState()
                            
                            if (authState !is com.example.viewmodel.AuthUiState.Success) {
                                LoginScreen(authViewModel = authViewModel, mainViewModel = mainViewModel)
                            } else {
                                val successState = authState as com.example.viewmodel.AuthUiState.Success
                                LaunchedEffect(successState) {
                                    mainViewModel.setOrganizationByCode(
                                        code = successState.orgCode,
                                        empName = successState.employeeName,
                                        empCode = successState.employeeCode
                                    )
                                }
                                EmployeeAppScreen(viewModel = mainViewModel, authViewModel = authViewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}
