package com.airbridge.relay

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.i18n.AppLanguage
import com.airbridge.relay.service.RelayService
import com.airbridge.relay.transfer.TransferLink
import com.airbridge.relay.ui.AirBridgeTheme
import com.airbridge.relay.ui.MainScreen
import com.airbridge.relay.ui.ProvideSmoothBringIntoView
import com.airbridge.relay.util.Notify
import com.airbridge.relay.util.Recents

class MainActivity : ComponentActivity() {

    /** 点接收端通知进来时要打开的消息 id；Compose 消费后清空。 */
    private val focusReceivedId = mutableStateOf<Long?>(null)

    /** 通过 airbridge://transfer 深链进来时要连接的局域网传输；Compose 消费后清空。 */
    private val focusTransferLink = mutableStateOf<TransferLink?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        focusReceivedId.value = consumeReceivedId(intent)
        focusTransferLink.value = consumeTransferLink(intent)
        enableEdgeToEdge()
        setContent {
            ProvideSmoothBringIntoView {
                AirBridgeTheme {
                    MainScreen(
                        focusReceivedId = focusReceivedId.value,
                        onFocusConsumed = { focusReceivedId.value = null },
                        transferLink = focusTransferLink.value,
                        onTransferLinkConsumed = { focusTransferLink.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeReceivedId(intent)?.let { focusReceivedId.value = it }
        consumeTransferLink(intent)?.let { focusTransferLink.value = it }
    }

    /** 从启动 Intent 里取出消息 id 并移除，避免 Activity 重建时重复弹详情。 */
    private fun consumeReceivedId(intent: Intent?): Long? {
        val id = intent?.getLongExtra(Notify.EXTRA_RECEIVED_ID, -1L)?.takeIf { it > 0 } ?: return null
        intent.removeExtra(Notify.EXTRA_RECEIVED_ID)
        return id
    }

    /** 从 Intent 里取出 airbridge://transfer 深链并清掉，避免重建时重复连接。 */
    private fun consumeTransferLink(intent: Intent?): TransferLink? {
        val data = intent?.data ?: return null
        if (!data.scheme.equals("airbridge", ignoreCase = true)) return null
        val link = TransferLink.parse(data.toString()) ?: return null
        intent.data = null
        return link
    }

    override fun onResume() {
        super.onResume()
        // 每次回到前台都重新应用，任务被系统重建后也能保持「隐藏后台」状态
        Recents.apply(this, AppGraph.settings.hideFromRecents)
        RelayService.ensureRunning(this)
        if (Build.VERSION.SDK_INT >= 35) {
            window.setFrameRateBoostOnTouchEnabled(
                getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
            )
        }
    }
}
