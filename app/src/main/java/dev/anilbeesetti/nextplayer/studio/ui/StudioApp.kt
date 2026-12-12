package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.ConnectionStatus
import dev.anilbeesetti.nextplayer.studio.StudioUiState
import dev.anilbeesetti.nextplayer.studio.VideoItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private enum class StudioTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Studio", Icons.Rounded.Dashboard),
    LIBRARY("Library", Icons.Rounded.VideoLibrary),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

class StudioActions(
    val onAddUrl: (String) -> Unit,
    val onStart: () -> Unit,
    val onStop: () -> Unit,
    val onWipe: () -> Unit,
    val onDeleteQueue: (Long) -> Unit,
    val onPlay: (VideoItem) -> Unit,
    val onCopy: (VideoItem) -> Unit,
    val onDownload: (VideoItem) -> Unit,
    val onDeleteVideo: (VideoItem) -> Unit,
    val onSaveServer: (String) -> Unit,
    val onPollChange: (Long) -> Unit,
    val onOpenPlayerSettings: () -> Unit,
    val onOpenLocalLibrary: () -> Unit,
)

@Composable
fun StudioApp(
    state: StudioUiState,
    messages: Flow<String>,
    versionName: String,
    actions: StudioActions,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showLaunchIntro by rememberSaveable { mutableStateOf(true) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(messages) {
        messages.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg)
        }
    }

    // Staggered entrance once the launch intro hands over.
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showLaunchIntro) {
        if (!showLaunchIntro) {
            delay(30)
            entered = true
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listPadding = PaddingValues(top = statusTop + 88.dp, bottom = navBottom + 112.dp)

    AuroraBackground {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (
                    fadeIn(tween(320, delayMillis = 60)) +
                        slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { dir * it / 6 }
                    ) togetherWith (
                    fadeOut(tween(160)) +
                        slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { -dir * it / 8 }
                    )
            },
            label = "tabs",
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            when (StudioTab.entries[index]) {
                StudioTab.DASHBOARD -> DashboardScreen(
                    state = state,
                    contentPadding = listPadding,
                    onAddUrl = actions.onAddUrl,
                    onStart = actions.onStart,
                    onStop = actions.onStop,
                    onWipe = actions.onWipe,
                    onDeleteQueue = actions.onDeleteQueue,
                )
                StudioTab.LIBRARY -> LibraryScreen(
                    state = state,
                    contentPadding = listPadding,
                    onPlay = actions.onPlay,
                    onCopy = actions.onCopy,
                    onDownload = actions.onDownload,
                    onDelete = actions.onDeleteVideo,
                )
                StudioTab.SETTINGS -> SettingsScreen(
                    state = state,
                    contentPadding = listPadding,
                    versionName = versionName,
                    onSaveServer = actions.onSaveServer,
                    onPollChange = actions.onPollChange,
                    onOpenPlayerSettings = actions.onOpenPlayerSettings,
                    onOpenLocalLibrary = actions.onOpenLocalLibrary,
                )
            }
        }

        AnimatedVisibility(
            visible = entered,
            enter = fadeIn(tween(500)) + slideInVertically(tween(550, easing = FastOutSlowInEasing)) { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopBar(
                title = StudioTab.entries[tab].label,
                connection = state.connection,
                server = state.serverUrl,
                modifier = Modifier.padding(top = statusTop),
            )
        }

        AnimatedVisibility(
            visible = entered,
            enter = fadeIn(tween(500, delayMillis = 120)) +
                slideInVertically(tween(600, delayMillis = 120, easing = FastOutSlowInEasing)) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            BottomNav(
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(bottom = navBottom + 16.dp),
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 96.dp, start = 16.dp, end = 16.dp),
        ) { data ->
            Snackbar(
                containerColor = StudioColors.CardHigh,
                contentColor = StudioColors.TextPrimary,
                shape = RoundedCornerShape(16.dp),
            ) { Text(data.visuals.message) }
        }

        if (showLaunchIntro) {
            LaunchIntroOverlay(onFinished = { showLaunchIntro = false })
        }
    }
}

@Composable
private fun LaunchIntroOverlay(onFinished: () -> Unit) {
    val logoScale = remember { Animatable(0.62f) }
    val ringSweep = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
            )
        }
        launch {
            ringSweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            )
        }
        delay(140)
        textAlpha.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        delay(300)
        launch {
            logoScale.animateTo(1.16f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
        }
        overlayAlpha.animateTo(0f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(StudioColors.Bg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 4.dp.toPx()
                    val pad = stroke / 2f
                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(StudioColors.Violet, StudioColors.Cyan, StudioColors.Pink, StudioColors.Violet),
                        ),
                        startAngle = -90f,
                        sweepAngle = ringSweep.value,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                StudioLogo(size = 96.dp)
            }
            Spacer(Modifier.height(22.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha.value
                    translationY = (1f - textAlpha.value) * 18f
                },
            ) {
                Text(
                    "ENCODER STUDIO",
                    color = StudioColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Distributed HEVC • Next Player Core",
                    color = StudioColors.Cyan,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun TopBar(title: String, connection: ConnectionStatus, server: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(StudioColors.Bg, StudioColors.Bg.copy(alpha = 0.85f), Color.Transparent),
                ),
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioLogo(size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("ENCODER STUDIO", color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            AnimatedContent(
                targetState = title,
                transitionSpec = {
                    (fadeIn(tween(250)) + slideInVertically { it / 2 }) togetherWith
                        (fadeOut(tween(150)) + slideOutVertically { -it / 2 })
                },
                label = "title",
            ) {
                Text(it, color = StudioColors.TextPrimary, style = MaterialTheme.typography.headlineSmall)
            }
        }
        ConnectionChip(connection, server)
    }
}

@Composable
private fun ConnectionChip(connection: ConnectionStatus, server: String) {
    val color by animateColorAsState(
        when (connection) {
            ConnectionStatus.ONLINE -> StudioColors.Emerald
            ConnectionStatus.OFFLINE -> StudioColors.Rose
            ConnectionStatus.CONNECTING -> StudioColors.Amber
        },
        animationSpec = tween(400),
        label = "conn",
    )
    Row(
        modifier = Modifier
            .widthIn(max = 160.dp)
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseDot(color, active = connection != ConnectionStatus.OFFLINE)
        Spacer(Modifier.width(6.dp))
        Icon(
            if (connection == ConnectionStatus.OFFLINE) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            when (connection) {
                ConnectionStatus.ONLINE -> server.substringAfter("://").substringBefore(":")
                ConnectionStatus.OFFLINE -> "Offline"
                ConnectionStatus.CONNECTING -> "Connecting"
            },
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BottomNav(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val itemWidth = 104.dp
    val indicatorOffset by animateDpAsState(
        targetValue = itemWidth * selected,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "indicator",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = 24f
                shape = RoundedCornerShape(50)
                clip = true
            }
            .background(StudioColors.BgElevated.copy(alpha = 0.96f))
            .border(1.dp, StudioColors.StrokeStrong, RoundedCornerShape(50))
            .padding(6.dp),
    ) {
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(itemWidth)
                .height(52.dp)
                .clip(RoundedCornerShape(50))
                .background(StudioColors.BrandHorizontal),
        )
        Row {
            StudioTab.entries.forEachIndexed { i, t ->
                val isSel = i == selected
                val tint by animateColorAsState(
                    if (isSel) Color.White else StudioColors.TextMuted,
                    tween(250),
                    label = "tint$i",
                )
                Row(
                    modifier = Modifier
                        .width(itemWidth)
                        .height(52.dp)
                        .bouncyClick { onSelect(i) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(22.dp))
                    AnimatedVisibility(visible = isSel, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut()) {
                        Text(
                            t.label,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 6.dp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SegmentedSelector(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Bg.copy(alpha = 0.7f))
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(14.dp))
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        val offset by animateDpAsState(
            segment * selectedIndex,
            spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
            label = "seg",
        )
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(offset.roundToPx(), 0) }
                .width(segment)
                .fillMaxHeight()
                .clip(RoundedCornerShape(11.dp))
                .background(StudioColors.BrandHorizontal),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .bouncyClick { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (i == selectedIndex) Color.White else StudioColors.TextSecondary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
