package com.airbridge.relay.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Deterministic spherical particle cloud; positions and draw buffers are reused for every frame. */
internal class ParticleMesh {
    companion object {
        const val SIZE = 1152
        const val BANDS = 6
    }

    private val x = FloatArray(SIZE)
    private val y = FloatArray(SIZE)
    private val z = FloatArray(SIZE)
    val points = Array(BANDS) { FloatArray(SIZE * 2) }
    val counts = IntArray(BANDS)

    init {
        val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
        for (i in 0 until SIZE) {
            val height = 1f - 2f * (i + .5f) / SIZE
            val longitude = i * goldenAngle
            val horizontal = sqrt(1f - height * height)
            val spread = ((i * 211) % SIZE + .5f) / SIZE
            // A mixture of near-surface and interior particles gives depth without a solid boundary.
            val radius = if (i % 5 == 0) .30f + .48f * spread else .84f + .16f * spread
            x[i] = radius * horizontal * cos(longitude)
            y[i] = radius * height
            z[i] = radius * horizontal * sin(longitude)
        }
    }

    fun project(phase: Float, ripple: Float) {
        counts.fill(0)
        val spin = phase * .72f
        val tilt = .24f + .10f * sin(phase * .6f)
        val sinSpin = sin(spin)
        val cosSpin = cos(spin)
        val sinTilt = sin(tilt)
        val cosTilt = cos(tilt)
        val breath = 1f + .018f * sin(phase * 1.4f)
        for (i in x.indices) {
            val px = x[i] * cosSpin + z[i] * sinSpin
            val zr = z[i] * cosSpin - x[i] * sinSpin
            val py = y[i] * cosTilt - zr * sinTilt
            val depth = (y[i] * sinTilt + zr * cosTilt).coerceIn(-1f, 1f)
            val perspective = (1f + depth * .075f) * breath
            val burst = if (ripple in 0f..1f && ripple < 1f) {
                val radius = sqrt(px * px + py * py)
                (1f - abs(radius - ripple) / .26f).coerceIn(0f, 1f) *
                    (1f - ripple) * .16f
            } else 0f
            val level = (.5f + depth * .44f + burst).coerceIn(0f, .999f)
            val band = (level * BANDS).toInt()
            val offset = counts[band]
            points[band][offset] = px * (perspective + burst)
            points[band][offset + 1] = py * (perspective + burst)
            counts[band] = offset + 2
        }
    }
}
