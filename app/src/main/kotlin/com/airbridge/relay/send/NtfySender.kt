package com.airbridge.relay.send

import android.content.Context
import android.util.Base64
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import com.airbridge.relay.data.ChannelConfig
import com.airbridge.relay.util.ImageStore
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** ntfy（官方服务或自建）。 */
class NtfySender : Sender {

    override val id = "ntfy"
    override val displayName = "ntfy"
    override val description = "ntfy.sh 或自建服务；安卓接收端用 Q 自带的接收模式"

    override fun params() = listOf(
        ParamSpec("server", "服务器地址", "留空默认填写 https://ntfy.sh", required = false),
        ParamSpec("topic", "Topic", "只支持字母、数字、- 和 _，比如 my-airbridge-7x9k2", input = ParamInput.TOPIC),
        ParamSpec("token", "Access Token", "私有主题才需要，可留空", required = false, secret = true)
    )

    override fun normalize(paramKey: String, value: String): String =
        if (paramKey == "topic") NtfyTopic.normalize(value) else value.trim()

    override fun isEncrypted(config: ChannelConfig): Boolean =
        config.params["encrypt_key"].orEmpty().isNotBlank()

    override fun guide() = listOf(
        GuideStep("接收端是安卓：在 Q 的「接收」页填同一台服务器和同一个主题，打开接收模式，不用另装 ntfy。"),
        GuideStep(
            "接收端是 iPhone：在 App Store 装 ntfy，或在 F-Droid 装。",
            "官方文档",
            "https://docs.ntfy.sh/"
        ),
        GuideStep("想一个别人猜不到的主题名，填到「Topic」，比如 my-airbridge-7x9k2。"),
        GuideStep("服务器地址留空会自动使用官方 https://ntfy.sh；自己搭的话在「服务器地址」填你的地址。"),
        GuideStep("内容加密只支持 Q 接收端。两端须填写同一个 64 位十六进制密钥；普通 ntfy App 不能解密。")
    )

    override fun tip() = "主题名相当于密码，别用常见词，否则别人订阅同一个主题就能收到你的短信。"

    override suspend fun send(context: Context, event: RelayEvent, config: ChannelConfig): SendResult {
        val server = config.params["server"].orEmpty().ifBlank { "https://ntfy.sh" }.trimEnd('/')
        val topic = config.params["topic"].orEmpty()
        val token = config.params["token"].orEmpty()
        val urgent = event.code != null || event.type == EventType.CALL || event.type == EventType.MISSED_CALL
        if (isEncrypted(config)) {
            val key = config.params["encrypt_key"].orEmpty()
            if (!ContentCipher.validKey(key)) return SendResult.Err("加密密钥无效或未能从安全存储读取，请重新填写")
            if (server.toHttpUrlOrNull()?.isHttps != true) return SendResult.Err("加密 ntfy 通道要求 HTTPS")
            return sendEncrypted(server, topic, token, key, event)
        }

        // 带图片/动图时走 ntfy 附件上传，保留原始字节（GIF 仍能播放）
        val image = event.liveImage()
        if (image != null) {
            val bytes = ImageStore.readBytes(image)
            if (bytes != null && bytes.isNotEmpty()) {
                val caption = event.body.trim().let {
                    if (it.length > 500) it.take(500).trimEnd() + "…" else it
                }.ifBlank { "[图片]" }
                val headers = buildMap {
                    put("Filename", imageUploadName(image))
                    put("Title", headerText(event.title.ifBlank { "Q" }))
                    put("Message", headerText(caption))
                    put("Priority", if (urgent) "4" else "3")
                    put(
                        "Tags",
                        buildList {
                            add("airbridge")
                            add(event.type.wire)
                            add("framed_picture")
                            if (urgent) add("rotating_light")
                        }.joinToString(",")
                    )
                    if (token.isNotBlank()) put("Authorization", "Bearer $token")
                }
                val uploaded = Http.putBytes(
                    "$server/$topic",
                    bytes,
                    image.mime.ifBlank { "application/octet-stream" },
                    headers
                )
                if (uploaded.ok) return SendResult.Ok
                // 自建服务器关闭附件功能时退回纯文本，至少文字还能送达
                return postTextMessage(server, topic, token, event, withImageMarker(event.body, true), urgent)
            }
        }

        return postTextMessage(server, topic, token, event, event.body.ifBlank { "（无正文）" }, urgent)
    }

    private suspend fun sendEncrypted( server: String, topic: String, token: String, key: String, event: RelayEvent): SendResult {
        val image = event.liveImage()
        val bytes = image?.let { ImageStore.readBytes(it) }?.takeIf { it.isNotEmpty() }
        val attachment = if (image != null && bytes != null) EncryptedAttachment(
            UUID.randomUUID().toString().replace("-", ""),
            image.name.take(100),
            image.mime.take(80)
        ) else null
        val wire = runCatching {
            val prepared = if (image != null && attachment == null) event.copy(body = withImageMarker(event.body, true)) else event
            ContentCipher.seal(key, "ntfy/$topic", EncryptedNtfyContent.encode(prepared, attachment))
        }.getOrElse { return SendResult.Err("内容加密失败，消息未发送") }

        val headers = if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
        val result = if (attachment != null && bytes != null) {
            val protectedBytes = runCatching {
                ContentCipher.sealBytes(key, "ntfy/$topic/image/${attachment.id}", bytes)
            }.getOrElse { return SendResult.Err("附件加密失败，消息未发送") }
            Http.putBytes("$server/$topic", protectedBytes, "application/octet-stream", headers + mapOf(
                "Filename" to "q-encrypted.bin", "Title" to "Q", "Message" to wire,
                "Priority" to "3", "Tags" to "q_encrypted"
            ))
        } else {
            val payload = buildJsonObject {
                put("topic", topic)
                put("title", "Q")
                put("message", wire)
                put("priority", 3)
                put("tags", buildJsonArray { add(JsonPrimitive("q_encrypted")) })
            }
            Http.postJson(server, payload.toString(), headers)
        }
        // Do not send plaintext on any failure, and do not include a remote response body in logs.
        return if (result.ok) SendResult.Ok else SendResult.Err(result.safeEncryptedError("ntfy"))
    }

    private suspend fun postTextMessage(
        server: String,
        topic: String,
        token: String,
        event: RelayEvent,
        body: String,
        urgent: Boolean
    ): SendResult {
        // 用 JSON 发布接口：中文标题放进请求体会被字节编码，
        // 避免 OkHttp 拒绝非 ASCII 请求头（之前中文标题会在构建请求时直接抛异常崩溃）。
        val payload = buildJsonObject {
            put("topic", topic)
            put("title", event.title)
            // ntfy 会把空消息替换成 "triggered"，标题型通知没有正文时给个占位
            put("message", body)
            put("priority", if (urgent) 4 else 3)
            // 类型标签让 Q 接收端知道这是短信、通知还是来电；
            // 普通 ntfy 客户端会把它当普通标签显示，不影响阅读。
            put("tags", buildJsonArray {
                add(JsonPrimitive("airbridge"))
                add(JsonPrimitive(event.type.wire))
                if (urgent) add(JsonPrimitive("rotating_light"))
            })
        }

        val headers = if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
        val result = Http.postJson(server, payload.toString(), headers)
        return if (result.ok) SendResult.Ok else SendResult.Err(result.describe())
    }

    /** ntfy 的标题/正文放在请求头里，非 ASCII 需要用 RFC 2047 编码。 */
    private fun headerText(raw: String): String {
        val oneLine = raw.replace(Regex("[\\r\\n]+"), " ").trim().ifEmpty { "Q" }
        if (oneLine.all { it.code in 32..126 }) return oneLine
        val encoded = Base64.encodeToString(oneLine.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "=?UTF-8?B?$encoded?="
    }
}
