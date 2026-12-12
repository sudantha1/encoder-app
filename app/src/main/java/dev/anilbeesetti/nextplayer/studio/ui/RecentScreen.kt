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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.recent.RecentHistoryStore
import dev.anilbeesetti.nextplayer.studio.recent.RecentVideoItem
import dev.anilbeesetti.nextplayer.studio.recent.formatRelativeWatchedTime

@Composable
fun RecentScreen(
    items: List<RecentVideoItem>,
    contentPadding: PaddingValues,
    onPlay: (RecentVideoItem) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var confirmClearAll by remember { mutableStateOf(false) }

    val latestItems by rememberUpdatedState(items)
    val visibleItems by remember {
        derivedStateOf {
            val now = System.currentTimeMillis()
            val q = query.trim()
            val withinWeek = latestItems.filter { now - it.watchedAtMs <= RecentHistoryStore.SEVEN_DAYS_MS }
            if (q.isEmpty()) withinWeek else withinWeek.filter { it.filename.contains(q, ignoreCase = true) }
        }
    }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item(key = "search", contentType = "search") {
            RecentSearchBar(
                query = query,
                onQueryChange = { query = it },
                count = visibleItems.size,
            )
        }

        item(key = "meta", contentType = "meta") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill(
                    text = "LAST 7 DAYS",
                    color = StudioColors.AccentLight,
                    leading = {
                        Icon(
                            Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = StudioColors.AccentLight,
                            modifier = Modifier.size(12.dp),
                        )
                    },
                )
                Spacer(Modifier.weight(1f))
                if (items.isNotEmpty()) {
                    GhostButton(
                        text = "Clear all",
                        icon = Icons.Rounded.DeleteSweep,
                        tint = StudioColors.TextSecondary,
                        onClick = { confirmClearAll = true },
                    )
                }
            }
        }

        if (visibleItems.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyRecentCard(hasQuery = query.isNotBlank())
            }
        }

        items(visibleItems, key = { it.id }, contentType = { "recent" }) { entry ->
            RecentVideoCard(
                item = entry,
                onPlay = { onPlay(entry) },
                onRemove = { onRemove(entry.id) },
            )
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = StudioColors.CardHigh,
            title = { Text("Clear recent history?", color = StudioColors.TextPrimary) },
            text = {
                Text(
                    "Remove all recently viewed items from this list? Your downloaded video files will not be deleted.",
                    color = StudioColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        confirmClearAll = false
                    },
                ) { Text("Clear all", color = StudioColors.DangerColor) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel", color = StudioColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun RecentSearchBar(query: String, onQueryChange: (String) -> Unit, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(StudioColors.Card)
            .border(1.dp, StudioColors.Stroke, PillShape)
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = StudioColors.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).padding(vertical = 15.dp)) {
            if (query.isEmpty()) {
                Text(
                    "Search recent videos…",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = StudioColors.TextPrimary),
                cursorBrush = SolidColor(StudioColors.AccentLight),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut()) {
            IconChipButton(Icons.Rounded.Close, "Clear", background = Color.Transparent) { onQueryChange("") }
        }
        Pill("$count", StudioColors.TextSecondary, modifier = Modifier.padding(end = 4.dp))
    }
}

@Composable
private fun RecentVideoCard(
    item: RecentVideoItem,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(
                text = if (item.isOffline) "OFFLINE" else "STREAM",
                color = if (item.isOffline) StudioColors.Emerald else StudioColors.AccentLight,
            )
            if (item.sizeText.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Pill(item.sizeText, StudioColors.TextSecondary)
            }
            Spacer(Modifier.weight(1f))
            Text(
                formatRelativeWatchedTime(item.watchedAtMs),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            item.filename,
            color = StudioColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GradientButton(
                text = if (item.isOffline) "Play offline" else "Watch again",
                icon = Icons.Rounded.PlayArrow,
                height = 46.dp,
                modifier = Modifier.weight(1f),
                onClick = onPlay,
            )
            IconChipButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Remove from recent",
                tint = StudioColors.TextMuted,
                onClick = onRemove,
            )
        }
    }
}

@Composable
private fun EmptyRecentCard(hasQuery: Boolean) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircleIconBadge(
                if (hasQuery) Icons.Rounded.Search else Icons.Rounded.History,
                StudioColors.Brand,
                size = 54.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                if (hasQuery) "No matching recent videos" else "No recently viewed videos",
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (hasQuery) {
                    "Try another keyword."
                } else {
                    "Videos you watch appear here automatically and clear after 7 days."
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
