package com.aethernet.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.work.Configuration
import com.aethernet.network.orchestrator.HybridOrchestrator
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import com.aethernet.service.MeshNetworkForegroundService
import com.aethernet.sync.SyncManager
import com.aethernet.security.CryptoManager
import com.squareup.leakcanary.core.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Main Application class for AetherNet
 * Handles app initialization, dependency injection setup, and core services startup
 *
 * This class is responsible for:
 * - Initializing Hilt dependency injection
 * - Setting up logging with Timber
 * - Creating notification channels for Android 8.0+
 * - Initializing WorkManager for background tasks
 * - Starting core networking services
 * - Managing app-wide coroutine scope
 */
@HiltAndroidApp
class AetherNetApp : Application(), Configuration.Provider {

    @Inject lateinit var syncManager: SyncManager
    @Inject lateinit var cryptoManager: CryptoManager
    @Inject lateinit var hybridOrchestrator: HybridOrchestrator

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var networkReceiver: android.content.BroadcastReceiver? = null
    private var bluetoothReceiver: android.content.BroadcastReceiver? = null

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "aethernet_mesh_service"
        const val NOTIFICATION_CHANNEL_NAME = "AetherNet Mesh Service"
        const val FILE_TRANSFER_CHANNEL_ID = "aethernet_file_transfer"
        const val FILE_TRANSFER_CHANNEL_NAME = "File Transfers"

        @Volatile
        private var INSTANCE: AetherNetApp? = null

        fun getInstance(): AetherNetApp {
            return INSTANCE ?: throw IllegalStateException("Application not initialized")
        }
    }

    override fun onCreate() {
        super.onCreate()
        INSTANCE = this

        // Initialize logging
        initializeLogging()

        Timber.d("AetherNet Application starting...")

        // Create notification channels for Android 8.0+
        createNotificationChannels()

        // Initialize core services
        initializeCoreServices()

        // Setup crash reporting
        setupCrashReporting()

        // Initialize network monitoring
        initializeNetworkMonitoring()

        // Check and request permissions for Android 6.0+
        checkRuntimePermissions()

        Timber.i("AetherNet Application initialized successfully")
    }

    /**
     * Initialize Timber logging with appropriate configuration
     * Includes debug tree for debug builds and crash reporting tree for release
     */
    private fun initializeLogging() {
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(CrashReportingTree())
        }
    }

    /**
     * Create notification channels required for Android 8.0 (API 26) and higher
     * Channels are used for foreground services and file transfers
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: run {
                    Timber.e("NotificationManager not available")
                    return
                }

            // Main service channel
            val serviceChannel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps AetherNet mesh network active in background"
                setShowBadge(false)
            }

            // File transfer channel
            val transferChannel = NotificationChannel(
                FILE_TRANSFER_CHANNEL_ID,
                FILE_TRANSFER_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows file transfer progress"
                setShowBadge(true)
            }

            notificationManager.createNotificationChannels(listOf(serviceChannel, transferChannel))
        }
    }

    /**
     * Initialize core services and components
     * NOTE: Mesh network is NOT auto-started - user must tap WiFi button to start it
     * This avoids ForegroundServiceStartNotAllowedException on Android 12+
     */
    private fun initializeCoreServices() {
        applicationScope.launch {
            try {
                // Initialize sync manager for offline/online data synchronization
                // This is lightweight and safe to do on startup
                syncManager.initialize()

                // NOTE: HybridOrchestrator and MeshNetworkForegroundService are NOT
                // auto-started here. The user must explicitly start the mesh network
                // by tapping the WiFi button in HomeScreen. This is required because:
                // 1. Android 12+ restricts starting foreground services from background
                // 2. Initializing the full mesh stack on startup causes ANR
                // 3. The user should have control over when the mesh network runs

                Timber.i("Core services initialized (mesh network ready for manual start)")

            } catch (e: Exception) {
                Timber.e(e, "Failed to initialize core services")
            }
        }
    }

    /**
     * Setup crash reporting for production builds
     * Captures uncaught exceptions and critical errors
     */
    private fun setupCrashReporting() {
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            Timber.e(exception, "Uncaught exception on thread: ${thread.name}")
            // In production, send to crash reporting service
            handleCrash(exception)
        }
    }

    /**
     * Initialize network monitoring to track connectivity changes
     * Adapts behavior based on network availability
     */
    private fun initializeNetworkMonitoring() {
        Timber.d("Initializing comprehensive network monitoring")

        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: run {
                Timber.e("ConnectivityManager not available")
                return
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            registerNetworkCallback(connectivityManager)
        } else {
            registerLegacyNetworkMonitoring()
        }

        registerBluetoothMonitoring()
        Timber.i("Network monitoring initialized successfully")
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private fun registerNetworkCallback(connectivityManager: ConnectivityManager) {
        val networkRequest = android.net.NetworkRequest.Builder()
            .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
            .build()

        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                val capabilities = connectivityManager.getNetworkCapabilities(network)
                val networkType = when {
                    capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true -> "WiFi"
                    capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular"
                    else -> "Unknown"
                }

                Timber.i("Network available: $networkType")
                // HybridOrchestrator handles network state internally via its own monitoring
            }

            override fun onLost(network: android.net.Network) {
                Timber.w("Network lost")
                // HybridOrchestrator handles network state internally via its own monitoring
            }
        }

        connectivityManager.registerNetworkCallback(networkRequest, networkCallback)
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyNetworkMonitoring() {
        val filter = android.content.IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION)

        networkReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: android.content.Intent?) {
                val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return
                val activeNetwork = connectivityManager.activeNetworkInfo

                val isConnected = activeNetwork?.isConnected == true
                val networkType = when (activeNetwork?.type) {
                    ConnectivityManager.TYPE_WIFI -> "WiFi"
                    ConnectivityManager.TYPE_MOBILE -> "Cellular"
                    else -> "Unknown"
                }

                Timber.i("Network change: $networkType, Connected: $isConnected")
                // HybridOrchestrator handles network state internally via its own monitoring
            }
        }

        registerReceiver(networkReceiver, filter)
    }

    private fun registerBluetoothMonitoring() {
        val filter = android.content.IntentFilter().apply {
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
        }

        bluetoothReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: android.content.Intent?) {
                when (intent?.action) {
                    android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(
                            android.bluetooth.BluetoothAdapter.EXTRA_STATE,
                            android.bluetooth.BluetoothAdapter.ERROR
                        )

                        when (state) {
                            android.bluetooth.BluetoothAdapter.STATE_ON -> {
                                Timber.i("Bluetooth enabled")
                                // HybridOrchestrator handles bluetooth state internally
                            }
                            android.bluetooth.BluetoothAdapter.STATE_OFF -> {
                                Timber.i("Bluetooth disabled")
                                // HybridOrchestrator handles bluetooth state internally
                            }
                        }
                    }
                }
            }
        }

        registerReceiver(bluetoothReceiver, filter)
    }

    /**
     * Check and handle runtime permissions for Android 6.0+
     * Required permissions: Location, Bluetooth, Storage
     */
    private fun checkRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Permission handling is done in activities
            // This is just for logging missing permissions
            Timber.d("Runtime permissions check required for Android 6.0+")
        }
    }

    /**
     * Check if mesh service should start automatically
     * Based on user preferences and device capabilities
     */
    private fun shouldStartMeshService(): Boolean {
        // Check user preferences and device capabilities
        return true // Default to true for now
    }

    /**
     * Handle application crash
     * Saves crash data for later reporting
     */
    private fun handleCrash(exception: Throwable) {
        try {
            Timber.e(exception, "Application crash detected")

            // Collect crash data
            val stackTrace = java.io.StringWriter().apply {
                exception.printStackTrace(java.io.PrintWriter(this))
            }.toString()

            // Persist crash info
            val crashDir = File(filesDir, "crashes")
            if (!crashDir.exists()) crashDir.mkdirs()

            val crashFile = File(crashDir, "crash_${System.currentTimeMillis()}.txt")
            crashFile.writeText(
                """
                Timestamp: ${System.currentTimeMillis()}
                Exception: ${exception.javaClass.name}
                Message: ${exception.message}
                Device: ${Build.MANUFACTURER} ${Build.MODEL}
                Android: ${Build.VERSION.SDK_INT}
                
                Stack Trace:
                $stackTrace
                """.trimIndent()
            )

            // Cleanup resources
            applicationScope.launch {
                try {
                    hybridOrchestrator.stop()
                    syncManager.stopSync()
                } catch (e: Exception) {
                    Timber.e(e, "Error during crash cleanup")
                }
            }

            // Keep only last 10 crash reports
            crashDir.listFiles()?.sortedBy { it.lastModified() }
                ?.dropLast(10)?.forEach { it.delete() }

        } catch (e: Exception) {
            Timber.e(e, "Critical failure in crash handler")
        }
    }

    /**
     * Provide WorkManager configuration for background tasks
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.ERROR)
            .setExecutor(Executors.newFixedThreadPool(4))
            .build()

    override fun onTerminate() {
        super.onTerminate()
        networkReceiver?.let { unregisterReceiver(it) }
        bluetoothReceiver?.let { unregisterReceiver(it) }
    }

    /**
     * Custom Timber tree for crash reporting in release builds
     */
    private class CrashReportingTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority >= android.util.Log.ERROR) {
                // Log to crash reporting service
                android.util.Log.e(tag ?: "AetherNet", message, t)
            }
        }
    }

    private fun ensureInitialized() {
        require(::syncManager.isInitialized) { "syncManager not initialized" }
        require(::hybridOrchestrator.isInitialized) { "hybridOrchestrator not initialized" }
    }

    fun shutdown() {
        applicationScope.cancel()
        Timber.d("Shutdown complete")
    }
}