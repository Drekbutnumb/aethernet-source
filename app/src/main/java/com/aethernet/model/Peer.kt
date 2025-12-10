package com.aethernet.model

import com.aethernet.core.TransportType



data class Peer(
    val id: String,
    val name: String,
    val address: String,
    val transportType: TransportType,
    val lastSeen: Long = System.currentTimeMillis(),
    val isOnline: Boolean = false,
    val trustScore: Float = 0.5f
)
