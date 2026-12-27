package com.airbridge.relay.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private const val SnapThreshold = .35f
private val TabSpring = spring<Float>(dampingRatio = 1f, stiffness = 480f)

/** 导航栏、内容和粒子共用同一个位置。索引始终来自当前角色实际显示的标签。 */
@Stable
internal class TabPager<T : Any>(
    val tabs: List<T>,
    val state: PagerState,
    private val scope: CoroutineScope
) {
    private var jumpPosition by mutableFloatStateOf(Float.NaN)
    var jumpOffset by mutableFloatStateOf(0f)
        private set

    val selected: T get() = tabs[state.currentPage]
    val settled: T get() = tabs[state.settledPage]
    val position: Float get() =
        if (jumpPosition.isNaN()) state.currentPage + state.currentPageOffsetFraction else jumpPosition

    fun select(tab: T) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        scope.launch {
            if (abs(index - state.currentPage) <= 1) {
                state.animateScrollToPage(index, animationSpec = TabSpring)
            } else {
                jumpTo(index)
            }
        }
    }

    // 点跨页标签时只在两端做短距离淡入淡出，指示器连续移动。
    // 使用 Pager 的滚动互斥，手指接管或收到深链时会取消本次动画。
    @OptIn(ExperimentalFoundationApi::class)
    private suspend fun jumpTo(index: Int) = with(state) {
        scroll {
            val from = currentPage + currentPageOffsetFraction
            val direction = if (index > from) 1f else -1f
            updateTargetPage(index)
            try {
                animate(0f, 1f, animationSpec = tween(260)) { t, _ ->
                    if (t >= .5f && currentPage != index) updateCurrentPage(index)
                    jumpPosition = from + (index - from) * t
                    jumpOffset = direction * if (t < .5f) -2f * t else 2f * (1f - t)
                }
            } finally {
                jumpPosition = Float.NaN
                jumpOffset = 0f
            }
        }
    }

    // 通知、扫码等外部导航要直接落到目标页，不能经过其他标签触发页面操作。
    fun open(tab: T) {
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

private class BarFling(private val state: PagerState, private val density: Float) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val width = state.layoutInfo.pageSize
        if (width <= 0) return initialVelocity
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
        flingBehavior = remember(pager, density) { BarFling(pager.state, density) }
    )
}

internal val LocalPageVisibility = compositionLocalOf<() -> Float> { { 1f } }

@Composable
internal fun <T : Any> TabPages(
    pager: TabPager<T>,
    saved: SaveableStateHolder,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    val pagerFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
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
        val visibility = remember(state, index) {
            { (1f - abs(state.currentPage - index + state.currentPageOffsetFraction)).coerceIn(0f, 1f) }
        }
        CompositionLocalProvider(LocalPageVisibility provides visibility) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                val distance = 1f - visibility()
                scaleX = 1f - .035f * distance
                scaleY = scaleX
                translationX = direction * size.width * .065f * pager.jumpOffset
                alpha = (1f - .36f * distance) * (1f - abs(pager.jumpOffset))
            }) {
                saved.SaveableStateProvider("${pager.tabs.size}-$tab") { content(tab) }
            }
        }
    }
}
