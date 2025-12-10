package com.aethernet.peer

import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.DeviceType
import com.aethernet.network.connection.TrustLevel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PeerRepository @Inject constructor() {
    
    private val peers = ConcurrentHashMap<String, PeerInfo>()
    private var localPeerId: String? = null
    
    fun setLocalPeerId(peerId: String) {
        localPeerId = peerId
    }
    
    fun getLocalPeerId(): String? = localPeerId
    
    fun get(peerId: String): PeerInfo {
        return peers[peerId] ?: createBasicPeerInfo(peerId)
    }
    
    fun getOrNull(peerId: String): PeerInfo? = peers[peerId]
    
    fun put(peerInfo: PeerInfo) {
        peers[peerInfo.peerId] = peerInfo
    }
    
    fun update(peerId: String, block: PeerInfo.() -> PeerInfo) {
        peers[peerId]?.let { existing ->
            peers[peerId] = existing.block()
        }
    }
    
    fun remove(peerId: String) {
        peers.remove(peerId)
    }
    
    fun getAll(): List<PeerInfo> = peers.values.toList()
    
    private fun createBasicPeerInfo(peerId: String): PeerInfo {
        return PeerInfo(
            peerId = peerId,
            displayName = null,
            deviceType = DeviceType.UNKNOWN,
            capabilities = emptySet(),
            supportedProtocols = emptySet(),
            publicKey = null,
            lastSeen = System.currentTimeMillis(),
            trustLevel = TrustLevel.UNKNOWN,
            metadata = emptyMap()
        )
    }
}
