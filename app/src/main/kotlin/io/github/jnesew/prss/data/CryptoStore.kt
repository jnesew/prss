package io.github.jnesew.prss.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class CryptoStore {
    fun encrypt(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val buffer = ByteBuffer.allocate(1 + iv.size + encrypted.size)
            buffer.put(iv.size.toByte()).put(iv).put(encrypted)
            return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
        } catch (exception: GeneralSecurityException) {
            throw IllegalStateException("Unable to encrypt feed credentials", exception)
        }
    }

    fun decrypt(encoded: String?): String {
        if (encoded.isNullOrEmpty()) return ""
        try {
            val buffer = ByteBuffer.wrap(Base64.decode(encoded, Base64.NO_WRAP))
            val ivLength = buffer.get().toInt() and 0xff
            if (ivLength < IV_BYTES || ivLength > 32 || buffer.remaining() <= ivLength) {
                throw GeneralSecurityException("Invalid encrypted value")
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        } catch (exception: GeneralSecurityException) {
            throw IllegalStateException("Unable to decrypt feed credentials", exception)
        } catch (exception: IllegalArgumentException) {
            throw IllegalStateException("Unable to decrypt feed credentials", exception)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE)
        try {
            keyStore.load(null)
        } catch (exception: java.io.IOException) {
            throw GeneralSecurityException(exception)
        }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let {
            return it
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "prss_feed_secrets_v1"
        private const val IV_BYTES = 12
    }
}
