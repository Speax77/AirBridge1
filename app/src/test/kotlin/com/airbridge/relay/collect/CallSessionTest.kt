package com.airbridge.relay.collect

import org.junit.Assert.*
import org.junit.Test

class CallSessionTest {
    @Test fun answeredAndOutgoingHaveNoMissedEvent() {
        val session = CallSession()
        assertNotNull(session.ring(null, 1000))
        assertNull(session.ring("12345", 1150))
        session.answer()
        assertNull(session.end())
        session.answer()
        assertNull(session.end())
    }

    @Test fun lateNumberAndRapidRedialAreDistinct() {
        val session = CallSession()
        val call = session.ring(null, 4000)!!
        assertNull(session.ring("+86 138-0000-0000", 4100))
        assertSame(call, session.end())
        assertNull(session.end())
        assertTrue(call.matches(3950, 6000, "13800000000"))
        assertFalse(call.matches(1000, 6000, "13800000000"))
        assertFalse(call.matches(6100, 6000, "13800000000"))
        assertFalse(call.matches(3950, 6000, "13811111111"))
        assertNotNull(session.ring("13800000000", 7000))
    }

    @Test fun noGuessForHiddenOrUnmarkedCaller() {
        assertFalse(IncomingCall(8000, null).matches(8000, 10000, "13800000000"))
        assertNull(systemCallerLabel("通话已结束"))
        assertEquals("疑似诈骗", systemCallerLabel("快递 疑似诈骗"))
        assertEquals("外卖配送", systemCallerLabel("外卖"))
        assertEquals("快递配送", systemCallerLabel("快递"))
    }

    @Test fun independentSimCalls() {
        val first = CallSession()
        val second = CallSession()
        first.ring("12345", 5000)
        second.ring("99999", 5000)
        first.answer()
        assertNotNull(second.end())
        assertNull(first.end())
    }
}
