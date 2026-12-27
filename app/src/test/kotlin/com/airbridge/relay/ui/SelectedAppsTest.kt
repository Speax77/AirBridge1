package com.airbridge.relay.ui

import com.airbridge.relay.data.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedAppsTest {
    private val chat = AppOption("com.sample.chat", "聊天", null)
    private val mail = AppOption("com.sample.inbox", "Mail", null)
    private val manual = AppOption("com.unknown.app", "com.unknown.app", null)
    private val apps = listOf(chat, mail, manual)

    @Test fun defaultsAreNeverPartOfTheUserSelection() {
        assertTrue(Rules().chosenPackages.isEmpty())
        for (mode in listOf(Rules.MODE_WHITELIST, Rules.MODE_BLACKLIST)) {
            val rules = Rules(notificationMode = mode, notificationPackages = Rules.DEFAULT_PACKAGES + mail.pkg)
            assertEquals(setOf(mail.pkg), rules.chosenPackages)
        }
    }

    @Test fun selectedSearchMatchesLabelsAndPackagesWithoutLeakingOtherApps() {
        val selected = setOf(mail.pkg, manual.pkg)
        assertEquals(listOf(mail, manual), apps.filterApps(selected))
        assertEquals(listOf(mail), apps.filterApps(selected, " MAIL "))
        assertEquals(listOf(manual), apps.filterApps(selected, "Unknown"))
        assertTrue(apps.filterApps(selected, "chat").isEmpty())
        assertTrue(apps.filterApps(emptySet()).isEmpty())
        assertEquals(apps, apps.filterApps(null))
    }

    @Test fun fullWidthRowsKeepManualPackagesAndReadingOrder() {
        assertEquals(listOf(listOf(chat, mail), listOf(manual)), previewRows(apps, singleColumn = false, expanded = true))
        assertEquals(apps.map { listOf(it) }, previewRows(apps, singleColumn = true, expanded = true))
        val mixed = listOf(chat, manual, mail)
        assertEquals(mixed, previewRows(mixed, singleColumn = false, expanded = true).flatten())
    }

    @Test fun identicalLabelsRemainDistinguishableByPackage() {
        val sameName = listOf(mail, mail.copy(pkg = "another.inbox"))
        val rows = previewRows(sameName, singleColumn = false, expanded = true)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.single().label.contains(it.single().pkg) })
    }

    @Test fun collapsedPreviewShowsFourAndDetectsDuplicatesBeyondTheFold() {
        val chosen = listOf(chat, manual, AppOption("com.other", "Other", null), mail, mail.copy(pkg = "work.mail"))
        val preview = previewRows(chosen, singleColumn = false, expanded = false).flatten()
        assertEquals(chosen.take(4).map { it.pkg }, preview.map { it.pkg })
        assertTrue(preview.last().label.contains(mail.pkg))
        assertEquals(chosen.map { it.pkg }, previewRows(chosen, false, true).flatten().map { it.pkg })
    }
}
