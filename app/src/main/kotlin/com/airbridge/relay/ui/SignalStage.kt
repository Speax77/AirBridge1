package com.airbridge.relay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun keyboardInset(): Int {
    val density = LocalDensity.current
    return (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBars.getBottom(density)).coerceAtLeast(0)
}

@Composable
internal fun signalSheetModifier(): Modifier = Modifier.fillMaxHeight(.9f)
