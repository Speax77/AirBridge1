package com.airbridge.relay.send

import org.junit.Assert.assertEquals
import org.junit.Test

class BarkKeyTest {
    private val key = "AbCdEf1234567890XyZwVu"

    @Test fun plainKeyStaysIntact() {
        assertEquals(key, BarkSender.extractKey(key))
        assertEquals(key, BarkSender.extractKey("  $key \n"))
        assertEquals(key, BarkSender.extractKey("\"$key\""))
        assertEquals(key, BarkSender.extractKey("`$key`"))
    }

    @Test fun urlAndAddressWithKey() {
        assertEquals(key, BarkSender.extractKey("https://api.day.app/$key"))
        assertEquals(key, BarkSender.extractKey("https://api.day.app/$key/"))
        assertEquals(key, BarkSender.extractKey("https://api.day.app/$key?group=test"))
        assertEquals(key, BarkSender.extractKey("(https://api.day.app/$key)"))
        assertEquals(key, BarkSender.extractKey("api.day.app/$key/"))
        assertEquals(key, BarkSender.extractKey("https://api.day.app/$key/标题/内容?group=g&ttl=300&icon=https://x.y/z.png"))
    }

    @Test fun curlExamplesCopiedFromBarkHome() {
        val get = "curl -X GET 'https://api.day.app/$key/测试标题/测试内容?group=example&ttl=604800'"
        assertEquals(key, BarkSender.extractKey(get))

        val post = "curl -X POST https://api.day.app/$key \\\n" +
            "  -d \"title=测试标题\" \\\n" +
            "  -d \"body=测试内容\" \\\n" +
            "  -d \"group=example\""
        assertEquals(key, BarkSender.extractKey(post))

        val json = """curl -X POST https://api.day.app/push \
            |  -H "Content-Type: application/json" \
            |  -d '{
            |    "device_key": "$key",
            |    "title": "测试标题",
            |    "body": "测试内容"
            |  }'""".trimMargin()
        assertEquals(key, BarkSender.extractKey(json))

        assertEquals(key, BarkSender.extractKey("""{"device_key":"$key","title":"t","body":"b"}"""))
    }

    @Test fun labeledAndNoisyText() {
        assertEquals(key, BarkSender.extractKey("Device Key: $key"))
        assertEquals(key, BarkSender.extractKey("device_key=$key"))
        assertEquals(key, BarkSender.extractKey("设备密钥：$key"))
        assertEquals(key, BarkSender.extractKey("密钥: $key"))
        assertEquals(key, BarkSender.extractKey("我的密钥是 $key"))
        // 零宽字符、BOM、不换行空格混在 Key 里也能清掉
        assertEquals(key, BarkSender.extractKey("\uFEFF\u200B$key\u200B\u00A0"))
    }

    @Test fun selfHostedSubPathAndCustomKeyFormat() {
        assertEquals(key, BarkSender.extractKey("https://bark.example.com/bark/$key/标题/内容"))
        val uuid = "1f00d859-d445-a5b3-a398-d99d53a6c2ba"
        assertEquals(uuid, BarkSender.extractKey("https://bark.example.com:8443/$uuid/"))
        assertEquals(uuid, BarkSender.extractKey(uuid))
    }

    @Test fun garbageIsNotSentAsKey() {
        assertEquals("", BarkSender.extractKey("https://api.day.app/push"))
        assertEquals("", BarkSender.extractKey("curl -X POST https://api.day.app/push -d '{}'"))
        assertEquals("", BarkSender.extractKey("https://api.day.app/title/body"))
        assertEquals("", BarkSender.extractKey("Bark 首页的密钥"))
        assertEquals("", BarkSender.extractKey("   "))
    }

    @Test fun barkErrorExplainsUnknownDeviceKey() {
        val body = """{"code":400,"message":"failed to get device token: record not found","timestamp":1790000000}"""
        assertEquals(
            "Bark 不认这个 Device Key：请在 Bark 首页点「复制」菜单，选「复制密钥」或「复制地址和密钥」后重新粘贴；自建服务器请核对服务器地址与 Key 是否匹配",
            BarkSender.barkError(400, body)
        )
        assertEquals(
            "Bark 返回 400：some other error",
            BarkSender.barkError(400, """{"code":400,"message":"some other error"}""")
        )
        assertEquals("Bark 返回 500：internal error", BarkSender.barkError(500, """{"code":500,"message":"internal error"}"""))
        assertEquals("Bark 返回 502", BarkSender.barkError(502, ""))
    }
}
