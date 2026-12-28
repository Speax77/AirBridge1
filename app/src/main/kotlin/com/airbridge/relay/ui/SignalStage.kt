package com.airbridge.relay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalKeyboardVisible = compositionLocalOf { false }
private val LocalSheetHeight = compositionLocalOf { Dp.Infinity }
private val LocalDialogInset = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
internal fun keyboardInset(): Int {
    val density = LocalDensity.current
    return (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBars.getBottom(density)).coerceAtLeast(0)
}

@Composable
internal fun signalSheetModifier(): Modifier {
    // 高度约束放在内容上，保留 Material 弹层相对于整窗的底部锚点。
    val dialogInset = LocalDialogInset.current
    val ime = keyboardInset()
    SideEffect { dialogInset?.intValue = ime }
    DisposableEffect(dialogInset) { onDispose { dialogInset?.intValue = 0 } }
    val covered = with(LocalDensity.current) { ime.toDp() }
    return Modifier.heightIn(max = (LocalSheetHeight.current - covered).coerceAtLeast(118.dp))
}

@Composable
internal fun SignalStage(
    pager: TabPager<*>?,
    modifier: Modifier,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val ime = keyboardInset()
    val dialogInset = remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val headerHeight = 57.dp
        val sheetLimit = (maxHeight - headerHeight - 20.dp).coerceAtLeast(118.dp)
        CompositionLocalProvider(
            LocalKeyboardVisible provides (ime > 0),
            LocalDialogInset provides dialogInset,
            LocalSheetHeight provides sheetLimit
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(headerHeight).tabSwipe(pager)
                    .padding(start = 24.dp, end = 24.dp, top = 9.dp)) { header() }
                Column(Modifier.fillMaxWidth().weight(1f).imePadding()) {
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) { content() }
                    footer()
                }
            }
        }
    }
}
