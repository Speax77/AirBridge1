package com.airbridge.relay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.abs
import kotlin.math.round
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("状态", QNavIcons.Status),
    LOGS("记录", QNavIcons.Logs),
    SETTINGS("设置", Icons.Outlined.Settings)
}

@Composable
fun MainScreen() {
    val settings = AppGraph.settings
    val revision by settings.revision.collectAsStateWithLifecycle()
    val initial = remember { if (settings.barkReady) Tab.HOME else Tab.SETTINGS }
    val pager = rememberTabPager(Tab.entries, initial)
    val saved = rememberSaveableStateHolder()
    val draft = remember { BarkDraft(settings.channel("bark")) }
    BackHandler(pager.settled != Tab.HOME) { pager.select(Tab.HOME) }
    Box(Modifier.fillMaxSize().background(pageColor()).statusBarsPadding().imePadding(),
        contentAlignment = Alignment.BottomCenter) {
        TabPages(pager, saved) { tab ->
            when (tab) {
                Tab.HOME -> HomeScreen(revision, pager::select)
                Tab.LOGS -> LogsScreen(revision)
                Tab.SETTINGS -> SettingsScreen(revision, draft) { pager.select(Tab.HOME) }
            }
        }
        if (keyboardInset() == 0) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(
                listOf(Color.Transparent, pageColor().copy(alpha = .88f), pageColor()))),
                contentAlignment = Alignment.Center) {
                TabBar(pager, Tab.entries)
            }
        }
    }
}

internal fun glassLensBounds(width: Float, height: Float, count: Int, position: Float,
                             rtl: Boolean, pull: Float, inset: Float): Rect {
    if (count <= 0 || width <= inset * 2 || height <= inset * 2) return Rect.Zero
    val slot = width / count
    if (slot <= inset * 2) return Rect.Zero
    val p = position.coerceIn(0f, (count - 1).toFloat())
    val center = ((if (rtl) count - 1 - p else p) + .5f) * slot
    val travel = (abs(p - round(p)) * 2f).coerceIn(0f, 1f)
    val elastic = pull.coerceIn(-.6f, 1.25f)
    val lensWidth = (slot - inset * 2) * (1f + elastic * (.12f + .15f * travel))
    val lensHeight = (height - inset * 2) * (1f - elastic * .09f)
    val left = (center - lensWidth / 2).coerceAtLeast(inset / 2)
    val right = (center + lensWidth / 2).coerceAtMost(width - inset / 2)
    val halfHeight = (lensHeight / 2).coerceAtMost(height / 2 - inset / 2)
    return Rect(left, height / 2 - halfHeight, right, height / 2 + halfHeight)
}

@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<Tab>) {
    val dark = isAppDark()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(36.dp)
    val edge = Color.White.copy(alpha = if (dark) .18f else .60f)
    val material = if (dark) Color(0x302D3038) else Color(0x26FFFFFF)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val activeInk = MaterialTheme.colorScheme.primary
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var clickPulse by remember { mutableIntStateOf(0) }
    val jelly = remember { Animatable(0f) }
    LaunchedEffect(clickPulse) {
        if (clickPulse != 0) {
            jelly.snapTo(-.45f)
            jelly.animateTo(.48f, tween(110))
            jelly.animateTo(0f, spring(dampingRatio = .56f, stiffness = 480f))
        }
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    val moving = drag != null || pager.state.isScrollInProgress
    val pull = animateFloatAsState(
        if (moving) 1f else if (pressed) -.56f else 0f,
        spring(dampingRatio = .58f, stiffness = 430f), label = "glassPull"
    )
    var glide by remember { mutableStateOf<Animatable<Float, androidx.compose.animation.core.AnimationVector1D>?>(null) }
    val scope = rememberCoroutineScope()
    val position = drag ?: glide?.value ?: pager.position
    val lensInset = with(LocalDensity.current) { 5.dp.toPx() }
    fun select(index: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        clickPulse++
        val lens = Animatable(position)
        glide = lens
        scope.launch {
            lens.animateTo(index.toFloat(), spring(dampingRatio = .68f, stiffness = 515f))
            if (glide === lens) glide = null
        }
        pager.select(entries[index])
    }
    Box(Modifier.widthIn(max = 440.dp).fillMaxWidth().navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 9.dp)
        .height(64.dp)
        .shadow(if (dark) 4.dp else 5.dp, shape, ambientColor = Color(0x241E2632), spotColor = Color(0x3027303A))
        .clip(shape).testTag("echo-tabs")
        .lensGesture(entries.size, { pressed = it }, { drag = it }, ::select)
        .border(.8.dp, edge, shape)) {
        Box(Modifier.matchParentSize().background(material))
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) .06f else .11f),
                    .52f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (dark) .06f else .025f)),
                cornerRadius = CornerRadius(size.height / 2)
            )
            val lens = glassLensBounds(size.width, size.height, entries.size, position, rtl,
                pull.value + jelly.value, lensInset)
            if (lens.width <= 0f || lens.height <= 0f) return@Canvas
            val top = Offset(lens.left, lens.top)
            val dimensions = Size(lens.width, lens.height)
            drawOval(Color.Black.copy(alpha = if (dark) .12f else .04f),
                topLeft = top + Offset(0f, 1.dp.toPx()), size = dimensions)
            drawOval(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) .15f else .32f),
                    .52f to Color.White.copy(alpha = if (dark) .06f else .12f),
                    1f to Color.White.copy(alpha = if (dark) .07f else .08f),
                    startY = lens.top, endY = lens.bottom),
                topLeft = top, size = dimensions
            )
            drawOval(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = if (dark) .40f else .80f),
                        Color.White.copy(alpha = if (dark) .08f else .14f),
                        Color.Black.copy(alpha = if (dark) .13f else .07f),
                        Color.White.copy(alpha = if (dark) .23f else .42f)),
                    start = Offset(lens.left, lens.top), end = Offset(lens.right, lens.bottom)),
                topLeft = top, size = dimensions,
                style = Stroke(.9.dp.toPx())
            )
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { index, entry ->
                val proximity = (1f - abs(position - index)).coerceIn(0f, 1f)
                val tone = lerp(ink, activeInk, proximity)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics {
                            selected = entry == pager.selected
                            role = Role.Tab
                            onClick { select(index); true }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelSmall, color = tone,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
