package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class JarvisPalette(
    val background: Color,
    val foreground: Color,
    val secondary: Color,
    val divider: Color,
    val isDark: Boolean
)

private val PureBlack = Color(0xFF000000)
private val PureWhite = Color(0xFFFFFFFF)
private val MidGray = Color(0xFF808080)
private val DarkDivider = Color(0xFF262626)
private val LightDivider = Color(0xFFD9D9D9)

private val DarkPalette = JarvisPalette(
    background = PureBlack,
    foreground = PureWhite,
    secondary = MidGray,
    divider = DarkDivider,
    isDark = true
)

private val LightPalette = JarvisPalette(
    background = PureWhite,
    foreground = PureBlack,
    secondary = MidGray,
    divider = LightDivider,
    isDark = false
)

val LocalJarvisPalette = staticCompositionLocalOf { DarkPalette }

private val DarkScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    secondary = MidGray,
    onSecondary = PureBlack,
    background = PureBlack,
    onBackground = PureWhite,
    surface = PureBlack,
    onSurface = PureWhite,
    surfaceVariant = PureBlack,
    onSurfaceVariant = MidGray,
    outline = DarkDivider,
    outlineVariant = DarkDivider
)

private val LightScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = PureWhite,
    secondary = MidGray,
    onSecondary = PureWhite,
    background = PureWhite,
    onBackground = PureBlack,
    surface = PureWhite,
    onSurface = PureBlack,
    surfaceVariant = PureWhite,
    onSurfaceVariant = MidGray,
    outline = LightDivider,
    outlineVariant = LightDivider
)

val JarvisTypography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        letterSpacing = 2.4.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        letterSpacing = 2.0.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun JarvisTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) DarkScheme else LightScheme
    CompositionLocalProvider(LocalJarvisPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = JarvisTypography,
            content = content
        )
    }
}

object JarvisThemeAccess {
    val palette: JarvisPalette
        @Composable get() = LocalJarvisPalette.current
}
