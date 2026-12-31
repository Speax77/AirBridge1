package com.airbridge.relay.util

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.airbridge.relay.AirBridgeApp
import com.airbridge.relay.MainActivity
import com.airbridge.relay.R
object Notify {

    private const val ID_STUCK = 1002

    fun stuck(context: Context, pending: Int, error: String?) {
        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val detail = buildString {
            append("请检查网络和 Bark 配置。")
            if (!error.isNullOrBlank()) {
                append("\n\n最近一次错误：")
                append(error.take(160))
            }
        }
        val notification = NotificationCompat.Builder(context, AirBridgeApp.CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_relay)
            .setContentTitle("有 $pending 条消息没发出去")
            .setContentText("检查发送记录")
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        post(context, ID_STUCK, notification)
    }
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    fun clear(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(ID_STUCK) }
    }
}
