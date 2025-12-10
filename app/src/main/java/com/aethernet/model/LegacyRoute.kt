package com.aethernet.model


data class LegacyRoute(
    val destination: String,
    val nextHop: String,
    val hopCount: Int,
    val metric: Int,
    val sequenceNumber: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val isValid: Boolean = true
)
