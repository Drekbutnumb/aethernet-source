package com.aethernet.network.orchestrator

import com.aethernet.core.TransportType


enum class PowerMode {
    LOW,
    NORMAL,
    HIGH
}
enum class PowerState {
    NORMAL,
    LOW_POWER,
    CRITICAL,
    PLUGGED_IN
}

enum class ConnectionStatus {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    FAILED,
    RECONNECTING
}