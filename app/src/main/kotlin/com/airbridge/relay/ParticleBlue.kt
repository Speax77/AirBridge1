package com.airbridge.relay

import androidx.compose.ui.graphics.Color

/** 粒子渲染使用 RGB，控件使用不透明的 Compose 颜色。信封使用夜间粒子最前面的四档蓝色。 */
internal object ParticleBlue {
    const val INDIGO = 0x2945FF
    const val ROYAL = 0x2357FF
    const val AZURE = 0x207CFF
    const val SKY = 0x27ACFF
    const val ICE = 0x74ACFF
    const val BLUE = 0x2666FF
    const val DEEP = 0x2341F0

    private fun solid(rgb: Int) = Color(0xFF000000.toInt() or rgb)
    val indigo = solid(INDIGO)
    val royal = solid(ROYAL)
    val blue = solid(BLUE)
    val deep = solid(DEEP)
    val ice = solid(ICE)
}
