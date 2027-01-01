package com.airbridge.relay.ui

import org.junit.Assert.*
import org.junit.Test

class TabPagerTest {
    @Test fun lensCenterTracksFractionalPositionAndRtl() {
        val ltr = glassLensBounds(360f, 60f, 3, .5f, false, 0f, 4f)
        val rtl = glassLensBounds(360f, 60f, 3, .5f, true, 0f, 4f)
        assertEquals(120f, ltr.center.x, .001f)
        assertEquals(240f, rtl.center.x, .001f)
        assertEquals(96f, ltr.width, .001f)
        assertEquals(52f, ltr.height, .001f)
    }

    @Test fun pressLiftsPastBothEdgesAndReleaseReturnsToRest() {
        val rest = glassLensBounds(360f, 60f, 3, 1f, false, 0f, 4f)
        val press = glassLensBounds(360f, 60f, 3, 1f, false, 1f, 4f)
        assertTrue(rest.top > 0f && rest.bottom < 60f)
        assertTrue(press.top < 0f && press.bottom > 60f)
        assertTrue(press.width > rest.width && press.width < 120f)
        assertEquals(press.center.y, rest.center.y, .001f)
    }

    @Test fun referenceCapsuleProportionsAtRestAndWhileHeld() {
        val rest = glassLensBounds(1064f, 167f, 3, 1f, false, 0f, 10.5f)
        val held = glassLensBounds(1064f, 167f, 3, 1f, false, 1f, 10.5f)
        assertEquals(282f, rest.width, 2f)
        assertEquals(146f, rest.height, 1f)
        assertEquals(318f, held.width, 2f)
        assertEquals(191f, held.height, 1f)
    }

    @Test fun releaseKeepsShrinkingFromTheVisibleHeightWithoutRebound() {
        assertTrue(LensReturn.durationMillis in 280..350)
        for (start in listOf(.12f, .5f, 1f)) {
            var previous = glassLensBounds(360f, 60f, 3, 1f, false, start, 4f)
            for (ms in 1..LensReturn.durationMillis) {
                val progress = LensReturn.easing.transform(ms.toFloat() / LensReturn.durationMillis)
                val box = glassLensBounds(360f, 60f, 3, 1f, false, start * (1f - progress), 4f)
                assertTrue(box.height <= previous.height + .001f)
                assertTrue(box.width <= previous.width + .001f)
                assertEquals(previous.center.x, box.center.x, .001f)
                previous = box
            }
            assertEquals(52f, previous.height, .001f)
            assertEquals(96f, previous.width, .001f)
        }
    }

    @Test fun releaseRetainsSomeWidthAsTheTopAndBottomClose() {
        val halfway = glassLensBounds(360f, 60f, 3, 1f, false, .5f, 4f)
        assertTrue(halfway.width > (96f + 108f) / 2f)
        assertEquals((52f + 68.7f) / 2f, halfway.height, .001f)
    }

    @Test fun dragDoesNotSwallowTwoTargetsOrClipEnds() {
        for (width in listOf(296f, 360f, 420f)) {
            for (i in -1..21) {
                val lens = glassLensBounds(width, 60f, 3, i / 10f, false, 1.1f, 4f)
                assertTrue(lens.width > lens.height)
                assertTrue(lens.width < width / 3)
                assertTrue(lens.right <= width && lens.left >= 0f)
            }
        }
    }

    @Test fun noHitOutsideAndRtlReversesTargets() {
        assertEquals(0, barTapIndex(319f, 320f, 3, true))
        assertNull(barTapIndex(-1f, 320f, 3, false))
        assertNull(barTapIndex(321f, 320f, 3, false))
    }

    @Test fun echoThreeTargetsIncludeBothEnds() {
        assertEquals(0, barTapIndex(0f, 300f, 3, false))
        assertEquals(1, barTapIndex(101f, 300f, 3, false))
        assertEquals(2, barTapIndex(300f, 300f, 3, false))
    }
}
