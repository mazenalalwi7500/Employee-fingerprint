cat << 'INNER_EOF' > app/src/main/java/com/example/ui/screens/LoginScreen.kt
package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.*
import com.example.viewmodel.AuthUiState
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.MainViewModel
import androidx.compose.ui.draw.clip

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun LoginScreen(
    authViewModel: AuthViewModel,
    mainViewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val orgCode by authViewModel.orgCode.collectAsState()
    val empCode by authViewModel.empCode.collectAsState()
    val password by authViewModel.password.collectAsState()
    val authState by authViewModel.authState.collectAsState()

    // Determine the org name and logo based on the entered code
    val isSaba = orgCode.trim().equals("PT-SABA88", ignoreCase = true)
    val isAramco = orgCode.trim().equals("PT-8X49", ignoreCase = true)
    
    val orgName = when {
        isSaba -> "جامعة سبأ"
        isAramco -> "أرامكو"
        orgCode.isNotBlank() -> "مؤسسة ($orgCode)"
        else -> "الرجاء إدخال رمز المؤسسة"
    }

    val headerColor = when {
        isSaba -> AmberWarning
        isAramco -> EmeraldGreen
        else -> NeonCyan
    }

    val orgIcon = when {
        isSaba -> Icons.Default.School
        isAramco -> Icons.Default.WaterDrop
        else -> Icons.Default.Business
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            
            // Logo placeholder or image based on org
            AnimatedContent(
                targetState = orgIcon to headerColor,
                transitionSpec = {
                    (scaleIn() + fadeIn()).togetherWith(scaleOut() + fadeOut())
                }, label = "logo_anim"
            ) { (icon, color) ->
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(color.copy(alpha = 0.1f))
                        .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(50.dp)
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "مرحباً بك في",
                color = TextSecondary,
                fontSize = 16.sp
            )
            
            AnimatedContent(
                targetState = orgName,
                transitionSpec = {
                    (slideInVertically { height -> height } + fadeIn()).togetherWith(
                        slideOutVertically { height -> -height } + fadeOut())
                }, label = "name_anim"
            ) { name ->
                Text(
                    text = name,
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = "نظام الحضور والانصراف الذكي",
                color = TextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Form Fields
            OutlinedTextField(
                value = orgCode,
                onValueChange = { authViewModel.onOrgCodeChange(it) },
                label = { Text("رمز المؤسسة (مثل: PT-SABA88)") },
                leadingIcon = { Icon(Icons.Default.Domain, contentDescription = null, tint = NeonCyan) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = empCode,
                onValueChange = { authViewModel.onEmpCodeChange(it) },
                label = { Text("الرقم الوظيفي (مثال: EMP-101)") },
                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null, tint = NeonCyan) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { authViewModel.onPasswordChange(it) },
                label = { Text("كلمة المرور") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = NeonCyan) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (authState is AuthUiState.Error) {
                Text(
                    text = (authState as AuthUiState.Error).message,
                    color = CrimsonError,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    if (orgCode.isNotBlank() && empCode.isNotBlank() && password.isNotBlank()) {
                        authViewModel.signInEmployeeWithOrgCode()
                        mainViewModel.setOrganizationByCode(
                            code = orgCode,
                            empName = "الموظف $empCode",
                            empCode = empCode
                        )
                    }
                },
                enabled = authState !is AuthUiState.Loading,
                colors = ButtonDefaults.buttonColors(containerColor = headerColor, contentColor = Color.Black),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (authState is AuthUiState.Loading) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(24.dp))
                } else {
                    Text(text = "تسجيل الدخول", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }
}
INNER_EOF
