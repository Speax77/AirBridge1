package com.airbridge.relay.core

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.core.content.getSystemService
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.data.MessageEntity
import com.airbridge.relay.data.toEntity
import com.airbridge.relay.data.toEvent
import com.airbridge.relay.send.SendResult
import com.airbridge.relay.send.SenderRegistry
import com.airbridge.relay.util.Notify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object MessageQueue {
    const val MAX_ATTEMPTS = 5

    private const val BATCH_SIZE = 50
    private const val RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
    private val mutex = Mutex()
    private var lastCleanupAt = 0L

    suspend fun enqueue(context: Context, event: RelayEvent): Long = withContext(Dispatchers.IO) {
        AppDatabase.get(context).messageDao().insert(event.toEntity())
    }

    /**
     * 发送所有待发消息。返回 true 表示没有需要重试的消息。
     * 已成功的通道会记录在消息上，重试时只补发失败的通道，避免重复推送。
     */
    suspend fun flush(context: Context, testId: Long? = null, onlyMessageId: Long? = null): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dao = AppDatabase.get(context).messageDao()
            val settings = AppGraph.settings
            if (settings.receiverRole || settings.forwarding.paused || (!settings.listening && testId == null)) return@withLock true
            if (SenderRegistry.enabled(settings).isEmpty()) return@withLock true
            if (!hasNetwork(context)) return@withLock false
            // 新消息立即发送自己，积压由网络恢复、恢复监听和 WorkManager 退避任务补发。
            val testOnly = if (settings.listening) null else testId
            val requestedId = testOnly ?: onlyMessageId
            val throughId = requestedId ?: dao.lastPendingId()
            var afterId = requestedId?.minus(1) ?: 0L
            var stuckCount = 0
            var lastError: String? = null
            while (afterId < throughId) {
                val batch = dao.pending(afterId, throughId, requestedId, BATCH_SIZE)
                if (batch.isEmpty()) break
                messageLoop@ for (message in batch) {
                    currentCoroutineContext().ensureActive()
                    if (!hasNetwork(context)) return@withLock false
                    if (!canSend(message, testId, settings.listening, settings.forwarding.paused, settings.receiverRole)) return@withLock true
                    val event = message.toEvent()
                    if (!settings.forwarding.accepts(event)) {
                        dao.updateResult(message.id, MessageEntity.STATUS_FAILED, message.attempts,
                            "转发范围已变更，未继续发送", null, message.sentChannels)
                        continue@messageLoop
                    }
                    val senders = SenderRegistry.enabled(settings)
                    if (senders.isEmpty()) return@withLock true
                    val done = message.sentChannels.split(',').filter { it.isNotBlank() }.toMutableSet()
                    var error: String? = null
                    for (sender in senders.filter { it.id !in done }) {
                        if (!canSend(message, testId, settings.listening, settings.forwarding.paused, settings.receiverRole)) return@withLock true
                        if (!settings.forwarding.accepts(event)) {
                            dao.updateResult(message.id, MessageEntity.STATUS_FAILED, message.attempts,
                                "转发范围已变更，未继续发送", null, done.joinToString(","))
                            continue@messageLoop
                        }
                        val config = settings.channel(sender.id)
                        if (!config.enabled || !sender.isConfigured(config)) return@withLock true
                        val result = try {
                            sender.send(context, event, config)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            SendResult.Err(e.message ?: e.javaClass.simpleName)
                        }
                        when (result) {
                            is SendResult.Ok -> {
                                done += sender.id
                                dao.checkpointChannels(message.id, done.joinToString(","))
                            }
                            is SendResult.Err -> error = "${sender.displayName}: ${result.message}"
                        }
                    }

                    if (error != null && !hasNetwork(context)) return@withLock false
                    val attempts = message.attempts + 1
                    val channels = done.joinToString(",")
                    when {
                        senders.all { it.id in done } -> dao.updateResult(
                            message.id, MessageEntity.STATUS_SENT, attempts, null, System.currentTimeMillis(), channels
                        )
                        attempts >= MAX_ATTEMPTS -> dao.updateResult(
                            message.id, MessageEntity.STATUS_FAILED, attempts, error, null, channels
                        )
                        else -> {
                            dao.updateResult(message.id, MessageEntity.STATUS_PENDING, attempts, error, null, channels)
                            stuckCount++
                            lastError = error
                        }
                    }
                }
                afterId = batch.last().id
            }

            val now = System.currentTimeMillis()
            if (now - lastCleanupAt !in 0L until (60L * 60 * 1000)) {
                val cutoff = now - RETENTION_MILLIS
                dao.purge(cutoff)
                com.airbridge.relay.util.ImageStore.purgeDir(context, com.airbridge.relay.util.ImageStore.sendDir(context), cutoff)
                lastCleanupAt = now
            }
            val pending = dao.pendingCountNow()
            if (stuckCount > 0) Notify.stuck(context, pending.coerceAtLeast(stuckCount), lastError)
            else if (pending == 0) Notify.clear(context)
            testOnly != null || pending == 0
        }
    }

    @Suppress("DEPRECATION")
    private fun hasNetwork(context: Context): Boolean {
        val manager = context.getSystemService<ConnectivityManager>() ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.activeNetwork != null
        else manager.activeNetworkInfo?.isConnected == true
    }

    internal fun canSend(
        message: MessageEntity, testId: Long?, listening: Boolean, paused: Boolean, receiverRole: Boolean
    ): Boolean = !receiverRole && !paused &&
        (listening || (message.id == testId && message.type == EventType.TEST.wire))
}
