package com.airbridge.relay.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class QWallpaperMathTest {
    private fun gray(level: Int) = 0xFF000000.toInt() or (level shl 16) or (level shl 8) or level

    @Test fun cacheCapsLongestEdgeWithoutUpscaling() {
        assertEquals(IntSize(540, 1080), wallpaperCacheSize(IntSize(1440, 2880)))
        assertEquals(IntSize(1080, 810), wallpaperCacheSize(IntSize(2400, 1800)))
        assertEquals(IntSize(320, 640), wallpaperCacheSize(IntSize(320, 640)))
    }

    @Test fun fittedImageCropsTheSameWindowInTheReducedCache() {
        val portrait = IntSize(1440, 2880)
        assertEquals(Rect(-810f, 0f, 1350f, 1080f),
            wallpaperCoverRect(2000, 1000, portrait, wallpaperCacheSize(portrait)))
        val landscape = IntSize(2400, 1200)
        assertEquals(Rect(0f, -810f, 1080f, 1350f),
            wallpaperCoverRect(1000, 2000, landscape, wallpaperCacheSize(landscape)))
    }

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
        assertEquals(0xFFCBCBCC.toInt(), light[0])

        val dark = intArrayOf(gray(200))
        tintWallpaperPixels(dark, 1f, .35f, dark = true)
        assertEquals(0xFF5D5D5F.toInt(), dark[0])
    }
}
