package com.aethernet.ui.discovery

/**
 * UI model for trusted friends in discovery screen
 */
data class TrustedFriendUI(
    val id: String,
    val name: String,
    val avatar: String?,
    val isOnline: Boolean,
    val lastSeen: Long
)