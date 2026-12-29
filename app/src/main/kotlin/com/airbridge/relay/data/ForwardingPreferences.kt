package com.airbridge.relay.data

import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ForwardingPreferences(
    val paused: Boolean = false,
    val smsEnabled: Boolean = true,
    val notificationEnabled: Boolean = false,
    val callEnabled: Boolean = true,
    val notificationPackages: Set<String> = emptySet(),
    val requiresReview: Boolean = false
) {
    fun acceptsNotification(pkg: String): Boolean =
        !requiresReview && notificationEnabled && pkg in notificationPackages && pkg !in EXCLUDED_PACKAGES

    fun accepts(event: RelayEvent): Boolean = when (event.type) {
        EventType.TEST -> !paused
        EventType.SMS -> !requiresReview && smsEnabled
        EventType.NOTIFICATION -> acceptsNotification(event.source)
        EventType.CALL, EventType.MISSED_CALL -> !requiresReview && callEnabled
    }

    companion object {
        const val DEDUPE_SECONDS = 30
        val EXCLUDED_PACKAGES: Set<String> = setOf(
            "com.speax77.q",
            "com.airbridge.relay",
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher3",
            "com.miui.home",
            "com.miui.securitycenter",
            "com.hihonor.launcher",
            "com.hihonor.systemmanager",
            "com.huawei.systemmanager"
        )
    }
}

/** Only used to read and retire settings from versions before Q 0.3. */
@Serializable
private data class LegacyForwardingPreferences(
    val paused: Boolean = false,
    val smsEnabled: Boolean = true,
    val notificationEnabled: Boolean = false,
    val callEnabled: Boolean = true,
    val notificationMode: String = "BLACKLIST",
    val notificationPackages: Set<String> = emptySet(),
    val keywordInclude: List<String> = emptyList(),
    val keywordExclude: List<String> = emptyList(),
    val quietHoursEnabled: Boolean = false,
    val dedupeSeconds: Int = ForwardingPreferences.DEDUPE_SECONDS
)

internal fun migrateForwardingPreferences(json: Json, previous: String?, legacy: String?): ForwardingPreferences {
    val closed = ForwardingPreferences(
        paused = true, smsEnabled = false, callEnabled = false, requiresReview = true
    )
    if (previous != null) {
        return runCatching { json.decodeFromString<ForwardingPreferences>(previous) }.getOrDefault(closed)
    }
    if (legacy == null) return ForwardingPreferences()
    val old = runCatching { json.decodeFromString<LegacyForwardingPreferences>(legacy) }.getOrElse { return closed }
    val selected = if (old.notificationMode == "WHITELIST") {
        old.notificationPackages - ForwardingPreferences.EXCLUDED_PACKAGES
    } else emptySet()
    val review = old.keywordInclude.any { it.isNotBlank() } ||
        old.keywordExclude.any { it.isNotBlank() } || old.quietHoursEnabled ||
        old.dedupeSeconds > ForwardingPreferences.DEDUPE_SECONDS ||
        (old.notificationEnabled && old.notificationMode != "WHITELIST")
    return ForwardingPreferences(
        paused = old.paused,
        smsEnabled = old.smsEnabled,
        notificationEnabled = old.notificationEnabled && selected.isNotEmpty(),
        callEnabled = old.callEnabled,
        notificationPackages = selected,
        requiresReview = review
    )
}
