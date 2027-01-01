package com.airbridge.relay.collect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Telephony
import androidx.core.content.getSystemService
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.Relay
import com.airbridge.relay.core.RelayEvent
import com.airbridge.relay.core.VerificationCode
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 接收系统短信广播（不需要成为默认短信应用）。 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val settings = AppGraph.settings
        if (!settings.listening || !settings.forwarding.smsEnabled) return
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECEIVE_SMS)
            != PackageManager.PERMISSION_GRANTED) return
        val received = System.currentTimeMillis()
        val event = try {
            parseEvent(intent)
        } catch (e: Exception) {
            null
        }
        if (event == null) {
            _lastReceipt.value = Receipt(received, "已收到，无法解析短信")
            return
        }

        // 锁屏时进程可能只是被这条广播临时拉起来的，onReceive 一返回就可能被回收，
        // 发送还没完成就断了。用 goAsync 把进程留住，并且持一个短时唤醒锁，
        // 避免 CPU 在深睡状态下还没发完请求就休眠（尤其华为等 ROM 锁屏断网/冻结时）。
        val pendingResult = goAsync()
        val wakeLock = if (settings.forwarding.paused) null else acquireWakeLock(context)
        val job = try {
            Relay.submit(context, event) { queued ->
                _lastReceipt.value = Receipt(received, if (queued) "已收到并加入发送队列" else "已收到，写入队列失败")
            }
        } catch (e: Exception) {
            _lastReceipt.value = Receipt(received, "已收到，提交失败")
            null
        }
        if (job == null) {
            wakeLock?.let { runCatching { it.release() } }
            pendingResult.finish()
            return
        }
        AppGraph.scope.launch {
            try {
                withTimeoutOrNull(HOLD_MILLIS) { job.join() }
            } finally {
                wakeLock?.let { runCatching { it.release() } }
                pendingResult.finish()
            }
        }
    }

    private fun acquireWakeLock(context: Context): PowerManager.WakeLock? {
        val pm = context.getSystemService<PowerManager>() ?: return null
        return runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Echo:sms-forward").apply {
                setReferenceCounted(false)
                acquire(HOLD_MILLIS + 2_000L)
            }
        }.getOrNull()
    }

    internal fun parseEvent(intent: Intent): RelayEvent? {
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return null
        if (messages.isEmpty()) return null

        val sender = messages.first().displayOriginatingAddress
            ?: messages.first().originatingAddress
            ?: "未知号码"
        val body = messages.joinToString("") { it.displayMessageBody?.takeIf(String::isNotBlank) ?: it.messageBody.orEmpty() }
        if (body.isBlank()) return null

        val slot = intent.getIntExtra("subscription", -1)
            .takeIf { it >= 0 }
            ?: intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", -1)
        val timestamp = messages.maxOf { it.timestampMillis }
        val code = VerificationCode.extract(body)
        val title = if (code != null) "验证码 $code · $sender" else "短信 · $sender"
        return RelayEvent(EventType.SMS, sender, title, body, code, slot, timestamp)
    }

    internal data class Receipt(val time: Long, val result: String)

    companion object {
        private val _lastReceipt = MutableStateFlow<Receipt?>(null)
        internal val lastReceipt = _lastReceipt.asStateFlow()
        private const val HOLD_MILLIS = 8_000L
    }
}
