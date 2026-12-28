package com.airbridge.relay.ui.fluid

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** A bounded height field with reflecting walls, damping and conserved mean level. */
internal class LiquidSurface {
    companion object {
        const val SAMPLES = 48
        const val LEVEL = .085f
        private const val STEP = 1f / 120f
    }

    val heights = FloatArray(SAMPLES)
    private val speeds = FloatArray(SAMPLES)
    private var debt = 0f
    var moving = false
        private set

    fun disturb(position: Float, strength: Float, horizontal: Float = 0f) {
        val x = position.coerceIn(0f, 1f)
        val impulse = strength.coerceIn(-1.25f, 1.25f)
        val slosh = horizontal.coerceIn(-.65f, .65f)
        for (i in speeds.indices) {
            val sample = i.toFloat() / (SAMPLES - 1)
            val delta = sample - x
            speeds[i] += impulse * exp(-delta * delta * 80f) - slosh * (2f * sample - 1f)
        }
        centerAndBound(speeds, 2f)
        moving = true
    }

    fun advance(dt: Float, drag: Float, energy: Float, clock: Float) {
        debt = (debt + dt.coerceIn(0f, .05f)).coerceAtMost(.05f)
        // The wave travels across the cavity, reflects at the edges and loses energy over time.
        val tilt = (-drag * .27f + sin(clock * .85f) * energy * .012f).coerceIn(-.32f, .32f)
        val damping = if (energy > .5f) 3.2f else 4.8f
        while (debt >= STEP) {
            for (i in heights.indices) {
                val h = heights[i]
                val left = heights[(i - 1).coerceAtLeast(0)]
                val right = heights[(i + 1).coerceAtMost(SAMPLES - 1)]
                val x = 2f * i / (SAMPLES - 1) - 1f
                // Stable Courant ratio at 120 Hz: c·dt/dx ≈ 0.21.
                val accel = 625f * (left + right - 2f * h) - 12f * h - damping * speeds[i] + 14f * tilt * x
                speeds[i] = (speeds[i] + accel * STEP).coerceIn(-2f, 2f)
            }
            centerAndBound(speeds, 2f)
            for (i in heights.indices) {
                heights[i] = (heights[i] + speeds[i] * STEP).coerceIn(-.22f, .22f)
            }
            centerAndBound(heights, .22f)
            debt -= STEP
        }
        moving = heights.any { abs(it) > .025f } || speeds.any { abs(it) > .10f }
    }

    private fun centerAndBound(values: FloatArray, limit: Float) {
        val mean = values.average().toFloat()
        var peak = 0f
        for (i in values.indices) {
            values[i] -= mean
            peak = maxOf(peak, abs(values[i]))
        }
        if (peak > limit) {
            val scale = limit / peak
            for (i in values.indices) values[i] *= scale
        }
    }
}
