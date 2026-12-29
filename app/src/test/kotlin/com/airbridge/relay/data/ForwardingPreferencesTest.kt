package com.airbridge.relay.data

import com.airbridge.relay.core.EventType
import com.airbridge.relay.core.RelayEvent
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ForwardingPreferencesTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mail = "com.example.mail"
    private val chat = "com.example.chat"
    private val sms = RelayEvent(EventType.SMS, "test", "SMS", "message")
    private val test = RelayEvent(EventType.TEST, "test", "Test", "test")
    private val call = RelayEvent(EventType.CALL, "call", "Call", "message")

    @Test fun newInstallKeepsBasicTogglesAndNoNotificationApps() {
        val prefs = migrateForwardingPreferences(json, null, null)
        assertTrue(prefs.accepts(sms))
        assertTrue(prefs.accepts(call))
        assertTrue(prefs.accepts(test))
        assertFalse(prefs.acceptsNotification(mail))
        assertFalse(prefs.requiresReview)
    }

    @Test fun explicitAppListAndSwitchRestrictNotifications() {
        val prefs = ForwardingPreferences(notificationEnabled = true,
            notificationPackages = setOf(mail, "com.android.systemui", "com.speax77.q"))
        assertTrue(prefs.acceptsNotification(mail))
        assertFalse(prefs.acceptsNotification(chat))
        assertFalse(prefs.acceptsNotification("com.android.systemui"))
        assertFalse(prefs.acceptsNotification("com.speax77.q"))
        assertFalse(prefs.copy(notificationEnabled = false).acceptsNotification(mail))
        assertFalse(prefs.copy(requiresReview = true).acceptsNotification(mail))
    }

    @Test fun preservesLegacyExplicitAppsAndEssentialSwitches() {
        val prefs = migrateForwardingPreferences(json, null, """
            {"paused":true,"smsEnabled":false,"callEnabled":false,"notificationEnabled":true,
              "notificationMode":"WHITELIST","notificationPackages":["$mail","com.android.systemui"]}
        """.trimIndent())
        assertEquals(setOf(mail), prefs.notificationPackages)
        assertTrue(prefs.acceptsNotification(mail))
        assertFalse(prefs.acceptsNotification(chat))
        assertFalse(prefs.accepts(sms))
        assertFalse(prefs.accepts(call))
        assertFalse(prefs.accepts(test))
        assertTrue(prefs.paused)
        assertFalse(prefs.requiresReview)
    }

    @Test fun legacyBlocklistNeverTurnsIntoAnAllowList() {
        val prefs = migrateForwardingPreferences(json, null,
            """{"notificationEnabled":true,"notificationMode":"BLACKLIST","notificationPackages":["$mail"]}""")
        assertTrue(prefs.requiresReview)
        assertFalse(prefs.notificationEnabled)
        assertTrue(prefs.notificationPackages.isEmpty())
        assertFalse(prefs.acceptsNotification(mail))
        assertFalse(prefs.accepts(sms))
    }

    @Test fun legacyFiltersNeedExplicitReviewEvenWhenDataIsValid() {
        for (legacy in listOf(
            """{"keywordInclude":["work"]}""",
            """{"keywordExclude":["personal"]}""",
            """{"quietHoursEnabled":true}""",
            """{"dedupeSeconds":90}"""
        )) {
            val prefs = migrateForwardingPreferences(json, null, legacy)
            assertTrue(prefs.requiresReview)
            assertFalse(prefs.accepts(sms))
            assertFalse(prefs.accepts(call))
            assertTrue(prefs.copy(requiresReview = false).accepts(sms))
        }
    }

    @Test fun ordinaryLegacyConfigNeedsNoReviewAndCanBeRoundTripped() {
        val prefs = migrateForwardingPreferences(json, null, """{"paused":false,"notificationEnabled":false}""")
        assertFalse(prefs.requiresReview)
        assertTrue(prefs.accepts(sms))
        assertEquals(prefs, migrateForwardingPreferences(json, json.encodeToString(prefs), null))
        val reviewed = prefs.copy(requiresReview = true)
        assertEquals(reviewed, migrateForwardingPreferences(json, json.encodeToString(reviewed), null))
    }

    @Test fun malformedSettingsFailClosed() {
        for (prefs in listOf(
            migrateForwardingPreferences(json, "{", null),
            migrateForwardingPreferences(json, null, "{")
        )) {
            assertTrue(prefs.requiresReview)
            assertTrue(prefs.paused)
            assertFalse(prefs.accepts(sms))
            assertFalse(prefs.accepts(call))
            assertFalse(prefs.acceptsNotification(mail))
        }
    }
}
