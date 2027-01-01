package com.airbridge.relay.ui

import com.airbridge.relay.core.SendActivity
import org.junit.Assert.assertEquals
import org.junit.Test

class RelayIndicatorTest {
    @Test fun serviceStateAlwaysOverridesOldActivity() {
        val pending = SendActivity(100L, true)
        assertEquals(RingState.OFF, ringState(false, true, false, pending, 200L))
        assertEquals(RingState.PAUSED, ringState(true, true, true, pending, 200L))
        assertEquals(RingState.STOPPED, ringState(true, false, false, pending, 200L))
        assertEquals(RingState.LISTENING, ringState(true, true, false, null, 200L))
    }

    @Test fun fastAndSlowSendsReturnToGreen() {
        val sent = SendActivity(100L, false)
        assertEquals(RingState.SENDING, ringState(true, true, false, sent, 180L))
        assertEquals(RingState.LISTENING, ringState(true, true, false, sent, 780L))
        assertEquals(RingState.SENDING, ringState(true, true, false, sent.copy(inFlight = true), 5000L))
    }

    @Test fun failureHasPriorityThenRestoresListener() {
        val failure = SendActivity(100L, false, 120L)
        assertEquals(RingState.FAILED, ringState(true, true, false, failure, 150L))
        assertEquals(RingState.LISTENING, ringState(true, true, false, failure, 2320L))
    }
}
