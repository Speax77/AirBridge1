package com.airbridge.relay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.data.AppDatabase
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.vector.ImageVector
import com.airbridge.relay.collect.CallCollector
import com.airbridge.relay.service.RelayService
import com.airbridge.relay.util.Perms
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

@Composable
internal fun ToggleLine(icon: ImageVector, title: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (on) accentColor() else mutedTextColor())
        Text(title, Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
        GlassSwitch(on, change)
    }
}

@Composable
internal fun HomeScreen(revision: Long, select: (Tab) -> Unit) {
    val context = LocalContext.current
    val settings = AppGraph.settings
    val prefs = remember(revision) { settings.forwarding }
    val running by RelayService.running.collectAsStateWithLifecycle()
    val dao = remember { AppDatabase.get(context).messageDao() }
    val day by remember {
        flow {
            while (true) {
                val now = ZonedDateTime.now()
                emit(now.toLocalDate())
                delay(now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() - now.toInstant().toEpochMilli())
            }
        }
    }.collectAsStateWithLifecycle(LocalDate.now())
    val sent by remember(day) { dao.sentToday(day.toString()) }.collectAsStateWithLifecycle(0)
    val pending by remember { dao.pendingCount() }.collectAsStateWithLifecycle(0)
    val latest by remember { dao.recent(1) }.collectAsStateWithLifecycle(emptyList())
    val resume = rememberResumeTick()
    var refresh by remember { mutableIntStateOf(0) }
    val perms = remember(resume, refresh, revision) { Perms.snapshot(context) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
        if (settings.listening && settings.forwarding.callEnabled && RelayService.isRunning()) CallCollector.start(context)
    }
    val missing = buildList {
        if (prefs.smsEnabled && !perms.sms) add(Manifest.permission.RECEIVE_SMS)
        if (prefs.callEnabled) {
            if (!perms.phone) add(Manifest.permission.READ_PHONE_STATE)
            if (!perms.callLog) add(Manifest.permission.READ_CALL_LOG)
            if (!perms.contacts) add(Manifest.permission.READ_CONTACTS)
        }
        if (Build.VERSION.SDK_INT >= 33 && !perms.postNotifications) add(Manifest.permission.POST_NOTIFICATIONS)
    }
    var pickApps by remember { mutableStateOf(false) }
    if (pickApps) NotificationAppsSheet(revision) { pickApps = false }
    val active = settings.listening && running
    val key = settings.channel("bark").params["encrypt_key"]
    val ready = settings.barkReady
    val state = when {
        !settings.listening -> "监听已关闭"
        !running -> "服务未运行"
        prefs.paused -> "转发已暂停"
        else -> "正在监听"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(state, style = MaterialTheme.typography.displaySmall)
        Row(Modifier.pressFade { select(Tab.SETTINGS) }, verticalAlignment = Alignment.CenterVertically) {
            val status = when {
                !ready -> "配置 Bark"
                key == com.airbridge.relay.data.ChannelSecretStore.UNAVAILABLE -> "重新填写加密密钥"
                !key.isNullOrBlank() -> "Bark · 已加密"
                else -> "Bark · 已配置"
            }
            Text(status, color = accentColor())
            Icon(Icons.Outlined.ChevronRight, null, tint = accentColor())
        }
        GlassCard(solid = true, padding = PaddingValues(18.dp)) {
            Row {
                listOf("今日转发" to sent, "待发送" to pending).forEach { (label, count) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(count.toString(), style = MaterialTheme.typography.headlineMedium)
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = mutedTextColor())
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active) GlassButton(if (prefs.paused) "恢复转发" else "暂停转发", {
                    settings.updateForwarding { it.copy(paused = !it.paused) }
                }, Modifier.weight(1f))
                GlassButton(when {
                    active -> "关闭监听"
                    !ready -> "设置 Bark"
                    prefs.requiresReview -> "确认下方范围并开启"
                    else -> "开启监听"
                }, {
                    when {
                        active -> {
                            settings.setListening(false)
                            RelayService.stop(context)
                        }
                        !ready -> select(Tab.SETTINGS)
                        else -> {
                            settings.confirmForwardingScope()
                            settings.setListening(true)
                            RelayService.start(context)
                            if (missing.isNotEmpty()) request.launch(missing.toTypedArray())
                        }
                    }
                }, Modifier.weight(1f), primary = !active)
            }
        }
        GlassCard(solid = true, padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
            ToggleLine(Icons.Outlined.Sms, "短信", prefs.smsEnabled) { on ->
                settings.updateForwarding { it.copy(smsEnabled = on) }
                if (on && !perms.sms) request.launch(arrayOf(Manifest.permission.RECEIVE_SMS))
            }
            ToggleLine(Icons.Outlined.Notifications, "通知", prefs.notificationEnabled) { on ->
                settings.updateForwarding { it.copy(notificationEnabled = on) }
                if (on && prefs.notificationPackages.isEmpty()) pickApps = true
            }
            if (prefs.notificationEnabled) {
                ActionLine(Icons.Outlined.Apps, "选择应用", "${prefs.notificationPackages.size} 个") { pickApps = true }
                if (!perms.notificationListener) ActionLine(Icons.Outlined.NotificationsActive, "允许读取通知") {
                    Perms.openNotificationListenerSettings(context)
                }
            }
            ToggleLine(Icons.Outlined.Phone, "来电与未接", prefs.callEnabled) { on ->
                settings.updateForwarding { it.copy(callEnabled = on) }
                if (on && (!perms.phone || !perms.callLog || !perms.contacts)) request.launch(arrayOf(
                    Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS))
            }
            if (missing.isNotEmpty()) ActionLine(Icons.Outlined.LockOpen, "补充权限", "${missing.size} 项") {
                request.launch(missing.toTypedArray())
            }
        }
        latest.firstOrNull()?.let { row ->
            if (settings.historyLimit > 0) {
                Text("最近转发", style = MaterialTheme.typography.titleMedium)
                MessageRow(row) { select(Tab.LOGS) }
            }
        }
    }
}
