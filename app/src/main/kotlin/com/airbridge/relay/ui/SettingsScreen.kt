package com.airbridge.relay.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.airbridge.relay.BuildConfig
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.data.ThemeMode
import com.airbridge.relay.util.AppReset
import com.airbridge.relay.util.Perms
import com.airbridge.relay.util.Recents

@Composable
fun SettingsScreen(
    revision: Long,
    onOpenWallpaper: () -> Unit = {}
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val themeMode = remember(revision) { AppGraph.settings.themeMode }
    val hideFromRecents = remember(revision) { AppGraph.settings.hideFromRecents }
    var showReset by rememberSaveable { mutableStateOf(false) }
    var showFaq by rememberSaveable { mutableStateOf(false) }

    SignalList(modifier = Modifier.fillMaxSize().imePadding()) {
        item {
            Spacer(Modifier.height(22.dp))
            SectionCaption("外观")
            Spacer(Modifier.height(12.dp))
            ThemeSegment(themeMode) { AppGraph.settings.updateThemeMode(it) }
            Spacer(Modifier.height(14.dp))
            ActionLine(Icons.Outlined.Wallpaper, "自定义背景", onClick = onOpenWallpaper)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).rowPress {
                    AppGraph.settings.setHideFromRecents(!hideFromRecents)
                    Recents.apply(context, !hideFromRecents)
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.VisibilityOff, null, modifier = Modifier.size(21.dp), tint = mutedTextColor())
                Spacer(Modifier.width(14.dp))
                Text("隐藏后台", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                GlassSwitch(hideFromRecents) {
                    AppGraph.settings.setHideFromRecents(it)
                    Recents.apply(context, it)
                }
            }
        }
        item {
            Spacer(Modifier.height(25.dp))
            SectionCaption("帮助")
            Spacer(Modifier.height(8.dp))
            ActionLine(Icons.Outlined.HelpOutline, "常见问题解答") { showFaq = true }
            ActionLine(Icons.Outlined.Refresh, "重走引导",
                if (AppGraph.settings.receiverRole) "接收端" else "发送端") { AppGraph.settings.setOnboardingDone(false) }
            ActionLine(Icons.Outlined.RestartAlt, "恢复出厂设置") { showReset = true }
            Spacer(Modifier.height(22.dp))
        }
        item {
            SectionCaption("关于 Q")
            Spacer(Modifier.height(8.dp))
            GlassCard(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                InfoRow("当前版本", "v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
                InfoRow("包名", BuildConfig.APPLICATION_ID)
                InfoRow("原项目", "AirBridge / mixsad")
                LinkRow(Icons.Rounded.Code, "Q 源码仓库", "https://github.com/Speax77/AirBridge1", uriHandler)
                Hairline(start = 32.dp)
                LinkRow(Icons.Rounded.Code, "原项目源码", "https://github.com/mixsad/AirBridge", uriHandler)
                Hairline(start = 32.dp)
                LinkRow(Icons.Rounded.Shield, "PolyForm Noncommercial 1.0.0", "https://polyformproject.org/licenses/noncommercial/1.0.0/", uriHandler)
                PrivacyLine("仅限非商业用途，保留原作者版权与许可。")
                PrivacyLine("不埋点、不收集账号，消息只发往你自己配置的推送通道。")
                PrivacyLine("接收端只订阅你填写的 ntfy 主题。")
                PrivacyLine("本机发送记录与接收记录 30 天后自动清理。")
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Q v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showFaq) FaqSheet { showFaq = false }

    if (showReset) {
        ResetSheet(
            onConfirm = {
                showReset = false
                val cleared = AppReset.clearAll(context)
                if (!cleared) {
                    Toast.makeText(context, "自动清除失败，请在系统设置里清除 Q 的数据。", Toast.LENGTH_LONG).show()
                    Perms.openAppDetails(context)
                }
            },
            onDismiss = { showReset = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                Modifier.revealOnEnter(0),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SystemRed.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = SystemRed,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("恢复出厂设置", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "用于排查异常；清除后应用会退出，重新打开即进入首次引导。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(fillColor().copy(alpha = 0.7f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResetPoint("会清除所有设置、通道、规则、呼叫转移、发送/接收记录和后台引导确认，并停止服务、断开 ntfy。")
                ResetPoint("会撤销已授予的运行时权限并清除通知；应用退出后重新打开，可直接重走首次引导。")
                ResetPoint("通知使用权、电池优化等系统特殊权限如果仍然保留，请到系统设置 → 应用 → Q 中手动关闭。")
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    primary = false
                )
                GlassButton(
                    text = "清除并退出",
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    danger = true,
                    icon = Icons.Rounded.RestartAlt
                )
            }
        }
    }
}

@Composable
private fun ResetPoint(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(SystemRed.copy(alpha = 0.7f))
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SubpageHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .revealOnEnter(0),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .pressFade { onBack() },
            contentAlignment = Alignment.CenterStart
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun ThemeSegment(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Segment(listOf("跟随系统", "浅色", "深色"), current.ordinal) { onSelect(ThemeMode.entries[it]) }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LinkRow(icon: ImageVector, label: String, url: String, uriHandler: UriHandler) {
    SurfaceRow(onClick = { uriHandler.openUri(url) }) {
        Icon(icon, contentDescription = null, tint = accentColor(), modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(13.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PrivacyLine(text: String) {
    Row(
        Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier
                .padding(top = 2.dp)
                .size(13.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
