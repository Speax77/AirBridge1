package com.airbridge.relay.ui

import com.airbridge.relay.ParticleBlue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airbridge.relay.core.AppGraph
import com.airbridge.relay.data.ThemeMode

// 银白与墨黑两套表面，蓝色只标识可操作项和当前选择。
val SystemBlue = ParticleBlue.deep
val SystemGreen @Composable get() = if (isAppDark()) Color(0xFF50E2B1) else Color(0xFF007755)
val SystemOrange @Composable get() = if (isAppDark()) Color(0xFFFFBE77) else Color(0xFFA85507)
val SystemRed @Composable get() = MaterialTheme.colorScheme.error

private val LightColors = lightColorScheme(
    primary = SystemBlue, onPrimary = Color.White,
    primaryContainer = Color(0xFFDEE7FF), onPrimaryContainer = Color(0xFF002680),
    secondary = Color(0xFF52627D), onSecondary = Color.White,
    background = Color(0xFFF9FAFD), onBackground = Color(0xFF0A101D),
    surface = Color.White, onSurface = Color(0xFF0A101D),
    surfaceVariant = Color(0xFFECEFF5), onSurfaceVariant = Color(0xFF58647A),
    outline = Color(0xFF8994A9), outlineVariant = Color(0xFFDFE4EF),
    error = Color(0xFFC22F42), onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = ParticleBlue.ice, onPrimary = Color(0xFF061638),
    primaryContainer = Color(0xFF193268), onPrimaryContainer = Color(0xFFD0DFFF),
    secondary = Color(0xFFA6B8D5), onSecondary = Color(0xFF0B1021),
    background = Color(0xFF080A10), onBackground = Color(0xFFF5F7FF),
    surface = Color(0xFF11141D), onSurface = Color(0xFFF5F7FF),
    surfaceVariant = Color(0xFF1B202C), onSurfaceVariant = Color(0xFF9BA7BC),
    outline = Color(0xFF65738D), outlineVariant = Color(0xFF242936),
    error = Color(0xFFFF8492), onError = Color(0xFF37000D)
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 35.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

/**
 * 当前生效的深浅色。
 *
 * 组件里不要再直接调用 `isSystemInDarkTheme()`：设置页可以强制浅色 / 深色，
 * 必须统一读这个值，否则只有 MaterialTheme 变了、表面色不跟着变。
 */
val LocalAppDark = staticCompositionLocalOf { false }

@Composable
fun isAppDark(): Boolean = LocalAppDark.current

@Composable
fun AirBridgeTheme(content: @Composable () -> Unit) {
    val revision = AppGraph.settings.revision.collectAsStateWithLifecycle().value
    val mode = remember(revision) { AppGraph.settings.themeMode }
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MatchSystemBars(dark)
    CompositionLocalProvider(LocalAppDark provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            content = content
        )
    }
}

@Composable
internal fun MatchSystemBars(dark: Boolean) {
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        activity?.window?.let { window ->
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        }
    }
}
