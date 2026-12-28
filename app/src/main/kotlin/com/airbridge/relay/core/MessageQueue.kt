package com.airbridge.relay.core

import android.content.Context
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

    suspend fun enqueue(context: Context, event: RelayEvent): Long = withContext(Dispatchers.IO) {
        AppDatabase.get(context).messageDao().insert(event.toEntity())
    }

    /**
     * 发送所有待发消息。返回 true 表示没有需要重试的消息。
     * 已成功的通道会记录在消息上，重试时只补发失败的通道，避免重复推送。
     */
    suspend fun flush(context: Context, testId: Long? = null): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dao = AppDatabase.get(context).messageDao()
            val settings = AppGraph.settings
            if (settings.receiverRole || settings.rules.paused || (!settings.listening && testId == null)) return@withLock true
            val testOnly = if (settings.listening) null else testId
            val throughId = dao.lastPendingId()
            var afterId = 0L
            var stuckCount = 0
            var lastError: String? = null
            while (afterId < throughId) {
                val batch = dao.pending(afterId, throughId, testOnly, BATCH_SIZE)
                if (batch.isEmpty()) break
                for (message in batch) {
                    currentCoroutineContext().ensureActive()
                    if (!canSend(message, testId)) return@withLock true
                    val senders = SenderRegistry.enabled(settings)
                    if (senders.isEmpty()) return@withLock true
                    val done = message.sentChannels.split(',').filter { it.isNotBlank() }.toMutableSet()
                    var error: String? = null
                    for (sender in senders.filter { it.id !in done }) {
                        if (!canSend(message, testId)) return@withLock true
                        val config = settings.channel(sender.id)
                        if (!config.enabled || !sender.isConfigured(config)) return@withLock true
                        val result = try {
                            sender.send(context, message.toEvent(), config)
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

            val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
            dao.purge(cutoff)
            com.airbridge.relay.util.ImageStore.purgeDir(context, com.airbridge.relay.util.ImageStore.sendDir(context), cutoff)
            if (stuckCount > 0) Notify.stuck(context, stuckCount, lastError)
            else if (dao.pendingCountNow() == 0) Notify.clear(context)
            testOnly != null || dao.pendingCountNow() == 0
        }
    }

    private fun canSend(message: MessageEntity, testId: Long?): Boolean {
        val settings = AppGraph.settings
        return !settings.receiverRole && !settings.rules.paused &&
            (settings.listening || (message.id == testId && message.type == EventType.TEST.wire))
    }
}
