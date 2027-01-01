package com.airbridge.relay.ui

import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.airbridge.relay.core.MessageQueue
import com.airbridge.relay.core.SendActivity
import com.airbridge.relay.data.ChannelSecretStore
import kotlinx.coroutines.delay

internal enum class RingState(val label: String) {
    LISTENING("正在监听"), SENDING("正在转发"), PAUSED("转发暂停"),
    OFF("监听关闭"), STOPPED("服务未运行"), FAILED("发送失败")
}

private const val LAP = 680L
private const val ERROR_HOLD = 2200L

internal fun ringState(enabled: Boolean, running: Boolean, paused: Boolean, send: SendActivity?, now: Long) = when {
    !enabled -> RingState.OFF
    !running -> RingState.STOPPED
    paused -> RingState.PAUSED
    send?.failedAt != null -> if (now - send.failedAt < ERROR_HOLD) RingState.FAILED else RingState.LISTENING
    send != null && (send.inFlight || now - send.started < LAP) -> RingState.SENDING
    else -> RingState.LISTENING
}

@Composable
internal fun RelayIndicator(enabled: Boolean, running: Boolean, paused: Boolean, visible: Boolean,
                            ready: Boolean, key: String?, select: (Tab) -> Unit) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = visible && lifecycle == Lifecycle.State.RESUMED
    val send by MessageQueue.sendActivity.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
    val event = send
    var now by remember(event, animate, enabled, running, paused) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(event, animate, enabled, running, paused) {
        if (!animate || !enabled || !running || paused || event == null || event.inFlight) return@LaunchedEffect
        val until = event.failedAt?.plus(ERROR_HOLD) ?: (event.started + LAP)
        if (until > now) {
            delay(until - now)
            now = SystemClock.elapsedRealtime().coerceAtLeast(until)
        }
    }
    val state = ringState(enabled, running, paused, event, now)
    val encrypted = !key.isNullOrBlank() && key != ChannelSecretStore.UNAVAILABLE
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SignalRing(state, animate, event?.started)
        Spacer(Modifier.height(8.dp))
        Text(state.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("ring-label"))
        val issue = event?.failedAt != null && state == RingState.LISTENING
        Row(Modifier.pressFade { select(if (issue) Tab.LOGS else Tab.SETTINGS) }.heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val detail = when {
                issue -> "上次发送失败"
                !ready -> "配置 Bark"
                key == ChannelSecretStore.UNAVAILABLE -> "重新填写加密密钥"
                encrypted -> "Bark · 已加密"
                else -> "Bark · 已配置"
            }
            val ink = if (issue || key == ChannelSecretStore.UNAVAILABLE) SystemRed else mutedTextColor()
            if (encrypted && !issue) Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = ink)
            Text(detail, color = ink, style = MaterialTheme.typography.bodyMedium)
            if (!encrypted || issue) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = ink)
        }
    }
}

@Composable
private fun SignalRing(state: RingState, animate: Boolean, started: Long?) {
    val dark = isAppDark()
    val tint = when (state) {
        RingState.LISTENING -> if (dark) Color(0xFF32D74B) else Color(0xFF28C76B)
        RingState.SENDING -> if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
        RingState.PAUSED -> if (dark) Color(0xFFFFB340) else Color(0xFFFF9F0A)
        RingState.FAILED, RingState.STOPPED -> if (dark) Color(0xFFFF6961) else Color(0xFFFF3B30)
        RingState.OFF -> Color(0xFF8E8E93)
    }
    val breath = if (animate && state == RingState.LISTENING) {
        rememberInfiniteTransition(label = "listening").animateFloat(.94f, 1.04f,
            infiniteRepeatable(tween(1750, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "signal")
    } else null
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(state, started, animate) {
        if (!animate || state != RingState.SENDING || started == null) return@LaunchedEffect
        val elapsed = (SystemClock.elapsedRealtime() - started).coerceIn(0L, LAP)
        rotation.snapTo(elapsed * 360f / LAP)
        if (elapsed < LAP) rotation.animateTo(360f, tween((LAP - elapsed).toInt(), easing = LinearEasing))
    }
    Canvas(Modifier.size(104.dp).testTag("signal-ring")) {
        val r = size.minDimension * .45f
        fun point(x: Float, y: Float) = center + Offset(x * r, y * r)
        fun line(x: Float, y: Float, x2: Float, y2: Float, weight: Float) {
            drawLine(tint, point(x, y), point(x2, y2), r * weight, StrokeCap.Round)
        }
        fun arc(radius: Float, start: Float, sweep: Float, weight: Float) {
            drawArc(tint, start, sweep, false, point(-radius, -radius),
                Size(2 * radius * r, 2 * radius * r), style = Stroke(r * weight, cap = StrokeCap.Round))
        }
        when (state) {
            RingState.LISTENING, RingState.SENDING -> {
                rotate(if (state == RingState.SENDING) rotation.value else 0f) {
                    arc(1f, -47f, 344f, .071f)
                    drawCircle(tint, .091f * r, point(.574f, -.819f))
                }
                scale(breath?.value ?: 1f) {
                    drawCircle(tint, r * .077f)
                    for (a in listOf(-42f, 138f)) {
                        arc(.24f, a, 84f, .076f)
                        arc(.43f, a, 84f, .076f)
                    }
                }
            }
            RingState.PAUSED -> {
                drawCircle(tint, r, style = Stroke(.071f * r))
                line(-.14f, -.21f, -.14f, .21f, .14f)
                line(.14f, -.21f, .14f, .21f, .14f)
            }
            RingState.OFF -> {
                arc(1f, -83f, 346f, .071f)
                arc(.31f, -52f, 284f, .088f)
                line(0f, -.4f, 0f, .02f, .088f)
            }
            RingState.STOPPED, RingState.FAILED -> {
                arc(1f, 52f, 346f, .071f)
                line(0f, -.3f, 0f, .06f, .13f)
                drawCircle(tint, .076f * r, point(0f, .31f))
            }
        }
    }
}
