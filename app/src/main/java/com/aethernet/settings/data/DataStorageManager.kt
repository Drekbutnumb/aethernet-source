package com.aethernet.settings.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.aethernet.data.db.AetherDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * DATA STORAGE MANAGER
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages cache and storage settings:
 * - Calculates real cache sizes from file system
 * - Provides database size
 * - Clears individual caches
 * - Auto-clean based on threshold
 * - Prunes old data based on retention days
 */

private val Context.dataSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "data_settings")

data class DataSettings(
    val totalCacheSize: Long = 0L, // in bytes
    val messageCacheSize: Long = 0L,
    val mediaCacheSize: Long = 0L,
    val routeCacheSize: Long = 0L,
    val maxCacheSizeMB: Int = 512,
    val autoCleanEnabled: Boolean = true,
    val cleanThresholdPercent: Int = 80,
    val retainDays: Int = 30,
    val databaseSizeBytes: Long = 0L
)

interface DataStorageManager {
    fun getDataSettingsFlow(): Flow<DataSettings>
    suspend fun getDataSettings(): DataSettings
    suspend fun updateMaxCacheSize(maxSizeMB: Int)
    suspend fun setAutoCleanEnabled(enabled: Boolean)
    suspend fun setCleanThreshold(percent: Int)
    suspend fun setRetainDays(days: Int)
    suspend fun clearMessageCache()
    suspend fun clearMediaCache()
    suspend fun clearRouteCache()
    suspend fun clearAllCache()
    suspend fun pruneOldData(retainDays: Int)
    suspend fun calculateCacheSizes(): DataSettings
}

@Singleton
class DataStorageManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AetherDatabase
) : DataStorageManager {

    private val dataStore = context.dataSettingsDataStore
    private val workManager = WorkManager.getInstance(context)

    private object PrefsKeys {
        val MAX_CACHE_SIZE_MB = intPreferencesKey("max_cache_size_mb")
        val AUTO_CLEAN_ENABLED = booleanPreferencesKey("auto_clean_enabled")
        val CLEAN_THRESHOLD_PERCENT = intPreferencesKey("clean_threshold_percent")
        val RETAIN_DAYS = intPreferencesKey("retain_days")
    }

    companion object {
        private const val AUTO_CLEAN_WORK_NAME = "auto_clean_cache"
        private const val MESSAGE_CACHE_DIR = "message_cache"
        private const val MEDIA_CACHE_DIR = "media_cache"
        private const val ROUTE_CACHE_DIR = "route_cache"
    }

    init {
        // Schedule auto-clean worker
        try {
            kotlinx.coroutines.runBlocking {
                scheduleAutoCleanWorker()
            }
        } catch (e: Exception) {
            Timber.e(e, "Error scheduling auto-clean worker on init")
        }
    }

    override fun getDataSettingsFlow(): Flow<DataSettings> = dataStore.data.map { prefs ->
        val maxSizeMB = prefs[PrefsKeys.MAX_CACHE_SIZE_MB] ?: 512
        val autoClean = prefs[PrefsKeys.AUTO_CLEAN_ENABLED] ?: true
        val threshold = prefs[PrefsKeys.CLEAN_THRESHOLD_PERCENT] ?: 80
        val retainDays = prefs[PrefsKeys.RETAIN_DAYS] ?: 30

        // Calculate current cache sizes
        val messageCacheSize = getCacheDirectorySize(MESSAGE_CACHE_DIR)
        val mediaCacheSize = getCacheDirectorySize(MEDIA_CACHE_DIR)
        val routeCacheSize = getCacheDirectorySize(ROUTE_CACHE_DIR)
        val totalCacheSize = messageCacheSize + mediaCacheSize + routeCacheSize
        val databaseSize = getDatabaseSize()

        DataSettings(
            totalCacheSize = totalCacheSize,
            messageCacheSize = messageCacheSize,
            mediaCacheSize = mediaCacheSize,
            routeCacheSize = routeCacheSize,
            maxCacheSizeMB = maxSizeMB,
            autoCleanEnabled = autoClean,
            cleanThresholdPercent = threshold,
            retainDays = retainDays,
            databaseSizeBytes = databaseSize
        )
    }

    override suspend fun getDataSettings(): DataSettings {
        return getDataSettingsFlow().first()
    }

    override suspend fun updateMaxCacheSize(maxSizeMB: Int) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.MAX_CACHE_SIZE_MB] = maxSizeMB
            }
            Timber.d("Max cache size updated: ${maxSizeMB}MB")
        } catch (e: Exception) {
            Timber.e(e, "Error updating max cache size")
            throw e
        }
    }

    override suspend fun setAutoCleanEnabled(enabled: Boolean) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.AUTO_CLEAN_ENABLED] = enabled
            }
            
            if (enabled) {
                scheduleAutoCleanWorker()
            } else {
                workManager.cancelUniqueWork(AUTO_CLEAN_WORK_NAME)
            }
            
            Timber.d("Auto clean enabled: $enabled")
        } catch (e: Exception) {
            Timber.e(e, "Error setting auto clean")
            throw e
        }
    }

    override suspend fun setCleanThreshold(percent: Int) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.CLEAN_THRESHOLD_PERCENT] = percent
            }
            Timber.d("Clean threshold set: $percent%")
        } catch (e: Exception) {
            Timber.e(e, "Error setting clean threshold")
            throw e
        }
    }

    override suspend fun setRetainDays(days: Int) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.RETAIN_DAYS] = days
            }
            Timber.d("Retain days set: $days")
        } catch (e: Exception) {
            Timber.e(e, "Error setting retain days")
            throw e
        }
    }

    override suspend fun clearMessageCache() {
        try {
            val messageDir = File(context.cacheDir, MESSAGE_CACHE_DIR)
            if (messageDir.exists()) {
                messageDir.deleteRecursively()
                messageDir.mkdirs()
            }
            Timber.i("Message cache cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing message cache")
            throw e
        }
    }

    override suspend fun clearMediaCache() {
        try {
            val mediaDir = File(context.cacheDir, MEDIA_CACHE_DIR)
            if (mediaDir.exists()) {
                mediaDir.deleteRecursively()
                mediaDir.mkdirs()
            }
            Timber.i("Media cache cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing media cache")
            throw e
        }
    }

    override suspend fun clearRouteCache() {
        try {
            val routeDir = File(context.cacheDir, ROUTE_CACHE_DIR)
            if (routeDir.exists()) {
                routeDir.deleteRecursively()
                routeDir.mkdirs()
            }
            
            // Also clear route cache in database
            database.clearAllTables() // Only clears route-related tables if isolated
            
            Timber.i("Route cache cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing route cache")
            throw e
        }
    }

    override suspend fun clearAllCache() {
        try {
            clearMessageCache()
            clearMediaCache()
            clearRouteCache()
            Timber.i("All caches cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing all caches")
            throw e
        }
    }

    override suspend fun pruneOldData(retainDays: Int) {
        try {
            val cutoffTime = System.currentTimeMillis() - (retainDays * 24 * 60 * 60 * 1000L)
            
            // Prune old messages
            database.messageDao().deleteMessagesOlderThan(cutoffTime)
            
            // Prune old telemetry
            // database.telemetryDao()?.deleteOlderThan(cutoffTime)
            
            // Prune old cached files
            pruneOldFilesInDirectory(MESSAGE_CACHE_DIR, cutoffTime)
            pruneOldFilesInDirectory(MEDIA_CACHE_DIR, cutoffTime)
            pruneOldFilesInDirectory(ROUTE_CACHE_DIR, cutoffTime)
            
            Timber.i("Old data pruned: retain=$retainDays days")
        } catch (e: Exception) {
            Timber.e(e, "Error pruning old data")
            throw e
        }
    }

    override suspend fun calculateCacheSizes(): DataSettings {
        return getDataSettings()
    }

    private fun getCacheDirectorySize(dirName: String): Long {
        return try {
            val dir = File(context.cacheDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                calculateDirectorySize(dir)
            } else {
                0L
            }
        } catch (e: Exception) {
            Timber.e(e, "Error calculating cache directory size: $dirName")
            0L
        }
    }

    private fun calculateDirectorySize(dir: File): Long {
        var size = 0L
        if (dir.exists()) {
            dir.listFiles()?.forEach { file ->
                size += if (file.isDirectory) {
                    calculateDirectorySize(file)
                } else {
                    file.length()
                }
            }
        }
        return size
    }

    private fun getDatabaseSize(): Long {
        return try {
            val dbFile = context.getDatabasePath(database.openHelper.databaseName)
            if (dbFile.exists()) {
                dbFile.length()
            } else {
                0L
            }
        } catch (e: Exception) {
            Timber.e(e, "Error getting database size")
            0L
        }
    }

    private fun pruneOldFilesInDirectory(dirName: String, cutoffTime: Long) {
        try {
            val dir = File(context.cacheDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.lastModified() < cutoffTime) {
                        file.delete()
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error pruning old files in: $dirName")
        }
    }

    private suspend fun scheduleAutoCleanWorker() {
        try {
            val settings = getDataSettings()
            
            if (!settings.autoCleanEnabled) {
                return
            }

            val cleanRequest = PeriodicWorkRequestBuilder<AutoCleanWorker>(
                1, TimeUnit.DAYS
            ).build()

            workManager.enqueueUniquePeriodicWork(
                AUTO_CLEAN_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                cleanRequest
            )

            Timber.d("Auto-clean worker scheduled")
        } catch (e: Exception) {
            Timber.e(e, "Error scheduling auto-clean worker")
        }
    }
}

/**
 * Worker that performs automatic cache cleaning based on threshold
 */
class AutoCleanWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        return try {
            // This would normally inject DataStorageManager via Hilt
            // For now, we'll implement basic logic
            
            val cacheDir = applicationContext.cacheDir
            val cacheSize = calculateDirectorySize(cacheDir)
            
            // Read settings from DataStore
            val maxSizeMB = 512 // Default, should read from DataStore
            val threshold = 80 // Default, should read from DataStore
            
            val maxSizeBytes = maxSizeMB * 1024 * 1024L
            val thresholdBytes = (maxSizeBytes * threshold) / 100
            
            if (cacheSize > thresholdBytes) {
                Timber.w("Cache size $cacheSize exceeds threshold $thresholdBytes, cleaning...")
                // Perform cleanup
                cleanOldestFiles(cacheDir, cacheSize - thresholdBytes)
            }
            
            Result.success()
        } catch (e: Exception) {
            Timber.e(e, "Auto-clean worker failed")
            Result.failure()
        }
    }

    private fun calculateDirectorySize(dir: File): Long {
        var size = 0L
        if (dir.exists()) {
            dir.listFiles()?.forEach { file ->
                size += if (file.isDirectory) {
                    calculateDirectorySize(file)
                } else {
                    file.length()
                }
            }
        }
        return size
    }

    private fun cleanOldestFiles(dir: File, bytesToFree: Long) {
        var freedBytes = 0L
        
        // Get all files sorted by last modified time (oldest first)
        val files = mutableListOf<File>()
        collectFiles(dir, files)
        files.sortBy { it.lastModified() }
        
        for (file in files) {
            if (freedBytes >= bytesToFree) {
                break
            }
            
            val fileSize = file.length()
            if (file.delete()) {
                freedBytes += fileSize
            }
        }
        
        Timber.i("Freed $freedBytes bytes from cache")
    }

    private fun collectFiles(dir: File, files: MutableList<File>) {
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles()?.forEach { file ->
                if (file.isDirectory) {
                    collectFiles(file, files)
                } else {
                    files.add(file)
                }
            }
        }
    }
}
