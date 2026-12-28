package com.airbridge.relay.ui.fluid

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.view.Choreographer
import android.util.Log
import kotlin.math.max

internal class FluidWorker(
    private val context: Context,
    private val texture: SurfaceTexture,
    private val nativeHz: Float,
    private val onReady: (Boolean) -> Unit
) {
    @Volatile var scene = FluidScene()
    @Volatile var touch = FluidTouch()
    @Volatile private var wantRunning = false
    @Volatile private var closing = false
    private val thread = HandlerThread("Q-fluid").apply { start() }
    private val handler = Handler(thread.looper)
    private var renderer: FluidRenderer? = null
    private var choreographer: Choreographer? = null
    private var lastDraw = 0L
    private var missedFrames = 0
    private var reduced = false
    private var firstFrame = true

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(timeNanos: Long) {
            val engine = renderer ?: return
            if (!wantRunning || closing) return
            val input = touch
            val current = scene
            val targetHz = when {
                input.down || engine.isAnimating -> if (reduced) minOf(nativeHz, 60f) else nativeHz
                current.status == FluidStatus.PAUSED -> minOf(nativeHz, 24f)
                current.status == FluidStatus.ERROR -> minOf(nativeHz, 40f)
                else -> minOf(nativeHz, 30f)
            }
            val interval = (1_000_000_000.0 / targetHz).toLong()
            if (lastDraw == 0L || timeNanos - lastDraw >= interval * .84) {
                val dt = if (lastDraw == 0L) .016f else ((timeNanos - lastDraw) * 1e-9f).coerceIn(.006f, .05f)
                lastDraw = timeNanos
                val start = System.nanoTime()
                try {
                    engine.render(current, input, dt)
                    if (firstFrame) {
                        firstFrame = false
                        onReady(true)
                    }
                    if (System.nanoTime() - start > max(interval * 1.4, 15_000_000.0)) {
                        missedFrames++
                    } else {
                        missedFrames = max(0, missedFrames - 1)
                    }
                    if (missedFrames >= 12 && !reduced) {
                        reduced = true
                        engine.reduceQuality()
                    }
                } catch (failure: RuntimeException) {
                    Log.w("QFluid", "Fluid renderer unavailable", failure)
                    release()
                    return
                }
            }
            if (wantRunning && !closing) choreographer?.postFrameCallback(this)
        }
    }

    fun setRunning(active: Boolean) {
        if (closing || wantRunning == active) return
        wantRunning = active
        handler.post {
            if (closing) return@post
            if (wantRunning && renderer == null) {
                try {
                    renderer = FluidRenderer(context, texture, if (nativeHz >= 90f) 160 else 128)
                    lastDraw = 0L
                    missedFrames = 0
                    reduced = false
                    firstFrame = true
                    choreographer = Choreographer.getInstance()
                    choreographer?.postFrameCallback(frame)
                } catch (failure: RuntimeException) {
                    Log.w("QFluid", "No compatible OpenGL ES fluid surface", failure)
                    release()
                }
            } else if (wantRunning) {
                // A rapid pause/resume may retain EGL while the UI has hidden its old frame.
                firstFrame = true
                lastDraw = 0L
                choreographer?.removeFrameCallback(frame)
                choreographer?.postFrameCallback(frame)
            } else {
                release()
            }
        }
    }

    fun close() {
        if (closing) return
        closing = true
        wantRunning = false
        handler.post {
            release()
            texture.release()
            thread.quitSafely()
        }
    }

    private fun release() {
        choreographer?.removeFrameCallback(frame)
        choreographer = null
        renderer?.close()
        renderer = null
        onReady(false)
    }
}
