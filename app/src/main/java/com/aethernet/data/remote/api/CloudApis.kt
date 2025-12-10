package com.aethernet.data.remote.api

import com.aethernet.data.remote.dto.*
import retrofit2.Response
import retrofit2.http.*

// ═══════════════════════════════════════════════════════════════════════════════
// SYNC API
// ═══════════════════════════════════════════════════════════════════════════════

interface SyncApi {
    
    @POST("api/sync/push")
    suspend fun push(@Body request: SyncPushRequest): Response<SyncPushResponse>
    
    @GET("api/sync/pull")
    suspend fun pull(
        @Query("since") since: Long,
        @Query("limit") limit: Int = 100
    ): Response<SyncPullResponse>
    
    @GET("api/sync/delta")
    suspend fun delta(
        @Query("type") type: String,
        @Query("since") since: Long
    ): Response<SyncDeltaResponse>
    
    @POST("api/sync/resolve-conflict")
    suspend fun resolveConflict(@Body request: ConflictResolutionRequest): Response<ConflictResolutionResponse>
    
    @GET("api/sync/status")
    suspend fun status(@Query("deviceId") deviceId: String): Response<SyncStatusResponse>
}

// ═══════════════════════════════════════════════════════════════════════════════
// FRIEND API
// ═══════════════════════════════════════════════════════════════════════════════

interface FriendApi {
    
    @GET("api/friends")
    suspend fun getFriends(): Response<List<FriendDto>>
    
    @GET("api/friends/requests")
    suspend fun getPendingRequests(): Response<PendingRequestsResponse>
    
    @POST("api/friends/requests")
    suspend fun sendFriendRequest(@Body request: SendFriendRequestDto): Response<FriendRequestDto>
    
    @POST("api/friends/requests/{requestId}/accept")
    suspend fun acceptFriendRequest(@Path("requestId") requestId: String): Response<FriendDto>
    
    @POST("api/friends/requests/{requestId}/decline")
    suspend fun declineFriendRequest(@Path("requestId") requestId: String): Response<Unit>
    
    @DELETE("api/friends/requests/{requestId}")
    suspend fun cancelFriendRequest(@Path("requestId") requestId: String): Response<Unit>
    
    @POST("api/friends/{userId}/block")
    suspend fun blockUser(@Path("userId") userId: String): Response<Unit>
    
    @POST("api/friends/{userId}/unblock")
    suspend fun unblockUser(@Path("userId") userId: String): Response<Unit>
    
    @DELETE("api/friends/{userId}")
    suspend fun removeFriend(@Path("userId") userId: String): Response<Unit>
    
    @GET("api/friends/check/{userId}")
    suspend fun checkFriendship(@Path("userId") userId: String): Response<FriendshipCheckResponse>
}

// ═══════════════════════════════════════════════════════════════════════════════
// CHAT API
// ═══════════════════════════════════════════════════════════════════════════════

interface ChatApi {
    
    @GET("api/chat/conversations")
    suspend fun getConversations(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20
    ): Response<ConversationsResponse>
    
    @POST("api/chat/conversations")
    suspend fun createConversation(@Body request: CreateConversationRequest): Response<ConversationDto>
    
    @GET("api/chat/conversations/{conversationId}")
    suspend fun getConversation(@Path("conversationId") conversationId: String): Response<ConversationDto>
    
    @PUT("api/chat/conversations/{conversationId}")
    suspend fun updateConversation(
        @Path("conversationId") conversationId: String,
        @Body request: UpdateConversationRequest
    ): Response<ConversationDto>
    
    @PUT("api/chat/conversations/{conversationId}/settings")
    suspend fun updateConversationSettings(
        @Path("conversationId") conversationId: String,
        @Body request: ConversationSettingsRequest
    ): Response<ConversationSettingsResponse>
    
    @POST("api/chat/conversations/{conversationId}/leave")
    suspend fun leaveConversation(@Path("conversationId") conversationId: String): Response<Unit>
    
    @POST("api/chat/conversations/{conversationId}/participants")
    suspend fun addParticipants(
        @Path("conversationId") conversationId: String,
        @Body request: AddParticipantsRequest
    ): Response<ConversationDto>
    
    @DELETE("api/chat/conversations/{conversationId}/participants/{participantId}")
    suspend fun removeParticipant(
        @Path("conversationId") conversationId: String,
        @Path("participantId") participantId: String
    ): Response<ConversationDto>
    
    @GET("api/chat/conversations/{conversationId}/messages")
    suspend fun getMessages(
        @Path("conversationId") conversationId: String,
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 50
    ): Response<MessagesResponse>
    
    @GET("api/chat/conversations/{conversationId}/messages/since")
    suspend fun getMessagesSince(
        @Path("conversationId") conversationId: String,
        @Query("since") since: Long
    ): Response<List<MessageDto>>
    
    @POST("api/chat/conversations/{conversationId}/messages")
    suspend fun sendMessage(
        @Path("conversationId") conversationId: String,
        @Body request: SendMessageRequest
    ): Response<MessageDto>
    
    @PUT("api/chat/messages/{messageId}")
    suspend fun editMessage(
        @Path("messageId") messageId: String,
        @Body request: EditMessageRequest
    ): Response<EditMessageResponse>
    
    @DELETE("api/chat/messages/{messageId}")
    suspend fun deleteMessage(@Path("messageId") messageId: String): Response<DeleteMessageResponse>
    
    @POST("api/chat/messages/{messageId}/ack")
    suspend fun acknowledgeMessage(
        @Path("messageId") messageId: String,
        @Body request: AckMessageRequest
    ): Response<Unit>
    
    @POST("api/chat/conversations/{conversationId}/messages/batch-ack")
    suspend fun batchAcknowledge(
        @Path("conversationId") conversationId: String,
        @Body request: BatchAckRequest
    ): Response<Unit>
    
    @POST("api/chat/conversations/{conversationId}/typing")
    suspend fun sendTypingIndicator(
        @Path("conversationId") conversationId: String,
        @Body request: TypingIndicatorRequest
    ): Response<Unit>
    
    @POST("api/chat/conversations/{conversationId}/read")
    suspend fun markAsRead(
        @Path("conversationId") conversationId: String,
        @Body request: MarkReadRequest? = null
    ): Response<MarkReadResponse>
    
    @GET("api/chat/messages/{messageId}/receipts")
    suspend fun getReadReceipts(@Path("messageId") messageId: String): Response<MessageReadReceiptsResponse>
    
    @GET("api/chat/unread")
    suspend fun getUnreadCounts(): Response<UnreadCountsResponse>
    
    @POST("api/chat/search")
    suspend fun searchMessages(@Body request: SearchMessagesRequest): Response<SearchMessagesResponse>
}

// ═══════════════════════════════════════════════════════════════════════════════
// DEVICE API
// ═══════════════════════════════════════════════════════════════════════════════

interface DeviceApi {
    
    @POST("api/devices/register")
    suspend fun registerDevice(@Body request: RegisterDeviceRequest): Response<DeviceDto>
    
    @GET("api/devices")
    suspend fun getDevices(): Response<List<DeviceDto>>
    
    @POST("api/devices/heartbeat")
    suspend fun heartbeat(@Body request: HeartbeatRequest): Response<HeartbeatResponse>
    
    @DELETE("api/devices/{deviceId}")
    suspend fun deactivateDevice(@Path("deviceId") deviceId: String): Response<Unit>
}

// ═══════════════════════════════════════════════════════════════════════════════
// FILE API
// ═══════════════════════════════════════════════════════════════════════════════

interface FileApi {
    
    @POST("api/files/init-upload")
    suspend fun initUpload(@Body request: InitUploadRequest): Response<InitUploadResponse>
    
    @Multipart
    @POST("api/files/{uploadId}/upload")
    suspend fun uploadFile(
        @Path("uploadId") uploadId: String,
        @Part file: okhttp3.MultipartBody.Part
    ): Response<UploadResponse>
    
    @POST("api/files/{uploadId}/finalize")
    suspend fun finalizeUpload(
        @Path("uploadId") uploadId: String,
        @Body request: FinalizeUploadRequest
    ): Response<FileInfoDto>
    
    @GET("api/files/{fileKey}/info")
    suspend fun getFileInfo(@Path("fileKey") fileKey: String): Response<FileInfoDto>
    
    @DELETE("api/files/{fileKey}")
    suspend fun deleteFile(@Path("fileKey") fileKey: String): Response<Unit>
    
    @GET("api/files")
    suspend fun listFiles(
        @Query("page") page: Int = 0,
        @Query("size") size: Int = 20
    ): Response<FilesListResponse>
}

// ═══════════════════════════════════════════════════════════════════════════════
// USER API
// ═══════════════════════════════════════════════════════════════════════════════

interface UserApi {
    
    @GET("api/users/me")
    suspend fun getProfile(): Response<ProfileResponse>
    
    @PUT("api/users/profile")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Response<ProfileResponse>
    
    @POST("api/users/avatar")
    suspend fun uploadAvatar(@Body request: UploadAvatarRequest): Response<AvatarResponse>
    
    @Multipart
    @POST("api/users/avatar/multipart")
    suspend fun uploadAvatarMultipart(@Part avatar: okhttp3.MultipartBody.Part): Response<AvatarResponse>
    
    @PUT("api/users/password")
    suspend fun changePassword(@Body request: ChangePasswordRequest): Response<Unit>
    
    @DELETE("api/users/me")
    suspend fun deleteAccount(): Response<Unit>
    
    @GET("api/users/preferences")
    suspend fun getPreferences(): Response<PreferencesResponse>
    
    @PUT("api/users/preferences")
    suspend fun updatePreferences(@Body request: UpdatePreferencesRequest): Response<PreferencesResponse>
    
    @GET("api/users/search")
    suspend fun searchUsers(
        @Query("query") query: String,
        @Query("limit") limit: Int = 20
    ): Response<UserSearchResponse>
    
    @GET("api/users/{userId}")
    suspend fun getUserById(@Path("userId") userId: String): Response<ProfileResponse>
}
