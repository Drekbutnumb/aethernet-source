package com.aethernet.topology

enum class NodeRole {
    STANDARD,
    BUFFER,
    GATEWAY,
    RELAY
}

class NodeRoleAssigner {
    fun assignRole(
        nodeId: String,
        batteryLevel: Float,
        storageAvailable: Long,
        isPluggedIn: Boolean,
        hasInternet: Boolean
    ): NodeRole {
        return when {
            hasInternet -> NodeRole.GATEWAY
            isPluggedIn && storageAvailable > 1_000_000_000 -> NodeRole.BUFFER
            batteryLevel > 0.7f -> NodeRole.RELAY
            else -> NodeRole.STANDARD
        }
    }
}