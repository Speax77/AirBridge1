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
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
    }.build()

    val Status = line("QStatus") {
        moveTo(3f, 11f); lineTo(3f, 13f)
        moveTo(7.5f, 7f); lineTo(7.5f, 17f)
        moveTo(12f, 3.5f); lineTo(12f, 20.5f)
        moveTo(16.5f, 6.5f); lineTo(16.5f, 17.5f)
        moveTo(21f, 10f); lineTo(21f, 14f)
    }
    val Logs = line("QLogs") {
        moveTo(12f, 3f); curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
        curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
        curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
        curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f); close()
        moveTo(12f, 6.5f); lineTo(12f, 12f); lineTo(15.5f, 14.5f)
    }
}
