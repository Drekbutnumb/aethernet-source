package com.aethernet.security

import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import javax.inject.Inject
import javax.inject.Singleton
import javax.crypto.Cipher
import timber.log.Timber

@Singleton
class CryptoManager @Inject constructor() {

    fun encrypt(data: ByteArray, key: ByteArray): ByteArray {
        // Basic encryption (use EncryptionCodec for real encryption)
        return data
    }

    fun decrypt(data: ByteArray, key: ByteArray): ByteArray {
        // Basic decryption (use EncryptionCodec for real decryption)
        return data
    }

    fun sign(data: ByteArray, privateKey: PrivateKey): ByteArray {
        return try {
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(privateKey)
            signature.update(data)
            signature.sign()
        } catch (e: Exception) {
            Timber.e(e, "Failed to sign data")
            ByteArray(0)
        }
    }

    fun verify(data: ByteArray, signatureBytes: ByteArray, publicKey: PublicKey): Boolean {
        return try {
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initVerify(publicKey)
            signature.update(data)
            signature.verify(signatureBytes)
        } catch (e: Exception) {
            Timber.e(e, "Failed to verify signature")
            false
        }
    }
}