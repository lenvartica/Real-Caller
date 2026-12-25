package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.local.ThemeMode

data class AccentPreset(
    val name: String,
    val argb: Long
)

val ACCENT_COLOR_PRESETS = listOf(
    AccentPreset("Electric Blue", 0xFF2563EBL),
    AccentPreset("Ocean Teal", 0xFF0D9488L),
    AccentPreset("Emerald", 0xFF16A34AL),
    AccentPreset("Indigo", 0xFF4F46E5L),
    AccentPreset("Violet", 0xFF7C3AEDL),
    AccentPreset("Crimson", 0xFFE11D48L),
    AccentPreset("Amber", 0xFFD97706L)
)

fun buildLightColorScheme(accentColor: Color) = lightColorScheme(
    primary = accentColor,
    onPrimary = if (accentColor.luminance() > 0.52f) Color(0xFF0B1220) else Color.White,
    primaryContainer = lerp(accentColor, Color.White, 0.85f),
    onPrimaryContainer = lerp(accentColor, Color.Black, 0.50f),
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightOnSurface,
    tertiary = CallGreen,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightBackground,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineSubtle,
    error = CallRed,
    onError = Color.White,
    errorContainer = CallRedSoft,
    onErrorContainer = Color(0xFF7F1D1D)
)

fun buildDarkColorScheme(accentColor: Color, oledDark: Boolean) = darkColorScheme(
    primary = lerp(accentColor, Color.White, 0.28f),
    onPrimary = if (lerp(accentColor, Color.White, 0.28f).luminance() > 0.52f) {
        Color(0xFF0B1220)
    } else {
        Color.White
    },
    primaryContainer = lerp(accentColor, Color.Black, 0.52f),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF0B1220),
    secondaryContainer = if (oledDark) Color(0xFF1A2230) else DarkSurfaceVariant,
    onSecondaryContainer = Color.White,
    tertiary = CallGreenDark,
    onTertiary = Color(0xFF00381E),
    background = if (oledDark) Color.Black else DarkBackground,
    onBackground = DarkOnSurface,
    surface = if (oledDark) Color.Black else DarkBackground,
    onSurface = DarkOnSurface,
    surfaceVariant = if (oledDark) Color(0xFF1A2230) else DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLow = if (oledDark) Color(0xFF0C1016) else DarkSurface,
    surfaceContainer = if (oledDark) Color(0xFF131822) else DarkSurfaceContainer,
    surfaceContainerHigh = if (oledDark) Color(0xFF1D2432) else DarkSurfaceVariant,
    outline = if (oledDark) Color(0xFF475569) else DarkOutline,
    outlineVariant = if (oledDark) Color(0xFF2B3547) else DarkOutlineSubtle,
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF4A0808),
    errorContainer = Color(0xFF5A161A),
    onErrorContainer = Color(0xFFFFE5E5)
)

val RealCallerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RealCallerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    oledDarkMode: Boolean = false,
    accentColorArgb: Long = 0xFF2563EBL,
    forceDarkSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val accent = Color(accentColorArgb.toInt())
    val colorScheme = if (useDark) {
        buildDarkColorScheme(accentColor = accent, oledDark = oledDarkMode)
    } else {
        buildLightColorScheme(accentColor = accent)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                val lightIcons = !useDark && !forceDarkSystemBars
                controller.isAppearanceLightStatusBars = lightIcons
                controller.isAppearanceLightNavigationBars = lightIcons
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RealCallerTypography,
        shapes = RealCallerShapes,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
