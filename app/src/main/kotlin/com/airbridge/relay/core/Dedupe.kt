package com.airbridge.relay.core

import com.airbridge.relay.data.ForwardingPreferences

/** 进程内去重：同来源同内容在窗口期内只转发一次（长短信分段、重复广播都会命中）。 */
object Dedupe {
    private const val MAX_ENTRIES = 500

    private val seen = object : LinkedHashMap<String, Long>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun isDuplicate(event: RelayEvent): Boolean {
        if (event.type == EventType.CALL || event.type == EventType.MISSED_CALL) return false
        val key = "${event.type.wire}|${event.source}|${event.title.hashCode()}|${event.body.hashCode()}"
        val now = System.currentTimeMillis()
        val last = seen[key]
        if (last != null && now - last < ForwardingPreferences.DEDUPE_SECONDS * 1000L) return true
        seen[key] = now
        return false
    }
}
