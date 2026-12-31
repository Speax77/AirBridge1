package com.airbridge.relay.collect

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.Relay
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Suppress("DEPRECATION")
object CallCollector {
    private val listeners = mutableMapOf<Int, Pair<TelephonyManager, PhoneStateListener>>()
    @Volatile private var hint: Hint? = null
    private data class Hint(val digits: String, val label: String, val time: Long)
    private val usedLogs = LinkedHashSet<Long>()

    // A dialer notification can enrich an event, but must never generate another push.
    fun noteLabel(text: String, time: Long) {
        val label = systemCallerLabel(text) ?: return
        val number = Regex("""(?:\+?\d[\d ()-]{4,}\d)""").find(text)?.value ?: return
        hint = Hint(callerDigits(number), label, time)
    }

    private fun labelFor(call: IncomingCall): String? = hint?.takeIf {
        it.digits == callerDigits(call.number) && it.time in (call.started - 1500)..(call.started + 5000)
    }?.label

    @Synchronized private fun claim(id: Long): Boolean {
        if (!usedLogs.add(id)) return false
        if (usedLogs.size > 32) usedLogs.remove(usedLogs.first())
        return true
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            stop()
            return
        }
        val manager = app.getSystemService<TelephonyManager>() ?: return
        val subscriptions = if (Build.VERSION.SDK_INT >= 24) runCatching {
            app.getSystemService<SubscriptionManager>()?.activeSubscriptionInfoList?.map { it.subscriptionId }
        }.getOrNull() else null
        val ids = subscriptions.orEmpty().ifEmpty { listOf(-1) }
        if (listeners.keys == ids.toSet()) return
        stop()
        for (id in ids) {
            val phone = if (Build.VERSION.SDK_INT >= 24 && id >= 0) manager.createForSubscriptionId(id) else manager
            val listener = object : PhoneStateListener() {
                private val session = CallSession()
                private var incoming: Job? = null

                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (listeners[id]?.second !== this) return
                    val now = System.currentTimeMillis()
                    when (state) {
                        TelephonyManager.CALL_STATE_RINGING -> {
                            val call = session.ring(phoneNumber, now) ?: return
                            incoming = AppGraph.scope.launch {
                                delay(250)
                                Relay.submit(app, CallDetails.event(app, call, false, labelFor(call), id))?.join()
                            }
                        }
                        TelephonyManager.CALL_STATE_OFFHOOK -> session.answer()
                        TelephonyManager.CALL_STATE_IDLE -> {
                            val call = session.end() ?: return
                            val first = incoming
                            AppGraph.scope.launch {
                                // ColorOS can write the call log after IDLE. No matching missed row means no second alert.
                                for (wait in listOf(650L, 1000L, 2000L)) {
                                    delay(wait)
                                    val log = CallDetails.missedId(app, call, now) ?: continue
                                    if (!claim(log)) break
                                    first?.join()
                                    Relay.submit(app, CallDetails.event(app, call, true, labelFor(call), id))
                                    break
                                }
                            }
                        }
                    }
                }
            }
            runCatching { phone.listen(listener, PhoneStateListener.LISTEN_CALL_STATE) }
                .onSuccess { listeners[id] = phone to listener }
        }
    }

    fun stop() {
        listeners.values.forEach { (manager, listener) ->
            runCatching { manager.listen(listener, PhoneStateListener.LISTEN_NONE) }
        }
        listeners.clear()
        hint = null
    }
}
