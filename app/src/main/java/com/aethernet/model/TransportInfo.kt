package com.aethernet.model

import com.aethernet.core.TransportType



data class TransportInfo(
    val type: TransportType,
    val isAvailable: Boolean,
    val isConnected: Boolean,
    val signalStrength: Int = 0,
    val latency: Long = 0
)
