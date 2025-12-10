package com.aethernet

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.core.DeviceCapabilitiesManager
import com.aethernet.core.DeviceCapabilitiesManager.DeviceProfile
import com.aethernet.core.DeviceCapabilitiesManager.PerformanceTier
import com.aethernet.profile.ProfileSettings
import com.aethernet.settings.*
import com.aethernet.settings.ai.AILearningMode
import com.aethernet.settings.ai.AISettings
import com.aethernet.settings.data.DataSettings
import com.aethernet.settings.diagnostics.LogLevel
import com.aethernet.settings.diagnostics.SystemLog
import com.aethernet.settings.notifications.NotificationSettings
import com.aethernet.settings.power.PowerModeType
import com.aethernet.settings.power.PowerSettings
import com.aethernet.settings.routing.RoutingProtocol
import com.aethernet.settings.routing.RoutingSettings
import com.aethernet.settings.transport.TransportSettings
import com.aethernet.settings.transport.TransportStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED SETTINGS DATA MODELS
// ═══════════════════════════════════════════════════════════════════════════════

enum class EnhancedSettingsCategory(
    val label: String,
    val icon: ImageVector,
    val description: String
) {
    PROFILE("Profile", Icons.Outlined.Person, "Your identity & avatar"),
    ACCOUNT("Account", Icons.Outlined.AccountCircle, "Account & session management"),
    NETWORK("Network", Icons.Outlined.Hub, "Mesh network protocols"),
    TRANSPORT("Transport", Icons.Outlined.SwapHoriz, "Individual transport layers"),
    ROUTING("Routing", Icons.Outlined.Route, "Routing protocol selection"),
    AI("Intelligence", Icons.Outlined.Psychology, "AI & learning configuration"),
    SECURITY("Security", Icons.Outlined.Security, "Encryption & protection"),
    POWER("Power", Icons.Outlined.BatteryChargingFull, "Power & performance modes"),
    SYSTEM("System", Icons.Outlined.Settings, "UI & performance"),
    NOTIFICATIONS("Alerts", Icons.Outlined.Notifications, "Notification preferences"),
    DATA("Data", Icons.Outlined.Storage, "Storage & cache"),
    DIAGNOSTICS("Diagnostics", Icons.Outlined.Analytics, "System monitoring"),
    ADVANCED("Advanced", Icons.Outlined.Build, "Developer options"),
    CONSOLE("Console", Icons.Outlined.Terminal, "Live system logs")
}

// Complete Enhanced Settings State
data class EnhancedSettingsState(
    val selectedCategory: EnhancedSettingsCategory = EnhancedSettingsCategory.PROFILE,
    val profileSettings: ProfileSettings = ProfileSettings(),
    val aiSettings: AISettings = AISettings(),
    val transportSettings: TransportSettings = TransportSettings(),
    val transportStatuses: List<TransportStatus> = emptyList(),
    val routingSettings: RoutingSettings = RoutingSettings(),
    val powerSettings: PowerSettings = PowerSettings(),
    val notificationSettings: NotificationSettings = NotificationSettings(),
    val dataSettings: DataSettings = DataSettings(),
    // Existing settings
    val accountSettings: AccountSettings = AccountSettings(),
    val systemSettings: SystemSettings = SystemSettings(),
    val networkSettings: NetworkSettings = NetworkSettings(),
    val securitySettings: SecuritySettings = SecuritySettings(),
    val diagnosticsData: DiagnosticsData = DiagnosticsData(),
    val advancedSettings: AdvancedSettings = AdvancedSettings(),
    val consoleLogs: List<SystemLog> = emptyList(),
    // Loading states
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null
)

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN ENHANCED SETTINGS SCREEN
// ═══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnhancedSettingsScreen(
    state: EnhancedSettingsState,
    onCategorySelected: (EnhancedSettingsCategory) -> Unit = {},
    onSettingChanged: (String, Any) -> Unit = { _, _ -> },
    onNavigateBack: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    // Profile actions
    onAvatarSelected: (Uri) -> Unit = {},
    onChangePassword: (String, String, String) -> Unit = { _, _, _ -> },
    onResendVerificationEmail: () -> Unit = {},
    // Account actions
    onLogout: () -> Unit = {},
    onExportAccount: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    // Data actions
    onClearCache: (String) -> Unit = {},
    onExportData: () -> Unit = {},
    onImportData: () -> Unit = {},
    // AI actions
    onResetAILearning: () -> Unit = {},
    // Other actions
    onExportLogs: () -> Unit = {},
    onResetSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val capabilities = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        AppColors.BackgroundDark,
                        Color(0xFF050810),
                        AppColors.BackgroundDark
                    )
                )
            )
    ) {
        // Background Effects (only on high-end devices)
        EnhancedSettingsBackground(capabilities)

        Column(modifier = Modifier.fillMaxSize()) {
            // Enhanced Header
            EnhancedSettingsHeader(
                state = state,
                onNavigateBack = onNavigateBack,
                capabilities = capabilities
            )

            Row(modifier = Modifier.fillMaxSize()) {
                // Enhanced Sidebar
                EnhancedSettingsSidebar(
                    selectedCategory = state.selectedCategory,
                    onCategorySelected = onCategorySelected,
                    capabilities = capabilities
                )

                // Content Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    when (state.selectedCategory) {
                        EnhancedSettingsCategory.PROFILE -> ProfileContent(
                            settings = state.profileSettings,
                            onSettingChanged = onSettingChanged,
                            onAvatarSelected = onAvatarSelected,
                            onChangePassword = onChangePassword,
                            onResendVerificationEmail = onResendVerificationEmail,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.ACCOUNT -> EnhancedAccountContent(
                            settings = state.accountSettings,
                            profileSettings = state.profileSettings,
                            onSettingChanged = onSettingChanged,
                            onLogout = onLogout,
                            onExportAccount = onExportAccount,
                            onDeleteAccount = onDeleteAccount,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.NETWORK -> NetworkSettingsContent(
                            settings = state.networkSettings,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.TRANSPORT -> TransportContent(
                            settings = state.transportSettings,
                            statuses = state.transportStatuses,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.ROUTING -> RoutingContent(
                            settings = state.routingSettings,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.AI -> AIContent(
                            settings = state.aiSettings,
                            onSettingChanged = onSettingChanged,
                            onResetAILearning = onResetAILearning,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.SECURITY -> SecuritySettingsContent(
                            settings = state.securitySettings,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.POWER -> PowerContent(
                            settings = state.powerSettings,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.SYSTEM -> SystemSettingsContent(
                            settings = state.systemSettings,
                            onSettingChanged = onSettingChanged,
                            onClearCache = { onClearCache("all") },
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.NOTIFICATIONS -> NotificationsContent(
                            settings = state.notificationSettings,
                            onSettingChanged = onSettingChanged,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.DATA -> DataContent(
                            settings = state.dataSettings,
                            onSettingChanged = onSettingChanged,
                            onClearCache = onClearCache,
                            onExportData = onExportData,
                            onImportData = onImportData,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.DIAGNOSTICS -> DiagnosticsContent(
                            data = state.diagnosticsData,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.ADVANCED -> AdvancedSettingsContent(
                            settings = state.advancedSettings,
                            onSettingChanged = onSettingChanged,
                            onResetSettings = onResetSettings,
                            capabilities = capabilities
                        )
                        EnhancedSettingsCategory.CONSOLE -> ConsoleContent(
                            logs = state.consoleLogs,
                            onExportLogs = onExportLogs,
                            capabilities = capabilities
                        )
                    }

                    // Loading overlay
                    if (state.isSaving) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AppColors.CyanPrimary)
                        }
                    }
                }
            }
        }

        // Error snackbar
        state.error?.let { error ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                containerColor = AppColors.ThreatHigh.copy(alpha = 0.9f)
            ) {
                Text(error, color = Color.White)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED HEADER
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun EnhancedSettingsHeader(
    state: EnhancedSettingsState,
    onNavigateBack: () -> Unit,
    capabilities: DeviceProfile
) {
    val infiniteTransition = rememberInfiniteTransition(label = "header")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = AppColors.BackgroundDark.copy(alpha = 0.96f),
        tonalElevation = if (capabilities.performanceTier == PerformanceTier.HIGH) 12.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = AppColors.CyanPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Animated Settings Icon
                Box(modifier = Modifier.size(52.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        AppColors.CyanPrimary.copy(alpha = 0.2f),
                                        AppColors.BluePrimary.copy(alpha = 0.2f)
                                    )
                                )
                            )
                            .border(
                                2.dp,
                                AppColors.CyanPrimary.copy(alpha = glowAlpha),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = state.selectedCategory.icon,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = AppColors.CyanPrimary
                        )
                    }
                }

                Column {
                    Text(
                        text = "SYSTEM CONFIGURATION",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 1.8.sp
                    )
                    Text(
                        text = state.selectedCategory.label.uppercase(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.CyanPrimary
                    )
                }
            }

            // Status indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Battery indicator
                HeaderStatusBadge(
                    icon = if (state.powerSettings.isCharging) Icons.Outlined.BatteryChargingFull
                    else Icons.Outlined.Battery5Bar,
                    value = "${state.powerSettings.currentBatteryLevel}%",
                    color = when {
                        state.powerSettings.currentBatteryLevel > 50 -> AppColors.MeshActive
                        state.powerSettings.currentBatteryLevel > 20 -> AppColors.WarningYellow
                        else -> AppColors.ThreatHigh
                    }
                )

                // Power mode indicator
                HeaderStatusBadge(
                    icon = Icons.Outlined.Speed,
                    value = state.powerSettings.powerMode.label.take(3).uppercase(),
                    color = state.powerSettings.powerMode.color
                )
            }
        }
    }
}

@Composable
private fun HeaderStatusBadge(
    icon: ImageVector,
    value: String,
    color: Color
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.CardBackground
        ),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED SIDEBAR
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun EnhancedSettingsSidebar(
    selectedCategory: EnhancedSettingsCategory,
    onCategorySelected: (EnhancedSettingsCategory) -> Unit,
    capabilities: DeviceProfile
) {
    Surface(
        modifier = Modifier
            .width(85.dp)
            .fillMaxHeight(),
        color = AppColors.BackgroundDark.copy(alpha = 0.6f)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(EnhancedSettingsCategory.values()) { category ->
                EnhancedCategoryButton(
                    category = category,
                    isSelected = category == selectedCategory,
                    onClick = { onCategorySelected(category) },
                    capabilities = capabilities
                )
            }
        }
    }
}

@Composable
private fun EnhancedCategoryButton(
    category: EnhancedSettingsCategory,
    isSelected: Boolean,
    onClick: () -> Unit,
    capabilities: DeviceProfile
) {
    val transition = updateTransition(targetState = isSelected, label = "selection")

    val backgroundColor by transition.animateColor(label = "bg") { selected ->
        if (selected) AppColors.CyanPrimary.copy(alpha = 0.2f) else Color.Transparent
    }

    val borderColor by transition.animateColor(label = "border") { selected ->
        if (selected) AppColors.CyanPrimary else Color.Transparent
    }

    val iconColor by transition.animateColor(label = "icon") { selected ->
        if (selected) AppColors.CyanPrimary else AppColors.TextMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .border(
                width = if (isSelected) 1.5.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = category.icon,
            contentDescription = category.label,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = category.label.uppercase(),
            fontSize = 8.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = iconColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = 0.3.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// PROFILE CONTENT - NEW SECTION
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun ProfileContent(
    settings: ProfileSettings,
    onSettingChanged: (String, Any) -> Unit,
    onAvatarSelected: (Uri) -> Unit,
    onChangePassword: (String, String, String) -> Unit,
    onResendVerificationEmail: () -> Unit,
    capabilities: DeviceProfile
) {
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showAvatarPicker by remember { mutableStateOf(false) }

    // Image picker launcher
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { onAvatarSelected(it) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Avatar Section
        item {
            SettingsSectionTitle("AVATAR & IDENTITY")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Avatar with edit button
                    Box(
                        modifier = Modifier.padding(vertical = 16.dp),
                        contentAlignment = Alignment.BottomEnd
                    ) {
                        // Avatar circle
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            AppColors.CyanPrimary.copy(alpha = 0.3f),
                                            AppColors.BluePrimary.copy(alpha = 0.3f)
                                        )
                                    )
                                )
                                .border(3.dp, AppColors.CyanPrimary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (settings.avatarUri != null) {
                                // TODO: Load actual image when backend supports it
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(50.dp),
                                    tint = AppColors.CyanPrimary
                                )
                            } else {
                                val initials = settings.displayName.take(2).uppercase()
                                    .takeIf { it.isNotEmpty() }
                                    ?: settings.username.take(2).uppercase().takeIf { it.isNotEmpty() }
                                    ?: "?"
                                Text(
                                    text = initials,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppColors.CyanPrimary
                                )
                            }
                        }

                        // Edit button
                        IconButton(
                            onClick = { imagePickerLauncher.launch("image/*") },
                            modifier = Modifier
                                .size(32.dp)
                                .background(AppColors.CyanPrimary, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CameraAlt,
                                contentDescription = "Change Avatar",
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // PLACEHOLDER WARNING
                    PlaceholderWarning(
                        message = "Avatar upload requires backend implementation. Endpoint needed: POST /api/users/avatar (multipart/form-data)"
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Display Name
                    ProfileTextField(
                        label = "Display Name",
                        value = settings.displayName,
                        placeholder = "Enter your display name",
                        onValueChange = { onSettingChanged("displayName", it) },
                        leadingIcon = Icons.Outlined.Badge,
                        isPlaceholder = true,
                        placeholderReason = "Needs PUT /api/users/profile endpoint"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Bio
                    ProfileTextField(
                        label = "Bio",
                        value = settings.bio,
                        placeholder = "Tell others about yourself",
                        onValueChange = { onSettingChanged("bio", it) },
                        leadingIcon = Icons.Outlined.Description,
                        singleLine = false,
                        maxLines = 3,
                        isPlaceholder = true,
                        placeholderReason = "Needs PUT /api/users/profile endpoint"
                    )
                }
            }
        }

        // Email & Verification
        item {
            SettingsSectionTitle("EMAIL & VERIFICATION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    // Email display
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Email,
                                contentDescription = null,
                                tint = AppColors.CyanPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = settings.email.takeIf { it.isNotEmpty() } ?: "No email set",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                                Text(
                                    text = if (settings.isEmailVerified) "Verified" else "Not verified",
                                    fontSize = 12.sp,
                                    color = if (settings.isEmailVerified) AppColors.MeshActive
                                    else AppColors.WarningYellow
                                )
                            }
                        }

                        if (settings.isEmailVerified) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = "Verified",
                                tint = AppColors.MeshActive,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    if (!settings.isEmailVerified && settings.email.isNotEmpty()) {
                        SettingsDivider()

                        ActionButton(
                            label = "Resend Verification Email",
                            description = "Send a new verification link to your email",
                            icon = Icons.Outlined.MarkEmailRead,
                            color = AppColors.CyanPrimary,
                            onClick = onResendVerificationEmail
                        )
                    }
                }
            }
        }

        // Password Change Section
        item {
            SettingsSectionTitle("PASSWORD & SECURITY")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.WarningYellow.copy(alpha = 0.3f)
            ) {
                Column {
                    ActionButton(
                        label = "Change Password",
                        description = "Update your account password",
                        icon = Icons.Outlined.Lock,
                        color = AppColors.WarningYellow,
                        onClick = { showPasswordDialog = true }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Reset Password via Email",
                        description = "Send password reset link to your email",
                        icon = Icons.Outlined.LockReset,
                        color = AppColors.CyanPrimary,
                        onClick = {
                            // This uses the existing ForgotPasswordApi
                            onSettingChanged("triggerPasswordReset", true)
                        }
                    )
                }
            }
        }

        // Cryptographic Identity
        item {
            SettingsSectionTitle("CRYPTOGRAPHIC IDENTITY")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CryptoInfoRow(
                        label = "NODE ID",
                        value = settings.nodeId.takeIf { it.isNotEmpty() } ?: "Not generated",
                        icon = Icons.Outlined.Fingerprint
                    )

                    CryptoInfoRow(
                        label = "PUBLIC KEY",
                        value = settings.publicKey.take(32) + "..." + settings.publicKey.takeLast(8),
                        icon = Icons.Outlined.Key,
                        isMonospace = true
                    )

                    CryptoInfoRow(
                        label = "REGISTERED",
                        value = if (settings.registrationDate > 0)
                            formatDate(settings.registrationDate) else "Unknown",
                        icon = Icons.Outlined.CalendarMonth
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }

    // Password Change Dialog
    if (showPasswordDialog) {
        PasswordChangeDialog(
            onDismiss = { showPasswordDialog = false },
            onConfirm = { old, new, confirm ->
                onChangePassword(old, new, confirm)
                showPasswordDialog = false
            },
            capabilities = capabilities
        )
    }
}

@Composable
private fun PlaceholderWarning(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFFF4444).copy(alpha = 0.15f)
        ),
        border = BorderStroke(1.dp, Color(0xFFFF4444).copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Warning,
                contentDescription = null,
                tint = Color(0xFFFF4444),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "⚠️ PLACEHOLDER: $message",
                fontSize = 11.sp,
                color = Color(0xFFFF4444),
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun ProfileTextField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    leadingIcon: ImageVector,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    isPlaceholder: Boolean = false,
    placeholderReason: String = ""
) {
    Column {
        Text(
            text = label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isPlaceholder) Color(0xFFFF4444) else AppColors.TextMuted,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(placeholder, color = AppColors.TextMuted)
            },
            leadingIcon = {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (isPlaceholder) Color(0xFFFF4444).copy(alpha = 0.7f)
                    else AppColors.CyanPrimary
                )
            },
            singleLine = singleLine,
            maxLines = maxLines,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = if (isPlaceholder) Color(0xFFFF4444) else AppColors.CyanPrimary,
                unfocusedBorderColor = if (isPlaceholder) Color(0xFFFF4444).copy(alpha = 0.5f)
                else AppColors.CardBorder,
                focusedTextColor = Color.White,
                unfocusedTextColor = AppColors.TextSecondary,
                cursorColor = AppColors.CyanPrimary,
                focusedContainerColor = AppColors.CardBackground,
                unfocusedContainerColor = AppColors.CardBackground
            ),
            shape = RoundedCornerShape(12.dp)
        )

        if (isPlaceholder && placeholderReason.isNotEmpty()) {
            Text(
                text = "⚠️ $placeholderReason",
                fontSize = 10.sp,
                color = Color(0xFFFF4444).copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
        }
    }
}

@Composable
private fun CryptoInfoRow(
    label: String,
    value: String,
    icon: ImageVector,
    isMonospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AppColors.CyanPrimary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextMuted,
                letterSpacing = 1.sp
            )
        }

        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = AppColors.TextSecondary,
            fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// PASSWORD CHANGE DIALOG
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
private fun PasswordChangeDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
    capabilities: DeviceProfile
) {
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showCurrentPassword by remember { mutableStateOf(false) }
    var showNewPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.CardBackground,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary
                )
                Text(
                    text = "CHANGE PASSWORD",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Current Password
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it; error = null },
                    label = { Text("Current Password") },
                    visualTransformation = if (showCurrentPassword)
                        VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showCurrentPassword = !showCurrentPassword }) {
                            Icon(
                                imageVector = if (showCurrentPassword)
                                    Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = AppColors.TextMuted
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.CyanPrimary,
                        unfocusedBorderColor = AppColors.CardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = AppColors.TextSecondary,
                        focusedLabelColor = AppColors.CyanPrimary,
                        unfocusedLabelColor = AppColors.TextMuted
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                // New Password
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; error = null },
                    label = { Text("New Password") },
                    visualTransformation = if (showNewPassword)
                        VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNewPassword = !showNewPassword }) {
                            Icon(
                                imageVector = if (showNewPassword)
                                    Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = AppColors.TextMuted
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.CyanPrimary,
                        unfocusedBorderColor = AppColors.CardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = AppColors.TextSecondary,
                        focusedLabelColor = AppColors.CyanPrimary,
                        unfocusedLabelColor = AppColors.TextMuted
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                // Password strength indicator
                PasswordStrengthIndicator(password = newPassword)

                // Confirm Password
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; error = null },
                    label = { Text("Confirm New Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    isError = confirmPassword.isNotEmpty() && confirmPassword != newPassword,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.CyanPrimary,
                        unfocusedBorderColor = AppColors.CardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = AppColors.TextSecondary,
                        focusedLabelColor = AppColors.CyanPrimary,
                        unfocusedLabelColor = AppColors.TextMuted,
                        errorBorderColor = AppColors.ThreatHigh
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                // Error message
                error?.let {
                    Text(
                        text = it,
                        color = AppColors.ThreatHigh,
                        fontSize = 12.sp
                    )
                }

                // PLACEHOLDER warning
                PlaceholderWarning(
                    message = "Password change with old password verification needs: PUT /api/auth/password { currentPassword, newPassword }"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        currentPassword.isEmpty() -> error = "Current password is required"
                        newPassword.length < 8 -> error = "Password must be at least 8 characters"
                        newPassword != confirmPassword -> error = "Passwords don't match"
                        else -> onConfirm(currentPassword, newPassword, confirmPassword)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.CyanPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("UPDATE", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = AppColors.TextMuted)
            }
        }
    )
}

@Composable
private fun PasswordStrengthIndicator(password: String) {
    val strength = calculatePasswordStrength(password)
    val strengthColor = when {
        strength >= 0.8f -> AppColors.MeshActive
        strength >= 0.5f -> AppColors.WarningYellow
        strength > 0f -> AppColors.ThreatHigh
        else -> AppColors.TextMuted
    }
    val strengthLabel = when {
        strength >= 0.8f -> "Strong"
        strength >= 0.5f -> "Medium"
        strength > 0f -> "Weak"
        else -> ""
    }

    if (password.isNotEmpty()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Password Strength",
                    fontSize = 11.sp,
                    color = AppColors.TextMuted
                )
                Text(
                    text = strengthLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = strengthColor
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { strength },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = strengthColor,
                trackColor = AppColors.CardBorder
            )
        }
    }
}

private fun calculatePasswordStrength(password: String): Float {
    if (password.isEmpty()) return 0f

    var score = 0f

    // Length
    score += minOf(password.length / 12f, 0.3f)

    // Has lowercase
    if (password.any { it.isLowerCase() }) score += 0.15f

    // Has uppercase
    if (password.any { it.isUpperCase() }) score += 0.15f

    // Has digit
    if (password.any { it.isDigit() }) score += 0.2f

    // Has special char
    if (password.any { !it.isLetterOrDigit() }) score += 0.2f

    return minOf(score, 1f)
}

// ═══════════════════════════════════════════════════════════════════════════════
// AI CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun AIContent(
    settings: AISettings,
    onSettingChanged: (String, Any) -> Unit,
    onResetAILearning: () -> Unit,
    capabilities: DeviceProfile
) {
    var showResetDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // AI Status Overview
        item {
            SettingsSectionTitle("AI ENGINE STATUS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        brush = if (settings.aiEnabled)
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    AppColors.CyanPrimary.copy(alpha = 0.3f),
                                                    AppColors.BluePrimary.copy(alpha = 0.3f)
                                                )
                                            )
                                        else Brush.linearGradient(
                                            colors = listOf(Color(0xFF333333), Color(0xFF333333))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Psychology,
                                    contentDescription = null,
                                    tint = if (settings.aiEnabled) AppColors.CyanPrimary
                                    else AppColors.TextMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            Column {
                                Text(
                                    text = "Adaptive Intelligence",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (settings.aiEnabled) "Active • ${settings.learningMode.label}"
                                    else "Disabled",
                                    fontSize = 12.sp,
                                    color = if (settings.aiEnabled) AppColors.MeshActive
                                    else AppColors.TextMuted
                                )
                            }
                        }

                        Switch(
                            checked = settings.aiEnabled,
                            onCheckedChange = { onSettingChanged("aiEnabled", it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AppColors.CyanPrimary,
                                uncheckedThumbColor = AppColors.TextMuted,
                                uncheckedTrackColor = AppColors.CardBorder
                            )
                        )
                    }
                }
            }
        }

        // Learning Mode Selection
        item {
            SettingsSectionTitle("LEARNING MODE")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AILearningMode.values().forEach { mode ->
                        LearningModeOption(
                            mode = mode,
                            isSelected = settings.learningMode == mode,
                            enabled = settings.aiEnabled,
                            onClick = { onSettingChanged("learningMode", mode) }
                        )
                    }
                }
            }
        }

        // Advanced AI Parameters
        item {
            SettingsSectionTitle("BEHAVIOR PARAMETERS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    // Aggressiveness
                    AISliderSetting(
                        label = "Aggressiveness",
                        description = "How quickly AI adapts to changes",
                        value = settings.aggressiveness,
                        lowLabel = "Slow",
                        highLabel = "Fast",
                        enabled = settings.aiEnabled,
                        onValueChange = { onSettingChanged("aggressiveness", it) }
                    )

                    SettingsDivider()

                    // Stability Bias
                    AISliderSetting(
                        label = "Stability Bias",
                        description = "Preference for stable connections",
                        value = settings.stabilityBias,
                        lowLabel = "Dynamic",
                        highLabel = "Stable",
                        enabled = settings.aiEnabled,
                        onValueChange = { onSettingChanged("stabilityBias", it) }
                    )

                    SettingsDivider()

                    // Power Saving Bias
                    AISliderSetting(
                        label = "Power Saving Bias",
                        description = "Balance between performance and battery",
                        value = settings.powerSavingBias,
                        lowLabel = "Performance",
                        highLabel = "Battery",
                        enabled = settings.aiEnabled,
                        onValueChange = { onSettingChanged("powerSavingBias", it) }
                    )
                }
            }
        }

        // AI Features Toggles
        item {
            SettingsSectionTitle("AI FEATURES")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Anomaly Detection",
                        description = "Detect unusual network behavior patterns",
                        icon = Icons.Outlined.Report,
                        checked = settings.anomalyDetectionEnabled,
                        onCheckedChange = { onSettingChanged("anomalyDetectionEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Trust Learning",
                        description = "Learn and track node reliability over time",
                        icon = Icons.Outlined.VerifiedUser,
                        checked = settings.trustLearningEnabled,
                        onCheckedChange = { onSettingChanged("trustLearningEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Adaptive Routing",
                        description = "AI-optimized route selection",
                        icon = Icons.Outlined.Route,
                        checked = settings.adaptiveRoutingEnabled,
                        onCheckedChange = { onSettingChanged("adaptiveRoutingEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Low-End Mode",
                        description = "Reduce AI processing for older devices",
                        icon = Icons.Outlined.Memory,
                        checked = settings.lowEndModeEnabled,
                        onCheckedChange = { onSettingChanged("lowEndModeEnabled", it) }
                    )
                }
            }
        }

        // Reset AI Learning
        item {
            SettingsSectionTitle("RESET")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.ThreatHigh.copy(alpha = 0.3f)
            ) {
                ActionButton(
                    label = "Reset AI Learning Data",
                    description = "Clear Q-tables and node profiles. AI will relearn from scratch.",
                    icon = Icons.Outlined.RestartAlt,
                    color = AppColors.ThreatHigh,
                    onClick = { showResetDialog = true }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }

    // Reset Confirmation Dialog
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "RESET AI LEARNING",
                    color = AppColors.ThreatHigh,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will clear all learned data including transport preferences, node trust scores, and routing optimizations. The AI will need to relearn everything.",
                    color = AppColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetAILearning()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.ThreatHigh
                    )
                ) {
                    Text("RESET", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("CANCEL", color = AppColors.TextMuted)
                }
            }
        )
    }
}

@Composable
private fun LearningModeOption(
    mode: AILearningMode,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (isSelected)
        AppColors.CyanPrimary.copy(alpha = 0.15f) else Color.Transparent
    val borderColor = if (isSelected)
        AppColors.CyanPrimary else AppColors.CardBorder.copy(alpha = 0.3f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(16.dp)
            .alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mode.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected) AppColors.CyanPrimary else Color.White
            )
            Text(
                text = mode.description,
                fontSize = 12.sp,
                color = AppColors.TextMuted
            )
        }

        RadioButton(
            selected = isSelected,
            onClick = { onClick() },
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = AppColors.CyanPrimary,
                unselectedColor = AppColors.TextMuted
            )
        )
    }
}

@Composable
private fun AISliderSetting(
    label: String,
    description: String,
    value: Float,
    lowLabel: String,
    highLabel: String,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = AppColors.TextMuted
                )
            }
            Text(
                text = "${(value * 100).toInt()}%",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CyanPrimary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = AppColors.CyanPrimary,
                activeTrackColor = AppColors.CyanPrimary,
                inactiveTrackColor = AppColors.CardBorder
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = lowLabel,
                fontSize = 10.sp,
                color = AppColors.TextMuted
            )
            Text(
                text = highLabel,
                fontSize = 10.sp,
                color = AppColors.TextMuted
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// TRANSPORT CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun TransportContent(
    settings: TransportSettings,
    statuses: List<TransportStatus>,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Transport Overview
        item {
            SettingsSectionTitle("TRANSPORT LAYERS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Auto Transport Selection",
                        description = "Let AI choose optimal transport automatically",
                        icon = Icons.Outlined.AutoMode,
                        checked = settings.autoTransportSelection,
                        onCheckedChange = { onSettingChanged("autoTransportSelection", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Multi-Transport Mode",
                        description = "Use multiple transports simultaneously",
                        icon = Icons.Outlined.Layers,
                        checked = settings.multiTransportEnabled,
                        onCheckedChange = { onSettingChanged("multiTransportEnabled", it) }
                    )
                }
            }
        }

        // Individual Transports
        item {
            SettingsSectionTitle("INDIVIDUAL TRANSPORTS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    TransportToggleItem(
                        name = "WiFi Direct",
                        description = "High-bandwidth P2P connections",
                        icon = Icons.Outlined.Wifi,
                        enabled = settings.wifiDirectEnabled,
                        priority = settings.wifiDirectPriority,
                        status = statuses.find { it.type == "WIFI_DIRECT" },
                        onEnabledChange = { onSettingChanged("wifiDirectEnabled", it) },
                        onPriorityChange = { onSettingChanged("wifiDirectPriority", it) }
                    )

                    SettingsDivider()

                    TransportToggleItem(
                        name = "Bluetooth Classic",
                        description = "Standard Bluetooth connections",
                        icon = Icons.Outlined.Bluetooth,
                        enabled = settings.bluetoothClassicEnabled,
                        priority = settings.bluetoothClassicPriority,
                        status = statuses.find { it.type == "BLUETOOTH" },
                        onEnabledChange = { onSettingChanged("bluetoothClassicEnabled", it) },
                        onPriorityChange = { onSettingChanged("bluetoothClassicPriority", it) }
                    )

                    SettingsDivider()

                    TransportToggleItem(
                        name = "Bluetooth LE",
                        description = "Low-energy discovery and small data",
                        icon = Icons.Outlined.BluetoothSearching,
                        enabled = settings.bluetoothLEEnabled,
                        priority = settings.bluetoothLEPriority,
                        status = statuses.find { it.type == "BLE" },
                        onEnabledChange = { onSettingChanged("bluetoothLEEnabled", it) },
                        onPriorityChange = { onSettingChanged("bluetoothLEPriority", it) }
                    )

                    SettingsDivider()

                    TransportToggleItem(
                        name = "WiFi Aware",
                        description = "Android WiFi Aware (NAN)",
                        icon = Icons.Outlined.WifiFind,
                        enabled = settings.wifiAwareEnabled,
                        priority = settings.wifiAwarePriority,
                        status = statuses.find { it.type == "WIFI_AWARE" },
                        onEnabledChange = { onSettingChanged("wifiAwareEnabled", it) },
                        onPriorityChange = { onSettingChanged("wifiAwarePriority", it) },
                        requiresAndroidVersion = "8.0+"
                    )

                    SettingsDivider()

                    TransportToggleItem(
                        name = "Nearby Connections",
                        description = "Google Play Services mesh",
                        icon = Icons.Outlined.NearMe,
                        enabled = settings.nearbyConnectionsEnabled,
                        priority = settings.nearbyConnectionsPriority,
                        status = statuses.find { it.type == "NEARBY" },
                        onEnabledChange = { onSettingChanged("nearbyConnectionsEnabled", it) },
                        onPriorityChange = { onSettingChanged("nearbyConnectionsPriority", it) }
                    )

                    SettingsDivider()

                    TransportToggleItem(
                        name = "WiFi Hotspot",
                        description = "Act as network gateway",
                        icon = Icons.Outlined.WifiTethering,
                        enabled = settings.hotspotEnabled,
                        priority = settings.hotspotPriority,
                        status = statuses.find { it.type == "HOTSPOT" },
                        onEnabledChange = { onSettingChanged("hotspotEnabled", it) },
                        onPriorityChange = { onSettingChanged("hotspotPriority", it) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun TransportToggleItem(
    name: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    priority: Int,
    status: TransportStatus?,
    onEnabledChange: (Boolean) -> Unit,
    onPriorityChange: (Int) -> Unit,
    requiresAndroidVersion: String? = null
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) AppColors.CyanPrimary else AppColors.TextMuted,
                    modifier = Modifier.size(24.dp)
                )

                Column {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) Color.White else AppColors.TextMuted
                        )

                        // Priority badge
                        if (enabled) {
                            Text(
                                text = "P$priority",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppColors.CyanPrimary,
                                modifier = Modifier
                                    .background(
                                        AppColors.CyanPrimary.copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = description,
                        fontSize = 12.sp,
                        color = AppColors.TextMuted
                    )

                    requiresAndroidVersion?.let {
                        Text(
                            text = "Requires Android $it",
                            fontSize = 10.sp,
                            color = AppColors.WarningYellow
                        )
                    }

                    // Status info if available
                    status?.let { s ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusChip(
                                label = s.healthState,
                                color = when (s.healthState) {
                                    "HEALTHY" -> AppColors.MeshActive
                                    "DEGRADED" -> AppColors.WarningYellow
                                    else -> AppColors.ThreatHigh
                                }
                            )
                            StatusChip(
                                label = "${s.connectionCount} conn",
                                color = AppColors.TextMuted
                            )
                            StatusChip(
                                label = "${s.lastLatencyMs}ms",
                                color = AppColors.TextMuted
                            )
                        }
                    }
                }
            }

            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = AppColors.CyanPrimary,
                    uncheckedThumbColor = AppColors.TextMuted,
                    uncheckedTrackColor = AppColors.CardBorder
                )
            )
        }
    }
}

@Composable
private fun StatusChip(label: String, color: Color) {
    Text(
        text = label,
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

// ═══════════════════════════════════════════════════════════════════════════════
// ROUTING CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun RoutingContent(
    settings: RoutingSettings,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Protocol Selection
        item {
            SettingsSectionTitle("ROUTING PROTOCOL")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PRIMARY PROTOCOL",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextMuted,
                        letterSpacing = 1.sp
                    )

                    RoutingProtocol.values().forEach { protocol ->
                        RoutingProtocolOption(
                            protocol = protocol,
                            isSelected = settings.primaryProtocol == protocol,
                            onClick = { onSettingChanged("primaryProtocol", protocol) }
                        )
                    }
                }
            }
        }

        // Routing Parameters
        item {
            SettingsSectionTitle("ROUTING PARAMETERS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    SliderSetting(
                        label = "Maximum Hop Count",
                        description = "Maximum nodes a message can traverse",
                        icon = Icons.Outlined.Timeline,
                        value = settings.maxHopCount.toFloat(),
                        valueRange = 2f..16f,
                        steps = 13,
                        valueLabel = "${settings.maxHopCount} hops",
                        onValueChange = { onSettingChanged("maxHopCount", it.toInt()) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Route Timeout",
                        description = "Time before routes expire",
                        icon = Icons.Outlined.Timer,
                        value = settings.routeTimeoutSeconds.toFloat(),
                        valueRange = 60f..600f,
                        steps = 8,
                        valueLabel = "${settings.routeTimeoutSeconds}s",
                        onValueChange = { onSettingChanged("routeTimeoutSeconds", it.toInt()) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Route Cache Size",
                        description = "Number of routes to cache",
                        icon = Icons.Outlined.Cached,
                        value = settings.routeCacheSize.toFloat(),
                        valueRange = 20f..500f,
                        steps = 23,
                        valueLabel = "${settings.routeCacheSize} routes",
                        onValueChange = { onSettingChanged("routeCacheSize", it.toInt()) }
                    )
                }
            }
        }

        // Advanced Routing
        item {
            SettingsSectionTitle("ADVANCED ROUTING")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Route Caching",
                        description = "Cache discovered routes for faster delivery",
                        icon = Icons.Outlined.Cached,
                        checked = settings.routeCacheEnabled,
                        onCheckedChange = { onSettingChanged("routeCacheEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Proactive Discovery",
                        description = "Discover routes before they're needed",
                        icon = Icons.Outlined.Explore,
                        checked = settings.proactiveDiscovery,
                        onCheckedChange = { onSettingChanged("proactiveDiscovery", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Multi-Path Routing",
                        description = "Use multiple routes for redundancy",
                        icon = Icons.Outlined.CallSplit,
                        checked = settings.multiPathEnabled,
                        onCheckedChange = { onSettingChanged("multiPathEnabled", it) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun RoutingProtocolOption(
    protocol: RoutingProtocol,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (isSelected)
        AppColors.CyanPrimary.copy(alpha = 0.15f) else Color.Transparent
    val borderColor = if (isSelected)
        AppColors.CyanPrimary else AppColors.CardBorder.copy(alpha = 0.3f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = protocol.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected) AppColors.CyanPrimary else Color.White
            )
            Text(
                text = protocol.description,
                fontSize = 12.sp,
                color = AppColors.TextMuted
            )
        }

        RadioButton(
            selected = isSelected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = AppColors.CyanPrimary,
                unselectedColor = AppColors.TextMuted
            )
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// POWER CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun PowerContent(
    settings: PowerSettings,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Battery Status
        item {
            SettingsSectionTitle("BATTERY STATUS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    BatteryStatItem(
                        icon = if (settings.isCharging) Icons.Outlined.BatteryChargingFull
                        else Icons.Outlined.Battery5Bar,
                        value = "${settings.currentBatteryLevel}%",
                        label = if (settings.isCharging) "CHARGING" else "BATTERY",
                        color = when {
                            settings.currentBatteryLevel > 50 -> AppColors.MeshActive
                            settings.currentBatteryLevel > 20 -> AppColors.WarningYellow
                            else -> AppColors.ThreatHigh
                        }
                    )

                    BatteryStatItem(
                        icon = Icons.Outlined.Speed,
                        value = settings.powerMode.label,
                        label = "MODE",
                        color = settings.powerMode.color
                    )

                    BatteryStatItem(
                        icon = Icons.Outlined.Schedule,
                        value = "${settings.scanIntervalSeconds}s",
                        label = "SCAN INT",
                        color = AppColors.CyanPrimary
                    )
                }
            }
        }

        // Power Mode Selection
        item {
            SettingsSectionTitle("POWER MODE")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Automatic Mode",
                        description = "Adjust power mode based on battery level",
                        icon = Icons.Outlined.AutoMode,
                        checked = settings.autoModeEnabled,
                        onCheckedChange = { onSettingChanged("autoModeEnabled", it) }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Mode buttons
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PowerModeType.values()) { mode ->
                            PowerModeButton(
                                mode = mode,
                                isSelected = settings.powerMode == mode,
                                enabled = !settings.autoModeEnabled,
                                onClick = { onSettingChanged("powerMode", mode) }
                            )
                        }
                    }
                }
            }
        }

        // Power Parameters
        item {
            SettingsSectionTitle("POWER PARAMETERS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    SliderSetting(
                        label = "Telemetry Frequency",
                        description = "How often to collect network statistics",
                        icon = Icons.Outlined.Analytics,
                        value = settings.telemetryFrequency,
                        valueRange = 0.1f..2f,
                        steps = 18,
                        valueLabel = "${(settings.telemetryFrequency * 100).toInt()}%",
                        onValueChange = { onSettingChanged("telemetryFrequency", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Background Throttle",
                        description = "Reduce background task frequency",
                        icon = Icons.Outlined.Speed,
                        value = settings.backgroundThrottle,
                        valueRange = 0f..1f,
                        steps = 9,
                        valueLabel = "${(settings.backgroundThrottle * 100).toInt()}%",
                        onValueChange = { onSettingChanged("backgroundThrottle", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Scan Interval",
                        description = "Time between peer discovery scans",
                        icon = Icons.Outlined.Search,
                        value = settings.scanIntervalSeconds.toFloat(),
                        valueRange = 10f..120f,
                        steps = 10,
                        valueLabel = "${settings.scanIntervalSeconds}s",
                        onValueChange = { onSettingChanged("scanIntervalSeconds", it.toInt()) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun BatteryStatItem(
    icon: ImageVector,
    value: String,
    label: String,
    color: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = AppColors.TextMuted,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun PowerModeButton(
    mode: PowerModeType,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (isSelected)
        mode.color.copy(alpha = 0.2f) else AppColors.CardBackground
    val borderColor = if (isSelected) mode.color else AppColors.CardBorder

    Column(
        modifier = Modifier
            .width(90.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.5f)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(mode.color.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (mode) {
                    PowerModeType.HIGH_PERFORMANCE -> Icons.Outlined.RocketLaunch
                    PowerModeType.BALANCED -> Icons.Outlined.Balance
                    PowerModeType.POWER_SAVER -> Icons.Outlined.Battery5Bar
                    PowerModeType.ULTRA_SAVER -> Icons.Outlined.BatterySaver
                },
                contentDescription = null,
                tint = mode.color,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = mode.label.uppercase(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) mode.color else AppColors.TextMuted,
            textAlign = TextAlign.Center,
            letterSpacing = 0.5.sp
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// NOTIFICATIONS CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NotificationsContent(
    settings: NotificationSettings,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // PLACEHOLDER WARNING
        item {
            PlaceholderWarning(
                message = "Full notification system requires Android NotificationManager integration and backend push notification service (FCM/OneSignal)"
            )
        }

        // General Notifications
        item {
            SettingsSectionTitle("GENERAL")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Push Notifications",
                        description = "Receive notifications when app is in background",
                        icon = Icons.Outlined.Notifications,
                        checked = settings.pushEnabled,
                        onCheckedChange = { onSettingChanged("pushEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Sound",
                        description = "Play sound for notifications",
                        icon = Icons.Outlined.VolumeUp,
                        checked = settings.soundEnabled,
                        onCheckedChange = { onSettingChanged("soundEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Vibration",
                        description = "Vibrate for notifications",
                        icon = Icons.Outlined.Vibration,
                        checked = settings.vibrationEnabled,
                        onCheckedChange = { onSettingChanged("vibrationEnabled", it) }
                    )
                }
            }
        }

        // Notification Types
        item {
            SettingsSectionTitle("NOTIFICATION TYPES")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Messages",
                        description = "New message notifications",
                        icon = Icons.Outlined.Message,
                        checked = settings.messageNotifications,
                        onCheckedChange = { onSettingChanged("messageNotifications", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Friend Requests",
                        description = "Incoming friend request notifications",
                        icon = Icons.Outlined.PersonAdd,
                        checked = settings.friendRequestNotifications,
                        onCheckedChange = { onSettingChanged("friendRequestNotifications", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Network Alerts",
                        description = "Connection and network status alerts",
                        icon = Icons.Outlined.Router,
                        checked = settings.networkAlertNotifications,
                        onCheckedChange = { onSettingChanged("networkAlertNotifications", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Combat Mode Alerts",
                        description = "High-priority security notifications",
                        icon = Icons.Outlined.Shield,
                        checked = settings.combatModeNotifications,
                        onCheckedChange = { onSettingChanged("combatModeNotifications", it) }
                    )
                }
            }
        }

        // Quiet Hours
        item {
            SettingsSectionTitle("QUIET HOURS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Enable Quiet Hours",
                        description = "Silence notifications during specified hours",
                        icon = Icons.Outlined.DoNotDisturb,
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { onSettingChanged("quietHoursEnabled", it) }
                    )

                    if (settings.quietHoursEnabled) {
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TimeSelector(
                                label = "START",
                                hour = settings.quietHoursStart,
                                onHourChange = { onSettingChanged("quietHoursStart", it) }
                            )

                            Icon(
                                imageVector = Icons.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = AppColors.TextMuted
                            )

                            TimeSelector(
                                label = "END",
                                hour = settings.quietHoursEnd,
                                onHourChange = { onSettingChanged("quietHoursEnd", it) }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun TimeSelector(
    label: String,
    hour: Int,
    onHourChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = AppColors.TextMuted,
            letterSpacing = 1.sp
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { onHourChange((hour - 1 + 24) % 24) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "Decrease",
                    tint = AppColors.CyanPrimary
                )
            }

            Text(
                text = String.format("%02d:00", hour),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CyanPrimary
            )

            IconButton(
                onClick = { onHourChange((hour + 1) % 24) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Increase",
                    tint = AppColors.CyanPrimary
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun DataContent(
    settings: DataSettings,
    onSettingChanged: (String, Any) -> Unit,
    onClearCache: (String) -> Unit,
    onExportData: () -> Unit,
    onImportData: () -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Storage Overview
        item {
            SettingsSectionTitle("STORAGE OVERVIEW")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    val totalUsed = settings.messageCacheSize + settings.mediaCacheSize +
                            settings.routeCacheSize
                    val maxBytes = settings.maxCacheSizeMB * 1024L * 1024L
                    val usagePercent = if (maxBytes > 0)
                        (totalUsed.toFloat() / maxBytes).coerceIn(0f, 1f) else 0f

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Cache Usage",
                            fontSize = 14.sp,
                            color = Color.White
                        )
                        Text(
                            text = "${formatBytes(totalUsed)} / ${settings.maxCacheSizeMB} MB",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                usagePercent > 0.9f -> AppColors.ThreatHigh
                                usagePercent > 0.7f -> AppColors.WarningYellow
                                else -> AppColors.MeshActive
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LinearProgressIndicator(
                        progress = { usagePercent },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = when {
                            usagePercent > 0.9f -> AppColors.ThreatHigh
                            usagePercent > 0.7f -> AppColors.WarningYellow
                            else -> AppColors.CyanPrimary
                        },
                        trackColor = AppColors.CardBorder
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Breakdown
                    StorageBreakdownItem("Messages", settings.messageCacheSize, totalUsed)
                    StorageBreakdownItem("Media", settings.mediaCacheSize, totalUsed)
                    StorageBreakdownItem("Routes", settings.routeCacheSize, totalUsed)
                    StorageBreakdownItem("Database", settings.databaseSizeBytes, totalUsed)
                }
            }
        }

        // Cache Settings
        item {
            SettingsSectionTitle("CACHE SETTINGS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    SliderSetting(
                        label = "Maximum Cache Size",
                        description = "Total storage limit for cached data",
                        icon = Icons.Outlined.Storage,
                        value = settings.maxCacheSizeMB.toFloat(),
                        valueRange = 64f..2048f,
                        steps = 14,
                        valueLabel = "${settings.maxCacheSizeMB} MB",
                        onValueChange = { onSettingChanged("maxCacheSizeMB", it.toInt()) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Auto-Clean Cache",
                        description = "Automatically remove old data when near limit",
                        icon = Icons.Outlined.AutoDelete,
                        checked = settings.autoCleanEnabled,
                        onCheckedChange = { onSettingChanged("autoCleanEnabled", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Retain Messages",
                        description = "Keep messages for this many days",
                        icon = Icons.Outlined.CalendarMonth,
                        value = settings.retainDays.toFloat(),
                        valueRange = 7f..365f,
                        steps = 10,
                        valueLabel = "${settings.retainDays} days",
                        onValueChange = { onSettingChanged("retainDays", it.toInt()) }
                    )
                }
            }
        }

        // Clear Cache Options
        item {
            SettingsSectionTitle("CLEAR DATA")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.WarningYellow.copy(alpha = 0.3f)
            ) {
                Column {
                    ActionButton(
                        label = "Clear Message Cache",
                        description = "Remove cached messages (${formatBytes(settings.messageCacheSize)})",
                        icon = Icons.Outlined.Message,
                        color = AppColors.WarningYellow,
                        onClick = { onClearCache("messages") }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Clear Media Cache",
                        description = "Remove cached images and files (${formatBytes(settings.mediaCacheSize)})",
                        icon = Icons.Outlined.Image,
                        color = AppColors.WarningYellow,
                        onClick = { onClearCache("media") }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Clear Route Cache",
                        description = "Remove cached routes (${formatBytes(settings.routeCacheSize)})",
                        icon = Icons.Outlined.Route,
                        color = AppColors.WarningYellow,
                        onClick = { onClearCache("routes") }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Clear All Cache",
                        description = "Remove all cached data",
                        icon = Icons.Outlined.DeleteSweep,
                        color = AppColors.ThreatHigh,
                        onClick = { onClearCache("all") }
                    )
                }
            }
        }

        // Export/Import
        item {
            SettingsSectionTitle("DATA MANAGEMENT")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ActionButton(
                        label = "Export Data",
                        description = "Create encrypted backup of all data",
                        icon = Icons.Outlined.Download,
                        color = AppColors.CyanPrimary,
                        onClick = onExportData
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Import Data",
                        description = "Restore data from backup",
                        icon = Icons.Outlined.Upload,
                        color = AppColors.CyanPrimary,
                        onClick = onImportData
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun StorageBreakdownItem(
    label: String,
    bytes: Long,
    total: Long
) {
    val percentage = if (total > 0) (bytes.toFloat() / total * 100) else 0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = AppColors.TextMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = formatBytes(bytes),
                fontSize = 12.sp,
                color = AppColors.TextSecondary
            )
            Text(
                text = "(${percentage.toInt()}%)",
                fontSize = 10.sp,
                color = AppColors.TextMuted
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// ENHANCED ACCOUNT CONTENT
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EnhancedAccountContent(
    settings: AccountSettings,
    profileSettings: ProfileSettings,
    onSettingChanged: (String, Any) -> Unit,
    onLogout: () -> Unit,
    onExportAccount: () -> Unit,
    onDeleteAccount: () -> Unit,
    capabilities: DeviceProfile
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Session Info
        item {
            SettingsSectionTitle("SESSION INFORMATION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatRow("Username", settings.username.takeIf { it.isNotEmpty() } ?: profileSettings.username)
                    StatRow("Email", settings.email.takeIf { it.isNotEmpty() } ?: profileSettings.email)
                    StatRow("Node ID", settings.nodeId.take(16) + "...")
                    StatRow(
                        "Last Active",
                        formatDate(settings.lastActive.coerceAtLeast(profileSettings.lastActive))
                    )
                }
            }
        }

        // Privacy Settings
        item {
            SettingsSectionTitle("PRIVACY SETTINGS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    DropdownSetting(
                        label = "Profile Visibility",
                        description = "Who can see your profile",
                        icon = Icons.Outlined.Visibility,
                        options = ProfileVisibility.values().map { it.name },
                        selectedValue = settings.profileVisibility.name,
                        onValueChange = { onSettingChanged("profileVisibility", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Allow Friend Requests",
                        description = "Let others send you friend requests",
                        icon = Icons.Outlined.PersonAdd,
                        checked = settings.allowFriendRequests,
                        onCheckedChange = { onSettingChanged("allowFriendRequests", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Show Online Status",
                        description = "Display your online status to others",
                        icon = Icons.Outlined.Circle,
                        checked = settings.showOnlineStatus,
                        onCheckedChange = { onSettingChanged("showOnlineStatus", it) }
                    )
                }
            }
        }

        // Account Actions
        item {
            SettingsSectionTitle("ACCOUNT ACTIONS")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.ThreatHigh.copy(alpha = 0.3f)
            ) {
                Column {
                    ActionButton(
                        label = "Export Account",
                        description = "Download encrypted backup",
                        icon = Icons.Outlined.Download,
                        color = AppColors.CyanPrimary,
                        onClick = onExportAccount
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Revoke All Sessions",
                        description = "Sign out of all devices",
                        icon = Icons.Outlined.Key,
                        color = AppColors.WarningYellow,
                        onClick = { onSettingChanged("revokeAllSessions", true) }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Logout",
                        description = "End current session",
                        icon = Icons.Outlined.Logout,
                        color = AppColors.WarningYellow,
                        onClick = onLogout
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Delete Account",
                        description = "Permanently delete your account and all data",
                        icon = Icons.Outlined.DeleteForever,
                        color = AppColors.ThreatHigh,
                        onClick = { showDeleteDialog = true }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }

    // Delete Confirmation
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "⚠️ DELETE ACCOUNT",
                    color = AppColors.ThreatHigh,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "This action is PERMANENT and cannot be undone. All your data, messages, and connections will be lost.",
                        color = AppColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    PlaceholderWarning(
                        message = "Account deletion requires: DELETE /api/users/me endpoint"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAccount()
                        showDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.ThreatHigh
                    )
                ) {
                    Text("DELETE PERMANENTLY", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("CANCEL", color = AppColors.TextMuted)
                }
            }
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// SHARED COMPONENTS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun EnhancedSettingsCard(
    capabilities: DeviceProfile,
    borderColor: Color = AppColors.CardBorder.copy(alpha = 0.3f),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.CardBackground.copy(alpha = 0.8f)
        ),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
private fun EnhancedSettingsBackground(capabilities: DeviceProfile) {
    if (capabilities.performanceTier != PerformanceTier.LOW) {
        val infiniteTransition = rememberInfiniteTransition(label = "bg")

        val rotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(60000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rotation"
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .rotate(rotation)
                .alpha(0.08f)
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(AppColors.CyanPrimary, Color.Transparent),
                    center = Offset(size.width * 0.2f, size.height * 0.2f),
                    radius = size.width * 0.6f
                )
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(AppColors.BluePrimary, Color.Transparent),
                    center = Offset(size.width * 0.8f, size.height * 0.7f),
                    radius = size.width * 0.5f
                )
            )
        }
    }
}

// Helper function for date formatting
private fun formatDate(timestamp: Long): String {
    if (timestamp == 0L) return "Unknown"
    return SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
}

// ═══════════════════════════════════════════════════════════════════════════════
// SHARED SETTING COMPONENTS
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = AppColors.CyanPrimary,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(bottom = 8.dp, top = 4.dp)
    )
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        color = AppColors.CardBorder.copy(alpha = 0.3f),
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

@Composable
fun ToggleSetting(
    label: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) AppColors.CyanPrimary else AppColors.TextMuted,
                modifier = Modifier.size(24.dp)
            )

            Column {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = AppColors.TextMuted,
                    lineHeight = 16.sp
                )
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = { if (enabled) onCheckedChange(it) },
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AppColors.CyanPrimary,
                uncheckedThumbColor = AppColors.TextMuted,
                uncheckedTrackColor = AppColors.CardBorder
            )
        )
    }
}

@Composable
fun SliderSetting(
    label: String,
    description: String,
    icon: ImageVector,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    enabled: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(24.dp)
                )

                Column {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = description,
                        fontSize = 12.sp,
                        color = AppColors.TextMuted,
                        lineHeight = 16.sp
                    )
                }
            }

            Text(
                text = valueLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.CyanPrimary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Slider(
            value = value,
            onValueChange = { if (enabled) onValueChange(it) },
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = AppColors.CyanPrimary,
                activeTrackColor = AppColors.CyanPrimary,
                inactiveTrackColor = AppColors.CardBorder
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownSetting(
    label: String,
    description: String,
    icon: ImageVector,
    options: List<String>,
    selectedValue: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AppColors.CyanPrimary,
                modifier = Modifier.size(24.dp)
            )

            Column {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = AppColors.TextMuted,
                    lineHeight = 16.sp
                )
            }
        }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { if (enabled) expanded = it }
        ) {
            OutlinedTextField(
                value = selectedValue.replace("_", " "),
                onValueChange = {},
                readOnly = true,
                modifier = Modifier
                    .width(140.dp)
                    .menuAnchor(),
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 12.sp,
                    color = AppColors.CyanPrimary
                ),
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AppColors.CyanPrimary,
                    unfocusedBorderColor = AppColors.CardBorder,
                    focusedContainerColor = AppColors.CardBackground,
                    unfocusedContainerColor = AppColors.CardBackground
                ),
                shape = RoundedCornerShape(8.dp),
                singleLine = true
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(AppColors.CardBackground)
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.replace("_", " "),
                                color = if (option == selectedValue) AppColors.CyanPrimary else Color.White,
                                fontSize = 12.sp
                            )
                        },
                        onClick = {
                            onValueChange(option)
                            expanded = false
                        },
                        modifier = Modifier.background(
                            if (option == selectedValue) AppColors.CyanPrimary.copy(alpha = 0.1f)
                            else Color.Transparent
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun ActionButton(
    label: String,
    description: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(color.copy(alpha = 0.15f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = color
                )
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = AppColors.TextMuted,
                    lineHeight = 16.sp
                )
            }
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = color.copy(alpha = 0.6f)
        )
    }
}

@Composable
fun StatRow(
    label: String,
    value: String,
    valueColor: Color = AppColors.TextSecondary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextMuted,
            letterSpacing = 1.sp
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun SettingsCard(
    capabilities: DeviceProfile,
    borderColor: Color = AppColors.CardBorder.copy(alpha = 0.3f),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.CardBackground.copy(alpha = 0.8f)
        ),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.CardBackground
        ),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextMuted,
                letterSpacing = 1.sp
            )
            Text(
                text = value,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}


// ═══════════════════════════════════════════════════════════════════════════════
// EXISTING CONTENT SECTIONS (Network, Security, System, Diagnostics, Advanced, Console)
// ═══════════════════════════════════════════════════════════════════════════════

@Composable
fun NetworkSettingsContent(
    settings: NetworkSettings,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("MESH NETWORK PROTOCOLS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Enable Mesh Networking",
                        description = "Master switch for all mesh functionality",
                        icon = Icons.Outlined.Hub,
                        checked = settings.meshEnabled,
                        onCheckedChange = { onSettingChanged("meshEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "WiFi Direct Protocol",
                        description = "High-bandwidth peer-to-peer connections",
                        icon = Icons.Outlined.Wifi,
                        checked = settings.wifiDirectEnabled,
                        onCheckedChange = { onSettingChanged("wifiDirectEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Bluetooth LE Protocol",
                        description = "Low-energy connections for discovery and fallback",
                        icon = Icons.Outlined.Bluetooth,
                        checked = settings.bluetoothLEEnabled,
                        onCheckedChange = { onSettingChanged("bluetoothLEEnabled", it) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("CONNECTION PARAMETERS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    SliderSetting(
                        label = "Maximum Connections",
                        description = "Concurrent peer connections limit",
                        icon = Icons.Outlined.Cable,
                        value = settings.maxConnections.toFloat(),
                        valueRange = 1f..16f,
                        steps = 14,
                        valueLabel = "${settings.maxConnections} peers",
                        onValueChange = { onSettingChanged("maxConnections", it.toInt()) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Auto-Reconnect",
                        description = "Automatically restore dropped connections",
                        icon = Icons.Outlined.Sync,
                        checked = settings.autoReconnect,
                        onCheckedChange = { onSettingChanged("autoReconnect", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Scan Interval",
                        description = "How often to scan for new peers",
                        icon = Icons.Outlined.Search,
                        value = settings.scanInterval.toFloat(),
                        valueRange = 5f..60f,
                        steps = 10,
                        valueLabel = "${settings.scanInterval} sec",
                        onValueChange = { onSettingChanged("scanInterval", it.toInt()) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("DATA & ENCRYPTION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    DropdownSetting(
                        label = "Transmit Power",
                        description = "Adjust signal strength (impacts range & battery)",
                        icon = Icons.Outlined.SignalCellularAlt,
                        options = TransmitPower.values().map { it.name },
                        selectedValue = settings.transmitPower.name,
                        onValueChange = { onSettingChanged("transmitPower", it) }
                    )

                    SettingsDivider()

                    DropdownSetting(
                        label = "Encryption Mode",
                        description = "Cryptographic standard for packet security",
                        icon = Icons.Outlined.Lock,
                        options = EncryptionStrength.values().map { it.name },
                        selectedValue = settings.encryptionMode.name,
                        onValueChange = { onSettingChanged("encryptionMode", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Packet Compression",
                        description = "Use compression to reduce data usage",
                        icon = Icons.Outlined.Compress,
                        checked = settings.packetCompression,
                        onCheckedChange = { onSettingChanged("packetCompression", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Enable QoS",
                        description = "Prioritize messages over background data",
                        icon = Icons.Outlined.PriorityHigh,
                        checked = settings.qosEnabled,
                        onCheckedChange = { onSettingChanged("qosEnabled", it) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
fun SecuritySettingsContent(
    settings: SecuritySettings,
    onSettingChanged: (String, Any) -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("LOCAL AUTHENTICATION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Biometric Lock",
                        description = "Require fingerprint or face scan to open app",
                        icon = Icons.Outlined.Fingerprint,
                        checked = settings.biometricEnabled,
                        onCheckedChange = { onSettingChanged("biometricEnabled", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Auto-Lock Timeout",
                        description = "Time of inactivity before app re-locks",
                        icon = Icons.Outlined.Timer,
                        value = settings.autoLockTimeout.toFloat(),
                        valueRange = 1f..60f,
                        steps = 11,
                        valueLabel = "${settings.autoLockTimeout} min",
                        onValueChange = { onSettingChanged("autoLockTimeout", it.toInt()) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("DATA ENCRYPTION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "End-to-End Encryption",
                        description = "Messages are only readable by sender and recipient",
                        icon = Icons.Outlined.EnhancedEncryption,
                        checked = settings.endToEndEncryption,
                        onCheckedChange = { onSettingChanged("endToEndEncryption", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Key Rotation Interval",
                        description = "Automatically generate new session keys",
                        icon = Icons.Outlined.Refresh,
                        value = settings.keyRotationInterval.toFloat(),
                        valueRange = 1f..48f,
                        steps = 10,
                        valueLabel = "${settings.keyRotationInterval} hours",
                        onValueChange = { onSettingChanged("keyRotationInterval", it.toInt()) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Perfect Forward Secrecy",
                        description = "Generate unique keys for each session",
                        icon = Icons.Outlined.Shield,
                        checked = settings.perfectForwardSecrecy,
                        onCheckedChange = { onSettingChanged("perfectForwardSecrecy", it) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("MESH SECURITY")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Signature Verification",
                        description = "Verify cryptographic signature on all messages",
                        icon = Icons.Outlined.VerifiedUser,
                        checked = settings.signatureVerification,
                        onCheckedChange = { onSettingChanged("signatureVerification", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Trusted Nodes Only",
                        description = "Block connections from non-verified nodes",
                        icon = Icons.Outlined.AdminPanelSettings,
                        checked = settings.trustedNodesOnly,
                        onCheckedChange = { onSettingChanged("trustedNodesOnly", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Anomaly Detection",
                        description = "Enable real-time network behavior analysis",
                        icon = Icons.Outlined.Report,
                        checked = settings.anomalyDetection,
                        onCheckedChange = { onSettingChanged("anomalyDetection", it) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
fun SystemSettingsContent(
    settings: SystemSettings,
    onSettingChanged: (String, Any) -> Unit,
    onClearCache: () -> Unit,
    capabilities: DeviceProfile
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("PERFORMANCE CONFIGURATION")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    DropdownSetting(
                        label = "Performance Tier",
                        description = "Adjust rendering quality and resource usage",
                        icon = Icons.Outlined.Speed,
                        options = SystemPerformanceTier.values().map { it.name },
                        selectedValue = settings.performanceTier.name,
                        onValueChange = { onSettingChanged("performanceTier", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Enable Animations",
                        description = "UI transitions and visual feedback effects",
                        icon = Icons.Outlined.Animation,
                        checked = settings.enableAnimations,
                        onCheckedChange = { onSettingChanged("enableAnimations", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Enable Particle Effects",
                        description = "Background floating particles and ambient effects",
                        icon = Icons.Outlined.Grain,
                        checked = settings.enableParticles,
                        onCheckedChange = { onSettingChanged("enableParticles", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Enable Blur Effects",
                        description = "Backdrop blur and depth-of-field rendering",
                        icon = Icons.Outlined.BlurOn,
                        checked = settings.enableBlur,
                        onCheckedChange = { onSettingChanged("enableBlur", it) }
                    )

                    SettingsDivider()

                    SliderSetting(
                        label = "Target Frame Rate",
                        description = "Maximum rendering FPS (impacts battery)",
                        icon = Icons.Outlined.Timer,
                        value = settings.targetFrameRate.toFloat(),
                        valueRange = 30f..120f,
                        steps = 5,
                        valueLabel = "${settings.targetFrameRate} FPS",
                        onValueChange = { onSettingChanged("targetFrameRate", it.toInt()) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("POWER MANAGEMENT")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Power Saving Mode",
                        description = "Reduce CPU frequency and disable non-essential features",
                        icon = Icons.Outlined.BatteryChargingFull,
                        checked = settings.powerSavingMode,
                        onCheckedChange = { onSettingChanged("powerSavingMode", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Adaptive Performance",
                        description = "Automatically adjust quality based on battery level",
                        icon = Icons.Outlined.AutoMode,
                        checked = settings.adaptivePerformance,
                        onCheckedChange = { onSettingChanged("adaptivePerformance", it) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("STORAGE & CACHE")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    SliderSetting(
                        label = "Maximum Cache Size",
                        description = "Local storage limit for messages and media",
                        icon = Icons.Outlined.Storage,
                        value = settings.maxCacheSize.toFloat(),
                        valueRange = 100f..2000f,
                        steps = 18,
                        valueLabel = "${settings.maxCacheSize} MB",
                        onValueChange = { onSettingChanged("maxCacheSize", it.toInt()) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Auto-Clean Cache",
                        description = "Automatically remove old cached data",
                        icon = Icons.Outlined.AutoDelete,
                        checked = settings.autoCleanCache,
                        onCheckedChange = { onSettingChanged("autoCleanCache", it) }
                    )

                    SettingsDivider()

                    ActionButton(
                        label = "Clear Cache Now",
                        description = "Remove all cached messages and media files",
                        icon = Icons.Outlined.CleaningServices,
                        color = AppColors.WarningYellow,
                        onClick = onClearCache
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
fun DiagnosticsContent(
    data: DiagnosticsData,
    capabilities: DeviceProfile
) {
    val context = LocalContext.current
    val deviceProfile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("REAL-TIME METRICS")

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricCard(
                        label = "CPU Usage",
                        value = "${data.cpuUsage.toInt()}%",
                        color = getMetricColor(data.cpuUsage / 100f),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Memory Usage",
                        value = "${data.memoryUsage.toInt()}%",
                        color = getMetricColor(data.memoryUsage / 100f),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricCard(
                        label = "Network Latency",
                        value = "${data.networkLatency} ms",
                        color = getMetricColor(data.networkLatency / 200f),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "Packet Loss",
                        value = "${data.packetLoss}%",
                        color = getMetricColor(data.packetLoss / 5f),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("SESSION STATISTICS")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatRow("Active Connections", data.activeConnections.toString(), AppColors.CyanPrimary)
                    StatRow("Uptime", formatUptime(data.uptime), AppColors.TextSecondary)
                    StatRow("Messages Processed", data.messagesProcessed.toString(), AppColors.MeshActive)
                    StatRow("Data Transferred", "${data.dataTransferred} MB", AppColors.TextSecondary)
                }
            }
        }

        item {
            SettingsSectionTitle("DEVICE PROFILE")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatRow("Device Model", deviceProfile.deviceModel)
                    StatRow("Android Version", deviceProfile.androidVersion)
                    StatRow("Max Memory", "${deviceProfile.maxMemoryMB} MB")
                    StatRow("CPU Cores", deviceProfile.availableProcessors.toString())
                    StatRow("GPU Renderer", deviceProfile.gpuRenderer)
                    StatRow("GLES Version", deviceProfile.glesVersion.toString())
                    StatRow("Refresh Rate", "${deviceProfile.refreshRate.toInt()} Hz")
                    StatRow("Performance Tier", deviceProfile.performanceTier.name, AppColors.CyanPrimary)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

private fun formatUptime(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return String.format("%02d:%02d:%02d", hours, minutes, secs)
}

@Composable
fun AdvancedSettingsContent(
    settings: AdvancedSettings,
    onSettingChanged: (String, Any) -> Unit,
    onResetSettings: () -> Unit,
    capabilities: DeviceProfile
) {
    var showResetDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSectionTitle("DEVELOPER & DEBUGGING")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.WarningYellow.copy(alpha = 0.3f)
            ) {
                Column {
                    ToggleSetting(
                        label = "Developer Mode",
                        description = "Enable advanced debugging tools and options",
                        icon = Icons.Outlined.BugReport,
                        checked = settings.developerMode,
                        onCheckedChange = { onSettingChanged("developerMode", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Debug Logging",
                        description = "Enable verbose logging to console (performance impact)",
                        icon = Icons.Outlined.Terminal,
                        checked = settings.debugLogging,
                        onCheckedChange = { onSettingChanged("debugLogging", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Verbose Network Logs",
                        description = "Log raw packet data (security risk)",
                        icon = Icons.Outlined.NetworkCheck,
                        checked = settings.verboseNetworkLogs,
                        onCheckedChange = { onSettingChanged("verboseNetworkLogs", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Experimental Features",
                        description = "Enable unstable, in-development features",
                        icon = Icons.Outlined.Science,
                        checked = settings.experimentalFeatures,
                        onCheckedChange = { onSettingChanged("experimentalFeatures", it) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("TELEMETRY")

            EnhancedSettingsCard(capabilities = capabilities) {
                Column {
                    ToggleSetting(
                        label = "Send Telemetry",
                        description = "Anonymous usage data to improve the app",
                        icon = Icons.Outlined.BarChart,
                        checked = settings.telemetryEnabled,
                        onCheckedChange = { onSettingChanged("telemetryEnabled", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Crash Reporting",
                        description = "Automatically report crashes for debugging",
                        icon = Icons.Outlined.BugReport,
                        checked = settings.crashReporting,
                        onCheckedChange = { onSettingChanged("crashReporting", it) }
                    )

                    SettingsDivider()

                    ToggleSetting(
                        label = "Advanced Metrics",
                        description = "Collect detailed performance metrics",
                        icon = Icons.Outlined.Analytics,
                        checked = settings.advancedMetrics,
                        onCheckedChange = { onSettingChanged("advancedMetrics", it) }
                    )
                }
            }
        }

        item {
            SettingsSectionTitle("DANGER ZONE")

            EnhancedSettingsCard(
                capabilities = capabilities,
                borderColor = AppColors.ThreatHigh.copy(alpha = 0.5f)
            ) {
                ActionButton(
                    label = "Reset All Settings",
                    description = "Restore all settings to default values",
                    icon = Icons.Outlined.RestartAlt,
                    color = AppColors.ThreatHigh,
                    onClick = { showResetDialog = true }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = AppColors.CardBackground,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "RESET ALL SETTINGS",
                    color = AppColors.ThreatHigh,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will reset all settings to their default values. Your account and data will not be affected.",
                    color = AppColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetSettings()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.ThreatHigh
                    )
                ) {
                    Text("RESET", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("CANCEL", color = AppColors.TextMuted)
                }
            }
        )
    }
}

@Composable
fun ConsoleContent(
    logs: List<SystemLog>,
    onExportLogs: () -> Unit,
    capabilities: DeviceProfile
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Auto-scroll to bottom when new logs arrive
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Header with export button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsSectionTitle("LIVE SYSTEM LOGS")

            Button(
                onClick = onExportLogs,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.CyanPrimary.copy(alpha = 0.2f)
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "EXPORT",
                    color = AppColors.CyanPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Log entries
        EnhancedSettingsCard(
            capabilities = capabilities,
            borderColor = AppColors.CyanPrimary.copy(alpha = 0.3f)
        ) {
            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Terminal,
                            contentDescription = null,
                            tint = AppColors.TextMuted,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No logs yet",
                            color = AppColors.TextMuted,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 500.dp)
                ) {
                    items(logs) { log ->
                        LogEntry(log = log)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntry(log: SystemLog) {
    val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        .format(Date(log.timestamp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = timestamp,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = AppColors.TextMuted
        )

        Text(
            text = "[${log.level.name}]",
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = log.level.color
        )

        Text(
            text = "[${log.tag}]",
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = AppColors.CyanPrimary.copy(alpha = 0.7f)
        )

        Text(
            text = log.message,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = AppColors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}