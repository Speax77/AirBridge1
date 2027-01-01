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
        moveTo(1.5f, 10f); lineTo(1.5f, 14f)
        moveTo(6.75f, 7.5f); lineTo(6.75f, 16.5f)
        moveTo(12f, 3.5f); lineTo(12f, 20.5f)
        moveTo(17.25f, 7.5f); lineTo(17.25f, 16.5f)
        moveTo(22.5f, 10f); lineTo(22.5f, 14f)
    }
    val Settings = line("EchoSettings") {
        moveTo(10.6f, 1.7f)
        lineTo(13.4f, 1.7f)
        curveTo(15.6f, 1.7f, 14.2f, 6.3f, 18.4f, 4.8f)
        curveTo(19.3f, 4.5f, 19.9f, 4.8f, 20.3f, 5.5f)
        lineTo(21.6f, 7.8f)
        curveTo(22.7f, 9.7f, 19.7f, 9.7f, 19.7f, 12f)
        curveTo(19.7f, 14.3f, 22.7f, 14.3f, 21.6f, 16.2f)
        lineTo(20.3f, 18.5f)
        curveTo(19.9f, 19.2f, 19.3f, 19.5f, 18.4f, 19.2f)
        curveTo(14.2f, 17.7f, 15.6f, 22.3f, 13.4f, 22.3f)
        lineTo(10.6f, 22.3f)
        curveTo(8.4f, 22.3f, 9.8f, 17.7f, 5.6f, 19.2f)
        curveTo(4.7f, 19.5f, 4.1f, 19.2f, 3.7f, 18.5f)
        lineTo(2.4f, 16.2f)
        curveTo(1.3f, 14.3f, 4.3f, 14.3f, 4.3f, 12f)
        curveTo(4.3f, 9.7f, 1.3f, 9.7f, 2.4f, 7.8f)
        lineTo(3.7f, 5.5f)
        curveTo(4.1f, 4.8f, 4.7f, 4.5f, 5.6f, 4.8f)
        curveTo(9.8f, 6.3f, 8.4f, 1.7f, 10.6f, 1.7f)
        close()
        moveTo(15f, 12f)
        arcTo(3f, 3f, 0f, true, true, 9f, 12f)
        arcTo(3f, 3f, 0f, true, true, 15f, 12f)
        close()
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
