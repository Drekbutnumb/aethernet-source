package com.aethernet.gateway

import android.content.Context
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.aethernet.network.monitoring.TelemetryPipeline
import kotlinx.coroutines.*
import timber.log.Timber
import java.lang.reflect.Method
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hotspot Controller - Manages programmatic hotspot control
 *
 * Supports:
 * - Android O+ (API 26+): LocalOnlyHotspot API
 * - Legacy devices: Reflection-based hotspot control
 * - Full state management and error handling
 */
@Singleton
class HotspotController @Inject constructor(
    private val context: Context,
    private val telemetry: TelemetryPipeline
) {
    private val wifiManager: WifiManager? = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @Volatile
    private var isHotspotActive = false

    @Volatile
    private var localOnlyHotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * Enable hotspot with SSID and password
     * Uses reflection for legacy devices, LocalOnlyHotspot for modern devices
     */
    suspend fun enableHotspot(ssid: String = "AetherNet", password: String = generateHotspotPassword()): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (wifiManager == null) {
                    Timber.e("WifiManager is null, cannot enable hotspot")
                    return@withContext false
                }

                // For Android O+ (API 26+), use LocalOnlyHotspot
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    return@withContext enableLocalOnlyHotspot()
                }

                // For legacy devices, use reflection
                val success = enableHotspotLegacy(ssid, password)

                if (success) {
                    isHotspotActive = true
                    telemetry.recordEvent("hotspot_enabled", mapOf(
                        "ssid" to ssid,
                        "method" to "legacy"
                    ))
                    Timber.i("Hotspot enabled successfully: $ssid")
                } else {
                    telemetry.recordEvent("hotspot_failed", mapOf(
                        "reason" to "legacy_api_failed"
                    ))
                    Timber.w("Failed to enable hotspot via legacy API")
                }

                success
            } catch (e: SecurityException) {
                Timber.e(e, "Security exception enabling hotspot - missing permissions")
                telemetry.recordEvent("hotspot_failed", mapOf(
                    "error" to "security_exception",
                    "message" to e.message.orEmpty()
                ))
                false
            } catch (e: Exception) {
                Timber.e(e, "Failed to enable hotspot")
                telemetry.recordEvent("hotspot_failed", mapOf(
                    "error" to e.javaClass.simpleName,
                    "message" to e.message.orEmpty()
                ))
                false
            }
        }
    }

    private fun generateHotspotPassword(): String {
        val bytes = ByteArray(18)
        java.security.SecureRandom().nextBytes(bytes)
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /**
     * Disable hotspot
     */
    suspend fun disableHotspot(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (wifiManager == null) {
                    return@withContext false
                }

                // Close LocalOnlyHotspot reservation if active
                localOnlyHotspotReservation?.close()
                localOnlyHotspotReservation = null

                // For legacy devices, use reflection
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    disableHotspotLegacy()
                }

                isHotspotActive = false
                telemetry.recordEvent("hotspot_disabled", emptyMap())
                Timber.i("Hotspot disabled successfully")
                true
            } catch (e: Exception) {
                Timber.e(e, "Failed to disable hotspot")
                false
            }
        }
    }

    /**
     * Check if hotspot is currently enabled
     */
    fun isHotspotEnabled(): Boolean = isHotspotActive

    /**
     * Enable LocalOnlyHotspot (Android O+)
     * This creates a temporary hotspot for local communication only
     */
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun enableLocalOnlyHotspot(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (wifiManager == null) {
                    Timber.e("WifiManager is null")
                    return@withContext false
                }

                // Close existing reservation if any
                localOnlyHotspotReservation?.close()

                val deferred = CompletableDeferred<Boolean>()

                wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                        localOnlyHotspotReservation = reservation
                        isHotspotActive = true

                        val config = reservation?.wifiConfiguration
                        val ssid = config?.SSID ?: "unknown"
                        val password = config?.preSharedKey ?: "unknown"

                        telemetry.recordEvent("hotspot_enabled", mapOf(
                            "ssid" to ssid,
                            "method" to "local_only",
                            "api_level" to Build.VERSION.SDK_INT.toString()
                        ))

                        Timber.i("LocalOnlyHotspot started: SSID=$ssid")
                        deferred.complete(true)
                    }

                    override fun onStopped() {
                        localOnlyHotspotReservation = null
                        isHotspotActive = false

                        telemetry.recordEvent("hotspot_stopped", mapOf(
                            "reason" to "callback_stopped"
                        ))

                        Timber.i("LocalOnlyHotspot stopped")
                        if (!deferred.isCompleted) {
                            deferred.complete(false)
                        }
                    }

                    override fun onFailed(reason: Int) {
                        localOnlyHotspotReservation = null
                        isHotspotActive = false

                        val reasonStr = when (reason) {
                            ERROR_GENERIC -> "ERROR_GENERIC"
                            ERROR_INCOMPATIBLE_MODE -> "ERROR_INCOMPATIBLE_MODE"
                            ERROR_TETHERING_DISALLOWED -> "ERROR_TETHERING_DISALLOWED"
                            ERROR_NO_CHANNEL -> "ERROR_NO_CHANNEL"
                            else -> "UNKNOWN_ERROR_$reason"
                        }

                        telemetry.recordEvent("hotspot_failed", mapOf(
                            "reason" to reasonStr,
                            "error_code" to reason.toString()
                        ))

                        Timber.e("LocalOnlyHotspot failed: $reasonStr")
                        deferred.complete(false)
                    }
                }, null)

                // Wait for callback with timeout
                withTimeoutOrNull(10000) {
                    deferred.await()
                } ?: run {
                    Timber.e("LocalOnlyHotspot timed out")
                    telemetry.recordEvent("hotspot_failed", mapOf("reason" to "timeout"))
                    false
                }

            } catch (e: SecurityException) {
                Timber.e(e, "Security exception enabling LocalOnlyHotspot")
                telemetry.recordEvent("hotspot_failed", mapOf(
                    "error" to "security_exception"
                ))
                false
            } catch (e: Exception) {
                Timber.e(e, "Failed to enable LocalOnlyHotspot")
                telemetry.recordEvent("hotspot_failed", mapOf(
                    "error" to e.javaClass.simpleName
                ))
                false
            }
        }
    }

    /**
     * Enable hotspot using reflection (for legacy devices pre-Android O)
     */
    private fun enableHotspotLegacy(ssid: String, password: String): Boolean {
        return try {
            val manager = wifiManager ?: return false
            
            val wifiConfig = WifiConfiguration().apply {
                SSID = ssid
                preSharedKey = password
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
                allowedAuthAlgorithms.set(WifiConfiguration.AuthAlgorithm.OPEN)
            }

            val method: Method = manager.javaClass.getMethod(
                "setWifiApEnabled",
                WifiConfiguration::class.java,
                Boolean::class.javaPrimitiveType
            )

            method.invoke(manager, wifiConfig, true) as Boolean
        } catch (e: Exception) {
            Timber.e(e, "Reflection-based hotspot enable failed")
            false
        }
    }

    /**
     * Disable hotspot using reflection (for legacy devices)
     */
    private fun disableHotspotLegacy(): Boolean {
        return try {
            val manager = wifiManager ?: return false
            
            val method: Method = manager.javaClass.getMethod(
                "setWifiApEnabled",
                WifiConfiguration::class.java,
                Boolean::class.javaPrimitiveType
            )

            method.invoke(manager, null, false) as Boolean
        } catch (e: Exception) {
            Timber.e(e, "Reflection-based hotspot disable failed")
            false
        }
    }

    /**
     * Get current hotspot configuration (if available)
     */
    fun getHotspotConfig(): HotspotConfig? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            localOnlyHotspotReservation?.wifiConfiguration?.let { config ->
                HotspotConfig(
                    ssid = config.SSID ?: "",
                    password = config.preSharedKey ?: "",
                    isActive = isHotspotActive
                )
            }
        } else {
            null
        }
    }

    /**
     * Cleanup on shutdown
     */
    fun shutdown() {
        scope.launch {
            disableHotspot()
        }
        scope.cancel()
        Timber.d("HotspotController shutdown complete")
    }
}

/**
 * Hotspot configuration data class
 */
data class HotspotConfig(
    val ssid: String,
    val password: String,
    val isActive: Boolean
)