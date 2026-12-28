package com.airbridge.relay.send

import org.junit.Assert.assertEquals
import org.junit.Test

class SenderRegistryTest {
    @Test fun onlySupportedChannelsAreRegistered() {
        val ids = SenderRegistry.all().map { it.id }
        assertEquals(listOf("bark", "ntfy", "desktop", "email", "webhook"), ids)
    }
}
