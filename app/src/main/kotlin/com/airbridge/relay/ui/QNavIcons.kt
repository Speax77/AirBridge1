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
    val Transfer = line("QTransfer") {
        moveTo(3f, 8f); lineTo(20.5f, 8f)
        moveTo(16f, 3.5f); lineTo(20.5f, 8f); lineTo(16f, 12.5f)
        moveTo(21f, 16f); lineTo(3.5f, 16f)
        moveTo(8f, 11.5f); lineTo(3.5f, 16f); lineTo(8f, 20.5f)
    }
    val Channels = line("QChannels") {
        moveTo(10f, 3f); lineTo(14f, 3f); quadTo(15.5f, 3f, 15.5f, 4.5f)
        lineTo(15.5f, 8f); quadTo(15.5f, 9.5f, 14f, 9.5f); lineTo(10f, 9.5f)
        quadTo(8.5f, 9.5f, 8.5f, 8f); lineTo(8.5f, 4.5f); quadTo(8.5f, 3f, 10f, 3f); close()
        moveTo(4f, 15f); lineTo(8f, 15f); quadTo(9.5f, 15f, 9.5f, 16.5f)
        lineTo(9.5f, 20f); quadTo(9.5f, 21.5f, 8f, 21.5f); lineTo(4f, 21.5f)
        quadTo(2.5f, 21.5f, 2.5f, 20f); lineTo(2.5f, 16.5f); quadTo(2.5f, 15f, 4f, 15f); close()
        moveTo(16f, 15f); lineTo(20f, 15f); quadTo(21.5f, 15f, 21.5f, 16.5f)
        lineTo(21.5f, 20f); quadTo(21.5f, 21.5f, 20f, 21.5f); lineTo(16f, 21.5f)
        quadTo(14.5f, 21.5f, 14.5f, 20f); lineTo(14.5f, 16.5f); quadTo(14.5f, 15f, 16f, 15f); close()
        moveTo(12f, 9.5f); lineTo(12f, 12.5f)
        moveTo(6f, 15f); lineTo(6f, 12.5f); lineTo(18f, 12.5f); lineTo(18f, 15f)
    }
    val Logs = line("QLogs") {
        moveTo(12f, 3f); curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
        curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
        curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
        curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f); close()
        moveTo(12f, 6.5f); lineTo(12f, 12f); lineTo(15.5f, 14.5f)
    }
    val Inbox = line("QInbox") {
        moveTo(3.5f, 6f); lineTo(20.5f, 6f); quadTo(22f, 6f, 22f, 7.5f)
        lineTo(22f, 19f); quadTo(22f, 20.5f, 20.5f, 20.5f); lineTo(3.5f, 20.5f)
        quadTo(2f, 20.5f, 2f, 19f); lineTo(2f, 7.5f); quadTo(2f, 6f, 3.5f, 6f); close()
        moveTo(2.5f, 12f); lineTo(8f, 12f); lineTo(10f, 15f); lineTo(14f, 15f)
        lineTo(16f, 12f); lineTo(21.5f, 12f)
    }
}
