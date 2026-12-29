package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

object MbColors {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF1A1A1A)
    val SurfaceVariant = Color(0xFF262626)
    val PopupBg = Color(0xF20D0D0F)
    val SheetBg = Color(0xF50E0E10)
    val RowBg = Color(0x0AFFFFFF)
    val RowBorder = Color(0x14FFFFFF)
    val GlassBorder = Color(0x1FFFFFFF)
    val UrlFillTop = Color(0x26FFFFFF)
    val UrlFillBottom = Color(0x0FFFFFFF)
    val IconGlassTop = Color(0xFF1F1F1F)
    val IconGlassBottom = Color(0xFF0A0A0A)
    val Accent = Color(0xFF4D6BFE)
    val AccentPressed = Color(0xFF3D5BE0)
    val AccentSoft = Color(0x1F4D6BFE)
    val AccentBorder = Color(0x994D6BFE)
    val Danger = Color(0xFFFF6B6B)
    val DangerSoft = Color(0x33FF6B6B)
    val DangerBorder = Color(0x66FF6B6B)
    val BlockedGreen = Color(0xFF8FE3AE)
    val BlockedGreenSoft = Color(0x264ADE80)
    val BlockedGreenBorder = Color(0x594ADE80)
    val TextPrimary = Color(0xFFFFFFFF)
    val IconPrimary = Color(0xFFF5F5F5)
    val TextSecondary = Color(0xFF8A8A8A)
    val TextTertiary = Color(0xFF5C5C5C)
    val Divider = Color(0x1AFFFFFF)

    // Reader themes
    val ReaderObsidianBg = Color(0xFF0B0B0D)
    val ReaderObsidianText = Color(0xFFEAEAEF)
    val ReaderObsidianMeta = Color(0xFF8E8E98)
    val ReaderSepiaBg = Color(0xFFF4ECD8)
    val ReaderSepiaText = Color(0xFF2B241A)
    val ReaderSepiaMeta = Color(0xFF6D5F49)
    val ReaderPaperBg = Color(0xFFFAFAFA)
    val ReaderPaperText = Color(0xFF171717)
    val ReaderPaperMeta = Color(0xFF52525B)
}

val DmSansFontFamily = FontFamily(
    Font(R.font.dm_sans, FontWeight.Normal),
    Font(R.font.dm_sans, FontWeight.Medium),
    Font(R.font.dm_sans, FontWeight.SemiBold),
    Font(R.font.dm_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

private val MinimalDarkColorScheme = darkColorScheme(
    primary = MbColors.Accent,
    onPrimary = Color.White,
    primaryContainer = MbColors.AccentSoft,
    onPrimaryContainer = Color(0xFF9CB0FF),
    secondary = MbColors.BlockedGreen,
    onSecondary = Color.Black,
    background = MbColors.Black,
    onBackground = MbColors.TextPrimary,
    surface = MbColors.Surface,
    onSurface = MbColors.TextPrimary,
    surfaceVariant = MbColors.SurfaceVariant,
    onSurfaceVariant = MbColors.TextSecondary,
    error = MbColors.Danger,
    onError = Color.White,
    outline = MbColors.GlassBorder
)

val MinimalTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = DmSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.8.sp
    )
)

val MinimalShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun MinimalBrowserTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MinimalDarkColorScheme,
        typography = MinimalTypography,
        shapes = MinimalShapes,
        content = content
    )
}
