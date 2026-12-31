package com.airbridge.relay.send

import java.security.SecureRandom

internal object ContentCipher {
    private val random = SecureRandom()

    fun generateBarkKey(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return (1..32).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    fun validBarkKey(key: String): Boolean = key.toByteArray(Charsets.UTF_8).size in setOf(16, 24, 32)
}
