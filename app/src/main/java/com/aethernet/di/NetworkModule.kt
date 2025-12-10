package com.aethernet.di

import android.content.Context
import androidx.room.Room
import com.aethernet.ai.*
import com.aethernet.combat.*
import com.aethernet.network.connection.*
import com.aethernet.core.NetworkProfileManager
import com.aethernet.core.TransportType
import com.aethernet.data.repository.*
import com.aethernet.data.db.dao.MessageDao
import com.aethernet.discovery.MeshDiscoveryService
import com.aethernet.filetransfer.ChunkSizeOptimizer
import com.aethernet.filetransfer.FileTransferRetryPolicy
import com.aethernet.filetransfer.FileTransferService
import com.aethernet.filetransfer.FileTransferServiceImpl
import com.aethernet.filetransfer.NetworkReconnectObserver
import com.aethernet.filetransfer.chunking.*
import com.aethernet.friends.service.*
import com.aethernet.data.db.dao.PendingFriendActionDao
import com.aethernet.gateway.TunnelOverMeshManager
import com.aethernet.memory.MemoryPressureManager
import com.aethernet.messaging.reliability.*
import com.aethernet.network.monitoring.NetworkStatisticsCollector
import com.aethernet.network.monitoring.NodeLocationService
import com.aethernet.network.monitoring.TelemetryPipeline
import com.aethernet.network.nodemap.*
import com.aethernet.network.orchestrator.HybridOrchestrator
import com.aethernet.network.orchestrator.NetworkEventBus
import com.aethernet.network.orchestrator.NetworkOrchestrator
import com.aethernet.network.routing.AdaptiveRoutingEngine
import com.aethernet.network.routing.AodvModule
import com.aethernet.network.routing.BatmanModule
import com.aethernet.network.routing.MessageRouter
import com.aethernet.network.routing.OlsrModule
import com.aethernet.network.routing.RouteScoring
import com.aethernet.network.routing.RoutingTable
import com.aethernet.security.EncryptionCodec
import com.aethernet.network.security.KeyManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.security.TrustManager
import com.aethernet.network.transport.BluetoothLeTransport
import com.aethernet.network.transport.BluetoothTransport
import com.aethernet.network.transport.NearbyTransport
import com.aethernet.network.transport.TransportManager
import com.aethernet.network.transport.WifiAwareTransport
import com.aethernet.network.transport.WifiDirectTransport
import com.aethernet.orchestrator.*
import com.aethernet.peer.PeerRepository
import com.aethernet.policy.manager.*
import com.aethernet.scheduler.NetworkTaskScheduler
import com.aethernet.presence.*
import com.aethernet.security.CryptoManager
import com.aethernet.sync.*
import com.aethernet.telemetry.*
import com.aethernet.transport.PowerMode
import com.aethernet.network.transport.PowerProfile
import com.aethernet.transport.congestion.DualWindowCongestionController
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
import com.aethernet.security.ProtocolCodec
import com.aethernet.security.SecureChannelFactory
import com.aethernet.service.BeaconService
import com.aethernet.network.transport.HotspotTransport


/**
 * COMPLETE NetworkModule - All Dependency Injection for AetherNet+
 *
 * INCLUDES ALL ENHANCEMENTS FROM REPORTS:
 * ✅ All 5 transports properly registered
 * ✅ AI Engine for adaptive intelligence
 * ✅ Task scheduler for network operations
 * ✅ Node profiles and reputation
 * ✅ Advanced routing with mobility prediction
 * ✅ All messaging, file transfer, combat mode components
 * ✅ Telemetry and monitoring
 * ✅ Proper structure with ALL providers inside module
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // CORE INFRASTRUCTURE
    // CORE INFRASTRUCTURE
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    @Named("NetworkScope")
    fun provideNetworkScope(): CoroutineScope {
        return CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @Provides
    @Singleton
    fun provideNodeIdentityManager(
        @ApplicationContext context: Context,
        sessionRepository: com.aethernet.auth.domain.repositories.SessionRepository
    ): com.aethernet.core.NodeIdentityManager {
        return com.aethernet.core.NodeIdentityManager(context, sessionRepository)
    }

    @Provides
    @Named("LocalNodeId")
    fun provideLocalNodeId(identityManager: com.aethernet.core.NodeIdentityManager): String {
        return identityManager.localNodeId
    }

    @Provides
    @Singleton
    fun provideNetworkEventBus(): NetworkEventBus {
        return NetworkEventBus()
    }

    @Provides
    @Singleton
    fun providePeerRepository(): com.aethernet.peer.PeerRepository {
        return com.aethernet.peer.PeerRepository()
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // DEVICE CAPABILITY INTEGRATION (MANDATORY)
    // DEVICE CAPABILITY INTEGRATION (MANDATORY)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideNetworkProfileManager(
        @ApplicationContext context: Context
    ): NetworkProfileManager {
        return NetworkProfileManager(context)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // AI INTELLIGENCE ENGINE (NEW - ENHANCEMENT 3.1)
    // AI INTELLIGENCE ENGINE (NEW - ENHANCEMENT 3.1)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideAdaptiveIntelligenceEngine(
        statsCollector: NetworkStatisticsCollector
    ): AdaptiveIntelligenceEngine {
        return AdaptiveIntelligenceEngine(statsCollector)
    }

    @Provides
    @Singleton
    fun provideNetworkAiAdvisor(
        aiEngine: AdaptiveIntelligenceEngine,
        telemetryAggregator: TelemetryAggregator,
        statsCollector: NetworkStatisticsCollector
    ): NetworkAiAdvisor {
        return NetworkAiAdvisor(aiEngine, telemetryAggregator, statsCollector)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // TRANSPORT LAYER - ALL 5 TRANSPORTS
    // TRANSPORT LAYER - ALL 5 TRANSPORTS
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideWifiDirectTransport(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        congestionController: DualWindowCongestionController,
        friendDao: com.aethernet.data.db.dao.FriendDao
    ): WifiDirectTransport {
        return WifiDirectTransport(context, eventBus, congestionController, friendDao)
    }

    @Provides
    @Singleton
    fun provideBluetoothTransport(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        congestionController: DualWindowCongestionController,
        friendDao: com.aethernet.data.db.dao.FriendDao
    ): BluetoothTransport {
        return BluetoothTransport(context, eventBus, congestionController, friendDao)
    }

    @Provides
    @Singleton
    fun provideBluetoothLeTransport(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        congestionController: DualWindowCongestionController,
        friendDao: com.aethernet.data.db.dao.FriendDao
    ): BluetoothLeTransport {
        return BluetoothLeTransport(context, eventBus, congestionController, friendDao)
    }

    @Provides
    @Singleton
    fun provideNearbyTransport(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        congestionController: DualWindowCongestionController,
        friendDao: com.aethernet.data.db.dao.FriendDao
    ): NearbyTransport {
        return NearbyTransport(context, eventBus, congestionController, friendDao)
    }

    @Provides
    @Singleton
    fun provideWifiAwareTransport(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        congestionController: DualWindowCongestionController
    ): WifiAwareTransport {
        return WifiAwareTransport(context, eventBus, congestionController)
    }

    @Provides
    @Singleton
    fun provideTransportManager(
        @ApplicationContext context: Context,
        wifiDirectTransport: WifiDirectTransport,
        bluetoothTransport: BluetoothTransport,
        bluetoothLeTransport: BluetoothLeTransport,
        nearbyTransport: NearbyTransport,
        wifiAwareTransport: WifiAwareTransport,
        hotspotTransport: com.aethernet.network.transport.HotspotTransport,
        networkProfileManager: NetworkProfileManager,
        combatModeManager: CombatModeManagerEnhanced,
        aiEngine: AdaptiveIntelligenceEngine,
        powerProfileManager: com.aethernet.power.PowerProfileManager,
        batteryOptimizer: com.aethernet.power.BatteryOptimizer,
        motionAwareness: com.aethernet.sensors.NetworkMotionAwareness,
        passiveWifiProbe: com.aethernet.discovery.PassiveWifiProbe,
        multiTransportDuplicator: com.aethernet.messaging.MultiTransportDuplicator,
        storeAndForward: com.aethernet.network.routing.StoreAndForwardManager,
        wifiDirectCoordinator: com.aethernet.orchestrator.WifiDirectGroupOwnerCoordinator,
        messageRouter: dagger.Lazy<MessageRouter>?,  // ✅ CHANGED
        peerRepository: com.aethernet.peer.PeerRepository,
        congestionController: DualWindowCongestionController,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        batchingController: com.aethernet.network.transport.NetworkBatchingController,
        eventBus: NetworkEventBus
    ): TransportManager {
        return TransportManager(
            context,
            wifiDirectTransport,
            bluetoothTransport,
            bluetoothLeTransport,
            nearbyTransport,
            wifiAwareTransport,
            hotspotTransport,
            networkProfileManager,
            combatModeManager,
            aiEngine,
            powerProfileManager,
            batteryOptimizer,
            motionAwareness,
            passiveWifiProbe,
            multiTransportDuplicator,
            storeAndForward,
            wifiDirectCoordinator,
            messageRouter,  // ✅ Pass directly - Dagger handles Lazy wrapping
            peerRepository,
            congestionController,
            friendDao,
            batchingController,
            eventBus
        )
    }

    @Provides
    @Singleton
    fun provideDualWindowCongestionController(): DualWindowCongestionController {
        return DualWindowCongestionController()
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MONITORING & TELEMETRY
    // MONITORING & TELEMETRY
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideNodeLocationService(
        @ApplicationContext context: Context
    ): NodeLocationService {
        return NodeLocationService(context)
    }

    @Provides
    @Singleton
    fun provideNetworkStatisticsCollector(): NetworkStatisticsCollector {
        return NetworkStatisticsCollector()
    }

    @Provides
    @Singleton
    fun provideTelemetryPipeline(
        statsCollector: NetworkStatisticsCollector,
        ai: AdaptiveIntelligenceEngine,
        powerProfileManager: com.aethernet.power.PowerProfileManager
    ): TelemetryPipeline {
        return TelemetryPipeline(statsCollector, ai, powerProfileManager)
    }

    @Provides
    @Singleton
    fun provideTelemetryExtensions(
        telemetryPipeline: TelemetryPipeline,
        telemetryAggregator: TelemetryAggregator
    ): TelemetryExtensions {
        return TelemetryExtensions(telemetryPipeline, telemetryAggregator)
    }

    @Provides
    @Singleton
    fun provideTelemetryAggregator(
        @ApplicationContext context: Context,
        networkProfileManager: NetworkProfileManager,
        CombatModeManagerEnhanced: CombatModeManagerEnhanced,
        ai: AdaptiveIntelligenceEngine
    ): TelemetryAggregator {
        return TelemetryAggregator(context, networkProfileManager, CombatModeManagerEnhanced, ai)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ROUTING LAYER
    // ROUTING LAYER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideRoutingTable(
        telemetry: TelemetryPipeline
    ): RoutingTable {
        return RoutingTable(telemetry)
    }

    @Provides
    @Singleton
    fun provideAdaptiveRoutingEngine(
        aiEngine: AdaptiveIntelligenceEngine,
        nodeMapService: NodeMapService,
        statsCollector: NetworkStatisticsCollector
    ): AdaptiveRoutingEngine {
        return AdaptiveRoutingEngine(aiEngine, nodeMapService, statsCollector)
    }

    @Provides
    @Singleton
    fun provideTransportMap(
        wifiDirectTransport: WifiDirectTransport,
        bluetoothTransport: BluetoothTransport,
        bluetoothLeTransport: BluetoothLeTransport,
        nearbyTransport: NearbyTransport,
        wifiAwareTransport: WifiAwareTransport
    ): Map<TransportType, @JvmSuppressWildcards com.aethernet.network.core.Transport> {
        return mapOf(
            TransportType.WIFI_DIRECT to wifiDirectTransport as com.aethernet.network.core.Transport,
            TransportType.BLUETOOTH_CLASSIC to bluetoothTransport as com.aethernet.network.core.Transport,
            TransportType.BLUETOOTH_LE to bluetoothLeTransport as com.aethernet.network.core.Transport,
            TransportType.NEARBY_CONNECTIONS to nearbyTransport as com.aethernet.network.core.Transport,
            TransportType.WIFI_AWARE to wifiAwareTransport as com.aethernet.network.core.Transport
        )
    }

    @Provides
    @Singleton
    fun provideProtocolCodec(): ProtocolCodec {
        return ProtocolCodec  // Remove ()
    }

    @Provides
    @Singleton
    fun provideEncryptionCodec(keyManager: KeyManager): EncryptionCodec {
        return EncryptionCodec
    }

    @Provides
    @Singleton
    fun provideMessageRouter(
        transports: Map<TransportType, @JvmSuppressWildcards com.aethernet.network.core.Transport>,
        protocolCodec: ProtocolCodec,
        encryptionCodec: EncryptionCodec,
        identityManager: com.aethernet.core.NodeIdentityManager,
        ai: AdaptiveIntelligenceEngine,
        nodeMapService: NodeMapService,
        securityEnforcement: com.aethernet.security.SecurityEnforcement,
        eventBus: NetworkEventBus,
        peerRepository: com.aethernet.peer.PeerRepository,
        congestionController: DualWindowCongestionController,
        partitionDetector: com.aethernet.network.partition.PartitionDetector,
        partitionQueue: com.aethernet.network.partition.PartitionAwareQueue,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        tunnelManager: dagger.Lazy<TunnelOverMeshManager>,
        policyManager: com.aethernet.policy.manager.PolicyManager,
        // NEW: Optional utility integrations for performance
        storeAndForwardManager: com.aethernet.network.routing.StoreAndForwardManager,
        multiTransportDuplicator: com.aethernet.messaging.MultiTransportDuplicator,
        memoryPressureManager: com.aethernet.memory.MemoryPressureManager
    ): MessageRouter {
        return MessageRouter(
            transports = transports,
            protocolCodec = protocolCodec,
            encryptionCodec = encryptionCodec,
            identityManager = identityManager,
            peerManager = null,  // Optional - can be added if PeerManager is needed
            routingTable = null,  // ✅ FIXED: Inner interface type - pass null
            connectionManager = null,  // ✅ FIXED: Inner interface type - pass null
            secureChannel = null,  // Optional - SecureChannel injection can be added
            keyManager = null,  // ✅ FIXED: Inner interface type - pass null
            routingEngine = null,  // ✅ FIXED: Inner interface type - pass null
            ai = ai,
            nodeMapService = nodeMapService,
            securityEnforcement = securityEnforcement,
            eventBus = eventBus,
            peerRepository = peerRepository,
            congestionController = congestionController,
            partitionDetector = partitionDetector,
            partitionQueue = partitionQueue,
            friendDao = friendDao,
            tunnelManager = tunnelManager,  // ✅ FIXED
            policyManager = policyManager,  // ✅ ADDED
            // NEW: Performance enhancements
            storeAndForwardManager = storeAndForwardManager,
            multiTransportDuplicator = multiTransportDuplicator,
            memoryPressureManager = memoryPressureManager
        )
    }

    @Provides
    @Singleton
    fun provideAodvModule(): AodvModule {
        return AodvModule()
    }

    @Provides
    @Singleton
    fun provideBatmanModule(): BatmanModule {
        return BatmanModule()
    }

    @Provides
    @Singleton
    fun provideOlsrModule(): OlsrModule {
        return OlsrModule()
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // SECURITY LAYER
    // SECURITY LAYER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideKeyManager(
        @ApplicationContext context: Context
    ): KeyManager {
        return KeyManager(context)
    }

    @Provides
    @Singleton
    fun provideTrustManager(
        @ApplicationContext context: Context,
        keyManager: KeyManager,
        eventBus: NetworkEventBus
    ): TrustManager {
        return TrustManager(context, keyManager, eventBus)
    }

    @Provides
    @Singleton
    fun provideSecureChannel(): SecureChannel {
        return SecureChannel()
    }
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // CONNECTION LAYER
    // CONNECTION LAYER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideConnectionPool(): ConnectionPool {
        return ConnectionPool()
    }

    @Provides
    @Singleton
    fun provideConnectionMetricsEngine(
        telemetryPipeline: TelemetryPipeline,
        telemetryExtensions: TelemetryExtensions
    ): ConnectionMetricsEngine {
        return ConnectionMetricsEngine(telemetryPipeline, telemetryExtensions)
    }

    @Provides
    @Singleton
    fun provideConnectionManager(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        transportManager: TransportManager,
        policyManager: PolicyManager,
        nodeMapService: NodeMapService,
        telemetryExtensions: TelemetryExtensions,
        combatModeManagerEnhanced: CombatModeManagerEnhanced,
        metricsEngine: ConnectionMetricsEngine,
        ai: AdaptiveIntelligenceEngine,
        securityEnforcement: com.aethernet.security.SecurityEnforcement,
        peerRepository: com.aethernet.peer.PeerRepository,
        congestionController: DualWindowCongestionController,
        partitionDetector: com.aethernet.network.partition.PartitionDetector,
        partitionQueue: com.aethernet.network.partition.PartitionAwareQueue,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        messageRouter: MessageRouter  // ADD THIS
    ): ConnectionManager {
        return ConnectionManager(
            context,
            eventBus,
            transportManager,
            policyManager,
            nodeMapService,
            telemetryExtensions,
            combatModeManagerEnhanced,
            metricsEngine,
            ai,
            securityEnforcement,
            peerRepository,
            congestionController,
            partitionDetector,
            partitionQueue,
            friendDao,
            messageRouter  // ADD THIS
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // PRESENCE & NODE MAP
    // PRESENCE & NODE MAP
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun providePresenceRepository(): PresenceRepository {
        return PresenceRepository()
    }

    @Provides
    @Singleton
    fun provideNodeMapService(
        presenceRepository: PresenceRepository,
        telemetryExtensions: dagger.Lazy<TelemetryExtensions>,
        ai: AdaptiveIntelligenceEngine,
        eventBus: NetworkEventBus
    ): NodeMapService {
        return NodeMapService(presenceRepository, telemetryExtensions, ai, eventBus)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // COMBAT MODE
    // COMBAT MODE
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════



    @Provides
    @Singleton
    fun provideCombatModeManagerEnhanced(
        transportManager: dagger.Lazy<TransportManager>,  // ✅ CHANGED
        meshDiscoveryService: dagger.Lazy<MeshDiscoveryService>,
        aiEngine: AdaptiveIntelligenceEngine,
        routingEngine: AdaptiveRoutingEngine,
        eventBus: NetworkEventBus
    ): CombatModeManagerEnhanced {
        return CombatModeManagerEnhanced(
            transportManager,  // Pass Lazy directly
            meshDiscoveryService,
            aiEngine,
            routingEngine,
            eventBus
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // POLICY MANAGER
    // POLICY MANAGER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun providePolicyManager(
        @ApplicationContext context: Context,
        statsCollector: NetworkStatisticsCollector,
        combatModeManagerEnhanced: CombatModeManagerEnhanced,
        networkProfileManager: NetworkProfileManager,
        peerReputation: com.aethernet.reputation.EnhancedPeerReputation,
        ai: AdaptiveIntelligenceEngine,
        peerRepository: com.aethernet.peer.PeerRepository,
        nodeMapService: NodeMapService,
        deviceCapabilities: com.aethernet.core.DeviceCapabilitiesManager
    ): PolicyManager {
        return PolicyManager(
            context,
            statsCollector,
            combatModeManagerEnhanced,
            networkProfileManager,
            peerReputation,
            ai,
            peerRepository,
            nodeMapService,
            deviceCapabilities
        )
    }
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MESSAGING LAYER
    // MESSAGING LAYER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    // NOTE: MessageDao is provided by DatabaseModule from the unified AetherDatabase
    // DO NOT create a separate database instance here!

    @Provides
    @Singleton
    fun provideReliableMessenger(
        messageDao: MessageDao,
        policyManager: PolicyManager,
        messageRouter: MessageRouter,
        telemetryPipeline: TelemetryPipeline,
        telemetryExtensions: TelemetryExtensions,
        encryptionCodec: EncryptionCodec,
        networkEventBus: NetworkEventBus,
        memoryPressureManager: MemoryPressureManager,
        bandwidthEstimator: BandwidthEstimator,
        peerRepository: PeerRepository,
        ai: AdaptiveIntelligenceEngine,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        batchingController: com.aethernet.network.transport.NetworkBatchingController,
        nodeIdentityManager: com.aethernet.core.NodeIdentityManager  // ✅ ADD THIS
    ): ReliableMessenger {
        return ReliableMessengerImpl(
            messageDao,
            policyManager,
            messageRouter,
            telemetryPipeline,
            telemetryExtensions,
            encryptionCodec,
            networkEventBus,
            memoryPressureManager,
            bandwidthEstimator,
            peerRepository,
            ai,
            friendDao,
            batchingController,
            nodeIdentityManager  // ✅ ADD THIS
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // FILE TRANSFER
    // FILE TRANSFER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideChunker(): Chunker {
        return Chunker()
    }

    @Provides
    @Singleton
    fun provideFileTransferRetryPolicy(
        ai: AdaptiveIntelligenceEngine,
        scheduler: NetworkTaskScheduler
    ): FileTransferRetryPolicy {
        return FileTransferRetryPolicy(ai, scheduler)
    }

    @Provides
    @Singleton
    fun provideFileTransferService(
        @ApplicationContext context: Context,
        chunker: Chunker,
        reliableMessenger: ReliableMessenger,  // ← Changed from ReliableMessengerImpl
        policyManager: PolicyManager,
        // telemetryPipeline: TelemetryPipeline,  // ← REMOVED (not used in constructor)
        telemetryExtensions: TelemetryExtensions,
        retryPolicy: FileTransferRetryPolicy,
        networkObserver: NetworkReconnectObserver,
        networkProfileManager: NetworkProfileManager,
        chunkSizeOptimizer: ChunkSizeOptimizer,
        peerRepository: PeerRepository,
        congestionController: DualWindowCongestionController,
        policyEnforcement: com.aethernet.policy.PolicyEnforcement,  // ✅ FIXED: Added missing dependency
        chunkDao: com.aethernet.data.db.dao.ChunkDao,  // ✅ FIXED: Added missing ChunkDao
        networkTaskScheduler: com.aethernet.scheduler.NetworkTaskScheduler  // ✅ FIXED: Added missing NetworkTaskScheduler
    ): FileTransferService {  // ← Return interface, not implementation
        return FileTransferServiceImpl(
            context = context,
            chunker = chunker,
            reliableMessenger = reliableMessenger,
            policyManager = policyManager,
            telemetryExtensions = telemetryExtensions,
            retryPolicy = retryPolicy,
            networkObserver = networkObserver,
            networkProfileManager = networkProfileManager,
            chunkSizeOptimizer = chunkSizeOptimizer,
            peerRepository = peerRepository,
            congestionController = congestionController,
            policyEnforcement = policyEnforcement,  // ✅ FIXED: Pass to constructor
            chunkDao = chunkDao,  // ✅ FIXED: Pass to constructor
            networkTaskScheduler = networkTaskScheduler  // ✅ FIXED: Pass to constructor
        )
    }


    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // FRIENDS SERVICE
    // FRIENDS SERVICE - Now uses FriendDao from AetherDatabase via DatabaseModule
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideFriendsService(
        friendDao: com.aethernet.data.db.dao.FriendDao,
        pendingFriendActionDao: PendingFriendActionDao,
        reliableMessenger: ReliableMessengerImpl,
        keyManager: KeyManager,
        identityManager: com.aethernet.core.NodeIdentityManager,
        connectionManager: ConnectionManager,
        peerRepository: com.aethernet.peer.PeerRepository,
        networkEventBus: NetworkEventBus
    ): FriendsService {
        return FriendsService(
            friendDao,
            pendingFriendActionDao,
            reliableMessenger,
            keyManager,
            identityManager,
            connectionManager,
            peerRepository,
            networkEventBus
        )
    }

    @Provides
    @Singleton
    fun provideApplicationMessageDispatcher(
        messageRouter: MessageRouter,
        friendsService: FriendsService,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        messageDao: MessageDao,
        reliableMessenger: ReliableMessenger  // ✅ FIXED: Added missing ReliableMessenger
    ): com.aethernet.messaging.ApplicationMessageDispatcher {
        return com.aethernet.messaging.ApplicationMessageDispatcher(
            messageRouter,
            friendsService,
            friendDao,
            messageDao,
            reliableMessenger  // ✅ FIXED: Pass to constructor
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ORCHESTRATION LAYER
    // ORCHESTRATION LAYER
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideMeshDiscoveryService(
        @ApplicationContext context: Context,
        transportManager: TransportManager,
        eventBus: NetworkEventBus,
        CombatModeManagerEnhanced: CombatModeManagerEnhanced,
        networkProfileManager: NetworkProfileManager,
        powerProfileManager: com.aethernet.power.PowerProfileManager,
        // NEW: Enhanced discovery with passive WiFi probe
        passiveWifiProbe: com.aethernet.discovery.PassiveWifiProbe
    ): MeshDiscoveryService {
        return MeshDiscoveryService(
            context,
            transportManager,
            eventBus,
            CombatModeManagerEnhanced,
            networkProfileManager,
            powerProfileManager,
            passiveWifiProbe  // ✅ ADDED: Enhanced discovery
        )
    }

    @Provides
    @Singleton
    fun provideFriendAwareDiscoveryService(
        transportManager: TransportManager,
        friendDao: com.aethernet.data.db.dao.FriendDao,
        friendsService: FriendsService,
        eventBus: NetworkEventBus
    ): com.aethernet.discovery.FriendAwareDiscoveryService {
        return com.aethernet.discovery.FriendAwareDiscoveryService(
            transportManager,
            friendDao,
            friendsService,
            eventBus
        )
    }

    @Provides
    @Singleton
    fun provideBeaconService(
        @ApplicationContext context: Context,
        eventBus: NetworkEventBus,
        ai: AdaptiveIntelligenceEngine,
        nodeMapService: NodeMapService,
        peerRepository: com.aethernet.peer.PeerRepository
    ): BeaconService {
        return BeaconService(context, eventBus, ai, nodeMapService, peerRepository)
    }

    @Provides
    @Singleton
    fun provideNetworkOrchestrator(
        connectionManager: ConnectionManager,
        routingEngine: AdaptiveRoutingEngine,
        transportManager: TransportManager,
        secureChannel: SecureChannel,
        eventBus: NetworkEventBus,
        messageRouter: MessageRouter,
        routingTable: RoutingTable,
        ai: AdaptiveIntelligenceEngine,
        orchestratorLifecycle: OrchestratorLifecycle,
        securityEnforcement: com.aethernet.security.SecurityEnforcement,
        peerRepository: com.aethernet.peer.PeerRepository
    ): NetworkOrchestrator {
        return NetworkOrchestrator(
            connectionManager,
            routingEngine,
            transportManager,
            secureChannel,
            eventBus,
            messageRouter,
            routingTable,
            ai,
            orchestratorLifecycle,
            securityEnforcement,
            peerRepository
        )
    }

    @Provides
    @Singleton
    fun provideHybridOrchestrator(
        @ApplicationContext context: Context,
        transportManager: TransportManager,
        connectionManager: ConnectionManager,
        routingEngine: AdaptiveRoutingEngine,
        beaconService: BeaconService,
        nodeLocationService: NodeLocationService,
        statisticsCollector: NetworkStatisticsCollector,
        secureChannel: SecureChannel,
        eventBus: NetworkEventBus,
        networkProfileManager: NetworkProfileManager,
        failureRecoveryEngine: com.aethernet.recovery.FailureRecoveryEngine,
        partitionDetector: com.aethernet.network.partition.PartitionDetector,
        nodeMapService: NodeMapService,
        telemetryPipeline: TelemetryPipeline,
        ai: AdaptiveIntelligenceEngine,
        gatewayOrchestrator: com.aethernet.gateway.GatewayOrchestrator,
        peerRepository: com.aethernet.peer.PeerRepository,
        congestionController: DualWindowCongestionController,
        friendsService: FriendsService,
        messageDispatcher: com.aethernet.messaging.ApplicationMessageDispatcher,
        friendAwareDiscovery: com.aethernet.discovery.FriendAwareDiscoveryService,
        energyStateProvider: com.aethernet.power.EnergyStateProvider,
        nodeIdentityManager: com.aethernet.core.NodeIdentityManager,
        networkOrchestrator: NetworkOrchestrator
    ): HybridOrchestrator {
        return HybridOrchestrator(
            context,
            transportManager,
            connectionManager,
            routingEngine,
            beaconService,
            nodeLocationService,
            statisticsCollector,
            secureChannel,
            eventBus,
            networkProfileManager,
            failureRecoveryEngine,
            partitionDetector,
            nodeMapService,
            telemetryPipeline,
            ai,
            gatewayOrchestrator,
            peerRepository,
            congestionController,
            friendsService,
            messageDispatcher,
            friendAwareDiscovery,
            energyStateProvider,
            nodeIdentityManager,
            networkOrchestrator
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MICRO-BATCHING FOR MESSAGING (NEW - SPEC REQUIRED)
    // MICRO-BATCHING FOR MESSAGING (NEW - SPEC REQUIRED)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideNetworkBatchingController(
        ai: AdaptiveIntelligenceEngine,
        scheduler: com.aethernet.scheduler.NetworkTaskScheduler
    ): com.aethernet.network.transport.NetworkBatchingController {
        return com.aethernet.network.transport.NetworkBatchingController(ai, scheduler)
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // MESH INTERNET SHARING (NEW - SPEC REQUIRED)
    // MESH INTERNET SHARING (NEW - SPEC REQUIRED)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideGatewaySelectionPolicy(
        ai: AdaptiveIntelligenceEngine,
        nodeMap: NodeMapService
    ): com.aethernet.gateway.GatewaySelectionPolicy {
        return com.aethernet.gateway.GatewaySelectionPolicy(ai, nodeMap)
    }

    @Provides
    @Singleton
    fun provideSecureChannelFactory(
        keyManager: KeyManager,
        trustManager: TrustManager
    ): com.aethernet.security.SecureChannelFactory {
        return com.aethernet.security.SecureChannelFactory(keyManager, trustManager)
    }

    @Provides
    @Singleton
    fun provideTunnelOverMeshManager(
        connectionManager: ConnectionManager,
        routingEngine: AdaptiveRoutingEngine,
        securityEnforcement: com.aethernet.security.SecurityEnforcement,
        gatewayPolicy: com.aethernet.gateway.GatewaySelectionPolicy,
        nodeMap: NodeMapService,
        gatewayPoolManager: com.aethernet.gateway.GatewayPoolManager
    ): com.aethernet.gateway.TunnelOverMeshManager {
        return com.aethernet.gateway.TunnelOverMeshManager(
            connectionManager,
            routingEngine,
            securityEnforcement,
            gatewayPolicy,
            nodeMap,
            gatewayPoolManager
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════
    // ENHANCED TRANSPORTS (FROM DOWNLOADS)
    // ENHANCED TRANSPORTS (FROM DOWNLOADS)
    // ═══════════════════════════════════════════════════════════════
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun providePowerProfileManager(
        @ApplicationContext context: Context,
        aiEngine: AdaptiveIntelligenceEngine
    ): com.aethernet.power.PowerProfileManager {
        return com.aethernet.power.PowerProfileManager(context, aiEngine)
    }

    @Provides
    @Singleton
    fun provideEnergyStateProvider(
        @ApplicationContext context: Context
    ): com.aethernet.power.EnergyStateProvider {
        return com.aethernet.power.EnergyStateProvider(context)
    }

    @Provides
    @Singleton
    fun provideNetworkMotionAwareness(
        @ApplicationContext context: Context
    ): com.aethernet.sensors.NetworkMotionAwareness {
        return com.aethernet.sensors.NetworkMotionAwareness(context)
    }

    @Provides
    @Singleton
    fun providePassiveWifiProbe(
        @ApplicationContext context: Context
    ): com.aethernet.discovery.PassiveWifiProbe {
        return com.aethernet.discovery.PassiveWifiProbe(context)
    }

    @Provides
    @Singleton
    fun provideMultiTransportDuplicator(
        aiEngine: AdaptiveIntelligenceEngine
    ): com.aethernet.messaging.MultiTransportDuplicator {
        return com.aethernet.messaging.MultiTransportDuplicator(aiEngine)
    }
    @Provides
    @Singleton
    fun provideStoreAndForwardManager(
        memoryPressureManager: com.aethernet.memory.MemoryPressureManager
    ): com.aethernet.network.routing.StoreAndForwardManager {
        return com.aethernet.network.routing.StoreAndForwardManager(
            memoryPressureManager = memoryPressureManager
        )
    }


    @Provides
    @Singleton
    fun provideWifiDirectGroupOwnerCoordinator(): com.aethernet.orchestrator.WifiDirectGroupOwnerCoordinator {
        return com.aethernet.orchestrator.WifiDirectGroupOwnerCoordinator()
    }

    @Provides
    @Singleton
    fun provideChunkSizeOptimizer(
        bandwidthEstimator: BandwidthEstimator
    ): ChunkSizeOptimizer {
        return ChunkSizeOptimizer(bandwidthEstimator)
    }

    @Provides
    @Singleton
    fun provideHotspotTransport(
        @ApplicationContext context: Context,
        congestionController: DualWindowCongestionController
    ): com.aethernet.network.transport.HotspotTransport {
        return com.aethernet.network.transport.HotspotTransport(context, congestionController)
    }

    @Provides @Singleton
    fun provideHotspotController(@ApplicationContext context: Context, telemetry: TelemetryPipeline) =
        com.aethernet.gateway.HotspotController(context, telemetry)

    @Provides @Singleton
    fun provideUplinkRoutingModule(nodeMap: NodeMapService, routing: AdaptiveRoutingEngine, ai: AdaptiveIntelligenceEngine) =
        com.aethernet.gateway.UplinkRoutingModule(nodeMap, routing, ai)

    @Provides @Singleton
    fun providePolicyEnforcement(policyManager: PolicyManager) =
        com.aethernet.policy.PolicyEnforcement(policyManager)

    @Provides
    @Singleton
    fun provideSecurityEnforcement(
        secureChannel: SecureChannel,
        keyManager: KeyManager,
        cryptoManager: CryptoManager
    ): com.aethernet.security.SecurityEnforcement {
        return com.aethernet.security.SecurityEnforcement(
            secureChannel,
            keyManager,
            cryptoManager
        )
    }
    @Provides
    @Singleton
    fun provideOrchestratorLifecycle(
        connectionManager: ConnectionManager,
        connectionPool: ConnectionPool,
        transportManager: TransportManager,
        routingEngine: AdaptiveRoutingEngine,
        nodeMapService: NodeMapService,
        policyManager: PolicyManager,
        secureChannel: SecureChannel,
        keyManager: KeyManager,
        trustManager: TrustManager,
        beaconService: BeaconService,
        nodeLocationService: NodeLocationService,
        networkStatisticsCollector: NetworkStatisticsCollector,
        telemetry: TelemetryPipeline,
        @Named("NetworkScope") scope: CoroutineScope
    ): com.aethernet.orchestrator.OrchestratorLifecycle {
        return com.aethernet.orchestrator.OrchestratorLifecycle(
            connectionManager,
            connectionPool,
            transportManager,
            routingEngine,
            nodeMapService,
            policyManager,
            secureChannel,
            keyManager,
            trustManager,
            beaconService,
            nodeLocationService,
            networkStatisticsCollector,
            telemetry,
            scope
        )
    }

    @Provides @Singleton
    fun provideInternetRelayManager(
        @ApplicationContext context: Context,
        nodeMap: NodeMapService,
        policyManager: PolicyManager,
        routingEngine: AdaptiveRoutingEngine,
        telemetry: TelemetryPipeline,
        gatewayPolicy: com.aethernet.gateway.GatewaySelectionPolicy,
        ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
        @Named("NetworkScope") scope: CoroutineScope,
        hotspotTransport: com.aethernet.network.transport.HotspotTransport  // ✅ FIXED: Added missing dependency
    ) = com.aethernet.gateway.InternetRelayManager(context, nodeMap, policyManager, routingEngine, telemetry, gatewayPolicy, ai, scope, hotspotTransport)
    @Provides @Singleton
    fun provideMessageRouterControlFlows(
        nodeMap: NodeMapService,
        orchestrator: HybridOrchestrator,
        telemetry: TelemetryPipeline,
        @Named("NetworkScope") scope: CoroutineScope
    ) = com.aethernet.network.routing.MessageRouterControlFlows(nodeMap, orchestrator, telemetry, scope)

    @Provides @Singleton
    fun provideRouteCache() = com.aethernet.network.routing.RouteCache()

    @Provides @Singleton
    fun provideCongestionController(telemetry: TelemetryPipeline, @Named("NetworkScope") scope: CoroutineScope) =
        com.aethernet.network.transport.CongestionController(telemetry, scope)

    @Provides
    @Singleton
    fun provideAdvancedStoreAndForward(
        nodeMap: NodeMapService,
        scheduler: NetworkTaskScheduler,
        partitionAwareQueue: com.aethernet.network.partition.PartitionAwareQueue,
        @Named("NetworkScope") scope: CoroutineScope
    ) = com.aethernet.network.transport.AdvancedStoreAndForward(nodeMap, scheduler, partitionAwareQueue, scope)
    @Provides @Singleton
    fun provideBatteryOptimizer(@ApplicationContext context: Context, powerProfile: com.aethernet.power.PowerProfileManager, scheduler: com.aethernet.scheduler.NetworkTaskScheduler, telemetry: TelemetryPipeline, @Named("NetworkScope") scope: CoroutineScope) =
        com.aethernet.power.BatteryOptimizer(context, powerProfile, scheduler, telemetry, scope)

    @Provides @Singleton
    fun provideAutomaticGatewayDiscovery(
        nodeMap: NodeMapService,
        relay: com.aethernet.gateway.InternetRelayManager,
        gatewayPolicy: com.aethernet.gateway.GatewaySelectionPolicy,
        scheduler: NetworkTaskScheduler,
        telemetry: TelemetryPipeline,
        ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
        @Named("NetworkScope") scope: CoroutineScope
    ) = com.aethernet.gateway.AutomaticGatewayDiscovery(nodeMap, relay, gatewayPolicy, scheduler, telemetry, ai,scope)

    @Provides @Singleton
    fun provideGatewayOrchestrator(
        @ApplicationContext context: Context,
        relayManager: com.aethernet.gateway.InternetRelayManager,
        discoveryManager: com.aethernet.gateway.AutomaticGatewayDiscovery,
        tunnelManager: com.aethernet.gateway.TunnelOverMeshManager,
        gatewayPolicy: com.aethernet.gateway.GatewaySelectionPolicy,
        gatewayPoolManager: com.aethernet.gateway.GatewayPoolManager,
        nodeMap: NodeMapService,
        policyManager: PolicyManager,
        telemetry: TelemetryPipeline,
        ai: com.aethernet.ai.AdaptiveIntelligenceEngine,
        eventBus: NetworkEventBus,  // ✅ FIXED: Added missing dependency
        @Named("NetworkScope") scope: CoroutineScope
    ) = com.aethernet.gateway.GatewayOrchestrator(
        context, relayManager, discoveryManager, tunnelManager, gatewayPolicy, gatewayPoolManager, nodeMap, policyManager, telemetry, ai, eventBus, scope  // ✅ FIXED: Pass eventBus
    )

    @Provides @Singleton
    fun provideGatewayPoolManager(
        ai: com.aethernet.ai.AdaptiveIntelligenceEngine
    ) = com.aethernet.gateway.GatewayPoolManager(ai)
    @Provides @Singleton
    fun providePartitionDetector(telemetry: TelemetryPipeline) =
        com.aethernet.network.partition.PartitionDetector(telemetry)

    @Provides @Singleton
    fun providePartitionAwareQueue(detector: com.aethernet.network.partition.PartitionDetector) =
        com.aethernet.network.partition.PartitionAwareQueue(detector)

    @Provides
    @Singleton
    fun provideFailureRecoveryEngine(
        routing: AdaptiveRoutingEngine,
        table: RoutingTable,
        nodeMap: NodeMapService,
        connection: ConnectionManager,
        telemetry: TelemetryPipeline,
        ai: AdaptiveIntelligenceEngine
    ) = com.aethernet.recovery.FailureRecoveryEngine(routing, table, nodeMap, connection, telemetry, ai)
    @Provides @Singleton
    fun provideEnhancedPeerReputation() = com.aethernet.reputation.EnhancedPeerReputation()

    @Provides @Singleton
    fun provideMemoryPressureManager(@ApplicationContext context: Context): com.aethernet.memory.MemoryPressureManager {
        return com.aethernet.memory.MemoryPressureManager(context).apply {
            enabled = true                          // Enable memory pressure monitoring
            diskSpoolEnabled = true                 // Enable disk spooling for large messages
            largeMessageThresholdBytes = 5_000_000  // 5MB threshold for disk spooling
            pressureThreshold = 0.85f               // Trigger at 85% memory usage
        }
    }

    @Provides
    @Singleton
    fun provideBandwidthEstimator(): BandwidthEstimator {
        return BandwidthEstimator()
    }

    // ═══════════════════════════════════════════════════════════════
    // MISSING PROVIDERS - FIXED
    // ═══════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideNetworkTaskScheduler(): com.aethernet.scheduler.NetworkTaskScheduler {
        return com.aethernet.scheduler.NetworkTaskScheduler()
    }

    @Provides
    @Singleton
    fun provideRouteScoring(
        telemetry: TelemetryPipeline
    ): RouteScoring {
        return RouteScoring(telemetry)
    }

    @Provides
    @Singleton
    fun provideNetworkReconnectObserver(
        networkEventBus: NetworkEventBus,
        fileTransferServiceLazy: dagger.Lazy<FileTransferService>  // ✅ FIXED: Use Lazy to break cycle
    ): NetworkReconnectObserver {
        return NetworkReconnectObserver(networkEventBus, fileTransferServiceLazy)
    }

    @Provides
    @Singleton
    fun provideDeviceCapabilitiesManager(): com.aethernet.core.DeviceCapabilitiesManager {
        // DeviceCapabilitiesManager is a Kotlin object (singleton)
        // We provide it via wrapper for DI compatibility
        return com.aethernet.core.DeviceCapabilitiesManager
    }
}