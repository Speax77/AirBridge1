package com.airbridge.relay.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.airbridge.relay.core.AppGraph
import java.util.concurrent.TimeUnit

object FlushScheduler {

    private const val UNIQUE_ONCE = "airbridge_flush_once"
    private const val UNIQUE_PERIODIC = "airbridge_flush_periodic"
    private const val UNIQUE_CALL_FORWARD = "airbridge_call_forward"

    private val networkConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** 每条消息入队后都挂一个一次性任务，进程内立即发送失败时由它补发。 */
    fun backup(context: Context) {
        val settings = AppGraph.settings
        if (!settings.listening || settings.receiverRole || settings.forwarding.paused) return
        val request = OneTimeWorkRequestBuilder<SendWorker>()
            .setConstraints(networkConstraint)
            .setInitialDelay(30, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(UNIQUE_ONCE, ExistingWorkPolicy.KEEP, request)
    }

    /** 周期兜底：补发积压消息 + 按时间表开关呼叫转移。 */
    fun periodic(context: Context) {
        val settings = AppGraph.settings
        if (!settings.listening) {
            cancel(context)
            return
        }
        val manager = WorkManager.getInstance(context)
        val flush = PeriodicWorkRequestBuilder<SendWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .build()
        manager.enqueueUniquePeriodicWork(UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, flush)

        if (settings.receiverRole || !settings.callForward.scheduleEnabled ||
            !com.airbridge.relay.telephony.CallForwardingManager.supportsUssd) {
            manager.cancelUniqueWork(UNIQUE_CALL_FORWARD)
            return
        }
        val forward = PeriodicWorkRequestBuilder<CallForwardWorker>(15, TimeUnit.MINUTES).build()
        manager.enqueueUniquePeriodicWork(UNIQUE_CALL_FORWARD, ExistingPeriodicWorkPolicy.KEEP, forward)
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(UNIQUE_ONCE)
        manager.cancelUniqueWork(UNIQUE_PERIODIC)
        manager.cancelUniqueWork(UNIQUE_CALL_FORWARD)
    }
}
