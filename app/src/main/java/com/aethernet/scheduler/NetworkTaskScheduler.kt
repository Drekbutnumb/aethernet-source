package com.aethernet.scheduler

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.PriorityBlockingQueue
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException


/**
 * Network Task Scheduler for AetherNet+
 * 
 * ENHANCEMENT 2.3: Network Task Prioritizer
 * Turns the network into an OS-like coordinator with intelligent task scheduling
 * 
 * Features:
 * ✅ Priority-based task execution
 * ✅ Combat mode priority boost
 * ✅ Resource-aware scheduling
 * ✅ Task cancellation and timeout
 * ✅ Performance monitoring
 */
@Singleton
class NetworkTaskScheduler @Inject constructor() {
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val taskQueue = PriorityBlockingQueue<ScheduledTask>(100, compareByDescending { it.priority })
    private val activeJobs = ConcurrentHashMap<String, Job>()
    
    private val _stats = MutableStateFlow(SchedulerStats())
    val stats: StateFlow<SchedulerStats> = _stats
    
    private val maxConcurrentTasks = 10
    private var isRunning = false
    
    /**
     * Task types with default priorities
     */
    enum class TaskType(val basePriority: Int) {
        MESSAGE_DELIVERY(100),
        FILE_CHUNK_TRANSFER(80),
        ROUTING_UPDATE(70),
        TELEMETRY_EVENT(50),
        NODE_MAP_UPDATE(60),
        DISCOVERY(40),
        MAINTENANCE(20),
        BACKGROUND(10)
    }
    
    /**
     * Task execution modes
     */
    enum class ExecutionMode {
        IMMEDIATE,      // Execute ASAP
        SCHEDULED,      // Execute at specific time
        PERIODIC,       // Execute periodically
        DEFERRED        // Execute when resources available
    }
    
    /**
     * Scheduled task wrapper
     */
    data class ScheduledTask(
        val id: String,
        val type: TaskType,
        val priority: Int,
        val mode: ExecutionMode,
        val scheduledTime: Long = System.currentTimeMillis(),
        val timeout: Long = 30000L,
        val isCombatMode: Boolean = false,
        val action: suspend () -> Unit
    ) : Comparable<ScheduledTask> {
        override fun compareTo(other: ScheduledTask): Int {
            // Combat mode tasks always go first
            // Combat mode tasks always go first
            if (this.isCombatMode != other.isCombatMode) {
                return if (this.isCombatMode) -1 else 1
            }
            // Then by priority
            // Then by priority
            return this.priority.compareTo(other.priority)
        }
    }
    
    /**
     * Scheduler statistics
     */
    data class SchedulerStats(
        val queueSize: Int = 0,
        val activeTasks: Int = 0,
        val completedTasks: Long = 0L,
        val failedTasks: Long = 0L,
        val avgExecutionTime: Long = 0L,
        val totalExecutionTime: Long = 0L
    )
    
    /**
     * Start the scheduler
     */
    fun start() {
        if (isRunning) return
        
        isRunning = true
        scope.launch {
            while (isActive && isRunning) {
                try {
                    processNextTask()
                    delay(10) // Small delay to prevent busy loop
                } catch (e: Exception) {
                    Timber.e(e, "Error in task scheduler")
                }
            }
        }
        
        // Stats updater
        // Stats updater
        scope.launch {
            while (isActive && isRunning) {
                updateStats()
                delay(1000)
            }
        }
        
        Timber.i("Network Task Scheduler started")
    }
    
    /**
     * Stop the scheduler
     */
    fun stop() {
        isRunning = false
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        taskQueue.clear()
        Timber.i("Network Task Scheduler stopped")
    }
    
    /**
     * Submit a task for execution
     */
    fun submit(
        type: TaskType,
        mode: ExecutionMode = ExecutionMode.IMMEDIATE,
        priorityBoost: Int = 0,
        isCombatMode: Boolean = false,
        timeout: Long = 30000L,
        action: suspend () -> Unit
    ): String {
        val taskId = "${type.name}_${System.currentTimeMillis()}_${(0..9999).random()}"
        
        val priority = type.basePriority + priorityBoost + (if (isCombatMode) 200 else 0)
        
        val task = ScheduledTask(
            id = taskId,
            type = type,
            priority = priority,
            mode = mode,
            timeout = timeout,
            isCombatMode = isCombatMode,
            action = action
        )
        
        taskQueue.offer(task)
        Timber.d("Submitted task: $taskId, type: $type, priority: $priority")
        
        return taskId
    }
    
    /**
     * Cancel a specific task
     */
    fun cancel(taskId: String): Boolean {
        // Cancel if running
        // Cancel if running
        activeJobs[taskId]?.cancel()
        activeJobs.remove(taskId)
        
        // Remove from queue
        // Remove from queue
        return taskQueue.removeIf { it.id == taskId }
    }
    
    /**
     * Process the next highest priority task
     */
    private suspend fun processNextTask() {
        // Check if we're at capacity
        // Check if we're at capacity
        if (activeJobs.size >= maxConcurrentTasks) {
            return
        }
        
        val task = taskQueue.poll() ?: return
        
        // Check if task should be executed now
        // Check if task should be executed now
        if (task.mode == ExecutionMode.SCHEDULED && System.currentTimeMillis() < task.scheduledTime) {
            // Re-queue for later
            // Re-queue for later
            taskQueue.offer(task)
            delay(100)
            return
        }
        
        // Execute task
        // Execute task
        val job = scope.launch {
            val startTime = System.currentTimeMillis()
            
            try {
                // Execute with timeout
                // Execute with timeout
                withTimeout(task.timeout) {
                    task.action()
                }
                
                val executionTime = System.currentTimeMillis() - startTime
                recordTaskCompletion(task, executionTime, success = true)
                
                Timber.d("Task ${task.id} completed in ${executionTime}ms")
                
            } catch (e: TimeoutCancellationException) {
                Timber.w("Task ${task.id} timed out after ${task.timeout}ms")
                recordTaskCompletion(task, task.timeout, success = false)
                
            } catch (e: CancellationException) {
                Timber.d("Task ${task.id} cancelled")
                
            } catch (e: Exception) {
                Timber.e(e, "Task ${task.id} failed")
                recordTaskCompletion(task, System.currentTimeMillis() - startTime, success = false)
            } finally {
                activeJobs.remove(task.id)
            }
        }
        
        activeJobs[task.id] = job
    }
    
    /**
     * Record task completion for stats
     */
    private fun recordTaskCompletion(task: ScheduledTask, executionTime: Long, success: Boolean) {
        val current = _stats.value
        
        _stats.value = current.copy(
            completedTasks = if (success) current.completedTasks + 1 else current.completedTasks,
            failedTasks = if (!success) current.failedTasks + 1 else current.failedTasks,
            totalExecutionTime = current.totalExecutionTime + executionTime,
            avgExecutionTime = (current.totalExecutionTime + executionTime) / 
                               (current.completedTasks + current.failedTasks + 1)
        )
    }
    
    /**
     * Update scheduler statistics
     */
    private fun updateStats() {
        val current = _stats.value
        _stats.value = current.copy(
            queueSize = taskQueue.size,
            activeTasks = activeJobs.size
        )
    }
    
    /**
     * Get current queue status
     */
    fun getQueueStatus(): QueueStatus {
        val tasksByType = taskQueue.groupBy { it.type }
            .mapValues { it.value.size }
        
        return QueueStatus(
            totalTasks = taskQueue.size,
            activeTasks = activeJobs.size,
            tasksByType = tasksByType,
            highPriorityTasks = taskQueue.count { it.priority > 100 },
            combatModeTasks = taskQueue.count { it.isCombatMode }
        )
    }
    
    data class QueueStatus(
        val totalTasks: Int,
        val activeTasks: Int,
        val tasksByType: Map<TaskType, Int>,
        val highPriorityTasks: Int,
        val combatModeTasks: Int
    )
    
    private fun validateStateTransition(from: Any?, to: Any): Boolean {
        // State transition validation
        // State transition validation
        Timber.d("State: $from -> $to")
        return true
    }

}
