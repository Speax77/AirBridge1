package com.airbridge.relay.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.data.ForwardingPreferences
import com.airbridge.relay.i18n.AppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationAppsSheet(revision: Long, onDismiss: () -> Unit) {
    val prefs = remember(revision) { AppGraph.settings.forwarding }
    val recentPackages = remember(revision) { AppGraph.settings.recentPackages }
    val selected = prefs.notificationPackages - ForwardingPreferences.EXCLUDED_PACKAGES
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var newPackage by rememberSaveable { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    val (apps, appListLoaded) = rememberNotificationApps(selected, recentPackages, loadAll = !selectedOnly)
    fun update(block: (ForwardingPreferences) -> ForwardingPreferences) = AppGraph.settings.updateForwarding(block)
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val visible = remember(apps, query, selectedOnly, selected, appListLoaded) {
        if (!selectedOnly && !appListLoaded) emptyList()
        else apps.filterApps(if (selectedOnly) selected else null, query)
    }
    ModalBottomSheet(
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .23f),
        dragHandle = { SheetHandle() }, onDismissRequest = onDismiss, containerColor = sheetColor(),
        shape = SheetShape, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val typing = keyboardInset() > 0
        Column(signalSheetModifier().fillMaxWidth().fillMaxHeight().imePadding().padding(horizontal = 22.dp)) {
            if (!typing && !searching) {
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("选择要转发的 App",
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (selected.isNotEmpty()) Text("清空", color = accentColor(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.pressFade {
                            update { it.copy(notificationPackages = emptySet()) }
                        }.padding(10.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            if (searching) {
                val focus = remember { FocusRequester() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val searchLabel = AppLanguage.translate("搜索应用")
                    GlassTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            list.requestScrollToItem(0)
                        },
                        label = "",
                        hint = "应用名或包名",
                        modifier = Modifier.weight(1f).focusRequester(focus)
                            .semantics { contentDescription = searchLabel }
                    )
                    IconButton(onClick = {
                        searching = false
                        query = ""
                        list.requestScrollToItem(0)
                    }) {
                        Icon(Icons.Rounded.Close, AppLanguage.translate("取消"))
                    }
                }
                LaunchedEffect(focus) { focus.requestFocus() }
            } else if (!typing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Segment(listOf("全部", "已选 ${selected.size}"), if (selectedOnly) 1 else 0) { tab ->
                            if (selectedOnly != (tab == 1)) {
                                selectedOnly = tab == 1
                                list.requestScrollToItem(0)
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = {
                        searching = true
                        list.requestScrollToItem(0)
                    }) {
                        Icon(Icons.Rounded.Search, AppLanguage.translate("搜索应用"))
                    }
                }
            }
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(vertical = 6.dp)) {
                if (!selectedOnly && !searching) item("manual") {
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (showManual) 180f else 0f,
                        animationSpec = tween(150),
                        label = "manualChevron"
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .bounceClick { showManual = !showManual }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "找不到某个 App？手动输入包名",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor(),
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = if (showManual) "收起" else "展开",
                            tint = accentColor(),
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(arrowRotation)
                        )
                    }
                    AnimatedVisibility(
                        visible = showManual,
                        enter = expandVertically(tween(160)) + fadeIn(tween(120)),
                        exit = shrinkVertically(tween(130)) + fadeOut(tween(90))
                    ) {
                        Column(Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                GlassTextField(
                                    value = newPackage,
                                    onValueChange = { newPackage = it },
                                    label = "应用包名",
                                    hint = "例如 com.tencent.mm",
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(10.dp))
                                SmallButton(
                                    text = "添加",
                                    onClick = {
                                        val pkg = newPackage.trim()
                                        if (pkg.isNotBlank() && pkg !in ForwardingPreferences.EXCLUDED_PACKAGES) {
                                            update {
                                                it.copy(notificationPackages = it.notificationPackages + pkg)
                                            }
                                            newPackage = ""
                                            showManual = false
                                        }
                                    },
                                    enabled = newPackage.isNotBlank() && newPackage.trim() !in ForwardingPreferences.EXCLUDED_PACKAGES
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "收到过通知的 App 会自动出现在上面。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (visible.isEmpty()) item {
                    val message = when {
                        selectedOnly && selected.isEmpty() -> "已选 0"
                        !selectedOnly && !appListLoaded -> "正在读取已安装的应用…"
                        else -> "没有匹配的应用"
                    }
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = mutedTextColor(),
                        modifier = Modifier.padding(vertical = 22.dp))
                }
                if (selectedOnly) {
                    items(visible, key = { "chosen-" + it.pkg }) { app ->
                        CheckedAppRow(app, Modifier.animateItem()) {
                            update { it.copy(notificationPackages = it.notificationPackages - app.pkg) }
                        }
                    }
                } else {
                    items(visible.chunked(4), key = { group -> "all-" + group.first().pkg }) { group ->
                        InstalledAppGrid(group, selected, { pkg, on ->
                            update {
                                val next = if (on) it.notificationPackages + pkg else it.notificationPackages - pkg
                                it.copy(notificationPackages = next)
                            }
                        })
                    }
                }
            }
            if (!typing) GlassButton("完成", onDismiss, Modifier.fillMaxWidth().padding(vertical = 12.dp))
        }
    }
}
