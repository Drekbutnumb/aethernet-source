package com.aethernet.di

import com.aethernet.data.remote.api.*
import com.aethernet.data.sync.CloudSyncManager
import com.aethernet.data.db.dao.*
import com.aethernet.data.preferences.SecurePreferences
import com.aethernet.data.remote.AuthInterceptor
import com.aethernet.data.remote.websocket.ChatWebSocketClient
import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

/**
 * CloudModule - Hilt DI module for cloud sync APIs
 * 
 * Provides all cloud-related dependencies including:
 * - SecurePreferences for token storage
 * - AuthInterceptor for JWT authentication
 * - All API interfaces (Sync, Chat, Friend, User, Device, File)
 * - ChatWebSocketClient for real-time messaging
 * - CloudSyncManager for data synchronization
 */
@Module
@InstallIn(SingletonComponent::class)
object CloudModule {

    // ═══════════════════════════════════════════════════════════════════════════════
    // BASE URL - Change this to your server
    // ═══════════════════════════════════════════════════════════════════════════════
    
    private const val BASE_URL = "http://10.0.2.2:8081/"  // Android emulator localhost
    // private const val BASE_URL = "http://192.168.1.100:8081/"  // Your actual server IP
    // private const val BASE_URL = "https://api.aethernet.app/"  // Production
    
    private const val WS_BASE_URL = "ws://10.0.2.2:8081/ws/chat"  // WebSocket URL
    // private const val WS_BASE_URL = "wss://api.aethernet.app/ws/chat"  // Production WS
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // SECURE PREFERENCES
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    fun provideSecurePreferences(@ApplicationContext context: Context): SecurePreferences {
        return SecurePreferences(context)
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // GSON
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    fun provideGson(): Gson {
        return GsonBuilder()
            .setDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .create()
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // AUTH INTERCEPTOR
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    fun provideAuthInterceptor(securePreferences: SecurePreferences): AuthInterceptor {
        return AuthInterceptor(securePreferences)
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // OKHTTP CLIENT FOR CLOUD APIs (with auth)
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    @Named("cloudOkHttp")
    fun provideCloudOkHttpClient(authInterceptor: AuthInterceptor): OkHttpClient {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        
        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // RETROFIT INSTANCE
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    @Named("cloudRetrofit")
    fun provideCloudRetrofit(
        @Named("cloudOkHttp") okHttpClient: OkHttpClient,
        gson: Gson
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // API INTERFACES
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    fun provideSyncApi(@Named("cloudRetrofit") retrofit: Retrofit): SyncApi {
        return retrofit.create(SyncApi::class.java)
    }
    
    @Provides
    @Singleton
    fun provideFriendApi(@Named("cloudRetrofit") retrofit: Retrofit): FriendApi {
        return retrofit.create(FriendApi::class.java)
    }
    
    @Provides
    @Singleton
    fun provideChatApi(@Named("cloudRetrofit") retrofit: Retrofit): ChatApi {
        return retrofit.create(ChatApi::class.java)
    }
    
    @Provides
    @Singleton
    fun provideDeviceApi(@Named("cloudRetrofit") retrofit: Retrofit): DeviceApi {
        return retrofit.create(DeviceApi::class.java)
    }
    
    @Provides
    @Singleton
    fun provideFileApi(@Named("cloudRetrofit") retrofit: Retrofit): FileApi {
        return retrofit.create(FileApi::class.java)
    }
    
    @Provides
    @Singleton
    fun provideUserApi(@Named("cloudRetrofit") retrofit: Retrofit): UserApi {
        return retrofit.create(UserApi::class.java)
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // WEBSOCKET CLIENT
    // ═══════════════════════════════════════════════════════════════════════════════

    @Provides
    @Singleton
    fun provideChatWebSocketClient(
        securePreferences: SecurePreferences,
        gson: Gson
    ): ChatWebSocketClient {
        return ChatWebSocketClient(
            securePreferences = securePreferences,
            gson = gson
        )
    }
    
    // ═══════════════════════════════════════════════════════════════════════════════
    // CLOUD SYNC MANAGER
    // ═══════════════════════════════════════════════════════════════════════════════
    
    @Provides
    @Singleton
    fun provideCloudSyncManager(
        @ApplicationContext context: Context,
        syncApi: SyncApi,
        syncMetadataDao: SyncMetadataDao,
        messageDao: MessageDao,
        peerDao: PeerDao,
        friendDao: FriendDao,
        routeDao: RouteDao,
        chunkDao: ChunkDao,
        securePreferences: SecurePreferences
    ): CloudSyncManager {
        return CloudSyncManager(
            context = context,
            syncApi = syncApi,
            syncMetadataDao = syncMetadataDao,
            messageDao = messageDao,
            peerDao = peerDao,
            friendDao = friendDao,
            securePreferences = securePreferences
        )
    }
}
