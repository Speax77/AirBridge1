package com.airbridge.relay.core

import com.airbridge.relay.data.QuietRepeat
import com.airbridge.relay.data.Rules
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class QuietHoursTest {
    private val ordinary = RelayEvent(EventType.SMS, "sender", "SMS", "hello")
    private val office = Rules(quietHoursEnabled = true, quietRepeat = QuietRepeat.WORKDAYS,
        quietStartMinute = 9 * 60, quietEndMinute = 18 * 60, notificationEnabled = true)

    private fun quiet(local: String, rule: Rules = office, event: RelayEvent = ordinary): Boolean {
        val now = LocalDateTime.parse(local).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return RuleEngine.evaluate(event, rule, now) == null
    }

    @Test fun oldSettingsRemainDailyAndCustomDaysRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString<Rules>("""{"quietHoursEnabled":true,"quietStartMinute":1380,"quietEndMinute":420,"dedupeSeconds":55}""")
        assertEquals(QuietRepeat.DAILY, old.quietRepeat)
        assertEquals(55, old.dedupeSeconds)
        assertTrue(quiet("2027-02-06T23:00", old))
        assertTrue(quiet("2027-02-07T06:59", old))
        assertFalse(quiet("2027-02-07T07:00", old))
        val chosen = old.copy(quietRepeat = QuietRepeat.CUSTOM, quietWeekdays = setOf(1, 4, 7))
        assertEquals(chosen, json.decodeFromString<Rules>(json.encodeToString(chosen)))
    }

    @Test fun workdaysRespectHolidaysAndMakeUpWeekends() {
        val rest = office.copy(quietRepeat = QuietRepeat.REST_DAYS)
        for (date in listOf("2025-02-03", "2025-06-02", "2026-02-16", "2026-10-07",
                "2027-01-01", "2027-02-12", "2027-06-09", "2027-09-15", "2027-12-26")) {
            assertFalse(date, quiet(date + "T12:00"))
            assertTrue(date, quiet(date + "T12:00", rest))
        }
        for (date in listOf("2025-01-26", "2026-01-04", "2026-02-14", "2026-02-28", "2026-05-09",
                "2026-09-20", "2026-10-10", "2027-01-31", "2027-02-14", "2027-05-08",
                "2027-09-26", "2027-10-09", "2027-12-27")) {
            assertTrue(date, quiet(date + "T12:00"))
            assertFalse(date, quiet(date + "T12:00", rest))
        }
    }

    @Test fun fixedWeekdaysAndWeekendsIgnoreAdjustments() {
        val weekdays = office.copy(quietRepeat = QuietRepeat.WEEKDAYS)
        val weekends = office.copy(quietRepeat = QuietRepeat.WEEKENDS)
        assertTrue(quiet("2027-01-01T12:00", weekdays))
        assertFalse(quiet("2027-01-01T12:00", weekends))
        assertFalse(quiet("2027-01-31T12:00", weekdays))
        assertTrue(quiet("2027-01-31T12:00", weekends))
    }

    @Test fun overnightFollowsTheStartDateAcrossNewYearAndMakeUpDays() {
        val night = office.copy(quietStartMinute = 1380, quietEndMinute = 420)
        assertTrue(quiet("2027-01-01T06:59", night))
        assertFalse(quiet("2027-01-01T07:00", night))
        assertFalse(quiet("2027-01-01T23:00", night))
        assertFalse(quiet("2027-02-14T01:00", night))
        assertTrue(quiet("2027-02-14T23:00", night))
        assertTrue(quiet("2027-02-15T01:00", night))
    }

    @Test fun customWeekdaysUseMondayAsOneAndSundayAsSeven() {
        val custom = Rules(quietHoursEnabled = true, quietRepeat = QuietRepeat.CUSTOM, quietWeekdays = setOf(1, 7))
        assertTrue(quiet("2027-01-03T23:00", custom))
        assertTrue(quiet("2027-01-04T23:30", custom))
        assertTrue(quiet("2027-01-05T00:00", custom))
        assertFalse(quiet("2027-01-05T23:00", custom))
        assertFalse(quiet("2027-01-03T06:59", custom))
    }

    @Test fun endIsExclusiveAndEqualTimesStillDisableTheWindow() {
        assertFalse(quiet("2027-01-04T08:59"))
        assertTrue(quiet("2027-01-04T09:00"))
        assertTrue(quiet("2027-01-04T17:59"))
        assertFalse(quiet("2027-01-04T18:00"))
        assertFalse(quiet("2027-01-04T09:00", office.copy(quietEndMinute = 540)))
    }

    @Test fun originalExceptionsAndSwitchesArePreserved() {
        val at = "2027-01-04T10:00"
        assertTrue(quiet(at, event = ordinary.copy(type = EventType.NOTIFICATION)))
        assertFalse(quiet(at, event = ordinary.copy(code = "123456")))
        for (kind in listOf(EventType.CALL, EventType.MISSED_CALL, EventType.TEST))
            assertFalse(quiet(at, event = ordinary.copy(type = kind)))
        assertFalse(quiet(at, office.copy(quietHoursEnabled = false)))
        assertFalse(quiet(at, office.copy(onlyUrgentInQuietHours = false)))
    }

    @Test fun unavailableYearFallsBackToFixedWeekdays() {
        assertFalse(ChinaWorkCalendar.covers(2099))
        val monday = LocalDate.parse("2099-01-05")
        assertTrue(ChinaWorkCalendar.isWorkday(monday))
        assertFalse(ChinaWorkCalendar.isWorkday(monday.minusDays(1)))
    }
}
