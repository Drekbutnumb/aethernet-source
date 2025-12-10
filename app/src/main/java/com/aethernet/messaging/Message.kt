package com.aethernet.messaging

import com.aethernet.data.entities.EntityDeliveryStatus
import com.aethernet.data.entities.MediaMessageType
import com.aethernet.data.entities.MessageEntity
import com.aethernet.core.TransportType
import java.util.Date
import java.util.UUID
import android.util.Base64

data class Message(
    val id: String = UUID.randomUUID().toString(),
    val senderPeerId: String,
    val recipientPeerId: String,
    val content: ByteArray,
    val timestamp: Long = System.currentTimeMillis(),
    val type: ApplicationMessageType = ApplicationMessageType.TEXT,
    val priority: ApplicationMessagePriority = ApplicationMessagePriority.NORMAL,
    val encrypted: Boolean = true,
    val requiresAck: Boolean = true,
    val deliveryStatus: ApplicationDeliveryStatus = ApplicationDeliveryStatus.PENDING,
    val readStatus: Boolean = false,
    val transportType: TransportType? = null,
    val retryCount: Int = 0,
    val maxRetries: Int = 3,
    val expiresAt: Long = timestamp + 3600000,
    val ttlSeconds: Long = 3600,
    val signature: String? = null,
    val encryptionKeyId: String? = null,
    val encryptionIV: String? = null,
    val sequenceNumber: Long = 0,
    val hopCount: Int = 0,
    val metadata: Map<String, String> = emptyMap(),
    val syncStatus: ApplicationSyncStatus = ApplicationSyncStatus.PENDING
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Message) return false
        if (id != other.id) return false
        if (senderPeerId != other.senderPeerId) return false
        if (recipientPeerId != other.recipientPeerId) return false
        if (!content.contentEquals(other.content)) return false
        if (timestamp != other.timestamp) return false
        if (type != other.type) return false
        if (priority != other.priority) return false
        if (encrypted != other.encrypted) return false
        if (requiresAck != other.requiresAck) return false
        if (deliveryStatus != other.deliveryStatus) return false
        if (readStatus != other.readStatus) return false
        if (transportType != other.transportType) return false
        if (retryCount != other.retryCount) return false
        if (maxRetries != other.maxRetries) return false
        if (expiresAt != other.expiresAt) return false
        if (ttlSeconds != other.ttlSeconds) return false
        if (signature != other.signature) return false
        if (encryptionKeyId != other.encryptionKeyId) return false
        if (encryptionIV != other.encryptionIV) return false
        if (sequenceNumber != other.sequenceNumber) return false
        if (hopCount != other.hopCount) return false
        if (metadata != other.metadata) return false
        if (syncStatus != other.syncStatus) return false
        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + senderPeerId.hashCode()
        result = 31 * result + recipientPeerId.hashCode()
        result = 31 * result + content.contentHashCode()
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + priority.hashCode()
        result = 31 * result + encrypted.hashCode()
        result = 31 * result + requiresAck.hashCode()
        result = 31 * result + deliveryStatus.hashCode()
        result = 31 * result + readStatus.hashCode()
        result = 31 * result + (transportType?.hashCode() ?: 0)
        result = 31 * result + retryCount
        result = 31 * result + maxRetries
        result = 31 * result + expiresAt.hashCode()
        result = 31 * result + ttlSeconds.hashCode()
        result = 31 * result + (signature?.hashCode() ?: 0)
        result = 31 * result + (encryptionKeyId?.hashCode() ?: 0)
        result = 31 * result + (encryptionIV?.hashCode() ?: 0)
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + hopCount
        result = 31 * result + metadata.hashCode()
        result = 31 * result + syncStatus.hashCode()
        return result
    }
}

enum class ApplicationMessageType {
    TEXT, FILE, SYSTEM, FRIEND_REQUEST, FRIEND_ACCEPT, FRIEND_CONFIRM, CONTROL, ACK;

    fun toEntityType(): MediaMessageType = when (this) {
        TEXT -> MediaMessageType.TEXT
        FILE -> MediaMessageType.FILE
        SYSTEM, FRIEND_REQUEST, FRIEND_ACCEPT, FRIEND_CONFIRM, CONTROL, ACK -> MediaMessageType.SYSTEM
    }
    
    companion object {
        // Type bytes for wire protocol
        const val TYPE_TEXT: Byte = 0x10
        const val TYPE_FILE: Byte = 0x11
        const val TYPE_SYSTEM: Byte = 0x12
        const val TYPE_FRIEND_REQUEST: Byte = 0x01
        const val TYPE_FRIEND_ACCEPT: Byte = 0x02
        const val TYPE_FRIEND_CONFIRM: Byte = 0x03
        const val TYPE_CONTROL: Byte = 0x20
        const val TYPE_ACK: Byte = 0x30
        
        fun fromTypeByte(byte: Byte): ApplicationMessageType = when (byte) {
            TYPE_TEXT -> TEXT
            TYPE_FILE -> FILE
            TYPE_SYSTEM -> SYSTEM
            TYPE_FRIEND_REQUEST -> FRIEND_REQUEST
            TYPE_FRIEND_ACCEPT -> FRIEND_ACCEPT
            TYPE_FRIEND_CONFIRM -> FRIEND_CONFIRM
            TYPE_CONTROL -> CONTROL
            TYPE_ACK -> ACK
            else -> SYSTEM
        }
    }
    
    fun toTypeByte(): Byte = when (this) {
        TEXT -> TYPE_TEXT
        FILE -> TYPE_FILE
        SYSTEM -> TYPE_SYSTEM
        FRIEND_REQUEST -> TYPE_FRIEND_REQUEST
        FRIEND_ACCEPT -> TYPE_FRIEND_ACCEPT
        FRIEND_CONFIRM -> TYPE_FRIEND_CONFIRM
        CONTROL -> TYPE_CONTROL
        ACK -> TYPE_ACK
    }
}

enum class ApplicationMessagePriority(val value: Int) {
    LOW(1), NORMAL(5), HIGH(7), URGENT(10);

    companion object {
        fun fromInt(value: Int): ApplicationMessagePriority = when {
            value <= 2 -> LOW
            value <= 6 -> NORMAL
            value <= 8 -> HIGH
            else -> URGENT
        }
    }
}

enum class ApplicationDeliveryStatus {
    PENDING, SENT, DELIVERED, FAILED, EXPIRED;

    fun toEntityStatus(): EntityDeliveryStatus = when (this) {
        PENDING -> EntityDeliveryStatus.PENDING
        SENT -> EntityDeliveryStatus.SENT
        DELIVERED -> EntityDeliveryStatus.DELIVERED
        FAILED -> EntityDeliveryStatus.FAILED
        EXPIRED -> EntityDeliveryStatus.EXPIRED
    }
}

enum class ApplicationSyncStatus {
    PENDING, IN_PROGRESS, SYNCED, FAILED
}

fun Message.toEntity(conversationId: String): MessageEntity {
    return MessageEntity(
        messageId = id,
        conversationId = conversationId,
        senderPeerId = senderPeerId,
        recipientPeerId = recipientPeerId,
        messageType = type.toEntityType(),
        content = Base64.encodeToString(content, Base64.NO_WRAP),
        timestamp = Date(timestamp),
        deliveryStatus = deliveryStatus.toEntityStatus(),
        isEncrypted = encrypted,
        priority = priority.value,
        needsSync = syncStatus != ApplicationSyncStatus.SYNCED,
        retryCount = retryCount,
        maxRetries = maxRetries,
        expiresAt = if (expiresAt > 0) Date(expiresAt) else null,
        ttlSeconds = ttlSeconds,
        transportUsed = transportType?.name,
        signature = signature,
        encryptionKeyId = encryptionKeyId,
        encryptionIV = encryptionIV,
        sequenceNumber = sequenceNumber,
        metadata = if (metadata.isNotEmpty()) metadata.entries.joinToString(",") { "${it.key}:${it.value}" } else null,
        readAt = if (readStatus) Date(timestamp) else null
    )
}

fun MessageEntity.toMessage(): Message {
    val metadataMap = metadata?.split(",")?.associate {
        val (key, value) = it.split(":", limit = 2)
        key to value
    } ?: emptyMap()

    return Message(
        id = messageId,
        senderPeerId = senderPeerId,
        recipientPeerId = recipientPeerId,
        content = Base64.decode(content, Base64.NO_WRAP),
        timestamp = timestamp.time,
        type = messageType.toApplicationType(),
        priority = ApplicationMessagePriority.fromInt(priority),
        encrypted = isEncrypted,
        requiresAck = true,
        deliveryStatus = deliveryStatus.toApplicationStatus(),
        readStatus = readAt != null,
        transportType = transportUsed?.let { TransportType.valueOf(it) },
        retryCount = retryCount,
        maxRetries = maxRetries,
        expiresAt = expiresAt?.time ?: 0L,
        ttlSeconds = ttlSeconds ?: 3600,
        signature = signature,
        encryptionKeyId = encryptionKeyId,
        encryptionIV = encryptionIV,
        sequenceNumber = sequenceNumber,
        hopCount = 0,
        metadata = metadataMap,
        syncStatus = if (needsSync) ApplicationSyncStatus.PENDING else ApplicationSyncStatus.SYNCED
    )
}

fun MediaMessageType.toApplicationType(): ApplicationMessageType = when (this) {
    MediaMessageType.TEXT -> ApplicationMessageType.TEXT
    MediaMessageType.FILE -> ApplicationMessageType.FILE
    else -> ApplicationMessageType.SYSTEM
}

fun EntityDeliveryStatus.toApplicationStatus(): ApplicationDeliveryStatus = when (this) {
    EntityDeliveryStatus.PENDING -> ApplicationDeliveryStatus.PENDING
    EntityDeliveryStatus.SENDING, EntityDeliveryStatus.SENT -> ApplicationDeliveryStatus.SENT
    EntityDeliveryStatus.DELIVERED, EntityDeliveryStatus.READ -> ApplicationDeliveryStatus.DELIVERED
    EntityDeliveryStatus.FAILED -> ApplicationDeliveryStatus.FAILED
    EntityDeliveryStatus.EXPIRED -> ApplicationDeliveryStatus.EXPIRED
}

fun List<Message>.toEntities(conversationId: String): List<MessageEntity> = map { it.toEntity(conversationId) }
fun List<MessageEntity>.toMessages(): List<Message> = map { it.toMessage() }

fun com.aethernet.model.Message.toAppMessage(): Message {
    return Message(
        id = messageId,
        senderPeerId = senderId,
        recipientPeerId = recipientId,
        content = content.toByteArray(),
        timestamp = timestamp,
        type = when (contentType) {
            com.aethernet.model.Message.CONTENT_TYPE_TEXT -> ApplicationMessageType.TEXT
            com.aethernet.model.Message.CONTENT_TYPE_FILE -> ApplicationMessageType.FILE
            com.aethernet.model.Message.CONTENT_TYPE_IMAGE -> ApplicationMessageType.FILE
            com.aethernet.model.Message.CONTENT_TYPE_AUDIO -> ApplicationMessageType.FILE
            else -> ApplicationMessageType.SYSTEM
        },
        priority = ApplicationMessagePriority.fromInt(priority),
        encrypted = isEncrypted,
        requiresAck = true,
        deliveryStatus = when (deliveryStatus) {
            com.aethernet.model.Message.DELIVERY_PENDING -> ApplicationDeliveryStatus.PENDING
            com.aethernet.model.Message.DELIVERY_SENT -> ApplicationDeliveryStatus.SENT
            com.aethernet.model.Message.DELIVERY_DELIVERED -> ApplicationDeliveryStatus.DELIVERED
            com.aethernet.model.Message.DELIVERY_FAILED -> ApplicationDeliveryStatus.FAILED
            else -> ApplicationDeliveryStatus.PENDING
        },
        readStatus = readStatus,
        transportType = null,
        retryCount = 0,
        maxRetries = 3,
        expiresAt = timestamp + (ttl * 1000L),
        ttlSeconds = ttl.toLong(),
        signature = signature,
        encryptionKeyId = null,
        encryptionIV = encryptionIV,
        sequenceNumber = sequenceNumber,
        hopCount = hopCount,
        metadata = emptyMap(),
        syncStatus = when (syncStatus) {
            com.aethernet.model.Message.SYNC_PENDING -> ApplicationSyncStatus.PENDING
            com.aethernet.model.Message.SYNC_IN_PROGRESS -> ApplicationSyncStatus.IN_PROGRESS
            com.aethernet.model.Message.SYNC_SYNCED -> ApplicationSyncStatus.SYNCED
            com.aethernet.model.Message.SYNC_FAILED -> ApplicationSyncStatus.FAILED
            else -> ApplicationSyncStatus.PENDING
        }
    )
}

fun Message.toModelMessage(): com.aethernet.model.Message {
    return com.aethernet.model.Message(
        messageId = id,
        senderId = senderPeerId,
        recipientId = recipientPeerId,
        content = String(content),
        contentType = when (type) {
            ApplicationMessageType.TEXT -> com.aethernet.model.Message.CONTENT_TYPE_TEXT
            ApplicationMessageType.FILE -> com.aethernet.model.Message.CONTENT_TYPE_FILE
            else -> com.aethernet.model.Message.CONTENT_TYPE_TEXT
        },
        timestamp = timestamp,
        isEncrypted = encrypted,
        encryptionIV = encryptionIV,
        signature = signature,
        hopCount = hopCount,
        ttl = (ttlSeconds / 1000).toInt(),
        priority = priority.value,
        syncStatus = when (syncStatus) {
            ApplicationSyncStatus.PENDING -> com.aethernet.model.Message.SYNC_PENDING
            ApplicationSyncStatus.IN_PROGRESS -> com.aethernet.model.Message.SYNC_IN_PROGRESS
            ApplicationSyncStatus.SYNCED -> com.aethernet.model.Message.SYNC_SYNCED
            ApplicationSyncStatus.FAILED -> com.aethernet.model.Message.SYNC_FAILED
        },
        deliveryStatus = when (deliveryStatus) {
            ApplicationDeliveryStatus.PENDING -> com.aethernet.model.Message.DELIVERY_PENDING
            ApplicationDeliveryStatus.SENT -> com.aethernet.model.Message.DELIVERY_SENT
            ApplicationDeliveryStatus.DELIVERED -> com.aethernet.model.Message.DELIVERY_DELIVERED
            ApplicationDeliveryStatus.FAILED -> com.aethernet.model.Message.DELIVERY_FAILED
            ApplicationDeliveryStatus.EXPIRED -> com.aethernet.model.Message.DELIVERY_FAILED
        },
        readStatus = readStatus,
        replyToMessageId = null,
        sequenceNumber = sequenceNumber
    )
}