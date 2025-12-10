package com.aethernet.settings.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * NOTIFICATION PREFERENCES REPOSITORY
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Manages notification preferences and integrates with Android NotificationManager
 * to configure notification channels and quiet hours logic.
 */

private val Context.notificationSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "notification_settings")

data class NotificationSettings(
    val pushEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val messageNotifications: Boolean = true,
    val friendRequestNotifications: Boolean = true,
    val networkAlertNotifications: Boolean = true,
    val combatModeNotifications: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: Int = 22, // 10 PM
    val quietHoursEnd: Int = 7 // 7 AM
)

interface NotificationPreferencesRepository {
    fun getNotificationSettingsFlow(): Flow<NotificationSettings>
    suspend fun getNotificationSettings(): NotificationSettings
    suspend fun updateNotificationSettings(settings: NotificationSettings)
    fun isInQuietHours(): Boolean
    suspend fun createNotificationChannels()
}

@Singleton
class NotificationPreferencesRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : NotificationPreferencesRepository {

    private val dataStore = context.notificationSettingsDataStore
    private val notificationManager = NotificationManagerCompat.from(context)

    companion object {
        const val CHANNEL_MESSAGES = "channel_messages"
        const val CHANNEL_FRIEND_REQUESTS = "channel_friend_requests"
        const val CHANNEL_NETWORK_ALERTS = "channel_network_alerts"
        const val CHANNEL_COMBAT_MODE = "channel_combat_mode"
    }

    private object PrefsKeys {
        val PUSH_ENABLED = booleanPreferencesKey("push_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val MESSAGE_NOTIFICATIONS = booleanPreferencesKey("message_notifications")
        val FRIEND_REQUEST_NOTIFICATIONS = booleanPreferencesKey("friend_request_notifications")
        val NETWORK_ALERT_NOTIFICATIONS = booleanPreferencesKey("network_alert_notifications")
        val COMBAT_MODE_NOTIFICATIONS = booleanPreferencesKey("combat_mode_notifications")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START = intPreferencesKey("quiet_hours_start")
        val QUIET_HOURS_END = intPreferencesKey("quiet_hours_end")
    }

    init {
        // Create notification channels on initialization
        try {
            kotlinx.coroutines.runBlocking {
                createNotificationChannels()
            }
        } catch (e: Exception) {
            Timber.e(e, "Error creating notification channels on init")
        }
    }

    override fun getNotificationSettingsFlow(): Flow<NotificationSettings> = dataStore.data.map { prefs ->
        NotificationSettings(
            pushEnabled = prefs[PrefsKeys.PUSH_ENABLED] ?: true,
            soundEnabled = prefs[PrefsKeys.SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[PrefsKeys.VIBRATION_ENABLED] ?: true,
            messageNotifications = prefs[PrefsKeys.MESSAGE_NOTIFICATIONS] ?: true,
            friendRequestNotifications = prefs[PrefsKeys.FRIEND_REQUEST_NOTIFICATIONS] ?: true,
            networkAlertNotifications = prefs[PrefsKeys.NETWORK_ALERT_NOTIFICATIONS] ?: true,
            combatModeNotifications = prefs[PrefsKeys.COMBAT_MODE_NOTIFICATIONS] ?: true,
            quietHoursEnabled = prefs[PrefsKeys.QUIET_HOURS_ENABLED] ?: false,
            quietHoursStart = prefs[PrefsKeys.QUIET_HOURS_START] ?: 22,
            quietHoursEnd = prefs[PrefsKeys.QUIET_HOURS_END] ?: 7
        )
    }

    override suspend fun getNotificationSettings(): NotificationSettings {
        return getNotificationSettingsFlow().first()
    }

    override suspend fun updateNotificationSettings(settings: NotificationSettings) {
        try {
            // Persist settings
            dataStore.edit { prefs ->
                prefs[PrefsKeys.PUSH_ENABLED] = settings.pushEnabled
                prefs[PrefsKeys.SOUND_ENABLED] = settings.soundEnabled
                prefs[PrefsKeys.VIBRATION_ENABLED] = settings.vibrationEnabled
                prefs[PrefsKeys.MESSAGE_NOTIFICATIONS] = settings.messageNotifications
                prefs[PrefsKeys.FRIEND_REQUEST_NOTIFICATIONS] = settings.friendRequestNotifications
                prefs[PrefsKeys.NETWORK_ALERT_NOTIFICATIONS] = settings.networkAlertNotifications
                prefs[PrefsKeys.COMBAT_MODE_NOTIFICATIONS] = settings.combatModeNotifications
                prefs[PrefsKeys.QUIET_HOURS_ENABLED] = settings.quietHoursEnabled
                prefs[PrefsKeys.QUIET_HOURS_START] = settings.quietHoursStart
                prefs[PrefsKeys.QUIET_HOURS_END] = settings.quietHoursEnd
            }

            // Apply to notification channels
            applyToNotificationChannels(settings)
            
            Timber.i("Notification settings updated")
        } catch (e: Exception) {
            Timber.e(e, "Error updating notification settings")
            throw e
        }
    }

    override fun isInQuietHours(): Boolean {
        return try {
            val settings = kotlinx.coroutines.runBlocking { getNotificationSettings() }
            
            if (!settings.quietHoursEnabled) {
                return false
            }

            val calendar = Calendar.getInstance()
            val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
            
            val start = settings.quietHoursStart
            val end = settings.quietHoursEnd

            // Handle cases where quiet hours span midnight
            if (start < end) {
                // e.g., 22:00 to 07:00 (crosses midnight)
                currentHour >= start || currentHour < end
            } else {
                // e.g., 08:00 to 18:00 (same day)
                currentHour >= start && currentHour < end
            }
        } catch (e: Exception) {
            Timber.e(e, "Error checking quiet hours")
            false
        }
    }

    override suspend fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        try {
            val settings = getNotificationSettings()
            val systemNotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Messages Channel
            createChannel(
                systemNotificationManager,
                CHANNEL_MESSAGES,
                "Messages",
                "New message notifications",
                NotificationManager.IMPORTANCE_HIGH,
                settings.soundEnabled,
                settings.vibrationEnabled
            )

            // Friend Requests Channel
            createChannel(
                systemNotificationManager,
                CHANNEL_FRIEND_REQUESTS,
                "Friend Requests",
                "Friend request notifications",
                NotificationManager.IMPORTANCE_DEFAULT,
                settings.soundEnabled,
                settings.vibrationEnabled
            )

            // Network Alerts Channel
            createChannel(
                systemNotificationManager,
                CHANNEL_NETWORK_ALERTS,
                "Network Alerts",
                "Network status and alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
                settings.soundEnabled,
                settings.vibrationEnabled
            )

            // Combat Mode Channel
            createChannel(
                systemNotificationManager,
                CHANNEL_COMBAT_MODE,
                "Combat Mode",
                "Tactical combat mode notifications",
                NotificationManager.IMPORTANCE_HIGH,
                settings.soundEnabled,
                settings.vibrationEnabled
            )

            Timber.d("Notification channels created/updated")
        } catch (e: Exception) {
            Timber.e(e, "Error creating notification channels")
        }
    }

    private fun createChannel(
        manager: NotificationManager,
        channelId: String,
        name: String,
        description: String,
        importance: Int,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(channelId, name, importance).apply {
            this.description = description
            
            if (soundEnabled) {
                val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                setSound(soundUri, AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .build())
            } else {
                setSound(null, null)
            }
            
            if (vibrationEnabled) {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 250, 250)
            } else {
                enableVibration(false)
            }
            
            enableLights(true)
            lightColor = android.graphics.Color.CYAN
        }

        manager.createNotificationChannel(channel)
    }

    private suspend fun applyToNotificationChannels(settings: NotificationSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            createNotificationChannels()
        }
        
        // If push is disabled, cancel all existing notifications
        if (!settings.pushEnabled) {
            notificationManager.cancelAll()
        }
        
        Timber.d("Applied notification settings to channels")
    }
}
