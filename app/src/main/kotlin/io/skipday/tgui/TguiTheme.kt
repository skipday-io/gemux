package io.skipday.tgui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    fun next(): ThemeMode = when (this) {
        SYSTEM -> LIGHT
        LIGHT -> DARK
        DARK -> SYSTEM
    }

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * Braun-inspired industrial-minimalist color tokens for Termux GUI.
 * Flat matte surfaces, crisp 1dp hairlines, restrained signal-orange accent,
 * and phosphor-green live telemetry.
 */
@Immutable
data class TguiPalette(
    val bg: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceElevated: Color,
    val ink: Color,
    val inkMuted: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val onAccent: Color,
    val live: Color,
    val onLive: Color,
    val danger: Color,
    val onDanger: Color,
)

val DarkTguiPalette = TguiPalette(
    bg = Color(0xFF0E0F11),
    surface = Color(0xFF16181C),
    surfaceSubtle = Color(0xFF202329),
    surfaceElevated = Color(0xFF1C1F25),
    ink = Color(0xFFF2F1EC),
    inkMuted = Color(0xFF8E939D),
    border = Color(0xFF292D35),
    borderStrong = Color(0xFF3C424E),
    accent = Color(0xFFFF6B2B),
    onAccent = Color(0xFF0E0F11),
    live = Color(0xFF22C55E),
    onLive = Color(0xFF052E16),
    danger = Color(0xFFEF4444),
    onDanger = Color(0xFFFFFFFF),
)

val LightTguiPalette = TguiPalette(
    bg = Color(0xFFF2F1EC),
    surface = Color(0xFFFAF9F5),
    surfaceSubtle = Color(0xFFE7E5DD),
    surfaceElevated = Color(0xFFFFFFFF),
    ink = Color(0xFF121315),
    inkMuted = Color(0xFF5C6066),
    border = Color(0xFFD6D3C9),
    borderStrong = Color(0xFFB7B3A6),
    accent = Color(0xFFE85A1B),
    onAccent = Color(0xFFFFFFFF),
    live = Color(0xFF168A45),
    onLive = Color(0xFFFFFFFF),
    danger = Color(0xFFC92A2A),
    onDanger = Color(0xFFFFFFFF),
)

val LocalIsDarkTheme = staticCompositionLocalOf { true }
val LocalTguiPalette = staticCompositionLocalOf { DarkTguiPalette }

val OutfitFont = FontFamily(
    Font(R.font.outfit_light, FontWeight.Light),
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_bold, FontWeight.Bold),
)

val JetBrainsMonoFont = FontFamily(
    Font(R.font.jetbrains_mono_nf_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_nf_bold, FontWeight.Bold),
)

private fun TguiPalette.toColorScheme(dark: Boolean) = if (dark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = live,
        onSecondary = onLive,
        tertiary = ink,
        onTertiary = bg,
        background = bg,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceSubtle,
        onSurfaceVariant = inkMuted,
        outline = border,
        outlineVariant = borderStrong,
        error = danger,
        onError = onDanger,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        secondary = live,
        onSecondary = onLive,
        tertiary = ink,
        onTertiary = bg,
        background = bg,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceSubtle,
        onSurfaceVariant = inkMuted,
        outline = border,
        outlineVariant = borderStrong,
        error = danger,
        onError = onDanger,
    )
}

private val TguiShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

private val TguiTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.6.sp,
    ),
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Suppress("DEPRECATION")
fun applySystemBarAppearance(activity: Activity, darkTheme: Boolean) {
    val window = activity.window ?: return
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.statusBarColor = android.graphics.Color.TRANSPARENT
    window.navigationBarColor = android.graphics.Color.TRANSPARENT
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    controller.isAppearanceLightStatusBars = !darkTheme
    controller.isAppearanceLightNavigationBars = !darkTheme
}

@Composable
fun TguiTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = if (dark) DarkTguiPalette else LightTguiPalette
    val view = LocalView.current
    SideEffect {
        val activity = view.context.findActivity()
        if (activity != null) {
            applySystemBarAppearance(activity, dark)
        }
    }
    CompositionLocalProvider(
        LocalIsDarkTheme provides dark,
        LocalTguiPalette provides palette,
    ) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(dark),
            typography = TguiTypography,
            shapes = TguiShapes,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides palette.ink,
                content = content,
            )
        }
    }
}
