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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import com.airbridge.relay.BuildConfig
import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import com.airbridge.relay.data.ChannelConfig
import com.airbridge.relay.data.ChannelSecretStore
import com.airbridge.relay.data.ThemeMode
import com.airbridge.relay.send.BarkSender
import com.airbridge.relay.send.ContentCipher
import com.airbridge.relay.send.SendResult
import com.airbridge.relay.util.DeviceOem
import com.airbridge.relay.util.Perms
import com.airbridge.relay.util.Recents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class BarkDraft(config: ChannelConfig) {
    var device by mutableStateOf(config.params["device_key"].orEmpty())
    var server by mutableStateOf(config.params["server"].orEmpty().ifBlank { BarkSender.DEFAULT_SERVER })
    var key by mutableStateOf(config.params["encrypt_key"].orEmpty())
    var encrypted by mutableStateOf(key.isNotBlank())
}

@Composable
internal fun SettingsScreen(revision: Long, draft: BarkDraft, home: () -> Unit) {
    val context = LocalContext.current
    val settings = AppGraph.settings
    val tick = rememberResumeTick()
    val perms = remember(tick) { Perms.snapshot(context) }
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf<String?>(null) }
    val theme = remember(revision) { settings.themeMode }
    fun save(test: Boolean) {
        val server = BarkSender.normalizeServer(draft.server)
        val device = BarkSender.extractKey(draft.device)
        val key = if (draft.encrypted) draft.key.trim() else ""
        result = when {
            device.isBlank() -> "请输入有效的 Device Key"
            server.toHttpUrlOrNull()?.isHttps != true -> "请填写 HTTPS 服务器地址"
            draft.encrypted && (key == ChannelSecretStore.UNAVAILABLE || !ContentCipher.validBarkKey(key)) ->
                "请填写与 Bark 一致的 16、24 或 32 字节密钥"
            else -> ""
        }
        if (result.isNotEmpty()) return
        val params = settings.channel("bark").params + mapOf("server" to server, "device_key" to device, "encrypt_key" to key)
        val config = ChannelConfig("bark", true, params)
        busy = true
        scope.launch {
            try {
                if (!withContext(Dispatchers.IO) { settings.updateChannel(config) }) {
                    result = "保存失败，请检查密钥"
                    return@launch
                }
                draft.device = device
                draft.server = server
                draft.key = key
                if (!test) {
                    home()
                    return@launch
                }
                val event = RelayEvent(EventType.TEST, "test", "Echo", "Bark 测试推送")
                result = when (val response = BarkSender().send(event, config)) {
                    SendResult.Ok -> "Bark 已接受，请在 iPhone 上确认"
                    is SendResult.Err -> response.message
                }
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("设置", style = MaterialTheme.typography.headlineMedium)
        GlassCard(solid = true, padding = PaddingValues(18.dp)) {
            Text("Bark", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            GlassTextField(draft.device, { draft.device = it; result = "" }, "Device Key", hint = "粘贴密钥或推送链接", secret = true)
            Spacer(Modifier.height(12.dp))
            GlassTextField(draft.server, { draft.server = it; result = "" }, "服务器", hint = BarkSender.DEFAULT_SERVER)
            ToggleLine(Icons.Outlined.Lock, "内容加密", draft.encrypted) { draft.encrypted = it; result = "" }
            if (draft.encrypted) EncryptionKeyField(draft.key, { draft.key = it; result = "" })
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("保存", { save(false) }, Modifier.weight(1f), enabled = !busy)
                GlassButton("保存并测试", { save(true) }, Modifier.weight(1f), enabled = !busy, primary = false)
            }
            if (result.isNotBlank() || busy) Text(if (busy) "处理中…" else result,
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = mutedTextColor())
        }
        GlassCard(solid = true, padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
            Text("后台运行", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
            ActionLine(Icons.Outlined.AdminPanelSettings, "应用权限", if (perms.backgroundRestricted) "后台受限" else "") {
                Perms.openAppDetails(context)
            }
            ActionLine(Icons.Outlined.BatteryFull, "电池优化", if (perms.ignoreBatteryOptimizations) "已放行" else "去放行") {
                if (perms.ignoreBatteryOptimizations) Perms.openBatteryOptimizationSettings(context)
                else Perms.requestIgnoreBatteryOptimizations(context)
            }
            ActionLine(Icons.Outlined.PowerSettingsNew, if (DeviceOem.isColorOs) "ColorOS 自启动" else "自启动") {
                Perms.openAutoStart(context)
            }
            if (!perms.notificationsEnabled) ActionLine(Icons.Outlined.Notifications, "允许常驻通知") {
                Perms.openAppNotificationSettings(context)
            }
            ToggleLine(Icons.Outlined.VisibilityOff, "隐藏最近任务", settings.hideFromRecents) {
                settings.setHideFromRecents(it)
                Recents.apply(context, it)
            }
        }
        GlassCard(solid = true, padding = PaddingValues(18.dp)) {
            Segment(listOf("跟随系统", "浅色", "深色"), theme.ordinal) { settings.updateThemeMode(ThemeMode.entries[it]) }
            ActionLine(Icons.Outlined.History, "保留记录", "${settings.historyLimit} 条") {
                limit = settings.historyLimit.toString()
            }
        }
        Text("Echo  ${BuildConfig.VERSION_NAME}", Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
    }
    limit?.let { raw ->
        val count = raw.toIntOrNull()
        AlertDialog(onDismissRequest = { limit = null }, title = { Text("保留最近记录") },
            text = {
                Column {
                    GlassTextField(raw, { if (it.length <= 3 && it.all(Char::isDigit)) limit = it }, "0–200 条",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (count != null && count < settings.historyLimit) Text("超出的旧记录将永久删除，待发送消息保留。", color = SystemOrange)
                }
            },
            confirmButton = { TextButton({
                settings.updateHistoryLimit(requireNotNull(count))
                AppGraph.scope.launch { AppDatabase.get(context).messageDao().trimHistory(settings.historyLimit) }
                limit = null
            }, enabled = count != null && count in 0..200) { Text("保存") } },
            dismissButton = { TextButton({ limit = null }) { Text("取消") } })
    }
}
