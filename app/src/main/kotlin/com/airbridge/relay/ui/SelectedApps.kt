package com.airbridge.relay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.airbridge.relay.data.Rules
import com.airbridge.relay.i18n.AppLanguage

private const val PreviewCount = 4

/** 与实际转发规则一致，默认忽略的系统包不计入用户勾选的名单。 */
internal val Rules.chosenPackages: Set<String>
    get() = notificationPackages - Rules.DEFAULT_PACKAGES

internal fun List<AppOption>.filterApps(selectedOnly: Set<String>?, query: String = ""): List<AppOption> {
    val key = query.trim()
    if (selectedOnly == null && key.isEmpty()) return this
    return filter {
        (selectedOnly == null || it.pkg in selectedOnly) &&
            (key.isEmpty() || it.label.contains(key, true) || it.pkg.contains(key, true))
    }
}

/** 沿用选择器的顺序。手动包名、同名应用及大字体单独占一行，避免只显示相同的前缀。 */
internal fun previewRows(
    apps: List<AppOption>,
    singleColumn: Boolean,
    expanded: Boolean
): List<List<AppOption>> {
    val counts = apps.groupingBy { it.label }.eachCount()
    val rows = mutableListOf<List<AppOption>>()
    var pending: AppOption? = null
    for (app in if (expanded) apps else apps.take(PreviewCount)) {
        val duplicate = counts.getValue(app.label) > 1
        if (singleColumn || duplicate || app.label == app.pkg || app.label.length > 16) {
            pending?.let { rows.add(listOf(it)) }
            pending = null
            rows.add(listOf(if (duplicate) app.copy(label = "${app.label} · ${app.pkg}") else app))
        } else if (pending == null) {
            pending = app
        } else {
            rows.add(listOf(pending, app))
            pending = null
        }
    }
    pending?.let { rows.add(listOf(it)) }
    return rows
}

@Composable
internal fun rememberPreviewRows(apps: List<AppOption>, selected: Set<String>, expanded: Boolean): List<List<AppOption>> {
    val singleColumn = LocalDensity.current.fontScale > 1.25f
    return remember(apps, selected, expanded, singleColumn) {
        previewRows(apps.filterApps(selected), singleColumn, expanded)
    }
}

/** 预览只用于核对，点按不会意外更改转发范围。长名单复用规则页的滚动容器。 */
internal fun LazyListScope.selectedAppPreview(
    rows: List<List<AppOption>>,
    count: Int,
    expanded: Boolean,
    onExpand: () -> Unit,
    onOpen: (() -> Unit)? = null
) {
    items(rows, key = { "selected-" + it.first().pkg }) { pair ->
        val modifier = Modifier.fillMaxWidth().animateItem()
        Row(
            if (onOpen == null) modifier else modifier.rowPress(onClick = onOpen),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            pair.forEach { app ->
                Row(
                    Modifier.weight(1f).heightIn(min = 46.dp).padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RuleAppIcon(app)
                    Spacer(Modifier.width(9.dp))
                    Text(app.label, style = MaterialTheme.typography.bodyMedium, localize = false)
                }
            }
        }
    }
    if (count > PreviewCount && rows.isNotEmpty()) item("selected-expand") {
        val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "appList")
        val accent = MaterialTheme.colorScheme.primary
        Row(
            Modifier.fillMaxWidth().animateItem().rowPress(onClick = onExpand).heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelMedium, color = accent)
            if (!expanded) {
                Spacer(Modifier.width(5.dp))
                Text("+${count - PreviewCount}", style = MaterialTheme.typography.labelMedium, color = accent)
            }
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp).rotate(angle), tint = accent)
        }
    }
}

@Composable
private fun RuleAppIcon(app: AppOption) {
    val modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
    if (app.icon != null) {
        Image(app.icon, null, modifier)
    } else {
        Icon(Icons.Rounded.Android, null, modifier.padding(3.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 在选择器内提供完整包名，便于核对同名 App，点按取消勾选。 */
@Composable
internal fun CheckedAppRow(app: AppOption, modifier: Modifier, onRemove: () -> Unit) {
    Row(
        modifier.fillMaxWidth().rowPress(onClick = onRemove).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RuleAppIcon(app)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, localize = false)
            if (app.label != app.pkg) {
                Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = mutedTextColor(), localize = false)
            }
        }
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Rounded.CheckCircle, AppLanguage.translate("移除"), Modifier.size(22.dp), tint = accentColor())
    }
}
