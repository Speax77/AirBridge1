package com.airbridge.relay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/**
 * 首次进入主界面时播放一次横滑提示：右侧屏幕边缘浮出一道很淡的发光光条，
 * 轻轻向屏幕内滑一点后消散。刻意不用文字和任何箭头图形，只是让光在边缘动一下，
 * 不拦截触摸，播放完自动消失。
 */
@Composable
internal fun SwipeHint(
    color: Color,
    modifier: Modifier = Modifier,
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 2800, easing = LinearEasing))
        onFinished()
    }
    Box(modifier.fillMaxSize().clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) {
            // 在绘制阶段读取进度，只重绘不重组
            val p = progress.value
            fun smooth(t: Float): Float {
                val x = t.coerceIn(0f, 1f)
                return x * x * (3f - 2f * x)
            }
            val fadeIn = smooth(p / 0.16f)
            val fadeOut = 1f - smooth((p - 0.62f) / 0.38f)
            val visibility = fadeIn * fadeOut
            if (visibility <= 0.001f) return@Canvas

            // 0.05~0.68 段轻轻向内滑动，先快后慢
            val t = ((p - 0.05f) / 0.63f).coerceIn(0f, 1f)
            val drift = 1f - (1f - t) * (1f - t)
            val breath = 0.86f + 0.14f * smooth(p / 0.45f)

            val cy = size.height * 0.46f
            val barHeight = 48.dp.toPx() * breath
            val barWidth = 3.dp.toPx()
            val x = size.width - 1.5.dp.toPx() - drift * 26.dp.toPx()

            // 边缘柔光：中心稍亮、向外迅速散掉
            val haloRadius = 44.dp.toPx() * (0.92f + 0.08f * breath)
            val haloAlpha = 0.20f * visibility * (1f - 0.25f * drift)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = haloAlpha),
                        color.copy(alpha = haloAlpha * 0.4f),
                        color.copy(alpha = 0f)
                    ),
                    center = Offset(x, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(x, cy)
            )

            // 靠边的一小段拖尾，比主光条更淡，暗示从边缘向里移动
            val trailWidth = barWidth * 0.72f
            val trailHeight = barHeight * 0.62f
            val trailX = (x + 6.5.dp.toPx()).coerceAtMost(size.width - trailWidth)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = 0f),
                        color.copy(alpha = 0.20f * visibility),
                        color.copy(alpha = 0f)
                    ),
                    startY = cy - trailHeight / 2f,
                    endY = cy + trailHeight / 2f
                ),
                topLeft = Offset(trailX, cy - trailHeight / 2f),
                size = Size(trailWidth, trailHeight),
                cornerRadius = CornerRadius(trailWidth)
            )

            // 主体光条：两端透明，中间柔和发光
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = 0f),
                        color.copy(alpha = 0.24f * visibility),
                        color.copy(alpha = 0.52f * visibility),
                        color.copy(alpha = 0.24f * visibility),
                        color.copy(alpha = 0f)
                    ),
                    startY = cy - barHeight / 2f,
                    endY = cy + barHeight / 2f
                ),
                topLeft = Offset(x - barWidth / 2f, cy - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth)
            )
        }
    }
}
