package com.airbridge.relay.send

import org.json.JSONObject

object Sign {
    fun jsonInt(body: String, name: String): Int? =
        runCatching { JSONObject(body).optInt(name, Int.MIN_VALUE) }.getOrNull()
            ?.takeIf { it != Int.MIN_VALUE }

}
