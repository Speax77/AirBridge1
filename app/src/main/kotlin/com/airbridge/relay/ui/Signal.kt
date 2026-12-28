package com.airbridge.relay.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
fun Wordmark() {
    Text("Q", fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = (-1.3).sp, color = MaterialTheme.colorScheme.onBackground)
}
