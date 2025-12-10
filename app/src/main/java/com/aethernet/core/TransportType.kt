package com.aethernet.core

/**
 * Transport Type Enumeration - SINGLE SOURCE OF TRUTH
 *
 * Defines all available transport types in the AetherNet system.
 * This is the canonical definition - all other files should import from here.
 *
 * DO NOT create duplicate TransportType enums elsewhere!
 */
enum class TransportType {
    /**
     * Wi-Fi Direct (P2P) transport
     * High bandwidth, medium range, Android 4.0+
     */
    WIFI_DIRECT,

    /**
     * Wi-Fi Aware (NAN - Neighbor Awareness Networking)
     * Power-efficient discovery and data transfer, Android 8.0+
     */
    WIFI_AWARE,

    /**
     * Wi-Fi Hotspot
     * Internet sharing via WiFi hotspot, high bandwidth
     */
    HOTSPOT,

    /**
     * Bluetooth Classic (BR/EDR)
     * Medium bandwidth, short range, universal support
     */
    BLUETOOTH_CLASSIC,

    /**
     * Bluetooth Low Energy
     * Low power, short range, Android 4.3+
     */
    BLUETOOTH_LE,

    /**
     * Google Nearby Connections
     * Multi-transport abstraction (Wi-Fi, BT, BLE)
     */
    NEARBY_CONNECTIONS,

    /**
     * TCP/IP transport
     * Reliable, connection-oriented
     */
    TCP_IP,

    /**
     * UDP transport
     * Unreliable, connectionless, low latency
     */
    UDP,

    /**
     * WebSocket transport
     * Full-duplex communication over TCP
     */
    WEBSOCKET,

    /**
     * QUIC transport
     * Modern UDP-based protocol with reliability
     */
    QUIC,

    /**
     * Internet/Cloud relay
     * Via centralized server infrastructure
     */
    INTERNET,

    /**
     * Cellular/Mobile data
     * Direct peer connection via carrier network
     */
    CELLULAR,

    /**
     * Near Field Communication
     * Very short range, contactless
     */
    NFC;

    /**
     * Check if this transport type requires internet connectivity
     */
    fun requiresInternet(): Boolean = when (this) {
        INTERNET, WEBSOCKET -> true
        else -> false
    }

    /**
     * Check if this transport type is local/direct
     */
    fun isLocalTransport(): Boolean = when (this) {
        WIFI_DIRECT, WIFI_AWARE, HOTSPOT, BLUETOOTH_CLASSIC, BLUETOOTH_LE,
        NEARBY_CONNECTIONS, NFC -> true
        else -> false
    }

    /**
     * Check if this transport type supports reliable delivery
     */
    fun isReliable(): Boolean = when (this) {
        TCP_IP, WEBSOCKET, QUIC, BLUETOOTH_CLASSIC, NEARBY_CONNECTIONS -> true
        else -> false
    }

    /**
     * Get estimated relative power consumption (1-10, 10 being highest)
     */
    fun getPowerConsumption(): Int = when (this) {
        BLUETOOTH_LE -> 1
        WIFI_AWARE -> 2
        NFC -> 2
        BLUETOOTH_CLASSIC -> 4
        NEARBY_CONNECTIONS -> 5
        UDP -> 5
        TCP_IP -> 6
        WEBSOCKET -> 6
        QUIC -> 6
        CELLULAR -> 7
        WIFI_DIRECT -> 8
        HOTSPOT -> 8
        INTERNET -> 8
    }

    /**
     * Get typical maximum range in meters
     */
    fun getTypicalRange(): Int = when (this) {
        NFC -> 1
        BLUETOOTH_LE -> 50
        BLUETOOTH_CLASSIC -> 100
        WIFI_DIRECT -> 200
        WIFI_AWARE -> 100
        HOTSPOT -> 200
        NEARBY_CONNECTIONS -> 100
        else -> Int.MAX_VALUE // Network-based transports
    }

    /**
     * Check if this transport type supports encryption
     */
    fun supportsEncryption(): Boolean = true // All transports in AetherNet+ support encryption
}