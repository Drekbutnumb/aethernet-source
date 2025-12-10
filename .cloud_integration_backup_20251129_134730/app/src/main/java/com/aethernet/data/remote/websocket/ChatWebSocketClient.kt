package com.aethernet.data.remote.websocket

import android.util.Log
import com.aethernet.data.preferences.SecurePreferences
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import okhttp3.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ChatWebSocketClient - Real-time messaging via WebSocket
 * 
 * Connects to: ws://server/ws/chat?token=JWT
 * 
 * Message types received:
 * - message: New message notification
 * - typing: Typing indicator
 * - presence: User online/offline
 * - ack: Message delivery/read acknowledgment
 */
@Singleton
class ChatWebSocketClient @Inject constructor(
    private val securePreferences: SecurePreferences,
    private val gson: Gson
) {
    companion object {
        private const val TAG = "ChatWebSocket"
        private const val PREF_ACCESS_TOKEN = "access_token"
        
        // Change this to your server
        private const val WS_BASE_URL = "ws://10.0.2.2:8081/ws/chat"
        // private const val WS_BASE_URL = "ws://192.168.1.100:8081/ws/chat"
        // private const val WS_BASE_URL = "wss://api.aethernet.app/ws/chat"
        
        private const val RECONNECT_DELAY_MS = 3000L
        private const val MAX_RECONNECT_ATTEMPTS = 5
    }
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    private var webSocket: WebSocket? = null
    private var reconnectAttempts = 0
    private var isConnecting = false
    
    private val okHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    
    // Connection state
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    
    // Incoming messages
    private val _messages = MutableSharedFlow<WsMessage>(replay = 0, extraBufferCapacity = 100)
    val messages: SharedFlow<WsMessage> = _messages.asSharedFlow()
    
    // Specific message type flows
    private val _newMessages = MutableSharedFlow<NewMessagePayload>(replay = 0, extraBufferCapacity = 50)
    val newMessages: SharedFlow<NewMessagePayload> = _newMessages.asSharedFlow()
    
    private val _typingIndicators = MutableSharedFlow<TypingPayload>(replay = 0, extraBufferCapacity = 20)
    val typingIndicators: SharedFlow<TypingPayload> = _typingIndicators.asSharedFlow()
    
    private val _presenceUpdates = MutableSharedFlow<PresencePayload>(replay = 0, extraBufferCapacity = 20)
    val presenceUpdates: SharedFlow<PresencePayload> = _presenceUpdates.asSharedFlow()
    
    private val _ackUpdates = MutableSharedFlow<AckPayload>(replay = 0, extraBufferCapacity = 50)
    val ackUpdates: SharedFlow<AckPayload> = _ackUpdates.asSharedFlow()
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ═══════════════════════════════════════════════════════════════════════════════
    
    fun connect() {
        if (isConnecting || _connectionState.value == ConnectionState.CONNECTED) {
            Log.d(TAG, "Already connected or connecting")
            return
        }
        
        val token = securePreferences.getString(PREF_ACCESS_TOKEN, null)
        if (token.isNullOrEmpty()) {
            Log.e(TAG, "No auth token available")
            _connectionState.value = ConnectionState.ERROR
            return
        }
        
        isConnecting = true
        _connectionState.value = ConnectionState.CONNECTING
        
        val url = "$WS_BASE_URL?token=$token"
        val request = Request.Builder().url(url).build()
        
        webSocket = okHttpClient.newWebSocket(request, createWebSocketListener())
    }
    
    fun disconnect() {
        reconnectAttempts = MAX_RECONNECT_ATTEMPTS // Prevent auto-reconnect
        webSocket?.close(1000, "User disconnected")
        webSocket = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
    
    fun sendTypingIndicator(conversationId: String, isTyping: Boolean) {
        sendMessage(WsMessage(
            type = "typing",
            payload = mapOf(
                "conversationId" to conversationId,
                "isTyping" to isTyping
            )
        ))
    }
    
    fun sendAck(messageId: String, status: String) {
        sendMessage(WsMessage(
            type = "ack",
            payload = mapOf(
                "messageId" to messageId,
                "status" to status
            )
        ))
    }
    
    fun sendPing() {
        sendMessage(WsMessage(type = "ping", payload = null))
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // PRIVATE
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private fun sendMessage(message: WsMessage) {
        if (_connectionState.value != ConnectionState.CONNECTED) {
            Log.w(TAG, "Not connected, cannot send message")
            return
        }
        
        try {
            val json = gson.toJson(message)
            webSocket?.send(json)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send message", e)
        }
    }
    
    private fun createWebSocketListener(): WebSocketListener {
        return object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket connected")
                isConnecting = false
                reconnectAttempts = 0
                _connectionState.value = ConnectionState.CONNECTED
            }
            
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val message = gson.fromJson(text, WsMessage::class.java)
                    handleMessage(message)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse message: $text", e)
                }
            }
            
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing: $code - $reason")
                webSocket.close(1000, null)
            }
            
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "WebSocket closed: $code - $reason")
                isConnecting = false
                _connectionState.value = ConnectionState.DISCONNECTED
                
                // Auto-reconnect if not intentional disconnect
                if (code != 1000 && reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
                    scheduleReconnect()
                }
            }
            
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure", t)
                isConnecting = false
                _connectionState.value = ConnectionState.ERROR
                
                // Auto-reconnect
                if (reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
                    scheduleReconnect()
                }
            }
        }
    }
    
    private fun handleMessage(message: WsMessage) {
        scope.launch {
            _messages.emit(message)
            
            when (message.type) {
                "message", "message_edited", "message_deleted" -> {
                    @Suppress("UNCHECKED_CAST")
                    val payload = message.payload as? Map<String, Any?> ?: return@launch
                    _newMessages.emit(NewMessagePayload(
                        type = message.type,
                        messageId = payload["messageId"] as? String,
                        conversationId = payload["conversationId"] as? String,
                        senderId = payload["senderId"] as? String,
                        content = payload["content"] as? String,
                        timestamp = (payload["timestamp"] as? Number)?.toLong() ?: message.timestamp
                    ))
                }
                
                "typing" -> {
                    @Suppress("UNCHECKED_CAST")
                    val payload = message.payload as? Map<String, Any?> ?: return@launch
                    _typingIndicators.emit(TypingPayload(
                        conversationId = payload["conversationId"] as? String ?: "",
                        userId = payload["userId"] as? String ?: "",
                        isTyping = payload["isTyping"] as? Boolean ?: false
                    ))
                }
                
                "presence" -> {
                    @Suppress("UNCHECKED_CAST")
                    val payload = message.payload as? Map<String, Any?> ?: return@launch
                    _presenceUpdates.emit(PresencePayload(
                        userId = payload["userId"] as? String ?: "",
                        status = payload["status"] as? String ?: "offline",
                        timestamp = (payload["timestamp"] as? Number)?.toLong() ?: message.timestamp
                    ))
                }
                
                "ack" -> {
                    @Suppress("UNCHECKED_CAST")
                    val payload = message.payload as? Map<String, Any?> ?: return@launch
                    _ackUpdates.emit(AckPayload(
                        messageId = payload["messageId"] as? String ?: "",
                        status = payload["status"] as? String ?: "",
                        readBy = payload["readBy"] as? String,
                        readAt = (payload["readAt"] as? Number)?.toLong()
                    ))
                }
                
                "pong" -> {
                    Log.d(TAG, "Pong received")
                }
                
                "connected" -> {
                    Log.i(TAG, "Server confirmed connection")
                }
                
                "error" -> {
                    @Suppress("UNCHECKED_CAST")
                    val payload = message.payload as? Map<String, Any?>
                    Log.e(TAG, "Server error: ${payload?.get("message")}")
                }
            }
        }
    }
    
    private fun scheduleReconnect() {
        reconnectAttempts++
        val delay = RECONNECT_DELAY_MS * reconnectAttempts
        Log.d(TAG, "Scheduling reconnect in ${delay}ms (attempt $reconnectAttempts)")
        
        scope.launch {
            kotlinx.coroutines.delay(delay)
            connect()
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════════════════════════════════════

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class WsMessage(
    val type: String,
    val payload: Any?,
    val timestamp: Long = System.currentTimeMillis()
)

data class NewMessagePayload(
    val type: String,
    val messageId: String?,
    val conversationId: String?,
    val senderId: String?,
    val content: String?,
    val timestamp: Long
)

data class TypingPayload(
    val conversationId: String,
    val userId: String,
    val isTyping: Boolean
)

data class PresencePayload(
    val userId: String,
    val status: String,
    val timestamp: Long
)

data class AckPayload(
    val messageId: String,
    val status: String,
    val readBy: String?,
    val readAt: Long?
)
