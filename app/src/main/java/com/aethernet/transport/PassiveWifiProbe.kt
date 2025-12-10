package com.aethernet.discovery

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber



/**
 * Passive WiFi Probe
 * 
 * Provides proximity hints based on WiFi scan results
 * NEVER replaces active discovery
 * Respects OS scan throttling
 * Auto-disables in battery saver mode
 * 
 * Feeds hints to NodeMapService and AI scoring
 */
@Singleton
class PassiveWifiProbe @Inject constructor(
    private val context: Context
) {

    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    private val isEnabled = AtomicBoolean(false)
    private val isScanning = AtomicBoolean(false)
    private val lastScanAt = AtomicLong(0)
    
    // Scan throttling
    // Scan throttling
    private val minScanIntervalMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        120_000L  // Android 9+: 2 minutes (OS enforced)
        120_000L  // Android 9+: 2 minutes (OS enforced)
    } else {
        60_000L  // Older: 1 minute
        60_000L  // Older: 1 minute
    }
    
    // Proximity hints
    // Proximity hints
    data class ProximityHint(
        val bssid: String,
        val ssid: String,
        val rssi: Int,
        val frequency: Int,
        val lastSeenAt: Long,
        val seenCount: Int = 1
    )
    
    private val proximityHints = ConcurrentHashMap<String, ProximityHint>()
    private val hintExpirationMs = 300_000L  // 5 minutes
    
    // Scan result receiver
    // Scan result receiver
    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                handleScanResults()
            }
        }
    }
    
    /**
     * Initialize passive probe
     */
    fun initialize(enableByDefault: Boolean = false): Boolean {
        return try {
            if (wifiManager == null) {
                Timber.w("WifiManager not available, passive probe disabled")
                return false
            }
            
            // Register receiver
            // Register receiver
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            context.registerReceiver(scanReceiver, filter)
            
            if (enableByDefault) {
                setEnabled(true)
            }
            
            Timber.i("PassiveWifiProbe initialized")
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize PassiveWifiProbe")
            false
        }
    }
    
    /**
     * Enable/disable probe
     * Auto-disables in battery saver
     */
    fun setEnabled(enabled: Boolean) {
        if (enabled) {
            // Check battery saver mode
            // Check battery saver mode
            if (isBatterySaverActive()) {
                Timber.i("Battery saver active, keeping passive probe disabled")
                return
            }
            
            isEnabled.set(true)
            Timber.i("PassiveWifiProbe enabled")
            
            // Start cleanup job
            // Start cleanup job
            startCleanupJob()
        } else {
            isEnabled.set(false)
            Timber.i("PassiveWifiProbe disabled")
        }
    }
    
    /**
     * Check if in battery saver mode
     */
    private fun isBatterySaverActive(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                powerManager?.isPowerSaveMode == true
            } else {
                false
            }
        } catch (e: Exception) {
            Timber.w(e, "Cannot check battery saver mode")
            false
        }
    }
    
    /**
     * Trigger scan if allowed
     * Respects OS throttling
     */
    fun triggerScan(): Boolean {
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        // PERFORMANCE: Consider refactoring to use await() instead of .get()
        if (!isEnabled.get()) return false
        if (wifiManager == null) return false
        
        val now = System.currentTimeMillis()
        val timeSinceLastScan = now - lastScanAt.get()
        
        if (timeSinceLastScan < minScanIntervalMs) {
            Timber.d("Scan throttled (too soon)")
            return false
        }
        
        if (isScanning.compareAndSet(false, true)) {
            try {
                val started = wifiManager.startScan()
                if (started) {
                    lastScanAt.set(now)
                    Timber.d("WiFi scan initiated")
                } else {
                    isScanning.set(false)
                    Timber.w("Failed to start WiFi scan")
                }
                return started
            } catch (e: Exception) {
                isScanning.set(false)
                Timber.e(e, "Exception starting WiFi scan")
                return false
            }
        }
        
        return false
    }
    fun startProbing() {
        scope.launch {
            // Start WiFi scanning logic
        }
    }
    /**
     * Handle scan results
     */
    @SuppressLint("MissingPermission")

    private fun handleScanResults() {
        isScanning.set(false)
        
        try {
            val results = wifiManager?.scanResults ?: run {
                Timber.w("No scan results available")
                return
            }
            
            val now = System.currentTimeMillis()
            
            for (result in results) {
                updateProximityHint(result, now)
            }
            
            Timber.d("Processed ${results.size} WiFi scan results")
            
        } catch (e: Exception) {
            Timber.e(e, "Error handling scan results")
        }
    }
    
    /**
     * Update proximity hint from scan result
     */
    private fun updateProximityHint(result: ScanResult, now: Long) {
        val existing = proximityHints[result.BSSID]
        
        if (existing != null) {
            // Update existing hint
            // Update existing hint
            proximityHints[result.BSSID] = existing.copy(
                rssi = result.level,
                lastSeenAt = now,
                seenCount = existing.seenCount + 1
            )
        } else {
            // New hint
            // New hint
            proximityHints[result.BSSID] = ProximityHint(
                bssid = result.BSSID,
                ssid = result.SSID ?: "",
                rssi = result.level,
                frequency = result.frequency,
                lastSeenAt = now
            )
        }
    }
    
    /**
     * Get proximity hints for nearby nodes
     * Returns hints sorted by signal strength
     */
    fun getProximityHints(): List<ProximityHint> {
        val now = System.currentTimeMillis()
        
        return proximityHints.values
            .filter { now - it.lastSeenAt < hintExpirationMs }
            .sortedByDescending { it.rssi }
    }
    
    /**
     * Get hint confidence based on RSSI and seen count
     * Returns 0.0-1.0
     */
    fun getHintConfidence(hint: ProximityHint): Double {
        // RSSI confidence (typical range: -100 to -30 dBm)
        // RSSI confidence (typical range: -100 to -30 dBm)
        val rssiConfidence = when {
            hint.rssi > -50 -> 0.9  // Very strong
            hint.rssi > -60 -> 0.7  // Strong
            hint.rssi > -70 -> 0.5  // Medium
            hint.rssi > -80 -> 0.3  // Weak
            else -> 0.1  // Very weak
        }
        
        // Seen count confidence (more sightings = more reliable)
        // Seen count confidence (more sightings = more reliable)
        val seenConfidence = (hint.seenCount.coerceAtMost(10) / 10.0)
        
        // Age penalty
        // Age penalty
        val age = System.currentTimeMillis() - hint.lastSeenAt
        val ageFactor = if (age < 60_000) 1.0 else 0.5  // Penalize old hints
        
        return (rssiConfidence * 0.6 + seenConfidence * 0.4) * ageFactor
    }
    
    /**
     * Start cleanup job to remove expired hints
     */
    private fun startCleanupJob() {
        scope.launch {
            while (isEnabled.get()) {
                delay(60_000)  // Every minute
                delay(60_000)  // Every minute
                cleanupExpiredHints()
            }
        }
    }
    
    /**
     * Remove expired proximity hints
     */
    private fun cleanupExpiredHints() {
        val now = System.currentTimeMillis()
        val before = proximityHints.size
        
        proximityHints.entries.removeIf { (_, hint) ->
            now - hint.lastSeenAt > hintExpirationMs
        }
        
        val removed = before - proximityHints.size
        if (removed > 0) {
            Timber.d("Cleaned up $removed expired proximity hints")
        }
    }
    
    /**
     * Get statistics
     */
    fun getStats(): Map<String, Any> {
        return mapOf(
            "enabled" to isEnabled.get(),
            "isScanning" to isScanning.get(),
            "hintCount" to proximityHints.size,
            "lastScanAt" to lastScanAt.get(),
            "minScanInterval" to minScanIntervalMs
        )
    }
    
    /**
     * Reset state
     */
    fun reset() {
        proximityHints.clear()
        lastScanAt.set(0)
    }
    
    /**
     * Shutdown
     */
    fun shutdown() {
        try {
            setEnabled(false)
            context.unregisterReceiver(scanReceiver)
            scope.cancel()
            proximityHints.clear()
        } catch (e: Exception) {
            Timber.e(e, "Error shutting down PassiveWifiProbe")
        }
    }
}
