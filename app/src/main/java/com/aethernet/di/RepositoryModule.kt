package com.aethernet.di

import android.content.Context
import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.db.dao.*
import com.aethernet.data.repository.*
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.RoutingTable
import com.aethernet.security.CryptoManager
import com.aethernet.sync.SyncManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Repository Module - Provides all repository implementations
 *
 * Repositories provide business logic layer between Services/Managers and DAOs
 * NO duplicate DAO methods - only coordination and business logic!
 *
 * @author AetherNet+ Development Team
 * @version 10.0
 */
@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    /**
     * Provides FriendRepository
     * Business logic: validation, sync coordination, peer integration
     */
    @Provides
    @Singleton
    fun provideFriendRepository(
        friendDao: FriendDao,
        pendingFriendActionDao: PendingFriendActionDao,
        peerDao: PeerDao,
        syncManager: SyncManager,
        eventBus: NetworkEventBus,
        @Named("RepositoryScope") scope: CoroutineScope
    ): FriendRepository {
        return FriendRepository(
            friendDao = friendDao,
            pendingActionDao = pendingFriendActionDao,
            peerDao = peerDao,
            syncManager = syncManager,
            eventBus = eventBus,
            scope = scope
        )
    }

    /**
     * Provides MessageRepository
     * Business logic: encryption, delivery tracking, retry logic
     */
    @Provides
    @Singleton
    fun provideMessageRepository(
        messageDao: MessageDao,
        cryptoManager: CryptoManager,
        messageRouter: MessageRouter,
        eventBus: NetworkEventBus,
        @Named("RepositoryScope") scope: CoroutineScope,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        peerRepository: com.aethernet.peer.PeerRepository,
        nodeIdentityManager: NodeIdentityManager  // ADD THIS
    ): MessageRepository {
        return MessageRepository(
            messageDao = messageDao,
            cryptoManager = cryptoManager,
            messageRouter = messageRouter,
            eventBus = eventBus,
            scope = scope,
            friendDao = friendDao,
            peerRepository = peerRepository,
            nodeIdentityManager = nodeIdentityManager  // ADD THIS
        )
    }

    /**
     * Provides RoutingRepository
     * Business logic: route persistence, memory-database bridge, analytics
     */
    @Provides
    @Singleton
    fun provideRoutingRepository(
        routeDao: RouteDao,
        routingTable: RoutingTable,
        eventBus: NetworkEventBus,
        @Named("RepositoryScope") scope: CoroutineScope
    ): RoutingRepository {
        return RoutingRepository(
            routeDao = routeDao,
            routingTable = routingTable,
            eventBus = eventBus,
            scope = scope
        )
    }

    /**
     * Provides SyncRepository
     * Business logic: conflict resolution, sync orchestration, multi-device coordination
     */
    @Provides
    @Singleton
    fun provideSyncRepository(
        @ApplicationContext context: Context,
        syncMetadataDao: SyncMetadataDao,
        syncManager: SyncManager,
        eventBus: NetworkEventBus,
        @Named("RepositoryScope") scope: CoroutineScope
    ): SyncRepository {
        return SyncRepository(
            context = context,
            syncMetadataDao = syncMetadataDao,
            syncManager = syncManager,
            eventBus = eventBus,
            scope = scope
        )
    }

    /**
     * Provides coroutine scope for repository operations
     */
    @Provides
    @Singleton
    @Named("RepositoryScope")
    fun provideRepositoryScope(): CoroutineScope {
        return CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}