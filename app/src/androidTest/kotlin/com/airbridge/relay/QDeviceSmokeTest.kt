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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.first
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

    @Test fun navigationRenderingOnCleanEmulator() {
        if (!android.os.Build.FINGERPRINT.contains("generic") && !android.os.Build.MODEL.contains("sdk")) return
        val context = compose.activity
        val dao = com.airbridge.relay.data.AppDatabase.get(context).messageDao()
        check(kotlinx.coroutines.runBlocking { dao.recent(1).first().isEmpty() })
        val bounds = compose.onNodeWithTag("echo-tabs").fetchSemanticsNode().boundsInRoot
        val margin = (bounds.height * .31f).toInt()
        fun capture(name: String) {
            compose.waitForIdle()
            val screen = compose.onRoot().captureToImage().asAndroidBitmap()
            val top = (bounds.top.toInt() - margin).coerceAtLeast(0)
            val bottom = (bounds.bottom.toInt() + margin).coerceAtMost(screen.height)
            val bar = Bitmap.createBitmap(screen, 0, top, screen.width, bottom - top)
            val bytes = ByteArrayOutputStream()
            bar.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP).chunked(3200).forEachIndexed { i, chunk ->
                Log.i("EchoBarTest", "$name/$i/$chunk")
            }
        }
        val start = tab("状态").fetchSemanticsNode().boundsInRoot.center
        val end = tab("记录").fetchSemanticsNode().boundsInRoot.center
        capture("idle")
        compose.onRoot().performTouchInput { down(end) }
        capture("preview")
        tab("状态").assertIsSelected()
        compose.onRoot().performTouchInput { cancel() }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
        compose.onRoot().performTouchInput { down(start) }
        capture("held")
        compose.onRoot().performTouchInput { moveTo((start + end) / 2f, 320) }
        capture("drag")
        tab("状态").assertIsSelected()
        compose.onRoot().performTouchInput { moveTo(end, 200); up() }
        compose.waitForIdle()
        tab("记录").assertIsSelected()
        capture("release")
        compose.runOnIdle { AppGraph.settings.updateThemeMode(ThemeMode.DARK) }
        capture("dark")
        compose.runOnIdle { AppGraph.settings.updateThemeMode(ThemeMode.LIGHT) }
        tab("设置").performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { down(end) }
        capture("color")
        tab("设置").assertIsSelected()
        compose.onRoot().performTouchInput { up() }
    }

    @Test fun releasedLensStaysOnTargetAndShrinksWithoutAnotherPulse() {
        val end = tab("记录").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(end) }
        compose.waitForIdle()
        tab("状态").assertIsSelected()
        val bar = compose.onNodeWithTag("echo-tabs")
        // 只量蓝色图标和文字的高度，同时确认松手后它们仍在中间一栏。
        fun blueHeight(): Int {
            val frame = bar.captureToImage().asAndroidBitmap()
            val line = IntArray(frame.width)
            var top = frame.height
            var bottom = -1
            for (y in 0 until frame.height) {
                frame.getPixels(line, 0, frame.width, 0, y, frame.width, 1)
                for (x in frame.width * 2 / 5 until frame.width * 3 / 5) {
                    val color = line[x]
                    if (android.graphics.Color.blue(color) - android.graphics.Color.red(color) > 170) {
                        top = minOf(top, y)
                        bottom = y
                        break
                    }
                }
            }
            assertTrue("记录标签在回落时失去高亮", bottom > top)
            return bottom - top + 1
        }
        val held = blueHeight()
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { up() }
        val heights = mutableListOf(held)
        repeat(7) {
            compose.mainClock.advanceTimeBy(64)
            heights += blueHeight()
        }
        Log.i("EchoBarTest", "release heights $heights")
        assertTrue(heights.zipWithNext().all { (a, b) -> b <= a + 2 })
        assertTrue(heights.last() < held * .96f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        tab("记录").assertIsSelected()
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

    @Test fun smsListenerFollowsTheSwitchAndStopsWithService() {
        val settings = AppGraph.settings
        compose.runOnIdle {
            settings.updateChannel(com.airbridge.relay.data.ChannelConfig("bark", true,
                mapOf("device_key" to "local-test", "server" to "https://localhost")))
            settings.updateForwarding { it.copy(smsEnabled = true, paused = true) }
            settings.setListening(true)
            RelayService.start(compose.activity)
        }
        compose.waitUntil(10_000) { RelayService.smsRegistered.value }
        compose.runOnIdle { settings.updateForwarding { it.copy(smsEnabled = false) } }
        compose.waitUntil(10_000) { !RelayService.smsRegistered.value }
        compose.runOnIdle { settings.updateForwarding { it.copy(smsEnabled = true) } }
        compose.waitUntil(10_000) { RelayService.smsRegistered.value }
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("echoSms") == "1") {
            check(android.os.Build.MODEL.contains("sdk") || android.os.Build.FINGERPRINT.contains("generic"))
            val db = com.airbridge.relay.data.AppDatabase.get(compose.activity)
            val dao = db.messageDao()
            kotlinx.coroutines.runBlocking {
                check(dao.pendingCountNow() == 0 && dao.recent(1).first().isEmpty())
                Log.i("EchoSmsTest", "ready-for-emulator-sms")
                kotlinx.coroutines.withTimeout(45_000) { dao.pendingCount().first { it >= 2 } }
                kotlinx.coroutines.delay(1200)
                val rows = dao.pending(0, Long.MAX_VALUE, null, 5)
                org.junit.Assert.assertEquals(2, rows.size)
                check(rows.all { it.type == "sms" && it.attempts == 0 })
                check(rows.any { it.body == "EchoTestSMS" })
                check(rows.any { it.code == "456789" })
                check(com.airbridge.relay.collect.SmsReceiver.lastReceipt.value?.result == "已收到并加入发送队列")
                for (row in rows) {
                    db.openHelper.writableDatabase.execSQL("DELETE FROM messages WHERE id = ?", arrayOf(row.id))
                }
            }
        }
        compose.runOnIdle {
            settings.setListening(false)
            RelayService.stop(compose.activity)
        }
        compose.waitUntil(10_000) { !RelayService.smsRegistered.value }
        compose.runOnIdle { settings.updateForwarding { it.copy(paused = false) } }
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
