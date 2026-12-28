package com.airbridge.relay.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class QWallpaperMathTest {
    private fun gray(level: Int) = 0xFF000000.toInt() or (level shl 16) or (level shl 8) or level

    @Test fun blurClampsAtEdges() {
        val input = intArrayOf(gray(0), gray(90), gray(180))
        val output = IntArray(input.size)
        blurWallpaperPass(input, output, 3, 1, 1, horizontal = true)
        assertArrayEquals(intArrayOf(gray(30), gray(90), gray(150)), output)
        blurWallpaperPass(input, output, 1, 3, 1, horizontal = false)
        assertArrayEquals(intArrayOf(gray(30), gray(90), gray(150)), output)
    }

    @Test fun largeBlurPreservesUniformOpaqueColorOnTinyImages() {
        val color = 0xFF3D719B.toInt()
        val input = IntArray(6) { color }
        val output = IntArray(6)
        blurWallpaperPass(input, output, 3, 2, 64, horizontal = true)
        assertArrayEquals(input, output)
        blurWallpaperPass(input, output, 3, 2, 64, horizontal = false)
        assertArrayEquals(input, output)
    }

    @Test fun tintAndBrightnessMatchSingleOpaqueOverlay() {
        val light = intArrayOf(gray(200))
        tintWallpaperPixels(light, .8f, .5f, dark = false)
        assertEquals(0xFFCCCED0.toInt(), light[0])
    }
}
