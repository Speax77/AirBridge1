package com.airbridge.relay.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.tanh

internal val LocalSignalTouch = compositionLocalOf<SignalTouch?> { null }
internal val LocalSignalSpace = compositionLocalOf { 0.dp }

/** 只在 UI 线程上由触摸写入、粒子帧读取，不让每次手指移动触发页面重组。 */
internal class SignalTouch {
    // 两页同时出现时按各页的可见程度保护前景，预加载的相邻页不改变景深。
    private val offsets = mutableListOf<() -> Float>()
    val recession get() = offsets.maxOfOrNull { it() } ?: 0f
    fun track(read: () -> Float): () -> Unit {
        offsets.add(read)
        return { offsets.remove(read) }
    }

    var pitch = 0f
        private set

    // 观察初始分发，不消费触摸。滚动、长按、输入和点击仍由原控件处理。
    fun observe(modifier: Modifier) = modifier.pointerInput(this) {
        val distance = 116.dp.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == start.id && it.pressed } ?: break
                    if (event.changes.count { it.pressed } > 1) break
                    val dy = finger.position.y - start.position.y
                    pitch = if (abs(dy) <= slop) 0f
                        else tanh((dy - if (dy > 0f) slop else -slop) / distance)
                }
            } finally {
                pitch = 0f
            }
        }
    }
}

/**
 * 留白随内容滚动。把位移提供给背后的粒子，不给前景加模糊、蒙版或手势拦截。
 * 文字进入主体轮廓前，背景就已降低亮度。
 */
@Composable
private fun signalSpace(owner: Any, offset: () -> Int): Dp {
    val space = LocalSignalSpace.current
    val touch = LocalSignalTouch.current
    val visibility = LocalPageVisibility.current
    val distance = with(LocalDensity.current) { (space * .36f).toPx() }
    DisposableEffect(touch, owner, distance, visibility) {
        val release = if (touch != null && distance > 0f) touch.track {
            val t = (offset() / distance).coerceIn(0f, 1f)
            t * t * (3f - 2f * t) * (visibility() * 1.6f).coerceAtMost(1f)
        } else null
        onDispose { release?.invoke() }
    }
    return space
}

@Composable
internal fun SignalList(
    modifier: Modifier,
    bottom: Dp = 32.dp,
    content: LazyListScope.() -> Unit
) {
    val list = rememberLazyListState()
    val space = signalSpace(list) {
        if (list.firstVisibleItemIndex > 0) Int.MAX_VALUE else list.firstVisibleItemScrollOffset
    }
    LazyColumn(
        state = list,
        modifier = modifier,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = space + 9.dp, bottom = bottom),
        content = content
    )
}

@Composable
internal fun Modifier.signalGuideScroll(): Modifier {
    val state = rememberScrollState()
    val space = signalSpace(state) { state.value }
    return verticalScroll(state).padding(top = space)
}
