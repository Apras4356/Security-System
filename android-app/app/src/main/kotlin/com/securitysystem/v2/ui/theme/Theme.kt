package com.securitysystem.v2.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.securitysystem.v2.data.model.ThemeMode

@Immutable
data class NordicColors(
    val bg: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val ink: Color,
    val muted: Color,
    val dim: Color,
    val green: Color,
    val greenBg: Color,
    val greenBorder: Color,
    val greenInk: Color,
    val amber: Color,
    val amberBg: Color,
    val amberBorder: Color,
    val amberInk: Color,
    val red: Color,
    val redBg: Color,
    val redBorder: Color,
    val redInk: Color,
    val inkBtnBg: Color,
    val inkBtnFg: Color
)

private val NordicLight = NordicColors(
    bg = Color(0xFFF7F6F2),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF0EEE8),
    border = Color(0xFFE4E0D8),
    borderStrong = Color(0xFFD4CFC5),
    ink = Color(0xFF161614),
    muted = Color(0xFF5F5D57),
    dim = Color(0xFF87847C),
    green = Color(0xFF15803D),
    greenBg = Color(0xFFF0FDF4),
    greenBorder = Color(0xFFBBF7D0),
    greenInk = Color(0xFF166534),
    amber = Color(0xFFB45309),
    amberBg = Color(0xFFFFFBEB),
    amberBorder = Color(0xFFFDE68A),
    amberInk = Color(0xFF92400E),
    red = Color(0xFFB91C1C),
    redBg = Color(0xFFFEF2F2),
    redBorder = Color(0xFFFECACA),
    redInk = Color(0xFF991B1B),
    inkBtnBg = Color(0xFF161614),
    inkBtnFg = Color(0xFFFFFFFF)
)

private val NordicDark = NordicColors(
    bg = Color(0xFF111110),
    surface = Color(0xFF181816),
    surfaceSubtle = Color(0xFF22221F),
    border = Color(0xFF2A2A26),
    borderStrong = Color(0xFF3A3A35),
    ink = Color(0xFFF2F0EA),
    muted = Color(0xFFA19E95),
    dim = Color(0xFF75726A),
    green = Color(0xFF22C55E),
    greenBg = Color(0x1C22C55E),
    greenBorder = Color(0x4722C55E),
    greenInk = Color(0xFF86EFAC),
    amber = Color(0xFFF59E0B),
    amberBg = Color(0x1CF59E0B),
    amberBorder = Color(0x47F59E0B),
    amberInk = Color(0xFFFCD34D),
    red = Color(0xFFEF4444),
    redBg = Color(0x1FEF4444),
    redBorder = Color(0x4DEF4444),
    redInk = Color(0xFFFCA5A5),
    inkBtnBg = Color(0xFFF2F0EA),
    inkBtnFg = Color(0xFF111110)
)

val LocalNordicColors = staticCompositionLocalOf { NordicLight }

@Composable
fun SecuritySystemTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = if (isDark) NordicDark else NordicLight

    val m3 = if (isDark) {
        darkColorScheme(
            primary = palette.inkBtnBg,
            onPrimary = palette.inkBtnFg,
            secondary = palette.green,
            error = palette.red,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.muted,
            outline = palette.border
        )
    } else {
        lightColorScheme(
            primary = palette.inkBtnBg,
            onPrimary = palette.inkBtnFg,
            secondary = palette.green,
            error = palette.red,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.muted,
            outline = palette.border
        )
    }

    CompositionLocalProvider(LocalNordicColors provides palette) {
        MaterialTheme(
            colorScheme = m3,
            content = content
        )
    }
}
