package com.airbridge.relay.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.yield
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private const val SnapThreshold = .35f
private val TabSpring = spring<Float>(dampingRatio = 1f, stiffness = 480f)

/** 导航和页面共用同一个位置，拖动时没有两套独立插值。 */
@Stable
internal class TabPager<T : Any>(
    val tabs: List<T>,
    val state: PagerState,
    private val scope: CoroutineScope
) {
    val selected: T get() = tabs[state.currentPage]
    val settled: T get() = tabs[state.settledPage]
    val position: Float get() = state.currentPage + state.currentPageOffsetFraction

    private var selection: Job? = null

    fun select(tab: T) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        selection?.cancel()
        selection = scope.launch {
            // 让同一次抬手的手势先结束，随后以用户输入优先级取消旧吸附。
            yield()
            slideTo(index)
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    private suspend fun slideTo(index: Int) = with(state) {
        val width = layoutInfo.pageSize
        if (width <= 0) {
            requestScrollToPage(index)
            return@with
        }
        scroll(MutatePriority.UserInput) {
            val distance = (index - (currentPage + currentPageOffsetFraction)) * width
            updateTargetPage(index)
            if (abs(distance) < .5f) return@scroll
            var consumed = 0f
            animate(0f, distance, animationSpec = tween((240 + abs(distance / width) * 38).toInt())) { value, _ ->
                consumed += scrollBy(value - consumed)
            }
        }
    }

    // 通知、扫码等外部导航要直接落到目标页，不能经过其他标签触发页面操作。
    fun open(tab: T) {
        selection?.cancel()
        state.requestScrollToPage(tabs.indexOf(tab).coerceAtLeast(0))
    }
}

@Composable
internal fun <T : Any> rememberTabPager(tabs: List<T>, initial: T): TabPager<T> = key(tabs) {
    val state = rememberPagerState(initialPage = tabs.indexOf(initial).coerceAtLeast(0)) { tabs.size }
    val scope = rememberCoroutineScope()
    remember(state, scope) { TabPager(tabs, state, scope) }
}

@Composable
private fun tabFling(state: PagerState) = PagerDefaults.flingBehavior(
    state = state,
    snapAnimationSpec = TabSpring,
    snapPositionalThreshold = SnapThreshold
)

// Pager 的默认吸附会读取正文上一次手势的方向。固定栏的手势发生在 Pager 外，
// 必须根据这次拖动的实际位置和速度判断，特别是从正文切到固定栏反向滑动时。
internal fun snapTab(position: Float, forward: Boolean, velocityDp: Float, lastIndex: Int): Int {
    val target = when {
        velocityDp >= 400f -> ceil(position)
        velocityDp <= -400f -> floor(position)
        forward -> floor(position + 1f - SnapThreshold)
        else -> ceil(position - 1f + SnapThreshold)
    }
    return target.toInt().coerceIn(0, lastIndex)
}

private class BarFling(
    private val state: PagerState,
    private val density: Float,
    private val widthProvider: () -> Float
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val width = widthProvider()
        if (width <= 0f) return initialVelocity
        val position = state.currentPage + state.currentPageOffsetFraction
        val target = snapTab(position, state.lastScrolledForward, initialVelocity / density, state.pageCount - 1)
        val distance = (target - position) * width
        if (abs(distance) < .5f) return 0f
        var consumed = 0f
        val velocity = initialVelocity.coerceIn(-abs(distance) * 12f, abs(distance) * 12f)
        animate(0f, distance, velocity, TabSpring) { value, _ ->
            consumed += scrollBy(value - consumed)
        }
        return 0f
    }
}
@Composable
internal fun Modifier.tabSwipe(pager: TabPager<*>?): Modifier {
    if (pager == null) return this
    val density = LocalDensity.current.density
    return scrollable(
        state = pager.state,
        orientation = Orientation.Horizontal,
        reverseDirection = LocalLayoutDirection.current == LayoutDirection.Ltr,
        flingBehavior = remember(pager, density) { BarFling(pager.state, density) { pager.state.layoutInfo.pageSize.toFloat() } }
    )
}

internal fun barScrollRatio(pageWidth: Float, slotWidth: Float): Float =
    if (pageWidth > 0f && slotWidth > 0f) pageWidth / slotWidth else 1f

// ScrollableState 保留 Pager 的互斥和滚动取消，导航栏像素换算成一页的实际距离。
private class LensScrollState(
    private val pager: PagerState,
    private val slotWidth: () -> Float
) : ScrollableState by pager {
    private fun ratio() = barScrollRatio(pager.layoutInfo.pageSize.toFloat(), slotWidth())

    override suspend fun scroll(scrollPriority: MutatePriority, block: suspend ScrollScope.() -> Unit) {
        pager.scroll(scrollPriority) {
            val pageScope = this
            val scale = ratio()
            block(object : ScrollScope {
                override fun scrollBy(pixels: Float): Float = pageScope.scrollBy(pixels * scale) / scale
            })
        }
    }

    override fun dispatchRawDelta(delta: Float): Float {
        val scale = ratio()
        return pager.dispatchRawDelta(delta * scale) / scale
    }
}

internal fun barTapIndex(x: Float, width: Float, count: Int, rtl: Boolean): Int? {
    if (width <= 0f || count <= 0 || !x.isFinite() || x < 0f || x > width) return null
    val slot = (x / width * count).toInt().coerceIn(0, count - 1)
    return if (rtl) count - 1 - slot else slot
}

@Composable
internal fun Modifier.lensTap(count: Int, onPress: (Boolean) -> Unit, onTap: (Int) -> Unit): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val press = rememberUpdatedState(onPress)
    val tap = rememberUpdatedState(onTap)
    // 从 Initial pass 观察短触摸，滚动吸附期间也能点击；拖动仍由原 scrollable 处理。
    return pointerInput(count, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var moved = false
            press.value(true)
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) moved = true
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    if (delta.getDistance() > viewConfiguration.touchSlop) {
                        moved = true
                        press.value(false)
                    }
                    if (!change.pressed) {
                        if (!moved && change.previousPressed && change.position.y in 0f..size.height.toFloat()) {
                            barTapIndex(change.position.x, size.width.toFloat(), count, rtl)?.let(tap.value)
                        }
                        break
                    }
                } while (true)
            } finally {
                press.value(false)
            }
        }
    }
}

@Composable
internal fun Modifier.lensSwipe(pager: TabPager<*>, slotWidth: Float): Modifier {
    val density = LocalDensity.current.density
    val currentWidth = rememberUpdatedState(slotWidth)
    val scroll = remember(pager) { LensScrollState(pager.state) { currentWidth.value } }
    val fling = remember(pager, density) {
        BarFling(pager.state, density) { currentWidth.value }
    }
    return scrollable(
        state = scroll,
        orientation = Orientation.Horizontal,
        reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
        flingBehavior = fling,
        enabled = slotWidth > 0f
    )
}

@Composable
internal fun <T : Any> TabPages(
    pager: TabPager<T>,
    saved: SaveableStateHolder,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) = key(pager) {
    val pagerFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val state = pager.state
    // 旧系统的 clearFocus 可能把焦点还给第一个输入框，键盘随即把原页拉回。
    // 让可见的分页容器接住焦点，不在拖动中反复唤起输入法。
    LaunchedEffect(state.isScrollInProgress) {
        if (state.isScrollInProgress) {
            pagerFocus.requestFocus()
            keyboard?.hide()
        }
    }
    HorizontalPager(
        state = state,
        modifier = modifier.fillMaxSize().focusRequester(pagerFocus).focusTarget(),
        key = { pager.tabs[it] },
        flingBehavior = tabFling(state)
    ) { index ->
        val tab = pager.tabs[index]
        Box(Modifier.fillMaxSize()) {
            saved.SaveableStateProvider("${pager.tabs.size}-$tab") { content(tab) }
        }
    }
}
