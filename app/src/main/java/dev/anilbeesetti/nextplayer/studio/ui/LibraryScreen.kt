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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Movie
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.VideoItem
import dev.anilbeesetti.nextplayer.studio.StudioUiState

@Composable
fun LibraryScreen(
    state: StudioUiState,
    contentPadding: PaddingValues,
    onPlay: (VideoItem) -> Unit,
    onCopy: (VideoItem) -> Unit,
    onDownload: (VideoItem) -> Unit,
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
            VideoCard(
                video = video,
                onPlay = { onPlay(video) },
                onCopy = { onCopy(video) },
                onDownload = { onDownload(video) },
                onDelete = { pendingDelete = video },
                modifier = Modifier.animateItem(),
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
                TextButton(onClick = {
                    onDelete(video)
                    pendingDelete = null
                }) { Text("Delete", color = StudioColors.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = StudioColors.TextSecondary) }
            },
        )
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StudioColors.Card.copy(alpha = 0.9f))
            .border(1.dp, StudioColors.Stroke, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = StudioColors.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).padding(vertical = 16.dp)) {
            if (query.isEmpty()) {
                Text("Search encoded videos…", color = StudioColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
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
        Pill("$count", StudioColors.Cyan, modifier = Modifier.padding(end = 6.dp))
    }
}

@Composable
private fun VideoCard(
    video: VideoItem,
    onPlay: () -> Unit,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        // Cinematic header: tap anywhere to play.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .bouncyClick(onClick = onPlay)
                .background(
                    Brush.linearGradient(
                        listOf(
                            StudioColors.Violet.copy(alpha = 0.55f),
                            StudioColors.Indigo.copy(alpha = 0.35f),
                            StudioColors.Cyan.copy(alpha = 0.30f),
                        ),
                    ),
                ),
        ) {
            Icon(
                Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.size(130.dp).align(Alignment.CenterEnd).padding(end = 8.dp),
            )
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Pill("${"%.1f".format(video.outSizeMb)} MB", StudioColors.Emerald)
                if (video.savedPercent > 0) Pill("-${video.savedPercent}%", StudioColors.Cyan)
                Pill("HEVC fMP4", StudioColors.Amber)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(58.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(34.dp))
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
                    text = "Play video",
                    icon = Icons.Rounded.PlayArrow,
                    height = 46.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onPlay,
                )
                IconChipButton(Icons.Rounded.ContentCopy, "Copy link", tint = StudioColors.Cyan, onClick = onCopy)
                IconChipButton(Icons.Rounded.Download, "Download", tint = StudioColors.Emerald, onClick = onDownload)
                IconChipButton(Icons.Rounded.DeleteOutline, "Delete", tint = StudioColors.Rose, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun EmptyLibrary(hasQuery: Boolean) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
