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
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.transfer.TransferLink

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
    focusReceivedId: Long? = null,
    onFocusConsumed: () -> Unit = {},
    transferLink: TransferLink? = null,
    onTransferLinkConsumed: () -> Unit = {}
) {
    val revision = AppGraph.settings.revision.collectAsStateWithLifecycle().value
    val onboardingDone = remember(revision) { AppGraph.settings.onboardingDone }

    // 状态提前声明：从设置里重走引导时，回来要清掉之前的二级页
    var subpage by rememberSaveable { mutableStateOf("") }

    val guide = if (!onboardingDone) rememberGuideNavigation() else null
    val context = LocalContext.current
    val receiverMode = remember(revision) { AppGraph.settings.receiverRole }
    val pages = rememberSaveableStateHolder()
    val tabs = remember(receiverMode) { tabEntries(receiverMode) }
    val order = remember(tabs) { tabs.map { it.tab } }
    val pager = rememberTabPager(order, if (transferLink != null) Tab.TRANSFER else Tab.HOME)
    LaunchedEffect(onboardingDone, receiverMode) {
        if (!onboardingDone) {
            subpage = ""
            pager.open(Tab.HOME)
        }
    }
    LaunchedEffect(onboardingDone, pager, focusReceivedId) {
        if (onboardingDone && focusReceivedId != null) {
            subpage = ""
            pager.open(Tab.HOME)
        }
    }
    LaunchedEffect(onboardingDone, pager, transferLink) {
        if (onboardingDone && transferLink != null) {
            subpage = ""
            pager.open(Tab.TRANSFER)
        }
    }
    fun goBack() {
        subpage = if (subpage == "wallpaper") "settings" else ""
    }
    BackHandler(enabled = onboardingDone && subpage.isNotEmpty(), onBack = ::goBack)

    // 首次走完引导进入主界面时，在右侧边缘播放一次横滑光效提示，只播一次
    var swipeHint by remember { mutableStateOf(false) }
    LaunchedEffect(onboardingDone, subpage) {
        if (onboardingDone && subpage.isEmpty() && !AppGraph.settings.swipeHintShown) {
            AppGraph.settings.markSwipeHintShown()
            swipeHint = true
        }
    }
    QWallpaperHost {
    GlassScaffold { inset ->
        SignalStage(
            pager = pager.takeIf { onboardingDone && subpage.isEmpty() },
            modifier = Modifier.padding(inset).consumeWindowInsets(inset),
            header = {
                when {
                    guide != null -> GuideHeader(guide)
                    subpage.isNotEmpty() -> SubpageHeader(when (subpage) { "forward" -> "呼叫转移"; "wallpaper" -> "背景"; else -> "设置" }, ::goBack)
                    else -> AppHeader(if (receiverMode) "接收端" else "发送端") { subpage = "settings" }
                }
            },
            footer = {
                if (onboardingDone && subpage.isEmpty() && !LocalKeyboardVisible.current) {
                    TabBar(pager, tabs)
                }
            }
        ) {
            if (guide != null) {
                GuideScreen(guide, onFinish = { AppGraph.settings.setOnboardingDone(true) })
            } else {
                Box(Modifier.fillMaxSize()) {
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
                            "settings" -> SettingsScreen(revision, onOpenWallpaper = { subpage = "wallpaper" })
                            "wallpaper" -> QWallpaperScreen()
                            "forward" -> CallForwardScreen(revision)
                            else -> TabPages(pager, pages) { current ->
                                when (current) {
                                    Tab.HOME -> if (receiverMode) {
                                        ReceiverScreen(
                                            revision = revision,
                                            active = pager.settled == Tab.HOME,
                                            focusReceivedId = focusReceivedId.takeIf { pager.selected == Tab.HOME },
                                            onFocusConsumed = onFocusConsumed
                                        )
                                    } else {
                                        HomeScreen(revision, active = pager.settled == Tab.HOME && subpage.isEmpty(), onNavigate = pager::select,
                                            onOpenCallForward = { subpage = "forward" })
                                    }
                                    Tab.TRANSFER -> TransferScreen(
                                        transferLink = transferLink.takeIf { pager.selected == Tab.TRANSFER },
                                        onTransferLinkConsumed = onTransferLinkConsumed
                                    )
                                    Tab.CHANNELS -> ChannelsScreen(revision)
                                    Tab.RULES -> RulesScreen(revision)
                                    Tab.LOGS -> LogsScreen(
                                        revision = revision,
                                        onOpenChannels = { pager.select(if (receiverMode) Tab.HOME else Tab.CHANNELS) }
                                    )
                                }
                            }
                        }
                    }
                    if (swipeHint) {
                        SwipeHint(color = accentColor(), onFinished = { swipeHint = false })
                    }
                }
            }
        }
    }
    }
}

// 指示器连贯移动，图标和文字留在原位，保持点击区域稳定。
@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<TabEntry>) {
    val selected = pager.selected
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val dark = isAppDark()
    val shape = RoundedCornerShape(30.dp)
    val glassTint = if (dark) Color(0xA6313E55) else Color(0xC2FFFFFF)
    val edge = if (dark) Color(0x407FABC4) else Color(0xD9FFFFFF)
    val lens = if (dark) Color(0x705E9FDB) else Color(0xB3D6E7FB)
    val moving = pager.state.isScrollInProgress
    val stretch by animateFloatAsState(if (moving) 1.12f else 1f, spring(.72f, 420f), label = "lens")
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 7.dp, top = 5.dp)
        .clip(shape).tabSwipe(pager).background(glassTint).border(1.dp, edge, shape)) {
        QNavBackdrop(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (dark) .08f else .44f), Color.Transparent, glassTint.copy(alpha = .18f))
        )))
        Box(Modifier.fillMaxWidth(1f / entries.size).height(56.dp).graphicsLayer {
            translationX = size.width * pager.position * direction
        }.padding(horizontal = 4.dp, vertical = 4.dp).graphicsLayer {
            scaleX = stretch
        }.clip(CircleShape).background(Brush.verticalGradient(listOf(lens, lens.copy(alpha = .32f))))
            .border(1.dp, edge, CircleShape))
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            entries.forEach { entry ->
                val active = entry.tab == selected
                val tone by animateColorAsState(if (active) accentColor() else mutedTextColor(), tween(160), label = "tint")
                Column(
                    Modifier.weight(1f).semantics { this.selected = active; role = Role.Tab }
                        .pressFade { pager.select(entry.tab) }.padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelSmall, color = tone,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
