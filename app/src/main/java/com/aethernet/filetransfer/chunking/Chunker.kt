package com.aethernet.filetransfer.chunking

import com.aethernet.model.FileChunk
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Chunker - File chunking and reassembly system
 *
 * Handles breaking large files into manageable chunks for mesh transfer
 * and reassembling them on the receiving end.
 *
 * Features:
 * - Configurable chunk sizes
 * - SHA-256 checksums for integrity
 * - Efficient I/O with coroutines
 * - Progress tracking
 */
@Singleton
class Chunker @Inject constructor() {

    companion object {
        private const val DEFAULT_CHUNK_SIZE = 64 * 1024 // 64 KB
        private const val HASH_ALGORITHM = "SHA-256"
    }

    /**
     * Chunk a file into multiple FileChunk objects
     *
     * @param fileId Unique identifier for this file transfer
     * @param filePath Path to the file to chunk
     * @param chunkSize Size of each chunk in bytes (default 64KB)
     * @param senderId ID of the peer sending the file
     * @param recipientId ID of the peer receiving the file
     * @return List of FileChunk objects
     * @throws IllegalArgumentException if file doesn't exist
     * @throws Exception for I/O errors
     */
    @Throws(Exception::class)
    suspend fun chunkFile(
        fileId: String,
        filePath: String,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        senderId: String,
        recipientId: String
    ): List<FileChunk> = withContext(Dispatchers.IO) {
        try {
            val file = File(filePath)

            if (!file.exists()) {
                throw IllegalArgumentException("File not found: $filePath")
            }

            if (!file.canRead()) {
                throw IllegalArgumentException("File not readable: $filePath")
            }

            val fileSize = file.length()
            val totalChunks = ((fileSize + chunkSize - 1) / chunkSize).toInt()
            val chunks = mutableListOf<FileChunk>()

            Timber.d("📦 Chunking file: $filePath (${fileSize} bytes → $totalChunks chunks)")

            val buffer = ByteArray(chunkSize)
            val digest = MessageDigest.getInstance(HASH_ALGORITHM)
            val timestamp = System.currentTimeMillis()

            file.inputStream().use { input ->
                var chunkIndex = 0
                var bytesRead: Int

                while (input.read(buffer).also { bytesRead = it } != -1) {
                    // Get actual chunk data (might be less than buffer size for last chunk)
                    val chunkData = if (bytesRead < chunkSize) {
                        buffer.copyOf(bytesRead)
                    } else {
                        buffer.clone()
                    }

                    // Calculate checksum
                    digest.reset()
                    val checksum = digest.digest(chunkData).joinToString("") {
                        "%02x".format(it)
                    }

                    // Create chunk
                    val chunk = FileChunk(
                        chunkId = "$fileId-$chunkIndex",
                        fileId = fileId,
                        chunkIndex = chunkIndex,
                        totalChunks = totalChunks,
                        chunkSize = bytesRead,
                        data = chunkData,
                        checksum = checksum,
                        transferStatus = FileChunk.STATUS_PENDING,
                        retryCount = 0,
                        priority = 5,
                        senderId = senderId,
                        recipientId = recipientId,
                        timestamp = timestamp
                    )

                    chunks.add(chunk)
                    chunkIndex++

                    if (chunkIndex % 100 == 0) {
                        Timber.v("Chunked $chunkIndex/$totalChunks chunks")
                    }
                }
            }

            Timber.d("✅ Chunked file into ${chunks.size} chunks")
            chunks

        } catch (e: IllegalArgumentException) {
            Timber.e(e, "❌ Invalid file for chunking")
            throw e
        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to chunk file: $filePath")
            throw e
        }
    }

    /**
     * Reassemble chunks back into a complete file
     *
     * @param chunks List of FileChunk objects (will be sorted by chunkIndex)
     * @param outputPath Path where the reassembled file should be written
     * @param verifyChecksums Whether to verify chunk checksums (default true)
     * @return true if successful, false otherwise
     */
    suspend fun reassembleFile(
        chunks: List<FileChunk>,
        outputPath: String,
        verifyChecksums: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            if (chunks.isEmpty()) {
                Timber.e("❌ No chunks provided for reassembly")
                return@withContext false
            }

            // Verify we have all chunks
            val sortedChunks = chunks.sortedBy { it.chunkIndex }
            val expectedTotal = sortedChunks.first().totalChunks

            if (sortedChunks.size != expectedTotal) {
                Timber.e("❌ Missing chunks: have ${sortedChunks.size}, expected $expectedTotal")
                return@withContext false
            }

            // Verify chunk sequence
            sortedChunks.forEachIndexed { index, chunk ->
                if (chunk.chunkIndex != index) {
                    Timber.e("❌ Chunk sequence broken at index $index")
                    return@withContext false
                }
            }

            // Verify checksums if requested
            if (verifyChecksums) {
                val digest = MessageDigest.getInstance(HASH_ALGORITHM)

                for (chunk in sortedChunks) {
                    digest.reset()
                    val calculatedChecksum = digest.digest(chunk.data).joinToString("") {
                        "%02x".format(it)
                    }

                    if (calculatedChecksum != chunk.checksum) {
                        Timber.e("❌ Checksum mismatch for chunk ${chunk.chunkIndex}")
                        return@withContext false
                    }
                }

                Timber.d("✅ All checksums verified")
            }

            // Create output file
            val outputFile = File(outputPath)
            outputFile.parentFile?.mkdirs()

            Timber.d("📝 Reassembling ${sortedChunks.size} chunks to $outputPath")

            // Write chunks to file
            outputFile.outputStream().use { out ->
                sortedChunks.forEachIndexed { index, chunk ->
                    out.write(chunk.data)

                    if ((index + 1) % 100 == 0) {
                        Timber.v("Written ${index + 1}/${sortedChunks.size} chunks")
                    }
                }
            }

            // Verify file was created
            if (!outputFile.exists()) {
                Timber.e("❌ Output file was not created")
                return@withContext false
            }

            val expectedSize = sortedChunks.sumOf { it.chunkSize.toLong() }
            val actualSize = outputFile.length()

            if (actualSize != expectedSize) {
                Timber.e("❌ File size mismatch: expected $expectedSize, got $actualSize")
                return@withContext false
            }

            Timber.d("✅ File reassembled successfully: $outputPath (${actualSize} bytes)")
            true

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to reassemble file: $outputPath")
            false
        }
    }

    /**
     * Verify a single chunk's checksum
     *
     * @param chunk The chunk to verify
     * @return true if checksum is valid, false otherwise
     */
    fun verifyChunkChecksum(chunk: FileChunk): Boolean {
        return try {
            val digest = MessageDigest.getInstance(HASH_ALGORITHM)
            val calculatedChecksum = digest.digest(chunk.data).joinToString("") {
                "%02x".format(it)
            }

            val isValid = calculatedChecksum == chunk.checksum

            if (!isValid) {
                Timber.w("⚠️ Checksum mismatch for chunk ${chunk.chunkIndex}")
            }

            isValid

        } catch (e: Exception) {
            Timber.e(e, "Failed to verify chunk checksum")
            false
        }
    }

    /**
     * Calculate optimal chunk size based on file size
     *
     * @param fileSize Size of the file in bytes
     * @return Recommended chunk size
     */
    fun calculateOptimalChunkSize(fileSize: Long): Int {
        return when {
            fileSize < 1024 * 1024 -> 32 * 1024 // <1MB: 32KB chunks
            fileSize < 10 * 1024 * 1024 -> 64 * 1024 // <10MB: 64KB chunks
            fileSize < 100 * 1024 * 1024 -> 128 * 1024 // <100MB: 128KB chunks
            else -> 256 * 1024 // ≥100MB: 256KB chunks
        }
    }

    /**
     * Get progress percentage for a set of chunks
     *
     * @param chunks List of chunks to check
     * @return Progress percentage (0-100)
     */
    fun getTransferProgress(chunks: List<FileChunk>): Float {
        if (chunks.isEmpty()) return 0f

        val completedChunks = chunks.count {
            it.transferStatus == FileChunk.STATUS_COMPLETED
        }

        return (completedChunks.toFloat() / chunks.size) * 100f
    }

    /**
     * Check if all chunks are present and complete
     *
     * @param chunks List of chunks to check
     * @return true if transfer is complete, false otherwise
     */
    fun isTransferComplete(chunks: List<FileChunk>): Boolean {
        if (chunks.isEmpty()) return false

        val expectedTotal = chunks.first().totalChunks
        if (chunks.size != expectedTotal) return false

        return chunks.all { it.transferStatus == FileChunk.STATUS_COMPLETED }
    }

    /**
     * Get missing chunk indices
     *
     * @param chunks List of chunks received so far
     * @param totalChunks Total number of chunks expected
     * @return List of missing chunk indices
     */
    fun getMissingChunkIndices(chunks: List<FileChunk>, totalChunks: Int): List<Int> {
        val receivedIndices = chunks.map { it.chunkIndex }.toSet()
        return (0 until totalChunks).filter { it !in receivedIndices }
    }
}