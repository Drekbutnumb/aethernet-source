package com.aethernet.security

import com.aethernet.network.security.KeyManager
import com.aethernet.network.security.SecureChannel
import com.aethernet.network.security.TrustManager
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecureChannelFactory @Inject constructor(
    private val keyManager: KeyManager,
    private val trustManager: TrustManager
) {
    // SecureChannel is injected by Dagger, not manually created
    // This factory is kept for compatibility but not actually used
    fun createSecureChannel(): String {
        return "use-injected-secure-channel"
    }
}