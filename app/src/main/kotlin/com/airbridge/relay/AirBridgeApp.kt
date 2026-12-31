package com.airbridge.relay

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.i18n.AppLanguage
import com.airbridge.relay.data.AppDatabase
import kotlinx.coroutines.launch
import com.airbridge.relay.work.FlushScheduler

class AirBridgeApp : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        AppGraph.scope.launch {
            AppDatabase.get(this@AirBridgeApp).messageDao().trimHistory(AppGraph.settings.historyLimit)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) createChannels()
        FlushScheduler.periodic(this)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_STATUS,
                getString(R.string.channel_status),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.channel_status_desc)
                setShowBadge(false)
            }
        )

        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERT,
                "发送失败提醒",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "消息发不出去时提醒你检查后台放行"
            }
        )

        manager.deleteNotificationChannel("relay_inbox")
    }

    companion object {
        const val CHANNEL_STATUS = "relay_status"
        const val CHANNEL_ALERT = "relay_alert"
    }
}
