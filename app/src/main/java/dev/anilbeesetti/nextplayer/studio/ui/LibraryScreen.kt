package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.StudioUiState
import dev.anilbeesetti.nextplayer.studio.VideoItem
import dev.anilbeesetti.nextplayer.studio.download.DownloadStatus
import dev.anilbeesetti.nextplayer.studio.download.DownloadTask

private val HeaderBannerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

@Composable
fun LibraryScreen(
    state: StudioUiState,
    downloadsByUrl: Map<String, DownloadTask>,
    contentPadding: PaddingValues,
    onPlay: (VideoItem, DownloadTask?) -> Unit,
    onCopy: (VideoItem) -> Unit,
    onDownload: (VideoItem) -> Unit,
    onOpenDownloadsTab: () -> Unit,
    onDelete: (VideoItem) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val videos by rememberUpdatedState(state.data.videos)
    val filtered by remember {
        derivedStateOf {
            val q = query.trim()
            if (q.isEmpty()) videos else videos.filter { it.filename.contains(q, ignoreCase = true) }
        }
    }
    var pendingDelete by remember { mutableStateOf<VideoItem?>(null) }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item(key = "search", contentType = "search") {
            SearchBar(query = query, onQueryChange = { query = it }, count = filtered.size)
        }
        if (!state.hasLoadedOnce) {
            items(3, key = { "sk$it" }, contentType = { "skeleton" }) {
                ShimmerBlock(Modifier.fillMaxWidth().height(150.dp))
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty", contentType = "empty") { EmptyLibrary(hasQuery = query.isNotBlank()) }
        }
        items(filtered, key = { it.id }, contentType = { "video" }) { video ->
            val dlTask = downloadsByUrl[video.streamUrl]
            VideoCard(
                video = video,
                downloadTask = dlTask,
                onPlay = { onPlay(video, dlTask) },
                onCopy = { onCopy(video) },
                onDownloadClick = {
                    if (dlTask != null &&
                        (dlTask.status == DownloadStatus.DOWNLOADING || dlTask.status == DownloadStatus.QUEUED)
                    ) {
                        onOpenDownloadsTab()
                    } else if (dlTask?.status == DownloadStatus.COMPLETED) {
                        onOpenDownloadsTab()
                    } else {
                        onDownload(video)
                    }
                },
                onDelete = { pendingDelete = video },
            )
        }
    }

    pendingDelete?.let { video ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = StudioColors.CardHigh,
            title = { Text("Delete video?", color = StudioColors.TextPrimary) },
            text = {
                Text(
                    "\"${video.filename}\" will be removed from the gallery and Hugging Face storage.",
                    color = StudioColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(video)
                        pendingDelete = null
                    },
                ) { Text("Delete", color = StudioColors.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = StudioColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(StudioColors.Card.copy(alpha = 0.92f))
            .border(1.dp, StudioColors.Stroke, PillShape)
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = StudioColors.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).padding(vertical = 15.dp)) {
            if (query.isEmpty()) {
                Text(
                    "Search encoded videos…",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = StudioColors.TextPrimary),
                cursorBrush = SolidColor(StudioColors.Cyan),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut()) {
            IconChipButton(Icons.Rounded.Close, "Clear", background = Color.Transparent) { onQueryChange("") }
        }
        Pill("$count", StudioColors.Cyan, modifier = Modifier.padding(end = 4.dp))
    }
}

/**
 * Clean, overlap-free cinematic video card:
 * - Top pills row and center play medallion sit in distinct vertical zones so badges never collide
 *   with the play circle (fixes the overlap and background square artifact seen in screenshots).
 * - Reflects live in-built download state (offline ready / downloading % / one-tap download).
 */
@Composable
private fun VideoCard(
    video: VideoItem,
    downloadTask: DownloadTask?,
    onPlay: () -> Unit,
    onCopy: () -> Unit,
    onDownloadClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDownloaded = downloadTask?.status == DownloadStatus.COMPLETED
    val isDownloading = downloadTask?.status == DownloadStatus.DOWNLOADING ||
        downloadTask?.status == DownloadStatus.QUEUED

    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(HeaderBannerShape)
                .bouncyClick(onClick = onPlay)
                .drawWithCache {
                    val bgBrush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF281F63),
                            Color(0xFF17254A),
                            Color(0xFF0E3247),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(StudioColors.Cyan.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.55f),
                        radius = size.width * 0.55f,
                    )
                    val bottomDivider = Color.White.copy(alpha = 0.07f)
                    onDrawBehind {
                        drawRect(bgBrush)
                        drawCircle(
                            brush = glowBrush,
                            radius = size.width * 0.55f,
                            center = Offset(size.width * 0.82f, size.height * 0.55f),
                        )
                        drawLine(
                            color = bottomDivider,
                            start = Offset(0f, size.height - 1f),
                            end = Offset(size.width, size.height - 1f),
                            strokeWidth = 1f,
                        )
                    }
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // Zone 1: Metadata pills cleanly arranged across the top with zero overlap.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Pill("${"%.1f".format(video.outSizeMb)} MB", StudioColors.Emerald)
                if (video.savedPercent > 0) {
                    Pill("-${video.savedPercent}%", StudioColors.Cyan)
                }
                Spacer(Modifier.weight(1f))
                when {
                    isDownloaded -> Pill("OFFLINE", StudioColors.Emerald)
                    downloadTask != null && isDownloading -> Pill(downloadTask.progressPercentText, StudioColors.Cyan)
                    else -> Pill("HEVC fMP4", StudioColors.Amber)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Zone 2: Centered glowing Play medallion with generous breathing room below the pills.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(1.2.dp, Color.White.copy(alpha = 0.40f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }

        Column(Modifier.padding(16.dp)) {
            Text(
                video.filename,
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (video.inSizeMb > 0) {
                    Text(
                        "${"%.1f".format(video.inSizeMb)} MB → ${"%.1f".format(video.outSizeMb)} MB",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(video.createdAt, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GradientButton(
                    text = if (isDownloaded) "Play offline" else "Play video",
                    icon = Icons.Rounded.PlayArrow,
                    height = 46.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onPlay,
                )
                IconChipButton(Icons.Rounded.ContentCopy, "Copy link", tint = StudioColors.Cyan, onClick = onCopy)
                IconChipButton(
                    icon = when {
                        isDownloaded -> Icons.Rounded.CheckCircle
                        isDownloading -> Icons.Rounded.Downloading
                        else -> Icons.Rounded.Download
                    },
                    contentDescription = "Download",
                    tint = when {
                        isDownloaded -> StudioColors.Cyan
                        isDownloading -> StudioColors.Amber
                        else -> StudioColors.Emerald
                    },
                    onClick = onDownloadClick,
                )
                IconChipButton(Icons.Rounded.DeleteOutline, "Delete", tint = StudioColors.Rose, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun EmptyLibrary(hasQuery: Boolean) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircleIconBadge(Icons.Rounded.VideoLibrary, StudioColors.Brand, size = 56.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                if (hasQuery) "No matching videos" else "No encoded videos yet",
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (hasQuery) "Try another keyword." else "Finished encodes appear here, ready to stream.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
