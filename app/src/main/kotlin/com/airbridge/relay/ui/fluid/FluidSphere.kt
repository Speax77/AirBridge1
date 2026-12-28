package com.airbridge.relay.ui.fluid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class FluidStatus(val tint: Color, val energy: Float) {
    NORMAL(Color(0xFF9DBAF8), 1f),
    PAUSED(Color(0xFFE9B575), .28f),
    ERROR(Color(0xFFF18D9C), 1.25f),
    OFF(Color(0xFFABB0C3), 0f)
}

@Composable
fun FluidSphere(
    status: FluidStatus,
    modifier: Modifier = Modifier,
    messageId: Long = 0L,
    active: Boolean = true,
    background: Bitmap? = null,
    backdropOrigin: IntOffset? = null,
    backdropBounds: IntSize? = null
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var ready by remember { mutableStateOf(false) }
    val texture = remember { arrayOfNulls<FluidTexture>(1) }
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val running = active && resumed && status != FluidStatus.OFF
    androidx.compose.foundation.layout.Box(modifier) {
        if (!ready || !running) {
            // Match the GL liquid's resting shape and fill on unsupported devices
            // and during the asynchronous EGL restart, without a wallpaper copy.
            Canvas(Modifier.matchParentSize()) {
                val r = size.minDimension * .418f
                val cx = center.x
                val cy = center.y
                val shell = Path().apply {
                    moveTo(cx - r * 1.03f, cy + r * .06f)
                    cubicTo(cx - r * 1.10f, cy - r * .53f, cx - r * .44f, cy - r * 1.01f, cx + r * .06f, cy - r * .94f)
                    cubicTo(cx + r * .60f, cy - r * .99f, cx + r * 1.04f, cy - r * .42f, cx + r * 1.01f, cy + r * .03f)
                    cubicTo(cx + r * 1.00f, cy + r * .63f, cx + r * .44f, cy + r * .90f, cx - r * .07f, cy + r * .90f)
                    cubicTo(cx - r * .60f, cy + r * .96f, cx - r * 1.02f, cy + r * .66f, cx - r * 1.03f, cy + r * .06f)
                    close()
                }
                val surfaceY = cy - r * .085f
                val pool = Path().apply {
                    moveTo(cx - r * 1.15f, surfaceY - r * .02f)
                    cubicTo(cx - r * .50f, surfaceY + r * .01f, cx + r * .47f, surfaceY - r * .015f, cx + r * 1.15f, surfaceY - r * .02f)
                    lineTo(cx + r * 1.15f, cy + r * 1.1f)
                    lineTo(cx - r * 1.15f, cy + r * 1.1f)
                    close()
                }
                drawPath(shell, status.tint.copy(alpha = .12f))
                clipPath(shell) {
                    drawPath(pool, Brush.verticalGradient(listOf(
                        status.tint.copy(alpha = .50f), status.tint.copy(alpha = .64f)
                    ), startY = surfaceY, endY = cy + r))
                    drawLine(Color.White.copy(alpha = .54f),
                        Offset(cx - r * 1.08f, surfaceY), Offset(cx + r * 1.08f, surfaceY),
                        strokeWidth = max(1f, r * .012f))
                }
                drawPath(shell, Brush.linearGradient(
                    listOf(Color.White.copy(alpha = .56f), status.tint.copy(alpha = .13f), status.tint.copy(alpha = .39f)),
                    start = Offset(cx - r, cy - r), end = Offset(cx + r, cy + r)
                ), style = Stroke(max(1f, r * .013f)))
            }
        }
        AndroidView(
            factory = { context -> FluidTexture(context) { ready = it }.also { texture[0] = it } },
            modifier = Modifier.matchParentSize().onGloballyPositioned {
                val position = it.positionInWindow()
                texture[0]?.updatePosition(position.x, position.y, it.size.width, it.size.height)
            },
            update = { it.configure(status, light, messageId, background, running, backdropOrigin, backdropBounds) }
        )
    }
}

internal data class FluidScene(
    val status: FluidStatus = FluidStatus.NORMAL,
    val light: Boolean = true,
    val messageId: Long = 0L,
    val background: Bitmap? = null,
    val left: Float = 0f,
    val top: Float = 0f,
    val width: Float = 1f,
    val height: Float = 1f,
    val screenWidth: Float = 1f,
    val screenHeight: Float = 1f
)

internal data class FluidTouch(
    val x: Float = .5f,
    val y: Float = .5f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val down: Boolean = false
)

private class FluidTexture(context: Context, private val onReady: (Boolean) -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var worker: FluidWorker? = null
    private var scene = FluidScene()
    private var touch = FluidTouch()
    private var running = false
    private var frameReady = false
    private var rendered = false
    private var latched = false
    private val location = IntArray(2)
    private val rootLocation = IntArray(2)
    private var hostOrigin: IntOffset? = null
    private var hostBounds: IntSize? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun configure(status: FluidStatus, light: Boolean, messageId: Long, background: Bitmap?, active: Boolean,
        backdropOrigin: IntOffset?, backdropBounds: IntSize?) {
        hostOrigin = backdropOrigin
        hostBounds = backdropBounds
        scene = scene.copy(status = status, light = light, messageId = messageId, background = background)
        if (!active && running) {
            touch = touch.copy(down = false, dx = 0f, dy = 0f)
            worker?.touch = touch
            parent?.requestDisallowInterceptTouchEvent(false)
            rendered = false
            latched = false
        }
        running = active
        updateReady()
        publishScene()
        worker?.setRunning(active)
    }

    private fun publishScene() {
        getLocationInWindow(location)
        updatePosition(location[0].toFloat(), location[1].toFloat(), width, height)
    }

    private fun updateReady() {
        val visible = running && rendered && latched
        alpha = if (!running) 0f else if (visible) 1f else .001f
        if (frameReady != visible) {
            frameReady = visible
            onReady(visible)
        }
    }

    fun updatePosition(x: Float, y: Float, w: Int, h: Int) {
        rootView.getLocationInWindow(rootLocation)
        val bounds = hostBounds?.takeIf { it.width > 0 && it.height > 0 }
        val origin = hostOrigin.takeIf { bounds != null }
        scene = scene.copy(
            left = x - (origin?.x ?: rootLocation[0]),
            top = y - (origin?.y ?: rootLocation[1]),
            width = max(w, 1).toFloat(), height = max(h, 1).toFloat(),
            screenWidth = max(bounds?.width ?: rootView.width, 1).toFloat(),
            screenHeight = max(bounds?.height ?: rootView.height, 1).toFloat()
        )
        worker?.scene = scene
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        publishScene()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        bufferSize(texture, width, height)
        rendered = false
        latched = false
        updateReady()
        val hz = runCatching { display?.refreshRate ?: 60f }.getOrDefault(60f).coerceIn(30f, 120f)
        lateinit var next: FluidWorker
        next = FluidWorker(context.applicationContext, texture, hz) { ready ->
            post {
                if (worker === next) {
                    rendered = ready
                    if (!ready) latched = false
                    updateReady()
                }
            }
        }
        worker = next
        publishScene()
        next.setRunning(running)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        bufferSize(texture, width, height)
        publishScene()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        rendered = false
        latched = false
        touch = FluidTouch()
        parent?.requestDisallowInterceptTouchEvent(false)
        updateReady()
        alpha = 0f
        val old = worker
        worker = null
        if (old == null) return true
        old.close()
        // The worker releases the SurfaceTexture after its EGL window has detached.
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (running && !latched) {
            latched = true
            updateReady()
        }
    }

    private fun bufferSize(texture: SurfaceTexture, w: Int, h: Int) {
        val factor = min(1f, 768f / max(max(w, h), 1))
        texture.setDefaultBufferSize(max(1, (w * factor).toInt()), max(1, (h * factor).toInt()))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x / max(width, 1)).coerceIn(0f, 1f)
        val y = (1f - event.y / max(height, 1)).coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!running || hypot(x - .5f, y - .5f) > .44f) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                touch = FluidTouch(x, y, down = true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touch.down) return false
                touch = FluidTouch(x, y, (x - touch.x).coerceIn(-.15f, .15f),
                    (y - touch.y).coerceIn(-.15f, .15f), true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!touch.down) return false
                touch = touch.copy(down = false, dx = 0f, dy = 0f)
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            else -> return true
        }
        worker?.touch = touch
        return true
    }
}
