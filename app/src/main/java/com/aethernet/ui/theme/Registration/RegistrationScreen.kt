package com.aethernet.Registration

import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aethernet.AppColors
import com.aethernet.DeviceCapabilities
import com.aethernet.core.DeviceCapabilitiesManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalContext
import com.aethernet.ui.auth.AuthViewModel
import com.aethernet.ui.auth.AuthState
import com.aethernet.ui.auth.AuthStep
import com.aethernet.ui.auth.SecurityHardeningScreen
import com.aethernet.ui.auth.SecurityVerificationScreen
import com.aethernet.ui.auth.WelcomeBurstScreen
// ══════════════════════════════════════════════════════════════════
// EMBEDDED LOTTIE JSON ANIMATIONS - Advanced & Performance Optimized
// ══════════════════════════════════════════════════════════════════

private const val ACCOUNT_PROVISIONING_JSON = """{
  "v": "5.9.0",
  "fr": 60,
  "ip": 0,
  "op": 120,
  "w": 500,
  "h": 500,
  "nm": "Account Provisioning",
  "ddd": 0,
  "assets": [],
  "layers": [
    {
      "ddd": 0,
      "ind": 1,
      "ty": 4,
      "nm": "Glow",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [
          {"t": 0, "s": [0]},
          {"t": 20, "s": [15]},
          {"t": 40, "s": [8]},
          {"t": 60, "s": [15]},
          {"t": 80, "s": [8]},
          {"t": 100, "s": [15]},
          {"t": 120, "s": [0]}
        ]},
        "p": {"a": 0, "k": [250, 250, 0]},
        "s": {"a": 0, "k": [100, 100, 100]}
      },
      "shapes": [{
        "ty": "el",
        "s": {"a": 0, "k": [400, 400]},
        "p": {"a": 0, "k": [0, 0]}
      }, {
        "ty": "fl",
        "c": {"a": 0, "k": [0, 0.85, 1, 1]}
      }]
    },
    {
      "ddd": 0,
      "ind": 2,
      "ty": 4,
      "nm": "Shimmer1",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 0, "s": [0]}, {"t": 15, "s": [100]}, {"t": 30, "s": [0]}]},
        "p": {"a": 1, "k": [{"t": 0, "s": [50, 150, 0]}, {"t": 30, "s": [450, 150, 0]}]}
      },
      "shapes": [{
        "ty": "rc",
        "s": {"a": 0, "k": [60, 4]},
        "p": {"a": 0, "k": [0, 0]},
        "r": {"a": 0, "k": 2}
      }, {
        "ty": "gf",
        "s": {"a": 0, "k": [-30, 0]},
        "e": {"a": 0, "k": [30, 0]},
        "g": {"p": 3, "k": {"a": 0, "k": [0, 1, 1, 1, 0, 0.5, 1, 1, 1, 0.3, 1, 1, 1, 1, 0]}}
      }]
    },
    {
      "ddd": 0,
      "ind": 3,
      "ty": 4,
      "nm": "Check1",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 20, "s": [0]}, {"t": 25, "s": [100]}]},
        "p": {"a": 0, "k": [140, 150, 0]},
        "s": {"a": 1, "k": [{"t": 20, "s": [0, 0, 100]}, {"t": 30, "s": [100, 100, 100]}]}
      },
      "shapes": [{
        "ty": "el",
        "s": {"a": 0, "k": [24, 24]},
        "p": {"a": 0, "k": [0, 0]}
      }, {
        "ty": "fl",
        "c": {"a": 0, "k": [0, 0.85, 1, 1]}
      }]
    },
    {
      "ddd": 0,
      "ind": 4,
      "ty": 4,
      "nm": "CheckMark1",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 25, "s": [0]}, {"t": 28, "s": [100]}]},
        "p": {"a": 0, "k": [140, 150, 0]}
      },
      "shapes": [{
        "ty": "sh",
        "ks": {"a": 0, "k": {
          "c": false,
          "v": [[-6, 0], [-2, 4], [6, -4]],
          "i": [[0, 0], [0, 0], [0, 0]],
          "o": [[0, 0], [0, 0], [0, 0]]
        }}
      }, {
        "ty": "st",
        "c": {"a": 0, "k": [0.05, 0.08, 0.16, 1]},
        "w": {"a": 0, "k": 3},
        "lc": 2,
        "lj": 2
      }, {
        "ty": "tm",
        "s": {"a": 0, "k": 0},
        "e": {"a": 1, "k": [{"t": 25, "s": [0]}, {"t": 30, "s": [100]}]},
        "o": {"a": 0, "k": 0}
      }]
    },
    {
      "ddd": 0,
      "ind": 5,
      "ty": 4,
      "nm": "Bar1",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 20, "s": [0]}, {"t": 25, "s": [100]}]},
        "p": {"a": 0, "k": [200, 150, 0]}
      },
      "shapes": [{
        "ty": "rc",
        "s": {"a": 1, "k": [{"t": 20, "s": [0, 10]}, {"t": 30, "s": [120, 10]}]},
        "p": {"a": 0, "k": [0, 0]},
        "r": {"a": 0, "k": 5}
      }, {
        "ty": "fl",
        "c": {"a": 0, "k": [0, 0.85, 1, 0.4]}
      }]
    },
    {
      "ddd": 0,
      "ind": 6,
      "ty": 4,
      "nm": "Shimmer2",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 30, "s": [0]}, {"t": 45, "s": [100]}, {"t": 60, "s": [0]}]},
        "p": {"a": 1, "k": [{"t": 30, "s": [50, 185, 0]}, {"t": 60, "s": [450, 185, 0]}]}
      },
      "shapes": [{
        "ty": "rc",
        "s": {"a": 0, "k": [60, 4]},
        "p": {"a": 0, "k": [0, 0]},
        "r": {"a": 0, "k": 2}
      }, {
        "ty": "gf",
        "s": {"a": 0, "k": [-30, 0]},
        "e": {"a": 0, "k": [30, 0]},
        "g": {"p": 3, "k": {"a": 0, "k": [0, 1, 1, 1, 0, 0.5, 1, 1, 1, 0.3, 1, 1, 1, 1, 0]}}
      }]
    },
    {
      "ddd": 0,
      "ind": 7,
      "ty": 4,
      "nm": "Check2",
      "sr": 1,
      "ks": {
        "o": {"a": 1, "k": [{"t": 40, "s": [0]}, {"t": 45, "s": [100]}]},
        "p": {"a": 0, "k": [140, 185, 0]},
        "s": {"a": 1, "k": [{"t": 40, "s": [0, 0, 100]}, {"t": 50, "s": [100, 100, 100]}]}
      },
      "shapes": [{
        "ty": "el",
        "s": {"a": 0, "k": [24, 24]},
        "p": {"a": 0, "k": [0, 0]}
      }, {
        "ty": "fl",
        "c": {"a": 0, "k": [0, 0.85, 1, 1]}
      }]
    },
    {
      "ddd": 0,
      "ind": 8,
      "ty": 4,
      "nm": "ProgressBar",
      "sr": 1,
      "ks": {
        "p": {"a": 1, "k": [{"t": 0, "s": [100, 320, 0]}, {"t": 120, "s": [250, 320, 0]}]},
        "s": {"a": 1, "k": [{"t": 0, "s": [0, 100, 100]}, {"t": 120, "s": [100, 100, 100]}]}
      },
      "shapes": [{
        "ty": "rc",
        "s": {"a": 0, "k": [300, 8]},
        "p": {"a": 0, "k": [0, 0]},
        "r": {"a": 0, "k": 4}
      }, {
        "ty": "gf",
        "s": {"a": 0, "k": [-150, 0]},
        "e": {"a": 0, "k": [150, 0]},
        "g": {"p": 3, "k": {"a": 0, "k": [0, 0, 0.67, 1, 1, 0.5, 0, 0.85, 1, 1, 1, 0, 1, 1, 1]}}
      }]
    }
  ]
}"""

// ══════════════════════════════════════════════════════════════════
// STATE MACHINE
// ══════════════════════════════════════════════════════════════════

// AuthStep and AuthState are imported from com.aethernet.ui.auth.AuthViewModel

// ══════════════════════════════════════════════════════════════════
// DEVICE CAPABILITIES WRAPPER
// ══════════════════════════════════════════════════════════════════

@Composable
fun rememberDeviceCapabilitiesWrapper(): DeviceCapabilities {
    val context = LocalContext.current
    val profile = remember { DeviceCapabilitiesManager.getCurrentProfile(context) }
    return remember { DeviceCapabilities.fromProfile(profile) }
}

// ══════════════════════════════════════════════════════════════════
// MAIN AUTHENTICATION COORDINATOR
// ══════════════════════════════════════════════════════════════════
@Composable
fun AuthenticationScreen(
    onAuthSuccess: (String) -> Unit = {},
    onNavigateToMain: () -> Unit = {}
) {
    val capabilities = rememberDeviceCapabilitiesWrapper()
    val context = LocalContext.current
    val viewModel: AuthViewModel = hiltViewModel()
    val authState by viewModel.authState.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.updateDeviceId(generateDeviceId(context))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0A0E27),
                        Color(0xFF050810),
                        AppColors.BackgroundDark
                    )
                )
            )
    ) {
        AuthBackgroundEffects(capabilities)

        // Network Status Indicator - Top Right
        NetworkStatusIndicator(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(20.dp)
        )

        when (authState.currentStep) {
            is AuthStep.Login -> LoginScreenWithLogo(
                authState, capabilities,
                onStateChange = { newState ->
                    viewModel.updateEmail(newState.email)
                    viewModel.updatePassword(newState.password)
                    if (newState.error != authState.error) {
                        viewModel.setError(newState.error)
                    }
                },
                onLoginSuccess = {
                    scope.launch {
                        viewModel.onLogin()  // ← ADD THIS LINE
                        viewModel.setLoading(true)
                        delay(1500)
                        onAuthSuccess(authState.email)
                    }
                },
                onNavigateToRegister = {
                    viewModel.navigateToStep(AuthStep.Registration)
                    viewModel.clearError()
                },
                onNavigateToForgotPassword = {
                    viewModel.navigateToStep(AuthStep.ForgotPassword)
                    viewModel.clearError()
                }
            )

            is AuthStep.Registration -> RegistrationScreenWithLogo(
                authState, capabilities,
                onStateChange = { newState ->
                    viewModel.updateFullName(newState.fullName)
                    viewModel.updateEmail(newState.email)
                    viewModel.updatePhoneNumber(newState.phoneNumber)
                    viewModel.updatePassword(newState.password)
                    viewModel.updateConfirmPassword(newState.confirmPassword)
                    if (newState.error != authState.error) {
                        viewModel.setError(newState.error)
                    }
                },
                onRegistered = {
                    viewModel.navigateToStep(AuthStep.SecurityQuestions)               },
                onNavigateBack = {
                    viewModel.navigateToStep(AuthStep.Login)
                    viewModel.clearError()
                }
            )

            is AuthStep.AccountProvisioning -> {
                LottiePane(
                    "Creating Your Account",
                    "Setting up your secure profile...",
                    ACCOUNT_PROVISIONING_JSON,
                    0.3f to 0.6f,
                    capabilities
                )
                LaunchedEffect(Unit) {
                    delay(2000)
                    viewModel.navigateToStep(AuthStep.SecurityQuestions)
                }
            }

            is AuthStep.SecurityQuestions -> SecurityQuestionsScreen(
                authState, capabilities,
                onStateChange = { newState ->
                    viewModel.updateUsername(newState.username)
                    viewModel.updateSecurityQuestion1(newState.securityQuestion1)
                    viewModel.updateSecurityAnswer1(newState.securityAnswer1)
                    viewModel.updateSecurityQuestion2(newState.securityQuestion2)
                    viewModel.updateSecurityAnswer2(newState.securityAnswer2)
                    if (newState.error != authState.error) {
                        viewModel.setError(newState.error)
                    }
                },
                onAnswered = {
                    viewModel.navigateToStep(AuthStep.SecurityHardening)  // Just navigate, no backend call yet
                },
                onNavigateBack = {
                    viewModel.navigateToStep(AuthStep.Registration)
                    viewModel.clearError()
                }
            )

            is AuthStep.SecurityHardening -> {
                SecurityHardeningScreen(
                    capabilities = capabilities,
                    onComplete = {
                        viewModel.navigateToStep(AuthStep.BiometricSetup)
                    }
                )
            }

            is AuthStep.BiometricSetup -> {
                SecurityVerificationScreen(
                    capabilities = capabilities,
                    onComplete = {
                        viewModel.navigateToStep(AuthStep.EmailVerification)
                    }
                )
            }

            is AuthStep.EmailVerification -> {
                LaunchedEffect(Unit) {
                    viewModel.onRegister()  // Backend call + sends email HERE
                }

                EmailVerificationScreen(
                    authState, capabilities,
                    onStateChange = { newState ->
                        if (newState.error != authState.error) {
                            viewModel.setError(newState.error)
                        }
                    },
                    onVerified = {
                    },
                    onResend = {
                        viewModel.onResendEmail()
                    }
                )
            }

            is AuthStep.WelcomeBurst -> {
                WelcomeBurstScreen(
                    capabilities = capabilities,
                    onComplete = {
                        onNavigateToMain()
                    }
                )
            }

            is AuthStep.ForgotPassword -> ForgotPasswordScreen(
                authState, capabilities,
                onStateChange = { newState ->
                    viewModel.updateEmail(newState.email)
                    if (newState.error != authState.error) {
                        viewModel.setError(newState.error)
                    }
                },
                onSubmitEmail = {
                    viewModel.onForgotPassword()
                },
                onBackToLogin = {
                    viewModel.navigateToStep(AuthStep.Login)
                    viewModel.clearError()
                }
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════════
// SCREEN WRAPPERS WITH ENHANCED LOGO
// ══════════════════════════════════════════════════════════════════

@Composable
fun LoginScreenWithLogo(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onLoginSuccess: () -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToForgotPassword: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Enhanced Logo Outside Card
        EnhancedLogoSection(capabilities)

        Spacer(modifier = Modifier.height(24.dp))

        // Login Card
        LoginScreen(
            authState, capabilities,
            onStateChange, onLoginSuccess,
            onNavigateToRegister, onNavigateToForgotPassword
        )
    }
}

@Composable
fun RegistrationScreenWithLogo(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onRegistered: () -> Unit,
    onNavigateBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Enhanced Logo Outside Card
        EnhancedLogoSection(capabilities)

        Spacer(modifier = Modifier.height(8.dp))

        // Registration Card
        RegistrationScreen(
            authState, capabilities,
            onStateChange, onRegistered, onNavigateBack
        )
    }
}

// ══════════════════════════════════════════════════════════════════
// SCREEN: LOGIN
// ══════════════════════════════════════════════════════════════════

@Composable
fun LoginScreen(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onLoginSuccess: () -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToForgotPassword: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp), // Max width for better scaling on tablets
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF0F1420).copy(alpha = 0.9f)
        ),
        elevation = CardDefaults.cardElevation(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "WELCOME BACK",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 2.sp
            )
            Text(
                "Sign in to continue",
                fontSize = 13.sp,
                color = AppColors.TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
            
            // Typing tagline effect
            TypingTagline(capabilities)

            Spacer(modifier = Modifier.height(20.dp))

            AuthTextField(
                value = authState.email,
                onValueChange = { onStateChange(authState.copy(email = it, error = null)) },
                label = "Email Address",
                icon = Icons.Outlined.Email,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
                capabilities = capabilities,
                isValid = if (authState.email.isEmpty()) null 
                          else android.util.Patterns.EMAIL_ADDRESS.matcher(authState.email).matches()
            )

            Spacer(modifier = Modifier.height(12.dp))

            AuthTextField(
                value = authState.password,
                onValueChange = { onStateChange(authState.copy(password = it, error = null)) },
                label = "Password",
                icon = Icons.Outlined.Lock,
                keyboardType = KeyboardType.Password,
                isPassword = true,
                passwordVisible = passwordVisible,
                onPasswordVisibilityChange = { passwordVisible = it },
                imeAction = ImeAction.Done,
                onDone = {
                    focusManager.clearFocus()
                    if (authState.email.isNotEmpty() && authState.password.isNotEmpty()) {
                        onLoginSuccess()
                    }
                },
                capabilities = capabilities,
                isValid = if (authState.password.isEmpty()) null else authState.password.length >= 6
            )

            authState.error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                ErrorMessage(it, capabilities)
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                "Forgot Password?",
                fontSize = 13.sp,
                color = AppColors.CyanPrimary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable { onNavigateToForgotPassword() }
                    .padding(vertical = 6.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            AnimatedActionButton(
                "SIGN IN",
                authState.isLoading,
                capabilities
            ) {
                if (authState.email.isEmpty() || authState.password.isEmpty()) {
                    onStateChange(authState.copy(error = "Please fill in all fields"))
                } else {
                    onLoginSuccess()
                }
            }

            if (capabilities.supportsBiometrics) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Divider(Modifier.weight(1f), color = AppColors.TextMuted.copy(0.3f))
                    Text("  OR  ", fontSize = 11.sp, color = AppColors.TextMuted)
                    Divider(Modifier.weight(1f), color = AppColors.TextMuted.copy(0.3f))
                }
                Spacer(modifier = Modifier.height(16.dp))
                BiometricLoginButton(capabilities) {
                    runBiometricEffect(scope) { success ->
                        if (success) onLoginSuccess()
                        else onStateChange(authState.copy(error = "Biometric authentication failed"))
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Don't have an account? ", fontSize = 13.sp, color = AppColors.TextSecondary)
                Text(
                    "Sign Up",
                    fontSize = 13.sp,
                    color = AppColors.CyanPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onNavigateToRegister() }
                )
            }
        }
    }
}


// ══════════════════════════════════════════════════════════════════
// PASSWORD STRENGTH INDICATOR
// ══════════════════════════════════════════════════════════════════

@Composable
fun PasswordStrengthIndicator(password: String, capabilities: DeviceCapabilities) {
    val strength = remember(password) { calculatePasswordStrength(password) }

    // Animate the color transition
    val animatedColor by animateColorAsState(
        targetValue = strength.color,
        animationSpec = tween(durationMillis = 300),
        label = "strengthColor"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Strength bars
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(4) { index ->
                val isActive = index < strength.score
                val barModifier = if (capabilities.enableGlow && isActive) {
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(animatedColor)
                        .drawBehind {
                            drawRect(
                                color = animatedColor.copy(alpha = 0.3f),
                                size = size.copy(width = size.width * 1.5f)
                            )
                        }
                } else {
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (isActive) animatedColor else Color(0xFF1E293B)
                        )
                }

                Box(modifier = barModifier)
            }
        }

        // Strength label and requirements
        if (password.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Animated strength dot
                    val dotModifier = if (capabilities.enableGlow) {
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(animatedColor)
                            .drawBehind {
                                drawCircle(
                                    color = animatedColor.copy(alpha = 0.5f),
                                    radius = size.width / 2 * 1.5f
                                )
                            }
                    } else {
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(animatedColor)
                    }

                    Box(modifier = dotModifier)

                    Text(
                        text = strength.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = animatedColor
                    )
                }

                // Requirements hint
                Text(
                    text = when {
                        password.length < 8 -> "Min 8 chars"
                        strength.score < 3 -> "Add variety"
                        else -> "Excellent!"
                    },
                    fontSize = 10.sp,
                    color = Color(0xFF64748B),
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                )
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════
// SCREEN: REGISTRATION
// ══════════════════════════════════════════════════════════════════

@Composable
fun RegistrationScreen(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onRegistered: () -> Unit,
    onNavigateBack: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = AppColors.CyanPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(0.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF0F1420).copy(alpha = 0.9f)
            ),
            elevation = CardDefaults.cardElevation(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "CREATE ACCOUNT",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 2.sp
                )
                Text(
                    "Join the AetherNet mesh",
                    fontSize = 11.sp,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                AuthTextField(
                    value = authState.fullName,
                    onValueChange = { onStateChange(authState.copy(fullName = it, error = null)) },
                    label = "Full Name",
                    icon = Icons.Outlined.Person,
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    isValid = if (authState.fullName.isEmpty()) null else authState.fullName.length >= 2
                )

                Spacer(modifier = Modifier.height(6.dp))

                AuthTextField(
                    value = authState.email,
                    onValueChange = { onStateChange(authState.copy(email = it, error = null)) },
                    label = "Email Address",
                    icon = Icons.Outlined.Email,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    isValid = if (authState.email.isEmpty()) null 
                              else android.util.Patterns.EMAIL_ADDRESS.matcher(authState.email).matches()
                )

                Spacer(modifier = Modifier.height(6.dp))

                AuthTextField(
                    value = authState.phoneNumber,
                    onValueChange = { onStateChange(authState.copy(phoneNumber = it, error = null)) },
                    label = "Phone Number",
                    icon = Icons.Outlined.Phone,
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    isValid = if (authState.phoneNumber.isEmpty()) null else authState.phoneNumber.length >= 8
                )

                Spacer(modifier = Modifier.height(6.dp))

                AuthTextField(
                    value = authState.password,
                    onValueChange = { onStateChange(authState.copy(password = it, error = null)) },
                    label = "Password",
                    icon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                    passwordVisible = passwordVisible,
                    onPasswordVisibilityChange = { passwordVisible = it },
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    isValid = if (authState.password.isEmpty()) null else authState.password.length >= 8
                )

                // Password Strength Indicator
                if (authState.password.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PasswordStrengthIndicator(authState.password, capabilities)
                }

                Spacer(modifier = Modifier.height(6.dp))

                AuthTextField(
                    value = authState.confirmPassword,
                    onValueChange = { onStateChange(authState.copy(confirmPassword = it, error = null)) },
                    label = "Confirm Password",
                    icon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                    passwordVisible = confirmPasswordVisible,
                    onPasswordVisibilityChange = { confirmPasswordVisible = it },
                    imeAction = ImeAction.Done,
                    capabilities = capabilities,
                    isValid = if (authState.confirmPassword.isEmpty()) null 
                              else authState.confirmPassword == authState.password && authState.confirmPassword.isNotEmpty(),
                    onDone = {
                        focusManager.clearFocus()
                        val validation = validateRegistration(authState)
                        if (validation == null) {
                            onRegistered()
                        } else {
                            onStateChange(authState.copy(error = validation))
                        }
                    },
                )

                Spacer(modifier = Modifier.height(6.dp))

                DeviceIdCard(authState.deviceId, capabilities)

                authState.error?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    ErrorMessage(it, capabilities)
                }

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedActionButton(
                    "CONTINUE",
                    authState.isLoading,
                    capabilities
                ) {
                    val validation = validateRegistration(authState)
                    if (validation == null) {
                        onRegistered()
                    } else {
                        onStateChange(authState.copy(error = validation))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    "By creating an account, you agree to our Terms of Service and Privacy Policy",
                    fontSize = 9.sp,
                    color = AppColors.TextMuted,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp,
                    modifier = Modifier.clickable { }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

// ══════════════════════════════════════════════════════════════════
// SCREEN: SECURITY QUESTIONS
// ══════════════════════════════════════════════════════════════════

@Composable
fun SecurityQuestionsScreen(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onAnswered: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val securityQuestions = listOf(
        "What was the name of your first pet?",
        "What city were you born in?",
        "What is your mother's maiden name?",
        "What was your childhood nickname?",
        "What is the name of your favorite teacher?",
        "What street did you grow up on?",
        "What is your favorite book?",
        "What was your first car model?"
    )

    var showQuestion1Dropdown by remember { mutableStateOf(false) }
    var showQuestion2Dropdown by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = AppColors.CyanPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        RegistrationProgress(step = 2, totalSteps = 4, capabilities)

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF0F1420).copy(alpha = 0.9f)
            ),
            elevation = CardDefaults.cardElevation(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Security,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(40.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    "SECURITY QUESTIONS",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 2.sp
                )

                Text(
                    "Help us keep your account secure",
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                // FIXED: USERNAME FIELD - Removed duplicate label, using only AuthTextField's built-in label
                AuthTextField(
                    value = authState.username,
                    onValueChange = { onStateChange(authState.copy(username = it, error = null)) },
                    label = "Username",  // Changed from "Choose a username" to simpler "Username"
                    icon = Icons.Outlined.Person,
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    placeholder = "Enter your username"
                )

                Spacer(modifier = Modifier.height(16.dp))

                // SECURITY QUESTION 1
                Text(
                    "QUESTION 1",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextMuted,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                SecurityQuestionDropdown(
                    selectedQuestion = authState.securityQuestion1,
                    questions = securityQuestions,
                    expanded = showQuestion1Dropdown,
                    onExpandedChange = { showQuestion1Dropdown = it },
                    onQuestionSelected = {
                        onStateChange(authState.copy(securityQuestion1 = it))
                        showQuestion1Dropdown = false
                    },
                    capabilities = capabilities
                )

                Spacer(modifier = Modifier.height(10.dp))

                AuthTextField(
                    value = authState.securityAnswer1,
                    onValueChange = { onStateChange(authState.copy(securityAnswer1 = it, error = null)) },
                    label = "Answer",
                    icon = Icons.Outlined.Lock,
                    imeAction = ImeAction.Next,
                    capabilities = capabilities,
                    placeholder = "Your answer"
                )

                Spacer(modifier = Modifier.height(16.dp))

                // SECURITY QUESTION 2
                Text(
                    "QUESTION 2",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextMuted,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                SecurityQuestionDropdown(
                    selectedQuestion = authState.securityQuestion2,
                    questions = securityQuestions.filter { it != authState.securityQuestion1 },
                    expanded = showQuestion2Dropdown,
                    onExpandedChange = { showQuestion2Dropdown = it },
                    onQuestionSelected = {
                        onStateChange(authState.copy(securityQuestion2 = it))
                        showQuestion2Dropdown = false
                    },
                    capabilities = capabilities
                )

                Spacer(modifier = Modifier.height(10.dp))

                AuthTextField(
                    value = authState.securityAnswer2,
                    onValueChange = { onStateChange(authState.copy(securityAnswer2 = it, error = null)) },
                    label = "Answer",
                    icon = Icons.Outlined.Lock,
                    imeAction = ImeAction.Done,
                    capabilities = capabilities,
                    placeholder = "Your answer",
                    onDone = {
                        focusManager.clearFocus()
                        if (authState.username.isEmpty()) {
                            onStateChange(authState.copy(error = "Please enter a username"))
                        } else if (authState.securityQuestion1.isEmpty() ||
                            authState.securityAnswer1.isEmpty() ||
                            authState.securityQuestion2.isEmpty() ||
                            authState.securityAnswer2.isEmpty()) {
                            onStateChange(authState.copy(error = "Please answer both security questions"))
                        } else {
                            onAnswered()
                        }
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Error Display
                if (authState.error != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Warning,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            authState.error,
                            fontSize = 12.sp,
                            color = Color(0xFFEF4444)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                AnimatedActionButton(
                    "CONTINUE",
                    authState.isLoading,
                    capabilities
                ) {
                    if (authState.username.isEmpty()) {
                        onStateChange(authState.copy(error = "Please enter a username"))
                    } else if (authState.securityQuestion1.isEmpty() ||
                        authState.securityAnswer1.isEmpty() ||
                        authState.securityQuestion2.isEmpty() ||
                        authState.securityAnswer2.isEmpty()) {
                        onStateChange(authState.copy(error = "Please answer both security questions"))
                    } else {
                        onAnswered()
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}


// ══════════════════════════════════════════════════════════════════
// SCREEN: EMAIL VERIFICATION (TOKEN-BASED)
// ══════════════════════════════════════════════════════════════════

@Composable
fun EmailVerificationScreen(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onVerified: () -> Unit,
    onResend: () -> Unit
) {
    val scope = rememberCoroutineScope()

    // Auto-poll for verification status
    LaunchedEffect(Unit) {
        while (true) {
            delay(3000) // Check every 3 seconds
            // Simulate checking verification status
            // In real app: check API endpoint if token is verified
            val verified = checkEmailVerificationStatus(authState.verificationToken)
            if (verified) {
                onVerified()
                break
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RegistrationProgress(step = 4, totalSteps = 4, capabilities)

            Spacer(modifier = Modifier.height(40.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0F1420).copy(alpha = 0.9f)
                ),
                elevation = CardDefaults.cardElevation(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedEmailIcon(capabilities)

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        "VERIFY YOUR EMAIL",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 2.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        "We've sent a verification link to",
                        fontSize = 14.sp,
                        color = AppColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        authState.email,
                        fontSize = 14.sp,
                        color = AppColors.CyanPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    // Waiting indicator
                    EmailVerificationWaitingIndicator(capabilities)

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        "Click the link in your email to verify",
                        fontSize = 14.sp,
                        color = AppColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        "Waiting for verification...",
                        fontSize = 13.sp,
                        color = AppColors.TextMuted,
                        textAlign = TextAlign.Center,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    // Instructions card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = AppColors.CyanPrimary.copy(alpha = 0.1f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = AppColors.CyanPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "NEXT STEPS",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppColors.CyanPrimary,
                                    letterSpacing = 1.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            VerificationStep(
                                number = "1",
                                text = "Check your inbox for our email",
                                capabilities = capabilities
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            VerificationStep(
                                number = "2",
                                text = "Click the verification link",
                                capabilities = capabilities
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            VerificationStep(
                                number = "3",
                                text = "Return here - we'll detect it automatically",
                                capabilities = capabilities
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(32.dp))

                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Didn't receive the email? ",
                            fontSize = 14.sp,
                            color = AppColors.TextSecondary
                        )
                        if (authState.resendCountdown == 0) {
                            Text(
                                "Resend",
                                fontSize = 14.sp,
                                color = AppColors.CyanPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onResend() }
                            )
                        } else {
                            Text(
                                "Resend in ${authState.resendCountdown}s",
                                fontSize = 14.sp,
                                color = AppColors.TextMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        "Check your spam folder if you don't see it",
                        fontSize = 12.sp,
                        color = AppColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun EmailVerificationWaitingIndicator(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "emailWaiting")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waitingRotation"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "waitingPulse"
    )

    Box(
        modifier = Modifier.size(120.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer rotating ring
        Canvas(modifier = Modifier.size(120.dp)) {
            rotate(rotation) {
                drawArc(
                    color = AppColors.CyanPrimary.copy(alpha = 0.3f),
                    startAngle = 0f,
                    sweepAngle = 270f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Inner pulsing circle
        Box(
            modifier = Modifier
                .size(80.dp)
                .scale(pulseScale)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AppColors.CyanPrimary.copy(alpha = 0.2f),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                tint = AppColors.CyanPrimary,
                modifier = Modifier
                    .size(40.dp)
                    .rotate(rotation)
            )
        }
    }
}

@Composable
fun VerificationStep(
    number: String,
    text: String,
    capabilities: DeviceCapabilities
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(
                    color = AppColors.CyanPrimary,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text,
            fontSize = 13.sp,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
    }
}

// ══════════════════════════════════════════════════════════════════
// SCREEN: FORGOT PASSWORD
// ══════════════════════════════════════════════════════════════════

@Composable
fun ForgotPasswordScreen(
    authState: AuthState,
    capabilities: DeviceCapabilities,
    onStateChange: (AuthState) -> Unit,
    onSubmitEmail: () -> Unit,
    onBackToLogin: () -> Unit
) {
    var resetSent by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                IconButton(onClick = onBackToLogin) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = AppColors.CyanPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0F1420).copy(alpha = 0.9f)
                ),
                elevation = CardDefaults.cardElevation(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!resetSent) {
                        Icon(
                            imageVector = Icons.Outlined.LockReset,
                            contentDescription = null,
                            tint = AppColors.CyanPrimary,
                            modifier = Modifier.size(64.dp)
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            "FORGOT PASSWORD?",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            letterSpacing = 2.sp,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            "Enter your email address and we'll send you instructions to reset your password",
                            fontSize = 14.sp,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        AuthTextField(
                            value = authState.email,
                            onValueChange = { onStateChange(authState.copy(email = it, error = null)) },
                            label = "Email Address",
                            icon = Icons.Outlined.Email,
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Done,
                            onDone = {
                                focusManager.clearFocus()
                                if (authState.email.isNotEmpty()) {
                                    onSubmitEmail()
                                    resetSent = true
                                } else {
                                    onStateChange(authState.copy(error = "Please enter your email"))
                                }
                            },
                            capabilities = capabilities
                        )

                        authState.error?.let {
                            Spacer(modifier = Modifier.height(16.dp))
                            ErrorMessage(it, capabilities)
                        }

                        Spacer(modifier = Modifier.height(32.dp))

                        AnimatedActionButton(
                            "SEND RESET LINK",
                            authState.isLoading,
                            capabilities
                        ) {
                            if (authState.email.isNotEmpty()) {
                                onSubmitEmail()
                                resetSent = true
                            } else {
                                onStateChange(authState.copy(error = "Please enter your email"))
                            }
                        }
                    } else {
                        AnimatedCheckmark(capabilities)

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            "CHECK YOUR EMAIL",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            letterSpacing = 2.sp,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            "We've sent password reset instructions to",
                            fontSize = 14.sp,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            authState.email,
                            fontSize = 14.sp,
                            color = AppColors.CyanPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(32.dp))

                        Button(
                            onClick = onBackToLogin,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.CyanPrimary
                            )
                        ) {
                            Text(
                                "BACK TO LOGIN",
                                modifier = Modifier.padding(vertical = 8.dp),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════
// LOTTIE PANE (Simplified Renderer)
// ══════════════════════════════════════════════════════════════════

@Composable
fun LottiePane(
    title: String,
    subtitle: String,
    jsonString: String,
    progressRange: Pair<Float, Float>,
    capabilities: DeviceCapabilities
) {
    var progress by remember { mutableStateOf(progressRange.first) }

    LaunchedEffect(Unit) {
        val duration = 2000L
        val steps = 60
        val increment = (progressRange.second - progressRange.first) / steps
        repeat(steps) {
            progress += increment
            delay(duration / steps)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            // Simplified animation display
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .clip(CircleShape)
                    .background(AppColors.CyanPrimary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    progress = progress,
                    modifier = Modifier.size(180.dp),
                    color = AppColors.CyanPrimary,
                    strokeWidth = 4.dp
                )

                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(80.dp).alpha(progress)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                subtitle,
                fontSize = 14.sp,
                color = AppColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = AppColors.CyanPrimary,
                trackColor = AppColors.CyanPrimary.copy(alpha = 0.2f)
            )
        }
    }
}


// ══════════════════════════════════════════════════════════════════
// UI COMPONENTS
// ══════════════════════════════════════════════════════════════════

@Composable
fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onPasswordVisibilityChange: (Boolean) -> Unit = {},
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    capabilities: DeviceCapabilities,
    placeholder: String = "",
    isValid: Boolean? = null // null = no validation, true = valid, false = invalid
) {
    var isFocused by remember { mutableStateOf(false) }
    
    // Animated border color based on focus and validation
    val borderColor by animateColorAsState(
        targetValue = when {
            isValid == true -> AppColors.MeshActive
            isValid == false -> Color(0xFFEF4444)
            isFocused -> AppColors.CyanPrimary
            else -> Color(0xFF1E293B)
        },
        animationSpec = tween(300),
        label = "borderColor"
    )
    
    // Glow intensity when focused
    val glowAlpha by animateFloatAsState(
        targetValue = if (isFocused) 0.3f else 0f,
        animationSpec = tween(300),
        label = "glowAlpha"
    )
    
    // Icon pulse when focused
    val iconScale by animateFloatAsState(
        targetValue = if (isFocused) 1.1f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "iconScale"
    )
    
    // Checkmark animation
    val checkScale by animateFloatAsState(
        targetValue = if (isValid == true) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "checkScale"
    )
    
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextMuted,
            letterSpacing = 1.2.sp
        )

        Spacer(modifier = Modifier.height(8.dp))
        
        Box {
            // Glow effect behind field
            if (capabilities.enableGlow && glowAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(4.dp)
                        .background(
                            borderColor.copy(alpha = glowAlpha),
                            RoundedCornerShape(12.dp)
                        )
                        .blur(12.dp)
                )
            }

            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
                placeholder = if (placeholder.isNotEmpty()) {
                    { Text(placeholder, color = Color(0xFF475569)) }
                } else null,
                leadingIcon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isFocused) AppColors.CyanPrimary else AppColors.CyanPrimary.copy(alpha = 0.7f),
                        modifier = Modifier.scale(iconScale)
                    )
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        // Validation checkmark
                        if (isValid == true && checkScale > 0f) {
                            Box(
                                modifier = Modifier
                                    .scale(checkScale)
                                    .size(24.dp)
                                    .background(
                                        AppColors.MeshActive.copy(alpha = 0.15f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Valid",
                                    tint = AppColors.MeshActive,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        
                        // Password visibility toggle
                        if (isPassword) {
                            IconButton(onClick = { onPasswordVisibilityChange(!passwordVisible) }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                    tint = AppColors.TextSecondary
                                )
                            }
                        }
                    }
                },
                visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onDone() }
                ),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = borderColor,
                    unfocusedBorderColor = borderColor,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = AppColors.CyanPrimary,
                    focusedContainerColor = Color(0xFF0F1420),
                    unfocusedContainerColor = Color(0xFF0A0E1A)
                )
            )
        }
    }
}

@Composable
fun TypingTagline(capabilities: DeviceCapabilities) {
    val taglines = listOf("Secure", "Decentralized", "Connected")
    var displayedText by remember { mutableStateOf("") }
    var currentIndex by remember { mutableIntStateOf(0) }
    var charIndex by remember { mutableIntStateOf(0) }
    var isDeleting by remember { mutableStateOf(false) }
    var showCursor by remember { mutableStateOf(true) }
    
    // Cursor blink
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            showCursor = !showCursor
        }
    }
    
    // Typing effect
    LaunchedEffect(Unit) {
        while (true) {
            val currentWord = taglines[currentIndex]
            
            if (!isDeleting) {
                // Typing
                if (charIndex < currentWord.length) {
                    charIndex++
                    displayedText = currentWord.substring(0, charIndex)
                    delay(80)
                } else {
                    // Pause at end of word
                    delay(1500)
                    isDeleting = true
                }
            } else {
                // Deleting
                if (charIndex > 0) {
                    charIndex--
                    displayedText = currentWord.substring(0, charIndex)
                    delay(40)
                } else {
                    // Move to next word
                    isDeleting = false
                    currentIndex = (currentIndex + 1) % taglines.size
                    delay(300)
                }
            }
        }
    }
    
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // Bullet points for context
        taglines.forEachIndexed { index, _ ->
            if (index > 0) {
                Text(
                    " • ",
                    fontSize = 10.sp,
                    color = AppColors.TextMuted.copy(alpha = 0.5f)
                )
            }
            
            if (index == currentIndex) {
                // Current typing word with cursor
                Row {
                    Text(
                        displayedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.CyanPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        if (showCursor) "▌" else " ",
                        fontSize = 11.sp,
                        color = AppColors.CyanPrimary.copy(alpha = 0.8f),
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else if (index < currentIndex || (currentIndex == 0 && index == taglines.lastIndex && !isDeleting)) {
                // Completed words (dimmed)
                Text(
                    taglines[index],
                    fontSize = 11.sp,
                    color = AppColors.TextMuted.copy(alpha = 0.4f),
                    fontFamily = FontFamily.Monospace
                )
            } else {
                // Upcoming words (very dim)
                Text(
                    taglines[index],
                    fontSize = 11.sp,
                    color = AppColors.TextMuted.copy(alpha = 0.2f),
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun AnimatedActionButton(
    text: String,
    isLoading: Boolean,
    capabilities: DeviceCapabilities,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "buttonPulse")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        if (capabilities.enableGlow && !isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .height(56.dp)
                    .alpha(glowAlpha)
                    .then(
                        if (capabilities.supportsBlur) Modifier.blur(20.dp)
                        else Modifier
                    )
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = 0.5f),
                                AppColors.BluePrimary.copy(alpha = 0.5f)
                            )
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
            )
        }

        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.CyanPrimary,
                disabledContainerColor = AppColors.CyanPrimary.copy(alpha = 0.5f)
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Text(
                text,
                modifier = Modifier.padding(vertical = 8.dp),
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
fun ErrorMessage(message: String, capabilities: DeviceCapabilities) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF7F1D1D).copy(alpha = 0.3f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = Color(0xFFEF4444),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                message,
                fontSize = 13.sp,
                color = Color(0xFFEF4444),
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun BiometricLoginButton(
    capabilities: DeviceCapabilities,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "biometricPulse")

    // Main button pulse
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    // Outer ring 1 animation
    val ring1Scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = EaseOut),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1Scale"
    )

    val ring1Alpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = EaseOut),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1Alpha"
    )

    // Outer ring 2 animation (delayed)
    val ring2Scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = EaseOut, delayMillis = 2000),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring2Scale"
    )

    val ring2Alpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = EaseOut, delayMillis = 2000),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring2Alpha"
    )

    // Fingerprint icon glow
    val iconGlowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "iconGlow"
    )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(72.dp),
            contentAlignment = Alignment.Center
        ) {
            // Outer pulsing ring 1
            if (capabilities.enableGlow) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .scale(ring1Scale)
                        .alpha(ring1Alpha)
                        .border(
                            width = 2.dp,
                            color = AppColors.CyanPrimary,
                            shape = CircleShape
                        )
                )
            }

            // Outer pulsing ring 2 (delayed)
            if (capabilities.enableGlow) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .scale(ring2Scale)
                        .alpha(ring2Alpha)
                        .border(
                            width = 2.dp,
                            color = AppColors.CyanPrimary,
                            shape = CircleShape
                        )
                )
            }

            // Main button with glow
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(pulseScale),
                contentAlignment = Alignment.Center
            ) {
                // Glow background
                if (capabilities.enableGlow) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        AppColors.CyanPrimary.copy(alpha = 0.3f),
                                        Color.Transparent
                                    )
                                ),
                                shape = CircleShape
                            )
                            .then(
                                if (capabilities.supportsBlur) Modifier.blur(20.dp)
                                else Modifier
                            )
                    )
                }

                // Actual button
                IconButton(
                    onClick = onClick,
                    modifier = Modifier
                        .size(72.dp)
                        .border(
                            width = 2.dp,
                            color = AppColors.CyanPrimary,
                            shape = CircleShape
                        )
                        .background(
                            color = Color(0xFF0F1420),
                            shape = CircleShape
                        )
                ) {
                    // Icon with glow effect
                    Box(contentAlignment = Alignment.Center) {
                        // Glow layer behind icon
                        if (capabilities.enableGlow) {
                            Icon(
                                imageVector = Icons.Outlined.Fingerprint,
                                contentDescription = null,
                                tint = AppColors.CyanPrimary,
                                modifier = Modifier
                                    .size(40.dp)
                                    .alpha(iconGlowAlpha * 0.6f)
                                    .then(
                                        if (capabilities.supportsBlur) Modifier.blur(8.dp)
                                        else Modifier
                                    )
                            )
                        }

                        // Main icon
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = "Biometric Login",
                            tint = AppColors.CyanPrimary,
                            modifier = Modifier
                                .size(40.dp)
                                .alpha(iconGlowAlpha)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceIdCard(deviceId: String, capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "deviceCardShimmer")

    // Shimmer animation
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer"
    )

    // Status dot pulse
    val statusAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "statusPulse"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF00D9FF).copy(alpha = 0.05f),
                            Color(0xFF0EA5E9).copy(alpha = 0.05f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = Color(0xFF00D9FF).copy(alpha = 0.2f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            // Shimmer effect overlay
            if (capabilities.enableGlow) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(75.dp)
                ) {
                    val shimmerWidth = size.width * 0.3f
                    val shimmerX = (shimmerOffset + 1f) / 2f * (size.width + shimmerWidth) - shimmerWidth

                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF00D9FF).copy(alpha = 0.1f),
                                Color.Transparent
                            ),
                            startX = shimmerX,
                            endX = shimmerX + shimmerWidth
                        ),
                        size = size
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                // Header Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Devices,
                        contentDescription = null,
                        tint = AppColors.CyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "DEVICE ID",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF64748B),
                        letterSpacing = 1.2.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Device ID Value
                Text(
                    deviceId,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.CyanPrimary,
                    letterSpacing = 2.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.drawBehind {
                        if (capabilities.enableGlow) {
                            drawRect(
                                color = AppColors.CyanPrimary.copy(alpha = 0.1f),
                                size = size
                            )
                        }
                    }
                )

                // Divider
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF00D9FF).copy(alpha = 0.1f))
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Meta Information Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Type
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "TYPE",
                            fontSize = 9.sp,
                            color = Color(0xFF64748B),
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Mesh Node",
                            fontSize = 11.sp,
                            color = Color(0xFFCBD5E1),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Status
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "STATUS",
                            fontSize = 9.sp,
                            color = Color(0xFF64748B),
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Pulsing status dot
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .alpha(statusAlpha)
                                    .background(
                                        color = Color(0xFF10B981),
                                        shape = CircleShape
                                    )
                            )
                            Text(
                                "Active",
                                fontSize = 11.sp,
                                color = Color(0xFFCBD5E1),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RegistrationProgress(step: Int, totalSteps: Int, capabilities: DeviceCapabilities) {
    val stepLabels = listOf("Details", "Security", "Verify", "Complete")
    
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Step indicators with labels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            stepLabels.forEachIndexed { index, label ->
                val stepNumber = index + 1
                val isCompleted = stepNumber < step
                val isCurrent = stepNumber == step
                val isPending = stepNumber > step
                
                // Animated values
                val glowAlpha by animateFloatAsState(
                    targetValue = if (isCurrent) 0.6f else 0f,
                    animationSpec = tween(500),
                    label = "glow$index"
                )
                
                val scale by animateFloatAsState(
                    targetValue = if (isCurrent) 1.1f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    ),
                    label = "scale$index"
                )
                
                val iconColor by animateColorAsState(
                    targetValue = when {
                        isCompleted -> AppColors.MeshActive
                        isCurrent -> AppColors.CyanPrimary
                        else -> Color(0xFF374151)
                    },
                    animationSpec = tween(400),
                    label = "color$index"
                )
                
                val bgColor by animateColorAsState(
                    targetValue = when {
                        isCompleted -> AppColors.MeshActive.copy(alpha = 0.15f)
                        isCurrent -> AppColors.CyanPrimary.copy(alpha = 0.15f)
                        else -> Color(0xFF1E293B).copy(alpha = 0.5f)
                    },
                    animationSpec = tween(400),
                    label = "bg$index"
                )
                
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    // Step circle with glow
                    Box(contentAlignment = Alignment.Center) {
                        // Glow effect for current step
                        if (isCurrent && capabilities.enableGlow) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        AppColors.CyanPrimary.copy(alpha = glowAlpha * 0.3f),
                                        CircleShape
                                    )
                                    .blur(8.dp)
                            )
                        }
                        
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .scale(scale)
                                .background(bgColor, CircleShape)
                                .border(
                                    width = 2.dp,
                                    color = iconColor,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = AppColors.MeshActive,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    "$stepNumber",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = iconColor
                                )
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    // Label
                    Text(
                        label,
                        fontSize = 10.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            isCompleted -> AppColors.MeshActive
                            isCurrent -> AppColors.CyanPrimary
                            else -> AppColors.TextMuted
                        },
                        letterSpacing = 0.5.sp
                    )
                }
                
                // Connecting line (except after last step)
                if (index < stepLabels.lastIndex) {
                    val lineProgress by animateFloatAsState(
                        targetValue = if (stepNumber < step) 1f else 0f,
                        animationSpec = tween(600, delayMillis = 100),
                        label = "line$index"
                    )
                    
                    Box(
                        modifier = Modifier
                            .weight(0.6f)
                            .height(2.dp)
                            .padding(horizontal = 4.dp)
                    ) {
                        // Background line
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF1E293B), RoundedCornerShape(1.dp))
                        )
                        // Progress line
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(lineProgress)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            AppColors.MeshActive,
                                            AppColors.CyanPrimary
                                        )
                                    ),
                                    RoundedCornerShape(1.dp)
                                )
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Step text
        Text(
            "STEP $step OF $totalSteps",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextMuted.copy(alpha = 0.7f),
            letterSpacing = 1.5.sp
        )
    }
}

@Composable
fun SecurityQuestionDropdown(
    selectedQuestion: String,
    questions: List<String>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onQuestionSelected: (String) -> Unit,
    capabilities: DeviceCapabilities
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedQuestion,
            onValueChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExpandedChange(true) },
            enabled = false,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.QuestionMark,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary
                )
            },
            trailingIcon = {
                Icon(
                    imageVector = if (expanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = AppColors.TextSecondary
                )
            },
            placeholder = {
                Text(
                    "Select a security question",
                    color = AppColors.TextMuted
                )
            },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                disabledBorderColor = Color(0xFF1E293B),
                disabledTextColor = Color.White,
                disabledContainerColor = Color(0xFF0A0E1A)
            )
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F1420))
        ) {
            questions.forEach { question ->
                DropdownMenuItem(
                    text = {
                        Text(
                            question,
                            color = Color.White,
                            fontSize = 14.sp
                        )
                    },
                    onClick = { onQuestionSelected(question) },
                    modifier = Modifier.background(Color(0xFF0F1420))
                )
            }
        }
    }
}

@Composable
fun BiometricBenefitItem(
    icon: ImageVector,
    text: String,
    capabilities: DeviceCapabilities
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = AppColors.CyanPrimary.copy(alpha = 0.1f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AppColors.CyanPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text,
            fontSize = 14.sp,
            color = Color.White,
            fontWeight = FontWeight.Medium
        )
    }
}

// ══════════════════════════════════════════════════════════════════
// ANIMATED COMPONENTS
// ══════════════════════════════════════════════════════════════════


// DEPRECATED - Use EnhancedLogoSection instead for consistency
// This function is kept for backward compatibility but redirects to enhanced version
@Composable
fun AuthHeaderLogo(capabilities: DeviceCapabilities) {
    EnhancedLogoSection(capabilities)
}


@Composable
fun AnimatedEmailIcon(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "emailAnimation")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emailFloat"
    )

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emailGlow"
    )

    Box(
        modifier = Modifier.size(100.dp),
        contentAlignment = Alignment.Center
    ) {
        if (capabilities.enableGlow) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .alpha(glowAlpha)
                    .then(
                        if (capabilities.supportsBlur) Modifier.blur(20.dp)
                        else Modifier
                    )
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.CyanPrimary,
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }

        Box(
            modifier = Modifier
                .offset(y = offsetY.dp)
                .size(80.dp)
                .background(
                    color = AppColors.CyanPrimary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(16.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.MarkEmailRead,
                contentDescription = null,
                tint = AppColors.CyanPrimary,
                modifier = Modifier.size(50.dp)
            )
        }
    }
}

@Composable
fun AnimatedCheckmark(capabilities: DeviceCapabilities) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(300)
        visible = true
    }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "checkmarkScale"
    )

    Box(
        modifier = Modifier.size(80.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .scale(scale)
                .background(
                    color = Color(0xFF10B981).copy(alpha = 0.2f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(60.dp)
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════════
// BACKGROUND EFFECTS
// ══════════════════════════════════════════════════════════════════

@Composable
fun AuthBackgroundEffects(capabilities: DeviceCapabilities) {
    when (capabilities.tier) {
        DeviceCapabilities.PerformanceTier.HIGH, DeviceCapabilities.PerformanceTier.ULTRA -> {
            AuthGridPattern(capabilities)
            AuthFloatingParticles(capabilities)
        }
        DeviceCapabilities.PerformanceTier.MEDIUM -> {
            AuthGridPattern(capabilities)
        }
        DeviceCapabilities.PerformanceTier.LOW -> {
            // Minimal effects
        }
    }
}

@Composable
fun AuthGridPattern(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "authGrid")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(
            animation = tween(30000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gridOffset"
    )

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.02f,
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gridPulse"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val spacing = 60f

        for (i in 0..(size.height / spacing).toInt() + 2) {
            val y = (i * spacing - offsetY) % size.height
            drawLine(
                color = AppColors.CyanPrimary,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f,
                alpha = pulseAlpha
            )
        }

        for (i in 0..(size.width / spacing).toInt()) {
            drawLine(
                color = AppColors.CyanPrimary,
                start = Offset(i * spacing, 0f),
                end = Offset(i * spacing, size.height),
                strokeWidth = 1f,
                alpha = pulseAlpha * 0.7f
            )
        }
    }
}

@Composable
fun AuthFloatingParticles(capabilities: DeviceCapabilities) {
    Box(modifier = Modifier.fillMaxSize()) {
        repeat(capabilities.maxParticleCount / 2) { index ->
            AuthFloatingParticle(index, capabilities)
        }
    }
}

@Composable
fun AuthFloatingParticle(index: Int, capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "authParticle$index")

    val offsetX by infiniteTransition.animateFloat(
        initialValue = (index * 60f) % 400f,
        targetValue = ((index * 60f) % 400f) + 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 5000 + (index * 300),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleX$index"
    )

    val offsetY by infiniteTransition.animateFloat(
        initialValue = (index * 70f) % 800f,
        targetValue = ((index * 70f) % 800f) + 150f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 6000 + (index * 400),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleY$index"
    )

    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "particleAlpha$index"
    )

    Box(
        modifier = Modifier
            .offset(x = offsetX.dp, y = offsetY.dp)
            .size((2 + index % 3).dp)
            .clip(CircleShape)
            .alpha(alpha)
            .background(AppColors.CyanPrimary)
    )
}

// ══════════════════════════════════════════════════════════════════
// NETWORK STATUS & ENHANCED LOGO
// ══════════════════════════════════════════════════════════════════

@Composable
fun NetworkStatusIndicator(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "networkStatus")

    val barAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "barPulse"
    )

    Surface(
        modifier = modifier,
        color = Color(0xFF0F1420).copy(alpha = 0.95f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Signal Bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(16.dp)
            ) {
                repeat(4) { index ->
                    val barHeight = ((index + 1) * 0.25f)
                    val delay = index * 200

                    val animatedAlpha by infiniteTransition.animateFloat(
                        initialValue = 0.7f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1200, easing = FastOutSlowInEasing, delayMillis = delay),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "bar$index"
                    )

                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight(barHeight)
                            .alpha(animatedAlpha)
                            .background(
                                color = Color(0xFF10B981),
                                shape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)
                            )
                    )
                }
            }

            Text(
                text = "Mesh Online",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp
                ),
                color = Color(0xFF10B981)
            )
        }
    }
}

@Composable
fun EnhancedLogoSection(capabilities: DeviceCapabilities) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Enhanced Logo with Rotating Rings and Nodes
        EnhancedAnimatedLogo(capabilities)

        // Logo Text
        Text(
            text = "AETHERNET",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.5.sp
            ),
            color = Color.White
        )

        // Subtitle
        Text(
            text = "MESH NETWORK",
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.5.sp
            ),
            color = AppColors.CyanPrimary
        )
    }
}

@Composable
fun EnhancedAnimatedLogo(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "enhancedLogo")

    // Outer ring rotation
    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(20000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outerRing"
    )

    // Inner ring counter-rotation
    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "innerRing"
    )

    // Glow pulse
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPulse"
    )

    val glowScale by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowScale"
    )

    Box(
        modifier = Modifier.size(70.dp),
        contentAlignment = Alignment.Center
    ) {
        // Pulsing glow background
        if (capabilities.enableGlow) {
            Box(
                modifier = Modifier
                    .size(82.dp)
                    .scale(glowScale)
                    .alpha(glowAlpha)
                    .then(
                        if (capabilities.supportsBlur) Modifier.blur(20.dp)
                        else Modifier
                    )
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.CyanPrimary.copy(alpha = 0.4f),
                                Color.Transparent
                            )
                        ),
                        shape = RoundedCornerShape(16.dp)
                    )
            )
        }

        // Outer rotating ring
        Canvas(
            modifier = Modifier
                .size(70.dp)
                .rotate(outerRotation)
        ) {
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF00D9FF),
                        Color(0xFF0EA5E9),
                        Color(0xFF00D9FF)
                    )
                ),
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f),
                style = Stroke(width = 2.5f)
            )
        }

        // Inner counter-rotating ring
        Canvas(
            modifier = Modifier
                .size(58.dp)
                .rotate(innerRotation)
        ) {
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0EA5E9),
                        Color(0xFF00D9FF),
                        Color(0xFF0EA5E9)
                    )
                ),
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                style = Stroke(width = 2f)
            )
        }

        // Center circle with mesh nodes
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AppColors.CyanPrimary.copy(alpha = 0.15f),
                            Color.Transparent
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            // Animated mesh nodes
            MeshNodeAnimation(capabilities)
        }

        // Corner accents
        CornerAccents(capabilities)
    }
}

@Composable
fun MeshNodeAnimation(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "meshNodes")

    // Node positions (top, right, bottom, left, center)
    val nodePositions = listOf(
        Offset(0f, -20f),  // Top
        Offset(20f, 0f),   // Right
        Offset(0f, 20f),   // Bottom
        Offset(-20f, 0f),  // Left
        Offset(0f, 0f)     // Center
    )

    Box(
        modifier = Modifier.size(60.dp),
        contentAlignment = Alignment.Center
    ) {
        nodePositions.forEachIndexed { index, position ->
            val delay = index * 600
            val isCenter = index == 4

            val scale by infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = if (isCenter) 1.3f else 1.2f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = if (isCenter) 2000 else 3000,
                        delayMillis = delay,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "nodeScale$index"
            )

            val offsetY by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = -3f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 3000,
                        delayMillis = delay,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "nodeOffset$index"
            )

            Box(
                modifier = Modifier
                    .offset(
                        x = position.x.dp,
                        y = (position.y + offsetY).dp
                    )
                    .size(if (isCenter) 12.dp else 8.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(AppColors.CyanPrimary)
                    .then(
                        if (capabilities.enableGlow) {
                            Modifier.drawBehind {
                                drawCircle(
                                    color = AppColors.CyanPrimary.copy(alpha = 0.5f),
                                    radius = size.width / 2 * 1.5f
                                )
                            }
                        } else Modifier
                    )
            )
        }
    }
}

@Composable
fun BoxScope.CornerAccents(capabilities: DeviceCapabilities) {
    val infiniteTransition = rememberInfiniteTransition(label = "corners")

    val corners = listOf(
        Pair(Alignment.TopStart, 0),
        Pair(Alignment.TopEnd, 500),
        Pair(Alignment.BottomStart, 1000),
        Pair(Alignment.BottomEnd, 1500)
    )

    corners.forEach { (alignment, delay) ->
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, delayMillis = delay, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "corner$delay"
        )

        val scale by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, delayMillis = delay, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "cornerScale$delay"
        )

        Box(
            modifier = Modifier
                .align(alignment)
                .padding(4.dp)
                .size(20.dp)
                .scale(scale)
                .alpha(alpha)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cornerRadius = 8f
                val strokeWidth = 2f

                when (alignment) {
                    Alignment.TopStart -> {
                        // Top-left corner
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(0f, cornerRadius),
                            end = Offset(0f, 0f),
                            strokeWidth = strokeWidth
                        )
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(0f, 0f),
                            end = Offset(cornerRadius, 0f),
                            strokeWidth = strokeWidth
                        )
                    }
                    Alignment.TopEnd -> {
                        // Top-right corner
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(size.width, cornerRadius),
                            end = Offset(size.width, 0f),
                            strokeWidth = strokeWidth
                        )
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(size.width, 0f),
                            end = Offset(size.width - cornerRadius, 0f),
                            strokeWidth = strokeWidth
                        )
                    }
                    Alignment.BottomStart -> {
                        // Bottom-left corner
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(0f, size.height - cornerRadius),
                            end = Offset(0f, size.height),
                            strokeWidth = strokeWidth
                        )
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(0f, size.height),
                            end = Offset(cornerRadius, size.height),
                            strokeWidth = strokeWidth
                        )
                    }
                    Alignment.BottomEnd -> {
                        // Bottom-right corner
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(size.width, size.height - cornerRadius),
                            end = Offset(size.width, size.height),
                            strokeWidth = strokeWidth
                        )
                        drawLine(
                            color = Color(0xFF00D9FF),
                            start = Offset(size.width, size.height),
                            end = Offset(size.width - cornerRadius, size.height),
                            strokeWidth = strokeWidth
                        )
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════
// UTILITY FUNCTIONS
// ══════════════════════════════════════════════════════════════════

data class PasswordStrength(
    val score: Int, // 0-4
    val label: String,
    val color: Color,
    val percentage: Float
)

fun calculatePasswordStrength(password: String): PasswordStrength {
    if (password.isEmpty()) {
        return PasswordStrength(0, "Enter password", Color(0xFF64748B), 0f)
    }

    var score = 0

    // Length check
    when {
        password.length >= 12 -> score += 2
        password.length >= 8 -> score += 1
    }

    // Character variety
    if (password.any { it.isUpperCase() }) score++
    if (password.any { it.isLowerCase() }) score++
    if (password.any { it.isDigit() }) score++
    if (password.any { !it.isLetterOrDigit() }) score++

    // Map score to strength level (max 4)
    val finalScore = minOf(score, 4)

    return when (finalScore) {
        0, 1 -> PasswordStrength(1, "Weak", Color(0xFFEF4444), 0.25f)
        2 -> PasswordStrength(2, "Fair", Color(0xFFF59E0B), 0.5f)
        3 -> PasswordStrength(3, "Good", Color(0xFF3B82F6), 0.75f)
        else -> PasswordStrength(4, "Strong", Color(0xFF10B981), 1f)
    }
}

fun validateRegistration(authState: AuthState): String? {
    return when {
        authState.fullName.isEmpty() -> "Full name is required"
        authState.email.isEmpty() -> "Email is required"
        !android.util.Patterns.EMAIL_ADDRESS.matcher(authState.email).matches() -> "Invalid email format"
        authState.phoneNumber.isEmpty() -> "Phone number is required"
        authState.password.isEmpty() -> "Password is required"
        authState.password.length < 8 -> "Password must be at least 8 characters"
        authState.confirmPassword.isEmpty() -> "Please confirm your password"
        authState.password != authState.confirmPassword -> "Passwords do not match"
        else -> null
    }
}

fun generateDeviceId(context: android.content.Context): String {
    val deviceInfo = android.os.Build.MODEL + android.os.Build.MANUFACTURER
    return "AEN-${deviceInfo.hashCode().toString(16).take(8).uppercase()}"
}

// Visual-only biometric effect - NO GlobalScope!
// Caller must pass scope from rememberCoroutineScope()
fun runBiometricEffect(
    scope: kotlinx.coroutines.CoroutineScope,
    onResult: (Boolean) -> Unit
) {
    scope.launch {
        delay(2000)
        onResult(true)
    }
}

fun checkEmailVerificationStatus(token: String): Boolean {
    // Simulate checking if email link was clicked
    // In real app: make API call to check verification status
    // For demo purposes, return false (user hasn't clicked yet)
    return false
}