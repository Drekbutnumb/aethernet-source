package com.aethernet.data.remote.dto

import com.google.gson.annotations.SerializedName

// ═══════════════════════════════════════════════════════════════════════════════
// SYNC DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class SyncPushRequest(
    val deviceId: String,
    val entities: List<SyncEntityDto>,
    val lastKnownServerVersion: Long
)

data class SyncEntityDto(
    val entityType: String,
    val entityId: String,
    val version: Long,
    val dataHash: String?,
    val lastModifiedBy: String? = null,
    val conflictStrategy: String? = null,
    val isDeleted: Boolean = false,
    val clientTimestamp: Long? = null,
    val payload: Map<String, Any?>? = null
)

data class SyncPushResponse(
    val accepted: List<SyncEntityResultDto>,
    val conflicts: List<SyncEntityConflictDto>,
    val newServerVersion: Long
)

data class SyncEntityResultDto(
    val entityType: String,
    val entityId: String,
    val accepted: Boolean,
    val serverVersion: Long,
    val error: String? = null
)

data class SyncEntityConflictDto(
    val entityType: String,
    val entityId: String,
    val clientVersion: Long,
    val serverVersion: Long,
    val serverDataHash: String?,
    val conflictStrategy: String,
    val serverPayload: Map<String, Any?>? = null
)

data class SyncPullResponse(
    val entities: List<SyncEntityDto>,
    val newServerVersion: Long,
    val hasMore: Boolean,
    val totalCount: Int
)

data class SyncDeltaResponse(
    val entityType: String,
    val entities: List<SyncEntityDto>,
    val fromVersion: Long,
    val toVersion: Long,
    val hasMore: Boolean
)

data class ConflictResolutionRequest(
    val entityType: String,
    val entityId: String,
    val resolution: String,
    val mergedPayload: Map<String, Any?>? = null
)

data class ConflictResolutionResponse(
    val entityType: String,
    val entityId: String,
    val resolved: Boolean,
    val newServerVersion: Long,
    val error: String? = null
)

data class SyncStatusResponse(
    val currentServerVersion: Long,
    val lastSyncVersion: Long,
    val pendingConflicts: Int,
    val lastSyncAt: Long?
)

// ═══════════════════════════════════════════════════════════════════════════════
// FRIEND DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class FriendDto(
    val friendshipId: String,
    val oduserId: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?,
    val status: String,
    val isOnline: Boolean,
    val lastSeen: Long?,
    val friendsSince: Long
)

data class FriendRequestDto(
    val requestId: String,
    val fromUser: UserSummaryDto,
    val toUser: UserSummaryDto,
    val status: String,
    val message: String?,
    val createdAt: Long,
    val expiresAt: Long?
)

data class UserSummaryDto(
    val userId: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?
)

data class PendingRequestsResponse(
    val incoming: List<FriendRequestDto>,
    val outgoing: List<FriendRequestDto>
)

data class SendFriendRequestDto(
    val toUserId: String,
    val message: String? = null
)

data class FriendshipCheckResponse(
    val areFriends: Boolean,
    val friendshipId: String?,
    val status: String?
)

// ═══════════════════════════════════════════════════════════════════════════════
// CHAT DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class ConversationDto(
    val conversationId: String,
    val type: String,
    val title: String?,
    val description: String?,
    val avatarUrl: String?,
    val participants: List<ParticipantDto>,
    val lastMessage: MessageDto?,
    val unreadCount: Int,
    val isArchived: Boolean,
    val isPinned: Boolean,
    val createdAt: Long,
    val lastMessageAt: Long?
)

data class ParticipantDto(
    val userId: String,
    val username: String,
    val displayName: String?,
    val role: String,
    val isOnline: Boolean,
    val joinedAt: Long
)

data class MessageDto(
    val messageId: String,
    val clientMessageId: String?,
    val conversationId: String,
    val senderId: String,
    val senderUsername: String,
    val senderNodeId: String?,
    val messageType: String,
    val content: String?,
    val encryptedContent: String?,
    val preview: String?,
    val replyToMessageId: String?,
    val fileInfo: Map<String, Any?>?,
    val metadata: Map<String, Any?>?,
    val isEncrypted: Boolean,
    val isEdited: Boolean,
    val isDeleted: Boolean,
    val priority: Int,
    val deliveryStatus: String,
    val serverVersion: Long,
    val clientTimestamp: Long?,
    val createdAt: Long,
    val editedAt: Long?,
    val attachments: List<AttachmentDto>?
)

data class AttachmentDto(
    val attachmentId: String,
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val downloadUrl: String,
    val thumbnailUrl: String?,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?
)

data class ConversationsResponse(
    val conversations: List<ConversationDto>,
    val totalCount: Int,
    val page: Int,
    val totalPages: Int
)

data class MessagesResponse(
    val messages: List<MessageDto>,
    val totalCount: Int,
    val page: Int,
    val totalPages: Int
)

data class CreateConversationRequest(
    val type: String,
    val title: String?,
    val participantIds: List<String>
)

data class UpdateConversationRequest(
    val title: String? = null,
    val description: String? = null,
    val avatarUrl: String? = null
)

data class ConversationSettingsRequest(
    val isMuted: Boolean? = null,
    val isArchived: Boolean? = null,
    val isPinned: Boolean? = null
)

data class ConversationSettingsResponse(
    val conversationId: String,
    val isMuted: Boolean,
    val isArchived: Boolean,
    val isPinned: Boolean,
    val updatedAt: Long
)

data class AddParticipantsRequest(
    val userIds: List<String>
)

data class SendMessageRequest(
    val clientMessageId: String,
    val messageType: String = "TEXT",
    val content: String? = null,
    val encryptedContent: String? = null,
    val preview: String? = null,
    val replyToMessageId: String? = null,
    val attachmentIds: List<String>? = null,
    val fileKey: String? = null,
    val isEncrypted: Boolean = false,
    val priority: Int = 0,
    val clientTimestamp: Long? = null,
    val senderNodeId: String? = null,
    val metadata: Map<String, Any?>? = null
)

data class EditMessageRequest(
    val content: String?,
    val encryptedContent: String?
)

data class EditMessageResponse(
    val messageId: String,
    val content: String?,
    val encryptedContent: String?,
    val isEdited: Boolean,
    val editedAt: Long,
    val serverVersion: Long
)

data class DeleteMessageResponse(
    val messageId: String,
    val isDeleted: Boolean,
    val deletedAt: Long
)

data class AckMessageRequest(
    val status: String  // DELIVERED or READ
)

data class BatchAckRequest(
    val messageIds: List<String>,
    val status: String
)

data class TypingIndicatorRequest(
    val isTyping: Boolean
)

data class MarkReadRequest(
    val messageId: String? = null,
    val timestamp: Long? = null
)

data class MarkReadResponse(
    val conversationId: String,
    val messagesMarked: Int,
    val lastReadMessageId: String?,
    val lastReadAt: Long
)

data class MessageReadReceiptsResponse(
    val messageId: String,
    val readBy: List<ReadReceiptDto>,
    val deliveredTo: List<String>,
    val totalRecipients: Int
)

data class ReadReceiptDto(
    val messageId: String,
    val userId: String,
    val readAt: Long
)

data class UnreadCountsResponse(
    val total: Int,
    val byConversation: Map<String, Int>
)

data class SearchMessagesRequest(
    val query: String,
    val conversationId: String? = null,
    val fromUserId: String? = null,
    val startDate: Long? = null,
    val endDate: Long? = null,
    val messageType: String? = null,
    val limit: Int = 50
)

data class SearchMessagesResponse(
    val messages: List<MessageDto>,
    val totalCount: Int,
    val hasMore: Boolean
)

// ═══════════════════════════════════════════════════════════════════════════════
// DEVICE DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class RegisterDeviceRequest(
    val nodeId: String,
    val deviceName: String,
    val deviceType: String,
    val pushToken: String? = null,
    val publicKey: String? = null,
    val capabilities: Map<String, Any?>? = null,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val apiLevel: Int? = null
)

data class DeviceDto(
    val deviceId: String,
    val nodeId: String,
    val deviceName: String,
    val deviceType: String,
    val isActive: Boolean,
    val lastSeenAt: Long?,
    val lastSyncVersion: Long,
    val createdAt: Long
)

data class HeartbeatRequest(
    val deviceId: String? = null,
    val nodeId: String? = null
)

data class HeartbeatResponse(
    val serverTime: Long,
    val pendingSyncCount: Int
)

// ═══════════════════════════════════════════════════════════════════════════════
// FILE DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class InitUploadRequest(
    val fileName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val messageId: String? = null,
    val isEncrypted: Boolean = false
)

data class InitUploadResponse(
    val uploadId: String,
    val uploadUrl: String,
    val expiresAt: Long
)

data class UploadResponse(
    val status: String,
    val attachmentId: String,
    val thumbnailKey: String?
)

data class FinalizeUploadRequest(
    val messageId: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val checksum: String? = null
)

data class FileInfoDto(
    val attachmentId: String,
    val fileName: String,
    val originalName: String?,
    val fileKey: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val checksum: String?,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
    val thumbnailUrl: String?,
    val downloadUrl: String,
    val isEncrypted: Boolean,
    val uploadedAt: Long
)

data class FilesListResponse(
    val files: List<FileInfoDto>,
    val totalCount: Int,
    val page: Int,
    val totalPages: Int
)

// ═══════════════════════════════════════════════════════════════════════════════
// USER DTOs
// ═══════════════════════════════════════════════════════════════════════════════

data class ProfileResponse(
    val userId: String,
    val username: String,
    val email: String,
    val fullName: String,
    val displayName: String?,
    val bio: String?,
    val avatarUrl: String?,
    val isEmailVerified: Boolean,
    val nodeId: String?,
    val publicKey: String?,
    val createdAt: Long,
    val lastActiveAt: Long?
)

data class UpdateProfileRequest(
    val displayName: String? = null,
    val bio: String? = null,
    val avatarUrl: String? = null,
    val publicKey: String? = null,
    val nodeId: String? = null
)

data class AvatarResponse(
    val avatarUrl: String
)

data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String
)

data class PreferencesResponse(
    val preferences: Map<String, Any?>
)

data class UpdatePreferencesRequest(
    val preferences: Map<String, Any?>
)

// Alias for consistency
typealias UserProfileResponse = ProfileResponse

data class UserSearchResponse(
    val users: List<UserSearchResult>,
    val totalCount: Int
)

data class UserSearchResult(
    val userId: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?,
    val nodeId: String?
)

data class UploadAvatarRequest(
    val imageData: String,  // Base64 encoded
    val mimeType: String
)
