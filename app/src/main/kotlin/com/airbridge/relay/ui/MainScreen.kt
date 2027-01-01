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
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.round
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.testTag

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("状态", QNavIcons.Status),
    LOGS("记录", QNavIcons.Logs),
    SETTINGS("设置", QNavIcons.Settings)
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

internal val LensReturn = tween<Float>(310, easing = CubicBezierEasing(.26f, 0f, .22f, 1f))

internal fun glassLensBounds(width: Float, height: Float, count: Int, position: Float,
                             rtl: Boolean, pull: Float, inset: Float): Rect {
    if (count <= 0 || width <= 0f || height <= inset * 2f) return Rect.Zero
    val slot = width / count
    val p = position.coerceIn(0f, count - 1f)
    val center = ((if (rtl) count - 1 - p else p) + .5f) * slot
    val travel = abs(p - round(p)) * 2f
    val lift = pull.coerceIn(0f, 1f)
    val restWidth = minOf(slot * .80f, height * 1.82f)
    // 高度先收，宽度稍后跟上，按住与静止时仍保持原来的比例。
    val spread = .112f * lift * (1f - lift)
    val w = minOf(restWidth * (1f + lift * (.125f + .085f * travel) + spread), slot * .98f)
    val h = height - 2 * inset + lift * (2 * inset + height * .145f)
    return Rect(center - w / 2, (height - h) / 2, center + w / 2, (height + h) / 2)
}

@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<Tab>, page: GraphicsLayer, pageOrigin: Offset) {
    val dark = isAppDark()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ink = if (dark) Color.White else Color(0xFF09090B)
    val activeInk = if (dark) Color(0xFF409CFF) else Color(0xFF007AFF)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val lift = remember { Animatable(0f).apply { updateBounds(0f, 1f) } }
    var motion by remember { mutableStateOf<Job?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var glide by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    val position = drag ?: glide?.value ?: pager.position

    fun moveTo(index: Int, held: Boolean, cancelled: Boolean = false) {
        val target = index.toFloat()
        val start = drag ?: glide?.value ?: pager.position
        val speed = glide?.takeIf { drag == null && it.targetValue == target }?.velocity ?: 0f
        motion?.cancel()
        drag = null
        val lens = Animatable(start)
        glide = lens
        motion = scope.launch {
            val slide = launch {
                lens.animateTo(target, spring(dampingRatio = if (held) .67f else .85f, stiffness = 510f),
                    initialVelocity = speed)
            }
            if (held) {
                lift.animateTo(1f, spring(dampingRatio = .71f, stiffness = 570f))
            } else {
                // 极短点击可能在第一帧绘制前就已抬手，只在尚未浮起时补一次放大。
                if (!cancelled && lift.value == 0f) {
                    lift.animateTo(1f, tween(95, easing = LinearOutSlowInEasing))
                }
                lift.animateTo(0f, LensReturn)
                slide.join()
                // 页面还在滑入时，保留目标位置，避免滑块跳回上一页。
                if (glide === lens) glide = null
            }
        }
    }

    fun release(index: Int?) {
        moveTo(index ?: pager.state.currentPage, held = false, cancelled = index == null)
        if (index != null) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pager.select(entries[index])
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val strip = rememberGraphicsLayer()
    val outline = remember { Path() }
    val capsule = remember { Path() }
    val inner = remember { Path() }
    Box(Modifier.widthIn(max = 444.dp).fillMaxWidth().navigationBarsPadding()
        .padding(start = 10.dp, end = 10.dp, bottom = 4.dp)
        .height(80.dp).testTag("echo-tabs")
        .onGloballyPositioned { origin = it.positionInRoot() }
        .lensGesture(entries.size, { index ->
            moveTo(index, held = true)
        }, { drag = it }, ::release)) {
        Canvas(Modifier.matchParentSize()) {
            val raised = lift.value
            val railHeight = (size.width * 167f / 1064f).coerceIn(54.dp.toPx(), 62.dp.toPx())
            val gap = (size.height - railHeight) / 2
            val rail = Rect(0f, gap, size.width, size.height - gap)
            val lens = glassLensBounds(size.width, railHeight, entries.size, position, rtl, raised, railHeight * .063f)
                .translate(Offset(0f, gap))
            if (lens.isEmpty) return@Canvas
            val edge = .6.dp.toPx()
            outline.reset()
            outline.addRoundRect(RoundRect(rail, CornerRadius(railHeight / 2)))
            capsule.reset()
            capsule.addRoundRect(RoundRect(lens, CornerRadius(lens.height / 2)))
            inner.reset()
            inner.addRoundRect(RoundRect(lens.deflate(edge * 2), CornerRadius(lens.height / 2 - edge * 2)))
            val blur = Build.VERSION.SDK_INT >= 31
            val rim = if (dark) Color.White else Color.Black
            val base = if (dark) Color(0xFF161618) else Color.White
            val pad = 12.dp.toPx()
            val offset = pageOrigin - origin
            // Reuse the page display list. Only the strip under the glass needs a blur pass.
            strip.record(size = IntSize(size.width.roundToInt(), (size.height + 2 * pad).roundToInt())) {
                translate(offset.x, offset.y + pad) { drawLayer(page) }
            }
            strip.clip = true
            if (blur && strip.renderEffect == null) {
                val softness = 2.2.dp.toPx()
                strip.renderEffect = BlurEffect(softness, softness, TileMode.Clamp)
            }
            clipPath(outline) {
                translate(0f, -pad) { drawLayer(strip) }
                drawRect(base.copy(alpha = if (blur) .10f else .26f))
            }
            drawPath(outline, rim.copy(alpha = .21f), style = Stroke(edge))
            // Keep the soft shadow outside the lens so it never muddies the sampled page.
            clipPath(capsule, ClipOp.Difference) {
                translate(0f, (1f + 2f * raised).dp.toPx()) {
                    for (i in 1..5) {
                        drawPath(capsule, Color.Black.copy(alpha = .007f + .017f * raised),
                            style = Stroke(i * 2.6.dp.toPx()))
                    }
                }
            }
            clipPath(capsule) {
                val zoom = 1.035f + raised * .105f
                scale(zoom + .16f, zoom + .16f, lens.center) { translate(0f, -pad) { drawLayer(strip) } }
                clipPath(inner) {
                    scale(zoom, zoom, lens.center) { translate(0f, -pad) { drawLayer(strip) } }
                }
                drawRect(base.copy(alpha = if (blur) .08f else .26f))
                val shade = if (dark) .145f else .062f
                drawRect(rim.copy(alpha = shade * (1f - raised * .92f)))
                drawRect(Brush.verticalGradient(listOf(
                    Color.White.copy(alpha = if (dark) .09f else .18f), Color.Transparent,
                    Color.White.copy(alpha = if (dark) .03f else .08f)), lens.top, lens.bottom))
            }
            drawPath(capsule, rim.copy(alpha = .105f + .12f * raised), style = Stroke(edge))
            drawPath(inner, Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) .24f else .67f),
                Color.Transparent, Color.White.copy(alpha = if (dark) .09f else .42f)), lens.topLeft, lens.bottomRight),
                style = Stroke(edge))
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { index, entry ->
                val proximity = (1f - abs(position - index)).coerceIn(0f, 1f)
                val tone = lerp(ink, activeInk, proximity)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .graphicsLayer {
                            val magnify = 1f + .115f * proximity * lift.value
                            scaleX = magnify
                            scaleY = magnify
                        }
                        .semantics {
                            selected = entry == pager.selected
                            role = Role.Tab
                            onClick { release(index); true }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(27.dp))
                    Spacer(Modifier.height(1.dp))
                    Text(entry.label, fontSize = 12.5.sp, lineHeight = 15.sp, color = tone,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
