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
        if (width <= 0 || abs(index - currentPage) > 1) {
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

internal fun barTapIndex(x: Float, width: Float, count: Int, rtl: Boolean): Int? {
    if (width <= 0f || count <= 0 || !x.isFinite() || x < 0f || x > width) return null
    val slot = (x / width * count).toInt().coerceIn(0, count - 1)
    return if (rtl) count - 1 - slot else slot
}

@Composable
internal fun Modifier.lensGesture(
    count: Int, onPress: (Boolean) -> Unit, preview: (Float?) -> Unit, select: (Int) -> Unit
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val press = rememberUpdatedState(onPress)
    val move = rememberUpdatedState(preview)
    val commit = rememberUpdatedState(select)
    return pointerInput(count, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            press.value(true)
            var dragging = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    val x = change.position.x.coerceIn(0f, size.width.toFloat())
                    if (abs(x - down.position.x) > viewConfiguration.touchSlop) dragging = true
                    change.consume()
                    if (!change.pressed) {
                        if (change.position.y in -size.height.toFloat()..(2f * size.height)) {
                            barTapIndex(x, size.width.toFloat(), count, rtl)?.let(commit.value)
                        }
                        break
                    }
                    if (dragging) {
                        val p = (x * count / size.width - .5f).coerceIn(0f, count - 1f)
                        move.value(if (rtl) count - 1f - p else p)
                    }
                }
            } finally {
                press.value(false)
                move.value(null)
            }
        }
    }
}

@Composable
internal fun <T : Any> TabPages(
    pager: TabPager<T>,
    saved: SaveableStateHolder,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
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
