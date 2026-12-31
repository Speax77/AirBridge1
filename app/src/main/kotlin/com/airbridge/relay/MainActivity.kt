package com.airbridge.relay

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.i18n.AppLanguage
import com.airbridge.relay.service.RelayService
import com.airbridge.relay.ui.AirBridgeTheme
import com.airbridge.relay.ui.MainScreen
import com.airbridge.relay.ui.ProvideSmoothBringIntoView
import com.airbridge.relay.util.Recents

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProvideSmoothBringIntoView {
                AirBridgeTheme {
                    androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                        MainScreen()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 每次回到前台都重新应用，任务被系统重建后也能保持「隐藏后台」状态
        Recents.apply(this, AppGraph.settings.hideFromRecents)
        RelayService.ensureRunning(this)
        if (RelayService.isRunning() && AppGraph.settings.listening && AppGraph.settings.forwarding.callEnabled) {
            com.airbridge.relay.collect.CallCollector.start(this)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            window.setFrameRateBoostOnTouchEnabled(
                getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
            )
        }
    }
}
