package com.aethernet.di

import android.content.Context
import androidx.room.Room
import com.aethernet.data.db.AetherDatabase
import com.aethernet.data.db.dao.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Dependency injection module for database-related components - COMPLETE VERSION
 * Provides singleton instances of Room database and ALL DAOs
 * Handles database migrations and configuration
 * 
 * All DAOs are now available:
 * - PeerDao: Mesh network peer management
 * - MessageDao: Message storage and conversations
 * - RouteDao: Routing table management
 * - ChunkDao: File chunk management
 * - SyncMetadataDao: Synchronization metadata
 * 
 * @author AetherNet+ Development Team
 * @version 9.0
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val DATABASE_NAME = "aethernet_database"

    /**
     * Provides singleton instance of AetherDatabase (Version 9 - COMPLETE)
     * Configures database with ALL migrations, fallback strategies, and optimizations
     */
    @Provides
    @Singleton
    fun provideAetherDatabase(@ApplicationContext context: Context): AetherDatabase {
        return Room.databaseBuilder(
            context,
            AetherDatabase::class.java,
            DATABASE_NAME
        ).apply {
            // Enable multi-instance invalidation for better performance
            enableMultiInstanceInvalidation()
            
            // Add ALL migrations
            addMigrations(
                AetherDatabase.MIGRATION_1_2,
                AetherDatabase.MIGRATION_2_3,
                AetherDatabase.MIGRATION_3_4,
                AetherDatabase.MIGRATION_4_5,
                AetherDatabase.MIGRATION_5_6,
                AetherDatabase.MIGRATION_6_7,
                AetherDatabase.MIGRATION_7_8,
                AetherDatabase.MIGRATION_8_9,
                AetherDatabase.MIGRATION_9_10
            )
            
            // Enable write-ahead logging for better concurrent access
            setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        }.build()
    }

    /**
     * Provides PeerDao for peer data access
     * Manages mesh network peers, discovery, and connection tracking
     */
    @Provides
    @Singleton
    fun providePeerDao(database: AetherDatabase): PeerDao {
        return database.peerDao()
    }

    /**
     * Provides MessageDao for message data access
     * Manages conversations, delivery status, and message storage
     */
    @Provides
    @Singleton
    fun provideMessageDao(database: AetherDatabase): MessageDao {
        return database.messageDao()
    }

    /**
     * Provides RouteDao for routing data access
     * Manages routing tables, route discovery, and path selection
     */
    @Provides
    @Singleton
    fun provideRouteDao(database: AetherDatabase): RouteDao {
        return database.routeDao()
    }

    /**
     * Provides ChunkDao for file chunk data access
     * Manages large file transfers, chunk verification, and progress tracking
     */
    @Provides
    @Singleton
    fun provideChunkDao(database: AetherDatabase): ChunkDao {
        return database.chunkDao()
    }

    /**
     * Provides SyncMetadataDao for sync metadata access
     * Manages synchronization state, conflict resolution, and version tracking
     */
    @Provides
    @Singleton
    fun provideSyncMetadataDao(database: AetherDatabase): SyncMetadataDao {
        return database.syncMetadataDao()
    }
    
    /**
     * Provides FriendDao for friend data access
     * Manages friend relationships, requests, and mutual consent
     */
    @Provides
    @Singleton
    fun provideFriendDao(database: AetherDatabase): com.aethernet.data.db.dao.FriendDao {
        return database.friendDao()
    }
    
    /**
     * Provides PendingFriendActionDao for offline friend action queue
     * Manages queued friend operations for offline-first delivery
     */
    @Provides
    @Singleton
    fun providePendingFriendActionDao(database: AetherDatabase): PendingFriendActionDao {
        return database.pendingFriendActionDao()
    }
}
