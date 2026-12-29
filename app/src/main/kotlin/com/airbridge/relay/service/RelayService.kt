package com.airbridge.relay.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.airbridge.relay.AirBridgeApp
import com.airbridge.relay.MainActivity
import com.airbridge.relay.R
import com.airbridge.relay.collect.CallCollector
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.MessageQueue
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.receive.NtfyReceiver
import com.airbridge.relay.work.FlushScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 常驻前台服务：按设备角色监听，网络恢复时补发。 */
class RelayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val flushRequests = Channel<Unit>(Channel.CONFLATED)
    private var pendingCount = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    // 锁屏期间发不出去的消息，亮屏后立刻补发，不等下一轮定时任务
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON || intent?.action == Intent.ACTION_USER_PRESENT) {
                requestFlush()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // 先满足系统的前台服务启动时限，再订阅数据库与联网。
        if (!startForegroundCompat()) {
            stopSelf()
            return
        }
        setRunning(true)
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        watchNetwork()
        scope.launch {
            for (ignored in flushRequests) {
                if (AppGraph.settings.listening && !AppGraph.settings.receiverRole &&
                    !AppGraph.settings.forwarding.paused &&
                    AppDatabase.get(this@RelayService).messageDao().pendingCountNow() > 0) {
                    if (!MessageQueue.flush(this@RelayService)) FlushScheduler.backup(this@RelayService)
                }
            }
        }
        scope.launch {
            AppDatabase.get(this@RelayService).messageDao().pendingCount().collect { count ->
                if (pendingCount != count) {
                    pendingCount = count
                    updateNotification()
                }
            }
        }
        scope.launch {
            NtfyReceiver.state.collect {
                if (AppGraph.settings.receiverRole) updateNotification()
            }
        }
        scope.launch {
            val settings = AppGraph.settings
            settings.revision.map {
                listOf(settings.listening, settings.receiverRole, settings.forwarding.paused,
                    settings.forwarding.callEnabled, settings.receiver, settings.channels, settings.callForward.scheduleEnabled)
            }.distinctUntilChanged().collect {
                if (!settings.listening) {
                    FlushScheduler.cancel(this@RelayService)
                    stopSelf()
                } else {
                    applyMode()
                    FlushScheduler.periodic(this@RelayService)
                    requestFlush()
                    updateNotification()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!AppGraph.settings.listening || !isRunning()) {
            stopSelf()
            return START_NOT_STICKY
        }
        // 显式再次启动时重查权限；普通前后台切换不需要重建服务。
        applyMode()
        requestFlush()
        return START_STICKY
    }

    override fun onDestroy() {
        setRunning(false)
        scope.cancel()
        flushRequests.close()
        runCatching { unregisterReceiver(screenReceiver) }
        networkCallback?.let { callback ->
            runCatching { getSystemService<ConnectivityManager>()?.unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        CallCollector.stop(this)
        NtfyReceiver.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
        // 交给 START_STICKY、开机广播及 WorkManager；主动退出时不从 onDestroy 强行拉起。
    }

    private fun requestFlush() {
        flushRequests.trySend(Unit)
    }

    private fun watchNetwork() {
        val manager = getSystemService<ConnectivityManager>() ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                requestFlush()
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.registerDefaultNetworkCallback(callback)
            } else {
                manager.registerNetworkCallback(NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback)
            }
        }.onSuccess { networkCallback = callback }
    }

    private fun applyMode() {
        val settings = AppGraph.settings
        if (settings.receiverRole) {
            CallCollector.stop(this)
            if (settings.listening && settings.receiver.enabled) NtfyReceiver.apply(this) else NtfyReceiver.stop()
        } else {
            NtfyReceiver.stop()
            if (settings.listening && settings.forwarding.callEnabled) {
                CallCollector.start(this)
            } else CallCollector.stop(this)
        }
    }

    private fun startForegroundCompat(): Boolean = runCatching {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
    }.isSuccess

    private fun updateNotification() {
        if (isRunning()) getSystemService<NotificationManager>()?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (AppGraph.settings.receiverRole) {
            if (!AppGraph.settings.receiver.enabled) {
                getString(R.string.status_text_receive_off)
            } else when (NtfyReceiver.state.value) {
                is NtfyReceiver.State.Connected -> getString(R.string.status_text_receiving)
                is NtfyReceiver.State.Unconfigured ->
                    getString(R.string.status_text_receive_unconfigured)
                is NtfyReceiver.State.Connecting ->
                    getString(R.string.status_text_receive_connecting)
                else -> getString(R.string.status_text_receive_offline)
            }
        } else if (AppGraph.settings.forwarding.paused) {
            "转发已暂停"
        } else if (pendingCount > 0) {
            getString(R.string.status_text_pending, pendingCount)
        } else {
            getString(R.string.status_text_idle)
        }
        return NotificationCompat.Builder(this, AirBridgeApp.CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_relay)
            .setContentTitle(getString(R.string.status_title))
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001

        private val _running = MutableStateFlow(false)
        private var lastRecoveryRequest = -2_000L

        /** 服务是否在前台运行，状态页订阅这个值，启动/停止后立刻刷新。 */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        fun isRunning(): Boolean = _running.value

        private fun setRunning(value: Boolean) {
            _running.value = value
        }

        fun start(context: Context) {
            if (!AppGraph.settings.listening) return
            FlushScheduler.periodic(context)
            ContextCompat.startForegroundService(context, Intent(context, RelayService::class.java))
        }

        /**
         * 周期任务等后台入口调用：总开关开着但服务没在跑时，尽力把前台服务拉回来。
         * Android 12+ 后台启动前台服务可能被系统拒绝，这里静默放弃，不影响当前任务。
         */
        @Synchronized
        fun ensureRunning(context: Context) {
            if (!AppGraph.settings.listening || _running.value) return
            val now = SystemClock.elapsedRealtime()
            // 只合并已经被系统接受的自动拉起请求；被拒绝时仍允许前台立即重试。
            if (now - lastRecoveryRequest < 2_000L) return
            if (runCatching { start(context) }.isSuccess) lastRecoveryRequest = now
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RelayService::class.java))
            if (!AppGraph.settings.listening) FlushScheduler.cancel(context)
        }
    }
}
