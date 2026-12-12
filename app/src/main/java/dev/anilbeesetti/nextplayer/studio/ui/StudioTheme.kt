package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StudioColors {
    val Bg = Color(0xFF060912)
    val BgElevated = Color(0xFF0C1222)
    val Card = Color(0xFF111A2E)
    val CardHigh = Color(0xFF17223A)
    val Stroke = Color(0x1FFFFFFF)
    val StrokeStrong = Color(0x33FFFFFF)
    val Violet = Color(0xFF7C5CFF)
    val Indigo = Color(0xFF5B6CFF)
    val Cyan = Color(0xFF22D3EE)
    val Pink = Color(0xFFF472B6)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Rose = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFF1F5FF)
    val TextSecondary = Color(0xFFA3AECB)
    val TextMuted = Color(0xFF66728F)

    val Brand = Brush.linearGradient(listOf(Violet, Indigo, Cyan))
    val BrandHorizontal = Brush.horizontalGradient(listOf(Violet, Cyan))
    val Danger = Brush.horizontalGradient(listOf(Color(0xFFE11D48), Color(0xFFF97316)))
    val Success = Brush.horizontalGradient(listOf(Color(0xFF10B981), Cyan))
}

private val StudioScheme = darkColorScheme(
    primary = StudioColors.Violet,
    onPrimary = Color.White,
    secondary = StudioColors.Cyan,
    onSecondary = Color(0xFF00141A),
    tertiary = StudioColors.Pink,
    background = StudioColors.Bg,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.Card,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.CardHigh,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.StrokeStrong,
    error = StudioColors.Rose,
)

private val base = Typography()

private val StudioTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioScheme,
        typography = StudioTypography,
        content = content,
    )
}
