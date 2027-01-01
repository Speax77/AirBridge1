package com.airbridge.relay.send

import com.airbridge.relay.core.EventType
import org.junit.Assert.assertEquals
import org.junit.Test

class BarkGroupTest {
    @Test fun forwardingUsesSeparateEchoGroups() {
        assertEquals("Echo · 短信", BarkSender.groupName(EventType.SMS))
        assertEquals("Echo · 通知", BarkSender.groupName(EventType.NOTIFICATION))
        assertEquals("Echo · 来电", BarkSender.groupName(EventType.CALL))
        assertEquals("Echo · 未接来电", BarkSender.groupName(EventType.MISSED_CALL))
        assertEquals("Echo · 测试", BarkSender.groupName(EventType.TEST))
    }
}
