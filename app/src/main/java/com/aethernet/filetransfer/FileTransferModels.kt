package com.aethernet.filetransfer

import java.util.UUID

/**
 * File Transfer Model
 *
 * Represents a file transfer operation in the mesh network.
 * Tracks transfer state, progress, and metadata.
 *
 * NOTE: FileChunk is defined in com.aethernet.model.FileChunk
 * DO NOT duplicate it here to avoid conflicts!
 */
data class FileTransfer(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val filePath: String,
    val fileSize: Long,
    val senderId: String,
    val receiverId: String,
    val status: TransferStatus = TransferStatus.PENDING,
    val progress: Float = 0f,
    val chunkSize: Int = 256 * 1024, // 256KB default
    val transportType: String? = null,
    val startTime: Long = System.currentTimeMillis(),
    val estimatedTimeRemaining: Long = 0
) {
    /**
     * Calculate total chunks based on file size and chunk size
     * This is a computed property, not a constructor parameter
     */
    val totalChunks: Int
        get() = ((fileSize + chunkSize - 1) / chunkSize).toInt()

    /**
     * Current number of completed chunks
     * Should be tracked externally in TransferState
     */
    var completedChunks: Int = 0
        private set

    /**
     * Update completed chunks count
     */
    fun updateCompletedChunks(completed: Int) {
        completedChunks = completed
    }

    /**
     * Calculate current progress percentage
     */
    fun calculateProgress(): Float {
        return if (totalChunks > 0) {
            (completedChunks.toFloat() / totalChunks) * 100f
        } else {
            0f
        }
    }

    /**
     * Check if transfer is complete
     */
    fun isComplete(): Boolean {
        return completedChunks == totalChunks && totalChunks > 0
    }

    /**
     * Get estimated time remaining in milliseconds
     */
    fun estimateTimeRemaining(): Long {
        if (completedChunks == 0) return 0L

        val elapsedTime = System.currentTimeMillis() - startTime
        val avgTimePerChunk = elapsedTime / completedChunks
        val remainingChunks = totalChunks - completedChunks

        return avgTimePerChunk * remainingChunks
    }
}

/**
 * Transfer Status Enum
 *
 * Represents the current state of a file transfer operation.
 */
enum class TransferStatus {
    /** Transfer is queued but not started */
    PENDING,

    /** File is being chunked */
    CHUNKING,

    /** Chunks are being sent over the network */
    SENDING,

    /** Transfer is paused (can be resumed) */
    PAUSED,

    /** Transfer completed successfully */
    COMPLETED,

    /** Transfer failed */
    FAILED,

    /** Transfer was cancelled by user */
    CANCELLED
}