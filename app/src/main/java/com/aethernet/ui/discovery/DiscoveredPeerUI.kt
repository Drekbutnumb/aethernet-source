package com.aethernet.ui.discovery

import com.aethernet.core.TransportType

/**
 * UI model for discovered peers in discovery screen
 */
data class DiscoveredPeerUI(
    val id: String,
    val name: String,
    val lastSeen: Long,
    val transportType: TransportType,
    val signalStrength: Float,
    val aiScore: Float  // ⭐ Change from Double to Float
)