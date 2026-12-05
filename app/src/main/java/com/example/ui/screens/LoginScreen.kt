package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.OrgLogoAvatar
import com.example.ui.theme.*
import com.example.viewmodel.AuthUiState
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.MainViewModel

private fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val cleaned = if (hex.startsWith("#")) hex else "#$hex"
        Color(android.graphics.Color.parseColor(cleaned))
    } catch (_: Exception) {
        fallback
    }
}

private fun contrastContentColor(background: Color): Color {
    return if (background.luminance() > 0.45f) Color(0xFF030914) else Color.White
}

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
    var passwordVisible by remember { mutableStateOf(false) }
    val authState by authViewModel.authState.collectAsState()
    val previewOrgName by authViewModel.previewOrgName.collectAsState()
    val previewPrimaryColor by authViewModel.previewPrimaryColor.collectAsState()
    val previewOrgLogo by authViewModel.previewOrgLogo.collectAsState()

    val orgName = when {
        !previewOrgName.isNullOrBlank() -> previewOrgName!!
        orgCode.isNotBlank() -> "مؤسسة (${orgCode.trim().uppercase()})"
        else -> "الرجاء إدخال رمز المؤسسة"
    }

    val headerColor = parseHexColor(previewPrimaryColor, NeonCyan)

    val orgIcon = when {
        orgName.contains("جامعة") -> Icons.Default.School
        orgName.contains("مستشفى") || orgName.contains("عياد") || orgName.contains("طبي") || orgName.contains("صحي") -> Icons.Default.LocalHospital
        orgName.contains("نفط") || orgName.contains("غاز") || orgName.contains("طاقة") -> Icons.Default.WaterDrop
        else -> Icons.Default.Business
    }

    val buttonContentColor = contrastContentColor(headerColor)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBg)
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (!previewOrgLogo.isNullOrBlank()) {
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_app_icon_custom),
                            contentDescription = stringResource(id = R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("login_app_icon")
                        )
                        Text(
                            text = stringResource(id = R.string.app_name),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = Triple(orgIcon, headerColor, previewOrgLogo),
                transitionSpec = {
                    (scaleIn() + fadeIn()).togetherWith(scaleOut() + fadeOut())
                },
                label = "logo_anim"
            ) { (icon, color, logoData) ->
                if (logoData.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .size(108.dp)
                            .shadow(14.dp, RoundedCornerShape(26.dp), spotColor = color)
                            .clip(RoundedCornerShape(26.dp))
                            .border(1.5.dp, color.copy(alpha = 0.6f), RoundedCornerShape(26.dp))
                            .testTag("login_app_icon"),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_app_icon_custom),
                            contentDescription = stringResource(id = R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    OrgLogoAvatar(
                        logoBase64 = logoData,
                        fallbackIcon = icon,
                        accentColor = color,
                        size = 100.dp,
                        cornerRadius = 24.dp,
                        orgName = orgName,
                        orgCode = orgCode
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "دوامك بضغطة زر!",
                style = androidx.compose.ui.text.TextStyle(
                    brush = Brush.linearGradient(
                        colors = listOf(headerColor, EmeraldGreen)
                    )
                ),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedContent(
                targetState = orgName,
                transitionSpec = {
                    (slideInVertically { height -> height } + fadeIn()).togetherWith(
                        slideOutVertically { height -> -height } + fadeOut()
                    )
                },
                label = "name_anim"
            ) { name ->
                Text(
                    text = name,
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "نظام الحضور والانصراف",
                color = TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(36.dp))

            OutlinedTextField(
                value = orgCode,
                onValueChange = { authViewModel.onOrgCodeChange(it) },
                label = { Text("رمز المؤسسة") },
                leadingIcon = { Icon(Icons.Default.Domain, contentDescription = null, tint = headerColor) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = headerColor,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = headerColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("org_code_input"),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = empCode,
                onValueChange = { authViewModel.onEmpCodeChange(it) },
                label = { Text("الرقم الوظيفي") },
                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null, tint = headerColor) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = headerColor,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = headerColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emp_code_input"),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { authViewModel.onPasswordChange(it) },
                label = { Text("كلمة المرور") },
                supportingText = {
                    Text(
                        text = "لأول تسجيل دخول: أدخل كلمة مرور جديدة لحفظها لحسابك",
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = headerColor) },
                trailingIcon = {
                    IconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                            tint = TextSecondary
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = headerColor,
                    unfocusedBorderColor = DarkSurfaceBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = headerColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("password_input"),
                singleLine = true
            )

            if (authState is AuthUiState.Error) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = CrimsonErrorContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = CrimsonError,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = (authState as AuthUiState.Error).message,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    authViewModel.signInEmployeeWithOrgCode()
                },
                enabled = authState !is AuthUiState.Loading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = headerColor,
                    contentColor = buttonContentColor
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("login_submit_button")
            ) {
                if (authState is AuthUiState.Loading) {
                    CircularProgressIndicator(color = buttonContentColor, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                } else {
                    Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "تسجيل الدخول", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }
}
