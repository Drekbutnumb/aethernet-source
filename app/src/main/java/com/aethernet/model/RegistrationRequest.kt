package com.aethernet

data class RegistrationRequest(
    val username: String,
    val email: String,
    val password: String,
    val confirmPassword: String,
    val deviceName: String,
    val androidVersion: Int,
    val maxMemoryMB: Long,
    val availableProcessors: Int,
    val screenDensity: Float,
    val securityQuestion: String,
    val securityAnswer: String
)

