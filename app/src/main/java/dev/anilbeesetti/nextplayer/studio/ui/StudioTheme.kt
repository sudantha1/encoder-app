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

/**
 * Disciplined 4-color minimalist dark palette:
 * 1. Obsidian Dark surfaces (#0A0B0F / #161922)
 * 2. Crisp White & Cool Slate text/icons (#F3F5F8 / #9BA3B4)
 * 3. Signature Electric Blue accent (#3B82F6 / #60A5FA)
 * 4. Semantic status (Emerald #22C58B for Done/Online; muted Crimson #E05263 only for destructive actions)
 */
object StudioColors {
    // 1. Dark surfaces
    val Bg = Color(0xFF0A0B0F)
    val BgElevated = Color(0xFF111319)
    val Card = Color(0xFF161922)
    val CardHigh = Color(0xFF1C202B)
    val Stroke = Color(0x14FFFFFF)
    val StrokeStrong = Color(0x24FFFFFF)

    // 2. Neutral typography & icons
    val TextPrimary = Color(0xFFF3F5F8)
    val TextSecondary = Color(0xFF9BA3B4)
    val TextMuted = Color(0xFF666E80)

    // 3. Single primary accent (Electric Blue)
    val Accent = Color(0xFF3B82F6)
    val AccentLight = Color(0xFF60A5FA)
    val AccentDark = Color(0xFF2563EB)

    // 4. Semantic status
    val Emerald = Color(0xFF22C58B)
    val DangerColor = Color(0xFFE05263)

    // Clean tonal same-hue brushes (no multi-color rainbows)
    val Brand = Brush.linearGradient(listOf(AccentDark, Accent))
    val BrandHorizontal = Brush.horizontalGradient(listOf(AccentDark, Accent))
    val Danger = Brush.horizontalGradient(listOf(Color(0xFFC83E50), DangerColor))
    val Success = Brush.horizontalGradient(listOf(Color(0xFF1AA674), Emerald))
    val SubtleSurface = Brush.verticalGradient(listOf(CardHigh, Card))
}

private val StudioScheme = darkColorScheme(
    primary = StudioColors.Accent,
    onPrimary = Color.White,
    secondary = StudioColors.AccentLight,
    onSecondary = Color(0xFF081224),
    tertiary = StudioColors.Emerald,
    background = StudioColors.Bg,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.Card,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.CardHigh,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.StrokeStrong,
    error = StudioColors.DangerColor,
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
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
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
