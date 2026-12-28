package com.airbridge.relay.receive

import com.airbridge.relay.data.ReceiverConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class NtfyReceiverTest {
    @Test fun tokenOnlyAppliesToExactServerOrigin() {
        val config = ReceiverConfig(true, "https://ntfy.example:8443/api", "topic", "token")
        assertEquals("token", NtfyReceiver.attachmentToken(config, "https://ntfy.example:8443/file/1"))
        assertEquals("", NtfyReceiver.attachmentToken(config, "https://ntfy.example/file/1"))
        assertEquals("", NtfyReceiver.attachmentToken(config, "https://ntfy.example.evil:8443/file/1"))
        assertEquals("", NtfyReceiver.attachmentToken(config, "http://ntfy.example:8443/file/1"))
        assertEquals("", NtfyReceiver.attachmentToken(config, "not-a-url"))
    }
}
