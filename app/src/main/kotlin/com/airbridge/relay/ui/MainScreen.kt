package com.airbridge.relay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.abs
import kotlin.math.round
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.transfer.TransferLink

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("状态", QNavIcons.Status),
    TRANSFER("传输", QNavIcons.Transfer),
    CHANNELS("通道", QNavIcons.Channels),
    LOGS("日志", QNavIcons.Logs)
}

private data class TabEntry(val tab: Tab, val label: String = tab.label, val icon: ImageVector = tab.icon)

private fun tabEntries(receiverMode: Boolean): List<TabEntry> =
    if (receiverMode) {
        listOf(TabEntry(Tab.HOME, "消息", QNavIcons.Inbox), TabEntry(Tab.TRANSFER), TabEntry(Tab.LOGS))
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

    QWallpaperHost {
    GlassScaffold { inset ->
        // 角色变化时分页与导航手势节点一起重建；窗体壁纸仍由外层共享。
        key(pager) {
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
                                            active = pager.settled == Tab.HOME && !pager.state.isScrollInProgress && subpage.isEmpty(),
                                            focusReceivedId = focusReceivedId.takeIf { pager.selected == Tab.HOME },
                                            onFocusConsumed = onFocusConsumed
                                        )
                                    } else {
                                        HomeScreen(revision, active = pager.settled == Tab.HOME && !pager.state.isScrollInProgress && subpage.isEmpty(), onNavigate = pager::select,
                                            onOpenCallForward = { subpage = "forward" })
                                    }
                                    Tab.TRANSFER -> TransferScreen(
                                        transferLink = transferLink.takeIf { pager.selected == Tab.TRANSFER },
                                        onTransferLinkConsumed = onTransferLinkConsumed
                                    )
                                    Tab.CHANNELS -> ChannelsScreen(revision)
                                    Tab.LOGS -> LogsScreen(
                                        revision = revision,
                                        onOpenChannels = { pager.select(if (receiverMode) Tab.HOME else Tab.CHANNELS) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    }
}

// 镜片与分页共用连续位置；静置形状是细长的独立玻璃胶囊。
internal fun glassLensBounds(width: Float, height: Float, count: Int, position: Float,
                             rtl: Boolean, pull: Float, inset: Float): Rect {
    if (count <= 0 || width <= inset * 2 || height <= inset * 2) return Rect.Zero
    val slot = width / count
    if (slot <= inset * 2) return Rect.Zero
    val p = position.coerceIn(0f, (count - 1).toFloat())
    val center = ((if (rtl) count - 1 - p else p) + .5f) * slot
    val travel = (abs(p - round(p)) * 2f).coerceIn(0f, 1f)
    val elastic = pull.coerceIn(-.6f, 1.25f)
    val lensWidth = (slot - inset * 2) * (1f + elastic * (.12f + .15f * travel))
    val lensHeight = (height - inset * 2) * (1f - elastic * .09f)
    val left = (center - lensWidth / 2).coerceAtLeast(inset / 2)
    val right = (center + lensWidth / 2).coerceAtMost(width - inset / 2)
    val halfHeight = (lensHeight / 2).coerceAtMost(height / 2 - inset / 2)
    return Rect(left, height / 2 - halfHeight, right, height / 2 + halfHeight)
}

@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<TabEntry>) {
    val dark = isAppDark()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(36.dp)
    val edge = Color.White.copy(alpha = if (dark) .16f else .78f)
    val material = if (dark) Color(0x632D3038) else Color(0x63FFFFFF)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val activeInk = MaterialTheme.colorScheme.primary
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var clickPulse by remember { mutableIntStateOf(0) }
    val jelly = remember { Animatable(0f) }
    LaunchedEffect(clickPulse) {
        if (clickPulse != 0) {
            jelly.snapTo(-.45f)
            jelly.animateTo(.48f, tween(110))
            jelly.animateTo(0f, spring(dampingRatio = .56f, stiffness = 480f))
        }
    }
    val moving = pager.state.isScrollInProgress
    val pull = animateFloatAsState(
        if (moving) 1f else if (pressed) -.56f else 0f,
        spring(dampingRatio = .58f, stiffness = 430f), label = "glassPull"
    )
    var barWidth by remember { mutableIntStateOf(0) }
    var barHeight by remember { mutableIntStateOf(0) }
    val lensInset = with(LocalDensity.current) { 5.dp.toPx() }
    fun select(index: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        clickPulse++
        pager.select(entries[index].tab)
    }
    Box(Modifier.fillMaxWidth().navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 9.dp)
        .height(64.dp)
        .shadow(if (dark) 5.dp else 7.dp, shape, ambientColor = Color(0x241E2632), spotColor = Color(0x3027303A))
        .clip(shape).onSizeChanged { barWidth = it.width; barHeight = it.height }
        .lensTap(entries.size, onPress = { pressed = it }, onTap = ::select)
        .lensSwipe(pager, barWidth.toFloat() / entries.size)
        .border(.8.dp, edge, shape)) {
        QNavBackdrop(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(material))
        QNavLensBackdrop(Modifier.matchParentSize()) {
            glassLensBounds(barWidth.toFloat(), barHeight.toFloat(), entries.size, pager.position, rtl,
                pull.value + jelly.value, lensInset)
        }
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) .07f else .17f),
                    .52f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (dark) .09f else .035f)),
                cornerRadius = CornerRadius(size.height / 2)
            )
            val lens = glassLensBounds(size.width, size.height, entries.size, pager.position, rtl,
                pull.value + jelly.value, lensInset)
            if (lens.width <= 0f || lens.height <= 0f) return@Canvas
            val top = Offset(lens.left, lens.top)
            val dimensions = Size(lens.width, lens.height)
            val radius = CornerRadius(minOf(lens.width, lens.height) / 2)
            drawRoundRect(Color.Black.copy(alpha = if (dark) .17f else .065f),
                topLeft = top + Offset(0f, 1.dp.toPx()), size = dimensions, cornerRadius = radius)
            // 透镜本体不填强调色，选中色仅用于图标、文本，背景由共享缓存透出。
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) .18f else .58f),
                    .52f to Color.White.copy(alpha = if (dark) .08f else .28f),
                    1f to Color.White.copy(alpha = if (dark) .09f else .16f),
                    startY = lens.top, endY = lens.bottom),
                topLeft = top, size = dimensions, cornerRadius = radius
            )
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = if (dark) .40f else .90f),
                        Color.White.copy(alpha = if (dark) .08f else .22f),
                        Color.Black.copy(alpha = if (dark) .13f else .07f),
                        Color.White.copy(alpha = if (dark) .23f else .54f)),
                    start = Offset(lens.left, lens.top), end = Offset(lens.right, lens.bottom)),
                topLeft = top, size = dimensions, cornerRadius = radius,
                style = Stroke(.9.dp.toPx())
            )
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { index, entry ->
                val proximity = (1f - abs(pager.position - index)).coerceIn(0f, 1f)
                val tone = lerp(ink, activeInk, proximity)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics {
                            selected = entry.tab == pager.selected
                            role = Role.Tab
                            onClick { select(index); true }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelSmall, color = tone,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
