package com.airbridge.relay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabPagerTest {
    @Test fun lensCenterTracksFractionalPositionAndRtl() {
        val ltr = glassLensBounds(350f, 58f, 5, 1.5f, false, 0f, 4f)
        val rtl = glassLensBounds(350f, 58f, 5, 1.5f, true, 0f, 4f)
        assertEquals(140f, ltr.center.x, .001f)
        assertEquals(210f, rtl.center.x, .001f)
        assertEquals(62f, ltr.width, .001f)
    }

    @Test fun movingLensStretchesAndRemainsWithinPill() {
        val atRest = glassLensBounds(350f, 58f, 5, 1.5f, false, 0f, 4f)
        val moving = glassLensBounds(350f, 58f, 5, 1.5f, false, 1f, 4f)
        org.junit.Assert.assertTrue(moving.width > atRest.width)
        org.junit.Assert.assertTrue(moving.height < atRest.height)
        val last = glassLensBounds(350f, 58f, 5, 5f, false, 1f, 4f)
        org.junit.Assert.assertTrue(last.right <= 348f)
    }

    @Test fun fourTabTapTargetsAreExactAcrossTheFullWidth() {
        assertEquals(0, barTapIndex(0f, 320f, 4, false))
        assertEquals(1, barTapIndex(80f, 320f, 4, false))
        assertEquals(2, barTapIndex(160f, 320f, 4, false))
        assertEquals(3, barTapIndex(320f, 320f, 4, false))
        assertEquals(0, barTapIndex(319f, 320f, 4, true))
        org.junit.Assert.assertNull(barTapIndex(-1f, 320f, 4, false))
        org.junit.Assert.assertNull(barTapIndex(321f, 320f, 4, false))
    }

    @Test fun lensRemainsWithinGlassAndSettlesAfterCompression() {
        val rest = glassLensBounds(320f, 64f, 4, 1f, false, 0f, 5f)
        val press = glassLensBounds(320f, 64f, 4, 1f, false, -.56f, 5f)
        val motion = glassLensBounds(320f, 64f, 4, 1.5f, false, 1f, 5f)
        org.junit.Assert.assertTrue(press.width < rest.width)
        org.junit.Assert.assertTrue(motion.width > rest.width)
        org.junit.Assert.assertTrue(motion.height < rest.height)
        org.junit.Assert.assertTrue(glassLensBounds(320f, 64f, 4, 0f, false, 1f, 5f).left >= 2.5f)
    }

    @Test fun echoThreeTargetsIncludeBothEnds() {
        assertEquals(0, barTapIndex(0f, 300f, 3, false))
        assertEquals(1, barTapIndex(101f, 300f, 3, false))
        assertEquals(2, barTapIndex(300f, 300f, 3, false))
    }
}
