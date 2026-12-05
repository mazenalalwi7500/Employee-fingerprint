package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AttendanceRecordEntity
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.OrgLogoAvatar
import com.example.ui.components.StatMetricCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.CloudBranchLocation
import com.example.viewmodel.EmployeeNotificationItem
import com.example.viewmodel.EmployeeRequestItem
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.PunchFeedbackGreeting
import com.example.viewmodel.VerificationState
import com.example.viewmodel.WorkShiftItem
import com.example.viewmodel.DayWorkSchedule
import com.example.viewmodel.formatDisplayTimeAr
import com.example.viewmodel.getTodayDayKey
import kotlinx.coroutines.delay

private fun parseDynamicOrgColor(hex: String?, orgName: String, orgType: String): Color {
    if (!hex.isNullOrBlank()) {
        try {
            val cleaned = if (hex.startsWith("#")) hex else "#$hex"
            return Color(android.graphics.Color.parseColor(cleaned))
        } catch (_: Exception) {
        }
    }
    return NeonCyan
}

private fun contrastContentColor(background: Color): Color {
    return if (background.luminance() > 0.45f) Color(0xFF030914) else Color.White
}

@Composable
fun EmployeeAppScreen(
    viewModel: MainViewModel,
    authViewModel: AuthViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val records by viewModel.attendanceRecords.collectAsState()
    val isCheckedIn by viewModel.isCheckedIn.collectAsState()
    val verificationState by viewModel.verificationState.collectAsState()
    val verificationMsg by viewModel.verificationMessage.collectAsState()
    val punchGreeting by viewModel.punchFeedbackGreeting.collectAsState()
    val isMockDetected by viewModel.isMockLocationDetected.collectAsState()
    val distanceMeters by viewModel.simulatedDistanceMeters.collectAsState()
    val geofenceRadius by viewModel.geofenceRadiusMeters.collectAsState()
    val joinedOrgName by viewModel.joinedOrgName.collectAsState()
    val joinedOrgCode by viewModel.joinedOrgCode.collectAsState()
    val joinedBranchName by viewModel.joinedBranchName.collectAsState()
    val activeOrgType by viewModel.activeOrgType.collectAsState()
    val activeOrgBadge by viewModel.activeOrgBadge.collectAsState()
    val loggedInEmpName by viewModel.loggedInEmployeeName.collectAsState()
    val loggedInEmpCode by viewModel.loggedInEmployeeCode.collectAsState()
    val orgPrimaryColorHex by viewModel.orgPrimaryColorHex.collectAsState()
    val orgLogoBase64 by viewModel.orgLogoBase64.collectAsState()
    val orgAnnouncement by viewModel.orgAnnouncement.collectAsState()
    val workScheduleText by viewModel.workScheduleText.collectAsState()
    val orgWorkEndTime by viewModel.orgWorkEndTime.collectAsState()
    val orgBranches by viewModel.orgBranches.collectAsState()
    val selectedBranchId by viewModel.selectedBranchId.collectAsState()
    val employeeRequests by viewModel.employeeRequests.collectAsState()
    val requestSubMsg by viewModel.requestSubmissionMessage.collectAsState()
    val allowLeaveRequests by viewModel.featureAllowLeaveRequests.collectAsState()
    val allowAnnouncements by viewModel.featureAllowAnnouncements.collectAsState()
    val completedSessions by viewModel.todayCompletedSessionsCount.collectAsState()
    val employeeShifts by viewModel.employeeShifts.collectAsState()
    val employeeWeeklySchedule by viewModel.employeeWeeklySchedule.collectAsState()
    val employeeWorkSystem by viewModel.employeeWorkSystem.collectAsState()
    val notifications by viewModel.employeeNotifications.collectAsState()
    val unreadNotificationsCount by viewModel.unreadNotificationsCount.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var showNotificationCenter by remember { mutableStateOf(false) }
    var showWeeklyScheduleDialog by remember { mutableStateOf(false) }

    val brandColor = remember(orgPrimaryColorHex, joinedOrgName, activeOrgType) {
        parseDynamicOrgColor(orgPrimaryColorHex, joinedOrgName, activeOrgType)
    }

    LaunchedEffect(punchGreeting?.id) {
        if (punchGreeting != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(7500)
            viewModel.dismissPunchFeedbackGreeting()
        }
    }

    punchGreeting?.let { greeting ->
        PunchGreetingDialog(
            greeting = greeting,
            orgCode = joinedOrgCode,
            orgLogoBase64 = orgLogoBase64,
            brandColor = brandColor,
            onDismiss = { viewModel.dismissPunchFeedbackGreeting() }
        )
    }

    if (showWeeklyScheduleDialog) {
        WeeklyScheduleDialog(
            schedule = employeeWeeklySchedule,
            workSystem = employeeWorkSystem,
            orgName = joinedOrgName.ifBlank { joinedOrgCode.ifBlank { "مؤسستك" } },
            brandColor = brandColor,
            onDismiss = { showWeeklyScheduleDialog = false }
        )
    }

    if (showNotificationCenter) {
        NotificationCenterDialog(
            notifications = notifications,
            unreadCount = unreadNotificationsCount,
            orgName = joinedOrgName.ifBlank { joinedOrgCode },
            orgCode = joinedOrgCode,
            orgLogoBase64 = orgLogoBase64,
            brandColor = brandColor,
            onDismiss = { showNotificationCenter = false },
            onMarkAsRead = { viewModel.markNotificationAsRead(it) },
            onMarkAllAsRead = { viewModel.markAllNotificationsAsRead() },
            onDeleteNotification = { viewModel.deleteNotification(it) },
            onDeleteAllNotifications = { viewModel.deleteAllNotifications() }
        )
    }

    if (showLogoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = null,
                        tint = CrimsonError
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "تسجيل الخروج من الحساب",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            },
            text = {
                Text(
                    text = "هل أنت متأكد من رغبتك في تسجيل الخروج؟\n\nتنويه: بياناتك وكلمة مرورك تظل محفوظة دائماً في هذا الهاتف، ويمكنك الدخول في أي وقت دون فقدان أي بيانات.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirmDialog = false
                        authViewModel.signOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("نعم، تسجيل الخروج", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmDialog = false }) {
                    Text("إلغاء والعودة", color = brandColor, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = DarkSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    if (selectedTab != 0) {
        BackHandler {
            selectedTab = 0
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            viewModel.fetchRealLocation()
        }
    }

    LaunchedEffect(Unit) {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.fetchRealLocation()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val brandOnColor = contrastContentColor(brandColor)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBg)
    ) {
        val isCompactScreen = maxWidth < 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (!isCompactScreen) {
                NavigationRail(
                    containerColor = DarkSurface,
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    NavigationRailItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Fingerprint, contentDescription = "البصمة والرادار") },
                        label = { Text("البصمة", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = brandOnColor,
                            selectedTextColor = brandColor,
                            indicatorColor = brandColor,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_punch")
                    )
                    NavigationRailItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.History, contentDescription = "سجل الدوام") },
                        label = { Text("سجل الدوام", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = brandOnColor,
                            selectedTextColor = brandColor,
                            indicatorColor = brandColor,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_history")
                    )
                    NavigationRailItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = "الفروع والطلبات") },
                        label = { Text("الطلبات", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = brandOnColor,
                            selectedTextColor = brandColor,
                            indicatorColor = brandColor,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_requests")
                    )
                    NavigationRailItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Badge, contentDescription = "بطاقتي الرقمية") },
                        label = { Text("بطاقتي", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = brandOnColor,
                            selectedTextColor = brandColor,
                            indicatorColor = brandColor,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_tab_profile")
                    )
                }
            }

            Scaffold(
                containerColor = DarkBg,
                bottomBar = {
                    if (isCompactScreen) {
                        NavigationBar(
                            containerColor = DarkSurface,
                            tonalElevation = 8.dp
                        ) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Default.Fingerprint, contentDescription = "البصمة والرادار") },
                                label = { Text("البصمة", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = brandOnColor,
                                    selectedTextColor = brandColor,
                                    indicatorColor = brandColor,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("nav_tab_punch")
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Default.History, contentDescription = "سجل الدوام") },
                                label = { Text("سجل الدوام", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = brandOnColor,
                                    selectedTextColor = brandColor,
                                    indicatorColor = brandColor,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("nav_tab_history")
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = "الفروع والطلبات") },
                                label = { Text("الطلبات", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = brandOnColor,
                                    selectedTextColor = brandColor,
                                    indicatorColor = brandColor,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("nav_tab_requests")
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Default.Badge, contentDescription = "بطاقتي الرقمية") },
                                label = { Text("بطاقتي", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = brandOnColor,
                                    selectedTextColor = brandColor,
                                    indicatorColor = brandColor,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("nav_tab_profile")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBg)
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                    ) {
                        // White-Label Organization Top Header (always visible across tabs)
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            WhiteLabelTopHeader(
                                empName = loggedInEmpName.ifBlank { "الموظف المعتمد" },
                                empCode = loggedInEmpCode,
                                orgName = joinedOrgName.ifBlank { joinedOrgCode },
                                orgCode = joinedOrgCode,
                                branchName = joinedBranchName,
                                orgType = activeOrgType,
                                orgLogoBase64 = orgLogoBase64,
                                brandColor = brandColor,
                                unreadNotificationsCount = unreadNotificationsCount,
                                onOpenNotifications = { showNotificationCenter = true },
                                onSignOut = { showLogoutConfirmDialog = true }
                            )
                        }

                        // Tab Content
                        when (selectedTab) {
                            0 -> HomePunchTabContent(
                                viewModel = viewModel,
                                context = context,
                                records = records,
                                isCheckedIn = isCheckedIn,
                                verificationState = verificationState,
                                verificationMsg = verificationMsg,
                                isMockDetected = isMockDetected,
                                distanceMeters = distanceMeters,
                                geofenceRadius = geofenceRadius,
                                orgAnnouncement = if (allowAnnouncements) orgAnnouncement else "",
                                orgBranches = orgBranches,
                                selectedBranchId = selectedBranchId,
                                brandColor = brandColor,
                                workEndTime = orgWorkEndTime,
                                completedSessions = completedSessions,
                                employeeShifts = employeeShifts,
                                weeklySchedule = employeeWeeklySchedule,
                                workSystem = employeeWorkSystem,
                                onOpenSchedule = { showWeeklyScheduleDialog = true },
                                notifications = notifications,
                                onOpenNotifications = { showNotificationCenter = true },
                                orgName = joinedOrgName.ifBlank { joinedOrgCode },
                                orgCode = joinedOrgCode,
                                onViewAllHistory = { selectedTab = 1 }
                            )
                            1 -> AttendanceHistoryTabContent(
                                records = records,
                                brandColor = brandColor,
                                onExportCsv = { viewModel.exportDataToCsv(records) }
                            )
                            2 -> BranchesAndRequestsTabContent(
                                viewModel = viewModel,
                                orgBranches = orgBranches,
                                selectedBranchId = selectedBranchId,
                                currentBranchName = joinedBranchName,
                                currentDistanceMeters = distanceMeters,
                                currentRadiusMeters = geofenceRadius,
                                requests = employeeRequests,
                                submissionMessage = requestSubMsg,
                                allowLeaveRequests = allowLeaveRequests,
                                brandColor = brandColor
                            )
                            3 -> DigitalBadgeProfileTabContent(
                                empName = loggedInEmpName.ifBlank { "الموظف المعتمد" },
                                empCode = loggedInEmpCode,
                                orgName = joinedOrgName.ifBlank { joinedOrgCode },
                                orgCode = joinedOrgCode,
                                orgType = activeOrgType,
                                orgLogoBase64 = orgLogoBase64,
                                branchName = joinedBranchName,
                                workSchedule = workScheduleText,
                                deviceModel = viewModel.currentDeviceModel,
                                brandColor = brandColor,
                                isCheckedIn = isCheckedIn,
                                records = records,
                                authViewModel = authViewModel,
                                onSignOut = { showLogoutConfirmDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WhiteLabelTopHeader(
    empName: String,
    empCode: String,
    orgName: String,
    orgCode: String,
    branchName: String,
    orgType: String,
    orgLogoBase64: String?,
    brandColor: Color,
    unreadNotificationsCount: Int,
    onOpenNotifications: () -> Unit,
    onSignOut: () -> Unit
) {
    GlassmorphicCard(
        borderColor = brandColor.copy(alpha = 0.5f),
        backgroundColor = DarkSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                val fallbackIcon = when {
                    orgType.contains("جامعة") || orgName.contains("جامعة") -> Icons.Default.School
                    orgType.contains("صحي") || orgName.contains("مستشفى") || orgName.contains("عياد") -> Icons.Default.LocalHospital
                    else -> Icons.Default.Business
                }
                OrgLogoAvatar(
                    logoBase64 = orgLogoBase64,
                    fallbackIcon = fallbackIcon,
                    accentColor = brandColor,
                    size = 48.dp,
                    cornerRadius = 12.dp,
                    orgName = orgName,
                    orgCode = orgCode
                )

                Column(modifier = Modifier.padding(end = 6.dp)) {
                    Text(
                        text = empName,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "الرقم الوظيفي: $empCode",
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = brandColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (branchName.isNotBlank()) "$orgName • $branchName" else "$orgName • ${orgType.ifBlank { "مؤسسة معتمدة" }}",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("notifications_bell_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadNotificationsCount > 0) {
                                Badge(
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White
                                ) {
                                    Text(
                                        text = if (unreadNotificationsCount > 9) "+9" else "$unreadNotificationsCount",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (unreadNotificationsCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                            contentDescription = "الإشعارات والرسائل",
                            tint = if (unreadNotificationsCount > 0) AmberWarning else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = brandColor),
                    border = androidx.compose.foundation.BorderStroke(1.dp, brandColor.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 42.dp)
                        .testTag("logout_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "تسجيل الخروج",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "خروج", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun HomePunchTabContent(
    viewModel: MainViewModel,
    context: android.content.Context,
    records: List<AttendanceRecordEntity>,
    isCheckedIn: Boolean,
    verificationState: VerificationState,
    verificationMsg: String,
    isMockDetected: Boolean,
    distanceMeters: Int,
    geofenceRadius: Int,
    orgAnnouncement: String,
    orgBranches: List<CloudBranchLocation>,
    selectedBranchId: String?,
    brandColor: Color,
    workEndTime: String = "",
    completedSessions: Int = 0,
    employeeShifts: List<WorkShiftItem> = emptyList(),
    weeklySchedule: List<DayWorkSchedule> = emptyList(),
    workSystem: String = "",
    onOpenSchedule: () -> Unit = {},
    notifications: List<EmployeeNotificationItem> = emptyList(),
    onOpenNotifications: () -> Unit = {},
    orgName: String = "",
    orgCode: String = "",
    onViewAllHistory: () -> Unit
) {
    val hasDistance = distanceMeters >= 0 && geofenceRadius > 0
    val isInsideGeofence = hasDistance && distanceMeters <= geofenceRadius

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        // 0. Dedicated Personal Message / Request Update Banner for this specific employee
        val latestPersonalMsg = notifications.firstOrNull {
            !it.isRead && (it.type == "personal" || it.type == "leave_update")
        }
        if (latestPersonalMsg != null) {
            item {
                Surface(
                    color = Color(0xFF1E1B4B).copy(alpha = 0.85f),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF818CF8)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenNotifications() }
                        .testTag("personal_notification_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF312E81)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (latestPersonalMsg.type == "leave_update") Icons.Default.CheckCircle else Icons.Default.MarkEmailUnread,
                                contentDescription = null,
                                tint = if (latestPersonalMsg.type == "leave_update") EmeraldGreen else Color(0xFFA5B4FC),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (latestPersonalMsg.type == "leave_update") "تحديث إداري خاص بك 📋" else "رسالة خاصة موجهة لك 👤",
                                    color = Color(0xFFA5B4FC),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = Color(0xFF4338CA),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "جديد",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = latestPersonalMsg.title,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = latestPersonalMsg.message,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = "عرض التفاصيل",
                            tint = Color(0xFFA5B4FC),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        // 1. Urgent Broadcast Announcement from HR Dashboard (if set in Firestore)
        if (orgAnnouncement.isNotBlank()) {
            item {
                Surface(
                    color = AmberWarning.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Campaign,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "تنبيه وتعميم إداري",
                                color = AmberWarning,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = orgAnnouncement,
                                color = TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // 2. Multi-Branch Quick Selector (if the organization has multiple branches)
        if (orgBranches.size > 1) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "فروع المؤسسة المعتمدة (يتم اختيار أقرب فرع تلقائياً):",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        orgBranches.forEach { branch ->
                            val isSelected = branch.id == selectedBranchId
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectBranchLocation(branch) },
                                label = {
                                    Text(
                                        text = branch.name,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.LocationOn,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = brandColor.copy(alpha = 0.2f),
                                    selectedLabelColor = brandColor,
                                    selectedLeadingIconColor = brandColor
                                )
                            )
                        }
                    }
                }
            }
        }

        // 3. Biometric Attendance Punch Box
        item {
            GlassmorphicCard(
                borderColor = if (isCheckedIn) EmeraldGreen else brandColor,
                backgroundColor = DarkCardBg
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isInsideGeofence) Icons.Default.VerifiedUser else Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = if (!hasDistance) AmberWarning else if (isInsideGeofence) EmeraldGreen else CrimsonError,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    !hasDistance -> "جاري التحقق من موقعك الحالي..."
                                    isInsideGeofence -> "موقعك مطابق لمقر العمل"
                                    else -> "لست في الموقع الصحيح من مقر العمل"
                                },
                                color = if (!hasDistance || isInsideGeofence) TextSecondary else CrimsonError,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.fetchRealLocation() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("refresh_location_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "تحديث الموقع",
                                    tint = brandColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            StatusBadge(
                                text = when {
                                    isCheckedIn -> "دوامك نشط الآن"
                                    !hasDistance -> "بانتظار الموقع"
                                    isInsideGeofence -> "أنت في موقع العمل"
                                    else -> "خارج مقر العمل"
                                },
                                color = if (isCheckedIn || isInsideGeofence) EmeraldGreen else AmberWarning,
                                containerColor = if (isCheckedIn || isInsideGeofence) EmeraldGreenContainer else CrimsonErrorContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                    val pulseScale by infiniteTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = 1.12f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "scale"
                    )

                    Box(
                        modifier = Modifier.size(156.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (verificationState == VerificationState.SCANNING_BIOMETRICS ||
                            verificationState == VerificationState.CHECKING_GEOFENCE
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .scale(pulseScale)
                                    .clip(CircleShape)
                                    .background(brandColor.copy(alpha = 0.25f))
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(130.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = if (isCheckedIn) listOf(Color(0xFF059669), Color(0xFF043322))
                                        else listOf(
                                            androidx.compose.ui.graphics.lerp(brandColor, DarkSurfaceVariant, 0.35f),
                                            DarkSurfaceVariant
                                        )
                                    )
                                )
                                .border(
                                    width = 3.dp,
                                    brush = Brush.linearGradient(
                                        colors = listOf(NeonCyanBright, brandColor)
                                    ),
                                    shape = CircleShape
                                )
                                .testTag("biometric_punch_button")
                                .clickable(
                                    enabled = verificationState == VerificationState.IDLE,
                                    onClick = {
                                        viewModel.verifyGeofenceBeforeBiometrics {
                                            val fragmentActivity = context as? FragmentActivity
                                            if (fragmentActivity != null) {
                                                val biometricManager = BiometricManager.from(context)
                                                val canAuth = biometricManager.canAuthenticate(
                                                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                                )
                                                if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                                                    val executor = ContextCompat.getMainExecutor(context)
                                                    val biometricPrompt = BiometricPrompt(
                                                        fragmentActivity,
                                                        executor,
                                                        object : BiometricPrompt.AuthenticationCallback() {
                                                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                                                super.onAuthenticationSucceeded(result)
                                                                viewModel.performBiometricCheckIn(skipGeofenceRecheck = true)
                                                            }

                                                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                                super.onAuthenticationError(errorCode, errString)
                                                                viewModel.onBiometricCancelledOrFailed("تم إلغاء أو تعذر التحقق من البصمة: $errString")
                                                            }
                                                        }
                                                    )
                                                    val promptTitle = if (isCheckedIn) "إنهاء الدوام" else (if (completedSessions > 0) "إثبات حضور الفترة التالية" else "إثبات الحضور")
                                                    val promptSubtitle = if (isCheckedIn) "ختام الدوام، نلقاك لاحقاً - أكد بصمتك" else (if (completedSessions > 0) "تسجيل حضور الفترة ${completedSessions + 1} - أكد بصمتك" else "صباح الخير! ابدأ يومك - أكد بصمتك")
                                                    val promptInfo = BiometricPrompt.PromptInfo.Builder()
                                                        .setTitle(promptTitle)
                                                        .setSubtitle(promptSubtitle)
                                                        .setAllowedAuthenticators(
                                                            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                                BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                                        )
                                                        .build()
                                                    biometricPrompt.authenticate(promptInfo)
                                                } else {
                                                    viewModel.performBiometricCheckIn(skipGeofenceRecheck = true)
                                                }
                                            } else {
                                                viewModel.performBiometricCheckIn(skipGeofenceRecheck = true)
                                            }
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                val buttonMainText = if (isCheckedIn) "إنهاء الدوام" else (if (completedSessions > 0) "حضور فترة جديدة" else "تسجيل الحضور")
                                val buttonSubText = if (isCheckedIn) "شكراً لجهودك اليوم" else (if (completedSessions > 0) "الفترة ${completedSessions + 1}" else "نتمنى لك يوماً موفقاً")
                                Icon(
                                    imageVector = if (isCheckedIn) Icons.Default.CheckCircle else Icons.Default.Fingerprint,
                                    contentDescription = buttonMainText,
                                    tint = Color.White,
                                    modifier = Modifier.size(46.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = buttonMainText,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = buttonSubText,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    AnimatedVisibility(
                        visible = verificationMsg.isNotEmpty(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            color = when (verificationState) {
                                VerificationState.SUCCESS -> EmeraldGreenContainer
                                VerificationState.ERROR -> CrimsonErrorContainer
                                else -> NeonCyanContainer
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (verificationState == VerificationState.SCANNING_BIOMETRICS ||
                                    verificationState == VerificationState.CHECKING_GEOFENCE
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = NeonCyanBright,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                } else {
                                    Icon(
                                        imageVector = if (verificationState == VerificationState.ERROR) Icons.Default.Warning
                                        else Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = if (verificationState == VerificationState.ERROR) CrimsonError else EmeraldGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                Text(
                                    text = verificationMsg,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    if (isMockDetected) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CrimsonErrorContainer.copy(alpha = 0.6f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = CrimsonError,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تحذير أمني: تم رصد تطبيق تزييف موقع (Fake GPS) وسيتم حظر التحضير.",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3.5 Shift Schedule Card / Daily Work Reminder
        item {
            val formattedEnd = if (workEndTime.isNotBlank()) {
                val clean = workEndTime.trim()
                if (clean.contains("م") || clean.contains("ص")) clean else formatDisplayTimeAr(clean)
            } else ""

            val todayDay = weeklySchedule.find { it.dayKey.equals(getTodayDayKey(), ignoreCase = true) }
            val totalWeeklyHours = weeklySchedule.filter { it.isWorkday }.sumOf { it.hoursCount }
            val scheduleHeader = when {
                isCheckedIn -> "دوامك نشط الآن"
                workSystem.isNotBlank() -> workSystem
                totalWeeklyHours > 0 -> "نظام الساعات ($totalWeeklyHours س / أسبوعياً)"
                else -> "مواعيد وجدول العمل المعتمد"
            }

            Surface(
                color = DarkCardBg,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, brandColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenSchedule() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = brandColor.copy(alpha = 0.15f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = brandColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = scheduleHeader,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                    contentDescription = null,
                                    tint = brandColor,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = when {
                                    todayDay != null && todayDay.isWorkday ->
                                        "اليوم ${todayDay.dayNameAr}: ${formatDisplayTimeAr(todayDay.startTime)} - ${formatDisplayTimeAr(todayDay.endTime)} (${todayDay.hoursCount} س) • عرض الجدول"
                                    todayDay != null ->
                                        "اليوم ${todayDay.dayNameAr}: عطلة رسمية (يوم راحة) • عرض الجدول"
                                    employeeShifts.isNotEmpty() ->
                                        employeeShifts.joinToString(" • ") { "${it.name}: ${it.startTime}-${it.endTime}" }
                                    formattedEnd.isNotBlank() ->
                                        "نهاية دوامك في تمام $formattedEnd"
                                    else ->
                                        "بانتظار تحديد جدول الدوام من الإدارة"
                                },
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    StatusBadge(
                        text = if (isCheckedIn) "دوامك نشط الآن" else if (todayDay != null && !todayDay.isWorkday) "عطلة اليوم" else "جدول الدوام",
                        color = if (todayDay != null && !todayDay.isWorkday) AmberWarning else EmeraldGreen,
                        containerColor = if (todayDay != null && !todayDay.isWorkday) AmberWarning.copy(alpha = 0.15f) else EmeraldGreenContainer
                    )
                }
            }
        }

        // 4. Recent Attendance Preview Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "آخر عمليات الحضور والانصراف",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onViewAllHistory) {
                    Text(
                        text = "عرض السجل الكامل (${records.size})",
                        color = brandColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (records.isEmpty()) {
            item {
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.EventAvailable,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "لا توجد سجلات حضور مسجلة لحسابك حتى الآن",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            items(records.take(3)) { record ->
                AttendanceRecordCard(record = record)
            }
        }
    }
}

@Composable
private fun AttendanceHistoryTabContent(
    records: List<AttendanceRecordEntity>,
    brandColor: Color,
    onExportCsv: () -> Unit
) {
    val compliantRecordsCount = remember(records) {
        records.count { !it.geofenceStatus.contains("انتهاك") && !it.geofenceStatus.contains("خارج") }
    }
    val compliancePercentage = if (records.isEmpty()) "--" else "${(compliantRecordsCount * 100) / records.size}%"
    val complianceSubtitle = if (records.isEmpty()) "لا توجد عمليات بعد" else "$compliantRecordsCount من ${records.size} في مقر العمل"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatMetricCard(
                    modifier = Modifier.weight(1f),
                    title = "إجمالي السجلات",
                    value = "${records.size}",
                    icon = Icons.Default.FactCheck,
                    accentColor = brandColor
                )
                StatMetricCard(
                    modifier = Modifier.weight(1f),
                    title = "الالتزام الجغرافي",
                    value = compliancePercentage,
                    subtitle = complianceSubtitle,
                    icon = Icons.Default.VerifiedUser,
                    accentColor = EmeraldGreen
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "سجل حضورك اليومي",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                if (records.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onExportCsv,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = brandColor),
                        border = androidx.compose.foundation.BorderStroke(1.dp, brandColor.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تصدير CSV", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (records.isEmpty()) {
            item {
                GlassmorphicCard(backgroundColor = DarkSurface) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.HistoryToggleOff,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "لم تقم بتسجيل أي بصمة حضور بعد",
                            color = TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            items(records) { record ->
                AttendanceRecordCard(record = record)
            }
        }
    }
}

@Composable
private fun BranchesAndRequestsTabContent(
    viewModel: MainViewModel,
    orgBranches: List<CloudBranchLocation>,
    selectedBranchId: String?,
    currentBranchName: String,
    currentDistanceMeters: Int,
    currentRadiusMeters: Int,
    requests: List<EmployeeRequestItem>,
    submissionMessage: String,
    allowLeaveRequests: Boolean,
    brandColor: Color
) {
    var selectedRequestType by remember { mutableStateOf("طلب إجازة") }
    var requestReason by remember { mutableStateOf("") }
    val requestTypes = listOf("طلب إجازة", "مهمة عمل خارجية", "عذر تأخير")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Section 1: Approved Branches / Geofences from Web Dashboard
        item {
            GlassmorphicCard(
                borderColor = brandColor.copy(alpha = 0.4f),
                backgroundColor = DarkSurface
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = brandColor)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "مواقع وفروع العمل المعتمدة",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "المواقع المتاحة لتسجيل حضورك وانصرافك",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (orgBranches.isEmpty()) {
                        Surface(
                            color = DarkCardBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(currentBranchName.ifBlank { "بانتظار تحديد المقر من الإدارة" }, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (currentRadiusMeters > 0) "موقع عمل معتمد لتسجيل الحضور" else "لم يتم تفعيل الموقع بعد",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                StatusBadge(
                                    text = when {
                                        currentDistanceMeters < 0 || currentRadiusMeters <= 0 -> "بانتظار الموقع"
                                        currentDistanceMeters <= currentRadiusMeters -> "داخل مقر العمل"
                                        else -> "خارج مقر العمل"
                                    },
                                    color = if (currentDistanceMeters in 0..currentRadiusMeters && currentRadiusMeters > 0) EmeraldGreen else AmberWarning,
                                    containerColor = if (currentDistanceMeters in 0..currentRadiusMeters && currentRadiusMeters > 0) EmeraldGreenContainer else CrimsonErrorContainer
                                )
                            }
                        }
                    } else {
                        orgBranches.forEach { branch ->
                            val isSelected = branch.id == selectedBranchId
                            Surface(
                                color = if (isSelected) brandColor.copy(alpha = 0.12f) else DarkCardBg,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isSelected) brandColor else DarkSurfaceBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectBranchLocation(branch) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            imageVector = if (isSelected) Icons.Default.RadioButtonChecked else Icons.Default.LocationOn,
                                            contentDescription = null,
                                            tint = if (isSelected) brandColor else TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = branch.name,
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "موقع عمل معتمد لتسجيل الحضور",
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        StatusBadge(
                                            text = "الفرع النشط",
                                            color = brandColor,
                                            containerColor = NeonCyanContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Submit Leave / External Mission / Excuse Request to HR Dashboard
        if (allowLeaveRequests) {
            item {
                GlassmorphicCard(
                    borderColor = DarkSurfaceBorder,
                    backgroundColor = DarkSurface
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null, tint = EmeraldGreen)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "إرفع طلبك أو عذرك",
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "أرسل تفاصيل طلبك وانتظر الموافقة...",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        requestTypes.forEach { type ->
                            val selected = selectedRequestType == type
                            FilterChip(
                                selected = selected,
                                onClick = { selectedRequestType = type },
                                label = { Text(type, fontSize = 11.sp, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = brandColor.copy(alpha = 0.2f),
                                    selectedLabelColor = brandColor
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = requestReason,
                        onValueChange = { requestReason = it },
                        label = { Text("تفاصيل الطلب / العذر والتاريخ") },
                        placeholder = { Text("مثال: مهمة عمل خارجية لدى عميل، أو طلب إجازة ليوم غد...") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = brandColor,
                            unfocusedBorderColor = DarkSurfaceBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("request_reason_input"),
                        minLines = 3
                    )

                    if (submissionMessage.isNotBlank()) {
                        Text(
                            text = submissionMessage,
                            color = EmeraldGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                        Button(
                            onClick = {
                                viewModel.submitEmployeeRequest(selectedRequestType, requestReason)
                                requestReason = ""
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = brandColor,
                                contentColor = contrastContentColor(brandColor)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("submit_request_button")
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("إرسال الطلب الآن", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        // Section 3: Submitted Requests History
        if (requests.isNotEmpty()) {
            item {
                Text(
                    text = "طلباتي السابقة (${requests.size})",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            items(requests) { req ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(req.requestType, color = brandColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            StatusBadge(
                                text = req.status,
                                color = when {
                                    req.status.contains("مقبول") || req.status.contains("معتمد") -> EmeraldGreen
                                    req.status.contains("مرفوض") -> CrimsonError
                                    else -> AmberWarning
                                },
                                containerColor = when {
                                    req.status.contains("مقبول") || req.status.contains("معتمد") -> EmeraldGreenContainer
                                    req.status.contains("مرفوض") -> CrimsonErrorContainer
                                    else -> NeonCyanContainer
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(req.reason, color = TextPrimary, fontSize = 12.sp)
                        if (req.adminNote.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = DarkCardBg,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, DarkSurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "رد الإدارة: ${req.adminNote}",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(req.date, color = TextMuted, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DigitalBadgeProfileTabContent(
    empName: String,
    empCode: String,
    orgName: String,
    orgCode: String,
    orgType: String,
    orgLogoBase64: String?,
    branchName: String,
    workSchedule: String,
    deviceModel: String,
    brandColor: Color,
    isCheckedIn: Boolean,
    records: List<AttendanceRecordEntity>,
    authViewModel: AuthViewModel,
    onSignOut: () -> Unit
) {
    var showChangePassDialog by remember { mutableStateOf(false) }
    var currentPassInput by remember { mutableStateOf("") }
    var newPassInput by remember { mutableStateOf("") }
    var confirmPassInput by remember { mutableStateOf("") }
    var passFeedbackMsg by remember { mutableStateOf<String?>(null) }
    var passSuccessMsg by remember { mutableStateOf<String?>(null) }
    var isSavingPass by remember { mutableStateOf(false) }

    val todayDateStr = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date())
    }
    val hasTodayCompleted = remember(records, todayDateStr) {
        records.any { it.date.startsWith(todayDateStr) && it.checkOutTime != "--:--" && it.checkOutTime.isNotBlank() }
    }
    val hasTodayCheckIn = remember(records, todayDateStr) {
        records.any { it.date.startsWith(todayDateStr) }
    }

    if (showChangePassDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSavingPass) {
                    showChangePassDialog = false
                    currentPassInput = ""
                    newPassInput = ""
                    confirmPassInput = ""
                    passFeedbackMsg = null
                    passSuccessMsg = null
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LockReset,
                        contentDescription = null,
                        tint = brandColor
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "تغيير كلمة المرور الخاصة بي",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "يمكنك تغيير كلمة المرور المعتمدة لحسابك في أي وقت، وسيتم حفظها بشكل دائم في السحابة وعلى هذا الهاتف.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )

                    OutlinedTextField(
                        value = currentPassInput,
                        onValueChange = { currentPassInput = it; passFeedbackMsg = null },
                        label = { Text("كلمة المرور الحالية") },
                        placeholder = { Text("أدخل كلمة مرورك الحالية") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = brandColor,
                            focusedLabelColor = brandColor,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newPassInput,
                        onValueChange = { newPassInput = it; passFeedbackMsg = null },
                        label = { Text("كلمة المرور الجديدة") },
                        placeholder = { Text("4 خانات على الأقل") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = brandColor,
                            focusedLabelColor = brandColor,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = confirmPassInput,
                        onValueChange = { confirmPassInput = it; passFeedbackMsg = null },
                        label = { Text("تأكيد كلمة المرور الجديدة") },
                        placeholder = { Text("أعد كتابة كلمة المرور الجديدة") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = brandColor,
                            focusedLabelColor = brandColor,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!passFeedbackMsg.isNullOrBlank()) {
                        Text(
                            text = passFeedbackMsg!!,
                            color = CrimsonError,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (!passSuccessMsg.isNullOrBlank()) {
                        Text(
                            text = passSuccessMsg!!,
                            color = EmeraldGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPassInput.trim().length < 4) {
                            passFeedbackMsg = "يجب أن تكون كلمة المرور الجديدة 4 أحرف أو أرقام على الأقل"
                            return@Button
                        }
                        if (newPassInput.trim() != confirmPassInput.trim()) {
                            passFeedbackMsg = "كلمة المرور الجديدة وتأكيدها غير متطابقين"
                            return@Button
                        }
                        isSavingPass = true
                        passFeedbackMsg = null
                        authViewModel.changePassword(
                            currentPass = currentPassInput.trim(),
                            newPass = newPassInput.trim()
                        ) { success, msg ->
                            isSavingPass = false
                            if (success) {
                                passSuccessMsg = msg
                                passFeedbackMsg = null
                            } else {
                                passFeedbackMsg = msg
                                passSuccessMsg = null
                            }
                        }
                    },
                    enabled = !isSavingPass,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = brandColor,
                        contentColor = contrastContentColor(brandColor)
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (isSavingPass) "جاري الحفظ..." else "حفظ كلمة المرور",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showChangePassDialog = false
                        currentPassInput = ""
                        newPassInput = ""
                        confirmPassInput = ""
                        passFeedbackMsg = null
                        passSuccessMsg = null
                    }
                ) {
                    Text("إغلاق", color = TextSecondary)
                }
            },
            containerColor = DarkSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            GlassmorphicCard(
                borderColor = brandColor,
                backgroundColor = DarkCardBg
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val fallbackIcon = when {
                        orgType.contains("جامعة") || orgName.contains("جامعة") -> Icons.Default.School
                        orgType.contains("صحي") || orgName.contains("مستشفى") || orgName.contains("عياد") -> Icons.Default.LocalHospital
                        else -> Icons.Default.Business
                    }
                    OrgLogoAvatar(
                        logoBase64 = orgLogoBase64,
                        fallbackIcon = fallbackIcon,
                        accentColor = brandColor,
                        size = 76.dp,
                        cornerRadius = 20.dp,
                        orgName = orgName,
                        orgCode = orgCode
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = empName,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = orgName,
                        color = brandColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val (badgeText, badgeColor, badgeContainer) = when {
                        isCheckedIn -> Triple("دوامك نشط الآن", EmeraldGreen, EmeraldGreenContainer)
                        hasTodayCompleted -> Triple("سجلّك مكتمل اليوم", EmeraldGreen, EmeraldGreenContainer)
                        hasTodayCheckIn -> Triple("تم تسجيل حضور اليوم", brandColor, brandColor.copy(alpha = 0.16f))
                        else -> Triple("في انتظار تسجيل الحضور", AmberWarning, Color(0xFF451A03))
                    }
                    StatusBadge(
                        text = badgeText,
                        color = badgeColor,
                        containerColor = badgeContainer
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                    HorizontalDivider(color = DarkSurfaceBorder)
                    Spacer(modifier = Modifier.height(14.dp))

                    ProfileInfoRow(label = "الرقم الوظيفي", value = empCode, icon = Icons.Default.Badge)
                    ProfileInfoRow(label = "رمز المؤسسة", value = orgCode, icon = Icons.Default.Domain)
                    ProfileInfoRow(label = "موقع العمل المعتمد", value = branchName.ifBlank { "يُحدّد من الإدارة" }, icon = Icons.Default.Place)
                    ProfileInfoRow(label = "مواعيد الدوام", value = workSchedule.ifBlank { "حسب جدول الإدارة" }, icon = Icons.Default.Schedule)
                    ProfileInfoRow(label = "جهازك المعتمد", value = deviceModel, icon = Icons.Default.PhoneAndroid)
                    ProfileInfoRow(label = "طريقة التحقق المعتمدة", value = "بصمة الجهاز + الموقع (GPS)", icon = Icons.Default.Fingerprint)
                }
            }
        }

        // بطاقة أمان كلمة المرور وحفظ الجلسة الدائمة على الهاتف
        item {
            GlassmorphicCard(
                borderColor = DarkSurfaceBorder,
                backgroundColor = DarkSurface
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = brandColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "أمان الحساب وكلمة المرور",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                passFeedbackMsg = null
                                passSuccessMsg = null
                                showChangePassDialog = true
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = brandColor),
                            border = androidx.compose.foundation.BorderStroke(1.dp, brandColor.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 38.dp)
                        ) {
                            Icon(Icons.Default.LockReset, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تغيير كلمة المرور", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = DarkSurfaceBorder.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "تسجيل الدخول التلقائي مفعل دائماً",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "بياناتك محفوظة بشكل دائم وآمن على هذا الهاتف؛ لن تضطر لإعادة إدخال الرمز أو كلمة المرور عند فتح التطبيق.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonErrorContainer,
                    contentColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("تسجيل الخروج من الحساب", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, color = TextSecondary, fontSize = 12.sp)
        }
        Text(text = value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AttendanceRecordCard(record: AttendanceRecordEntity) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = record.date,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                StatusBadge(
                    text = record.status,
                    color = if (record.status.contains("منتظم") || record.status.contains("مكتمل")) EmeraldGreen else AmberWarning,
                    containerColor = if (record.status.contains("منتظم") || record.status.contains("مكتمل")) EmeraldGreenContainer else Color(0xFF451A03)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "وقت الحضور", color = TextMuted, fontSize = 10.sp)
                    Text(text = record.checkInTime, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                Column {
                    Text(text = "وقت الانصراف", color = TextMuted, fontSize = 10.sp)
                    Text(text = record.checkOutTime, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                Column {
                    Text(text = "طريقة التحقق", color = TextMuted, fontSize = 10.sp)
                    Text(text = record.verificationMethod, color = NeonCyanBright, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = DarkSurfaceBorder.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val cleanGeofenceStatus = remember(record.geofenceStatus) {
                        val stripped = record.geofenceStatus
                            .replace(Regex("""\s*\(\s*\d+\s*(م|m)\s*\)"""), "")
                            .trim()
                        when {
                            stripped.isBlank() || stripped == "داخل النطاق" -> "داخل مقر العمل"
                            stripped == "خارج النطاق" -> "خارج مقر العمل"
                            else -> stripped
                        }
                    }
                    Text(
                        text = "${record.branchName} • $cleanGeofenceStatus",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Text(
                    text = record.deviceModel,
                    color = TextMuted,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun WeeklyScheduleDialog(
    schedule: List<DayWorkSchedule>,
    workSystem: String,
    orgName: String,
    brandColor: Color,
    onDismiss: () -> Unit
) {
    val totalApprovedHours = remember(schedule) {
        schedule.filter { it.isWorkday }.sumOf { it.hoursCount }
    }
    val activeDaysCount = remember(schedule) {
        schedule.count { it.isWorkday }
    }
    val todayKey = remember { getTodayDayKey() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.88f)
                .border(1.dp, brandColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = brandColor.copy(alpha = 0.15f),
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.DateRange,
                                        contentDescription = null,
                                        tint = brandColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = "جدول نصاب الساعات والأيام المعتمدة أسبوعياً",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "مواعيد الحضور والانصراف المعتمدة من $orgName لكل يوم؛ متزامنة لحظياً.",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "إغلاق", tint = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Badges Row (Dynamic Work System & Active Days Summary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldGreen.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = if (workSystem.isNotBlank()) workSystem else "نظام الساعات ( $totalApprovedHours س / أسبوعياً )",
                            color = EmeraldGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = brandColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, brandColor.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = "$activeDaysCount أيام عمل معتمدة • $totalApprovedHours ساعة أسبوعياً",
                            color = brandColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Table Header
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DarkSurfaceBorder.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("اليوم", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                        Text("حالة العمل", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.1f))
                        Text("بداية الدوام", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                        Text("نهاية الدوام", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                        Text("الساعات", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Days List
                if (schedule.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DateRange,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "لم يتم تعيين جدول دوام أسبوعي من الإدارة بعد",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(schedule) { day ->
                        val isToday = day.dayKey.equals(todayKey, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isToday) brandColor.copy(alpha = 0.12f) else DarkBg.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (isToday) brandColor.copy(alpha = 0.6f) else DarkSurfaceBorder.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Day Name + Badge if today
                                Column(modifier = Modifier.weight(1.3f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = day.dayNameAr,
                                            color = TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (isToday) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = brandColor,
                                                modifier = Modifier.padding(start = 2.dp)
                                            ) {
                                                Text(
                                                    text = "اليوم",
                                                    color = contrastContentColor(brandColor),
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = day.dayNameEn,
                                        color = TextSecondary.copy(alpha = 0.7f),
                                        fontSize = 10.sp
                                    )
                                }

                                // Work Status (مفعل / عطلة)
                                Box(modifier = Modifier.weight(1.1f)) {
                                    if (day.isWorkday) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = EmeraldGreen.copy(alpha = 0.18f),
                                            border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.5f))
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(EmeraldGreen)
                                                )
                                                Text("مفعل", color = EmeraldGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = DarkSurfaceBorder.copy(alpha = 0.5f)
                                        ) {
                                            Text(
                                                text = "عطلة",
                                                color = TextSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                // Start Time
                                Text(
                                    text = if (day.isWorkday) formatDisplayTimeAr(day.startTime) else "--:--",
                                    color = if (day.isWorkday) TextPrimary else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (day.isWorkday) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1.2f)
                                )

                                // End Time
                                Text(
                                    text = if (day.isWorkday) formatDisplayTimeAr(day.endTime) else "--:--",
                                    color = if (day.isWorkday) TextPrimary else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (day.isWorkday) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1.2f)
                                )

                                // Hours count
                                Box(modifier = Modifier.weight(1f)) {
                                    if (day.isWorkday) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = EmeraldGreen.copy(alpha = 0.15f),
                                            border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.4f))
                                        ) {
                                            Text(
                                                text = "${day.hoursCount} س",
                                                color = EmeraldGreen,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else {
                                        Text("0 س", color = TextSecondary, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
fun NotificationCenterDialog(
    notifications: List<EmployeeNotificationItem>,
    unreadCount: Int,
    orgName: String,
    orgCode: String,
    orgLogoBase64: String?,
    brandColor: Color,
    onDismiss: () -> Unit,
    onMarkAsRead: (String) -> Unit,
    onMarkAllAsRead: () -> Unit,
    onDeleteNotification: (String) -> Unit,
    onDeleteAllNotifications: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }
    var showConfirmDeleteAll by remember { mutableStateOf(false) }
    val brandOnColor = contrastContentColor(brandColor)

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            title = { Text("حذف جميع الإشعارات؟", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "سيتم إخفاء جميع الرسائل والإشعارات الحالية من صندوق الوارد الخاص بك.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteAll = false
                        onDeleteAllNotifications()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = Color.White)
                ) {
                    Text("حذف الكل", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text("إلغاء", color = TextSecondary)
                }
            },
            containerColor = DarkSurface
        )
    }

    val filteredList = remember(notifications, selectedFilter) {
        when (selectedFilter) {
            "PERSONAL" -> notifications.filter { it.type == "personal" }
            "REQUESTS" -> notifications.filter { it.type == "leave_update" }
            "ANNOUNCEMENTS" -> notifications.filter { it.type == "announcement" || it.type == "shift_reminder" }
            else -> notifications
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.85f)
                .border(1.dp, brandColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header with Org Logo & Title
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        OrgLogoAvatar(
                            logoBase64 = orgLogoBase64,
                            fallbackIcon = Icons.Default.School,
                            accentColor = brandColor,
                            size = 42.dp,
                            cornerRadius = 12.dp,
                            orgName = orgName,
                            orgCode = orgCode
                        )
                        Column {
                            Text(
                                text = "الإشعارات والرسائل الإدارية",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$orgName • $orgCode",
                                color = brandColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Filter Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == "ALL",
                        onClick = { selectedFilter = "ALL" },
                        label = { Text("الكل (${notifications.size})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = brandColor,
                            selectedLabelColor = brandOnColor
                        )
                    )
                    FilterChip(
                        selected = selectedFilter == "PERSONAL",
                        onClick = { selectedFilter = "PERSONAL" },
                        label = { Text("رسائل خاصة 👤 (${notifications.count { it.type == "personal" }})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = brandColor,
                            selectedLabelColor = brandOnColor
                        )
                    )
                    FilterChip(
                        selected = selectedFilter == "REQUESTS",
                        onClick = { selectedFilter = "REQUESTS" },
                        label = { Text("طلباتي 📋 (${notifications.count { it.type == "leave_update" }})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = brandColor,
                            selectedLabelColor = brandOnColor
                        )
                    )
                    FilterChip(
                        selected = selectedFilter == "ANNOUNCEMENTS",
                        onClick = { selectedFilter = "ANNOUNCEMENTS" },
                        label = { Text("تعاميم 📢 (${notifications.count { it.type == "announcement" || it.type == "shift_reminder" }})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = brandColor,
                            selectedLabelColor = brandOnColor
                        )
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (notifications.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (unreadCount > 0) "لديك $unreadCount إشعار غير مقروء" else "إجمالي الرسائل: ${notifications.size}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (unreadCount > 0) {
                                TextButton(
                                    onClick = onMarkAllAsRead,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DoneAll,
                                        contentDescription = null,
                                        tint = brandColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("تحديد كمقروء", color = brandColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            TextButton(
                                onClick = { showConfirmDeleteAll = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("delete_all_notifications_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    tint = CrimsonError,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("حذف الكل", color = CrimsonError, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    HorizontalDivider(color = DarkSurfaceBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 6.dp))
                }

                // Notification Items List
                if (filteredList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Drafts,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "لا توجد رسائل أو إشعارات حالياً",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "أنت على اطلاع دائم بكافة التحديثات والقرارات الصادرة من إدارة $orgName.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(filteredList, key = { it.id }) { item ->
                            val borderColor = if (!item.isRead) brandColor.copy(alpha = 0.7f) else DarkSurfaceBorder
                            val cardBg = if (!item.isRead) brandColor.copy(alpha = 0.08f) else DarkCardBg

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val (typeLabel, chipColor, chipBg) = when (item.type) {
                                            "personal" -> Triple("رسالة شخصية 👤", Color(0xFFA5B4FC), Color(0xFF1E1B4B))
                                            "leave_update" -> Triple("تحديث إداري 📋", EmeraldGreen, EmeraldGreenContainer)
                                            "shift_reminder" -> Triple("تذكير دوام ⏰", NeonCyanBright, Color(0xFF0C4A6E))
                                            else -> Triple("تعميم رسمي 📢", AmberWarning, Color(0xFF451A03))
                                        }

                                        Surface(
                                            color = chipBg,
                                            shape = RoundedCornerShape(8.dp),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, chipColor.copy(alpha = 0.4f))
                                        ) {
                                            Text(
                                                text = typeLabel,
                                                color = chipColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }

                                        Text(
                                            text = item.timestamp,
                                            color = TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = item.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = item.message,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "المرسل: ${item.sender}",
                                            color = TextMuted,
                                            fontSize = 10.sp,
                                            modifier = Modifier.weight(1f)
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            if (!item.isRead) {
                                                TextButton(
                                                    onClick = { onMarkAsRead(item.id) },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = brandColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("تحديد كمقروء", color = brandColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            } else {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Default.DoneAll,
                                                        contentDescription = null,
                                                        tint = TextMuted,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("تمت القراءة", color = TextMuted, fontSize = 10.sp)
                                                }
                                            }

                                            IconButton(
                                                onClick = { onDeleteNotification(item.id) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("delete_notification_${item.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "حذف الرسالة",
                                                    tint = CrimsonError.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PunchGreetingDialog(
    greeting: PunchFeedbackGreeting,
    orgCode: String,
    orgLogoBase64: String?,
    brandColor: Color,
    onDismiss: () -> Unit
) {
    val accentColor = if (greeting.isCheckOut) EmeraldGreen else brandColor
    val containerAccent = if (greeting.isCheckOut) EmeraldGreenContainer else brandColor.copy(alpha = 0.16f)

    var visible by remember(greeting.id) { mutableStateOf(false) }
    LaunchedEffect(greeting.id) {
        visible = true
    }
    val cardScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.9f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "greetingScale"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 460.dp)
                .scale(cardScale)
                .testTag("punch_greeting_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.7f)),
            tonalElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.18f),
                                DarkSurface,
                                DarkCardBg
                            )
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        OrgLogoAvatar(
                            logoBase64 = orgLogoBase64,
                            fallbackIcon = Icons.Default.Business,
                            accentColor = brandColor,
                            size = 34.dp,
                            cornerRadius = 10.dp,
                            orgName = greeting.orgName,
                            orgCode = orgCode
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = greeting.orgName,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        color = containerAccent,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = if (greeting.isCheckOut) "توثيق انصراف" else "توثيق حضور",
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(accentColor.copy(alpha = 0.32f), accentColor.copy(alpha = 0.08f))
                            )
                        )
                        .border(2.dp, accentColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (greeting.isCheckOut) Icons.Default.Favorite else Icons.Default.Verified,
                        contentDescription = if (greeting.isCheckOut) "تم تسجيل الانصراف" else "تم تسجيل الحضور",
                        tint = accentColor,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = greeting.headline,
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 26.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = DarkCardBg.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, DarkSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = greeting.warmMessage,
                        color = TextPrimary.copy(alpha = 0.94f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = DarkSurfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = greeting.timeStr,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        color = DarkSurfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = greeting.branchName,
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dismiss_punch_greeting_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = contrastContentColor(accentColor)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = if (greeting.isCheckOut) "شكراً • في أمان الله" else "شكراً • يوم موفق",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
