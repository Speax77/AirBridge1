package com.airbridge.relay.core

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.core.content.getSystemService
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.data.MessageEntity
import com.airbridge.relay.data.toEntity
import com.airbridge.relay.data.toEvent
import com.airbridge.relay.send.SendResult
import com.airbridge.relay.send.BarkSender
import androidx.room.withTransaction
import java.time.LocalDate
import com.airbridge.relay.util.Notify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class SendActivity(val started: Long, val inFlight: Boolean, val failedAt: Long? = null)

object MessageQueue {
    private val activity = MutableStateFlow<SendActivity?>(null)
    internal val sendActivity = activity.asStateFlow()

    const val MAX_ATTEMPTS = 5

    private const val BATCH_SIZE = 50
    private val mutex = Mutex()
    private val sender = BarkSender()

    suspend fun enqueue(context: Context, event: RelayEvent): Long = withContext(Dispatchers.IO) {
        AppDatabase.get(context).messageDao().insert(event.toEntity())
    }

    suspend fun flush(context: Context, testId: Long? = null, onlyMessageId: Long? = null): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val db = AppDatabase.get(context)
            val dao = db.messageDao()
            val settings = AppGraph.settings
            if (settings.forwarding.paused || (!settings.listening && testId == null)) return@withLock true
            if (!settings.barkReady) return@withLock true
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
                for (message in batch) {
                    currentCoroutineContext().ensureActive()
                    if (!hasNetwork(context)) return@withLock false
                    if (!canSend(message, testId, settings.listening, settings.forwarding.paused)) return@withLock true
                    val event = message.toEvent()
                    val config = settings.channel("bark")
                    if (!settings.barkReady) return@withLock true
                    val eligible = settings.forwarding.accepts(event)
                    val result = when {
                        "bark" in message.sentChannels.split(',') -> SendResult.Ok
                        !eligible -> SendResult.Err("转发范围已变更")
                        else -> {
                            val start = SystemClock.elapsedRealtime()
                            activity.value = SendActivity(start, true)
                            val response = try {
                                sender.send(event, config)
                            } catch (e: CancellationException) {
                                activity.value = null
                                throw e
                            } catch (_: Exception) {
                                SendResult.Err("Bark 发送失败")
                            }
                            activity.value = SendActivity(start, false,
                                if (response is SendResult.Err) SystemClock.elapsedRealtime() else null)
                            response
                        }
                    }
                    if (eligible && result is SendResult.Err && !hasNetwork(context)) return@withLock false
                    val attempts = message.attempts + 1
                    val status = when {
                        result is SendResult.Ok -> MessageEntity.STATUS_SENT
                        !eligible || attempts >= MAX_ATTEMPTS -> MessageEntity.STATUS_FAILED
                        else -> MessageEntity.STATUS_PENDING
                    }
                    val error = (result as? SendResult.Err)?.message
                    db.withTransaction {
                        val sent = result is SendResult.Ok
                        dao.updateResult(message.id, status, attempts, error,
                            if (sent) System.currentTimeMillis() else null, if (sent) "bark" else message.sentChannels)
                        if (sent && event.type != EventType.TEST) {
                            val day = LocalDate.now().toString()
                            dao.forgetOtherDays(day)
                            dao.increment(day)
                        }
                        if (status != MessageEntity.STATUS_PENDING) dao.trimHistory(settings.historyLimit)
                    }
                    if (eligible && error != null) {
                        stuckCount++
                        lastError = error
                    }
                }
                afterId = batch.last().id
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
        message: MessageEntity, testId: Long?, listening: Boolean, paused: Boolean
    ): Boolean = !paused &&
        (listening || (message.id == testId && message.type == EventType.TEST.wire))
}
