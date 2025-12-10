package com.aethernet.model

data class UserResponse(
    val id: Long,
    val username: String,
    val email: String,
    val password: String
)
