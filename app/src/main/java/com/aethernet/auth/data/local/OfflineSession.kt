package com.aethernet.auth.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "offline_sessions")
data class OfflineSession(
    @PrimaryKey
    val email: String,  // Primary key
    val username: String,
    val passwordHash: String,
    val lastSyncTimestamp: Long,
    val userId: String? = null  // Keep nullable
)