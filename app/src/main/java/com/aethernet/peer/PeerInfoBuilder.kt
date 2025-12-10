package com.aethernet.peer

import com.aethernet.network.connection.PeerInfo
import com.aethernet.network.connection.DeviceType
import com.aethernet.network.connection.TrustLevel
import com.aethernet.network.connection.PeerCapability

class PeerInfoBuilder(private val peerId: String) {
    
    private var displayName: String? = null
    private var deviceType: DeviceType = DeviceType.UNKNOWN
    private var capabilities: MutableSet<PeerCapability> = mutableSetOf()
    private var supportedProtocols: MutableSet<String> = mutableSetOf()
    private var publicKey: ByteArray? = null
    private var trustLevel: TrustLevel = TrustLevel.UNKNOWN
    private var metadata: MutableMap<String, Any> = mutableMapOf()
    
    fun displayName(name: String?) = apply { this.displayName = name }
    fun deviceType(type: DeviceType) = apply { this.deviceType = type }
    fun addCapability(capability: PeerCapability) = apply { capabilities.add(capability) }
    fun addProtocol(protocol: String) = apply { supportedProtocols.add(protocol) }
    fun publicKey(key: ByteArray?) = apply { this.publicKey = key }
    fun trustLevel(level: TrustLevel) = apply { this.trustLevel = level }
    fun addMetadata(key: String, value: Any) = apply { metadata[key] = value }
    
    fun build(): PeerInfo {
        return PeerInfo(
            peerId = peerId,
            displayName = displayName,
            deviceType = deviceType,
            capabilities = capabilities.toSet(),
            supportedProtocols = supportedProtocols.toSet(),
            publicKey = publicKey,
            lastSeen = System.currentTimeMillis(),
            trustLevel = trustLevel,
            metadata = metadata.toMap()
        )
    }
}

fun String.toPeerInfoBuilder(): PeerInfoBuilder = PeerInfoBuilder(this)
