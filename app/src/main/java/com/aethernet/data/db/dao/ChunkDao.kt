package com.aethernet.data.db.dao

import androidx.room.*
import com.aethernet.data.entities.ChunkEntity
import com.aethernet.data.entities.ChunkStatus
import kotlinx.coroutines.flow.Flow
import java.util.Date

/**
 * Data Access Object for ChunkEntity
 * Provides comprehensive file chunk management for large file transfers
 *
 * Supports:
 * - Resumable file transfer tracking
 * - Chunk verification and acknowledgment
 * - Parallel chunk transmission
 * - Transfer progress monitoring
 * - Retry logic for failed chunks
 *
 * @author AetherNet+ Development Team
 * @version 1.0
 */
@Dao
interface ChunkDao {

    // ==================== BASIC CRUD OPERATIONS ====================

    /**
     * Get a specific chunk by ID
     * @param chunkId The unique chunk identifier
     * @return ChunkEntity if found, null otherwise
     */
    @Query("SELECT * FROM chunks WHERE chunkId = :chunkId")
    suspend fun getChunk(chunkId: String): ChunkEntity?

    /**
     * Insert a new chunk
     * Replaces existing chunk if conflict occurs
     * @param chunk The chunk to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunk(chunk: ChunkEntity)

    /**
     * Insert multiple chunks in a single transaction
     * Used when initiating a new file transfer
     * @param chunks List of chunks to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<ChunkEntity>)

    /**
     * Update an existing chunk
     * @param chunk The chunk to update
     */
    @Update
    suspend fun updateChunk(chunk: ChunkEntity)

    /**
     * Delete a specific chunk
     * @param chunk The chunk to delete
     */
    @Delete
    suspend fun deleteChunk(chunk: ChunkEntity)

    /**
     * Delete all chunks
     * WARNING: This removes all file transfer data
     */
    @Query("DELETE FROM chunks")
    suspend fun deleteAllChunks()

    // ==================== TRANSFER QUERIES ====================

    /**
     * Get all chunks for a specific transfer
     * Returns chunks sorted by index (sequential order)
     * @param transferId The transfer identifier
     * @return Flow of chunks for this transfer
     */
    @Query("SELECT * FROM chunks WHERE transferId = :transferId ORDER BY chunkIndex ASC")
    fun getChunksForTransfer(transferId: String): Flow<List<ChunkEntity>>

    /**
     * Get chunks by status for a transfer
     * Useful for identifying pending, failed, or verified chunks
     * @param transferId The transfer identifier
     * @param status Chunk status to filter by
     * @return List of chunks with specified status
     */
    @Query("SELECT * FROM chunks WHERE transferId = :transferId AND status = :status ORDER BY chunkIndex ASC")
    suspend fun getChunksByStatus(transferId: String, status: ChunkStatus): List<ChunkEntity>

    /**
     * Get specific chunk by transfer ID and index
     * @param transferId The transfer identifier
     * @param chunkIndex The chunk index (0-based)
     * @return ChunkEntity if found, null otherwise
     */
    @Query("SELECT * FROM chunks WHERE transferId = :transferId AND chunkIndex = :chunkIndex")
    suspend fun getChunkByIndex(transferId: String, chunkIndex: Int): ChunkEntity?

    /**
     * Get pending chunks across all transfers
     * Returns chunks waiting to be transmitted, ordered by priority
     * @param limit Maximum number of chunks to return
     * @return List of pending chunks
     */
    @Query("SELECT * FROM chunks WHERE status = 'PENDING' ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingChunks(limit: Int): List<ChunkEntity>

    /**
     * Get failed chunks that can be retried
     * Returns chunks that haven't exceeded max retry attempts
     * @return List of retryable chunks
     */
    @Query("SELECT * FROM chunks WHERE status = 'FAILED' AND attemptCount < maxAttempts")
    suspend fun getRetryableChunks(): List<ChunkEntity>

    /**
     * Get next chunk to transmit for a transfer
     * Returns highest priority pending chunk
     * @param transferId The transfer identifier
     * @return Next chunk to send, null if all sent
     */
    @Query("SELECT * FROM chunks WHERE transferId = :transferId AND status = 'PENDING' ORDER BY chunkIndex ASC LIMIT 1")
    suspend fun getNextChunkToSend(transferId: String): ChunkEntity?

    // ==================== STATUS UPDATES ====================

    /**
     * Update chunk status
     * @param chunkId The chunk to update
     * @param status New status
     * @param timestamp Status update timestamp
     */
    @Query("UPDATE chunks SET status = :status, transmittedAt = :timestamp WHERE chunkId = :chunkId")
    suspend fun updateChunkStatus(chunkId: String, status: ChunkStatus, timestamp: Date)

    /**
     * Mark chunk as sending
     * @param chunkId The chunk being transmitted
     * @param timestamp Transmission start time
     */
    @Query("UPDATE chunks SET status = 'TRANSMITTING', transmittedAt = :timestamp WHERE chunkId = :chunkId")
    suspend fun markChunkAsSending(chunkId: String, timestamp: Date)

    /**
     * Mark chunk as sent
     * @param chunkId The chunk that was sent
     * @param timestamp Transmission completion time
     */
    @Query("UPDATE chunks SET status = 'TRANSMITTED', transmittedAt = :timestamp WHERE chunkId = :chunkId")
    suspend fun markChunkAsSent(chunkId: String, timestamp: Date)

    /**
     * Mark chunk as received/acknowledged
     * @param chunkId The chunk that was received
     * @param timestamp Reception time
     */
    @Query("UPDATE chunks SET status = 'ACKNOWLEDGED', acknowledgedAt = :timestamp WHERE chunkId = :chunkId")
    suspend fun markChunkAsReceived(chunkId: String, timestamp: Date)

    /**
     * Mark chunk as verified/completed
     * Sets verified flag and acknowledged timestamp
     * @param chunkId The chunk that passed verification
     * @param timestamp Verification time
     */
    @Query("UPDATE chunks SET status = 'COMPLETED', acknowledgedAt = :timestamp WHERE chunkId = :chunkId")
    suspend fun markVerified(chunkId: String, timestamp: Date)

    /**
     * Mark chunk as failed
     * @param chunkId The chunk that failed
     * @param error Error message
     */
    @Query("UPDATE chunks SET status = 'FAILED', errorMessage = :error WHERE chunkId = :chunkId")
    suspend fun markChunkAsFailed(chunkId: String, error: String?)

    /**
     * Increment attempt count for a chunk
     * Used when retrying failed transmissions
     * @param chunkId The chunk to update
     * @param error Optional error message from last attempt
     */
    @Query("UPDATE chunks SET attemptCount = attemptCount + 1, errorMessage = :error WHERE chunkId = :chunkId")
    suspend fun incrementAttemptCount(chunkId: String, error: String?)

    // ==================== TRANSFER PROGRESS ====================

    /**
     * Get total chunk count for a transfer
     * @param transferId The transfer identifier
     * @return Total number of chunks
     */
    @Query("SELECT COUNT(*) FROM chunks WHERE transferId = :transferId")
    suspend fun getTotalChunkCount(transferId: String): Int

    /**
     * Get received chunk count for a transfer
     * @param transferId The transfer identifier
     * @return Number of chunks received
     */
    @Query("SELECT COUNT(*) FROM chunks WHERE transferId = :transferId AND status = 'ACKNOWLEDGED'")
    suspend fun getReceivedChunkCount(transferId: String): Int

    /**
     * Get completed chunk count for a transfer
     * @param transferId The transfer identifier
     * @return Number of chunks completed
     */
    @Query("SELECT COUNT(*) FROM chunks WHERE transferId = :transferId AND status = 'COMPLETED'")
    suspend fun getVerifiedChunkCount(transferId: String): Int

    /**
     * Get pending chunk count for a transfer
     * @param transferId The transfer identifier
     * @return Number of chunks waiting to be sent
     */
    @Query("SELECT COUNT(*) FROM chunks WHERE transferId = :transferId AND status = 'PENDING'")
    suspend fun getPendingChunkCount(transferId: String): Int

    /**
     * Get failed chunk count for a transfer
     * @param transferId The transfer identifier
     * @return Number of chunks that failed
     */
    @Query("SELECT COUNT(*) FROM chunks WHERE transferId = :transferId AND status = 'FAILED'")
    suspend fun getFailedChunkCount(transferId: String): Int

    /**
     * Get total bytes transferred for a transfer
     * Sums size of all completed chunks
     * @param transferId The transfer identifier
     * @return Total bytes transferred, null if none
     */
    @Query("SELECT SUM(chunkSize) FROM chunks WHERE transferId = :transferId AND status = 'COMPLETED'")
    suspend fun getTransferredBytes(transferId: String): Long?

    /**
     * Calculate transfer progress percentage
     * @param transferId The transfer identifier
     * @return Progress percentage (0-100)
     */
    @Query("SELECT (CAST(COUNT(CASE WHEN status = 'COMPLETED' THEN 1 END) AS FLOAT) / COUNT(*)) * 100 FROM chunks WHERE transferId = :transferId")
    suspend fun getTransferProgress(transferId: String): Float?

    /**
     * Check if transfer is complete
     * @param transferId The transfer identifier
     * @return True if all chunks completed, false otherwise
     */
    @Query("SELECT COUNT(*) = 0 FROM chunks WHERE transferId = :transferId AND status != 'COMPLETED'")
    suspend fun isTransferComplete(transferId: String): Boolean

    // ==================== PERFORMANCE METRICS ====================

    /**
     * Get average transmission time for a transfer
     * @param transferId The transfer identifier
     * @return Average transmission time in milliseconds, null if no data
     */
    @Query("SELECT AVG(transmissionTime) FROM chunks WHERE transferId = :transferId AND transmissionTime IS NOT NULL")
    suspend fun getAverageTransmissionTime(transferId: String): Long?

    /**
     * Set transmission time for a chunk
     * @param chunkId The chunk to update
     * @param time Transmission time in milliseconds
     */
    @Query("UPDATE chunks SET transmissionTime = :time WHERE chunkId = :chunkId")
    suspend fun setTransmissionTime(chunkId: String, time: Long)

    /**
     * Get fastest chunk transmission time
     * @param transferId The transfer identifier
     * @return Minimum transmission time, null if no data
     */
    @Query("SELECT MIN(transmissionTime) FROM chunks WHERE transferId = :transferId AND transmissionTime IS NOT NULL")
    suspend fun getFastestChunkTime(transferId: String): Long?

    /**
     * Get slowest chunk transmission time
     * @param transferId The transfer identifier
     * @return Maximum transmission time, null if no data
     */
    @Query("SELECT MAX(transmissionTime) FROM chunks WHERE transferId = :transferId AND transmissionTime IS NOT NULL")
    suspend fun getSlowestChunkTime(transferId: String): Long?

    // ==================== TRANSFER MANAGEMENT ====================

    /**
     * Delete entire transfer
     * Removes all chunks for a transfer
     * @param transferId The transfer to delete
     * @return Number of chunks deleted
     */
    @Query("DELETE FROM chunks WHERE transferId = :transferId")
    suspend fun deleteTransfer(transferId: String): Int

    /**
     * Reset failed chunks to pending for retry
     * @param transferId The transfer to retry
     * @return Number of chunks reset
     */
    @Query("UPDATE chunks SET status = 'PENDING', errorMessage = NULL WHERE transferId = :transferId AND status = 'FAILED' AND attemptCount < maxAttempts")
    suspend fun resetFailedChunks(transferId: String): Int

    /**
     * Get transfers with incomplete chunks
     * @return List of transfer IDs with pending/failed chunks
     */
    @Query("SELECT DISTINCT transferId FROM chunks WHERE status IN ('PENDING', 'FAILED', 'TRANSMITTING') GROUP BY transferId")
    suspend fun getIncompleteTransfers(): List<String>

    /**
     * Get stale transfers
     * Transfers with no activity in specified time
     * @param threshold Age threshold
     * @return List of stale transfer IDs
     */
    @Query("SELECT DISTINCT transferId FROM chunks WHERE createdAt < :threshold GROUP BY transferId")
    suspend fun getStaleTransfers(threshold: Date): List<String>

    // ==================== CLEANUP ====================

    /**
     * Delete old failed chunks
     * Removes chunks that failed long ago
     * @param expirationTime Age threshold
     * @return Number of chunks deleted
     */
    @Query("DELETE FROM chunks WHERE createdAt < :expirationTime AND status = 'FAILED'")
    suspend fun deleteFailedChunks(expirationTime: Date): Int

    /**
     * Get chunks that have exhausted retry attempts
     * @return List of chunks that can't be retried
     */
    @Query("SELECT * FROM chunks WHERE attemptCount >= maxAttempts AND status != 'ACKNOWLEDGED'")
    suspend fun getExhaustedChunks(): List<ChunkEntity>

    /**
     * Delete chunks that exhausted retries
     * @param threshold Age threshold
     * @return Number of chunks deleted
     */
    @Query("DELETE FROM chunks WHERE attemptCount >= maxAttempts AND createdAt < :threshold")
    suspend fun deleteExhaustedChunks(threshold: Date): Int

    /**
     * Delete completed transfers older than threshold
     * @param threshold Age threshold
     * @return Number of chunks deleted
     */
    @Query("DELETE FROM chunks WHERE transferId IN (SELECT transferId FROM chunks WHERE createdAt < :threshold GROUP BY transferId HAVING COUNT(*) = SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END))")
    suspend fun deleteCompletedOldTransfers(threshold: Date): Int

    /**
     * Get chunk statistics for a transfer - count by status
     * @param transferId The transfer identifier
     * @return List of status counts
     */
    @Query("SELECT status, COUNT(*) as count FROM chunks WHERE transferId = :transferId GROUP BY status")
    suspend fun getChunkStatistics(transferId: String): List<ChunkStatusCount>
}

/**
 * Data class for chunk status statistics
 * Used by getChunkStatistics query
 */
data class ChunkStatusCount(
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "count")
    val count: Int
) {
    fun toChunkStatus(): ChunkStatus = ChunkStatus.valueOf(status)
}