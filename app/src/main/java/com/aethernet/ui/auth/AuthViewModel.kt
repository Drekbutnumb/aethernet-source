package com.aethernet.ui.auth

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aethernet.auth.data.local.OfflineSession
import com.aethernet.auth.data.local.SessionLocalDataSource
import com.aethernet.auth.domain.repositories.AuthRepository
import com.aethernet.auth.domain.repositories.EmailVerificationRepository
import com.aethernet.auth.domain.repositories.ForgotPasswordRepository
import com.aethernet.auth.domain.repositories.RegistrationRepository
import com.aethernet.auth.domain.repositories.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * AUTH VIEW MODEL - Hilt Injected
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages authentication state and coordinates between UI and repositories.
 * Uses Hilt for dependency injection - consistent with rest of app architecture.
 * 
 * Responsibilities:
 * - Manage authentication state
 * - Coordinate between UI and repositories
 * - Handle navigation flow between auth steps
 * - Manage loading states and errors
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val registrationRepository: RegistrationRepository,
    private val emailVerificationRepository: EmailVerificationRepository,
    private val forgotPasswordRepository: ForgotPasswordRepository,
    private val sessionRepository: SessionRepository,
    private val sessionLocalDataSource: SessionLocalDataSource
) : ViewModel() {

    // ═══════════════════════════════════════════════════════════════════════════
    // STATE MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    private val _authState = MutableStateFlow(AuthState())
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    // ═══════════════════════════════════════════════════════════════════════════
    // ORCHESTRATION FUNCTIONS - LOGIN (Offline-First)
    // ═══════════════════════════════════════════════════════════════════════════

    fun onLogin() {
        viewModelScope.launch {
            setLoading(true)
            clearError()

            try {
                // Step 1: Try online login
                val result = authRepository.login(
                    _authState.value.email,
                    _authState.value.password
                )

                result.fold(
                    onSuccess = { response ->
                        // Success - navigate
                        navigateToStep(AuthStep.BiometricSetup)
                    },
                    onFailure = { error ->
                        // Step 2: Fallback to offline
                        val offlineResult = authRepository.validateOfflineLogin(
                            _authState.value.email,
                            _authState.value.password
                        )

                        offlineResult.fold(
                            onSuccess = { navigateToStep(AuthStep.BiometricSetup) },
                            onFailure = { setError("Login failed: ${error.message}") }
                        )
                    }
                )
            } catch (e: Exception) {
                setError("Error: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ORCHESTRATION FUNCTIONS - REGISTRATION (Online-Only)
    // ═══════════════════════════════════════════════════════════════════════════

    fun onRegister() {
        println("🔴 onRegister() CALLED")
        viewModelScope.launch {
            println("🔴 onRegister() coroutine started")
            setLoading(true)
            clearError()

            try {
                if (!isNetworkAvailable()) {
                    setError("Registration requires an internet connection.")
                    setLoading(false)
                    return@launch
                }

                val result = registrationRepository.register(
                    fullName = _authState.value.fullName,
                    username = _authState.value.username,
                    email = _authState.value.email,
                    phoneNumber = _authState.value.phoneNumber,
                    password = _authState.value.password,
                    deviceId = _authState.value.deviceId
                )

                result.fold(
                    onSuccess = { response ->
                        println("🔴 Registration SUCCESS - Token: ${response.verificationToken}")
                        _authState.update { it.copy(verificationToken = response.verificationToken) }
                        println("🔴 About to call startVerificationPolling()")
                        startVerificationPolling()
                        println("🔴 startVerificationPolling() called")
                    },
                    onFailure = { error ->
                        println("🔴 Registration FAILED: ${error.message}")
                        setError("Registration failed: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                println("🔴 Registration EXCEPTION: ${e.message}")
                setError("Registration error: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    fun startVerificationPolling() {
        println("🔍 startVerificationPolling() CALLED")
        viewModelScope.launch {
            println("🔍 Polling coroutine STARTED - Token: ${_authState.value.verificationToken}")
            var attempts = 0
            val maxAttempts = 60

            while (attempts < maxAttempts && _authState.value.verificationAttempts < maxAttempts) {
                println("🔍 Poll attempt $attempts")
                delay(5000)

                try {
                    val result = emailVerificationRepository.checkStatus(_authState.value.verificationToken)

                    result.fold(
                        onSuccess = { isVerified ->
                            println("🔍 Check result: isVerified=$isVerified")
                            if (isVerified) {
                                println("🎉 EMAIL VERIFIED! Navigating to WelcomeBurst")
                                _authState.update { it.copy(verificationAttempts = it.verificationAttempts + 1) }

                                sessionRepository.saveOfflineSession(
                                    OfflineSession(
                                        email = _authState.value.email,
                                        username = _authState.value.username,
                                        passwordHash = sessionLocalDataSource.hashPassword(_authState.value.password),
                                        lastSyncTimestamp = System.currentTimeMillis(),
                                        userId = null
                                    )
                                )

                                navigateToStep(AuthStep.WelcomeBurst)
                                return@launch
                            }
                        },
                        onFailure = { error ->
                            println("🔍 Check FAILED: ${error.message}")
                        }
                    )

                } catch (e: Exception) {
                    println("🔍 Exception during check: ${e.message}")
                }

                attempts++
            }

            println("🔍 Polling ended after $attempts attempts")
            if (_authState.value.verificationAttempts >= maxAttempts) {
                setError("Email verification timed out. Please try resending the email.")
            }
        }
    }

    fun onResendEmail() {
        viewModelScope.launch {
            // Check cooldown
            if (_authState.value.resendCountdown > 0) {
                return@launch
            }

            setLoading(true)
            clearError()

            try {
                val result = emailVerificationRepository.resendEmail(_authState.value.email)

                result.fold(
                    onSuccess = {
                        startResendCooldown()
                    },
                    onFailure = { error ->
                        setError("Failed to resend email: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                setError("Error: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun startResendCooldown() {
        viewModelScope.launch {
            _authState.update { it.copy(resendCountdown = 60) }

            repeat(60) {
                delay(1000)
                _authState.update { it.copy(resendCountdown = it.resendCountdown - 1) }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ORCHESTRATION FUNCTIONS - FORGOT PASSWORD (Online-Only)
    // ═══════════════════════════════════════════════════════════════════════════

    fun onForgotPassword() {
        viewModelScope.launch {
            setLoading(true)
            clearError()

            try {
                if (!isNetworkAvailable()) {
                    setError("Password reset requires an internet connection.")
                    setLoading(false)
                    return@launch
                }

                val result = forgotPasswordRepository.sendResetRequest(_authState.value.email)

                result.fold(
                    onSuccess = {
                        // Navigate to verification or show success message
                        setError(null)
                    },
                    onFailure = { error ->
                        setError("Error: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                setError("Error: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    fun onResetPassword(newPassword: String) {
        viewModelScope.launch {
            setLoading(true)
            clearError()

            try {
                val result = forgotPasswordRepository.resetPassword(
                    token = _authState.value.verificationToken,
                    newPassword = newPassword
                )

                result.fold(
                    onSuccess = {
                        navigateToStep(AuthStep.Login)
                    },
                    onFailure = { error ->
                        setError("Error: ${error.message}")
                    }
                )
            } catch (e: Exception) {
                setError("Error: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // ORCHESTRATION FUNCTIONS - BIOMETRIC (Visual Only)
    // ═══════════════════════════════════════════════════════════════════════════

    fun onBiometricFinish(success: Boolean) {
        if (success) {
            navigateToStep(AuthStep.SecurityHardening)

            // Start automatic progression to main app
            viewModelScope.launch {
                delay(2000)
                // TODO(NAVIGATION): Navigate to main app
                // navController.navigate("main_screen") { popUpTo("auth") { inclusive = true } }
            }
        } else {
            setError("Biometric authentication failed")
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // NETWORK CONNECTIVITY CHECK
    // ═══════════════════════════════════════════════════════════════════════════

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // STATE UPDATE FUNCTIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun updateEmail(email: String) {
        _authState.update { it.copy(email = email) }
    }

    fun updatePassword(password: String) {
        _authState.update { it.copy(password = password) }
    }

    fun updateUsername(username: String) {
        _authState.update { it.copy(username = username) }
    }

    fun updateFullName(fullName: String) {
        _authState.update { it.copy(fullName = fullName) }
    }

    fun updatePhoneNumber(phoneNumber: String) {
        _authState.update { it.copy(phoneNumber = phoneNumber) }
    }

    fun updateConfirmPassword(confirmPassword: String) {
        _authState.update { it.copy(confirmPassword = confirmPassword) }
    }

    fun updateDeviceId(deviceId: String) {
        _authState.update { it.copy(deviceId = deviceId) }
    }

    fun updateSecurityQuestion1(question: String) {
        _authState.update { it.copy(securityQuestion1 = question) }
    }

    fun updateSecurityAnswer1(answer: String) {
        _authState.update { it.copy(securityAnswer1 = answer) }
    }

    fun updateSecurityQuestion2(question: String) {
        _authState.update { it.copy(securityQuestion2 = question) }
    }

    fun updateSecurityAnswer2(answer: String) {
        _authState.update { it.copy(securityAnswer2 = answer) }
    }

    fun navigateToStep(step: AuthStep) {
        _authState.update { it.copy(currentStep = step) }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        _authState.update { it.copy(biometricEnabled = enabled) }
    }

    fun setLoading(loading: Boolean) {
        _authState.update { it.copy(isLoading = loading) }
    }

    fun setError(message: String?) {
        _authState.update { it.copy(error = message) }
    }

    fun clearError() {
        _authState.update { it.copy(error = null) }
    }

    fun setFieldError(field: String, message: String) {
        _authState.update {
            it.copy(fieldErrors = it.fieldErrors + (field to message))
        }
    }

    fun clearFieldError(field: String) {
        _authState.update {
            it.copy(fieldErrors = it.fieldErrors - field)
        }
    }

    fun clearAllFieldErrors() {
        _authState.update { it.copy(fieldErrors = emptyMap()) }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SESSION MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    fun saveOfflineSession() {
        viewModelScope.launch {
            try {
                sessionRepository.saveOfflineSession(
                    OfflineSession(
                        email = _authState.value.email,
                        username = _authState.value.username,
                        passwordHash = sessionLocalDataSource.hashPassword(_authState.value.password),
                        lastSyncTimestamp = System.currentTimeMillis(),
                        userId = null
                    )
                )
            } catch (e: Exception) {
                setError("Failed to save offline session: ${e.message}")
            }
        }
    }

    fun syncSessionWithBackend() {
        viewModelScope.launch {
            if (!isNetworkAvailable()) return@launch

            try {
                // TODO(API): sessionRepository.syncSession()
            } catch (e: Exception) {
                // Silent fail - session will sync later
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// AUTH STATE DATA CLASS
// ═══════════════════════════════════════════════════════════════════════════════

data class AuthState(
    val currentStep: AuthStep = AuthStep.Login,
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val fullName: String = "",
    val username: String = "",
    val phoneNumber: String = "",
    val deviceId: String = "",
    val securityQuestion1: String = "",
    val securityAnswer1: String = "",
    val securityQuestion2: String = "",
    val securityAnswer2: String = "",
    val verificationToken: String = "",
    val isLoading: Boolean = false,
    val isVerifying: Boolean = false,
    val error: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val biometricEnabled: Boolean = false,
    val resendCountdown: Int = 0,
    val verificationAttempts: Int = 0
)

// ═══════════════════════════════════════════════════════════════════════════════
// AUTH STEP SEALED CLASS
// ═══════════════════════════════════════════════════════════════════════════════

sealed class AuthStep {
    object Login : AuthStep()
    object Registration : AuthStep()
    object AccountProvisioning : AuthStep()
    object SecurityQuestions : AuthStep()
    object SecurityHardening : AuthStep()
    object BiometricSetup : AuthStep()
    object EmailVerification : AuthStep()
    object WelcomeBurst : AuthStep()
    object ForgotPassword : AuthStep()
}
