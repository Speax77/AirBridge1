package com.airbridge.relay.ui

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
val SystemBlue = Color(0xFF0067CE)
val SystemGreen @Composable get() = if (isAppDark()) Color(0xFF50E2B1) else Color(0xFF007755)
val SystemOrange @Composable get() = if (isAppDark()) Color(0xFFFFBE77) else Color(0xFFA85507)
val SystemRed @Composable get() = MaterialTheme.colorScheme.error

private val LightColors = lightColorScheme(
    primary = SystemBlue, onPrimary = Color.White,
    primaryContainer = Color(0xFFE2EFFF), onPrimaryContainer = Color(0xFF073E7E),
    secondary = Color(0xFF52545A), onSecondary = Color.White,
    background = Color(0xFFF2F2F7), onBackground = Color(0xFF1D1D1F),
    surface = Color.White, onSurface = Color(0xFF1D1D1F),
    surfaceTint = SystemBlue, surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F5F7),
    surfaceContainer = Color(0xFFF0F0F3), surfaceContainerHigh = Color(0xFFEAEAF0),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    surfaceVariant = Color(0xFFEBEBF0), onSurfaceVariant = Color(0xFF555861),
    outline = Color(0xFF85858D), outlineVariant = Color(0xFFDDDDE2),
    error = Color(0xFFB72438), onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF68ACFF), onPrimary = Color(0xFF061726),
    primaryContainer = Color(0xFF19344D), onPrimaryContainer = Color(0xFFDCEEFF),
    secondary = Color(0xFFB4B7C0), onSecondary = Color(0xFF151518),
    background = Color(0xFF000000), onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF202024), onSurface = Color(0xFFF5F5F7),
    surfaceTint = Color(0xFF68ACFF), surfaceContainerLowest = Color(0xFF141416), surfaceContainerLow = Color(0xFF1A1A1D),
    surfaceContainer = Color(0xFF222225), surfaceContainerHigh = Color(0xFF2B2B30),
    surfaceContainerHighest = Color(0xFF35353B),
    surfaceVariant = Color(0xFF29292E), onSurfaceVariant = Color(0xFFB4B4BE),
    outline = Color(0xFF858591), outlineVariant = Color(0xFF3B3B42),
    error = Color(0xFFFF8696), onError = Color(0xFF3C0711)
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
