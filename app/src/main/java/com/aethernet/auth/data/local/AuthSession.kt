package com.aethernet.auth.data.local

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val username: String,
    val email: String,
    val expiresAt: Long,
    val isVerified: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)