package com.aethernet.settings.diagnostics

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * SYSTEM LOG BUS
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Provides real-time system logs to the Console UI.
 * Integrates with Timber logging pipeline to forward logs.
 */

enum class LogLevel(val label: String, val color: androidx.compose.ui.graphics.Color) {
    VERBOSE("VERBOSE", androidx.compose.ui.graphics.Color(0xFF888888)),
    DEBUG("DEBUG", androidx.compose.ui.graphics.Color(0xFF00E0FF)),
    INFO("INFO", androidx.compose.ui.graphics.Color(0xFF00FF88)),
    WARNING("WARNING", androidx.compose.ui.graphics.Color(0xFFFFC04D)),
    ERROR("ERROR", androidx.compose.ui.graphics.Color(0xFFFF4444)),
    CRITICAL("CRITICAL", androidx.compose.ui.graphics.Color(0xFFFF0066))
}

data class SystemLog(
    val timestamp: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
)

interface SystemLogBus {
    fun getLogsFlow(): Flow<SystemLog>
    fun addLog(level: LogLevel, tag: String, message: String)
    fun getRecentLogs(count: Int = 100): List<SystemLog>
    fun clearLogs()
}

@Singleton
class SystemLogBusImpl @Inject constructor() : SystemLogBus {

    private val _logs = MutableSharedFlow<SystemLog>(
        replay = 100, // Keep last 100 logs in buffer
        extraBufferCapacity = 50,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    
    private val recentLogs = mutableListOf<SystemLog>()
    private val maxRecentLogs = 500

    init {
        // Install Timber tree to forward logs
        Timber.plant(LogBusTree())
        
        Timber.d("SystemLogBus initialized")
    }

    override fun getLogsFlow(): Flow<SystemLog> = _logs.asSharedFlow()

    override fun addLog(level: LogLevel, tag: String, message: String) {
        val log = SystemLog(
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message
        )
        
        // Add to recent logs buffer
        synchronized(recentLogs) {
            recentLogs.add(log)
            if (recentLogs.size > maxRecentLogs) {
                recentLogs.removeAt(0)
            }
        }
        
        // Emit to flow
        _logs.tryEmit(log)
    }

    override fun getRecentLogs(count: Int): List<SystemLog> {
        return synchronized(recentLogs) {
            recentLogs.takeLast(count)
        }
    }

    override fun clearLogs() {
        synchronized(recentLogs) {
            recentLogs.clear()
        }
        Timber.d("Logs cleared")
    }

    /**
     * Custom Timber tree that forwards logs to SystemLogBus
     */
    inner class LogBusTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            val level = when (priority) {
                android.util.Log.VERBOSE -> LogLevel.VERBOSE
                android.util.Log.DEBUG -> LogLevel.DEBUG
                android.util.Log.INFO -> LogLevel.INFO
                android.util.Log.WARN -> LogLevel.WARNING
                android.util.Log.ERROR -> LogLevel.ERROR
                android.util.Log.ASSERT -> LogLevel.CRITICAL
                else -> LogLevel.DEBUG
            }
            
            val finalMessage = if (t != null) {
                "$message\n${t.stackTraceToString()}"
            } else {
                message
            }
            
            addLog(level, tag ?: "System", finalMessage)
        }
    }
}
