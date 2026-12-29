package com.airbridge.relay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedAppsTest {
    private val chat = AppOption("com.sample.chat", "聊天", null)
    private val mail = AppOption("com.sample.inbox", "Mail", null)
    private val manual = AppOption("com.unknown.app", "com.unknown.app", null)
    private val apps = listOf(chat, mail, manual)

    @Test fun selectedSearchMatchesLabelsAndPackagesWithoutLeakingOtherApps() {
        val selected = setOf(mail.pkg, manual.pkg)
        assertEquals(listOf(mail, manual), apps.filterApps(selected))
        assertEquals(listOf(mail), apps.filterApps(selected, " MAIL "))
        assertEquals(listOf(manual), apps.filterApps(selected, "Unknown"))
        assertTrue(apps.filterApps(selected, "chat").isEmpty())
        assertTrue(apps.filterApps(emptySet()).isEmpty())
        assertEquals(apps, apps.filterApps(null))
    }

}
