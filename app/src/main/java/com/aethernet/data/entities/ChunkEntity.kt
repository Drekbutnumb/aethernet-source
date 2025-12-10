package com.aethernet.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.aethernet.data.db.converters.ChunkStatusConverter
import com.aethernet.data.db.converters.DateConverter
import java.util.Date



/**
 * Room entity representing file chunks for large file transfers
 * Manages chunked file transfer with reliability and resume capabilities
 * Supports partial file recovery and parallel chunk transmission
 */
@Entity(
    tableName = "chunks",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["messageId"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["transferId", "chunkIndex"], unique = true),
        Index(value = ["messageId"]),
        Index(value = ["status"]),
        Index(value = ["createdAt"])
    ]
)
@TypeConverters(DateConverter::class, ChunkStatusConverter::class)
data class ChunkEntity(
    /**
     * Unique chunk identifier
     */
    @PrimaryKey
    val chunkId: String,
    
    /**
     * Transfer session identifier
     */
    val transferId: String,
    
    /**
     * Associated message ID (if linked to a message)
     */
    val messageId: String? = null,
    
    /**
     * Original file name
     */
    val fileName: String,
    
    /**
     * Total file size in bytes
     */
    val totalFileSize: Long,
    
    /**
     * Chunk index in the sequence (0-based)
     */
    val chunkIndex: Int,
    
    /**
     * Total number of chunks for this file
     */
    val totalChunks: Int,
    
    /**
     * Chunk data (Base64 encoded)
     */
    val data: String? = null,
    
    /**
     * Chunk size in bytes
     */
    val chunkSize: Int,
    
    /**
     * Offset in the original file
     */
    val fileOffset: Long,
    
    /**
     * Chunk checksum for integrity verification
     */
    val checksum: String,
    
    /**
     * Transfer status
     */
    val status: ChunkStatus = ChunkStatus.PENDING,
    
    /**
     * Number of transmission attempts
     */
    val attemptCount: Int = 0,
    
    /**
     * Maximum retry attempts
     */
    val maxAttempts: Int = 3,
    
    /**
     * Timestamp when chunk was created
     */
    val createdAt: Date = Date(),
    
    /**
     * Timestamp when chunk was transmitted
     */
    val transmittedAt: Date? = null,
    
    /**
     * Timestamp when chunk was acknowledged
     */
    val acknowledgedAt: Date? = null,
    
    /**
     * Peer ID of sender
     */
    val senderPeerId: String,
    
    /**
     * Peer ID of receiver
     */
    val receiverPeerId: String,
    
    /**
     * Transport method used for this chunk
     */
    val transportUsed: String? = null,
    
    /**
     * Transmission time in milliseconds
     */
    val transmissionTime: Long? = null,
    
    /**
     * Compression algorithm used (none, gzip, zlib)
     */
    val compressionType: String = "none",
    
    /**
     * Original chunk size before compression
     */
    val originalSize: Int? = null,
    
    /**
     * Encryption key ID for this chunk
     */
    val encryptionKeyId: String? = null,
    
    /**
     * Priority for transmission (0-10)
     */
    val priority: Int = 5,
    
    /**
     * Error message if transfer failed
     */
    val errorMessage: String? = null,
    
    /**
     * MIME type of the file
     */
    val mimeType: String? = null,
    
    /**
     * Whether this chunk has been verified
     */
    val isVerified: Boolean = false,
    
    /**
     * Local file path where chunk is stored
     */
    val localPath: String? = null
) {
    /**
     * Check if chunk needs retransmission
     */
    fun needsRetransmission(): Boolean {
        return status == ChunkStatus.FAILED && attemptCount < maxAttempts
    }
    
    /**
     * Check if this is the first chunk
     */
    fun isFirstChunk(): Boolean = chunkIndex == 0
    
    /**
     * Check if this is the last chunk
     */
    fun isLastChunk(): Boolean = chunkIndex == totalChunks - 1
    
    /**
     * Calculate compression ratio
     */
    fun getCompressionRatio(): Float {
        return if (originalSize != null && originalSize > 0) {
            chunkSize.toFloat() / originalSize.toFloat()
        } else {
            1.0f
        }
    }
    
    /**
     * Check if chunk transfer is complete
     */
    fun isComplete(): Boolean = status == ChunkStatus.COMPLETED
}

/**
 * Enum representing chunk transfer status
 */
enum class ChunkStatus {
    PENDING,
    TRANSMITTING,
    TRANSMITTED,
    ACKNOWLEDGED,
    COMPLETED,
    FAILED,
    CANCELLED,
    EXPIRED
}
