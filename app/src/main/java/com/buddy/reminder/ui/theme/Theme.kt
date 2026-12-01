package com.buddy.reminder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * White mail-style palette from the Figma frames (white surface, blue accent).
 */
@Immutable
data class JarvisPalette(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardBorder: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val section: Color,
    val tile: Color,
    val tileBorder: Color,
    val pillBg: Color,
    val pillBorder: Color,
    val pillText: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val divider: Color,
    val navBg: Color,
    val searchBg: Color,
    val success: Color
)

val LightPalette = JarvisPalette(
    isDark = false,
    background = Color(0xFFFFFFFF),
    card = Color(0xFFF6F7F9),
    cardBorder = Color(0xFFE1E4EA),
    primary = Color(0xFF0060A9),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFF0EA5E9),
    section = Color(0xFF0060A9),
    tile = Color(0xFFE3EEFB),
    tileBorder = Color(0xFFC5DAF3),
    pillBg = Color(0xFFEAF3FF),
    pillBorder = Color(0xFF9DBFEA),
    pillText = Color(0xFF0B5EA8),
    textPrimary = Color(0xFF12141A),
    textMuted = Color(0xFF596070),
    divider = Color(0xFFE6E8EE),
    navBg = Color(0xFFF7F7F9),
    searchBg = Color(0xFFF3F4F6),
    success = Color(0xFF1E8E5A)
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

/** Shorthand: `Jarvis.colors.primary` inside any composable. */
object Jarvis {
    val colors: JarvisPalette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

/** Always the white, mail-style theme (no dark mode). */
@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    val p = LightPalette
    val scheme = lightColorScheme(
        primary = p.primary, onPrimary = p.onPrimary,
        background = p.background, onBackground = p.textPrimary,
        surface = p.background, onSurface = p.textPrimary,
        surfaceVariant = p.card, onSurfaceVariant = p.textMuted,
        outline = p.cardBorder
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
