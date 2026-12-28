package com.airbridge.relay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Stable
internal class QWallpaperState(context: Context) {
    private val prefs = context.getSharedPreferences("q_wallpaper", Context.MODE_PRIVATE)
    val file = File(context.filesDir, "wallpaper.jpg")
    var image by mutableStateOf<Bitmap?>(null)
    var brightness by mutableFloatStateOf(prefs.getFloat("brightness", .88f).coerceIn(.35f, 1f))
    var tint by mutableFloatStateOf(prefs.getFloat("tint", .60f).coerceIn(.35f, .85f))
    var blur by mutableFloatStateOf(prefs.getFloat("blur", 8f).coerceIn(0f, 28f))
    var bounds by mutableStateOf(IntSize.Zero)
    var origin by mutableStateOf(IntOffset.Zero)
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

@Composable
internal fun QBackdrop(modifier: Modifier = Modifier) {
    val state = LocalQWallpaper.current
    val dark = isAppDark()
    val base = if (dark) listOf(Color(0xFF101C32), Color(0xFF101420), Color(0xFF18263B))
        else listOf(Color(0xFFDCEAF8), Color(0xFFF4F7FC), Color(0xFFDFE8F6))
    Box(modifier.background(Brush.linearGradient(base))
        .onSizeChanged { state?.bounds = it }
        .onGloballyPositioned { position ->
            val offset = position.positionInWindow()
            state?.origin = IntOffset(offset.x.roundToInt(), offset.y.roundToInt())
        }) {
        if (state?.image != null) {
            WallpaperImage(state, Modifier.fillMaxSize().blur(state.blur.dp), IntOffset.Zero)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - state.brightness)))
            Box(Modifier.fillMaxSize().background((if (dark) Color(0xFF10192D) else Color(0xFFF8FBFF)).copy(alpha = state.tint.coerceAtLeast(if (dark) .60f else .48f))))
        }
    }
}

@Composable
private fun WallpaperImage(state: QWallpaperState, modifier: Modifier, offset: IntOffset) {
    val bitmap = state.image ?: return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Canvas(modifier) {
        val width = state.bounds.width.takeIf { it > 0 }?.toFloat() ?: size.width
        val height = state.bounds.height.takeIf { it > 0 }?.toFloat() ?: size.height
        val scale = maxOf(width / image.width, height / image.height)
        val w = (image.width * scale).roundToInt().coerceAtLeast(1)
        val h = (image.height * scale).roundToInt().coerceAtLeast(1)
        drawImage(image, dstOffset = IntOffset(((width - w) / 2).roundToInt() - offset.x,
            ((height - h) / 2).roundToInt() - offset.y), dstSize = IntSize(w, h))
    }
}

@Composable
internal fun QNavBackdrop(modifier: Modifier) {
    val state = LocalQWallpaper.current ?: return
    if (state.image == null) return
    var position by remember { mutableStateOf(IntOffset.Zero) }
    Box(modifier.onGloballyPositioned { coordinates ->
        val point = coordinates.positionInWindow()
        position = IntOffset(point.x.roundToInt(), point.y.roundToInt())
    }) {
        WallpaperImage(state, Modifier.fillMaxSize().blur(18.dp), position - state.origin)
        Box(Modifier.fillMaxSize().background((if (isAppDark()) Color(0xFF111B32) else Color.White).copy(alpha = .65f)))
    }
}

@Composable
internal fun QWallpaperScreen() {
    val state = LocalQWallpaper.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bitmap = decodeWallpaper(context, uri) ?: error("无法读取图片")
                        val temp = File(state.file.parentFile, "wallpaper.tmp")
                        temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                        check(temp.renameTo(state.file))
                        bitmap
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
        Text("图片仅保存在本机。", color = mutedTextColor(), style = MaterialTheme.typography.bodySmall)
        GlassButton(if (busy) "正在处理…" else "选择背景图", { if (!busy) picker.launch("image/*") })
        if (state.image != null) {
            Text("亮度", style = MaterialTheme.typography.titleSmall)
            Slider(value = state.brightness, onValueChange = { state.brightness = it }, onValueChangeFinished = state::save, valueRange = .35f..1f)
            Text("玻璃底色", style = MaterialTheme.typography.titleSmall)
            Slider(value = state.tint, onValueChange = { state.tint = it }, onValueChangeFinished = state::save, valueRange = .35f..0.85f)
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
