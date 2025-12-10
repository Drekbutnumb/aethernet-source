package com.aethernet.core

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber


/**
 * Comprehensive device capabilities and hardware detection system.
 * ENHANCED with full support for messaging module and dynamic performance adaptation.
 * Maintains backward compatibility while adding advanced animation and rendering capabilities.
 */
object DeviceCapabilitiesManager {

    private const val PREFS_NAME = "aethernet_device_profile"
    private const val KEY_PROFILE_JSON = "device_profile_json"
    private const val KEY_PROFILE_VERSION = "device_profile_version"
    private const val CURRENT_PROFILE_VERSION = 3 // Incremented for new features

    private lateinit var prefs: SharedPreferences
    private var _currentProfile: DeviceProfile? = null

    // Dynamic State Monitoring
    private val _dynamicState = MutableStateFlow(DynamicPerformanceState())
    val dynamicState: StateFlow<DynamicPerformanceState> = _dynamicState.asStateFlow()
    private var isReceiverRegistered = false
    private var thermalManager: Any? = null
    private var powerReceiver: BroadcastReceiver? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private var contextRef: WeakReference<Context>? = null

    /**
     * Enhanced DeviceProfile with all parameters needed by messaging and other modules
     */
    @Serializable
    data class DeviceProfile(
        // Core capabilities (existing)
        val performanceTier: PerformanceTier,
        val supportsAnimations: Boolean,
        val supportsBlur: Boolean,
        val supportsHaptics: Boolean,
        val maxMemoryMB: Int,
        val availableProcessors: Int,
        val deviceModel: String,
        val androidVersion: String,
        val screenDensity: Float,
        val glesVersion: Float,
        val gpuRenderer: String,
        val refreshRate: Float,

        // NEW: Animation and rendering capabilities for messaging module
        val supportsComplexAnimations: Boolean,
        val maxParticleCount: Int,
        val animationFrameRate: Int,
        val enableShadows: Boolean,
        val enableParallax: Boolean,
        val supportsBiometrics: Boolean,

        // NEW: Tier alias for simpler access
        val tier: PerformanceTier // Alias to performanceTier for messaging module compatibility
    ) {
        companion object {
            /**
             * Create a default low-spec profile for testing or fallback
             */
            fun createLowSpecProfile(): DeviceProfile {
                return DeviceProfile(
                    performanceTier = PerformanceTier.LOW,
                    supportsAnimations = false,
                    supportsBlur = false,
                    supportsHaptics = true,
                    maxMemoryMB = 2048,
                    availableProcessors = 4,
                    deviceModel = "Generic Device",
                    androidVersion = "6.0",
                    screenDensity = 2.0f,
                    glesVersion = 2.0f,
                    gpuRenderer = "Unknown",
                    refreshRate = 60f,
                    supportsComplexAnimations = false,
                    maxParticleCount = 0,
                    animationFrameRate = 30,
                    enableShadows = false,
                    enableParallax = false,
                    supportsBiometrics = false,
                    tier = PerformanceTier.LOW
                )
            }
        }
    }

    enum class PerformanceTier {
        HIGH,    // High-end flagship devices
        MEDIUM,  // Mid-range devices
        LOW      // Budget or older devices
    }

    data class DynamicPerformanceState(
        val isPowerSaving: Boolean = false,
        val thermalStatus: ThermalStatus = ThermalStatus.NONE,
        val availableMemoryMB: Int = 0,
        val batteryLevel: Float = 1.0f
    )

    enum class ThermalStatus {
        NONE,      // Normal temperature
        LIGHT,     // Slightly warm
        MODERATE,  // Warm, may throttle
        SEVERE,    // Hot, will throttle
        CRITICAL   // Emergency throttling
    }

    /**
     * Main entry point - gets cached, saved, or newly-detected profile
     */
    fun getCurrentProfile(context: Context): DeviceProfile {
        _currentProfile?.let { return it }

        initialize(context)

        val loadedProfile = loadProfile()
        if (loadedProfile != null && prefs.getInt(KEY_PROFILE_VERSION, 0) == CURRENT_PROFILE_VERSION) {
            _currentProfile = loadedProfile
            return _currentProfile ?: throw IllegalStateException("Profile not initialized")
        }

        return detectAndSaveProfile(context)
    }

    /**
     * Force a new hardware scan and save the results
     */
    fun runHardwareScanAndSave(context: Context): DeviceProfile {
        initialize(context)
        return detectAndSaveProfile(context)
    }

    /**
     * Start monitoring dynamic performance states
     */
    fun startDynamicMonitoring(context: Context) {
        if (isReceiverRegistered) return
        initialize(context)
        contextRef = WeakReference(context)

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        _dynamicState.update { it.copy(isPowerSaving = powerManager.isPowerSaveMode) }

        // Register for power save changes
        powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                _dynamicState.update { it.copy(isPowerSaving = powerManager.isPowerSaveMode) }
            }
        }
        context.registerReceiver(powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))

        // Register for battery changes
        batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent?.let {
                    val level = it.getIntExtra("level", 100)
                    val scale = it.getIntExtra("scale", 100)
                    val batteryPct = level / scale.toFloat()
                    _dynamicState.update { state -> state.copy(batteryLevel = batteryPct) }
                }
            }
        }
        context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        // Register for thermal changes (API 30+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            registerThermalListener(context, powerManager)
        }

        // Monitor available memory
        updateAvailableMemory(context)

        isReceiverRegistered = true
    }

    /**
     * Stop monitoring and unregister receivers
     */
    fun stopDynamicMonitoring() {
        contextRef?.get()?.let { context ->
            powerReceiver?.let { context.unregisterReceiver(it) }
            batteryReceiver?.let { context.unregisterReceiver(it) }
        }
        powerReceiver = null
        batteryReceiver = null
        contextRef = null
        isReceiverRegistered = false
    }

    /**
     * Get adjusted performance tier based on dynamic state
     */
    fun getAdjustedPerformanceTier(baseProfile: DeviceProfile): PerformanceTier {
        val dynamicState = _dynamicState.value

        // Downgrade tier if in power saving or thermal throttling
        return when {
            dynamicState.isPowerSaving -> PerformanceTier.LOW
            dynamicState.thermalStatus >= ThermalStatus.MODERATE -> {
                when (baseProfile.performanceTier) {
                    PerformanceTier.HIGH -> PerformanceTier.MEDIUM
                    else -> PerformanceTier.LOW
                }
            }
            dynamicState.batteryLevel < 0.15f -> PerformanceTier.LOW
            dynamicState.availableMemoryMB < 512 -> PerformanceTier.LOW
            else -> baseProfile.performanceTier
        }
    }

    /**
     * Get dynamic particle count based on current performance state
     */
    fun getDynamicParticleCount(baseProfile: DeviceProfile): Int {
        val adjustedTier = getAdjustedPerformanceTier(baseProfile)
        val dynamicState = _dynamicState.value

        return when (adjustedTier) {
            PerformanceTier.HIGH -> {
                when {
                    dynamicState.thermalStatus >= ThermalStatus.LIGHT -> 20
                    else -> baseProfile.maxParticleCount
                }
            }
            PerformanceTier.MEDIUM -> {
                when {
                    dynamicState.thermalStatus >= ThermalStatus.LIGHT -> 10
                    else -> baseProfile.maxParticleCount
                }
            }
            PerformanceTier.LOW -> 0
        }
    }

    /**
     * Check if complex animations should be enabled based on current state
     */
    fun shouldEnableComplexAnimations(baseProfile: DeviceProfile): Boolean {
        val dynamicState = _dynamicState.value
        return baseProfile.supportsComplexAnimations &&
                !dynamicState.isPowerSaving &&
                dynamicState.thermalStatus < ThermalStatus.MODERATE &&
                dynamicState.batteryLevel > 0.20f
    }

    // --- INTERNAL FUNCTIONS ---

    private fun initialize(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun saveProfile(profile: DeviceProfile) {
        _currentProfile = profile
        val jsonString = Json.encodeToString(profile)
        prefs.edit()
            .putString(KEY_PROFILE_JSON, jsonString)
            .putInt(KEY_PROFILE_VERSION, CURRENT_PROFILE_VERSION)
            .apply()
    }

    private fun loadProfile(): DeviceProfile? {
        val jsonString = prefs.getString(KEY_PROFILE_JSON, null) ?: return null
        return try {
            Json.decodeFromString<DeviceProfile>(jsonString)
        } catch (e: Exception) {
            null
        }
    }

    private fun detectAndSaveProfile(context: Context): DeviceProfile {
        // Standard Detections
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return DeviceProfile.createLowSpecProfile()
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val maxMemoryMB = (memInfo.totalMem / 1048576L).toInt()
        val availableProcessors = Runtime.getRuntime().availableProcessors()
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
        val androidVersion = Build.VERSION.RELEASE
        val screenDensity = context.resources.displayMetrics.density

        // GPU / GLES Detection
        val glesVersion = getGlesVersion(activityManager)
        val gpuRenderer = getGpuRenderer()

        // Refresh Rate Detection
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            ?: return DeviceProfile.createLowSpecProfile()
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
        val refreshRate = display?.refreshRate ?: 60f

        // Biometrics Detection
        val supportsBiometrics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

        // Calculate Performance Tier
        val tier = calculatePerformanceTier(maxMemoryMB, availableProcessors, glesVersion, refreshRate)

        // Calculate animation and rendering capabilities based on tier
        val supportsAnimations = tier != PerformanceTier.LOW
        val supportsBlur = tier != PerformanceTier.LOW && glesVersion >= 3.0f
        val supportsComplexAnimations = tier == PerformanceTier.HIGH ||
                (tier == PerformanceTier.MEDIUM && glesVersion >= 3.1f)

        // Calculate particle count based on tier and hardware
        val maxParticleCount = when (tier) {
            PerformanceTier.HIGH -> if (refreshRate >= 90f) 50 else 30
            PerformanceTier.MEDIUM -> if (availableProcessors >= 6) 20 else 15
            PerformanceTier.LOW -> 0
        }

        // Calculate target frame rate
        val animationFrameRate = when {
            refreshRate >= 120f && tier == PerformanceTier.HIGH -> 120
            refreshRate >= 90f && tier != PerformanceTier.LOW -> 90
            tier == PerformanceTier.HIGH -> 60
            tier == PerformanceTier.MEDIUM -> 30
            else -> 24
        }

        // Shadows and parallax based on GPU capabilities
        val enableShadows = tier != PerformanceTier.LOW && glesVersion >= 3.0f
        val enableParallax = tier == PerformanceTier.HIGH && glesVersion >= 3.2f

        val profile = DeviceProfile(
            performanceTier = tier,
            supportsAnimations = supportsAnimations,
            supportsBlur = supportsBlur,
            supportsHaptics = true,
            maxMemoryMB = maxMemoryMB,
            availableProcessors = availableProcessors,
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            screenDensity = screenDensity,
            glesVersion = glesVersion,
            gpuRenderer = gpuRenderer,
            refreshRate = refreshRate,
            supportsComplexAnimations = supportsComplexAnimations,
            maxParticleCount = maxParticleCount,
            animationFrameRate = animationFrameRate,
            enableShadows = enableShadows,
            enableParallax = enableParallax,
            supportsBiometrics = supportsBiometrics,
            tier = tier
        )

        saveProfile(profile)
        return profile
    }

    private fun getGlesVersion(activityManager: ActivityManager): Float {
        return try {
            val configInfo = activityManager.deviceConfigurationInfo
            val majorVersion = configInfo.glEsVersion.toInt() shr 16
            val minorVersion = configInfo.glEsVersion.toInt() and 0xFFFF
            "$majorVersion.$minorVersion".toFloat()
        } catch (e: Exception) {
            2.0f
        }
    }

    private fun getGpuRenderer(): String {
        try {
            val egl = EGLContext.getEGL() as? EGL10 ?: return "Unknown"
            val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            egl.eglInitialize(display, IntArray(2))

            val config = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            egl.eglChooseConfig(display, intArrayOf(EGL10.EGL_NONE), config, 1, numConfig)

            val context = egl.eglCreateContext(display, config[0], EGL10.EGL_NO_CONTEXT, null)
            egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, context)

            val renderer = egl.eglQueryString(display, 0x1F01) // GL_RENDERER

            egl.eglDestroyContext(display, context)
            egl.eglTerminate(display)

            return renderer ?: "Unknown"
        } catch (e: Exception) {
            return "Unknown"
        }
    }

    private fun calculatePerformanceTier(
        maxMemoryMB: Int,
        cores: Int,
        glesVersion: Float,
        refreshRate: Float
    ): PerformanceTier {
        // Score-based tier calculation for more nuanced detection
        var score = 0

        // Memory scoring
        score += when {
            maxMemoryMB >= 8000 -> 3
            maxMemoryMB >= 6000 -> 2
            maxMemoryMB >= 4000 -> 1
            else -> 0
        }

        // CPU scoring
        score += when {
            cores >= 8 -> 3
            cores >= 6 -> 2
            cores >= 4 -> 1
            else -> 0
        }

        // GPU scoring
        score += when {
            glesVersion >= 3.2f -> 3
            glesVersion >= 3.1f -> 2
            glesVersion >= 3.0f -> 1
            else -> 0
        }

        // Display scoring
        score += when {
            refreshRate >= 120f -> 3
            refreshRate >= 90f -> 2
            refreshRate >= 60f -> 1
            else -> 0
        }

        // Determine tier based on total score
        return when {
            score >= 10 -> PerformanceTier.HIGH
            score >= 5 -> PerformanceTier.MEDIUM
            else -> PerformanceTier.LOW
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun registerThermalListener(context: Context, powerManager: PowerManager) {
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            val newStatus = when (status) {
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatus.LIGHT
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatus.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalStatus.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL -> ThermalStatus.CRITICAL
                else -> ThermalStatus.NONE
            }
            _dynamicState.update { it.copy(thermalStatus = newStatus) }
        }
        powerManager.addThermalStatusListener(context.mainExecutor, listener)
    }

    private fun updateAvailableMemory(context: Context) {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val availableMB = (memInfo.availMem / 1048576L).toInt()
        _dynamicState.update { it.copy(availableMemoryMB = availableMB) }
    }

    /**
     * Get performance recommendations based on profile
     */
    fun getPerformanceRecommendations(profile: DeviceProfile): List<String> {
        return buildList {
            add("Performance Tier: ${profile.performanceTier.name}")

            when (profile.performanceTier) {
                PerformanceTier.HIGH -> {
                    add("✓ Maximum visual effects enabled")
                    add("✓ Real-time blur and advanced shaders")
                    add("✓ ${profile.animationFrameRate} FPS animations")
                    add("✓ Up to ${profile.maxParticleCount} particles")
                    if (profile.enableParallax) add("✓ Parallax effects enabled")
                    if (profile.enableShadows) add("✓ Dynamic shadows enabled")
                }
                PerformanceTier.MEDIUM -> {
                    add("• Balanced performance settings")
                    add("• Standard animations at ${profile.animationFrameRate} FPS")
                    add("• Up to ${profile.maxParticleCount} particles")
                    add("• Optimized visual effects")
                    if (profile.enableShadows) add("• Basic shadows enabled")
                }
                PerformanceTier.LOW -> {
                    add("⚡ Battery-optimized mode")
                    add("⚡ Essential animations only")
                    add("⚡ Simplified visual effects")
                    add("⚡ Maximum battery life")
                }
            }

            add("")
            add("Hardware: ${profile.deviceModel}")
            add("Memory: ${profile.maxMemoryMB}MB")
            add("CPU Cores: ${profile.availableProcessors}")
            add("GPU: ${profile.gpuRenderer}")
            add("OpenGL ES: ${profile.glesVersion}")
            add("Display: ${profile.refreshRate.toInt()}Hz")
            add("Android ${profile.androidVersion}")
        }
    }

    /**
     * Check if a specific feature should be enabled
     */
    fun isFeatureEnabled(feature: String, profile: DeviceProfile): Boolean {
        val dynamicState = _dynamicState.value

        // Disable everything in power save mode except essentials
        if (dynamicState.isPowerSaving) {
            return when (feature) {
                "basic_animations" -> true
                "haptics" -> profile.supportsHaptics
                else -> false
            }
        }

        // Check thermal throttling
        if (dynamicState.thermalStatus >= ThermalStatus.SEVERE) {
            return when (feature) {
                "basic_animations" -> true
                else -> false
            }
        }

        // Normal feature checks
        return when (feature) {
            "animations" -> profile.supportsAnimations
            "complex_animations" -> profile.supportsComplexAnimations
            "blur" -> profile.supportsBlur
            "particles" -> profile.maxParticleCount > 0
            "shadows" -> profile.enableShadows
            "parallax" -> profile.enableParallax
            "haptics" -> profile.supportsHaptics
            "biometrics" -> profile.supportsBiometrics
            else -> false
        }
    }

    private fun validateStateTransition(from: Any, to: Any): Boolean {
        Timber.d("State transition: $from -> $to")
        return true
    }

    private fun ensureInitialized() {
        require(::prefs.isInitialized) { "prefs not initialized" }
    }
}

/**
 * Extension functions for easier access
 */
fun DeviceCapabilitiesManager.DeviceProfile.canRenderParticles(): Boolean =
    maxParticleCount > 0

fun DeviceCapabilitiesManager.DeviceProfile.shouldReduceAnimations(): Boolean =
    animationFrameRate < 30 || !supportsAnimations

fun DeviceCapabilitiesManager.DeviceProfile.isHighEnd(): Boolean =
    performanceTier == DeviceCapabilitiesManager.PerformanceTier.HIGH

fun DeviceCapabilitiesManager.DeviceProfile.isMidRange(): Boolean =
    performanceTier == DeviceCapabilitiesManager.PerformanceTier.MEDIUM

fun DeviceCapabilitiesManager.DeviceProfile.isLowEnd(): Boolean =
    performanceTier == DeviceCapabilitiesManager.PerformanceTier.LOW