package com.airbridge.relay

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.data.ThemeMode
import com.airbridge.relay.service.RelayService
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QDeviceSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private fun tab(label: String) = compose.onNode(
        tabRole and hasAnyDescendant(hasText(label)), useUnmergedTree = true
    )

    @Before fun setup() {
        compose.runOnIdle {
            val settings = AppGraph.settings
            check(settings.channels.isEmpty() || settings.channel("bark").params["device_key"] == "local-test")
            settings.setListening(false)
            settings.updateForwarding { it.copy(paused = false) }
            RelayService.stop(compose.activity)
            settings.updateThemeMode(ThemeMode.LIGHT)
        }
        compose.waitForIdle()
        tab("状态").performTouchInput { click(center) }
        compose.waitForIdle()
    }

    @After fun cleanup() {
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            AppGraph.settings.setListening(false)
            RelayService.stop(compose.activity)
            AppGraph.settings.updateThemeMode(ThemeMode.LIGHT)
        }
    }

    @Test fun rapidTouchTapsInterruptThePreviousAnimation() {
        compose.onAllNodes(tabRole, useUnmergedTree = true).assertCountEquals(3)
        tab("状态").assertIsSelected()
        compose.mainClock.autoAdvance = false
        repeat(4) {
            for (label in listOf("记录", "设置", "状态")) {
                tab(label).performTouchInput { click(center) }
                compose.mainClock.advanceTimeBy(32)
            }
        }
        tab("记录").performTouchInput { click(center) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        tab("记录").assertIsSelected()
        tab("记录").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("记录").assertIsSelected()
        tab("状态").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
    }

    @Test fun dragTracksToBothEndsAndWorksAfterDarkModeChange() {
        val start = tab("状态").fetchSemanticsNode().boundsInRoot.center
        val end = tab("记录").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(start, end, durationMillis = 480) }
        compose.waitForIdle()
        tab("记录").assertIsSelected()
        compose.runOnIdle { AppGraph.settings.updateThemeMode(ThemeMode.DARK) }
        compose.waitForIdle()
        tab("记录").assertIsSelected()
        compose.onRoot().performTouchInput { swipe(end, start, durationMillis = 480) }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
    }

    @Test fun draggingOnlyPreviewsUntilRelease() {
        val start = tab("状态").fetchSemanticsNode().boundsInRoot.center
        val end = tab("设置").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(start)
            moveTo(end, 300)
        }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        tab("设置").assertIsSelected()
        compose.onNodeWithText("Bark").assertIsDisplayed()
    }

    @Test fun inactiveRingKeepsItsStateWhilePreviewingAndSwitchingTheme() {
        compose.onNodeWithTag("signal-ring").assertIsDisplayed()
        compose.onNodeWithTag("ring-label").assertTextEquals("监听关闭")
        compose.runOnIdle { AppGraph.settings.updateThemeMode(ThemeMode.DARK) }
        compose.waitForIdle()
        val start = tab("状态").fetchSemanticsNode().boundsInRoot.center
        val mid = tab("记录").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            down(start)
            moveTo(mid, 200)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ring-label").assertTextEquals("监听关闭")
        compose.onRoot().performTouchInput {
            moveTo(start, 200)
            up()
        }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
    }

    @Test fun foregroundServiceSurvivesActivityStopAndResume() {
        compose.runOnIdle {
            AppGraph.settings.updateChannel(com.airbridge.relay.data.ChannelConfig("bark", true,
                mapOf("device_key" to "local-test", "server" to "https://localhost")))
            AppGraph.settings.setListening(true)
            RelayService.ensureRunning(compose.activity)
        }
        compose.waitUntil(timeoutMillis = 10_000) { RelayService.isRunning() }
        compose.onNodeWithTag("ring-label").assertTextEquals("正在监听")
        compose.runOnIdle { AppGraph.settings.updateForwarding { it.copy(paused = true) } }
        compose.onNodeWithTag("ring-label").assertTextEquals("转发暂停")
        compose.runOnIdle { AppGraph.settings.updateForwarding { it.copy(paused = false) } }
        repeat(3) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(RelayService.isRunning())
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(timeoutMillis = 10_000) { RelayService.isRunning() }
        }
        compose.runOnIdle {
            AppGraph.settings.setListening(false)
            RelayService.stop(compose.activity)
        }
        compose.waitUntil(timeoutMillis = 10_000) { !RelayService.isRunning() }
    }
}
