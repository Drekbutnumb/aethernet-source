package com.aethernet.data.entities

/**
 * Enum representing entity types for synchronization
 * Each type corresponds to a different data model in the system
 */
enum class EntityType {
    /** Message entities - chat messages, broadcasts */
    MESSAGE,

    /** Peer entities - network nodes, devices */
    PEER,

    /** Route entities - network paths, topology */
    ROUTE,

    /** Chunk entities - file transfer pieces */
    CHUNK,

    /** Sync metadata - synchronization tracking */
    SYNC_METADATA,

    /** Friend entities - friend relationships */
    FRIEND;

    companion object {
        /**
         * Convert string to EntityType safely
         */
        fun fromString(value: String): EntityType? {
            return values().find { it.name.equals(value, ignoreCase = true) }
        }
    }
}