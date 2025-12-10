package com.aethernet.memory

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import timber.log.Timber

@Singleton
class MemoryPressureManager @Inject constructor(
    private val context: Context
) {
    var enabled = false
    var diskSpoolEnabled = false
    var largeMessageThresholdBytes = 5_000_000
    var pressureThreshold = 0.85f

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: throw IllegalStateException("ActivityManager not available")

    private lateinit var spoolDir: File

    init {
        spoolDir = File(context.cacheDir, "message_spool")
        if (diskSpoolEnabled) {
            try {
                spoolDir.mkdirs()
            } catch (e: Exception) {
                Timber.e(e, "Failed to create spool directory")
            }
        }
    }

    fun isUnderPressure(): Boolean {
        if (!enabled) return false
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val usedMemory = memInfo.totalMem - memInfo.availMem
        val memoryUsage = usedMemory.toFloat() / memInfo.totalMem
        return memoryUsage > pressureThreshold
    }

    fun getMemoryPressure(): Int {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val usedMemory = memInfo.totalMem - memInfo.availMem
        return ((usedMemory.toFloat() / memInfo.totalMem) * 100).toInt()
    }

    fun getAdaptiveCacheLimit(baseLimit: Int): Int {
        if (!enabled) return baseLimit
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val availableMemoryRatio = memInfo.availMem.toFloat() / memInfo.totalMem
        return (baseLimit * availableMemoryRatio).toInt().coerceAtLeast(baseLimit / 4)
    }

    suspend fun spoolToDisk(id: String, data: ByteArray): Boolean {
        if (!diskSpoolEnabled || data.size < largeMessageThresholdBytes) return false
        return withContext(Dispatchers.IO) {
            try {
                val spoolFile = File(spoolDir, "$id.spool")
                RandomAccessFile(spoolFile, "rw").use { raf -> raf.write(data) }
                Timber.d("Spooled ${data.size} bytes: $id")
                true
            } catch (e: Exception) {
                Timber.e(e, "Spool failed")
                false
            }
        }
    }

    suspend fun readFromSpool(id: String): ByteArray? {
        if (!diskSpoolEnabled) return null
        return withContext(Dispatchers.IO) {
            try {
                val spoolFile = File(spoolDir, "$id.spool")
                if (spoolFile.exists()) {
                    val data = spoolFile.readBytes()
                    spoolFile.delete()
                    data
                } else null
            } catch (e: Exception) {
                Timber.e(e, "Read spool failed")
                null
            }
        }
    }

    fun cleanupSpool() {
        if (!diskSpoolEnabled) return
        spoolDir.listFiles()?.forEach { it.delete() }
    }

    fun getStats(): MemoryStats {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return MemoryStats(
            totalMemory = memInfo.totalMem,
            availableMemory = memInfo.availMem,
            usedMemory = memInfo.totalMem - memInfo.availMem,
            memoryUsagePercent = ((memInfo.totalMem - memInfo.availMem).toFloat() / memInfo.totalMem * 100).toInt(),
            isUnderPressure = isUnderPressure(),
            spooledFiles = if (diskSpoolEnabled) spoolDir.listFiles()?.size ?: 0 else 0
        )
    }
}

data class MemoryStats(
    val totalMemory: Long,
    val availableMemory: Long,
    val usedMemory: Long,
    val memoryUsagePercent: Int,
    val isUnderPressure: Boolean,
    val spooledFiles: Int
)