package com.airbridge.relay.receive

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.content.getSystemService
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.VerificationCode
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.data.ReceivedEntity
import com.airbridge.relay.data.ReceiverConfig
import com.airbridge.relay.send.ContentCipher
import com.airbridge.relay.send.EncryptedNtfyContent
import com.airbridge.relay.util.ImageStore
import com.airbridge.relay.util.Notify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * 接收端：订阅 ntfy 主题，把另一台 AirBridge 推过来的消息落到本地通知和数据库。
 *
 * 选 ntfy 的 WebSocket 接口（`/topic/ws`）而不是 FCM：国内多数 ROM 没有 Google 服务，
 * 系统级推送走不通。WebSocket 由前台服务维持，配合电池优化放行可以在锁屏后继续收。
 *
 * 整个进程里只保持一条连接。设置变化、服务启动、网络恢复都通过 [apply] 重新对齐状态。
 */
object NtfyReceiver {

    sealed interface State {
        /** 接收模式关闭。 */
        data object Stopped : State

        /** 打开了接收模式，但还没填服务器或主题。 */
        data object Unconfigured : State

        data object Connecting : State

        data class Connected(val since: Long) : State

        /** 连接断开，正在按退避重连。 */
        data class Failed(val message: String) : State
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // WebSocket 是长连接，读写不设超时；靠 30 秒一次的 ping 探活，
            // 避免运营商 / 厂商的网络中间层把空闲连接掐掉。
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<State>(State.Stopped)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _encryptionNotice = MutableStateFlow<String?>(null)
    val encryptionNotice: StateFlow<String?> = _encryptionNotice.asStateFlow()

    private val _lastReceivedAt = MutableStateFlow(0L)

    /** 最近一次收到消息的时间，0 表示还没收到过。 */
    val lastReceivedAt: StateFlow<Long> = _lastReceivedAt.asStateFlow()

    private var socket: WebSocket? = null
    private var socketKey: String? = null
    private var connectionGeneration = 0L
    private var sessionGeneration = 0L
    private var reconnectJob: Job? = null
    private var attempt = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var currentNetwork: Network? = null
    private var appContext: Context? = null

    /** 读取当前设置后连接或断开。设置保存、服务启动、模式切换时调用。 */
    @Synchronized
    fun apply(context: Context) {
        val app = context.applicationContext
        appContext = app
        val config = AppGraph.settings.receiver
        when {
            !canReceive(config) -> {
                disconnectLocked()
                _state.value = State.Stopped
            }

            config.topic.isBlank() -> {
                disconnectLocked()
                _state.value = State.Unconfigured
            }

            config.encryptionKey.isNotBlank() &&
                (!ContentCipher.validKey(config.encryptionKey) || !webSocketUrl(config).startsWith("wss://")) -> {
                disconnectLocked()
                _state.value = State.Failed("加密接收需要 HTTPS 和有效的内容密钥")
            }

            else -> {
                val key = keyOf(config)
                if (socketKey == key && (socket != null || reconnectJob?.isActive == true ||
                    (_state.value is State.Failed && networkCallback != null && !hasNetwork(app)))) return
                disconnectLocked()
                _encryptionNotice.value = null
                appContext = app
                watchNetworkLocked(app)
                attempt = 0
                openLocked(app, config, key)
            }
        }
    }

    /** 主动断开，例如关闭接收模式或测试结束。 */
    @Synchronized
    fun stop() {
        disconnectLocked()
        _encryptionNotice.value = null
        _state.value = State.Stopped
    }

    @Synchronized
    private fun openLocked(context: Context, config: ReceiverConfig, key: String) {
        if (!canReceive(config) || key != keyOf(config)) return
        socketKey = key
        if (!hasNetwork(context) && networkCallback != null) {
            _state.value = State.Failed("等待网络恢复")
            return
        }
        // 地址写错或 Token 带非法字符时构建请求会抛异常：
        // 这里可能跑在主线程（apply）和重建协程里，必须收敛成 Failed，不能让进程崩溃。
        val request = try {
            Request.Builder()
                .url(webSocketUrl(config))
                .apply {
                    if (config.token.isNotBlank()) header("Authorization", "Bearer ${config.token}")
                }
                .build()
        } catch (e: Exception) {
            socketKey = null
            _state.value = State.Failed("服务器地址或 Token 格式不正确，请检查连接设置")
            return
        }
        _state.value = State.Connecting
        // 每次连接一个代次号：旧连接被替换后，迟到的回调不能影响新连接
        val generation = ++connectionGeneration
        socket = client.newWebSocket(request, listener(context, key, generation))
    }

    /** 指数退避重连：1s → 2s → 4s → 8s → 16s → 30s，连上后归零。 */
    @Synchronized
    private fun retryLocked(context: Context, key: String) {
        if (!canReceive(AppGraph.settings.receiver) || keyOf(AppGraph.settings.receiver) != key) return
        socketKey = key
        if (!hasNetwork(context) && networkCallback != null) return
        val wait = RETRY_MILLIS[attempt.coerceAtMost(RETRY_MILLIS.lastIndex)]
        attempt++
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(wait)
            synchronized(this@NtfyReceiver) {
                if (socketKey != key) return@synchronized
                val config = AppGraph.settings.receiver
                if (!canReceive(config) || config.topic.isBlank() || keyOf(config) != key) return@synchronized
                openLocked(context, config, key)
            }
        }
    }

    @Synchronized
    private fun disconnectLocked() {
        reconnectJob?.cancel()
        reconnectJob = null
        // 先失效旧回调，再取消连接。
        sessionGeneration++
        connectionGeneration++
        runCatching { socket?.cancel() }
        socket = null
        socketKey = null
        networkCallback?.let { callback ->
            appContext?.let { context ->
                runCatching {
                    context.getSystemService<ConnectivityManager>()
                        ?.unregisterNetworkCallback(callback)
                }
            }
        }
        networkCallback = null
        currentNetwork = null
        appContext = null
    }

    /** 从飞行模式 / 断网恢复时立刻重连，不等退避。 */
    private fun watchNetworkLocked(context: Context) {
        if (networkCallback != null) return
        val manager = context.getSystemService<ConnectivityManager>() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) currentNetwork = manager.activeNetwork
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(this@NtfyReceiver) {
                    if (networkCallback !== this) return
                    val config = AppGraph.settings.receiver
                    if (!canReceive(config) || config.topic.isBlank()) return
                    val changed = currentNetwork != null && currentNetwork != network
                    currentNetwork = network
                    if (!changed && socket != null) return
                    reconnectJob?.cancel()
                    reconnectJob = null
                    connectionGeneration++
                    runCatching { socket?.cancel() }
                    socket = null
                    attempt = 0
                    openLocked(context, config, keyOf(config))
                }
            }

            override fun onLost(network: Network) {
                synchronized(this@NtfyReceiver) {
                    if (networkCallback !== this || network != currentNetwork) return
                    currentNetwork = null
                    reconnectJob?.cancel()
                    reconnectJob = null
                    connectionGeneration++
                    runCatching { socket?.cancel() }
                    socket = null
                    _state.value = State.Failed("等待网络恢复")
                    val config = AppGraph.settings.receiver
                    if (canReceive(config) && config.topic.isNotBlank()) retryLocked(context, keyOf(config))
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                manager.registerNetworkCallback(request, callback)
            }
        }.onSuccess { networkCallback = callback }
    }

    private fun listener(context: Context, key: String, generation: Long) = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            handleOpen(generation)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handleText(context, generation, text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            handleBroken(context, key, generation, reason.ifBlank { "连接已关闭" })
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            handleBroken(context, key, generation, "连接失败，请检查服务器地址和网络")
        }
    }

    @Synchronized
    private fun handleOpen(generation: Long) {
        if (!isCurrent(generation)) return
        attempt = 0
        _state.value = State.Connected(System.currentTimeMillis())
    }

    @Synchronized
    private fun handleBroken(context: Context, key: String, generation: Long, message: String) {
        if (!isCurrent(generation)) return
        connectionGeneration++
        socket = null
        _state.value = State.Failed(message)
        retryLocked(context.applicationContext, key)
    }

    private fun handleText(context: Context, generation: Long, text: String) {
        // 网络重连不丢弃此前已经接收到的消息；修改配置或关闭接收才使旧会话失效。
        val (config, session) = synchronized(this) {
            if (!isCurrent(generation)) return
            AppGraph.settings.receiver to sessionGeneration
        }
        val message = runCatching { json.decodeFromString<NtfyMessage>(text) }.getOrNull() ?: return
        // open / keepalive 等控制帧直接忽略
        if (message.event != EVENT_MESSAGE) return
        val encryptedMode = config.encryptionKey.isNotBlank()
        val markedEncrypted = "q_encrypted" in message.tags || message.message.startsWith("{\"q_encrypted\":")
        val decrypted = if (encryptedMode) EncryptedNtfyContent.decode(config.encryptionKey, config.topic, message.message) else null
        // Once enabled, accept only authenticated Q envelopes. Never turn malformed ciphertext into a notification.
        if ((encryptedMode && decrypted == null) || (!encryptedMode && markedEncrypted)) {
            if (isCurrentSession(session, config)) _encryptionNotice.value =
                if (encryptedMode) "消息解密失败，已拒收；请核对两端密钥和加密设置" else "收到加密消息，请配置接收密钥"
            return
        }

        val rawBody = (decrypted?.body ?: message.message).trim()
        val attachment = message.attachment?.takeIf {
            it.url.startsWith("https://", ignoreCase = true) ||
                (!encryptedMode && it.url.startsWith("http://", ignoreCase = true))
        }?.takeIf { encryptedMode || ImageStore.isImageAttachment(it.type, it.name) }
        if (rawBody.isEmpty() && decrypted == null && attachment == null) return
        val type = decrypted?.type?.let { EventType.fromWire(it) } ?: typeOf(message.tags)
        val title = (decrypted?.title ?: message.title).trim().ifBlank { defaultTitle(type) }
        val receivedAt = if (message.time > 0) message.time * 1_000 else System.currentTimeMillis()
        val code = decrypted?.code ?: VerificationCode.extract("$title\n$rawBody")

        scope.launch {
            if (!isCurrentSession(session, config)) return@launch
            val encryptedAttachment = decrypted?.attachment
            val image = if (encryptedMode) {
                if (encryptedAttachment == null || attachment == null || !isSameOrigin(config, attachment.url)) null
                else ImageStore.downloadBytes(attachment.url, attachmentToken(config, attachment.url), ImageStore.MAX_BYTES + 28)
                    ?.let { bytes ->
                        ContentCipher.openBytes(config.encryptionKey, "ntfy/${config.topic}/image/${encryptedAttachment.id}", bytes, ImageStore.MAX_BYTES)
                    }?.let { bytes ->
                        ImageStore.saveBytes(bytes, encryptedAttachment.mime, encryptedAttachment.name, ImageStore.inboxDir(context))
                    }
            } else attachment?.let {
                ImageStore.downloadInbox(
                    context = context,
                    url = it.url,
                    nameHint = it.name,
                    mimeHint = it.type,
                    token = attachmentToken(config, it.url)
                )
            }
            if (!isCurrentSession(session, config)) return@launch
            val imageMissing = encryptedAttachment != null && image == null
            val body = rawBody.ifEmpty {
                if (image != null || imageMissing) "[图片]" else if (encryptedMode) "收到一条通知" else "收到一条带附件的消息"
            }.let { if (imageMissing) "$it\n[加密附件未能验证或下载]" else it }
            _encryptionNotice.value = if (imageMissing) "加密附件下载或验证失败" else null
            val dao = AppDatabase.get(context).receivedDao()
            val id = dao.insert(
                ReceivedEntity(
                    type = type.wire,
                    title = title,
                    body = body,
                    code = code,
                    receivedAt = receivedAt,
                    imagePath = image?.path,
                    imageMime = image?.mime,
                    imageWidth = image?.width ?: 0,
                    imageHeight = image?.height ?: 0,
                    imageAnimated = image?.animated == true,
                    imageName = image?.name
                )
            )
            val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
            dao.purge(cutoff)
            ImageStore.purgeDir(context, ImageStore.inboxDir(context), cutoff)
            if (!isCurrentSession(session, config)) return@launch
            _lastReceivedAt.value = receivedAt
            Notify.received(context, id, type, title, body, code, image?.path, image?.animated == true)
        }
    }

    private fun typeOf(tags: List<String>): EventType {
        val lowered = tags.map { it.lowercase() }
        return when {
            "sms" in lowered -> EventType.SMS
            "missed_call" in lowered -> EventType.MISSED_CALL
            "call" in lowered -> EventType.CALL
            "test" in lowered -> EventType.TEST
            // 外部直接往这个主题发消息时，没有类型标签，按普通通知展示
            else -> EventType.NOTIFICATION
        }
    }

    private fun defaultTitle(type: EventType): String = when (type) {
        EventType.SMS -> "短信"
        EventType.CALL -> "来电"
        EventType.MISSED_CALL -> "未接来电"
        EventType.TEST -> "Q 测试"
        EventType.NOTIFICATION -> "通知"
    }

    /** https → wss、http → ws，其余按主机名补 wss，最后拼上 ntfy 的 `/topic/ws`。 */
    internal fun webSocketUrl(config: ReceiverConfig): String {
        val server = config.server.trim().ifBlank { DEFAULT_SERVER }.trimEnd('/')
        val lower = server.lowercase()
        val base = when {
            lower.startsWith("https://") -> "wss://${server.substring(8)}"
            lower.startsWith("http://") -> "ws://${server.substring(7)}"
            lower.startsWith("wss://") -> "wss://${server.substring(6)}"
            lower.startsWith("ws://") -> "ws://${server.substring(5)}"
            else -> "wss://$server"
        }
        return "$base/${config.topic.trim()}/ws"
    }

    @Synchronized
    private fun isCurrent(generation: Long): Boolean {
        val config = AppGraph.settings.receiver
        return generation == connectionGeneration && socketKey == keyOf(config) && canReceive(config)
    }

    @Synchronized
    private fun isCurrentSession(session: Long, config: ReceiverConfig): Boolean =
        session == sessionGeneration && config == AppGraph.settings.receiver && canReceive(config)

    private fun canReceive(config: ReceiverConfig): Boolean =
        AppGraph.settings.listening && AppGraph.settings.receiverRole && config.enabled

    private fun hasNetwork(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val manager = context.getSystemService<ConnectivityManager>() ?: return true
        return manager.activeNetwork != null
    }

    /** 附件可能托管在第三方域名，不把接收端口令发送到不同源。 */
    internal fun attachmentToken(config: ReceiverConfig, url: String): String =
        config.token.takeIf { isSameOrigin(config, url) }.orEmpty()

    private fun isSameOrigin(config: ReceiverConfig, url: String): Boolean {
        val server = webSocketUrl(config)
            .replaceFirst("wss://", "https://").replaceFirst("ws://", "http://").toHttpUrlOrNull()
            ?: return false
        val target = url.toHttpUrlOrNull() ?: return false
        return server.scheme == target.scheme && server.host == target.host && server.port == target.port
    }

    private fun keyOf(config: ReceiverConfig): String =
        "${config.server}|${config.topic}|${config.token}|${config.encryptionKey}"

    private const val EVENT_MESSAGE = "message"
    private const val DEFAULT_SERVER = "https://ntfy.sh"
    private const val RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
    private val RETRY_MILLIS = longArrayOf(1_000, 2_000, 4_000, 8_000, 16_000, 30_000)
}
