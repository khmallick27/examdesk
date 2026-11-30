package com.moneyflow.pulse.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class Palette(val name: String, val primary: Color, val secondary: Color, val tertiary: Color) {
    val gradient get() = Brush.linearGradient(listOf(primary, secondary, tertiary))
    val soft get() = Brush.linearGradient(listOf(primary.copy(alpha = .16f), tertiary.copy(alpha = .16f)))
}

val Palettes = listOf(
    Palette("Violet Pulse", Color(0xFF7C3AED), Color(0xFFDB2777), Color(0xFFF97316)),
    Palette("Ocean", Color(0xFF0EA5E9), Color(0xFF6366F1), Color(0xFF14B8A6)),
    Palette("Sunset", Color(0xFFF97316), Color(0xFFEC4899), Color(0xFF8B5CF6)),
    Palette("Emerald", Color(0xFF059669), Color(0xFF14B8A6), Color(0xFF84CC16)),
    Palette("Berry", Color(0xFFBE185D), Color(0xFF9333EA), Color(0xFFF59E0B)),
)

object Fin {
    val income = Color(0xFF10B981)
    val expense = Color(0xFFF43F5E)
    val transfer = Color(0xFF3B82F6)
    val refund = Color(0xFFF59E0B)
    val warn = Color(0xFFF59E0B)
    val danger = Color(0xFFEF4444)
    /** 16 vivid category colours */
    val cat = listOf(
        0xFF8B5CF6, 0xFFEC4899, 0xFFF97316, 0xFF10B981, 0xFF06B6D4, 0xFFF59E0B, 0xFF3B82F6, 0xFFEF4444,
        0xFF14B8A6, 0xFFB45309, 0xFF84CC16, 0xFFE11D48, 0xFF0EA5E9, 0xFFD946EF, 0xFF22C55E, 0xFF64748B,
    ).map { Color(it) }
    fun catColor(i: Int) = cat[((i % cat.size) + cat.size) % cat.size]
    fun typeColor(type: String) = when (type) { "INCOME" -> income; "TRANSFER" -> transfer; "REFUND" -> refund; else -> expense }
}

val LocalPalette = staticCompositionLocalOf { Palettes[0] }

private val base = Typography()
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 22.sp),
)

@Composable
fun MoneyFlowTheme(theme: String = "system", palette: Int = 0, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val p = Palettes.getOrElse(palette) { Palettes[0] }
    val scheme = if (dark) darkColorScheme(
        primary = p.primary, secondary = p.secondary, tertiary = p.tertiary,
        background = Color(0xFF0F0B1E), surface = Color(0xFF17122B), surfaceVariant = Color(0xFF241C3F),
        surfaceContainer = Color(0xFF1D1735), surfaceContainerHigh = Color(0xFF261F42), surfaceContainerLow = Color(0xFF17122B),
        onBackground = Color(0xFFF1EEFF), onSurface = Color(0xFFF1EEFF), onSurfaceVariant = Color(0xFFB9B0D9), outline = Color(0xFF4B4170),
        outlineVariant = Color(0xFF332A55),
    ) else lightColorScheme(
        primary = p.primary, secondary = p.secondary, tertiary = p.tertiary,
        background = Color(0xFFF7F5FF), surface = Color.White, surfaceVariant = Color(0xFFF0ECFF),
        surfaceContainer = Color(0xFFF3F0FF), surfaceContainerHigh = Color(0xFFEDE9FE), surfaceContainerLow = Color.White,
        onBackground = Color(0xFF1B1530), onSurface = Color(0xFF1B1530), onSurfaceVariant = Color(0xFF5F587A), outline = Color(0xFFCFC8EA),
        outlineVariant = Color(0xFFE6E1F8),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
    }
}
