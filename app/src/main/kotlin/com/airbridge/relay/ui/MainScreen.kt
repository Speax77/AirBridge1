package com.airbridge.relay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.transfer.TransferLink
import com.airbridge.relay.update.ReleaseInfo
import com.airbridge.relay.update.UpdatePromptManager

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("状态", Icons.Outlined.GraphicEq),
    TRANSFER("传输", Icons.Outlined.SwapHoriz),
    CHANNELS("通道", Icons.Outlined.Hub),
    RULES("规则", Icons.Outlined.Tune),
    LOGS("日志", Icons.Outlined.History)
}

private data class TabEntry(val tab: Tab, val label: String = tab.label, val icon: ImageVector = tab.icon)

private fun tabEntries(receiverMode: Boolean): List<TabEntry> =
    if (receiverMode) {
        listOf(TabEntry(Tab.HOME, "消息", Icons.Outlined.Inbox), TabEntry(Tab.TRANSFER), TabEntry(Tab.LOGS))
    } else Tab.entries.map { TabEntry(it) }

@Composable
fun MainScreen(
    onMinimalModeChange: (Boolean) -> Unit,
    focusReceivedId: Long? = null,
    onFocusConsumed: () -> Unit = {},
    transferLink: TransferLink? = null,
    onTransferLinkConsumed: () -> Unit = {}
) {
    val revision = AppGraph.settings.revision.collectAsStateWithLifecycle().value
    val onboardingDone = remember(revision) { AppGraph.settings.onboardingDone }

    // 状态提前声明：从设置里重走引导时，回来要清掉之前的二级页
    var tab by rememberSaveable {
        mutableStateOf(if (transferLink != null) Tab.TRANSFER else Tab.HOME)
    }
    var subpage by rememberSaveable { mutableStateOf("") }

    val guide = if (!onboardingDone) rememberGuideNavigation() else null
    val context = LocalContext.current
    val receiverMode = remember(revision) { AppGraph.settings.receiverRole }
    val pages = rememberSaveableStateHolder()
    val tabs = remember(receiverMode) { tabEntries(receiverMode) }
    var pendingRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    val resumeTick = rememberResumeTick()
    LaunchedEffect(onboardingDone, resumeTick, subpage) {
        if (onboardingDone && subpage.isEmpty()) {
            while (true) {
                UpdatePromptManager.onForeground(context)
                kotlinx.coroutines.delay(60 * 60 * 1000L)
            }
        }
    }
    val updatePrompt by UpdatePromptManager.prompt.collectAsStateWithLifecycle()
    LaunchedEffect(onboardingDone, receiverMode) {
        if (!onboardingDone) {
            subpage = ""
            tab = Tab.HOME
        } else if (tabs.none { it.tab == tab }) tab = Tab.HOME
    }
    LaunchedEffect(onboardingDone, focusReceivedId) {
        if (onboardingDone && focusReceivedId != null) {
            subpage = ""
            tab = Tab.HOME
        }
    }
    LaunchedEffect(onboardingDone, transferLink) {
        if (onboardingDone && transferLink != null) {
            subpage = ""
            tab = Tab.TRANSFER
        }
    }
    fun goBack() {
        subpage = ""
        pendingRelease = null
    }
    BackHandler(enabled = onboardingDone && subpage.isNotEmpty(), onBack = ::goBack)

    val form = signalForm(guide, subpage, tab, receiverMode, revision)
    GlassScaffold { inset ->
        SignalStage(
            form = form,
            modifier = Modifier.padding(inset).consumeWindowInsets(inset),
            header = {
                when {
                    guide != null -> GuideHeader(guide)
                    subpage.isNotEmpty() -> SubpageHeader(if (subpage == "forward") "呼叫转移" else "设置", ::goBack)
                    else -> AppHeader(if (receiverMode) "接收端" else "发送端") { subpage = "settings" }
                }
            },
            footer = {
                if (onboardingDone && subpage.isEmpty() && !LocalKeyboardVisible.current) {
                    TabBar(selected = tab, entries = tabs, onSelect = { tab = it })
                }
            }
        ) {
            if (guide != null) {
                GuideScreen(guide, onFinish = { AppGraph.settings.setOnboardingDone(true) })
            } else {
                AnimatedContent(
                    targetState = subpage,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val dx = if (targetState.isEmpty()) -1 else 1
                        (slideInHorizontally(tween(280)) { dx * it / 10 } + fadeIn(tween(210, 45))) togetherWith
                            (fadeOut(tween(105)) + slideOutHorizontally(tween(185)) { -dx * it / 16 })
                    },
                    label = "subpage"
                ) { page ->
                    when (page) {
                        "settings" -> SettingsScreen(revision, onMinimalModeChange, initialRelease = pendingRelease)
                        "forward" -> CallForwardScreen(revision)
                        else -> AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                val dx = if (targetState.ordinal > initialState.ordinal) 1 else -1
                                (fadeIn(tween(190, 60)) + slideInHorizontally(tween(270)) { dx * it / 12 }) togetherWith
                                    (fadeOut(tween(95)) + slideOutHorizontally(tween(160)) { -dx * it / 16 })
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "tab"
                        ) { current ->
                            pages.SaveableStateProvider("$receiverMode-$current") {
                                when (current) {
                                    Tab.HOME -> if (receiverMode) {
                                        ReceiverScreen(revision, focusReceivedId, onFocusConsumed)
                                    } else {
                                        HomeScreen(revision, onNavigate = { tab = it },
                                            onOpenCallForward = { subpage = "forward" })
                                    }
                                    Tab.TRANSFER -> TransferScreen(
                                        transferLink = transferLink,
                                        onTransferLinkConsumed = onTransferLinkConsumed
                                    )
                                    Tab.CHANNELS -> ChannelsScreen(revision)
                                    Tab.RULES -> RulesScreen(revision)
                                    Tab.LOGS -> LogsScreen(
                                        revision = revision,
                                        onOpenChannels = { tab = if (receiverMode) Tab.HOME else Tab.CHANNELS }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (onboardingDone) UpdatePromptHost(
            prompt = updatePrompt,
            onOpenUpdate = { release ->
                UpdatePromptManager.dismiss()
                pendingRelease = release
                subpage = "settings"
            }
        )
    }
}

// 指示器连贯移动，图标和文字留在原位，保持点击区域稳定。
@Composable
private fun TabBar(selected: Tab, entries: List<TabEntry>, onSelect: (Tab) -> Unit) {
    val index = entries.indexOfFirst { it.tab == selected }.coerceAtLeast(0)
    val position = animateFloatAsState(index.toFloat(), spring(.92f, 540f), label = "position")
    Box(Modifier.fillMaxWidth().background(if (isAppDark()) Color(0xFF0E111A) else Color.White)
        .navigationBarsPadding().padding(horizontal = 8.dp)) {
        Box(Modifier.fillMaxWidth(1f / entries.size).graphicsLayer { translationX = size.width * position.value },
            contentAlignment = Alignment.TopCenter) {
            Box(Modifier.size(22.dp, 3.dp).background(accentColor(), CircleShape))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 70.dp)) {
            entries.forEach { entry ->
                val active = entry.tab == selected
                val tone by animateColorAsState(if (active) accentColor() else mutedTextColor(), tween(190), label = "tint")
                val scale = animateFloatAsState(if (active) 1.08f else 1f, spring(.76f, 580f), label = "lift")
                Column(
                    Modifier.weight(1f).semantics { this.selected = active; role = Role.Tab }
                        .pressFade { onSelect(entry.tab) }.padding(top = 13.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(23.dp).graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    })
                    Spacer(Modifier.height(5.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelSmall, color = tone,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
