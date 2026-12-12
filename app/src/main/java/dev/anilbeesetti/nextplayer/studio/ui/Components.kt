package dev.anilbeesetti.nextplayer.studio.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.R
import dev.anilbeesetti.nextplayer.studio.ChunkState
import kotlin.math.roundToInt

val CardShape = RoundedCornerShape(22.dp)
val PillShape = RoundedCornerShape(50)

private val CardBorderBrush = Brush.linearGradient(
    listOf(StudioColors.StrokeStrong, StudioColors.Stroke),
)
private val CardHighlightBorderBrush = Brush.linearGradient(
    listOf(StudioColors.Accent.copy(alpha = 0.65f), StudioColors.AccentLight.copy(alpha = 0.35f)),
)
private val RingSweepBrush = Brush.sweepGradient(
    listOf(StudioColors.AccentDark, StudioColors.Accent, StudioColors.AccentLight, StudioColors.AccentDark),
)

/**
 * Minimalist OLED-friendly dark obsidian canvas with a whisper-subtle ambient top blue sheen.
 * Cached on the GPU via [drawWithCache] so idle GPU/CPU usage is 0%.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(StudioColors.Bg)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val topCenter = Offset(w * 0.5f, h * 0.02f)
                val topRadius = (w * 0.95f).coerceAtLeast(1f)
                val topBrush = Brush.radialGradient(
                    colors = listOf(StudioColors.Accent.copy(alpha = 0.08f), Color.Transparent),
                    center = topCenter,
                    radius = topRadius,
                )
                onDrawBehind {
                    drawCircle(brush = topBrush, radius = topRadius, center = topCenter)
                }
            },
        content = content,
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(CardShape)
            .background(StudioColors.SubtleSurface)
            .border(
                BorderStroke(1.dp, if (highlight) CardHighlightBorderBrush else CardBorderBrush),
                CardShape,
            )
            .padding(contentPadding),
        content = content,
    )
}

/** Press-to-squish modifier with spring physics, used on tappable surfaces. */
@Composable
fun Modifier.bouncyClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

@Composable
fun GradientButton(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    brush: Brush = StudioColors.BrandHorizontal,
    loading: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(if (enabled) 1f else 0.42f, label = "btnAlpha")
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { this.alpha = alpha }
            .bouncyClick(enabled = enabled && !loading, onClick = onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(brush)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun GhostButton(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = StudioColors.TextPrimary,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .bouncyClick(enabled = !loading, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = tint, strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun IconChipButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = StudioColors.TextSecondary,
    background: Color = Color.White.copy(alpha = 0.05f),
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .bouncyClick(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier
            .clip(PillShape)
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.28f), PillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/**
 * Only allocates an infinite animation when [active] is true; when [active] is false, draws a
 * static indicator with 0 frame wakeups so idle battery drain is zero.
 */
@Composable
fun PulseDot(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    if (!active) {
        Canvas(modifier = modifier.size(10.dp)) {
            val r = size.minDimension / 2f
            drawCircle(color.copy(alpha = 0.22f), radius = r)
            drawCircle(color, radius = r * 0.68f)
        }
        return
    }
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing)),
        label = "p",
    )
    Canvas(modifier = modifier.size(10.dp)) {
        val r = size.minDimension / 2f
        drawCircle(color.copy(alpha = (1f - pulse) * 0.45f), radius = r * (1f + pulse * 1.15f))
        drawCircle(color, radius = r * 0.7f)
    }
}

/** Clean monochromatic accent progress ring with animated sweep. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    stroke: Dp = 11.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "ring",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(size.width - s, size.height - s)
            val tl = Offset(s / 2, s / 2)
            drawArc(
                color = Color.White.copy(alpha = 0.07f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(s),
            )
            if (animated > 0f) {
                drawArc(
                    brush = RingSweepBrush,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = tl,
                    size = arcSize,
                    style = Stroke(s, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

@Composable
fun AnimatedBar(
    label: String,
    percent: Float,
    trailing: String,
    brush: Brush,
    modifier: Modifier = Modifier,
) {
    val animated by animateFloatAsState(
        targetValue = (percent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "bar",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = StudioColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            Text(trailing, color = StudioColors.TextMuted, style = MonoStyle)
            Spacer(Modifier.width(10.dp))
            Text(
                "${"%.1f".format(percent)}%",
                color = StudioColors.TextPrimary,
                style = MonoStyle.copy(fontWeight = FontWeight.Bold),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(PillShape)
                .background(Color.White.copy(alpha = 0.07f))
                .drawBehind {
                    if (animated > 0f) {
                        drawRoundRect(
                            brush = brush,
                            size = size.copy(width = size.width * animated),
                            cornerRadius = CornerRadius(size.height / 2),
                        )
                    }
                },
        )
    }
}

/** Uniform minimalist dark stat tile (no carnival multi-color backgrounds). */
@Composable
fun RowScope.StatTile(icon: ImageVector, value: String, label: String, accent: Color = StudioColors.AccentLight) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(StudioColors.Card)
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            value,
            color = StudioColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/**
 * Single-Canvas 40-Chunk Matrix using the disciplined 4-color dark palette:
 * - Done: Emerald
 * - Encoding: Electric Blue
 * - Pending: Subtle White/Slate
 * - Idle: Obsidian Dark
 */
@Composable
fun ChunkMatrixCanvas(
    chunks: List<ChunkState>,
    totalChunks: Int,
    modifier: Modifier = Modifier,
) {
    val total = (if (chunks.isEmpty()) totalChunks else chunks.size).coerceAtLeast(1)
    val columns = 8
    val rows = (total + columns - 1) / columns
    val cellHeight = 36.dp
    val gap = 5.dp
    val totalHeight = (cellHeight * rows) + (gap * (rows - 1).coerceAtLeast(0))

    val density = LocalDensity.current
    val textSizePx = with(density) { 9.sp.toPx() }
    val activeTextPaint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = StudioColors.TextPrimary.toArgb()
            textSize = textSizePx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val idleTextPaint = remember(textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = StudioColors.TextSecondary.copy(alpha = 0.72f).toArgb()
            textSize = textSizePx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val clipCellPath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        val gapPx = gap.toPx()
        val cellW = (size.width - gapPx * (columns - 1)) / columns
        val cellH = cellHeight.toPx()
        val radiusPx = 7.dp.toPx()
        val corner = CornerRadius(radiusPx, radiusPx)
        val strokePx = 1.dp.toPx()
        val textOffsetY = -(activeTextPaint.descent() + activeTextPaint.ascent()) / 2f

        for (idx in 0 until total) {
            val r = idx / columns
            val c = idx % columns
            val left = c * (cellW + gapPx)
            val top = r * (cellH + gapPx)
            val chunk = chunks.getOrNull(idx)
            val status = chunk?.status ?: "idle"
            val pctInt = when (status) {
                "done" -> 100
                "encoding" -> (chunk?.pct ?: 0f).roundToInt().coerceIn(0, 100)
                "pending" -> (chunk?.pct ?: 0f).roundToInt().coerceIn(0, 99)
                else -> 0
            }
            val fillFraction = when (status) {
                "done" -> 1f
                "encoding" -> ((chunk?.pct ?: 0f) / 100f).coerceIn(0.06f, 1f)
                "pending" -> 0.14f
                else -> 0f
            }
            val (fillColor, borderColor) = when (status) {
                "done" -> StudioColors.Emerald.copy(alpha = 0.36f) to StudioColors.Emerald.copy(alpha = 0.68f)
                "encoding" -> StudioColors.Accent.copy(alpha = 0.50f) to StudioColors.AccentLight.copy(alpha = 0.72f)
                "pending" -> StudioColors.TextSecondary.copy(alpha = 0.22f) to StudioColors.TextSecondary.copy(alpha = 0.45f)
                else -> Color.Transparent to Color.White.copy(alpha = 0.09f)
            }

            drawRoundRect(
                color = StudioColors.BgElevated,
                topLeft = Offset(left, top),
                size = Size(cellW, cellH),
                cornerRadius = corner,
            )

            if (fillFraction > 0f) {
                clipCellPath.reset()
                clipCellPath.addRoundRect(
                    RoundRect(
                        rect = Rect(left, top, left + cellW, top + cellH),
                        cornerRadius = corner,
                    ),
                )
                clipPath(clipCellPath) {
                    val fillH = cellH * fillFraction
                    drawRect(
                        color = fillColor,
                        topLeft = Offset(left, top + cellH - fillH),
                        size = Size(cellW, fillH),
                    )
                }
            }

            drawRoundRect(
                color = borderColor,
                topLeft = Offset(left, top),
                size = Size(cellW, cellH),
                cornerRadius = corner,
                style = Stroke(width = strokePx),
            )

            val paint = if (status == "done" || status == "encoding") activeTextPaint else idleTextPaint
            drawContext.canvas.nativeCanvas.drawText(
                "$pctInt%",
                left + cellW / 2f,
                top + cellH / 2f + textOffsetY,
                paint,
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 3.5.dp, height = 16.dp)
                .clip(PillShape)
                .background(StudioColors.Accent),
        )
        Spacer(Modifier.width(10.dp))
        Text(title, color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun StudioLogo(modifier: Modifier = Modifier, size: Dp = 44.dp, circular: Boolean = false) {
    Box(
        modifier = modifier
            .size(size)
            .clip(if (circular) CircleShape else RoundedCornerShape(size * 0.3f)),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_studio_logo),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun ShimmerBlock(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "x",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent),
                        start = Offset(size.width * x, 0f),
                        end = Offset(size.width * x + size.width * 0.6f, size.height),
                    ),
                )
            },
    )
}

@Composable
fun CircleIconBadge(
    icon: ImageVector,
    brush: Brush = StudioColors.Brand,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(brush),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}
