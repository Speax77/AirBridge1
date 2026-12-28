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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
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
    background: Bitmap? = null
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var ready by remember { mutableStateOf(false) }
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
            Canvas(Modifier.matchParentSize()) {
                val r = size.minDimension * .405f
                drawCircle(
                    Brush.radialGradient(
                        listOf(status.tint.copy(alpha = .64f), status.tint.copy(alpha = .34f),
                            status.tint.copy(alpha = .62f)), center - Offset(r * .3f, r * .36f), r * 1.5f
                    ), r
                )
                drawCircle(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = .82f),
                        status.tint.copy(alpha = .24f), Color.White.copy(alpha = .36f))),
                    r * .985f, style = Stroke(max(1f, r * .014f))
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = .57f), Color.Transparent),
                        center - Offset(r * .39f, r * .46f), r * .5f), r
                )
            }
        }
        AndroidView(
            factory = { context -> FluidTexture(context) { ready = it } },
            modifier = Modifier.matchParentSize(),
            update = { it.configure(status, light, messageId, background, running) }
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
    private val location = IntArray(2)
    private val rootLocation = IntArray(2)

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun configure(status: FluidStatus, light: Boolean, messageId: Long, background: Bitmap?, active: Boolean) {
        scene = scene.copy(status = status, light = light, messageId = messageId, background = background)
        if (!active && running) {
            touch = touch.copy(down = false, dx = 0f, dy = 0f)
            worker?.touch = touch
            parent?.requestDisallowInterceptTouchEvent(false)
            frameReady = false
            onReady(false)
        }
        running = active
        alpha = if (!active) 0f else if (frameReady) 1f else .001f
        publishScene()
        worker?.setRunning(active)
    }

    private fun publishScene() {
        getLocationInWindow(location)
        rootView.getLocationInWindow(rootLocation)
        scene = scene.copy(
            left = (location[0] - rootLocation[0]).toFloat(), top = (location[1] - rootLocation[1]).toFloat(),
            width = max(width, 1).toFloat(), height = max(height, 1).toFloat(),
            screenWidth = max(rootView.width, 1).toFloat(), screenHeight = max(rootView.height, 1).toFloat()
        )
        worker?.scene = scene
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        publishScene()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        bufferSize(texture, width, height)
        val hz = runCatching { display?.refreshRate ?: 60f }.getOrDefault(60f).coerceIn(30f, 120f)
        lateinit var next: FluidWorker
        next = FluidWorker(context.applicationContext, texture, hz) { ready ->
            post {
                if (worker === next) {
                    frameReady = ready && running
                    alpha = if (!running) 0f else if (frameReady) 1f else .001f
                    onReady(frameReady)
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
        frameReady = false
        alpha = 0f
        onReady(false)
        val old = worker
        worker = null
        if (old == null) return true
        old.close()
        // The worker releases the SurfaceTexture after its EGL window has detached.
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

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
