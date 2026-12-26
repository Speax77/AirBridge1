package com.airbridge.relay.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun Segment(labels: List<String>, index: Int, onSelect: (Int) -> Unit) {
    val x = animateFloatAsState(index.toFloat(), spring(dampingRatio = .93f, stiffness = 490f), label = "slider")
    Box(Modifier.fillMaxWidth().clip(CircleShape).background(fillColor()).padding(4.dp)) {
        if (index >= 0) Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / labels.size)
                .graphicsLayer { translationX = x.value * size.width }
                .background(MaterialTheme.colorScheme.onSurface, CircleShape))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { i, label ->
                val color by animateColorAsState(if (index == i) pageColor() else mutedTextColor(), tween(160), label = "ink")
                Box(Modifier.weight(1f).semantics { selected = i == index; role = Role.Tab }
                    .pressFade { onSelect(i) }.heightIn(min = 40.dp).padding(vertical = 6.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, color = color)
                }
            }
        }
    }
}

@Composable
fun AppHeader(role: String, settings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Wordmark()
        Spacer(Modifier.weight(1f))
        Text(role, style = MaterialTheme.typography.labelMedium, color = mutedTextColor())
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(48.dp).pressFade(onClick = settings), contentAlignment = Alignment.CenterEnd) {
            Icon(Icons.Outlined.Settings, "设置", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
fun ActionLine(icon: ImageVector, title: String, value: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).rowPress { onClick() }.padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = mutedTextColor())
        Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodySmall, color = mutedTextColor())
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = mutedTextColor())
    }
}

@Composable
fun Disclosure(label: String, expanded: Boolean, onToggle: () -> Unit) {
    val spin = animateFloatAsState(if (expanded) 90f else 0f, tween(220), label = "angle")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).rowPress(onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(21.dp).graphicsLayer { rotationZ = spin.value },
            tint = mutedTextColor())
    }
}

@Composable
fun HelpSteps(label: String, steps: List<com.airbridge.relay.send.GuideStep>, tip: String? = null) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Disclosure(label, open) { open = !open }
    AnimatedVisibility(open) {
        Column(Modifier.padding(bottom = 16.dp)) {
            steps.forEachIndexed { index, step -> GuideStepRow(index + 1, step) }
            tip?.let { TipRow(it) }
        }
    }
}

// 弹层拥有独立的 Window，手动选择深色时也要同步系统栏图标。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHandle() {
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = isAppDark()
    LaunchedEffect(view, dark) {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    }
    BottomSheetDefaults.DragHandle(width = 34.dp, height = 4.dp, color = MaterialTheme.colorScheme.outline)
}
