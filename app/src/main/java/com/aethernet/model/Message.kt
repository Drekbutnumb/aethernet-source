package com.aethernet.model

data class Message(
    val messageId: String,
    val senderId: String,
    val recipientId: String,
    val content: String,
    val contentType: String,
    val timestamp: Long,
    val isEncrypted: Boolean,
    val encryptionIV: String? = null,
    val signature: String? = null,
    val hopCount: Int = 0,
    val ttl: Int = 10,
    val priority: Int = 0,
    val syncStatus: String = SYNC_PENDING,
    val deliveryStatus: String = DELIVERY_PENDING,
    val readStatus: Boolean = false,
    val replyToMessageId: String? = null,
    val sequenceNumber: Long = 0
) {
    companion object {
        const val CONTENT_TYPE_TEXT = "TEXT"
        const val CONTENT_TYPE_IMAGE = "IMAGE"
        const val CONTENT_TYPE_FILE = "FILE"
        const val CONTENT_TYPE_AUDIO = "AUDIO"

        const val SYNC_PENDING = "PENDING"
        const val SYNC_IN_PROGRESS = "IN_PROGRESS"
        const val SYNC_SYNCED = "SYNCED"
        const val SYNC_FAILED = "FAILED"

        const val DELIVERY_PENDING = "PENDING"
        const val DELIVERY_SENT = "SENT"
        const val DELIVERY_DELIVERED = "DELIVERED"
        const val DELIVERY_FAILED = "FAILED"
    }

    fun canForward(): Boolean {
        return hopCount < ttl
    }

    fun withIncrementedHop(): Message {
        return copy(hopCount = hopCount + 1)
    }
}