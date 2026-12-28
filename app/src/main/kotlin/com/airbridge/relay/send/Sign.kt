package com.airbridge.relay.send

import org.json.JSONObject
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Sign {

    fun hmacSha256Hex(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    /** 读取响应体里的整数字段，缺失或解析失败返回 null。 */
    fun jsonInt(body: String, name: String): Int? =
        runCatching { JSONObject(body).optInt(name, Int.MIN_VALUE) }.getOrNull()
            ?.takeIf { it != Int.MIN_VALUE }

}
