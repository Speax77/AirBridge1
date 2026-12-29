package com.airbridge.relay

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbridge.relay.data.ChannelSecretStore
import com.airbridge.relay.send.ContentCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QKeyStoreTest {
    @Test fun deviceKeystoreWrapsAndAuthenticatesContentKey() {
        val key = ContentCipher.generateKey()
        val wrapped = requireNotNull(ChannelSecretStore.protect("device-smoke", key))
        val second = requireNotNull(ChannelSecretStore.protect("device-smoke", key))
        assertTrue(ChannelSecretStore.isProtected(wrapped))
        assertNotEquals(key, wrapped)
        assertNotEquals(wrapped, second)
        assertEquals(key, ChannelSecretStore.reveal("device-smoke", wrapped))
        assertEquals(key, ChannelSecretStore.reveal("device-smoke", second))
        assertNull(ChannelSecretStore.reveal("wrong-channel", wrapped))
        assertNull(ChannelSecretStore.reveal("device-smoke", key))
        val i = wrapped.length / 2
        val changed = wrapped.substring(0, i) + (if (wrapped[i] == 'A') 'B' else 'A') + wrapped.substring(i + 1)
        assertNull(ChannelSecretStore.reveal("device-smoke", changed))
        val wire = ContentCipher.seal(key, "smoke", "Q 加密测试")
        val restored = ChannelSecretStore.reveal("device-smoke", wrapped)
        assertNotNull(restored)
        assertEquals("Q 加密测试", ContentCipher.open(restored!!, "smoke", wire, 128))
    }
}
