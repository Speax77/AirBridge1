package com.airbridge.relay.ui

import kotlin.math.*

internal enum class SignalForm(val energy: Float = 1f, val speed: Float = 1f) {
    LISTEN, PAUSE(.24f, .32f), REST(.02f, .26f), SPLIT(.08f, .46f),
    WAVE, SEEK, BRIDGE, KNOT, FILTER, HISTORY, IRIS,
    INBOX, ORB, FORWARD, SHIELD, BELL
}

/**
 * 参数 i 是环向经度，j 是截面相位。每个 (i, j) 对应一个永久的粒子，
 * 所有投影都写入相同的坐标槽，避免切换形态时新建、抽样或丢弃粒子。
 */
internal class SignalGeometry {
    companion object {
        const val COLS = 216
        const val ROWS = 48
        const val SIZE = COLS * ROWS
        private const val TURN = 6.2831853f
    }

    val x = FloatArray(SIZE)
    val y = FloatArray(SIZE)
    val depth = FloatArray(SIZE)
    val light = FloatArray(SIZE)
    private val u = FloatArray(ROWS) { sin(it * TURN / ROWS) }
    private val v = FloatArray(ROWS) { cos(it * TURN / ROWS) }
    private val m = FloatArray(ROWS) { it / (ROWS - 1f) }
    private val ca = FloatArray(COLS) { cos((it + .5f) * TURN / COLS) }
    private val sa = FloatArray(COLS) { sin((it + .5f) * TURN / COLS) }

    private fun point(n: Int, px: Float, py: Float, l: Float, z: Float) {
        x[n] = px
        y[n] = py
        depth[n] = z
        light[n] = l.coerceIn(0f, 1f)
    }

    // 扫过一条空间曲线的柔性管面。切向量只需每个截面求一次。
    private fun tube(i: Int, cx: Float, cy: Float, dx: Float, dy: Float, radius: Float,
                     twist: Float, glow: Float, axisZ: Float, skew: Float = .28f) {
        val k = radius / sqrt(dx * dx + dy * dy + .00001f)
        val nx = -dy * k
        val ny = dx * k
        val p = cos(twist)
        val q = sin(twist)
        for (j in 0 until ROWS) {
            val lateral = u[j] * p - v[j] * q
            val depth = v[j] * p + u[j] * q
            val glint = max(0f, depth * .84f + lateral * .53f)
            point(i * ROWS + j, cx + nx * lateral - ny * depth * skew,
                cy + ny * lateral + nx * depth * skew,
                glow + .32f * glint * glint + .09f * u[j] + .06f * lateral, axisZ + radius * depth)
        }
    }

    fun project(form: SignalForm, t: Float, span: Float) {
        val roll = -.43f + .095f * sin(t)
        val rx = cos(roll)
        val ry = sin(roll)
        val breath = sin(t * 1.6f)
        for (i in 0 until COLS) {
            val a = (i + .5f) * TURN / COLS
            val c = ca[i]
            val s = sa[i]
            val side = if (c > 0f) 1f else -1f
            val phase = 2f * a + t
            val pulse = sin(phase)
            val crest = cos(3f * a - t)
            val glow = .36f + .18f * sin(2f * a - t + .84f) + .07f * c
            when (form) {
                SignalForm.LISTEN -> {
                    val r = .713f + .045f * crest
                    val tube = .245f + .044f * pulse
                    val lift = .134f * sin(2f * a - t) + .07f * cos(3f * a + t)
                    val p = cos(phase)
                    for (j in 0 until ROWS) {
                        val xx = u[j] * p - v[j] * pulse
                        val zz = u[j] * pulse + v[j] * p
                        val radius = r + tube * xx
                        val x = radius * c
                        val y = radius * s * .62f + (lift + .30f * zz) * .79f
                        val depth = .79f * s * radius - .62f * (lift + zz * .30f)
                        val scale = 1f + .1f * depth
                        val glint = max(0f, zz * .84f + xx * .53f)
                        point(i * ROWS + j, scale * (rx * x - ry * y), scale * (ry * x + rx * y),
                            glow + .03f + .2f * depth + .33f * glint * glint + .06f * u[j], depth)
                    }
                }
                SignalForm.PAUSE -> {
                    // 两束独立的纤维，端部自然收圆。
                    val yy = s * side
                    val width = .178f * sqrt((1f - yy.pow(8)).coerceAtLeast(0f))
                    val cx = side * (.327f + .018f * breath) + .02f * sin(yy * 3f + t)
                    val p = cos(yy * 2f + side * t)
                    val q = sin(yy * 2f + side * t)
                    for (j in 0 until ROWS) {
                        val r = u[j] * p + v[j] * q
                        val z = v[j] * p - u[j] * q
                        point(i * ROWS + j, cx + width * r, .686f * yy + .22f * width * z + side * .023f * breath,
                            .38f + .16f * z + .15f * r + .12f * pulse, z * width + .13f * side)
                    }
                }
                SignalForm.REST -> {
                    val r = .74f + .055f * pulse
                    val ripple = .028f * crest + .032f * breath
                    for (j in 0 until ROWS) {
                        val d = r + .34f * u[j]
                        point(i * ROWS + j, d * c, .23f * s * d + .075f * v[j] + ripple + .07f,
                            glow + .12f * s + .21f * v[j], s * d * .86f)
                    }
                }
                SignalForm.SPLIT, SignalForm.SEEK -> {
                    val seeking = form == SignalForm.SEEK
                    val gap = if (seeking) .125f + .105f * sin(3.4f * t) else .375f + .045f * breath
                    val bend = .57f + .045f * pulse
                    val cy = .627f * s + side * (if (seeking) .045f else .122f) * cos(t)
                    tube(i, c * bend + side * gap, cy, -s, c,
                        .041f + .193f * abs(c), phase + side * t,
                        .38f + .18f * pulse + .13f * s + .08f * crest, .22f * s + .12f * side)
                }
                SignalForm.WAVE, SignalForm.BRIDGE -> {
                    val link = form == SignalForm.BRIDGE
                    val f = i.toFloat() / (COLS - 1)
                    val falloff = sin(PI.toFloat() * f).coerceAtLeast(0f)
                    val x = (f - .5f) * 2f * span
                    val low = sin(1.5f * a - 1.45f * t)
                    val high = cos(2f * a + 1.45f * t)
                    val fold = sin(1.5f * a + .5f + 1.45f * t)
                    val sweep = cos(3f * a - 5f * t)
                    for (j in 0 until ROWS) {
                        val y = if (link) {
                            val strand = if (j < ROWS / 2) 1f else -1f
                            .47f * strand * low + .15f * v[j] + .07f * fold * u[j]
                        } else .64f * (low * (1f - m[j]) + high * m[j] + fold * u[j] * .32f)
                        point(i * ROWS + j, x, y * falloff,
                            (.2f + .69f * m[j] + .12f * fold + .11f * sweep) * falloff,
                            falloff * (.48f * v[j] + .26f * low))
                    }
                }
                SignalForm.KNOT -> {
                    val sn = sin(2f * a)
                    val cs = cos(2f * a)
                    val depth = sin(3f * a)
                    val tilt = .16f * breath
                    val x = .305f * (s + 2f * sn)
                    val y = .268f * (c - 2f * cs) + .105f
                    val dx = .305f * (c + 4f * cs)
                    val dy = .268f * (-s + 4f * sn)
                    tube(i, x - tilt * y, y + tilt * x, dx - tilt * dy, dy + tilt * dx,
                        .12f + .027f * pulse + .025f * depth, 3f * a - t,
                        .33f + .21f * depth + .15f * crest, depth * .52f)
                }
                SignalForm.FILTER -> {
                    val whirl = sin(3f * a - 1.65f * t)
                    for (j in 0 until ROWS) {
                        val slice = m[j]
                        val r = .153f + .746f * (1f - slice) * (1f - slice) + .045f * whirl
                        val h = -.55f + 1.22f * slice + .065f * u[j]
                        point(i * ROWS + j, c * r + .068f * pulse * u[j],
                            h + s * r * .315f + .048f * crest,
                            .33f + .13f * s + .17f * pulse + .16f * v[j] + .08f * whirl, s * r * .91f)
                    }
                }
                SignalForm.HISTORY -> {
                    for (layer in 0..2) {
                        val level = layer - 1f
                        val wobble = .048f * sin(2f * a + t + layer * 1.45f)
                        val rad = .777f + .38f * wobble
                        val sh = level * (.406f + .023f * breath)
                        val shine = .14f * cos(a - 2f * t + level * 1.5f)
                        for (k in 0 until ROWS / 3) {
                            val j = 3 * k
                            val r = rad + .094f * u[j]
                            val y = sh + .29f * r * s
                            point(i * ROWS + layer * (ROWS / 3) + k,
                                r * c + sh * .13f, y + .083f * v[j] + wobble - .088f * c,
                                .325f + .151f * s + shine + .18f * v[j], s * r * .92f)
                        }
                    }
                }
                SignalForm.IRIS -> {
                    val spoke = cos(7f * a - 1.4f * t)
                    val r = .618f + .076f * spoke
                    for (j in 0 until ROWS) {
                        val d = r + .208f * u[j]
                        point(i * ROWS + j, d * c - .14f * v[j] * s,
                            .91f * d * s + .12f * v[j] * c + .047f * pulse,
                            glow + .13f * spoke + .18f * v[j], .25f * s + .22f * v[j])
                    }
                }
                SignalForm.ORB, SignalForm.INBOX -> {
                    // 旋转球面，接收页把球核悬在一个向上张开的环形接收器内。
                    val inbox = form == SignalForm.INBOX
                    val tilt = .29f * sin(t)
                    val p = cos(a + t)
                    val q = sin(a + t)
                    for (j in 0 until ROWS) {
                        if (inbox && j % 2 == 0) {
                            val xx = p * u[j] + q * v[j]
                            val zz = p * v[j] - q * u[j]
                            val r = .745f + .198f * xx + .035f * crest
                            point(i * ROWS + j, c * r, .311f + s * r * .312f + .16f * zz - .132f * xx,
                                glow + .15f * s + .185f * zz, s * r * .93f)
                        } else {
                            val u1 = p * u[j] - q * v[j]
                            val v1 = p * v[j] + q * u[j]
                            val d = .743f + .048f * pulse * v1
                            val y = d * u1
                            val x = d * c * v1
                            val z = s * v1
                            val scale = if (inbox) .438f else 1f
                            val offset = if (inbox) -.291f + .089f * breath else 0f
                            point(i * ROWS + j, scale * (x - tilt * y),
                                offset + scale * (y + tilt * x + .052f * crest * z),
                                .329f + .209f * z + .17f * pulse + .125f * u[j], scale * d * z)
                        }
                    }
                }
                SignalForm.FORWARD -> {
                    val f = i / (COLS - 1f)
                    val b = (1f - f) * (1f - f)
                    val x = -.91f + 1.80f * f
                    val y = -.365f + 1.025f * b + .055f * pulse
                    val width = if (f < .69f) .131f + .038f * crest else (1f - f) * 1.42f
                    tube(i, x, y, 1.8f, -2.05f * (1f - f), width, phase, glow + .10f * crest, .26f * s)
                }
                SignalForm.SHIELD -> {
                    val x = if (s < 0f) (c * .94f).coerceIn(-.636f, .636f) else c * .636f
                    val y = when {
                        s < -.736f -> -.795f + .289f * abs(c)
                        s < 0f -> -.092f + .69f * s
                        else -> -.092f + .85f * s - .149f * abs(c) * s
                    }
                    val dx = if (s < 0f && s > -.736f) 0f else -s
                    val dy = if (s < -.736f) .29f * side else c
                    tube(i, x, y + .024f * pulse, dx, dy, .11f + .021f * crest, phase, glow, .25f * s)
                }
                SignalForm.BELL -> {
                    val skirt = .73f + .075f * pulse
                    for (j in 0 until ROWS) {
                        val f = m[j]
                        val r = skirt * (sqrt(f) - .40f * f + .39f * f * f * f * f)
                        point(i * ROWS + j, r * c, -.747f + 1.255f * f + .301f * r * s + .04f * crest,
                            glow + .11f * s + .176f * v[j], s * r * .90f)
                    }
                }
            }
        }
    }
}
