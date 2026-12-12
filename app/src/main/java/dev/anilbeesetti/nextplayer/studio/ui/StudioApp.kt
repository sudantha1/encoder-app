package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.anilbeesetti.nextplayer.studio.ConnectionStatus
import dev.anilbeesetti.nextplayer.studio.StudioUiState
import dev.anilbeesetti.nextplayer.studio.VideoItem
import dev.anilbeesetti.nextplayer.studio.download.DownloadSettings
import dev.anilbeesetti.nextplayer.studio.download.DownloadStatus
import dev.anilbeesetti.nextplayer.studio.download.DownloadTask
import dev.anilbeesetti.nextplayer.studio.recent.RecentVideoItem
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

enum class StudioTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Studio", Icons.Rounded.Dashboard),
    LIBRARY("Library", Icons.Rounded.VideoLibrary),
    DOWNLOADS("Downloads", Icons.Rounded.Download),
    RECENT("Recent", Icons.Rounded.History),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

class StudioActions(
    val onAddUrl: (String) -> Unit,
    val onStart: () -> Unit,
    val onStop: () -> Unit,
    val onWipe: () -> Unit,
    val onDeleteQueue: (Long) -> Unit,
    val onPlayRemoteOrDownloaded: (VideoItem, DownloadTask?) -> Unit,
    val onCopy: (VideoItem) -> Unit,
    val onEnqueueDownload: (VideoItem) -> Unit,
    val onAddDirectDownload: (String) -> Unit,
    val onPauseDownload: (String) -> Unit,
    val onResumeDownload: (String) -> Unit,
    val onPauseAllDownloads: () -> Unit,
    val onResumeAllDownloads: () -> Unit,
    val onRemoveDownload: (taskId: String, deleteFile: Boolean) -> Unit,
    val onPlayDownloadedTask: (DownloadTask) -> Unit,
    val onPlayRecentItem: (RecentVideoItem) -> Unit,
    val onRemoveRecentItem: (String) -> Unit,
    val onClearRecentHistory: () -> Unit,
    val onUpdateDownloadSettings: ((DownloadSettings) -> DownloadSettings) -> Unit,
    val onDeleteVideo: (VideoItem) -> Unit,
    val onSaveServer: (String) -> Unit,
    val onPollChange: (Long) -> Unit,
    val onOpenPlayerSettings: () -> Unit,
    val onOpenLocalLibrary: () -> Unit,
)

@Composable
fun StudioApp(
    state: StudioUiState,
    downloadTasks: List<DownloadTask>,
    downloadSettings: DownloadSettings,
    recentItems: List<RecentVideoItem>,
    requestedTab: Int?,
    onConsumedRequestedTab: () -> Unit,
    messages: Flow<String>,
    versionName: String,
    actions: StudioActions,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showLaunchIntro by rememberSaveable { mutableStateOf(true) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null && requestedTab in StudioTab.entries.indices) {
            tab = requestedTab
            onConsumedRequestedTab()
        }
    }

    LaunchedEffect(messages) {
        messages.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg)
        }
    }

    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showLaunchIntro) {
        if (!showLaunchIntro) {
            delay(20)
            entered = true
        }
    }

    val latestDownloads by rememberUpdatedState(downloadTasks)
    val downloadsByUrl by remember {
        derivedStateOf {
            latestDownloads.associateBy { it.url }
        }
    }
    val activeDownloadCount by remember {
        derivedStateOf {
            latestDownloads.count {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listPadding = PaddingValues(top = statusTop + 82.dp, bottom = navBottom + 104.dp)

    AuroraBackground {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (
                    fadeIn(tween(240)) +
                        slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { dir * it / 8 }
                    ) togetherWith (
                    fadeOut(tween(140)) +
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -dir * it / 10 }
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
                    downloadsByUrl = downloadsByUrl,
                    contentPadding = listPadding,
                    onPlay = actions.onPlayRemoteOrDownloaded,
                    onCopy = actions.onCopy,
                    onDownload = actions.onEnqueueDownload,
                    onOpenDownloadsTab = { tab = StudioTab.DOWNLOADS.ordinal },
                    onDelete = actions.onDeleteVideo,
                )
                StudioTab.DOWNLOADS -> DownloadsScreen(
                    tasks = downloadTasks,
                    settings = downloadSettings,
                    contentPadding = listPadding,
                    onAddDownloadUrl = actions.onAddDirectDownload,
                    onPause = actions.onPauseDownload,
                    onResume = actions.onResumeDownload,
                    onPauseAll = actions.onPauseAllDownloads,
                    onResumeAll = actions.onResumeAllDownloads,
                    onRemove = actions.onRemoveDownload,
                    onPlayCompleted = actions.onPlayDownloadedTask,
                    onUpdateSettings = actions.onUpdateDownloadSettings,
                )
                StudioTab.RECENT -> RecentScreen(
                    items = recentItems,
                    contentPadding = listPadding,
                    onPlay = actions.onPlayRecentItem,
                    onRemove = actions.onRemoveRecentItem,
                    onClearAll = actions.onClearRecentHistory,
                )
                StudioTab.SETTINGS -> SettingsScreen(
                    state = state,
                    downloadSettings = downloadSettings,
                    contentPadding = listPadding,
                    versionName = versionName,
                    onSaveServer = actions.onSaveServer,
                    onPollChange = actions.onPollChange,
                    onUpdateDownloadSettings = actions.onUpdateDownloadSettings,
                    onOpenPlayerSettings = actions.onOpenPlayerSettings,
                    onOpenLocalLibrary = actions.onOpenLocalLibrary,
                )
            }
        }

        AnimatedVisibility(
            visible = entered,
            enter = fadeIn(tween(400)) + slideInVertically(tween(440, easing = FastOutSlowInEasing)) { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            CurvedTopBar(
                title = StudioTab.entries[tab].label,
                connection = state.connection,
                server = state.serverUrl,
                modifier = Modifier.padding(top = statusTop + 8.dp, start = 14.dp, end = 14.dp),
            )
        }

        AnimatedVisibility(
            visible = entered,
            enter = fadeIn(tween(400, delayMillis = 70)) +
                slideInVertically(tween(460, delayMillis = 70, easing = FastOutSlowInEasing)) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            CurvedBottomNav(
                selected = tab,
                activeDownloadsBadge = activeDownloadCount,
                onSelect = { tab = it },
                modifier = Modifier.padding(bottom = navBottom + 14.dp, start = 10.dp, end = 10.dp),
            )
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 92.dp, start = 16.dp, end = 16.dp),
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
private fun CurvedTopBar(
    title: String,
    connection: ConnectionStatus,
    server: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = 20f
                shape = PillShape
                clip = true
            }
            .background(StudioColors.BgElevated.copy(alpha = 0.96f))
            .border(1.dp, StudioColors.StrokeStrong, PillShape)
            .padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioLogo(size = 40.dp, circular = true)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "ENCODER STUDIO",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                maxLines = 1,
            )
            AnimatedContent(
                targetState = title,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically { -it / 2 })
                },
                label = "topTitle",
            ) { currentTitle ->
                Text(
                    currentTitle,
                    color = StudioColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        ConnectionChip(connection, server)
    }
}

@Composable
private fun ConnectionChip(connection: ConnectionStatus, server: String) {
    val color by animateColorAsState(
        when (connection) {
            ConnectionStatus.ONLINE -> StudioColors.Emerald
            ConnectionStatus.OFFLINE -> StudioColors.DangerColor
            ConnectionStatus.CONNECTING -> StudioColors.TextSecondary
        },
        animationSpec = tween(350),
        label = "conn",
    )
    Row(
        modifier = Modifier
            .widthIn(max = 148.dp)
            .clip(PillShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.30f), PillShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseDot(color, active = connection == ConnectionStatus.CONNECTING)
        Spacer(Modifier.width(5.dp))
        Icon(
            if (connection == ConnectionStatus.OFFLINE) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            when (connection) {
                ConnectionStatus.ONLINE -> server.substringAfter("://").substringBefore(":")
                ConnectionStatus.OFFLINE -> "Offline"
                ConnectionStatus.CONNECTING -> "Syncing"
            },
            color = color,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 5-Tab Curved Bottom Navigation Bar (Studio, Library, Downloads, Recent, Settings)
 * with continuous subpixel icon+label layout so icons glide smoothly with zero jumping.
 */
@Composable
private fun CurvedBottomNav(
    selected: Int,
    activeDownloadsBadge: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = StudioTab.entries
    val indicatorIndex by animateFloatAsState(
        targetValue = selected.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "navIndicator",
    )
    val tabLeftPx = remember { FloatArray(tabs.size) }
    val tabRightPx = remember { FloatArray(tabs.size) }

    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = 20f
                shape = PillShape
                clip = true
            }
            .background(StudioColors.BgElevated.copy(alpha = 0.96f))
            .border(1.dp, StudioColors.StrokeStrong, PillShape)
            .padding(5.dp),
    ) {
        Layout(
            modifier = Modifier.drawBehind {
                val lastIdx = tabs.lastIndex
                val low = floor(indicatorIndex).toInt().coerceIn(0, lastIdx)
                val high = ceil(indicatorIndex).toInt().coerceIn(0, lastIdx)
                val frac = (indicatorIndex - low).coerceIn(0f, 1f)
                val left = lerpFloat(tabLeftPx[low], tabLeftPx[high], frac)
                val right = lerpFloat(tabRightPx[low], tabRightPx[high], frac)
                val width = (right - left).coerceAtLeast(0f)
                if (width > 0f) {
                    drawRoundRect(
                        brush = StudioColors.BrandHorizontal,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    )
                }
            },
            content = {
                tabs.forEachIndexed { index, tab ->
                    val badge = if (tab == StudioTab.DOWNLOADS) activeDownloadsBadge else 0
                    SmoothNavTabItem(
                        tab = tab,
                        selected = index == selected,
                        badgeCount = badge,
                        onClick = { onSelect(index) },
                    )
                }
            },
        ) { measurables, constraints ->
            val itemHeightPx = 48.dp.roundToPx()
            val placeables = measurables.map {
                it.measure(Constraints(minHeight = itemHeightPx, maxHeight = itemHeightPx))
            }
            var x = 0
            placeables.forEachIndexed { i, p ->
                tabLeftPx[i] = x.toFloat()
                tabRightPx[i] = (x + p.width).toFloat()
                x += p.width
            }
            val totalW = x.coerceAtMost(constraints.maxWidth)
            layout(totalW, itemHeightPx) {
                var curX = 0
                placeables.forEach { p ->
                    p.placeRelative(curX, 0)
                    curX += p.width
                }
            }
        }
    }
}

@Composable
private fun SmoothNavTabItem(
    tab: StudioTab,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tabProg_${tab.name}",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) Color.White else StudioColors.TextMuted,
        animationSpec = tween(200),
        label = "tabTint_${tab.name}",
    )

    Layout(
        modifier = Modifier
            .clip(PillShape)
            .clipToBounds()
            .bouncyClick(onClick = onClick),
        content = {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier.size(21.dp),
                )
                if (badgeCount > 0) {
                    val badgeBorderColor = if (selected) StudioColors.AccentDark else StudioColors.BgElevated
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 7.dp, y = (-6).dp)
                            .widthIn(min = 15.dp)
                            .height(15.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color.White else StudioColors.Accent)
                            .border(1.5.dp, badgeBorderColor, CircleShape)
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (badgeCount > 9) "9+" else "$badgeCount",
                            color = if (selected) StudioColors.Bg else Color.White,
                            style = TextStyle(
                                fontSize = 8.5.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Black,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            Text(
                text = tab.label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = ((progress - 0.12f) / 0.88f).coerceIn(0f, 1f)
                },
            )
        },
    ) { measurables, constraints ->
        val iconPlaceable = measurables[0].measure(Constraints())
        val labelPlaceable = measurables[1].measure(Constraints())
        val gapPx = if (badgeCount > 0) 9.dp.roundToPx() else 6.dp.roundToPx()
        val padUnselected = 13.dp.roundToPx()
        val padSelected = 13.dp.roundToPx()
        val horizontalPad = lerpInt(padUnselected, padSelected, progress)

        val extraLabelSpan = ((gapPx + labelPlaceable.width) * progress).roundToInt()
        val contentSpan = iconPlaceable.width + extraLabelSpan
        val itemWidth = (horizontalPad * 2) + contentSpan
        val itemHeight = constraints.maxHeight

        layout(itemWidth, itemHeight) {
            val iconX = (itemWidth - contentSpan) / 2
            val iconY = (itemHeight - iconPlaceable.height) / 2
            iconPlaceable.placeRelative(iconX, iconY)

            if (progress > 0.02f) {
                val labelX = iconX + iconPlaceable.width + gapPx
                val labelY = (itemHeight - labelPlaceable.height) / 2
                labelPlaceable.placeRelative(labelX, labelY)
            }
        }
    }
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun lerpInt(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).roundToInt()

@Composable
private fun LaunchIntroOverlay(onFinished: () -> Unit) {
    val logoScale = remember { Animatable(0.68f) }
    val ringSweep = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch {
            ringSweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing),
            )
        }
        delay(100)
        textAlpha.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        delay(180)
        launch {
            logoScale.animateTo(1.12f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
        overlayAlpha.animateTo(0f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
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
                    .size(132.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 3.5.dp.toPx()
                    val pad = stroke / 2f
                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(
                                StudioColors.AccentDark,
                                StudioColors.Accent,
                                StudioColors.AccentLight,
                                StudioColors.AccentDark,
                            ),
                        ),
                        startAngle = -90f,
                        sweepAngle = ringSweep.value,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                StudioLogo(size = 94.dp)
            }
            Spacer(Modifier.height(20.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha.value
                    translationY = (1f - textAlpha.value) * 16f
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
                    color = StudioColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
fun SegmentedSelector(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Bg)
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(14.dp))
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        val offset by animateDpAsState(
            segment * selectedIndex,
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "seg",
        )
        Box(
            Modifier
                .offset { IntOffset(offset.roundToPx(), 0) }
                .width(segment)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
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
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
