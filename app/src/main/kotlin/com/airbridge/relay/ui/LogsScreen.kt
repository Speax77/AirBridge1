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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import com.airbridge.relay.data.MessageEntity
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun MessageRow(row: MessageEntity, onClick: () -> Unit) {
    val failed = row.status == MessageEntity.STATUS_FAILED
    val time = remember(row.createdAt) { SimpleDateFormat("MM/dd HH:mm", Locale.CHINA).format(Date(row.createdAt)) }
    GlassCard(solid = true, padding = PaddingValues(16.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, localize = false)
            Text(if (failed) "失败 · $time" else time, style = MaterialTheme.typography.bodySmall,
                color = if (failed) SystemRed else mutedTextColor())
        }
        Spacer(Modifier.height(6.dp))
        Text(row.body, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, color = mutedTextColor(), localize = false)
    }
}

@Composable
internal fun LogsScreen(revision: Long) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).messageDao() }
    val limit = remember(revision) { AppGraph.settings.historyLimit }
    val rows by remember(limit) { dao.recent(limit) }.collectAsStateWithLifecycle(emptyList())
    var clear by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<MessageEntity?>(null) }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("转发记录", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                if (rows.isNotEmpty()) TextButton({ clear = true }) { Text("清空", color = SystemRed) }
            }
        }
        if (rows.isEmpty()) item {
            Text(if (limit == 0) "已关闭历史记录" else "暂无转发记录",
                Modifier.padding(vertical = 22.dp), color = mutedTextColor())
        }
        items(rows, key = { it.id }) { message -> MessageRow(message) { detail = message } }
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清空转发记录？") },
        text = { Text("待发送消息和今日统计会保留。") },
        confirmButton = { TextButton({
            AppGraph.scope.launch { dao.clearFinished() }
            clear = false
        }) { Text("清空", color = SystemRed) } },
        dismissButton = { TextButton({ clear = false }) { Text("取消") } })
    detail?.let { message ->
        AlertDialog(onDismissRequest = { detail = null }, title = { Text(message.title, maxLines = 2, localize = false) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(message.body, localize = false)
                    message.lastError?.let { Text(it, color = SystemRed, localize = false) }
                }
            }, confirmButton = { TextButton({ detail = null }) { Text("完成") } })
    }
}
