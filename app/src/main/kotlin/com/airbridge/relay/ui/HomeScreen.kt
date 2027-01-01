package com.airbridge.relay.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.core.content.PermissionChecker
import com.airbridge.relay.collect.SmsReceiver
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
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
internal fun ToggleLine(icon: ImageVector, title: String, on: Boolean, inspect: (() -> Unit)? = null, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (on) Color(0xFF0A84FF) else mutedTextColor())
        val label = Modifier.weight(1f).padding(start = 14.dp)
        Text(title, if (inspect == null) label else label.pressFade(onClick = inspect).padding(vertical = 12.dp),
            style = MaterialTheme.typography.bodyLarge)
        if (inspect != null) Icon(Icons.Outlined.Info, "短信接收检查", Modifier
            .pressFade(onClick = inspect).padding(12.dp).size(18.dp), tint = mutedTextColor())
        GlassSwitch(on, change)
    }
}

@Composable
internal fun HomeScreen(revision: Long, visible: Boolean, select: (Tab) -> Unit) {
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
    var checkSms by remember { mutableStateOf(false) }
    if (checkSms) {
        val registered by RelayService.smsRegistered.collectAsStateWithLifecycle()
        val last by SmsReceiver.lastReceipt.collectAsStateWithLifecycle()
        val allowed = remember(resume, refresh) {
            PermissionChecker.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
                PermissionChecker.PERMISSION_GRANTED
        }
        val status = when {
            !prefs.smsEnabled -> "短信转发已关闭"
            !allowed -> "系统未放行短信接收权限"
            !settings.listening || !running -> "监听未运行"
            prefs.paused -> "转发暂停，收到的短信将暂存"
            !registered -> "仅系统接收方式可用"
            else -> "短信权限已允许，监听已启动"
        }
        val receipt = last?.let {
            android.text.format.DateFormat.format("MM-dd HH:mm:ss", it.time).toString() + "  " + it.result
        } ?: "本次运行还未收到系统交给 Echo 的短信"
        AlertDialog(onDismissRequest = { checkSms = false },
            title = { Text("短信接收检查") },
            text = { Text("$status\n\n$receipt") },
            confirmButton = { TextButton({ checkSms = false }) { Text("完成") } },
            dismissButton = { if (!allowed) TextButton({ Perms.openAppDetails(context) }) { Text("检查权限") } })
    }
    var pickApps by remember { mutableStateOf(false) }
    if (pickApps) NotificationAppsSheet(revision) { pickApps = false }
    val active = settings.listening && running
    val ready = settings.barkReady
    val scroll = rememberScrollState()
    val ringBottom = with(androidx.compose.ui.platform.LocalDensity.current) { 124.dp.toPx() }
    val ringVisible by remember(scroll, ringBottom) { derivedStateOf { scroll.value < ringBottom } }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        RelayIndicator(settings.listening, running, prefs.paused, visible && ringVisible,
            ready, settings.channel("bark").params["encrypt_key"], select)
        GlassCard(solid = true, padding = PaddingValues(18.dp)) {
            Row {
                listOf("今日转发" to sent, "待发送" to pending).forEachIndexed { index, (label, count) ->
                    if (index == 1) Box(Modifier.align(Alignment.CenterVertically).height(38.dp).width(1.dp)
                        .background(hairlineColor().copy(alpha = .65f)))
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
                }, Modifier.weight(1f), icon = if (prefs.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause)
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
                }, Modifier.weight(1f), primary = !active, icon = if (active) Icons.Outlined.PowerSettingsNew else null)
            }
        }
        GlassCard(solid = true, padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
            ToggleLine(Icons.Outlined.Sms, "短信", prefs.smsEnabled, inspect = { checkSms = true }) { on ->
                settings.updateForwarding { it.copy(smsEnabled = on) }
                if (on && !perms.sms) request.launch(arrayOf(Manifest.permission.RECEIVE_SMS))
            }
            HorizontalInset()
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
            HorizontalInset()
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

@Composable
private fun HorizontalInset() {
    Box(Modifier.fillMaxWidth().padding(start = 36.dp).height(.5.dp).background(hairlineColor()))
}
