package com.aethernet.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aethernet.data.db.converters.*
import com.aethernet.data.db.dao.*
import com.aethernet.data.entities.*
import java.lang.ref.WeakReference

/**
 * Main Room database for AetherNet application - COMPLETE VERSION 9
 * Manages all local data storage including peers, messages, routes, chunks, and sync metadata
 * Supports offline-first architecture with full sync capabilities
 * 
 * Database versioning:
 * - Version 1-3: Original schema
 * - Version 4: Removed legacy FriendEntity
 * - Version 5: Temporary removal of entities without DAOs
 * - Version 6: Added RouteEntity with RouteDao
 * - Version 7: Added MessageEntity with MessageDao
 * - Version 8: Added ChunkEntity with ChunkDao
 * - Version 9: Added SyncMetadataEntity with SyncMetadataDao (CURRENT - COMPLETE)
 * 
 * @author AetherNet+ Development Team
 * @version 9.0
 */
@Database(
    entities = [
        PeerEntity::class,
        MessageEntity::class,
        RouteEntity::class,
        ChunkEntity::class,
        SyncMetadataEntity::class,
        FriendEntity::class,
        FriendRequestEntity::class,
        PendingFriendAction::class
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(
    DateConverter::class,
    MessageTypeConverter::class,
    TransportTypeConverter::class
)
abstract class AetherDatabase : RoomDatabase() {
    
    // ==================== DAO DECLARATIONS ====================
    
    /**
     * PeerDao - Mesh network peer management
     */
    abstract fun peerDao(): PeerDao
    
    /**
     * MessageDao - Message storage and conversation management
     */
    abstract fun messageDao(): MessageDao
    
    /**
     * RouteDao - Routing table management
     */
    abstract fun routeDao(): RouteDao
    
    /**
     * ChunkDao - File chunk management for large transfers
     */
    abstract fun chunkDao(): ChunkDao
    
    /**
     * SyncMetadataDao - Synchronization metadata management
     */
    abstract fun syncMetadataDao(): SyncMetadataDao
    
    /**
     * FriendDao - Friend relationship management
     */
    abstract fun friendDao(): com.aethernet.data.db.dao.FriendDao
    
    /**
     * PendingFriendActionDao - Offline friend action queue
     */
    abstract fun pendingFriendActionDao(): PendingFriendActionDao
    
    companion object {
        private const val DATABASE_NAME = "aethernet_database"
        
        @Volatile
        private var INSTANCE: AetherDatabase? = null
        
        /**
         * Get database instance (singleton pattern)
         */
        fun getInstance(context: Context): AetherDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }
        
        /**
         * Build database with migrations and configurations
         */
        private fun buildDatabase(context: Context): AetherDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AetherDatabase::class.java,
                DATABASE_NAME
            ).apply {
                // Add ALL migrations
                addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10
                )
                
                // Enable multi-instance invalidation
                enableMultiInstanceInvalidation()
                
                // Set journal mode for better concurrent access
                setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                
                // Add callback for database creation
                addCallback(DATABASE_CALLBACK)
            }.build()
        }
        
        // ==================== MIGRATIONS ====================
        
        /**
         * Migration from version 1 to 2
         * Adds support for file chunks
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add chunks table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS chunks (
                        chunkId TEXT PRIMARY KEY NOT NULL,
                        transferId TEXT NOT NULL,
                        messageId TEXT,
                        fileName TEXT NOT NULL,
                        totalFileSize INTEGER NOT NULL,
                        chunkIndex INTEGER NOT NULL,
                        totalChunks INTEGER NOT NULL,
                        data TEXT,
                        chunkSize INTEGER NOT NULL,
                        fileOffset INTEGER NOT NULL,
                        checksum TEXT NOT NULL,
                        status TEXT NOT NULL,
                        attemptCount INTEGER NOT NULL DEFAULT 0,
                        maxAttempts INTEGER NOT NULL DEFAULT 3,
                        createdAt INTEGER NOT NULL,
                        transmittedAt INTEGER,
                        acknowledgedAt INTEGER,
                        senderPeerId TEXT NOT NULL,
                        receiverPeerId TEXT NOT NULL,
                        transportUsed TEXT,
                        transmissionTime INTEGER,
                        compressionType TEXT NOT NULL DEFAULT 'NONE',
                        originalSize INTEGER,
                        encryptionKeyId TEXT,
                        priority INTEGER NOT NULL DEFAULT 5,
                        errorMessage TEXT,
                        mimeType TEXT,
                        isVerified INTEGER NOT NULL DEFAULT 0,
                        localPath TEXT,
                        FOREIGN KEY(messageId) REFERENCES messages(messageId) ON DELETE CASCADE
                    )
                """)
                
                database.execSQL("CREATE INDEX index_chunks_transferId_chunkIndex ON chunks(transferId, chunkIndex)")
                database.execSQL("CREATE INDEX index_chunks_messageId ON chunks(messageId)")
                database.execSQL("CREATE INDEX index_chunks_status ON chunks(status)")
            }
        }
        
        /**
         * Migration from version 2 to 3
         * Adds AI optimization fields
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add AI fields to routes
                database.execSQL("ALTER TABLE routes ADD COLUMN aiPredictedReliability REAL")
                database.execSQL("ALTER TABLE routes ADD COLUMN energyEfficiency INTEGER DEFAULT 50")
                database.execSQL("ALTER TABLE routes ADD COLUMN stabilityScore INTEGER DEFAULT 50")
                
                // Add battery tracking to peers
                database.execSQL("ALTER TABLE peers ADD COLUMN batteryLevel INTEGER")
                database.execSQL("ALTER TABLE peers ADD COLUMN apiLevel INTEGER")
                database.execSQL("ALTER TABLE peers ADD COLUMN appVersion TEXT")
            }
        }
        
        /**
         * Migration from version 3 to 4
         * Removes legacy FriendEntity
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("DROP TABLE IF EXISTS friends")
            }
        }
        
        /**
         * Migration from version 4 to 5
         * Temporary removal of tables without DAOs
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("DROP TABLE IF EXISTS messages")
                database.execSQL("DROP TABLE IF EXISTS routes")
                database.execSQL("DROP TABLE IF EXISTS chunks")
                database.execSQL("DROP TABLE IF EXISTS sync_metadata")
            }
        }
        
        /**
         * Migration from version 5 to 6
         * Recreates routes table with RouteDao
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS routes (
                        routeId TEXT PRIMARY KEY NOT NULL,
                        sourcePeerId TEXT NOT NULL,
                        destinationPeerId TEXT NOT NULL,
                        nextHopPeerId TEXT NOT NULL,
                        fullPath TEXT NOT NULL,
                        hopCount INTEGER NOT NULL,
                        routingProtocol TEXT NOT NULL,
                        metric INTEGER NOT NULL,
                        qualityScore INTEGER NOT NULL,
                        averageLatency INTEGER NOT NULL,
                        packetLoss REAL NOT NULL DEFAULT 0.0,
                        bandwidth INTEGER,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        isPrimary INTEGER NOT NULL DEFAULT 0,
                        sequenceNumber INTEGER NOT NULL DEFAULT 0,
                        lifetime INTEGER NOT NULL DEFAULT 0,
                        lastUpdated INTEGER NOT NULL,
                        lastUsed INTEGER,
                        successfulTransmissions INTEGER NOT NULL DEFAULT 0,
                        failedTransmissions INTEGER NOT NULL DEFAULT 0,
                        totalDataTransmitted INTEGER NOT NULL DEFAULT 0,
                        averageThroughput INTEGER,
                        routeType TEXT NOT NULL DEFAULT 'MULTI_HOP',
                        protocolSpecificData TEXT,
                        aiPredictedReliability REAL,
                        energyEfficiency INTEGER DEFAULT 50,
                        stabilityScore INTEGER DEFAULT 50,
                        isBackupRoute INTEGER NOT NULL DEFAULT 0,
                        preferenceScore INTEGER DEFAULT 50,
                        blacklistedUntil INTEGER,
                        tags TEXT
                    )
                """)
                
                database.execSQL("CREATE INDEX index_routes_destinationPeerId ON routes(destinationPeerId)")
                database.execSQL("CREATE INDEX index_routes_nextHopPeerId ON routes(nextHopPeerId)")
                database.execSQL("CREATE INDEX index_routes_isActive ON routes(isActive)")
                database.execSQL("CREATE INDEX index_routes_routingProtocol ON routes(routingProtocol)")
                database.execSQL("CREATE INDEX index_routes_lastUpdated ON routes(lastUpdated)")
            }
        }
        
        /**
         * Migration from version 6 to 7
         * Recreates messages table with MessageDao
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS messages (
                        messageId TEXT PRIMARY KEY NOT NULL,
                        conversationId TEXT NOT NULL,
                        senderPeerId TEXT NOT NULL,
                        recipientPeerId TEXT NOT NULL,
                        messageType TEXT NOT NULL DEFAULT 'TEXT',
                        content TEXT NOT NULL,
                        preview TEXT,
                        timestamp INTEGER NOT NULL,
                        deliveryStatus TEXT NOT NULL DEFAULT 'PENDING',
                        deliveredAt INTEGER,
                        readAt INTEGER,
                        needsSync INTEGER NOT NULL DEFAULT 0,
                        isEncrypted INTEGER NOT NULL DEFAULT 1,
                        encryptionKeyId TEXT,
                        signature TEXT,
                        fileInfo TEXT,
                        transferProgress INTEGER NOT NULL DEFAULT 0,
                        localFilePath TEXT,
                        replyToMessageId TEXT,
                        isEdited INTEGER NOT NULL DEFAULT 0,
                        editedAt INTEGER,
                        isDeleted INTEGER NOT NULL DEFAULT 0,
                        priority INTEGER NOT NULL DEFAULT 5,
                        ttlSeconds INTEGER,
                        expiresAt INTEGER,
                        retryCount INTEGER NOT NULL DEFAULT 0,
                        maxRetries INTEGER NOT NULL DEFAULT 3,
                        routePath TEXT,
                        transportUsed TEXT,
                        chunkIds TEXT,
                        isBroadcast INTEGER NOT NULL DEFAULT 0,
                        reactions TEXT,
                        forwardCount INTEGER NOT NULL DEFAULT 0,
                        metadata TEXT,
                        syncVersion INTEGER NOT NULL DEFAULT 0,
                        sourceDeviceId TEXT,
                        isStarred INTEGER NOT NULL DEFAULT 0,
                        errorMessage TEXT,
                        FOREIGN KEY(senderPeerId) REFERENCES peers(peerId) ON DELETE CASCADE,
                        FOREIGN KEY(recipientPeerId) REFERENCES peers(peerId) ON DELETE CASCADE
                    )
                """)
                
                database.execSQL("CREATE INDEX index_messages_senderPeerId ON messages(senderPeerId)")
                database.execSQL("CREATE INDEX index_messages_recipientPeerId ON messages(recipientPeerId)")
                database.execSQL("CREATE INDEX index_messages_conversationId ON messages(conversationId)")
                database.execSQL("CREATE INDEX index_messages_timestamp ON messages(timestamp)")
                database.execSQL("CREATE INDEX index_messages_deliveryStatus ON messages(deliveryStatus)")
                database.execSQL("CREATE INDEX index_messages_needsSync ON messages(needsSync)")
            }
        }
        
        /**
         * Migration from version 7 to 8
         * Recreates chunks table with ChunkDao
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS chunks (
                        chunkId TEXT PRIMARY KEY NOT NULL,
                        transferId TEXT NOT NULL,
                        messageId TEXT,
                        fileName TEXT NOT NULL,
                        totalFileSize INTEGER NOT NULL,
                        chunkIndex INTEGER NOT NULL,
                        totalChunks INTEGER NOT NULL,
                        data TEXT,
                        chunkSize INTEGER NOT NULL,
                        fileOffset INTEGER NOT NULL,
                        checksum TEXT NOT NULL,
                        status TEXT NOT NULL,
                        attemptCount INTEGER NOT NULL DEFAULT 0,
                        maxAttempts INTEGER NOT NULL DEFAULT 3,
                        createdAt INTEGER NOT NULL,
                        transmittedAt INTEGER,
                        acknowledgedAt INTEGER,
                        senderPeerId TEXT NOT NULL,
                        receiverPeerId TEXT NOT NULL,
                        transportUsed TEXT,
                        transmissionTime INTEGER,
                        compressionType TEXT NOT NULL DEFAULT 'NONE',
                        originalSize INTEGER,
                        encryptionKeyId TEXT,
                        priority INTEGER NOT NULL DEFAULT 5,
                        errorMessage TEXT,
                        mimeType TEXT,
                        isVerified INTEGER NOT NULL DEFAULT 0,
                        localPath TEXT,
                        FOREIGN KEY(messageId) REFERENCES messages(messageId) ON DELETE CASCADE
                    )
                """)
                
                database.execSQL("CREATE UNIQUE INDEX index_chunks_transferId_chunkIndex ON chunks(transferId, chunkIndex)")
                database.execSQL("CREATE INDEX index_chunks_messageId ON chunks(messageId)")
                database.execSQL("CREATE INDEX index_chunks_status ON chunks(status)")
                database.execSQL("CREATE INDEX index_chunks_createdAt ON chunks(createdAt)")
            }
        }
        
        /**
         * Migration from version 8 to 9
         * Recreates sync_metadata table with SyncMetadataDao
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS sync_metadata (
                        syncId TEXT PRIMARY KEY NOT NULL,
                        entityType TEXT NOT NULL,
                        entityId TEXT NOT NULL,
                        localVersion INTEGER NOT NULL,
                        remoteVersion INTEGER,
                        lastSyncedAt INTEGER,
                        syncStatus TEXT NOT NULL,
                        conflictResolution TEXT NOT NULL,
                        localHash TEXT NOT NULL,
                        remoteHash TEXT,
                        merkleHash TEXT,
                        parentMerkleHash TEXT,
                        syncPriority INTEGER NOT NULL DEFAULT 5,
                        deviceId TEXT NOT NULL,
                        userId TEXT,
                        syncAttempts INTEGER NOT NULL DEFAULT 0,
                        maxSyncAttempts INTEGER NOT NULL DEFAULT 5,
                        lastSyncError TEXT,
                        needsManualResolution INTEGER NOT NULL DEFAULT 0,
                        deletedLocally INTEGER NOT NULL DEFAULT 0,
                        deletedRemotely INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """)
                
                database.execSQL("CREATE INDEX index_sync_metadata_entityType ON sync_metadata(entityType)")
                database.execSQL("CREATE INDEX index_sync_metadata_entityId ON sync_metadata(entityId)")
                database.execSQL("CREATE INDEX index_sync_metadata_syncStatus ON sync_metadata(syncStatus)")
                database.execSQL("CREATE INDEX index_sync_metadata_lastSyncedAt ON sync_metadata(lastSyncedAt)")
                database.execSQL("CREATE INDEX index_sync_metadata_needsManualResolution ON sync_metadata(needsManualResolution)")
            }
        }
        
        /**
         * Migration from version 9 to 10
         * Adds friends, friend_requests, and pending_friend_actions tables
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Create friends table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS friends (
                        oduserId TEXT PRIMARY KEY NOT NULL,
                        displayName TEXT NOT NULL,
                        publicKey TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'PENDING_OUTGOING',
                        initiatedBy TEXT NOT NULL,
                        requestId TEXT,
                        createdAt INTEGER NOT NULL,
                        acceptedAt INTEGER,
                        confirmedAt INTEGER,
                        lastSeenAt INTEGER NOT NULL DEFAULT 0,
                        isOnline INTEGER NOT NULL DEFAULT 0,
                        trustScore REAL NOT NULL DEFAULT 1.0,
                        mutuallyVerified INTEGER NOT NULL DEFAULT 0,
                        isMuted INTEGER NOT NULL DEFAULT 0,
                        isFavorite INTEGER NOT NULL DEFAULT 0
                    )
                """)
                database.execSQL("CREATE UNIQUE INDEX index_friends_oduserId ON friends(oduserId)")
                database.execSQL("CREATE INDEX index_friends_status ON friends(status)")
                database.execSQL("CREATE INDEX index_friends_lastSeenAt ON friends(lastSeenAt)")
                
                // Create friend_requests table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS friend_requests (
                        requestId TEXT PRIMARY KEY NOT NULL,
                        fromUserId TEXT NOT NULL,
                        fromPublicKey TEXT NOT NULL,
                        fromDisplayName TEXT NOT NULL,
                        toUserId TEXT NOT NULL,
                        direction TEXT NOT NULL,
                        signature TEXT NOT NULL,
                        nonce TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'PENDING',
                        createdAt INTEGER NOT NULL,
                        expiresAt INTEGER NOT NULL,
                        respondedAt INTEGER,
                        responseSignature TEXT,
                        errorMessage TEXT
                    )
                """)
                database.execSQL("CREATE UNIQUE INDEX index_friend_requests_requestId ON friend_requests(requestId)")
                database.execSQL("CREATE INDEX index_friend_requests_fromUserId_toUserId ON friend_requests(fromUserId, toUserId)")
                database.execSQL("CREATE INDEX index_friend_requests_status ON friend_requests(status)")
                database.execSQL("CREATE INDEX index_friend_requests_direction ON friend_requests(direction)")
                database.execSQL("CREATE INDEX index_friend_requests_expiresAt ON friend_requests(expiresAt)")
                
                // Create pending_friend_actions table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS pending_friend_actions (
                        actionId TEXT PRIMARY KEY NOT NULL,
                        targetUserId TEXT NOT NULL,
                        targetPublicKey TEXT,
                        targetDisplayName TEXT,
                        actionType TEXT NOT NULL,
                        payload TEXT NOT NULL,
                        signature TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'QUEUED',
                        createdAt INTEGER NOT NULL,
                        nextRetryAt INTEGER NOT NULL,
                        retryCount INTEGER NOT NULL DEFAULT 0,
                        maxRetries INTEGER NOT NULL DEFAULT 100,
                        lastError TEXT,
                        completedAt INTEGER,
                        lastAttemptAt INTEGER
                    )
                """)
                database.execSQL("CREATE UNIQUE INDEX index_pending_friend_actions_actionId ON pending_friend_actions(actionId)")
                database.execSQL("CREATE INDEX index_pending_friend_actions_targetUserId ON pending_friend_actions(targetUserId)")
                database.execSQL("CREATE INDEX index_pending_friend_actions_status ON pending_friend_actions(status)")
                database.execSQL("CREATE INDEX index_pending_friend_actions_nextRetryAt ON pending_friend_actions(nextRetryAt)")
                database.execSQL("CREATE INDEX index_pending_friend_actions_actionType ON pending_friend_actions(actionType)")
            }
        }
        
        // ==================== DATABASE CALLBACK ====================
        
        private val DATABASE_CALLBACK = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                // Enable foreign key constraints
                db.execSQL("PRAGMA foreign_keys = ON")
                
                // Set up database optimization
                db.execSQL("PRAGMA synchronous = NORMAL")
                db.execSQL("PRAGMA temp_store = MEMORY")
                db.execSQL("PRAGMA mmap_size = 30000000000")
                
                // Create performance indices
                createPerformanceIndices(db)
            }
            
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL("PRAGMA foreign_keys = ON")
                db.execSQL("PRAGMA optimize")
            }
        }
        
        /**
         * Create additional indices for query performance
         */
        private fun createPerformanceIndices(db: SupportSQLiteDatabase) {
            // Composite indices for common query patterns
            db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_conversation_timestamp ON messages(conversationId, timestamp DESC)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_routes_destination_active ON routes(destinationPeerId, isActive)")
        }
        
        /**
         * Clear all data from database (for testing/debug)
         */
        suspend fun clearDatabase(context: Context) {
            getInstance(context).apply {
                clearAllTables()
            }
        }
    }
}
