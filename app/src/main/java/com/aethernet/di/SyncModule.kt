package com.aethernet.di

import android.content.Context
import com.aethernet.sync.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope



/**
 * Dependency injection module for synchronization components
 * Provides singleton instances of sync services, conflict resolution,
 * and offline queue management
 *
 * Note: SyncManager uses @Inject constructor and is automatically provided by Hilt
 *
 * SyncManager (@Inject constructor(...)) handles ALL sync functionality:
 * - Entity synchronization (Messages, Peers, Routes, Chunks, Friends, Metadata)
 * - Conflict resolution (Last-write-wins, hash-based, version tracking)
 * - Sync protocols (Full sync, incremental, priority queue, exponential backoff)
 * - Offline support (Queued operations, auto-sync on reconnect)
 * - Event-driven architecture (NetworkEventBus integration)
 * - AI integration (Priority calculation, peer reliability)
 */
@Module
@InstallIn(SingletonComponent::class)
object SyncModule {

    /**
     * Provides coroutine scope for sync operations
     */
    @Provides
    @Singleton
    @Named("SyncScope")
    fun provideSyncScope(): CoroutineScope {
        return CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    }
}