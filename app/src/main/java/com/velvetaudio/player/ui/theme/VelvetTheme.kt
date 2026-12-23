package com.velvetaudio.player.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.data.local.prefs.AppThemeMode

val LocalArtworkPalette = compositionLocalOf { ArtworkPalette() }

private fun buildVelvetTypography(fontFamily: FontFamily): Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 31.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.7).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun VelvetTheme(
    artworkPalette: ArtworkPalette,
    themeMode: AppThemeMode = AppThemeMode.DARK,
    fontStyle: String = "Default",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = remember(artworkPalette.primaryAccent, artworkPalette.secondaryGlow, useDark) {
        if (useDark) {
            darkColorScheme(
                primary = artworkPalette.primaryAccent,
                onPrimary = Color.Black,
                secondary = artworkPalette.secondaryGlow,
                onSecondary = Color.White,
                background = Color(0xFF040407),
                onBackground = Color(0xFFF7F5F9),
                surface = Color(0xFF100E15),
                onSurface = Color(0xFFF7F5F9),
                surfaceVariant = Color(0xFF1B1823),
                onSurfaceVariant = Color(0xFFA9A4B8),
                outline = Color.White.copy(alpha = 0.16f)
            )
        } else {
            lightColorScheme(
                primary = artworkPalette.primaryAccent,
                onPrimary = Color.Black,
                secondary = artworkPalette.secondaryGlow,
                onSecondary = Color.White,
                background = Color(0xFF141418),
                onBackground = Color(0xFFF7F5F9),
                surface = Color(0xFF1E1D24),
                onSurface = Color(0xFFF7F5F9),
                surfaceVariant = Color(0xFF282632),
                onSurfaceVariant = Color(0xFFCBC6DA),
                outline = Color.White.copy(alpha = 0.20f)
            )
        }
    }

    val fontFamily = remember(fontStyle) {
        when (fontStyle) {
            "Editorial" -> FontFamily.Serif
            "Monospace" -> FontFamily.Monospace
            "Rounded" -> FontFamily.Cursive
            else -> FontFamily.SansSerif
        }
    }
    val typography = remember(fontFamily) { buildVelvetTypography(fontFamily) }

    CompositionLocalProvider(LocalArtworkPalette provides artworkPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
