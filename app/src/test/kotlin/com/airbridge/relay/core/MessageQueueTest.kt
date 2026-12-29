package com.airbridge.relay.core

import com.airbridge.relay.data.ForwardingPreferences
import com.airbridge.relay.data.toEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageQueueTest {
    private val sms = RelayEvent(EventType.SMS, "source", "SMS", "message")
    private val test = RelayEvent(EventType.TEST, "test", "test", "test")

    @Test fun pausedStillCollectsEligibleEventsButDoesNotSend() {
        assertTrue(ForwardingPreferences(paused = true).accepts(sms))
        assertFalse(ForwardingPreferences(paused = true, smsEnabled = false).accepts(sms))
        assertFalse(ForwardingPreferences(paused = true).accepts(test))
        assertFalse(MessageQueue.canSend(sms.toEntity(), null, true, true, false))
    }

    @Test fun senderDisabledOnlyAllowsExplicitTestAndReceiverNeverSends() {
        val testRow = test.toEntity().copy(id = 9)
        val smsRow = sms.toEntity().copy(id = 10)
        assertTrue(MessageQueue.canSend(smsRow, null, true, false, false))
        assertFalse(MessageQueue.canSend(smsRow, 10, false, false, false))
        assertFalse(MessageQueue.canSend(testRow, null, false, false, false))
        assertTrue(MessageQueue.canSend(testRow, 9, false, false, false))
        assertFalse(MessageQueue.canSend(testRow, 9, false, true, false))
        assertFalse(MessageQueue.canSend(testRow, 9, true, false, true))
    }
}
