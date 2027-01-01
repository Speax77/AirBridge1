package com.airbridge.relay

import android.content.Intent
import android.provider.Telephony
import com.airbridge.relay.collect.SmsReceiver
import com.airbridge.relay.core.Dedupe
import com.airbridge.relay.core.EventType
import org.junit.Assert.*
import org.junit.Test

class SmsTest {
    @Test fun ordinaryAndCodeMessagesDecodeAndRepeatedDeliveryIsIgnored() {
        val receiver = SmsReceiver()
        fun sms(body: String): Intent {
            val text = body.toByteArray(Charsets.UTF_16BE)
            val header = "00000B915155214365F7000862101000000000".chunked(2)
                .map { it.toInt(16).toByte() }.toByteArray()
            return Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
                .putExtra("format", "3gpp")
                .putExtra("pdus", arrayOf(header + text.size.toByte() + text))
        }
        val plain = requireNotNull(receiver.parseEvent(sms("普通测试短信")))
        assertEquals(EventType.SMS, plain.type)
        assertEquals("普通测试短信", plain.body)
        assertNull(plain.code)
        assertFalse(Dedupe.isDuplicate(plain))
        assertTrue(Dedupe.isDuplicate(plain.copy()))
        val code = requireNotNull(receiver.parseEvent(sms("测试验证码 123456")))
        assertEquals("123456", code.code)
        assertFalse(Dedupe.isDuplicate(code))
        assertNull(receiver.parseEvent(sms("  ")))
    }
}
