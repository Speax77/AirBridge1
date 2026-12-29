package com.airbridge.relay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.ImageDecoder
import android.os.Build
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Stable
internal class QWallpaperState(context: Context) {
    private val prefs = context.getSharedPreferences("q_wallpaper", Context.MODE_PRIVATE)
    val file = File(context.filesDir, "wallpaper.jpg")
    var image by mutableStateOf<Bitmap?>(null)
    private var cachedBackdrop by mutableStateOf<Bitmap?>(null)
    val backdropImage: Bitmap? get() = if (image == null) null else cachedBackdrop
    var brightness by mutableFloatStateOf(prefs.getFloat("brightness", .88f).coerceIn(.35f, 1f))
    var tint by mutableFloatStateOf(prefs.getFloat("tint", .60f).coerceIn(.35f, .85f))
    var blur by mutableFloatStateOf(prefs.getFloat("blur", 8f).coerceIn(0f, 28f))
    var bounds by mutableStateOf(IntSize.Zero)
    var origin by mutableStateOf(IntOffset.Zero)
    fun publishBackdrop(bitmap: Bitmap?) { cachedBackdrop = bitmap }
    fun save() = prefs.edit().putFloat("brightness", brightness).putFloat("tint", tint).putFloat("blur", blur).apply()
}

internal val LocalQWallpaper = staticCompositionLocalOf<QWallpaperState?> { null }

@Composable
internal fun QWallpaperHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val state = remember(context.applicationContext) { QWallpaperState(context.applicationContext) }
    LaunchedEffect(state) {
        state.image = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(state.file.path) }
    }
    val dark = isAppDark()
    val density = LocalDensity.current.density
    val image = state.image
    val bounds = state.bounds
    val brightness = state.brightness
    val tint = state.tint
    val blur = state.blur
    // Recalculate only when the wallpaper, material settings or window size changes.
    // The pager and lens sample the same immutable cached image at their actual window positions.
    LaunchedEffect(image, bounds, dark, density, brightness, tint, blur) {
        if (image == null) {
            state.publishBackdrop(null)
        } else if (bounds.width > 0 && bounds.height > 0) {
            // Coalesce rapid slider updates without scheduling any work on page swipes.
            if (state.backdropImage != null) delay(48L)
            var rendered: Bitmap? = null
            try {
                withContext(Dispatchers.Default) {
                    rendered = renderBackdrop(image, bounds, density, brightness, tint, blur, dark)
                }
                state.publishBackdrop(rendered)
                rendered = null
            } finally {
                // A cancelled slider render can finish before dispatch back to the main thread.
                // Only recycle an unpublished image; all visible layers may retain the old cache.
                rendered?.recycle()
            }
        }
    }
    CompositionLocalProvider(LocalQWallpaper provides state, content = content)
}

private fun decodeWallpaper(context: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = (1440f / maxOf(info.size.width, info.size.height)).coerceAtMost(1f)
            decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    val w = options.outWidth; val h = options.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    while (maxOf(w / sample, h / sample) > 2400) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    val source = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val factor = (1440f / maxOf(source.width, source.height)).coerceAtMost(1f)
    val result = if (factor < 1f) Bitmap.createScaledBitmap(source,
        (source.width * factor).roundToInt().coerceAtLeast(1),
        (source.height * factor).roundToInt().coerceAtLeast(1), true) else source
    if (result !== source) source.recycle()
    return result
}

private suspend fun renderBackdrop(
    source: Bitmap,
    bounds: IntSize,
    density: Float,
    brightness: Float,
    tint: Float,
    blur: Float,
    dark: Boolean
): Bitmap {
    currentCoroutineContext().ensureActive()
    val cacheSize = wallpaperCacheSize(bounds)
    val w = cacheSize.width
    val h = cacheSize.height
    val downsample = maxOf(w, h).toFloat() / maxOf(bounds.width, bounds.height)
    val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    try {
        result.eraseColor(if (dark) 0xFF151519.toInt() else 0xFFF5F5F7.toInt())
        // Bake a single centered cover crop in window aspect ratio, never a per-page crop.
        val crop = wallpaperCoverRect(source.width, source.height, bounds, cacheSize)
        AndroidCanvas(result).drawBitmap(
            source, null, RectF(crop.left, crop.top, crop.right, crop.bottom),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        )
        val pixels = IntArray(w * h)
        result.getPixels(pixels, 0, w, 0, 0, w, h)
        val radius = (blur * density * downsample * .58f).roundToInt().coerceIn(0, 64)
        if (radius > 0) {
            val scratch = IntArray(pixels.size)
            repeat(2) {
                currentCoroutineContext().ensureActive()
                blurWallpaperPass(pixels, scratch, w, h, radius, horizontal = true)
                currentCoroutineContext().ensureActive()
                blurWallpaperPass(scratch, pixels, w, h, radius, horizontal = false)
            }
        }
        currentCoroutineContext().ensureActive()
        tintWallpaperPixels(pixels, brightness, tint, dark)
        currentCoroutineContext().ensureActive()
        result.setPixels(pixels, 0, w, 0, 0, w, h)
        return result
    } catch (error: Throwable) {
        result.recycle()
        throw error
    }
}

internal fun wallpaperCacheSize(bounds: IntSize): IntSize {
    val downsample = (1080f / maxOf(bounds.width, bounds.height)).coerceAtMost(1f)
    return IntSize((bounds.width * downsample).roundToInt().coerceAtLeast(1),
        (bounds.height * downsample).roundToInt().coerceAtLeast(1))
}

internal fun wallpaperCoverRect(sourceWidth: Int, sourceHeight: Int, bounds: IntSize, cacheSize: IntSize): Rect {
    val cover = maxOf(bounds.width.toFloat() / sourceWidth, bounds.height.toFloat() / sourceHeight)
    val cropW = sourceWidth * cover * cacheSize.width / bounds.width
    val cropH = sourceHeight * cover * cacheSize.height / bounds.height
    val left = (cacheSize.width - cropW) / 2f
    val top = (cacheSize.height - cropH) / 2f
    return Rect(left, top, left + cropW, top + cropH)
}

// Edge-clamped separable blur: cost is linear in pixels, independent of the radius.
internal fun blurWallpaperPass(
    input: IntArray,
    output: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val span = if (horizontal) width else height
    val lines = if (horizontal) height else width
    val step = if (horizontal) 1 else width
    val count = radius * 2 + 1
    val half = count / 2
    for (line in 0 until lines) {
        val start = if (horizontal) line * width else line
        var r = 0; var g = 0; var b = 0
        for (k in -radius..radius) {
            val color = input[start + k.coerceIn(0, span - 1) * step]
            r += color shr 16 and 255
            g += color shr 8 and 255
            b += color and 255
        }
        for (i in 0 until span) {
            output[start + i * step] = 0xFF000000.toInt() or (((r + half) / count) shl 16) or
                (((g + half) / count) shl 8) or ((b + half) / count)
            val remove = input[start + (i - radius).coerceIn(0, span - 1) * step]
            val add = input[start + (i + radius + 1).coerceIn(0, span - 1) * step]
            r += (add shr 16 and 255) - (remove shr 16 and 255)
            g += (add shr 8 and 255) - (remove shr 8 and 255)
            b += (add and 255) - (remove and 255)
        }
    }
}

private fun minimumWallpaperTint(dark: Boolean) = if (dark) .60f else .48f

internal fun tintWallpaperPixels(pixels: IntArray, brightness: Float, tint: Float, dark: Boolean) {
    val base = if (dark) 0xFF151519.toInt() else 0xFFF5F5F7.toInt()
    val alpha = tint.coerceAtLeast(minimumWallpaperTint(dark))
    val weight = brightness * (1f - alpha)
    val tableR = IntArray(256) { (it * weight + (base shr 16 and 255) * alpha).roundToInt().coerceIn(0, 255) }
    val tableG = IntArray(256) { (it * weight + (base shr 8 and 255) * alpha).roundToInt().coerceIn(0, 255) }
    val tableB = IntArray(256) { (it * weight + (base and 255) * alpha).roundToInt().coerceIn(0, 255) }
    for (i in pixels.indices) {
        val p = pixels[i]
        pixels[i] = 0xFF000000.toInt() or (tableR[p shr 16 and 255] shl 16) or
            (tableG[p shr 8 and 255] shl 8) or tableB[p and 255]
    }
}

@Composable
internal fun QBackdrop(modifier: Modifier = Modifier) {
    val state = LocalQWallpaper.current
    val dark = isAppDark()
    val base = remember(dark) {
        Brush.linearGradient(if (dark) listOf(Color(0xFF181D25), Color(0xFF101012), Color(0xFF20212A))
            else listOf(Color(0xFFE3EAF2), Color(0xFFF5F5F7), Color(0xFFE6E3EE)))
    }
    Box(modifier.background(base)
        .onSizeChanged { state?.bounds = it }
        .onGloballyPositioned { position ->
            val offset = position.positionInWindow()
            state?.origin = IntOffset(offset.x.roundToInt(), offset.y.roundToInt())
        }) {
        val bitmap = state?.backdropImage
        if (bitmap != null) {
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
        }
    }
}

@Composable
internal fun QNavBackdrop(modifier: Modifier) {
    QNavWallpaperSample(modifier, lens = null)
}

@Composable
internal fun QNavLensBackdrop(modifier: Modifier, lens: () -> Rect) {
    QNavWallpaperSample(modifier, lens)
}

@Composable
private fun QNavWallpaperSample(modifier: Modifier, lens: (() -> Rect)?) {
    val state = LocalQWallpaper.current ?: return
    val bitmap = state.backdropImage ?: return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var position by remember { mutableStateOf<IntOffset?>(null) }
    val clip = remember { Path() }
    Canvas(modifier.clipToBounds().onGloballyPositioned { coordinates ->
        val point = coordinates.positionInWindow()
        position = IntOffset(point.x.roundToInt(), point.y.roundToInt())
    }) {
        val point = position ?: return@Canvas
        val bounds = state.bounds
        if (bounds.width <= 0 || bounds.height <= 0) return@Canvas
        val offset = state.origin - point
        if (lens == null) {
            drawImage(image, dstOffset = offset, dstSize = bounds, alpha = .42f)
        } else {
            val rect = lens()
            if (rect.width <= 0f || rect.height <= 0f) return@Canvas
            val radius = minOf(rect.width, rect.height) * .5f
            clip.reset()
            clip.addRoundRect(RoundRect(rect, CornerRadius(radius)))
            clipPath(clip) {
                // Slight displacement in an otherwise identical sample; the image stays cached.
                scale(1.025f, 1.025f, pivot = rect.center) {
                    drawImage(image, dstOffset = offset, dstSize = bounds, alpha = .30f)
                }
            }
        }
    }
}

@Composable
internal fun QWallpaperScreen() {
    val state = LocalQWallpaper.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val minimumTint = minimumWallpaperTint(isAppDark())
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bitmap = decodeWallpaper(context, uri) ?: error("无法读取图片")
                        val temp = File(state.file.parentFile, "wallpaper.tmp")
                        try {
                            temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                            check(temp.renameTo(state.file))
                        } finally {
                            bitmap.recycle()
                        }
                        BitmapFactory.decodeFile(state.file.path) ?: error("无法读取背景图片")
                    }.getOrNull()
                }
                if (result != null) state.image = result
                else Toast.makeText(context, "无法读取背景图片", Toast.LENGTH_SHORT).show()
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassButton(if (busy) "正在处理…" else "选择背景图", { if (!busy) picker.launch("image/*") })
        if (state.image != null) {
            Text("亮度", style = MaterialTheme.typography.titleSmall)
            Slider(value = state.brightness, onValueChange = { state.brightness = it }, onValueChangeFinished = state::save, valueRange = .35f..1f)
            Text("玻璃底色", style = MaterialTheme.typography.titleSmall)
            Slider(value = state.tint.coerceAtLeast(minimumTint), onValueChange = { state.tint = it }, onValueChangeFinished = state::save, valueRange = minimumTint..0.85f)
            Text("模糊", style = MaterialTheme.typography.titleSmall)
            Slider(value = state.blur, onValueChange = { state.blur = it }, onValueChangeFinished = state::save, valueRange = 0f..28f)
            GlassButton("恢复默认背景", {
                if (!busy) {
                    busy = true
                    scope.launch {
                        withContext(Dispatchers.IO) { state.file.delete() }
                        state.image = null
                        busy = false
                    }
                }
            })
        }
        Spacer(Modifier.height(16.dp))
    }
}
