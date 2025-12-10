package com.aethernet.settings.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aethernet.ai.AdaptiveIntelligenceEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * AI SETTINGS REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages AI configuration persistence and applies settings to AdaptiveIntelligenceEngine.
 */

private val Context.aiSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ai_settings")

enum class AILearningMode(val label: String, val description: String) {
    CONSERVATIVE("Conservative", "Stable, slow adaptation"),
    BALANCED("Balanced", "Default behavior"),
    AGGRESSIVE("Aggressive", "Fast adaptation, may be unstable"),
    DISABLED("Disabled", "AI features off")
}

data class AISettings(
    val aiEnabled: Boolean = true,
    val learningMode: AILearningMode = AILearningMode.BALANCED,
    val aggressiveness: Float = 0.5f,
    val stabilityBias: Float = 0.7f,
    val powerSavingBias: Float = 0.3f,
    val anomalyDetectionEnabled: Boolean = true,
    val trustLearningEnabled: Boolean = true,
    val adaptiveRoutingEnabled: Boolean = true,
    val lowEndModeEnabled: Boolean = false
)

interface AISettingsRepository {
    fun getAISettingsFlow(): Flow<AISettings>
    suspend fun getAISettings(): AISettings
    suspend fun saveAISettings(settings: AISettings)
    suspend fun applyToEngine(aiEngine: AdaptiveIntelligenceEngine)
}

@Singleton
class AISettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AISettingsRepository {

    private val dataStore = context.aiSettingsDataStore

    private object PrefsKeys {
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val LEARNING_MODE = stringPreferencesKey("learning_mode")
        val AGGRESSIVENESS = floatPreferencesKey("aggressiveness")
        val STABILITY_BIAS = floatPreferencesKey("stability_bias")
        val POWER_SAVING_BIAS = floatPreferencesKey("power_saving_bias")
        val ANOMALY_DETECTION = booleanPreferencesKey("anomaly_detection")
        val TRUST_LEARNING = booleanPreferencesKey("trust_learning")
        val ADAPTIVE_ROUTING = booleanPreferencesKey("adaptive_routing")
        val LOW_END_MODE = booleanPreferencesKey("low_end_mode")
    }

    override fun getAISettingsFlow(): Flow<AISettings> = dataStore.data.map { prefs ->
        AISettings(
            aiEnabled = prefs[PrefsKeys.AI_ENABLED] ?: true,
            learningMode = AILearningMode.valueOf(
                prefs[PrefsKeys.LEARNING_MODE] ?: AILearningMode.BALANCED.name
            ),
            aggressiveness = prefs[PrefsKeys.AGGRESSIVENESS] ?: 0.5f,
            stabilityBias = prefs[PrefsKeys.STABILITY_BIAS] ?: 0.7f,
            powerSavingBias = prefs[PrefsKeys.POWER_SAVING_BIAS] ?: 0.3f,
            anomalyDetectionEnabled = prefs[PrefsKeys.ANOMALY_DETECTION] ?: true,
            trustLearningEnabled = prefs[PrefsKeys.TRUST_LEARNING] ?: true,
            adaptiveRoutingEnabled = prefs[PrefsKeys.ADAPTIVE_ROUTING] ?: true,
            lowEndModeEnabled = prefs[PrefsKeys.LOW_END_MODE] ?: false
        )
    }

    override suspend fun getAISettings(): AISettings {
        return getAISettingsFlow().first()
    }

    override suspend fun saveAISettings(settings: AISettings) {
        try {
            dataStore.edit { prefs ->
                prefs[PrefsKeys.AI_ENABLED] = settings.aiEnabled
                prefs[PrefsKeys.LEARNING_MODE] = settings.learningMode.name
                prefs[PrefsKeys.AGGRESSIVENESS] = settings.aggressiveness
                prefs[PrefsKeys.STABILITY_BIAS] = settings.stabilityBias
                prefs[PrefsKeys.POWER_SAVING_BIAS] = settings.powerSavingBias
                prefs[PrefsKeys.ANOMALY_DETECTION] = settings.anomalyDetectionEnabled
                prefs[PrefsKeys.TRUST_LEARNING] = settings.trustLearningEnabled
                prefs[PrefsKeys.ADAPTIVE_ROUTING] = settings.adaptiveRoutingEnabled
                prefs[PrefsKeys.LOW_END_MODE] = settings.lowEndModeEnabled
            }
            Timber.d("AI settings saved: $settings")
        } catch (e: Exception) {
            Timber.e(e, "Error saving AI settings")
            throw e
        }
    }

    override suspend fun applyToEngine(aiEngine: AdaptiveIntelligenceEngine) {
        try {
            val settings = getAISettings()
            
            val config = AdaptiveIntelligenceEngine.AdaptiveConfig(
                aggressiveness = when (settings.learningMode) {
                    AILearningMode.CONSERVATIVE -> 0.2
                    AILearningMode.BALANCED -> 0.5
                    AILearningMode.AGGRESSIVE -> 0.8
                    AILearningMode.DISABLED -> 0.0
                },
                stabilityBias = settings.stabilityBias.toDouble(),
                powerSavingBias = settings.powerSavingBias.toDouble(),
                recoverySpeed = 0.5,
                maxRetryFactor = 0.5,
                lowEndMode = settings.lowEndModeEnabled
            )
            
            aiEngine.setConfig(config)
            Timber.i("AI settings applied to engine: mode=${settings.learningMode}")
        } catch (e: Exception) {
            Timber.e(e, "Error applying AI settings to engine")
            throw e
        }
    }
}
