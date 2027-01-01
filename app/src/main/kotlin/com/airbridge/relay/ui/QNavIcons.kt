package com.airbridge.relay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object QNavIcons {
    private fun line(name: String, draw: PathBuilder.() -> Unit) = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
    ).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.25f, strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
    }.build()

    val Status = line("EchoStatus") {
        moveTo(3f, 11f); lineTo(3f, 13f)
        moveTo(7.5f, 7f); lineTo(7.5f, 17f)
        moveTo(12f, 3.5f); lineTo(12f, 20.5f)
        moveTo(16.5f, 6.5f); lineTo(16.5f, 17.5f)
        moveTo(21f, 10f); lineTo(21f, 14f)
    }
    val Logs = line("EchoLogs") {
        moveTo(3f, 11f)
        curveTo(3.5f, 6.4f, 7.2f, 3f, 12f, 3f)
        curveTo(17f, 3f, 21f, 7f, 21f, 12f)
        curveTo(21f, 17f, 17f, 21f, 12f, 21f)
        curveTo(8.7f, 21f, 5.8f, 19.2f, 4.2f, 16.6f)
        moveTo(2f, 7.5f); lineTo(3f, 11.5f); lineTo(7f, 10.5f)
        moveTo(12f, 6.8f); lineTo(12f, 12f); lineTo(15.7f, 14.6f)
    }
}
