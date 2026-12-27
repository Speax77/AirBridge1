package com.airbridge.relay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TabPagerTest {
    @Test fun slowDragUsesTheSameThresholdInBothDirections() {
        assertEquals(1, snapTab(1.32f, true, 0f, 4))
        assertEquals(2, snapTab(1.38f, true, 0f, 4))
        assertEquals(2, snapTab(1.68f, false, 0f, 4))
        assertEquals(1, snapTab(1.62f, false, 0f, 4))
    }

    @Test fun reverseFromLastTabDoesNotReusePreviousForwardGesture() {
        assertEquals(3, snapTab(3.28f, false, -220f, 4))
        assertEquals(1, snapTab(1.24f, false, -520f, 2))
    }

    @Test fun flickUsesReleaseDirectionWithoutSkippingTheNeighbour() {
        assertEquals(2, snapTab(1.09f, true, 960f, 4))
        assertEquals(1, snapTab(1.88f, false, -960f, 4))
        assertEquals(2, snapTab(1.8f, true, 5200f, 4))
    }

    @Test fun edgesDoNotWrapOrReachHiddenTabs() {
        assertEquals(0, snapTab(0f, false, -1200f, 4))
        assertEquals(2, snapTab(2f, true, 1200f, 2))
        assertEquals(4, snapTab(4f, true, 1200f, 4))
    }
}
