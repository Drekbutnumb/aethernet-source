package com.aethernet.di

import com.aethernet.account.AccountRepository
import com.aethernet.account.AccountRepositoryImpl
import com.aethernet.profile.ProfileRepository
import com.aethernet.profile.ProfileRepositoryImpl
import com.aethernet.settings.ai.AISettingsRepository
import com.aethernet.settings.ai.AISettingsRepositoryImpl
import com.aethernet.settings.data.DataStorageManager
import com.aethernet.settings.data.DataStorageManagerImpl
import com.aethernet.settings.diagnostics.SystemLogBus
import com.aethernet.settings.diagnostics.SystemLogBusImpl
import com.aethernet.settings.diagnostics.SystemMetricsProvider
import com.aethernet.settings.diagnostics.SystemMetricsProviderImpl
import com.aethernet.settings.notifications.NotificationPreferencesRepository
import com.aethernet.settings.notifications.NotificationPreferencesRepositoryImpl
import com.aethernet.settings.power.PowerSettingsRepository
import com.aethernet.settings.power.PowerSettingsRepositoryImpl
import com.aethernet.settings.routing.RoutingConfigService
import com.aethernet.settings.routing.RoutingConfigServiceImpl
import com.aethernet.settings.transport.TransportConfigManager
import com.aethernet.settings.transport.TransportConfigManagerImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * SETTINGS MODULE
 * ═══════════════════════════════════════════════════════════════════════════════
 * 
 * Hilt module that provides all settings repositories and services.
 * All implementations are singletons to ensure consistent state across the app.
 */

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsModule {

    /**
     * Profile Management
     * Combines SessionRepository, NodeIdentityManager, and local profile cache
     */
    @Binds
    @Singleton
    abstract fun bindProfileRepository(
        impl: ProfileRepositoryImpl
    ): ProfileRepository

    /**
     * Account Operations
     * Handles delete account, export account, change password
     */
    @Binds
    @Singleton
    abstract fun bindAccountRepository(
        impl: AccountRepositoryImpl
    ): AccountRepository

    /**
     * AI Configuration
     * Persists AI settings and applies to AdaptiveIntelligenceEngine
     */
    @Binds
    @Singleton
    abstract fun bindAISettingsRepository(
        impl: AISettingsRepositoryImpl
    ): AISettingsRepository

    /**
     * Transport Layer Configuration
     * Enables/disables transports, sets priorities, provides real metrics
     */
    @Binds
    @Singleton
    abstract fun bindTransportConfigManager(
        impl: TransportConfigManagerImpl
    ): TransportConfigManager

    /**
     * Routing Protocol Configuration
     * Selects routing protocols, configures hop count, timeouts, cache
     */
    @Binds
    @Singleton
    abstract fun bindRoutingConfigService(
        impl: RoutingConfigServiceImpl
    ): RoutingConfigService

    /**
     * Power Mode Management
     * Controls power modes, telemetry frequency, scan intervals
     */
    @Binds
    @Singleton
    abstract fun bindPowerSettingsRepository(
        impl: PowerSettingsRepositoryImpl
    ): PowerSettingsRepository

    /**
     * Notification Preferences
     * Configures notification channels, quiet hours, per-type toggles
     */
    @Binds
    @Singleton
    abstract fun bindNotificationPreferencesRepository(
        impl: NotificationPreferencesRepositoryImpl
    ): NotificationPreferencesRepository

    /**
     * Data & Storage Management
     * Calculates cache sizes, clears caches, auto-clean, retention
     */
    @Binds
    @Singleton
    abstract fun bindDataStorageManager(
        impl: DataStorageManagerImpl
    ): DataStorageManager

    /**
     * System Diagnostics
     * Provides real CPU, memory, network, connection metrics
     */
    @Binds
    @Singleton
    abstract fun bindSystemMetricsProvider(
        impl: SystemMetricsProviderImpl
    ): SystemMetricsProvider

    /**
     * System Log Streaming
     * Forwards Timber logs to Console UI in real-time
     */
    @Binds
    @Singleton
    abstract fun bindSystemLogBus(
        impl: SystemLogBusImpl
    ): SystemLogBus
}
