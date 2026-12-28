package com.wolfplayz.obsremote.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Palette matching OBS Studio's dark (Yami) theme. */
object ObsColors {
    val Background = Color(0xFF1E1E1E)
    val Panel = Color(0xFF252525)
    val PanelAlt = Color(0xFF2B2B2B)
    val PanelHeader = Color(0xFF212121)
    val Border = Color(0xFF3C3C3C)
    val TextPrimary = Color(0xFFE2E2E2)
    val TextSecondary = Color(0xFF9A9A9A)
    val AccentBlue = Color(0xFF2D5FB8)
    val AccentBlueBright = Color(0xFF3D7BE0)
    val Button = Color(0xFF3E3E3E)
    val ButtonPressed = Color(0xFF4A4A4A)
    val ButtonDisabled = Color(0xFF2E2E2E)
    val RecordRed = Color(0xFFD2443E)
    val RecordRedDark = Color(0xFF7A2C29)
    val LiveRed = Color(0xFFC93B3B)
    val Green = Color(0xFF3DA34D)
    val Amber = Color(0xFFE0A32E)
    val Teal = Color(0xFF2A9D8F)
    val MeterGreen = Color(0xFF37B34A)
    val MeterYellow = Color(0xFFE6C02A)
    val MeterRed = Color(0xFFE04A3C)
    val Danger = Color(0xFFE5484D)
    val TrackDark = Color(0xFF161616)
}

private val ObsColorScheme = darkColorScheme(
    primary = ObsColors.AccentBlueBright,
    onPrimary = Color.White,
    secondary = ObsColors.Teal,
    background = ObsColors.Background,
    onBackground = ObsColors.TextPrimary,
    surface = ObsColors.Panel,
    onSurface = ObsColors.TextPrimary,
    surfaceVariant = ObsColors.PanelAlt,
    onSurfaceVariant = ObsColors.TextSecondary,
    outline = ObsColors.Border,
    error = ObsColors.Danger,
)

private val ObsTypography = Typography(
    bodyLarge = TextStyle(fontSize = 14.sp, color = ObsColors.TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.sp, color = ObsColors.TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, color = ObsColors.TextSecondary),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ObsColors.TextPrimary),
    labelMedium = TextStyle(fontSize = 12.sp, color = ObsColors.TextPrimary),
    labelSmall = TextStyle(fontSize = 11.sp, color = ObsColors.TextSecondary),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ObsColors.TextPrimary),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ObsColors.TextPrimary),
)

@Composable
fun ObsRemoteTheme(content: @Composable () -> Unit) {
    // Always dark: the app mirrors OBS Studio's dark UI.
    @Suppress("UNUSED_EXPRESSION")
    isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = ObsColorScheme,
        typography = ObsTypography,
        content = content,
    )
}
