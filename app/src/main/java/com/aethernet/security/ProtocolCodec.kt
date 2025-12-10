package com.aethernet.security

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater



/**
 * Protocol codec for encoding/decoding mesh network messages
 *
 * Message Format:
 * [Header: 32 bytes] [Payload: variable] [Checksum: 4 bytes]
 *
 * Header Format:
 * - Version (1 byte)
 * - Message Type (1 byte)
 * - Flags (2 bytes)
 * - Sequence Number (4 bytes)
 * - Timestamp (8 bytes)
 * - Source ID Length (1 byte)
 * - Destination ID Length (1 byte)
 * - Payload Length (4 bytes)
 * - Reserved (10 bytes)
 */
object ProtocolCodec {

    private const val VERSION: Byte = 0x01
    private const val HEADER_SIZE = 32
    private const val CHECKSUM_SIZE = 4
    private const val MIN_MESSAGE_SIZE = HEADER_SIZE + CHECKSUM_SIZE

    /**
     * Encode a protocol message into bytes
     */
    fun encode(message: ProtocolMessage): ByteArray {
        val sourceIdBytes = message.sourceId.toByteArray(Charsets.UTF_8)
        val destIdBytes = message.destinationId.toByteArray(Charsets.UTF_8)
        val payload = if (message.flags and MessageFlags.COMPRESSED != 0) {
            compress(message.payload)
        } else {
            message.payload
        }

        // Serialize metadata
        val metadataBytes = encodeMetadata(message.metadata)

        val totalSize = HEADER_SIZE + sourceIdBytes.size + destIdBytes.size +
                payload.size + metadataBytes.size + CHECKSUM_SIZE
        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)

        // Write header
        buffer.put(VERSION)
        buffer.put(message.type.value)
        buffer.putShort(message.flags.toShort())
        buffer.putInt(message.sequenceNumber)
        buffer.putLong(message.timestamp)
        buffer.put(sourceIdBytes.size.toByte())
        buffer.put(destIdBytes.size.toByte())
        buffer.putInt(payload.size)
        buffer.putInt(metadataBytes.size)  // Use reserved space for metadata size
        buffer.put(ByteArray(6)) // Remaining reserved

        // Write IDs, payload, and metadata
        buffer.put(sourceIdBytes)
        buffer.put(destIdBytes)
        buffer.put(payload)
        buffer.put(metadataBytes)

        // Calculate and write checksum
        val dataForChecksum = buffer.array().copyOfRange(0, buffer.position())
        val checksum = calculateChecksum(dataForChecksum)
        buffer.putInt(checksum)

        return buffer.array()
    }

    /**
     * Encode metadata map into bytes
     */
    private fun encodeMetadata(metadata: Map<String, Any>?): ByteArray {
        if (metadata.isNullOrEmpty()) return ByteArray(0)

        val buffer = ByteBuffer.allocate(64 * 1024) // Max 64KB for metadata
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(metadata.size)

        metadata.forEach { (key, value) ->
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            buffer.put(keyBytes.size.toByte())
            buffer.put(keyBytes)

            when (value) {
                is ByteArray -> {
                    buffer.put(0x01)  // Type: ByteArray
                    buffer.putInt(value.size)
                    buffer.put(value)
                }
                is Long -> {
                    buffer.put(0x02)  // Type: Long
                    buffer.putLong(value)
                }
                is String -> {
                    buffer.put(0x03)  // Type: String
                    val valueBytes = value.toByteArray(Charsets.UTF_8)
                    buffer.putInt(valueBytes.size)
                    buffer.put(valueBytes)
                }
                else -> {
                    // Skip unknown types
                    buffer.put(0x00)
                }
            }
        }

        return buffer.array().copyOfRange(0, buffer.position())
    }

    /**
     * Decode bytes into a protocol message
     */
    @Throws(Exception::class)
    fun decode(data: ByteArray): ProtocolMessage {
        if (data.size < MIN_MESSAGE_SIZE) {
            throw ProtocolException("Message too small: ${data.size} bytes")
        }

        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)

        // Verify checksum
        val checksumOffset = data.size - CHECKSUM_SIZE
        val dataForChecksum = data.copyOfRange(0, checksumOffset)
        val storedChecksum = buffer.getInt(checksumOffset)
        val calculatedChecksum = calculateChecksum(dataForChecksum)

        if (storedChecksum != calculatedChecksum) {
            throw ProtocolException("Checksum mismatch: expected $calculatedChecksum, got $storedChecksum")
        }

        // Read header
        val version = buffer.get()
        if (version != VERSION) {
            throw ProtocolException("Unsupported protocol version: $version")
        }

        val type = ProtocolMessageType.fromValue(buffer.get())
        val flags = buffer.getShort().toInt()
        val sequenceNumber = buffer.getInt()
        val timestamp = buffer.getLong()
        val sourceIdLength = buffer.get().toInt() and 0xFF
        val destIdLength = buffer.get().toInt() and 0xFF
        val payloadLength = buffer.getInt()
        val metadataLength = buffer.getInt()  // Read metadata length from header
        buffer.position(buffer.position() + 6) // Skip remaining reserved

        // Read IDs
        val sourceIdBytes = ByteArray(sourceIdLength)
        buffer.get(sourceIdBytes)
        val sourceId = String(sourceIdBytes, Charsets.UTF_8)

        val destIdBytes = ByteArray(destIdLength)
        buffer.get(destIdBytes)
        val destinationId = String(destIdBytes, Charsets.UTF_8)

        // Read payload
        val payloadBytes = ByteArray(payloadLength)
        buffer.get(payloadBytes)

        val payload = if (flags and MessageFlags.COMPRESSED != 0) {
            decompress(payloadBytes)
        } else {
            payloadBytes
        }

        // Read metadata if present
        val metadata = if (metadataLength > 0) {
            val metadataBytes = ByteArray(metadataLength)
            buffer.get(metadataBytes)
            decodeMetadata(metadataBytes)
        } else {
            null
        }

        return ProtocolMessage(
            type = type,
            sourceId = sourceId,
            destinationId = destinationId,
            payload = payload,
            sequenceNumber = sequenceNumber,
            timestamp = timestamp,
            flags = flags,
            metadata = metadata
        )
    }

    /**
     * Decode metadata from bytes
     */
    private fun decodeMetadata(data: ByteArray): Map<String, Any> {
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val count = buffer.getInt()
        val metadata = mutableMapOf<String, Any>()

        repeat(count) {
            val keyLength = buffer.get().toInt() and 0xFF
            val keyBytes = ByteArray(keyLength)
            buffer.get(keyBytes)
            val key = String(keyBytes, Charsets.UTF_8)

            val typeTag = buffer.get()

            // Skip unknown types
            if (typeTag.toInt() !in listOf(0x01, 0x02, 0x03)) {
                return@repeat  // Continue to next iteration
            }

            val value: Any = when (typeTag.toInt()) {
                0x01 -> {  // ByteArray
                    val size = buffer.getInt()
                    val bytes = ByteArray(size)
                    buffer.get(bytes)
                    bytes
                }
                0x02 -> {  // Long
                    buffer.getLong()
                }
                0x03 -> {  // String
                    val size = buffer.getInt()
                    val bytes = ByteArray(size)
                    buffer.get(bytes)
                    String(bytes, Charsets.UTF_8)
                }
                else -> throw IllegalStateException("Unreachable: type $typeTag already validated")
            }

            metadata[key] = value
        }

        return metadata
    }

    /**
     * Calculate CRC32 checksum
     */
    private fun calculateChecksum(data: ByteArray): Int {
        val crc = CRC32()
        crc.update(data)
        return crc.value.toInt()
    }

    /**
     * Compress data using DEFLATE
     */
    private fun compress(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(data)
        deflater.finish()

        val buffer = ByteArray(data.size * 2) // Allocate extra space
        val compressedSize = deflater.deflate(buffer)
        deflater.end()

        return buffer.copyOfRange(0, compressedSize)
    }

    /**
     * Decompress data using INFLATE
     */
    private fun decompress(data: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)

        val buffer = ByteArray(data.size * 4) // Allocate 4x space
        val decompressedSize = inflater.inflate(buffer)
        inflater.end()

        return buffer.copyOfRange(0, decompressedSize)
    }
}

/**
 * Protocol message structure
 */
data class ProtocolMessage(
    val type: ProtocolMessageType,
    val sourceId: String,
    val destinationId: String,
    val payload: ByteArray,
    val sequenceNumber: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val flags: Int = 0,
    val hopCount: Int = 0,
    val ttl: Int = 64,
    val metadata: Map<String, Any>? = null  // ADD THIS
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ProtocolMessage  // FIX: Remove ?: return false
        if (type != other.type) return false
        if (sourceId != other.sourceId) return false
        if (destinationId != other.destinationId) return false
        if (!payload.contentEquals(other.payload)) return false
        if (sequenceNumber != other.sequenceNumber) return false
        if (timestamp != other.timestamp) return false
        if (flags != other.flags) return false
        if (metadata != other.metadata) return false  // ADD THIS
        return true
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + sourceId.hashCode()
        result = 31 * result + destinationId.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + sequenceNumber
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + flags
        result = 31 * result + (metadata?.hashCode() ?: 0)  // ADD THIS
        return result
    }
}


/**
 * Message types
 */
enum class ProtocolMessageType(val value: Byte) {
    DATA(0x01),
    CONTROL(0x02),
    ROUTING(0x03),
    DISCOVERY(0x04),
    KEEPALIVE(0x05),
    ACK(0x06),
    NACK(0x07),
    HANDSHAKE(0x08),
    GOODBYE(0x09);

    companion object {
        private val map = values().associateBy(ProtocolMessageType::value)
        @Throws(Exception::class)
        fun fromValue(value: Byte): ProtocolMessageType = map[value]
            ?: throw ProtocolException("Unknown message type: $value")
    }
}

/**
 * Message flags
 */
object MessageFlags {
    const val NONE = 0x0000
    const val COMPRESSED = 0x0001
    const val ENCRYPTED = 0x0002
    const val PRIORITY = 0x0004
    const val BROADCAST = 0x0008
    const val MULTICAST = 0x0010
    const val RELAY = 0x0020
    const val FRAGMENTED = 0x0040
    const val LAST_FRAGMENT = 0x0080
    const val REQUIRES_ACK = 0x0100
    const val DUPLICATE = 0x0200
}

/**
 * Protocol exception
 */
class ProtocolException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Routing message encoder/decoder
 */
object RoutingCodec {

    /**
     * Encode routing update message
     */
    fun encodeRoutingUpdate(routes: List<RouteInfo>): ByteArray {
        val buffer = ByteBuffer.allocate(4 + routes.size * 64) // Estimate size
        buffer.putInt(routes.size)

        routes.forEach { route ->
            val destBytes = route.destination.toByteArray(Charsets.UTF_8)
            val nextHopBytes = route.nextHop.toByteArray(Charsets.UTF_8)

            buffer.put(destBytes.size.toByte())
            buffer.put(destBytes)
            buffer.put(nextHopBytes.size.toByte())
            buffer.put(nextHopBytes)
            buffer.putInt(route.metric)
            buffer.putInt(route.sequenceNumber)
            buffer.putLong(route.timestamp)
        }

        return buffer.array().copyOfRange(0, buffer.position())
    }

    /**
     * Decode routing update message
     */
    fun decodeRoutingUpdate(data: ByteArray): List<RouteInfo> {
        val buffer = ByteBuffer.wrap(data)
        val count = buffer.getInt()
        val routes = CopyOnWriteArrayList<RouteInfo>()  // Remove 'private'
        repeat(count) {
            val destLength = buffer.get().toInt() and 0xFF
            val destBytes = ByteArray(destLength)
            buffer.get(destBytes)
            val destination = String(destBytes, Charsets.UTF_8)

            val nextHopLength = buffer.get().toInt() and 0xFF
            val nextHopBytes = ByteArray(nextHopLength)
            buffer.get(nextHopBytes)
            val nextHop = String(nextHopBytes, Charsets.UTF_8)

            val metric = buffer.getInt()
            val sequenceNumber = buffer.getInt()
            val timestamp = buffer.getLong()

            routes.add(RouteInfo(destination, nextHop, metric, sequenceNumber, timestamp))
        }

        return routes
    }
}

/**
 * Route information for routing updates
 */
data class RouteInfo(
    val destination: String,
    val nextHop: String,
    val metric: Int,
    val sequenceNumber: Int,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Discovery message encoder/decoder
 */
object DiscoveryCodec {

    /**
     * Encode discovery announcement
     */
    fun encodeAnnouncement(announcement: DiscoveryAnnouncement): ByteArray {
        val nodeIdBytes = announcement.nodeId.toByteArray(Charsets.UTF_8)
        val displayNameBytes = (announcement.displayName ?: "").toByteArray(Charsets.UTF_8)
        val capabilitiesBytes = announcement.capabilities.joinToString(",").toByteArray(Charsets.UTF_8)

        val buffer = ByteBuffer.allocate(
            1 + nodeIdBytes.size +
                    1 + displayNameBytes.size +
                    1 + capabilitiesBytes.size +
                    12
        )

        buffer.put(nodeIdBytes.size.toByte())
        buffer.put(nodeIdBytes)
        buffer.put(displayNameBytes.size.toByte())
        buffer.put(displayNameBytes)
        buffer.put(capabilitiesBytes.size.toByte())
        buffer.put(capabilitiesBytes)
        buffer.putInt(announcement.signalStrength)
        buffer.putLong(announcement.timestamp)

        return buffer.array()
    }

    /**
     * Decode discovery announcement
     */
    fun decodeAnnouncement(data: ByteArray): DiscoveryAnnouncement {
        val buffer = ByteBuffer.wrap(data)

        val nodeIdLength = buffer.get().toInt() and 0xFF
        val nodeIdBytes = ByteArray(nodeIdLength)
        buffer.get(nodeIdBytes)
        val nodeId = String(nodeIdBytes, Charsets.UTF_8)

        val displayNameLength = buffer.get().toInt() and 0xFF
        val displayNameBytes = ByteArray(displayNameLength)
        buffer.get(displayNameBytes)
        val displayName = String(displayNameBytes, Charsets.UTF_8).takeIf { it.isNotEmpty() }

        val capabilitiesLength = buffer.get().toInt() and 0xFF
        val capabilitiesBytes = ByteArray(capabilitiesLength)
        buffer.get(capabilitiesBytes)
        val capabilities = String(capabilitiesBytes, Charsets.UTF_8)
            .split(",")
            .filter { it.isNotEmpty() }

        val signalStrength = buffer.getInt()
        val timestamp = buffer.getLong()

        return DiscoveryAnnouncement(
            nodeId = nodeId,
            displayName = displayName,
            capabilities = capabilities,
            signalStrength = signalStrength,
            timestamp = timestamp
        )
    }
}

/**
 * Discovery announcement
 */
data class DiscoveryAnnouncement(
    val nodeId: String,
    val displayName: String? = null,
    val capabilities: List<String> = emptyList(),
    val signalStrength: Int = -70,
    val timestamp: Long = System.currentTimeMillis()
)