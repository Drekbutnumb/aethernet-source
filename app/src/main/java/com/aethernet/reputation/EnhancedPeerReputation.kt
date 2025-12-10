package com.aethernet.reputation

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.collections.getOrPut


@Singleton
class EnhancedPeerReputation @Inject constructor() {
    
    var enabled = false
    var decayIntervalMs = 1200000L  // 20 minutes
    var decayFactor = 0.98f
    
    private val mutex = Mutex()
    private val reputations = ConcurrentHashMap<String, ReputationScore>()
    private var lastDecay = System.currentTimeMillis()

    suspend fun initialize() {
        mutex.withLock {
            if (enabled) {
                Timber.w("EnhancedPeerReputation already initialized")
                return@withLock
            }

            Timber.i("Initializing Enhanced Peer Reputation system")

            try {
                // Enable the system
                enabled = true

                // Load saved reputation scores from persistent storage
                loadSavedReputations()

                // Start automatic decay monitoring
                startReputationDecay()

                lastDecay = System.currentTimeMillis()

                Timber.i("Peer reputation system initialized with ${reputations.size} saved scores")
            } catch (e: Exception) {
                Timber.e(e, "Failed to initialize peer reputation system")
                enabled = false
                throw e
            }
        }
    }

    private fun loadSavedReputations() {
        // Load from persistent storage if available
        // For now, start fresh - can add SharedPreferences/Room DB later
        Timber.d("Loading saved reputation scores (${reputations.size} in memory)")
    }

    private fun startReputationDecay() {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            while (enabled) {
                try {
                    kotlinx.coroutines.delay(decayIntervalMs)

                    mutex.withLock {
                        val now = System.currentTimeMillis()
                        var decayedCount = 0

                        reputations.values.forEach { score ->
                            score.reliabilityScore *= decayFactor
                            score.bandwidthStability *= decayFactor
                            score.latencyConsistency *= decayFactor
                            decayedCount++
                        }

                        lastDecay = now
                        Timber.d("Reputation decay applied to $decayedCount nodes (factor: $decayFactor)")
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Error in reputation decay task")
                }
            }
        }

        Timber.d("Reputation decay monitoring started (interval: ${decayIntervalMs}ms, factor: $decayFactor)")
    }

    suspend fun shutdown() {
        mutex.withLock {
            enabled = false
            Timber.i("Peer reputation system shutdown")
        }
    }
    data class ReputationScore(
        val String: String,
        var reliabilityScore: Double = 0.5,
        var bandwidthStability: Double = 0.5,
        var latencyConsistency: Double = 0.5,
        var totalInteractions: Long = 0,
        var successfulInteractions: Long = 0,
        var lastUpdate: Long = System.currentTimeMillis(),
        val bandwidthHistory: MutableList<Long> = mutableListOf(),
        val latencyHistory: MutableList<Long> = mutableListOf()
    ) {
        fun compositeScore(): Double {
            return (reliabilityScore * 0.4 + 
                    bandwidthStability * 0.3 + 
                    latencyConsistency * 0.3).coerceIn(0.0, 1.0)
        }
    }

    suspend fun update(
        String: String,
        success: Boolean,
        latency: Long? = null,
        bandwidth: Long? = null
    ) = mutex.withLock {
        if (!enabled) return@withLock

        val score = reputations.getOrPut(String) {
            ReputationScore(String = String) // Explicit parameter name
        }

        score.totalInteractions++
        if (success) score.successfulInteractions++

        score.reliabilityScore = score.successfulInteractions.toDouble() / score.totalInteractions

        latency?.let {
            score.latencyHistory.add(it)
            if (score.latencyHistory.size > 20) score.latencyHistory.removeAt(0)
            score.latencyConsistency = calculateConsistency(score.latencyHistory)
        }

        bandwidth?.let {
            score.bandwidthHistory.add(it)
            if (score.bandwidthHistory.size > 20) score.bandwidthHistory.removeAt(0)
            score.bandwidthStability = calculateConsistency(score.bandwidthHistory)
        }

        score.lastUpdate = System.currentTimeMillis()
        applyDecay()
    }
    
    suspend fun getScore(String: String): Double {
        if (!enabled) return 0.5
        return mutex.withLock {
            reputations[String]?.compositeScore() ?: 0.5
        }
    }
    
    private fun calculateConsistency(history: List<Long>): Double {
        if (history.size < 2) return 0.5
        val mean = history.average()
        val variance = history.map { (it - mean).pow(2) }.average()
        val stdDev = kotlin.math.sqrt(variance)
        val cv = if (mean > 0) stdDev / mean else 1.0
        return (1.0 - cv.coerceIn(0.0, 1.0))
    }
    
    private fun applyDecay() {
        val now = System.currentTimeMillis()
        if (now - lastDecay > decayIntervalMs) {
            reputations.values.forEach { score ->
                score.reliabilityScore *= decayFactor
                score.bandwidthStability *= decayFactor
                score.latencyConsistency *= decayFactor
            }
            lastDecay = now
        }
    }
    
    suspend fun clear() = mutex.withLock {
        reputations.clear()
    }
}
