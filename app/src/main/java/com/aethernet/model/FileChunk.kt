package com.aethernet.model

data class FileChunk(
    val chunkId: String,
    val fileId: String,
    val chunkIndex: Int,
    val totalChunks: Int,
    val chunkSize: Int,
    val data: ByteArray,
    val checksum: String,
    val transferStatus: String,
    val retryCount: Int = 0,
    val priority: Int = 0,
    val encryptedData: ByteArray? = null,
    val compressionType: String? = null,
    val senderId: String,
    val recipientId: String,
    val timestamp: Long
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_FAILED = "FAILED"

        const val MAX_RETRY_COUNT = 5
    }

    fun canRetry(): Boolean {
        return retryCount < MAX_RETRY_COUNT && transferStatus == STATUS_FAILED
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as FileChunk
        return chunkId == other.chunkId
    }

    override fun hashCode(): Int = chunkId.hashCode()
}