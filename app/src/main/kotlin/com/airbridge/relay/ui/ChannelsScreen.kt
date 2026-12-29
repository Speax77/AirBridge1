package com.airbridge.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.core.MessageQueue
import com.airbridge.relay.data.ChannelConfig
import com.airbridge.relay.data.ChannelSecretStore
import com.airbridge.relay.send.BarkSender
import com.airbridge.relay.send.ContentCipher
import com.airbridge.relay.send.NtfyTopic
import com.airbridge.relay.send.ParamInput
import com.airbridge.relay.send.ParamKind
import com.airbridge.relay.send.SendResult
import com.airbridge.relay.send.Sender
import com.airbridge.relay.send.SenderRegistry
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
fun ChannelsScreen(revision: Long) {
    var editing by remember { mutableStateOf<Sender?>(null) }
    var autoEnable by remember { mutableStateOf(false) }

    SignalList(
        modifier = Modifier.fillMaxSize(),
        bottom = 14.dp
    ) {
        val all = SenderRegistry.all()
        val active = SenderRegistry.enabled(AppGraph.settings)
        val direct = listOf("bark", "ntfy", "desktop")
        val sorted = all.sortedBy { direct.indexOf(it.id).let { n -> if (n == -1) 10 else n } }
        item {
            PageHeader("通道") {
                Text("${active.size}  /  ${all.size}", style = MaterialTheme.typography.labelMedium, color = mutedTextColor())
            }
            Spacer(Modifier.height(20.dp))
        }
        val groups = listOf(
            "设备" to sorted.filter { it.id in direct },
            "其他通道" to sorted.filter { it.id !in direct }
        )
        groups.forEach { (label, senders) ->
            item {
                SectionCaption(label, Modifier.padding(top = 10.dp, bottom = 6.dp))
            }
            senders.forEach { sender ->
                item(key = sender.id) {
                    val config = remember(revision) { AppGraph.settings.channel(sender.id) }
                    ChannelRow(sender, config, onClick = { autoEnable = false; editing = sender }, onToggle = { on ->
                        if (on) {
                            autoEnable = true
                            editing = sender
                        } else {
                            if (!AppGraph.settings.updateChannel(config.copy(enabled = false))) {
                                autoEnable = false
                                editing = sender
                            }
                        }
                    })
                }
            }
        }
    }

    editing?.let { sender ->
        ChannelSheet(sender, revision, autoEnable = autoEnable) { editing = null }
    }
}

/** 通道行：线型图标 + 名字和状态 + 开关，整行可点进配置。 */
@Composable
private fun ChannelRow(
    sender: Sender,
    config: ChannelConfig,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 63.dp).rowPress(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(
            senderIcon(sender.id),
            contentDescription = null,
            tint = if (config.enabled) accentColor() else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sender.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (sender.isEncrypted(config)) {
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (config.params.values.contains(ChannelSecretStore.UNAVAILABLE)) SystemOrange else mutedTextColor(),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (config.enabled || sender.isConfigured(config)) {
                Text(when {
                    !sender.isConfigured(config) -> "未配置"
                    config.enabled -> "已启用"
                    else -> "已关闭"
                }, style = MaterialTheme.typography.bodySmall,
                    color = if (config.enabled && !sender.isConfigured(config)) SystemOrange else mutedTextColor())
            }
        }
        GlassSwitch(checked = config.enabled, onCheckedChange = onToggle)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelSheet(
    sender: Sender,
    revision: Long,
    autoEnable: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initial = remember(revision) { AppGraph.settings.channel(sender.id) }

    var enabled by remember { mutableStateOf(initial.enabled || autoEnable) }
    val values = remember {
        mutableStateMapOf<String, String>().apply {
            sender.params().forEach { spec ->
                if (spec.defaultValue.isNotEmpty()) put(spec.key, spec.defaultValue)
            }
            putAll(initial.params)
        }
    }
    val supportsEncryption = sender.id in setOf("bark", "ntfy", "webhook")
    var encryptionEnabled by remember { mutableStateOf(supportsEncryption && initial.params["encrypt_key"].orEmpty().isNotBlank()) }
    var encryptionKey by remember { mutableStateOf(initial.params["encrypt_key"].orEmpty()) }
    var testing by remember { mutableStateOf(false) }
    var resultOk by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var extractedNote by remember { mutableStateOf<String?>(null) }

    fun currentConfig(): ChannelConfig {
        val params = values.mapValues { (paramKey, value) -> sender.normalize(paramKey, value) }
        // 清洗过的值回填到输入框，让用户看到实际存的是什么
        val changed = params.filter { (paramKey, value) -> value != values[paramKey] }
        if (changed.isNotEmpty()) {
            // 只去掉首尾空格时不弹「已取出」提示，避免加密密钥等普通字段被误报成提取成功
            val noteKey = changed.keys.firstOrNull { key ->
                params.getValue(key) != values[key].orEmpty().trim()
            }
            values.putAll(changed)
            extractedNote = noteKey?.let { key ->
                sender.params().firstOrNull { it.key == key }?.label
                    ?.let { "已从粘贴的内容里取出「$it」" }
            }
        }
        val finalParams = if (supportsEncryption) {
            if (encryptionEnabled) (params - "encrypt_key") + ("encrypt_key" to encryptionKey.trim())
            else params - "encrypt_key"
        } else params
        return ChannelConfig(sender.id, enabled, finalParams)
    }

    fun validate(config: ChannelConfig): Boolean {
        val error = when {
            supportsEncryption && encryptionEnabled && android.os.Build.VERSION.SDK_INT < 23 ->
                "此 Android 版本不能安全存储内容密钥（需 Android 6.0+）"
            supportsEncryption && encryptionEnabled &&
                !(if (sender.id == "bark") ContentCipher.validBarkKey(encryptionKey.trim()) else ContentCipher.validKey(encryptionKey.trim())) ->
                "加密密钥无效，请重新填写或生成密钥"
            sender.id == "email" && config.params["security"].orEmpty().ifBlank { "ssl" } !in setOf("ssl", "starttls") ->
                "请选择 SSL/TLS 或 STARTTLS"
            else -> null
        }
        if (error != null) {
            message = error
            resultOk = false
        }
        return error == null
    }

    val guide = remember(sender) { sender.guide() }
    val tip = remember(sender) { sender.tip() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .23f),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor(),
        shape = SheetShape,
        dragHandle = { SheetHandle() }
    ) {
        Column(
            signalSheetModifier()
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.revealOnEnter(0)
            ) {
                Icon(
                    senderIcon(sender.id),
                    contentDescription = null,
                    tint = accentColor(),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(sender.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        sender.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            if (guide.isNotEmpty()) HelpSteps("怎么配置", guide, tip)
            Spacer(Modifier.height(12.dp))
            if (sender.id == "desktop") {
                DesktopPairingCard(
                    params = values.toMap(),
                    onPaired = { paired ->
                        if (AppGraph.settings.updateChannel(ChannelConfig(sender.id, true, paired))) {
                            values.clear()
                            values.putAll(paired)
                            enabled = true
                            extractedNote = null
                            message = "配对成功，可以发送测试了"
                            resultOk = true
                        } else {
                            resultOk = false
                            message = "配对密钥安全存储失败，未保存"
                        }
                    }
                )
            } else {
                sender.params().filterNot { sender.id == "email" && it.key == "security" }.forEach { spec ->
                    if (spec.kind == ParamKind.SWITCH) {
                        val checked = values[spec.key].orEmpty().let { it.isEmpty() || it == "1" }
                        ParamSwitchField(
                            label = spec.label,
                            hint = spec.hint,
                            checked = checked,
                            onCheckedChange = { values[spec.key] = if (it) "1" else "0" }
                        )
                        Spacer(Modifier.height(12.dp))
                    } else {
                        GlassTextField(
                            value = values[spec.key].orEmpty(),
                            onValueChange = { raw ->
                                // 输入过程中不动，保存或测试时才清洗；Topic 这类参数在输入时就挡住非法字符
                                extractedNote = null
                                values[spec.key] = when (spec.input) {
                                    ParamInput.TOPIC -> NtfyTopic.filterInput(raw)
                                    ParamInput.NUMBER -> raw.filter { it.isDigit() }.take(9)
                                    null -> raw
                                }
                            },
                            label = if (spec.required) spec.label else "${spec.label}（可选）",
                            hint = spec.hint,
                            secret = spec.secret,
                            keyboardOptions = if (spec.input == ParamInput.NUMBER) {
                                KeyboardOptions(keyboardType = KeyboardType.Number)
                            } else {
                                KeyboardOptions.Default
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            SectionCaption("加密设置")
            Spacer(Modifier.height(8.dp))
            val transport = when (sender.id) {
                "email" -> "TLS（邮件服务器可阅读内容）"
                "desktop", "webhook" -> "HTTPS"
                "bark" -> if (BarkSender.normalizeServer(values["server"].orEmpty()).toHttpUrlOrNull()?.isHttps == true) "HTTPS" else "HTTP（未加密）"
                else -> if (values["server"].orEmpty().ifBlank { "https://ntfy.sh" }.toHttpUrlOrNull()?.isHttps == true) "HTTPS" else "HTTP / 地址待核对"
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("传输安全", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(transport, style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
            }
            Spacer(Modifier.height(12.dp))
            when {
                supportsEncryption -> {
                    ParamSwitchField("内容加密", if (encryptionEnabled) "接收端须配置相同密钥" else "关闭时服务端可读取消息内容",
                        encryptionEnabled, { encryptionEnabled = it; message = null })
                    if (encryptionEnabled) {
                        val details = when (sender.id) {
                            "bark" -> "Bark 客户端选择 AES256 / GCM（或与现有密钥位数一致）。"
                            "ntfy" -> "AES-256-GCM，仅 Q 接收端支持；两台设备使用相同密钥。"
                            else -> "AES-256-GCM，目标服务须支持 Q v1 加密信封。"
                        }
                        Text(details, style = MaterialTheme.typography.bodySmall, color = mutedTextColor(),
                            modifier = Modifier.padding(vertical = 8.dp))
                        EncryptionKeyField(encryptionKey, { encryptionKey = it; message = null }, bark = sender.id == "bark")
                    }
                }
                sender.id == "desktop" -> {
                    Text("内容加密 · AES-256-GCM（扫码配对）", color = mutedTextColor(), style = MaterialTheme.typography.bodyMedium)
                }
                sender.id == "email" -> {
                    Text("SMTP TLS 方式", style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ssl" to "SSL/TLS", "starttls" to "STARTTLS").forEach { (key, label) ->
                            GlassButton(label, { values["security"] = key; message = null }, modifier = Modifier.weight(1f),
                                primary = values["security"].orEmpty().ifBlank { "ssl" } == key)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            extractedNote?.let { note ->
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.revealOnEnter(3)
            ) {
                GlassSwitch(checked = enabled, onCheckedChange = { enabled = it })
                Spacer(Modifier.width(10.dp))
                Text("启用这个通道", style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.revealOnEnter(4)
            ) {
                GlassButton(
                    text = "保存",
                    onClick = {
                        val config = currentConfig()
                        if (!validate(config)) return@GlassButton
                        if (!AppGraph.settings.updateChannel(config)) {
                            resultOk = false
                            message = "安全存储失败，设置未保存"
                            return@GlassButton
                        }
                        AppGraph.scope.launch { MessageQueue.flush(context.applicationContext) }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Check
                )
                GlassButton(
                    text = if (testing) "发送中…" else "测试",
                    onClick = {
                        val config = currentConfig()
                        if (!validate(config)) return@GlassButton
                        testing = true
                        message = null
                        scope.launch {
                            val result = runCatching { sender.send(context, testEvent(), config) }
                                .getOrElse { SendResult.Err("发送失败，请检查通道设置") }
                            testing = false
                            resultOk = result is SendResult.Ok
                            if (result is SendResult.Ok) {
                                // 测试成功后直接保存并启用，避免用户以为已生效却忘了点保存
                                if (AppGraph.settings.updateChannel(config.copy(enabled = true))) {
                                    enabled = true
                                    AppGraph.scope.launch { MessageQueue.flush(context.applicationContext) }
                                    message = if (sender.isEncrypted(config)) "服务端已接受测试，设置已保存；请确认接收端能够解密。"
                                        else "测试发送成功，已保存并启用这个通道"
                                } else {
                                    resultOk = false
                                    message = "测试已发送，但安全存储失败，设置未保存"
                                }
                            } else {
                                message = "测试失败：${(result as SendResult.Err).message}"
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !testing,
                    primary = false,
                    icon = Icons.Rounded.Bolt
                )
            }

            message?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (resultOk) SystemGreen else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun senderIcon(id: String): ImageVector = when (id) {
    "bark" -> Icons.Outlined.Notifications
    "ntfy" -> Icons.Outlined.Sensors
    "desktop" -> Icons.Outlined.Computer
    "email" -> Icons.Outlined.Mail
    else -> Icons.Outlined.Link
}

/** 开关型参数：沿用输入框的标签 + 玻璃底样式，左边显示开关状态，右侧是开关。 */
@Composable
private fun ParamSwitchField(
    label: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val dark = isAppDark()
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = mutedTextColor(),
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(fillColor(), shape)
                .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                if (checked) "已开启" else "已关闭",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            GlassSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = mutedTextColor().copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}
