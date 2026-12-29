package com.airbridge.relay.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only content encryption keys are wrapped here. AndroidKeyStore retains the wrapping key. */
internal object ChannelSecretStore {
    private const val ALIAS = "q.content-key-storage.v1"
    private const val PREFIX = "q-secret:v1:"
    const val UNAVAILABLE = "q-key-storage-unavailable"

    fun isProtected(value: String) = value.startsWith(PREFIX)
    fun contentKeyName(id: String): String? = when (id) {
        "bark", "ntfy", "webhook" -> "encrypt_key"
        "desktop" -> "key"
        else -> null
    }

    private fun wrappingKey(create: Boolean): SecretKey? {
        if (Build.VERSION.SDK_INT < 23) return null
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    @Synchronized
    fun protect(label: String, value: String): String? = runCatching {
        if (value.isBlank()) return@runCatching ""
        require(value != UNAVAILABLE && !isProtected(value))
        val key = wrappingKey(true) ?: return@runCatching null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        cipher.updateAAD(label.toByteArray(Charsets.UTF_8))
        PREFIX + Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }.getOrNull()

    @Synchronized
    fun reveal(label: String, value: String): String? = runCatching {
        if (value.isBlank()) return@runCatching ""
        require(isProtected(value))
        val bytes = Base64.decode(value.removePrefix(PREFIX), Base64.NO_WRAP)
        require(bytes.size in 28..512)
        val key = wrappingKey(false) ?: return@runCatching null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        cipher.updateAAD(label.toByteArray(Charsets.UTF_8))
        cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }.getOrNull()
}
