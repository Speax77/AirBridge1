package com.airbridge.relay.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.airbridge.relay.data.Rules
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 规则页里可选的一个 App：包名、显示名和图标。 */
data class AppOption(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap?
)

internal data class RuleApps(val apps: List<AppOption> = emptyList(), val allLoaded: Boolean = false)

/** 规则页只按包名读取已选项。进入完整选择器才查询桌面应用，反复勾选复用已加载的图标。 */
@Composable
internal fun rememberRuleApps(selected: Set<String>, recent: List<String>, loadAll: Boolean): RuleApps {
    val context = LocalContext.current
    var catalog by remember { mutableStateOf(RuleApps()) }
    LaunchedEffect(selected, recent, loadAll) {
        val packages = if (loadAll) selected + recent else selected
        val scan = loadAll && !catalog.allLoaded
        val known = catalog.apps.mapTo(HashSet()) { it.pkg }
        val missing = packages - known - Rules.DEFAULT_PACKAGES - context.packageName
        if (scan || missing.isNotEmpty()) {
            catalog = RuleApps(
                loadAppOptions(context, missing, scan, catalog.apps),
                catalog.allLoaded || scan
            )
        }
    }
    return catalog
}

private suspend fun loadAppOptions(
    context: Context,
    extraPackages: Set<String>,
    scan: Boolean,
    cached: List<AppOption>
): List<AppOption> =
    withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val self = context.packageName
        val result = cached.associateByTo(LinkedHashMap()) { it.pkg }

        val activities = if (scan) {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
        } else emptyList()
        activities.forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg == self || pkg in Rules.DEFAULT_PACKAGES || pkg in result) return@forEach
            val label = runCatching { info.activityInfo.loadLabel(pm).toString() }
                .getOrNull()?.trim().orEmpty()
            val icon = runCatching {
                info.activityInfo.loadIcon(pm)
                    .toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                    .asImageBitmap()
            }.getOrNull()
            result[pkg] = AppOption(pkg, label.ifBlank { pkg }, icon)
        }

        extraPackages.forEach { pkg ->
            if (pkg == self || pkg in Rules.DEFAULT_PACKAGES || pkg in result) return@forEach
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val label = appInfo?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
                ?.trim().orEmpty()
            val icon = appInfo?.let {
                runCatching {
                    it.loadIcon(pm)
                        .toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                        .asImageBitmap()
                }.getOrNull()
            }
            result[pkg] = AppOption(pkg, label.ifBlank { pkg }, icon)
        }

        val collator = Collator.getInstance(Locale.CHINA)
        result.values.sortedWith(compareBy<AppOption, String>(collator) { it.label }.thenBy { it.pkg })
    }

@Composable
fun NotificationModeControl(mode: String, onSelect: (String) -> Unit) {
    val modes = listOf(Rules.MODE_WHITELIST, Rules.MODE_BLACKLIST)
    Segment(listOf("只转发选中的", "只屏蔽选中的"), modes.indexOf(mode)) { onSelect(modes[it]) }
}

/** 四列 App 图标网格，选中时显示对勾。 */
@Composable
fun InstalledAppGrid(
    apps: List<AppOption>,
    selected: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        apps.chunked(4).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row.forEach { app ->
                    val isSelected = app.pkg in selected
                    AppIconTile(
                        app = app,
                        selected = isSelected,
                        onClick = { onToggle(app.pkg, !isSelected) },
                        modifier = Modifier.weight(1f).semantics { toggleableState = ToggleableState(isSelected) }
                    )
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AppIconTile(
    app: AppOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    val labelColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSurface else mutedTextColor(),
        animationSpec = tween(100),
        label = "appLabel"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.95f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 900f),
        label = "appScale"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.3f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 900f),
        label = "appBadge"
    )
    Column(
        modifier
            .bounceClick(onClick = onClick)
            .clip(shape)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(58.dp)) {
            Box(
                Modifier
                    .size(56.dp)
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                    .clip(RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(fillColor()),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Android,
                            contentDescription = null,
                            tint = mutedTextColor(),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(19.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                        alpha = if (selected) 1f else 0f
                    }
                    .clip(CircleShape)
                    .background(actionColor()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            localize = false,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
