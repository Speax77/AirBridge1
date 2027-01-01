package com.airbridge.relay.send

import com.airbridge.relay.data.ChannelSecretStore
import android.util.Base64
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import com.airbridge.relay.data.ChannelConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Bark：iPhone 上的推送 App，验证码会自动复制到剪贴板。 */
class BarkSender {
    suspend fun send(event: RelayEvent, config: ChannelConfig): SendResult {
        val key = extractKey(config.params["device_key"].orEmpty())
        if (key.isBlank()) return SendResult.Err("Device Key 不能为空：在 Bark 首页复制「密钥」后粘贴")
        val base = normalizeServer(config.params["server"].orEmpty())
        val title = safeTitle(event.title)
        val body = safeBody(event.body)
        val urgent = event.code != null || event.type == EventType.CALL || event.type == EventType.MISSED_CALL

        val encryptRaw = config.params["encrypt_key"].orEmpty().trim()
        if (encryptRaw == ChannelSecretStore.UNAVAILABLE || (encryptRaw.isNotEmpty() && !ContentCipher.validBarkKey(encryptRaw))) {
            return SendResult.Err("加密密钥需要 16、24 或 32 个 UTF-8 字节；安全存储失效时请重新填写")
        }
        val encrypted = encryptRaw.isNotEmpty()
        if (base.toHttpUrlOrNull()?.isHttps != true) return SendResult.Err("Bark 通道要求 HTTPS")
        val archive = config.params["isArchive"].orEmpty().trim() != "0"
        val ttlRaw = config.params["ttl"].orEmpty().trim()
        val ttlSeconds = ttlRaw.toLongOrNull()
        if (ttlRaw.isNotEmpty() && (ttlSeconds == null || ttlSeconds <= 0)) {
            return SendResult.Err("自动过期时间需要填写大于 0 的秒数")
        }

        fun content(bodyText: String): JsonObject = buildJsonObject {
            put("title", title)
            put("body", bodyText)
            put("group", groupName(event.type))
            put("level", if (urgent) "timeSensitive" else "active")
            put("isArchive", if (archive) "1" else "0")
            ttlSeconds?.let { put("ttl", it.toString()) }
            event.code?.let {
                put("automaticallyCopy", "1")
                put("copy", it)
            }
        }

        fun encode(obj: JsonObject): String {
            if (!encrypted) {
                return buildJsonObject {
                    put("device_key", key)
                    obj.forEach { (name, value) -> put(name, value) }
                }.toString()
            }
            // Bark 官方加密协议：JSON 正文整体用 AES-GCM 加密，ciphertext 为 base64(密文 + 16 字节 tag)，
            // iv 随请求单独传（12 位 ASCII），Bark App 本地用用户配置的相同 KEY 解密。
            val iv = randomIv()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(encryptRaw.toByteArray(Charsets.UTF_8), "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv.toByteArray(Charsets.UTF_8))
            )
            val ciphertext = cipher.doFinal(obj.toString().toByteArray(Charsets.UTF_8))
            return buildJsonObject {
                put("device_key", key)
                put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                put("iv", iv)
            }.toString()
        }

        val payload = runCatching { encode(content(body)) }.getOrElse { return SendResult.Err("内容加密失败，消息未发送") }

        val result = Http.postJson("$base/push", payload)
        if (!result.ok) return SendResult.Err(if (encrypted) result.safeEncryptedError("Bark") else barkError(result.code, result.body))
        val code = Sign.jsonInt(result.body, "code")
        return if (code == null || code == 200) SendResult.Ok
        else SendResult.Err(if (encrypted) "Bark 返回 $code" else barkError(code, result.body))
    }

    companion object {
        internal fun groupName(type: EventType): String = when (type) {
            EventType.SMS -> "Echo · 短信"
            EventType.NOTIFICATION -> "Echo · 通知"
            EventType.CALL -> "Echo · 来电"
            EventType.MISSED_CALL -> "Echo · 未接来电"
            EventType.TEST -> "Echo · 测试"
        }

        const val DEFAULT_SERVER = "https://api.day.app"

        private const val GCM_TAG_BITS = 128
        private const val IV_LENGTH = 12
        private const val IV_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val ivRandom = SecureRandom()

        private fun randomIv(): String {
            val builder = StringBuilder(IV_LENGTH)
            repeat(IV_LENGTH) {
                builder.append(IV_ALPHABET[ivRandom.nextInt(IV_ALPHABET.length)])
            }
            return builder.toString()
        }

        /**
         * 把用户粘贴的内容尽量还原成 Device Key，兼容 Bark 首页各种「复制」结果：
         * - 纯 Key（可能带引号、零宽字符、首尾空白）；
         * - 「地址和密钥」`https://api.day.app/KEY` 或整条推送地址 `/KEY/标题/内容?参数`；
         * - Bark 首页示例卡片的整段复制：curl GET / POST 命令或带 `"device_key"` 的 JSON；
         * - 「Device Key：KEY」「设备密钥：KEY」这类带标签的文本。
         * 认不出时返回空串，交给界面提示，而不是把一整段原文当成 Key 发出去。
         * 只有在本身就长得像单个 Token（无空格、无路径、无 JSON）时才原样保留，避免吞掉自定义 Key。
         */
        fun extractKey(raw: String): String {
            val cleaned = raw
                .replace('\u00A0', ' ')
                .replace(INVISIBLE_CHARS, "")
                .trim()
                .trim('"', '\'', '`', '“', '”', '‘', '’', '「', '」', '《', '》')
                .trim()
            if (cleaned.isEmpty()) return ""

            // 1) JSON / 配置片段里写明的 device_key（Bark 示例的 JSON 复制）
            JSON_DEVICE_KEY.find(cleaned)?.groupValues?.getOrNull(1)?.let { found ->
                val token = sanitizeToken(found)
                if (token.isNotEmpty() && looksLikeKey(token)) return token
            }

            // 2) 文本里的 http(s) 链接：整条推送地址、地址和密钥、curl 示例命令
            val urls = URL_IN_TEXT.findAll(cleaned)
                .map { trimUrlTail(it.value) }
                .filter { it.isNotEmpty() }
                .toList()
            if (urls.isNotEmpty()) {
                val ordered = urls.sortedByDescending { it.contains("day.app", ignoreCase = true) }
                for (url in ordered) {
                    val key = keyFromUrl(url)
                    if (key.isNotEmpty()) return key
                }
            }

            // 3) 没写 http:// 的地址：api.day.app/KEY/...
            if (cleaned.contains('/')) {
                val hostLike = HOST_PATH_IN_TEXT.find(cleaned)
                if (hostLike != null) {
                    val key = keyFromUrl("https://" + trimUrlTail(hostLike.value))
                    if (key.isNotEmpty()) return key
                }
            }

            // 4) 带标签的文本：「设备密钥：xxx」「Device Key: xxx」「key=xxx」
            LABELED_KEY.find(cleaned)?.groupValues?.getOrNull(1)?.let { found ->
                val token = sanitizeToken(found)
                if (looksLikeKey(token)) return token
            }

            // 5) 纯文本：本身就是单个 Token 就直接用；否则取句子里最后一个像 Key 的词
            val direct = sanitizeToken(cleaned)
            if (direct.isNotEmpty() && direct.none { it.isWhitespace() } && looksLikeKey(direct)) return direct
            for (piece in cleaned.split(WHITESPACE_OR_PUNCT).asReversed()) {
                val candidate = sanitizeToken(piece)
                if (looksLikeKey(candidate)) return candidate
            }
            // 兜底：单个 Token（例如自定义短 Key）原样保留；带空格 / 路径 / 冒号 / 括号的整段文本一律不认
            return if (direct.isNotEmpty() && direct.none { it.isWhitespace() } &&
                direct.none { it in "{}[]<>\"'`:/\\" }
            ) direct else ""
        }

        /** Bark 返回错误时把 JSON 里的 message 提炼出来，并对最常见的错误给出可操作提示。 */
        internal fun barkError(code: Int, body: String): String {
            val message = JSON_MESSAGE.find(body)?.groupValues?.getOrNull(1)
                ?.replace("\\\"", "\"")?.replace("\\\\", "\\")?.trim()
                .orEmpty()
                .ifBlank { body.trim().take(120) }
            return when {
                message.contains("failed to get device token", ignoreCase = true) ->
                    "Bark 不认这个 Device Key：请在 Bark 首页点「复制」菜单，选「复制密钥」或「复制地址和密钥」后重新粘贴；自建服务器请核对服务器地址与 Key 是否匹配"
                message.isNotBlank() -> "Bark 返回 $code：$message"
                else -> "Bark 返回 $code"
            }
        }

        /** 从链接里取 Device Key：跳过 push / title / body 等保留段，优先取像 Key 的那一段。 */
        private fun keyFromUrl(rawUrl: String): String {
            val url = rawUrl.toHttpUrlOrNull() ?: return ""
            val candidates = url.pathSegments
                .filter { it.isNotBlank() }
                .map { it.trim() }
                .filter { it.lowercase() !in RESERVED_SEGMENTS }
            if (candidates.isEmpty()) return ""
            // 自建服务常挂在 /bark 这类短子路径下，优先取长度像 Key 的那一段
            return candidates.firstOrNull { it.length >= 6 && looksLikeKey(it) }
                ?: candidates.firstOrNull { segment ->
                    segment.length in 4..128 && segment.all { it.isLetterOrDigit() || it == '-' || it == '_' }
                }
                ?: ""
        }

        private fun trimUrlTail(value: String): String = value.trim().trimEnd(
            '.', ',', ';', ':', '。', '，', '；', '、', ')', ']', '}', '）', '】', '」', '》'
        )

        private fun sanitizeToken(raw: String): String = raw
            .replace(INVISIBLE_CHARS, "")
            .trim()
            .trim('"', '\'', '`', '“', '”', '‘', '’', '「', '」', '《', '》')
            .trim()
            .trimEnd('.', ',', ';', ':', '。', '，', '；', '、', ')', ']', '}', '）', '】', '」')
            .trim()

        private fun looksLikeKey(value: String): Boolean =
            value.length in 6..128 &&
                value.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' } &&
                value.lowercase() !in RESERVED_SEGMENTS

        private val INVISIBLE_CHARS = Regex("[\\u200B-\\u200D\\u2060\\uFEFF\\u00AD]")
        private val JSON_DEVICE_KEY = Regex("\"(?:device_key|deviceKey|key)\"\\s*:\\s*\"([^\"]+)\"")
        private val JSON_MESSAGE = Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        private val URL_IN_TEXT = Regex("https?://[^\\s'\"<>`\\\\]+", RegexOption.IGNORE_CASE)
        private val HOST_PATH_IN_TEXT = Regex("([A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+/[^\\s'\"<>`\\\\]+)")
        private val LABELED_KEY = Regex(
            "(?i)(?:device[ _-]?key|devicekey|设备密钥|密钥|key)\\s*[:：=]\\s*\"?([A-Za-z0-9_-]{4,128})"
        )
        private val WHITESPACE_OR_PUNCT = Regex("[\\s,，;；。]+")
        private val RESERVED_SEGMENTS = setOf("push", "title", "body", "subtitle", "register", "ping", "health")

        /**
         * 服务器地址只保留服务根地址，避免误贴整条推送 URL 后拼出
         * `/KEY/title/body/push` 这类路径，被 Bark 的路径兼容规则把 title/body 当成通知内容。
         */
        fun normalizeServer(raw: String): String {
            val input = raw.trim().trim('"', '\'', '“', '”').trim()
            if (input.isEmpty()) return DEFAULT_SERVER
            val withScheme = if (input.startsWith("https://", ignoreCase = true) ||
                input.startsWith("http://", ignoreCase = true)
            ) {
                input
            } else {
                "https://$input"
            }
            val url = withScheme.toHttpUrlOrNull() ?: return input
            val segments = url.pathSegments.filter { it.isNotBlank() }
            val officialHost = url.host.equals("api.day.app", ignoreCase = true)
            val looksLikeKey = segments.size == 1 && segments[0].length >= 12
            val hasPlaceholder = segments.any {
                it.equals("title", ignoreCase = true) ||
                    it.equals("body", ignoreCase = true) ||
                    it.equals("subtitle", ignoreCase = true) ||
                    it.equals("push", ignoreCase = true)
            }
            // 自建服务可能挂在短子路径下（如 /bark）时保留；官方域名、疑似 Key、完整推送链接一律归到根地址
            val keepSubpath = !officialHost && segments.size == 1 && !looksLikeKey && !hasPlaceholder
            val builder = url.newBuilder().query(null).fragment(null)
            builder.encodedPath(if (keepSubpath) url.encodedPath.trimEnd('/') else "/")
            return builder.build().toString().trimEnd('/')
        }

        /** 历史遗留或异常事件里可能残留占位文字，发送前再兜一层，避免把字面量 title / body 发到手机。 */
        private fun safeTitle(raw: String): String {
            val text = raw.trim()
            return if (text.isEmpty() || text.equals("title", ignoreCase = true) || text.equals("body", ignoreCase = true)) {
                "Echo"
            } else {
                text
            }
        }

        private fun safeBody(raw: String): String {
            val text = raw.trim()
            return if (text.isEmpty() || text.equals("title", ignoreCase = true) || text.equals("body", ignoreCase = true)) {
                "收到一条通知，请在手机上查看"
            } else {
                text
            }
        }
    }
}
