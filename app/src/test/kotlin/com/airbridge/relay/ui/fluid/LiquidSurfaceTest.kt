package com.airbridge.relay.ui.fluid

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidSurfaceTest {
    @Test fun beginsWithLevelRestingSurface() {
        val liquid = LiquidSurface()
        assertEquals(48, liquid.heights.size)
        liquid.advance(1f / 30f, 0f, 0f, 0f)
        assertTrue(liquid.heights.all { it == 0f })
        assertFalse(liquid.moving)
    }

    @Test fun tapMakesWavesTravelAndSettle() {
        val liquid = LiquidSurface()
        liquid.disturb(.22f, 1.1f)
        repeat(20) { liquid.advance(1f / 120f, 0f, 1f, 0f) }
        assertTrue(liquid.moving)
        assertTrue(liquid.heights[10] > liquid.heights[40] + .035f)
        repeat(90) { liquid.advance(1f / 120f, 0f, 1f, 0f) }
        assertTrue(liquid.heights[29] > liquid.heights[10] + .003f)
        repeat(1200) { liquid.advance(1f / 120f, 0f, 0f, 0f) }
        assertTrue(liquid.heights.all { abs(it) < .001f })
        assertFalse(liquid.moving)
    }

    @Test fun horizontalSwipesTiltLiquidInOppositeDirections() {
        val right = LiquidSurface()
        val left = LiquidSurface()
        right.disturb(.5f, 0f, .55f)
        left.disturb(.5f, 0f, -.55f)
        repeat(20) {
            right.advance(1f / 120f, 0f, 0f, 0f)
            left.advance(1f / 120f, 0f, 0f, 0f)
        }
        assertTrue(right.heights.first() > right.heights.last() + .05f)
        for (i in right.heights.indices) {
            assertEquals(right.heights[i], -left.heights[i], .0001f)
        }
    }

    @Test fun rapidRepeatedSwipesStayFiniteBoundedAndConserveLevel() {
        val liquid = LiquidSurface()
        val rng = Random(99)
        repeat(6000) { i ->
            liquid.disturb(rng.nextFloat(), (rng.nextFloat() - .5f) * 4f, (rng.nextFloat() - .5f) * 2f)
            liquid.advance(if (i % 9 == 0) .2f else 1f / 60f, rng.nextFloat() * 2f - 1f, 1.25f, i / 60f)
            assertTrue(liquid.heights.all { it.isFinite() && abs(it) <= .220001f })
            assertEquals(0.0, liquid.heights.average(), .000001)
        }
    }

    @Test fun displayRefreshRateDoesNotChangeFluidTrajectory() {
        val a = LiquidSurface()
        val b = LiquidSurface()
        a.disturb(.45f, .8f, -.2f)
        b.disturb(.45f, .8f, -.2f)
        repeat(30) { a.advance(1f / 30f, 0f, 0f, 0f) }
        repeat(120) { b.advance(1f / 120f, 0f, 0f, 0f) }
        for (i in a.heights.indices) assertEquals(a.heights[i], b.heights[i], .001f)
    }
}
