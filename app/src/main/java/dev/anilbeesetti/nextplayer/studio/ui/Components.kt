package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.R

val CardShape = RoundedCornerShape(24.dp)
val PillShape = RoundedCornerShape(50)

/** Slowly drifting aurora glow. Animation is read only in the draw phase → zero recomposition. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "aurora")
    val drift by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(StudioColors.Bg)
            .drawBehind {
                val w = size.width
                val h = size.height
                val p = drift
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(StudioColors.Violet.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(w * (0.15f + 0.25f * p), h * 0.08f),
                        radius = w * 0.85f,
                    ),
                    radius = w * 0.85f,
                    center = Offset(w * (0.15f + 0.25f * p), h * 0.08f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(StudioColors.Cyan.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(w * (0.95f - 0.3f * p), h * (0.45f + 0.1f * p)),
                        radius = w * 0.8f,
                    ),
                    radius = w * 0.8f,
                    center = Offset(w * (0.95f - 0.3f * p), h * (0.45f + 0.1f * p)),
                )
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
            .background(
                Brush.verticalGradient(
                    listOf(StudioColors.CardHigh.copy(alpha = 0.92f), StudioColors.Card.copy(alpha = 0.88f)),
                ),
            )
            .border(
                BorderStroke(
                    1.dp,
                    if (highlight) {
                        Brush.linearGradient(
                            listOf(StudioColors.Violet.copy(alpha = 0.7f), StudioColors.Cyan.copy(alpha = 0.5f)),
                        )
                    } else {
                        Brush.linearGradient(listOf(StudioColors.StrokeStrong, StudioColors.Stroke))
                    },
                ),
                CardShape,
            )
            .padding(contentPadding),
        content = content,
    )
}

/** Press-to-squish modifier with spring physics, used on every tappable surface. */
@Composable
fun Modifier.bouncyClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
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
    height: Dp = 52.dp,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(if (enabled) 1f else 0.45f, label = "btnAlpha")
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { this.alpha = alpha }
            .bouncyClick(enabled = enabled && !loading, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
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
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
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
            .height(48.dp)
            .bouncyClick(enabled = !loading, onClick = onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(16.dp))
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
    background: Color = Color.White.copy(alpha = 0.06f),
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
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.32f), PillShape)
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

@Composable
fun PulseDot(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val pulse by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)),
        label = "p",
    )
    Canvas(modifier = modifier.size(10.dp)) {
        val r = size.minDimension / 2
        if (active) {
            drawCircle(color.copy(alpha = (1f - pulse) * 0.5f), radius = r * (1f + pulse * 1.2f))
        }
        drawCircle(color, radius = r * 0.7f)
    }
}

/** Gradient ring with animated sweep. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    stroke: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "ring",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(size.width - s, size.height - s)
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
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(StudioColors.Violet, StudioColors.Cyan, StudioColors.Pink, StudioColors.Violet),
                ),
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(s, cap = StrokeCap.Round),
            )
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
        animationSpec = tween(700, easing = FastOutSlowInEasing),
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
                .height(8.dp)
                .clip(PillShape)
                .background(Color.White.copy(alpha = 0.06f))
                .drawBehind {
                    if (animated > 0f) {
                        drawRoundRect(
                            brush = brush,
                            size = size.copy(width = size.width * animated),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                        )
                    }
                },
        )
    }
}

@Composable
fun RowScope.StatTile(icon: ImageVector, value: String, label: String, accent: Color) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(accent.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .padding(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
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

@Composable
fun ChunkCell(status: String, pct: Float, modifier: Modifier = Modifier) {
    val target = when (status) {
        "done" -> StudioColors.Emerald
        "encoding" -> StudioColors.Violet
        "pending" -> StudioColors.Amber
        else -> Color.White.copy(alpha = 0.08f)
    }
    val color by animateColorAsState(target, animationSpec = tween(500), label = "chunk")
    val fill by animateFloatAsState(
        targetValue = when (status) {
            "done" -> 1f
            "encoding" -> (pct / 100f).coerceIn(0.08f, 1f)
            else -> 0f
        },
        animationSpec = tween(600, easing = FastOutSlowInEasing),
        label = "chunkFill",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .drawBehind {
                drawRect(
                    color = color.copy(alpha = if (status == "idle") 1f else 0.9f),
                    topLeft = Offset(0f, size.height * (1f - if (status == "idle") 1f else fill)),
                )
            },
    )
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .clip(PillShape)
                .background(StudioColors.Brand),
        )
        Spacer(Modifier.width(10.dp))
        Text(title, color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun StudioLogo(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f)),
    ) {
        androidx.compose.foundation.Image(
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
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent),
                        start = Offset(size.width * x, 0f),
                        end = Offset(size.width * x + size.width * 0.6f, size.height),
                    ),
                )
            },
    )
}

@Composable
fun CircleIconBadge(icon: ImageVector, brush: Brush, modifier: Modifier = Modifier, size: Dp = 40.dp) {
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
