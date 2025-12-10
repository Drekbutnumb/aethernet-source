package com.aethernet.di

import android.content.Context
import com.aethernet.ai.AdaptiveIntelligenceEngine
import com.aethernet.combat.CombatModeManagerEnhanced
import com.aethernet.core.NodeIdentityManager
import com.aethernet.data.db.dao.FriendDao
import com.aethernet.data.db.dao.MessageDao
import com.aethernet.data.remote.api.ChatApi
import com.aethernet.data.remote.api.FriendApi
import com.aethernet.data.remote.api.FileApi
import com.aethernet.data.remote.websocket.ChatWebSocketClient
import com.aethernet.data.sync.CloudSyncManager
import com.aethernet.data.repository.MessageRepository
import com.aethernet.filetransfer.FileTransferService
import com.aethernet.friends.service.FriendsService
import com.aethernet.messaging.reliability.ReliableMessenger
import com.aethernet.network.nodemap.NodeMapService
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.StoreAndForwardManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.peer.PeerRepository
import com.aethernet.telemetry.TelemetryAggregator
import com.aethernet.ui.messaging.MessagingRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * MESSAGING MODULE - HILT DEPENDENCY INJECTION
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Provides MessagingRepository with all required dependencies.
 * All dependencies are already provided by NetworkModule.kt and CloudModule.kt
 */
@Module
@InstallIn(SingletonComponent::class)
object MessagingModule {

    @Provides
    @Singleton
    fun provideMessagingRepository(
        @ApplicationContext context: Context,
        messageDao: MessageDao,
        messageRepository: MessageRepository,
        reliableMessenger: ReliableMessenger,
        messageRouter: MessageRouter,
        storeAndForwardManager: StoreAndForwardManager,
        fileTransferService: FileTransferService,
        secureChannel: SecureChannel,
        friendsService: FriendsService,
        friendDao: FriendDao,
        networkEventBus: NetworkEventBus,
        nodeMapService: NodeMapService,
        combatModeManager: CombatModeManagerEnhanced,
        aiEngine: AdaptiveIntelligenceEngine,
        peerRepository: PeerRepository,
        nodeIdentityManager: NodeIdentityManager,
        telemetryAggregator: TelemetryAggregator,
        // Cloud API dependencies
        chatApi: ChatApi,
        friendApi: FriendApi,
        fileApi: FileApi,
        webSocketClient: ChatWebSocketClient,
        cloudSyncManager: CloudSyncManager
    ): MessagingRepository {
        return MessagingRepository(
            context = context,
            messageDao = messageDao,
            messageRepository = messageRepository,
            reliableMessenger = reliableMessenger,
            messageRouter = messageRouter,
            storeAndForwardManager = storeAndForwardManager,
            fileTransferService = fileTransferService,
            secureChannel = secureChannel,
            friendsService = friendsService,
            friendDao = friendDao,
            networkEventBus = networkEventBus,
            nodeMapService = nodeMapService,
            combatModeManager = combatModeManager,
            aiEngine = aiEngine,
            peerRepository = peerRepository,
            nodeIdentityManager = nodeIdentityManager,
            telemetryAggregator = telemetryAggregator,
            // Cloud API
            chatApi = chatApi,
            friendApi = friendApi,
            fileApi = fileApi,
            webSocketClient = webSocketClient,
            cloudSyncManager = cloudSyncManager
        )
    }
}