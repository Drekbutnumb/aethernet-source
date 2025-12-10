package com.aethernet.data.remote

import com.aethernet.data.preferences.SecurePreferences
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AuthInterceptor - Adds JWT token to all API requests
 * 
 * Add this to your OkHttpClient builder:
 * 
 * OkHttpClient.Builder()
 *     .addInterceptor(authInterceptor)
 *     .build()
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val securePreferences: SecurePreferences
) : Interceptor {
    
    companion object {
        private const val PREF_ACCESS_TOKEN = "access_token"
        private const val HEADER_AUTHORIZATION = "Authorization"
        private const val TOKEN_PREFIX = "Bearer "
    }
    
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        
        // Skip auth for login/register endpoints
        val path = originalRequest.url.encodedPath
        if (path.contains("/auth/login") || 
            path.contains("/auth/register") ||
            path.contains("/auth/refresh")) {
            return chain.proceed(originalRequest)
        }
        
        // Get token from secure storage
        val token = securePreferences.getString(PREF_ACCESS_TOKEN, null)
        
        // If no token, proceed without auth header
        if (token.isNullOrEmpty()) {
            return chain.proceed(originalRequest)
        }
        
        // Add Authorization header
        val authenticatedRequest = originalRequest.newBuilder()
            .header(HEADER_AUTHORIZATION, "$TOKEN_PREFIX$token")
            .build()
        
        return chain.proceed(authenticatedRequest)
    }
}

/**
 * Token refresh interceptor (optional - handles 401 and refreshes token)
 */
@Singleton
class TokenRefreshInterceptor @Inject constructor(
    private val securePreferences: SecurePreferences
) : Interceptor {
    
    companion object {
        private const val PREF_ACCESS_TOKEN = "access_token"
        private const val PREF_REFRESH_TOKEN = "refresh_token"
    }
    
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        
        // If 401 Unauthorized, try to refresh token
        if (response.code == 401) {
            synchronized(this) {
                // TODO: Implement token refresh logic
                // 1. Call refresh endpoint with refresh token
                // 2. Save new access token
                // 3. Retry original request
                
                // For now, just clear tokens (force re-login)
                // securePreferences.remove(PREF_ACCESS_TOKEN)
                // securePreferences.remove(PREF_REFRESH_TOKEN)
            }
        }
        
        return response
    }
}
