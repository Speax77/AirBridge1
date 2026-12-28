package com.airbridge.relay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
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
                                            active = pager.settled == Tab.HOME && subpage.isEmpty(),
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
                }
            }
        }
    }
    }
}

// 几何以真实标签宽度为准，正文和导航镜片共同读取 Pager 的连续位置。
internal fun glassLensBounds(width: Float, height: Float, count: Int, position: Float,
                             rtl: Boolean, pull: Float, inset: Float): Rect {
    if (count <= 0 || width <= inset * 2 || height <= inset * 2) return Rect.Zero
    val slot = width / count
    val p = position.coerceIn(0f, (count - 1).toFloat())
    val center = ((if (rtl) count - 1 - p else p) + .5f) * slot
    val travel = (abs(p - round(p)) * 2f).coerceIn(0f, 1f)
    val lensWidth = (slot - inset * 2) * (1f + pull * (.10f + .18f * travel))
    val lensHeight = (height - inset * 2) * (1f - pull * .07f * travel)
    // 在边缘收住外形，不越过导航胶囊。
    val left = (center - lensWidth / 2).coerceAtLeast(inset)
    val right = (center + lensWidth / 2).coerceAtMost(width - inset)
    return Rect(left, (height - lensHeight) / 2, right, (height + lensHeight) / 2)
}

@Composable
private fun TabBar(pager: TabPager<Tab>, entries: List<TabEntry>) {
    val dark = isAppDark()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = RoundedCornerShape(30.dp)
    val edge = if (dark) Color(0x507F9FBA) else Color(0xB8FFFFFF)
    val material = if (dark) Color(0x93313B4B) else Color(0x4FE8F0FA)
    val ink = if (dark) Color(0xFFE4EAF5) else Color(0xFF3B4B65)
    val activeInk = if (dark) Color(0xFFC7DBFF) else Color(0xFF344BA4)
    val moving = pager.state.isScrollInProgress
    val pull = animateFloatAsState(if (moving) 1f else 0f, spring(.63f, 400f), label = "glassPull")
    var barWidth by remember { mutableIntStateOf(0) }
    var barHeight by remember { mutableIntStateOf(0) }
    val lensInset = with(LocalDensity.current) { 4.dp.toPx() }
    Box(Modifier.fillMaxWidth().navigationBarsPadding()
        .padding(start = 16.dp, end = 16.dp, top = 5.dp, bottom = 8.dp)
        .height(58.dp)
        .shadow(if (dark) 4.dp else 8.dp, shape, ambientColor = Color(0x332F415E), spotColor = Color(0x403E5571))
        .clip(shape).onSizeChanged { barWidth = it.width; barHeight = it.height }
        .lensSwipe(pager, barWidth.toFloat() / entries.size)
        .border(1.dp, edge, shape)) {
        QNavBackdrop(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(material))
        QNavLensBackdrop(Modifier.matchParentSize()) {
            glassLensBounds(barWidth.toFloat(), barHeight.toFloat(), entries.size, pager.position, rtl,
                pull.value.coerceIn(0f, 1.1f), lensInset)
        }
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) .13f else .22f),
                    .5f to Color.Transparent,
                    1f to Color(0x33425678)),
                cornerRadius = CornerRadius(size.height / 2)
            )
            val lens = glassLensBounds(size.width, size.height, entries.size, pager.position, rtl,
                pull.value.coerceIn(0f, 1.1f), lensInset)
            val top = Offset(lens.left, lens.top)
            val dimensions = Size(lens.width, lens.height)
            val radius = CornerRadius(lens.height / 2)
            drawRoundRect(Color.Black.copy(alpha = if (dark) .13f else .07f),
                topLeft = top + Offset(0f, 1.5.dp.toPx()), size = dimensions, cornerRadius = radius)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to if (dark) Color(0x355B8CB7) else Color(0x72FFFFFF),
                    .43f to if (dark) Color(0x336F9FC7) else Color(0x2CC9DDF4),
                    1f to if (dark) Color(0x67476B95) else Color(0x43B0C9E9),
                    startY = lens.top, endY = lens.bottom),
                topLeft = top, size = dimensions, cornerRadius = radius
            )
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = if (dark) .52f else .94f),
                        Color.White.copy(alpha = .07f),
                        Color(0x997A9ACB), Color.White.copy(alpha = .48f)),
                    start = Offset(lens.left, lens.top), end = Offset(lens.right, lens.bottom)),
                topLeft = top, size = dimensions, cornerRadius = radius,
                style = Stroke(1.2.dp.toPx())
            )
            val lipInset = 1.5.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = .40f), Color.Transparent, Color.White.copy(alpha = .10f)),
                    startY = lens.top, endY = lens.bottom),
                topLeft = top + Offset(lipInset, lipInset),
                size = Size(dimensions.width - lipInset * 2, dimensions.height - lipInset * 2),
                cornerRadius = CornerRadius(radius.x - lipInset),
                style = Stroke(.8.dp.toPx())
            )
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { index, entry ->
                // 不以点击瞬间跳变颜色，镜片掠过每一项时逐渐改变图标与文字色。
                val proximity = (1f - abs(pager.position - index)).coerceIn(0f, 1f)
                val tone = lerp(ink, activeInk, proximity)
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics { selected = entry.tab == pager.selected; role = Role.Tab }
                        .pressFade { pager.select(entry.tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(entry.icon, null, tint = tone, modifier = Modifier.size(22.dp).graphicsLayer {
                        scaleX = 1f + proximity * .06f
                        scaleY = scaleX
                    })
                    Spacer(Modifier.height(2.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelSmall, color = tone,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
