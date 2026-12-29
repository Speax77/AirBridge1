package com.airbridge.relay.send

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Q v1 content format. The ciphertext and tag use one AES operation and a fresh 96-bit nonce. */
@OptIn(ExperimentalEncodingApi::class)
internal object ContentCipher {
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

    @Serializable
    private data class Envelope(val q_encrypted: Int, val alg: String, val iv: String, val data: String)

    fun generateKey(): String = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    fun generateBarkKey(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return (1..32).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    fun validKey(key: String): Boolean = key.length == 64 && key.all {
        it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
    }

    fun validBarkKey(key: String): Boolean = key.toByteArray(Charsets.UTF_8).size in setOf(16, 24, 32)

    private fun decodeKey(key: String): ByteArray {
        require(validKey(key))
        return ByteArray(32) { i -> key.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    private fun crypt(mode: Int, key: String, nonce: ByteArray, purpose: String, input: ByteArray): ByteArray {
        require(nonce.size == NONCE_BYTES)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(decodeKey(key), "AES"), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD("Q/1/$purpose".toByteArray(Charsets.UTF_8))
            doFinal(input)
        }
    }

    fun seal(key: String, purpose: String, payload: String): String {
        val iv = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val data = crypt(Cipher.ENCRYPT_MODE, key, iv, purpose, payload.toByteArray(Charsets.UTF_8))
        return json.encodeToString(Envelope(1, "A256GCM", Base64.encode(iv), Base64.encode(data)))
    }

    /** Reject unrecognized/oversized envelopes and all authentication failures. */
    fun open(key: String, purpose: String, wire: String, maxPlainBytes: Int): String? = runCatching {
        require(wire.length <= ((maxPlainBytes + 16) * 4 / 3) + 160)
        val envelope = json.decodeFromString<Envelope>(wire)
        require(envelope.q_encrypted == 1 && envelope.alg == "A256GCM")
        val iv = Base64.decode(envelope.iv)
        val data = Base64.decode(envelope.data)
        require(data.size in 16..(maxPlainBytes + 16))
        crypt(Cipher.DECRYPT_MODE, key, iv, purpose, data).toString(Charsets.UTF_8)
    }.getOrNull()

    fun sealBytes(key: String, purpose: String, bytes: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        return nonce + crypt(Cipher.ENCRYPT_MODE, key, nonce, purpose, bytes)
    }

    fun openBytes(key: String, purpose: String, bytes: ByteArray, maxPlainBytes: Int): ByteArray? = runCatching {
        require(bytes.size in (NONCE_BYTES + 16)..(maxPlainBytes + NONCE_BYTES + 16))
        crypt(Cipher.DECRYPT_MODE, key, bytes.copyOfRange(0, NONCE_BYTES), purpose, bytes.copyOfRange(NONCE_BYTES, bytes.size))
    }.getOrNull()
}
