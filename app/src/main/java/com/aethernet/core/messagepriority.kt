package com.aethernet.core

enum class MessagePriority(val value: Int) {
    LOW(0),
    NORMAL(1),
    HIGH(2),
    CRITICAL(3),
    BULK(0)
}