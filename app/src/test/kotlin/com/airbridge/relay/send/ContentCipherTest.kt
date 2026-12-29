package com.airbridge.relay.send

import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import org.junit.Assert.*
import org.junit.Test

class ContentCipherTest {
    @Test
    fun generatedKeyAndBarkKeyAreValidAndNonRepeating() {
        val a = ContentCipher.generateKey()
        val b = ContentCipher.generateKey()
        assertTrue(ContentCipher.validKey(a))
        assertNotEquals(a, b)
        assertEquals(64, a.length)
        val bark = ContentCipher.generateBarkKey()
        assertEquals(32, bark.length)
        assertTrue(ContentCipher.validBarkKey(bark))
    }

    @Test
    fun envelopeAuthenticatesAndRoundTripsUnicode() {
        val key = ContentCipher.generateKey()
        val input = """{"title":"测试","body":"你好🔒"}"""
        val wire = ContentCipher.seal(key, "ntfy/topic", input)
        assertFalse(wire.contains("测试"))
        assertFalse(wire.contains("你好"))
        assertEquals(input, ContentCipher.open(key, "ntfy/topic", wire, 2800))
        assertNotEquals(wire, ContentCipher.seal(key, "ntfy/topic", input))
    }

    @Test
    fun wrongKeyPurposeOrMalformedPayloadFailsClosed() {
        val key = ContentCipher.generateKey()
        val wire = ContentCipher.seal(key, "ntfy/topic", "test")
        assertNull(ContentCipher.open(ContentCipher.generateKey(), "ntfy/topic", wire, 2800))
        assertNull(ContentCipher.open(key, "ntfy/other-topic", wire, 2800))
        assertNull(ContentCipher.open(key, "webhook", wire, 2800))
        assertNull(ContentCipher.open(key, "ntfy/topic", "test", 2800))
        assertNull(ContentCipher.open(key, "ntfy/topic", wire, 3))
        val tampered = wire.replace(Regex("\"data\":\"(.)")) {
            "\"data\":\"" + (if (it.groupValues[1] == "A") "B" else "A")
        }
        assertNotEquals(wire, tampered)
        assertNull(ContentCipher.open(key, "ntfy/topic", tampered, 2800))
    }

    @Test
    fun encryptedBinaryAttachmentBindsToItsMessageAndChecksIntegrity() {
        val key = ContentCipher.generateKey()
        val bytes = ByteArray(4096) { it.toByte() }
        val cipher = ContentCipher.sealBytes(key, "ntfy/topic/image/specific", bytes)
        assertArrayEquals(bytes, ContentCipher.openBytes(key, "ntfy/topic/image/specific", cipher, 4096))
        assertNull(ContentCipher.openBytes(key, "ntfy/topic/image/different", cipher, 4096))
        assertNull(ContentCipher.openBytes(key, "ntfy/topic/image/specific", cipher, 4095))
        cipher[cipher.lastIndex] = (cipher.last().toInt() xor 1).toByte()
        assertNull(ContentCipher.openBytes(key, "ntfy/topic/image/specific", cipher, 4096))
    }

    @Test
    fun encryptedNtfyTextFitsPublicLimitAndPreservesMetadata() {
        val key = ContentCipher.generateKey()
        val event = RelayEvent(EventType.SMS, "sender", "短信", "测试😊".repeat(1200), code = "123456")
        val attachment = EncryptedAttachment("a".repeat(32), "s.png", "image/png")
        val body = EncryptedNtfyContent.encode(event, attachment)
        assertTrue(body.toByteArray(Charsets.UTF_8).size <= EncryptedNtfyContent.MAX_PLAIN_BYTES)
        val wire = ContentCipher.seal(key, "ntfy/topic", body)
        assertTrue(wire.toByteArray(Charsets.UTF_8).size < 4096)
        val decoded = EncryptedNtfyContent.decode(key, "topic", wire)
        assertEquals("sms", decoded?.type)
        assertEquals("123456", decoded?.code)
        assertEquals(attachment, decoded?.attachment)
        assertTrue(decoded?.body?.endsWith("…") == true)
        assertNull(EncryptedNtfyContent.decode(key, "other", wire))
    }
}
