package com.airbridge.relay.send

import com.airbridge.relay.core.RelayEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The ntfy service only sees a fixed title, a neutral tag and encrypted content. */
@Serializable
internal data class EncryptedAttachment(val id: String, val name: String, val mime: String)

@Serializable
internal data class EncryptedNtfyContent(
    val type: String,
    val title: String,
    val body: String,
    val code: String? = null,
    val attachment: EncryptedAttachment? = null
) {
    companion object {
        const val MAX_PLAIN_BYTES = 2600
        private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

        fun encode(event: RelayEvent, attachment: EncryptedAttachment?): String {
            // Keep the envelope comfortably below the public ntfy 4 KiB message limit.
            val initial = EncryptedNtfyContent(event.type.wire, event.title.take(320), event.body,
                event.code?.take(64), attachment)
            fun fit(body: String): String = json.encodeToString(initial.copy(body = body))
            val full = fit(initial.body)
            if (full.toByteArray(Charsets.UTF_8).size <= MAX_PLAIN_BYTES) return full
            var low = 0
            var high = initial.body.length
            while (low < high) {
                val mid = (low + high + 1) / 2
                val text = initial.body.take(mid) + "…"
                if (fit(text).toByteArray(Charsets.UTF_8).size <= MAX_PLAIN_BYTES) low = mid
                else high = mid - 1
            }
            val result = fit(initial.body.take(low) + "…")
            require(result.toByteArray(Charsets.UTF_8).size <= MAX_PLAIN_BYTES)
            return result
        }

        fun decode(key: String, topic: String, wire: String): EncryptedNtfyContent? =
            ContentCipher.open(key, "ntfy/$topic", wire, MAX_PLAIN_BYTES)?.let {
                runCatching { json.decodeFromString<EncryptedNtfyContent>(it) }.getOrNull()
            }?.takeIf { content -> content.attachment?.let {
                it.id.length == 32 && it.id.all { c -> c in '0'..'9' || c in 'a'..'f' } &&
                    it.name.length <= 100 && it.mime.startsWith("image/") && it.mime.length <= 80
            } ?: true }
    }
}
