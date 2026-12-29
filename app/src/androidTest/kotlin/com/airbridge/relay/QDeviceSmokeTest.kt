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
            check(AppGraph.settings.channels.isEmpty() && !AppGraph.settings.receiver.enabled) {
                "Run device smoke tests on a clean test installation only"
            }
            val settings = AppGraph.settings
            settings.setListening(false)
            RelayService.stop(compose.activity)
            settings.setReceiverRole(false)
            settings.updateThemeMode(ThemeMode.LIGHT)
            settings.setOnboardingDone(true)
        }
        compose.waitForIdle()
    }

    @After fun cleanup() {
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            val settings = AppGraph.settings
            if (settings.channels.isEmpty() && !settings.receiver.enabled) {
                settings.setListening(false)
                RelayService.stop(compose.activity)
                settings.setReceiverRole(false)
                settings.updateThemeMode(ThemeMode.LIGHT)
                settings.setOnboardingDone(true)
            }
        }
    }

    @Test fun rapidTouchTapsInterruptThePreviousAnimation() {
        compose.onAllNodes(tabRole, useUnmergedTree = true).assertCountEquals(4)
        tab("状态").assertIsSelected()
        compose.mainClock.autoAdvance = false
        repeat(4) {
            for (label in listOf("日志", "传输", "通道", "状态")) {
                tab(label).performTouchInput { click(center) }
                compose.mainClock.advanceTimeBy(32)
            }
        }
        tab("日志").performTouchInput { click(center) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        tab("日志").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        tab("状态").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
    }

    @Test fun dragTracksToBothEndsAndWorksAfterDarkModeChange() {
        val start = tab("状态").fetchSemanticsNode().boundsInRoot.center
        val end = tab("日志").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(start, end, durationMillis = 480) }
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        compose.runOnIdle { AppGraph.settings.updateThemeMode(ThemeMode.DARK) }
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        compose.onRoot().performTouchInput { swipe(end, start, durationMillis = 480) }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
    }

    @Test fun receiverRoleHasThreeTabsAndNoRulesPage() {
        tab("日志").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        compose.runOnIdle { AppGraph.settings.setReceiverRole(true) }
        compose.waitForIdle()
        compose.onAllNodes(tabRole, useUnmergedTree = true).assertCountEquals(3)
        tab("消息").assertIsSelected()
        tab("日志").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("日志").assertIsSelected()
        tab("消息").performTouchInput { click(center) }
        compose.waitForIdle()
        tab("消息").assertIsSelected()
        tab("日志").performTouchInput { click(center) }
        compose.waitForIdle()
        compose.runOnIdle { AppGraph.settings.setReceiverRole(false) }
        compose.waitForIdle()
        compose.onAllNodes(tabRole, useUnmergedTree = true).assertCountEquals(4)
        tab("状态").assertIsSelected()
    }

    @Test fun guideSkipAndNextAdvanceWithoutRepeatedTaps() {
        compose.runOnIdle {
            AppGraph.settings.setReceiverRole(true)
            AppGraph.settings.setOnboardingDone(false)
        }
        compose.onNodeWithText("发送端").performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onNodeWithText("iPhone").performTouchInput { click(center) }
        compose.onNodeWithText("开始设置").performTouchInput { click(center) }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("基础权限").fetchSemanticsNodes().isNotEmpty()
        }
        for ((current, next) in listOf(
            "基础权限" to "通知使用权",
            "通知使用权" to "后台放行",
            "后台放行" to "推送通道",
            "推送通道" to "呼叫转移",
            "呼叫转移" to "完成"
        )) {
            compose.onNodeWithText(current).assertIsDisplayed()
            val skip = compose.onAllNodesWithText("跳过，稍后再说").fetchSemanticsNodes().isNotEmpty()
            compose.onNodeWithText(if (skip) "跳过，稍后再说" else "下一步")
                .performTouchInput { click(center) }
            compose.onNodeWithText(next).assertIsDisplayed()
        }
        compose.onNodeWithText("进入应用").performTouchInput { click(center) }
        tab("状态").assertIsSelected()
        assertTrue(AppGraph.settings.onboardingDone)
    }

    @Test fun foregroundServiceSurvivesActivityStopAndResume() {
        compose.runOnIdle {
            AppGraph.settings.setListening(true)
            RelayService.ensureRunning(compose.activity)
        }
        compose.waitUntil(timeoutMillis = 10_000) { RelayService.isRunning() }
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
