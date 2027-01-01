package com.airbridge.relay.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.abs
import kotlin.math.round
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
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
    val page = rememberGraphicsLayer()
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    BackHandler(pager.settled != Tab.HOME) { pager.select(Tab.HOME) }
    Box(Modifier.fillMaxSize().background(pageColor()).statusBarsPadding().imePadding(),
        contentAlignment = Alignment.BottomCenter) {
        TabPages(pager, saved, Modifier
            .onGloballyPositioned { pageOrigin = it.positionInRoot() }
            .drawWithContent {
                page.record { this@drawWithContent.drawContent() }
                drawLayer(page)
            }.background(pageColor())) { tab ->
            when (tab) {
                Tab.HOME -> HomeScreen(revision, pager.settled == Tab.HOME && !pager.state.isScrollInProgress, pager::select)
                Tab.LOGS -> LogsScreen(revision)
                Tab.SETTINGS -> SettingsScreen(revision, draft) { pager.select(Tab.HOME) }
            }
        }
        if (keyboardInset() == 0) TabBar(pager, Tab.entries, page, pageOrigin)
    }
}

internal fun glassLensBounds(width: Float, height: Float, count: Int, position: Float,
                             rtl: Boolean, pull: Float, inset: Float): Rect {
    if (count <= 0 || width <= 0f || height <= inset * 2f) return Rect.Zero
    val slot = width / count
    val p = position.coerceIn(0f, count - 1f)
    val center = ((if (rtl) count - 1 - p else p) + .5f) * slot
    val travel = abs(p - round(p)) * 2f
    val lift = pull.coerceIn(-.25f, 1.1f)
    val restWidth = minOf(slot * .80f, height * 1.72f)
    val w = minOf(restWidth * (1f + lift * (.13f + .08f * travel)), slot * .98f)
    val h = height - 2 * inset + lift * (2 * inset + height * .13f)
    return Rect(center - w / 2, (height - h) / 2, center + w / 2, (height + h) / 2)
}

@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<Tab>, page: GraphicsLayer, pageOrigin: Offset) {
    val dark = isAppDark()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ink = if (dark) Color.White else Color(0xFF09090B)
    val activeInk = if (dark) Color(0xFF409CFF) else Color(0xFF007AFF)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var target by remember { mutableStateOf<Int?>(null) }
    var pulse by remember { mutableIntStateOf(0) }
    val glide = remember { Animatable(pager.position) }
    val jelly = remember { Animatable(0f) }
    var from by remember { mutableStateOf(0f) }
    val position = drag ?: if (target != null) glide.value else pager.position
    fun select(index: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        from = drag ?: position
        target = index
        pulse++
        pager.select(entries[index])
    }
    LaunchedEffect(pulse) {
        val index = target ?: return@LaunchedEffect
        glide.snapTo(from)
        glide.animateTo(index.toFloat(), spring(dampingRatio = .69f, stiffness = 470f))
        target = null
    }
    LaunchedEffect(pulse) {
        if (pulse == 0) return@LaunchedEffect
        jelly.snapTo(if (abs(from - (target ?: pager.state.currentPage)) < .45f) .24f else .08f)
        jelly.animateTo(.94f, tween(100))
        jelly.animateTo(0f, spring(dampingRatio = .53f, stiffness = 385f))
    }
    val lift = animateFloatAsState(if (pressed) 1f else 0f,
        spring(dampingRatio = .72f, stiffness = 520f), label = "lift")
    var origin by remember { mutableStateOf(Offset.Zero) }
    val strip = rememberGraphicsLayer()
    val outline = remember { Path() }
    val oval = remember { Path() }
    Box(Modifier.widthIn(max = 444.dp).fillMaxWidth().navigationBarsPadding()
        .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 12.dp)
        .height(60.dp).testTag("echo-tabs")
        .onGloballyPositioned { origin = it.positionInRoot() }
        .lensGesture(entries.size, { pressed = it }, { drag = it }, ::select)) {
        Canvas(Modifier.matchParentSize()) {
            val up = maxOf(lift.value, jelly.value)
            val lens = glassLensBounds(size.width, size.height, entries.size, position, rtl, up, size.height * .063f)
            if (lens.isEmpty) return@Canvas
            val rect = Rect(Offset.Zero, size)
            val radius = CornerRadius(size.height / 2)
            outline.reset()
            outline.addRoundRect(RoundRect(rect, radius))
            oval.reset()
            oval.addOval(lens)
            val blur = Build.VERSION.SDK_INT >= 31
            val rim = if (dark) Color.White else Color.Black
            val base = if (dark) Color(0xFF161618) else Color.White
            val edge = .65.dp.toPx()
            val pad = 12.dp.toPx()
            val offset = pageOrigin - origin
            // Reuse the page display list. Only the strip under the glass needs a blur pass.
            strip.record(size = IntSize(size.width.roundToInt(), (size.height + 2 * pad).roundToInt())) {
                translate(offset.x, offset.y + pad) { drawLayer(page) }
            }
            strip.clip = true
            if (blur && strip.renderEffect == null) {
                val softness = 3.2.dp.toPx()
                strip.renderEffect = BlurEffect(softness, softness, TileMode.Clamp)
            }
            clipPath(outline) {
                translate(0f, -pad) { drawLayer(strip) }
                drawRect(base.copy(alpha = if (blur) .14f else .46f))
            }
            drawRoundRect(rim.copy(alpha = .17f), cornerRadius = radius, style = Stroke(edge))
            drawRoundRect(Color.White.copy(alpha = if (dark) .045f else .44f),
                topLeft = Offset(edge, edge), size = Size(size.width - 2 * edge, size.height - 2 * edge),
                cornerRadius = radius, style = Stroke(edge))
            if (up > .05f) {
                drawOval(Color.Black.copy(alpha = .045f * up), lens.topLeft + Offset(0f, 2.dp.toPx() * up), lens.size)
            }
            clipPath(oval) {
                val zoom = 1.035f + up * .085f
                scale(zoom, zoom, lens.center) { translate(0f, -pad) { drawLayer(strip) } }
                drawRect(base.copy(alpha = if (blur) .16f else .48f))
                drawRect(rim.copy(alpha = if (dark) .085f else .044f * (1f - up.coerceAtMost(1f))))
                drawRect(Brush.verticalGradient(listOf(
                    Color.White.copy(alpha = if (dark) .11f else .32f), Color.Transparent,
                    Color.White.copy(alpha = if (dark) .035f else .12f)), lens.top, lens.bottom))
            }
            drawOval(rim.copy(alpha = .09f + .075f * up), lens.topLeft, lens.size, style = Stroke(edge))
            drawOval(Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) .19f else .80f),
                Color.Transparent, Color.White.copy(alpha = if (dark) .08f else .56f)), lens.topLeft, lens.bottomRight),
                lens.topLeft + Offset(edge, edge), Size(lens.width - edge * 2, lens.height - edge * 2), style = Stroke(edge))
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
                    Spacer(Modifier.height(1.dp))
                    Text(entry.label, fontSize = 12.sp, lineHeight = 15.sp, color = tone,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
