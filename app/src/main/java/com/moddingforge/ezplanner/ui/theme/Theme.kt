package com.moddingforge.ezplanner.ui.theme

import android.app.Activity
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings

/** A background family: page, cards and text colors that belong together. */
data class BackgroundPreset(
    @StringRes val nameRes: Int,
    val background: Color,
    val surfaceLow: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
)

val DarkBackgrounds = listOf(
    BackgroundPreset(R.string.settings_theme_dark, Color(0xFF0F1114), Color(0xFF181B20), Color(0xFF22262D), Color(0xFF2B3038), Color(0xFFE6E8EC), Color(0xFFA4AAB4), Color(0xFF4A505A), Color(0xFF30353D)),
    BackgroundPreset(R.string.settings_theme_black, Color(0xFF000000), Color(0xFF0E0F11), Color(0xFF17191C), Color(0xFF212428), Color(0xFFE6E8EC), Color(0xFFA4AAB4), Color(0xFF45494F), Color(0xFF2A2D32)),
    BackgroundPreset(R.string.settings_theme_night_blue, Color(0xFF0D1424), Color(0xFF141C2F), Color(0xFF1C263B), Color(0xFF253048), Color(0xFFE3E8F2), Color(0xFFA0AABD), Color(0xFF46506A), Color(0xFF2C3550)),
    BackgroundPreset(R.string.settings_theme_forest_green, Color(0xFF0E1713), Color(0xFF15201B), Color(0xFF1D2A24), Color(0xFF26352E), Color(0xFFE2EBE6), Color(0xFFA1B0A8), Color(0xFF47554E), Color(0xFF2C3832)),
    BackgroundPreset(R.string.settings_theme_plum, Color(0xFF16101A), Color(0xFF1E1724), Color(0xFF282030), Color(0xFF32293B), Color(0xFFEDE6F0), Color(0xFFB2A7B8), Color(0xFF53485A), Color(0xFF372E3E)),
)

val LightBackgrounds = listOf(
    BackgroundPreset(R.string.settings_theme_light, Color(0xFFF3F4F7), Color(0xFFF8F9FB), Color(0xFFFFFFFF), Color(0xFFE8EAEE), Color(0xFF1B1E23), Color(0xFF5C6370), Color(0xFFB5BAC3), Color(0xFFDADDE3)),
    BackgroundPreset(R.string.settings_theme_sand, Color(0xFFF3EEE5), Color(0xFFF8F4EC), Color(0xFFFFFBF4), Color(0xFFE9E1D3), Color(0xFF2A251D), Color(0xFF6E6455), Color(0xFFBFB4A2), Color(0xFFE0D6C5)),
    BackgroundPreset(R.string.settings_theme_mint, Color(0xFFEEF5F1), Color(0xFFF5FAF7), Color(0xFFFFFFFF), Color(0xFFDFEBE4), Color(0xFF17231D), Color(0xFF586A60), Color(0xFFADBFB4), Color(0xFFD4E2DA)),
    BackgroundPreset(R.string.settings_theme_sky, Color(0xFFEEF2FA), Color(0xFFF5F7FC), Color(0xFFFFFFFF), Color(0xFFDFE6F3), Color(0xFF18202E), Color(0xFF59647A), Color(0xFFAEB9CC), Color(0xFFD5DDEC)),
)

val AccentColors = listOf(0xFF7FA7FF, 0xFF4CD08A, 0xFFFFB454, 0xFFB18CFF, 0xFF4DD0E1, 0xFFFF7A9A, 0xFFFFD54F, 0xFFFF6B6B)

/** 0 = automatic. */
val TextColors = listOf(0L, 0xFFFFFFFF, 0xFFF3EBDD, 0xFFC9CED6, 0xFF1B1E23, 0xFF1B2B4B, 0xFF3A2A1A)

/** WCAG contrast ratio of two colors (1..21). */
fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance() + 0.05f
    val l2 = b.luminance() + 0.05f
    return maxOf(l1, l2) / minOf(l1, l2)
}

/** Semantic colors for money. */
@Immutable
data class MoneyColors(
    val income: Color = Color(0xFF4CD08A),
    val expense: Color = Color(0xFFFF6B6B),
    val transfer: Color = Color(0xFF7FA7FF),
    val adjustment: Color = Color(0xFFB18CFF),
    val warning: Color = Color(0xFFFFB454),
)

private val LightMoneyColors = MoneyColors(
    income = Color(0xFF1E8E50),
    expense = Color(0xFFD03A3A),
    transfer = Color(0xFF3563C9),
    adjustment = Color(0xFF7B4FC9),
    warning = Color(0xFFB86E00),
)

val LocalMoneyColors = staticCompositionLocalOf { MoneyColors() }

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 34.sp),
    )
}

/** Color scheme from the user's choice: background family, accent color and optional text color. */
private fun customScheme(light: Boolean, bg: BackgroundPreset, accentArgb: Long, textArgb: Long): ColorScheme {
    val raw = Color(accentArgb.toInt())
    // Pastel accents are too pale on light backgrounds.
    val accent = if (light) lerp(raw, Color.Black, 0.35f) else raw
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF0B1A3A) else Color.White
    // Selected chips/segments sit on cards: mix with the card color and keep enough accent, so the
    // selection stays visible on very dark backgrounds (black) instead of turning into a dark blob.
    val container = if (light) lerp(raw, Color.White, 0.72f) else lerp(raw, bg.surfaceLow, 0.55f)
    val onContainer = if (light) lerp(raw, Color.Black, 0.65f) else lerp(raw, Color.White, 0.7f)
    // A chosen text color is only used if it is readable on this background.
    val chosen = textArgb.takeIf { it != 0L }?.let { Color(it.toInt()) }?.takeIf { contrast(it, bg.background) >= 4.5f }
    val onSurface = chosen ?: bg.onSurface
    val onSurfaceVariant = chosen?.let { lerp(it, bg.background, 0.32f) } ?: bg.onSurfaceVariant
    val base = if (light) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        tertiary = if (light) Color(0xFF1E8E50) else Color(0xFF4CD08A),
        background = bg.background,
        onBackground = onSurface,
        surface = bg.background,
        onSurface = onSurface,
        surfaceVariant = bg.surfaceHigh,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = bg.background,
        surfaceContainerLow = bg.surfaceLow,
        surfaceContainer = bg.surfaceLow,
        surfaceContainerHigh = bg.surfaceHigh,
        surfaceContainerHighest = bg.surfaceHighest,
        outline = bg.outline,
        outlineVariant = bg.outlineVariant,
        error = if (light) Color(0xFFD03A3A) else Color(0xFFFF6B6B),
    )
}

/** Material You needs Android 12. */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun EzTheme(settings: Settings = Settings(), content: @Composable () -> Unit) {
    val light = when (settings.themeMode) {
        1 -> true
        2 -> false
        else -> !isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = if (settings.dynamicColor && dynamicColorAvailable) {
        if (light) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    } else {
        val bg = if (light) {
            LightBackgrounds.getOrElse(settings.lightBackground) { LightBackgrounds[0] }
        } else {
            DarkBackgrounds.getOrElse(settings.darkBackground) { DarkBackgrounds[0] }
        }
        customScheme(light, bg, settings.themeAccent, settings.themeText)
    }

    // Status and navigation bar icons follow the background.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }

    MaterialTheme(colorScheme = scheme, typography = AppTypography) {
        CompositionLocalProvider(LocalMoneyColors provides if (light) LightMoneyColors else MoneyColors()) {
            content()
        }
    }
}

object Ez {
    val money: MoneyColors
        @Composable get() = LocalMoneyColors.current
}
