package com.airbridge.relay.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.min

internal enum class ParticleStatus { NORMAL, PAUSED, ERROR, OFF }

@Composable
internal fun ParticleSphere(
    status: ParticleStatus,
    modifier: Modifier,
    messageId: Long,
    active: Boolean
) {
    val dark = isAppDark()
    val mesh = remember { ParticleMesh() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock = remember { mutableLongStateOf(0L) }
    val seen = remember { mutableLongStateOf(-1L) }
    val rippleStart = remember { mutableLongStateOf(-1L) }

    LaunchedEffect(lifecycle, active, status) {
        if (!active || status == ParticleStatus.OFF) {
            rippleStart.longValue = -1L
            return@LaunchedEffect
        }
        val durationScale = coroutineContext[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { durationScale?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f) {
                    rippleStart.longValue = -1L
                    return@collectLatest
                }
                var previous = 0L
                try {
                    while (true) {
                        withFrameNanos { frame ->
                            if (previous > 0L) {
                                val elapsed = (frame - previous).coerceIn(0L, 120_000_000L)
                                clock.longValue += (elapsed / scale.coerceAtLeast(.2f)).toLong()
                            }
                            previous = frame
                        }
                        val rippling = rippleStart.longValue >= 0L &&
                            clock.longValue - rippleStart.longValue < 720_000_000L
                        if (!rippling) rippleStart.longValue = -1L
                        // No per-vsync callback at rest; a brief message ripple gets a faster cadence.
                        delay(if (rippling) 17L else if (status == ParticleStatus.NORMAL) 42L else 84L)
                    }
                } finally {
                    rippleStart.longValue = -1L
                }
            }
        }
    }

    LaunchedEffect(messageId, active, status) {
        val previous = seen.longValue
        if (messageId >= 0L) seen.longValue = messageId
        if (previous >= 0L && messageId > previous && active && status == ParticleStatus.NORMAL &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            (coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f) {
            rippleStart.longValue = clock.longValue
        }
    }

    val colors = remember(status, dark) {
        when (status) {
            ParticleStatus.NORMAL -> if (dark)
                intArrayOf(0x8024588B.toInt(), 0xAA358DCC.toInt(), 0xC653B4EA.toInt(), 0xD98BCEFF.toInt(), 0xE8B4E8FF.toInt(), 0xF3E0F8FF.toInt())
            else intArrayOf(0x604982B8, 0x80509BDA.toInt(), 0xAF3284CD.toInt(), 0xCC287AC3.toInt(), 0xE62668AE.toInt(), 0xEE194F98.toInt())
            ParticleStatus.PAUSED -> if (dark)
                intArrayOf(0x806D4529.toInt(), 0xAAB9743B.toInt(), 0xC6E79A53.toInt(), 0xD9FBB977.toInt(), 0xE8FFCE94.toInt(), 0xF3FFE7C4.toInt())
            else intArrayOf(0x609F7049, 0x80C18046.toInt(), 0xAFBD6E28.toInt(), 0xCCC46616.toInt(), 0xE6A15314.toInt(), 0xEE84430F.toInt())
            ParticleStatus.ERROR -> if (dark)
                intArrayOf(0x80793448.toInt(), 0xAAB95165.toInt(), 0xC6DC7585.toInt(), 0xD9F89CA7.toInt(), 0xE8FFC3C9.toInt(), 0xF3FFE6E9.toInt())
            else intArrayOf(0x60A76772, 0x80BF6979.toInt(), 0xAFB94B62.toInt(), 0xCCAD3E55.toInt(), 0xE69F344B.toInt(), 0xEE882D45.toInt())
            ParticleStatus.OFF -> if (dark)
                intArrayOf(0x60424A55, 0x80616A79.toInt(), 0x90748091.toInt(), 0xAE8995A7.toInt(), 0xC0A6B2C1.toInt(), 0xD1C2CBD8.toInt())
            else intArrayOf(0x507B8797, 0x70808D9C, 0x90808B99.toInt(), 0xA8717D8B.toInt(), 0xB65E6B7A.toInt(), 0xC6505C6C.toInt())
        }
    }
    val halo = remember(colors, dark, status) {
        Brush.radialGradient(
            listOf(Color(colors[3]).copy(alpha = if (status == ParticleStatus.OFF) .035f else if (dark) .15f else .08f),
                Color.Transparent)
        )
    }
    Canvas(modifier) {
        val time = clock.longValue
        val start = rippleStart.longValue
        val ripple = if (!active || start < 0L) 1f else ((time - start) / 720_000_000f).coerceIn(0f, 1f)
        val radius = min(size.width, size.height) * .405f
        if (radius <= 0f) return@Canvas
        val phase = (time * 1e-9).toFloat() * .35f
        mesh.project(phase, ripple)
        drawCircle(halo, radius = radius * 1.18f)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(center.x, center.y)
            native.scale(radius, radius)
            for (band in colors.indices) {
                paint.color = colors[band]
                paint.strokeWidth = .011f + .007f * band / (colors.size - 1)
                native.drawPoints(mesh.points[band], 0, mesh.counts[band], paint)
            }
            native.restore()
        }
    }
}
