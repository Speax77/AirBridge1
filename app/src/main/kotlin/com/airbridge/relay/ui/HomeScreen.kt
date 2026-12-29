package com.airbridge.relay.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneForwarded
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.data.MessageEntity
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.MessageQueue
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.i18n.AppLanguage
import com.airbridge.relay.service.RelayService
import com.airbridge.relay.util.DeviceOem
import com.airbridge.relay.util.Perms
import kotlinx.coroutines.launch

enum class InfoTopic(val title: String, val body: String) {
    SERVICE(
        "前台服务",
        "通知栏里那条常驻通知就是它。它告诉系统这个 App 需要一直运行，锁屏后不会被立刻回收。"
    ),
    SMS(
        "短信权限",
        "用来接收系统短信广播，不需要把 Q 设为默认短信应用。"
    ),
    NOTIFICATION_LISTENER(
        "通知使用权",
        "读取其他 App 的通知，同时也是系统电话应用不给号码时的备用来源。"
    ),
    POST_NOTIFICATIONS(
        "通知权限",
        "显示常驻通知"
    ),
    PHONE(
        "电话权限",
        if (com.airbridge.relay.telephony.CallForwardingManager.supportsUssd)
            "电话状态用来知道有电话打进来；通话记录用来读来电号码；拨打电话用来发指令设置呼叫转移。"
        else "电话状态用于检测来电，通话记录用于读取来电号码。"
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    revision: Long,
    active: Boolean = true,
    onNavigate: (Tab) -> Unit,
    onOpenCallForward: () -> Unit
) {
    val context = LocalContext.current
    val resumeTick = rememberResumeTick()
    var permissionTick by remember { mutableIntStateOf(0) }
    var guideRefreshTick by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf<InfoTopic?>(null) }
    var showCallOptions by rememberSaveable { mutableStateOf(false) }
    var showBackgroundGuide by remember { mutableStateOf(false) }

    val status = remember(resumeTick, revision + permissionTick + guideRefreshTick) { Perms.snapshot(context) }
    val state = rememberSetupState(status, revision)
    val serviceRunning by RelayService.running.collectAsStateWithLifecycle()
    val listening = remember(revision) { AppGraph.settings.listening }
    val forwarding = remember(revision) { AppGraph.settings.forwarding }
    var showNotificationApps by rememberSaveable { mutableStateOf(false) }
    var showForwardingReview by rememberSaveable { mutableStateOf(false) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    val callForward = remember(revision) { AppGraph.settings.callForward }
    val callForwardActive = remember(revision) { AppGraph.settings.callForwardActive }
    val callOptions = remember(revision) { AppGraph.settings.callDetailOptions }
    val pending by remember { AppDatabase.get(context).messageDao().pendingCount() }
        .collectAsStateWithLifecycle(initialValue = 0)

    val dao = remember { AppDatabase.get(context).messageDao() }
    val recent by remember(dao) { dao.recent(1) }.collectAsStateWithLifecycle(initialValue = null)
    val todayStart = remember(resumeTick) {
        java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val sentToday by remember(dao, todayStart) { dao.sentSince(todayStart) }.collectAsStateWithLifecycle(initialValue = 0)
    val particleStatus = when {
        !listening -> ParticleStatus.OFF
        forwarding.paused -> ParticleStatus.PAUSED
        !serviceRunning || !state.channelReady || recent?.firstOrNull()?.status == MessageEntity.STATUS_FAILED -> ParticleStatus.ERROR
        else -> ParticleStatus.NORMAL
    }

    // 权限弹窗的按钮在屏幕底部，弹窗切换的空隙里连点会落到下面的按钮上，
    // 所以请求进行中和刚结束的一小段时间不响应。
    var permissionInFlight by remember { mutableStateOf(false) }
    var guardUntil by remember { mutableLongStateOf(0L) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionTick++
        permissionInFlight = false
        guardUntil = System.currentTimeMillis() + PERMISSION_COOLDOWN_MILLIS
    }

    fun requestPermissions(permissions: Array<String>) {
        if (permissionInFlight || System.currentTimeMillis() < guardUntil) {
            Toast.makeText(
                context,
                AppLanguage.translate("权限弹窗正在处理中，请稍候"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        permissionInFlight = true
        launcher.launch(permissions)
    }

    fun startListening() {
        if (AppGraph.settings.forwarding.requiresReview) {
            showForwardingReview = true
            return
        }
        AppGraph.settings.setListening(true)
        AppGraph.settings.updateForwarding { it.copy(paused = false) }
        runCatching { RelayService.start(context) }
        AppGraph.scope.launch { MessageQueue.flush(context) }
    }

    fun stopListening() {
        AppGraph.settings.setListening(false)
        runCatching { RelayService.stop(context) }
    }

    val heading = when {
        forwarding.requiresReview -> "待确认转发"
        !listening -> "已关闭监听"
        !serviceRunning -> "服务未启动"
        forwarding.paused -> "已暂停"
        else -> "正在监听"
    }
    val (bgDone, bgTotal) = remember(status, revision) {
        backgroundGuideProgress(status, AppGraph.settings.backgroundConfirmed)
    }
    val height = LocalConfiguration.current.screenHeightDp
    val ok = buildList {
        add(serviceRunning)
        add(status.sms)
        add(status.notificationListener)
        add(status.phone && status.callLog && status.callPhone)
        if (android.os.Build.VERSION.SDK_INT >= 33) add(status.postNotifications)
    }

    SignalList(
        modifier = Modifier.fillMaxSize(),
        bottom = 10.dp
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ParticleSphere(
                    status = particleStatus,
                    modifier = Modifier.size(224.dp),
                    messageId = recent?.let { it.firstOrNull()?.id ?: 0L } ?: -1L,
                    active = active
                )
                Spacer(Modifier.height(12.dp))
                AnimatedContent(targetState = heading, transitionSpec = {
                    (fadeIn(tween(170, 70)) + slideInVertically(tween(250)) { it / 4 }) togetherWith
                        (fadeOut(tween(95)) + slideOutVertically(tween(140)) { -it / 5 })
                }, label = "status") { value ->
                    Text(value, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                }
                if (forwarding.requiresReview) {
                    Text("新版已移除旧筛选设置，监听暂停。请核对下方转发类型与通知来源后再开启。",
                        style = MaterialTheme.typography.bodySmall, color = mutedTextColor(),
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                }
                if (!state.channelReady) {
                    Row(
                        Modifier.pressFade { onNavigate(Tab.CHANNELS) }
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("配置推送通道", color = accentColor(), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.ChevronRight, null, tint = accentColor(), modifier = Modifier.size(17.dp))
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(sentToday.toString(), style = MaterialTheme.typography.titleLarge)
                        Text("今日转发", style = MaterialTheme.typography.labelSmall, color = mutedTextColor())
                    }
                    Column(
                        modifier = Modifier.pressFade { onNavigate(Tab.LOGS) }.padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(pending.toString(), style = MaterialTheme.typography.titleLarge)
                        Text("待发送", style = MaterialTheme.typography.labelSmall, color = mutedTextColor())
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        !listening -> GlassButton(if (forwarding.requiresReview) "确认并开启" else "开启监听", ::startListening, Modifier.weight(1f), icon = Icons.Rounded.PowerSettingsNew)
                        !serviceRunning -> GlassButton("启动服务", ::startListening, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
                        forwarding.paused -> GlassButton("恢复转发", {
                            AppGraph.settings.updateForwarding { it.copy(paused = false) }
                            AppGraph.scope.launch { MessageQueue.flush(context) }
                        }, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
                        else -> GlassButton("暂停转发", {
                            AppGraph.settings.updateForwarding { it.copy(paused = true) }
                        }, Modifier.weight(1f), icon = Icons.Rounded.Pause)
                    }
                    if (listening) GlassButton("关闭监听", ::stopListening, Modifier.weight(1f), primary = false,
                        icon = Icons.Rounded.PowerSettingsNew)
                }
            }
        }
        item {
            Spacer(Modifier.height(if (height < 735) 21.dp else 32.dp))
            Row(Modifier.fillMaxWidth()) {
                ForwardToggle(Icons.Outlined.Sms, "短信", forwarding.smsEnabled, Modifier.weight(1f)) { on ->
                    AppGraph.settings.updateForwarding { it.copy(smsEnabled = on) }
                }
                ForwardToggle(Icons.Outlined.Notifications, "通知", forwarding.notificationEnabled, Modifier.weight(1f)) { on ->
                    AppGraph.settings.updateForwarding { it.copy(notificationEnabled = on) }
                    if (on && forwarding.notificationPackages.isEmpty()) showNotificationApps = true
                }
                ForwardToggle(Icons.Outlined.Call, "来电", forwarding.callEnabled, Modifier.weight(1f)) { on ->
                    AppGraph.settings.updateForwarding { it.copy(callEnabled = on) }
                }
            }
            Spacer(Modifier.height(if (height < 735) 15.dp else 27.dp))
        }
        item {
            ActionLine(Icons.Outlined.Apps, "通知来源", "已选 ${forwarding.notificationPackages.size}") {
                showNotificationApps = true
            }
            ActionLine(Icons.Outlined.MonitorHeart, "运行状况", "${ok.count { it }} / ${ok.size}") { diagnostics = true }
            ActionLine(Icons.Outlined.Shield, when {
                listening && !serviceRunning && DeviceOem.isHuaweiLike -> "鸿蒙服务可能被回收"
                listening && !serviceRunning -> "后台服务未运行"
                else -> "后台放行"
            }, "$bgDone / $bgTotal") { showBackgroundGuide = true }
            ActionLine(Icons.Outlined.PhoneForwarded, "呼叫转移", when {
                callForwardActive -> "已开通"
                callForward.targetNumber.isNotBlank() -> "已配置"
                else -> "未设置"
            }, onOpenCallForward)
            val count = with(callOptions) { listOf(showArea, showTime, showRingDuration, showContact, showViaNumber, showForwarded).count { it } }
            ActionLine(Icons.Outlined.PhoneInTalk, "来电通知内容", "$count / 6") { showCallOptions = true }
        }
    }

    if (showNotificationApps) {
        NotificationAppsSheet(revision) { showNotificationApps = false }
    }

    if (showForwardingReview) {
        val sources = buildList {
            if (forwarding.smsEnabled) add("短信")
            if (forwarding.notificationEnabled && forwarding.notificationPackages.isNotEmpty()) {
                add("通知（已选 ${forwarding.notificationPackages.size} 个 App）")
            }
            if (forwarding.callEnabled) add("来电")
        }.joinToString("、").ifEmpty { "无" }
        AlertDialog(
            onDismissRequest = { showForwardingReview = false },
            title = { Text("确认转发范围") },
            text = { Text("即将开启：$sources。消息将发送至已启用的推送通道，旧关键词和免打扰设置不再生效。") },
            confirmButton = {
                TextButton(onClick = {
                    showForwardingReview = false
                    AppGraph.settings.confirmForwardingScope()
                    startListening()
                }) { Text("确认开启") }
            },
            dismissButton = { TextButton(onClick = { showForwardingReview = false }) { Text("返回检查") } }
        )
    }

    if (diagnostics) {
        ModalBottomSheet(
            scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .23f),
            dragHandle = { SheetHandle() }, onDismissRequest = { diagnostics = false }, containerColor = sheetColor(), shape = SheetShape,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(signalSheetModifier().fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
                Text("运行状况", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                if (!state.done(SetupStep.PERMISSIONS)) {
                    GlassButton(if (permissionInFlight) "等待中" else "一键授予", { requestPermissions(ALL_PERMISSIONS) },
                        Modifier.fillMaxWidth(), enabled = !permissionInFlight, icon = Icons.Outlined.Shield)
                    Spacer(Modifier.height(8.dp))
                }
                StatusRow(Icons.Outlined.PlayCircle, "前台服务", serviceRunning, if (listening) "启动" else "开启",
                    { info = InfoTopic.SERVICE }, ::startListening)
                StatusRow(Icons.Outlined.Sms, "短信权限", status.sms, "授予",
                    { info = InfoTopic.SMS }, { requestPermissions(arrayOf(Manifest.permission.RECEIVE_SMS)) })
                StatusRow(Icons.Outlined.Notifications, "通知使用权", status.notificationListener, "开启",
                    { info = InfoTopic.NOTIFICATION_LISTENER }, { Perms.openNotificationListenerSettings(context) })
                StatusRow(Icons.Outlined.Call, "电话权限", status.phone && status.callLog && status.callPhone, "授予",
                    { info = InfoTopic.PHONE }, { requestPermissions(ALL_PERMISSIONS) })
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    StatusRow(Icons.Outlined.NotificationsActive, "通知权限", status.postNotifications, "授予",
                        { info = InfoTopic.POST_NOTIFICATIONS }, { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) })
                }
            }
        }
    }

    info?.let { topic -> InfoSheet(topic.title, topic.body) { info = null } }

    if (showCallOptions) {
        CallDetailOptionsSheet(revision) { showCallOptions = false }
    }

    if (showBackgroundGuide) {
        BackgroundGuideSheet(
            onDismiss = { showBackgroundGuide = false },
            onPermissionChanged = { guideRefreshTick++ }
        )
    }
}

@Composable
private fun ForwardToggle(icon: ImageVector, label: String, checked: Boolean, modifier: Modifier, onToggle: (Boolean) -> Unit) {
    RoundToggle(icon, label, checked, onToggle, modifier.semantics(mergeDescendants = true) {
        role = Role.Switch
        toggleableState = ToggleableState(checked)
    })
}

@Composable
private fun StatusRow(
    icon: ImageVector,
    title: String,
    ok: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    onAction: () -> Unit
) {
    SurfaceRow(onClick = onClick) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (ok) mutedTextColor() else SystemOrange,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(13.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (ok) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = "正常",
                tint = SystemGreen,
                modifier = Modifier
                    .size(19.dp)
                    .padding(end = 1.dp)
            )
        } else {
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .bounceClick(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

private const val PERMISSION_COOLDOWN_MILLIS = 1_500L
