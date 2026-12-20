package com.jarvisai.assistant.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Multi-tenant Android Keystore AES-256-GCM vault.
 * Stores each provider's API key and ElevenLabs credentials in completely isolated,
 * independently encrypted slots so switching providers never overwrites saved secrets.
 */
class SecretStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun writeSecret(slotId: String, secret: String) {
        val sanitized = secret.trim()
        if (sanitized.isEmpty()) {
            deleteSecret(slotId)
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(sanitized.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(ivKey(slotId), Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(dataKey(slotId), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun readSecret(slotId: String): String? {
        val ivEncoded = prefs.getString(ivKey(slotId), null) ?: return null
        val dataEncoded = prefs.getString(dataKey(slotId), null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
            val data = Base64.decode(dataEncoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    fun hasSecret(slotId: String): Boolean {
        return !prefs.getString(dataKey(slotId), null).isNullOrBlank()
    }

    fun deleteSecret(slotId: String) {
        prefs.edit()
            .remove(ivKey(slotId))
            .remove(dataKey(slotId))
            .apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun ivKey(slotId: String) = "iv_$slotId"
    private fun dataKey(slotId: String) = "data_$slotId"

    companion object {
        private const val PREFS_NAME = "jarvis_encrypted_vault_v2"
        private const val KEY_ALIAS = "jarvis_master_aes_key_v2"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        const val SLOT_ELEVENLABS = "elevenlabs_api_key"
        const val SLOT_WEATHER_API_KEY = "weather_api_key"
        fun providerSlot(providerId: String) = "provider_${providerId.lowercase()}"
    }
}
