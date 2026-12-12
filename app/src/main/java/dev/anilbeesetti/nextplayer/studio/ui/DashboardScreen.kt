package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.LiveState
import dev.anilbeesetti.nextplayer.studio.QueueItem
import dev.anilbeesetti.nextplayer.studio.StudioUiState

@Composable
fun DashboardScreen(
    state: StudioUiState,
    contentPadding: PaddingValues,
    onAddUrl: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onWipe: () -> Unit,
    onDeleteQueue: (Long) -> Unit,
) {
    val live = state.data.live
    val queue = state.data.queue
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item(key = "hero", contentType = "hero") {
            HeroCard(live = live, loaded = state.hasLoadedOnce)
        }
        item(key = "stats", contentType = "stats") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Icons.Rounded.Bolt, "${"%.1f".format(live.totalFps)}", "TOTAL FPS", StudioColors.Cyan)
                StatTile(Icons.Rounded.Memory, "${live.activeWorkers}", "ACTIVE WORKERS", StudioColors.Violet)
                StatTile(
                    Icons.Rounded.ViewModule,
                    "${live.doneChunks}/${live.totalChunks}",
                    "CHUNKS DONE",
                    StudioColors.Emerald,
                )
            }
        }
        item(key = "add", contentType = "add") {
            AddUrlCard(busy = state.busyAction == "queue", onAddUrl = onAddUrl)
        }
        item(key = "controls", contentType = "controls") {
            ControlsCard(
                running = live.mainRunning,
                busy = state.busyAction,
                onStart = onStart,
                onStop = onStop,
                onWipe = onWipe,
                traceStatus = live.traceStatus,
            )
        }
        item(key = "pipeline", contentType = "pipeline") { PipelineCard(live) }
        item(key = "chunks", contentType = "chunks") { ChunkGridCard(live) }
        if (live.accounts.isNotEmpty()) {
            item(key = "accounts", contentType = "accounts") { AccountsCard(live) }
        }
        item(key = "queueTitle", contentType = "title") {
            SectionTitle(
                "Queue",
                modifier = Modifier.padding(top = 4.dp),
                trailing = { Pill("${queue.size} items", StudioColors.TextSecondary) },
            )
        }
        if (queue.isEmpty()) {
            item(key = "queueEmpty", contentType = "empty") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        "Queue is empty — paste a direct video URL above to begin.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        items(queue, key = { "q${it.id}" }, contentType = { "queue" }) { item ->
            QueueRow(
                item = item,
                deleting = state.busyAction == "dq${item.id}",
                onDelete = { onDeleteQueue(item.id) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun HeroCard(live: LiveState, loaded: Boolean) {
    GlassCard(Modifier.fillMaxWidth(), highlight = live.mainRunning) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(progress = live.overallProgress, modifier = Modifier.size(118.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${(live.overallProgress * 100).toInt()}%",
                        color = StudioColors.TextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text("OVERALL", color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Pill(
                    text = if (live.mainRunning) "CLUSTER LIVE" else "STANDBY",
                    color = if (live.mainRunning) StudioColors.Emerald else StudioColors.TextSecondary,
                    leading = {
                        PulseDot(
                            if (live.mainRunning) StudioColors.Emerald else StudioColors.TextMuted,
                            active = live.mainRunning,
                        )
                    },
                )
                Spacer(Modifier.height(10.dp))
                if (!loaded) {
                    ShimmerBlock(Modifier.fillMaxWidth().height(20.dp))
                    Spacer(Modifier.height(8.dp))
                    ShimmerBlock(Modifier.fillMaxWidth(0.6f).height(14.dp))
                } else {
                    AnimatedContent(
                        targetState = live.currentFilename,
                        transitionSpec = {
                            (fadeIn(tween(350)) + slideInVertically { it / 3 }) togetherWith
                                (fadeOut(tween(200)) + slideOutVertically { -it / 3 })
                        },
                        label = "filename",
                    ) { name ->
                        Text(
                            name,
                            color = StudioColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    AnimatedContent(
                        targetState = live.phase,
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(150)) },
                        label = "phase",
                    ) { phase ->
                        Text(
                            phase,
                            style = MonoStyle.copy(fontWeight = FontWeight.Bold),
                            color = StudioColors.Cyan,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddUrlCard(busy: Boolean, onAddUrl: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val submit = {
        if (url.isNotBlank()) {
            onAddUrl(url)
            url = ""
            focus.clearFocus()
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconBadge(Icons.Rounded.RocketLaunch, StudioColors.Brand, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("New encode job", color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "x265 • 40-chunk distributed • fMP4",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioColors.Bg.copy(alpha = 0.7f))
                .border(1.dp, StudioColors.Stroke, RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Link, null, tint = StudioColors.TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(vertical = 16.dp)) {
                if (url.isEmpty()) {
                    Text("Paste direct video URL…", color = StudioColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                }
                BasicTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = StudioColors.TextPrimary),
                    cursorBrush = SolidColor(StudioColors.Cyan),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AnimatedContent(targetState = url.isEmpty(), label = "pasteClear") { empty ->
                if (empty) {
                    IconChipButton(Icons.Rounded.ContentPaste, "Paste", background = Color.Transparent) {
                        clipboard.getText()?.text?.let { url = it.trim() }
                    }
                } else {
                    IconChipButton(Icons.Rounded.Close, "Clear", background = Color.Transparent) { url = "" }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = "Add to queue & encode",
            icon = Icons.Rounded.Add,
            loading = busy,
            enabled = url.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            onClick = submit,
        )
    }
}

@Composable
private fun ControlsCard(
    running: Boolean,
    busy: String?,
    traceStatus: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onWipe: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Cluster control")
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GradientButton(
                text = "Start",
                icon = Icons.Rounded.PlayArrow,
                brush = StudioColors.Success,
                loading = busy == "start",
                enabled = !running,
                modifier = Modifier.weight(1f),
                onClick = onStart,
            )
            GradientButton(
                text = "Force stop",
                icon = Icons.Rounded.Stop,
                brush = StudioColors.Danger,
                loading = busy == "stop",
                modifier = Modifier.weight(1f),
                onClick = onStop,
            )
        }
        Spacer(Modifier.height(10.dp))
        GhostButton(
            text = "Wipe GitHub traces",
            icon = Icons.Rounded.CleaningServices,
            loading = busy == "wipe",
            modifier = Modifier.fillMaxWidth(),
            onClick = onWipe,
        )
        if (traceStatus.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text("Trace: $traceStatus", style = MonoStyle, color = StudioColors.TextMuted)
        }
    }
}

@Composable
private fun PipelineCard(live: LiveState) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Pipeline")
        Spacer(Modifier.height(16.dp))
        AnimatedBar("Download", live.dlPct, live.dlSpeed, Brush.horizontalGradient(listOf(StudioColors.Cyan, StudioColors.Indigo)))
        Spacer(Modifier.height(14.dp))
        AnimatedBar("Split", live.splitPct, "40 parts", Brush.horizontalGradient(listOf(StudioColors.Amber, StudioColors.Pink)))
        Spacer(Modifier.height(14.dp))
        AnimatedBar("Encode", live.encPct, "${"%.0f".format(live.totalFps)} fps", StudioColors.BrandHorizontal)
        Spacer(Modifier.height(14.dp))
        AnimatedBar("Upload", live.upPct, live.upSpeed, StudioColors.Success)
    }
}

@Composable
private fun ChunkGridCard(live: LiveState) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Chunk matrix", trailing = { Pill("${live.doneChunks}/${live.totalChunks}", StudioColors.Emerald) })
        Spacer(Modifier.height(14.dp))
        val chunks = live.chunks
        val total = if (chunks.isEmpty()) live.totalChunks else chunks.size
        val columns = 8
        val rows = (total + columns - 1) / columns
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(rows) { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(columns) { c ->
                        val idx = r * columns + c
                        val chunk = chunks.getOrNull(idx)
                        if (idx < total) {
                            ChunkCell(
                                status = chunk?.status ?: "idle",
                                pct = chunk?.pct ?: 0f,
                                modifier = Modifier.weight(1f).aspectRatio(1.35f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(StudioColors.Emerald, "Done")
            Legend(StudioColors.Violet, "Encoding")
            Legend(StudioColors.Amber, "Pending")
            Legend(Color.White.copy(alpha = 0.2f), "Idle")
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun AccountsCard(live: LiveState) {
    GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        SectionTitle("Worker accounts", trailing = { Icon(Icons.Rounded.Groups, null, tint = StudioColors.TextMuted) })
        Spacer(Modifier.height(12.dp))
        live.accounts.forEachIndexed { i, acc ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Dns, null, tint = StudioColors.Indigo, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(acc.id, color = StudioColors.TextPrimary, style = MaterialTheme.typography.labelLarge)
                    Text(acc.status, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                }
                Pill("${acc.active} active", if (acc.active > 0) StudioColors.Violet else StudioColors.TextMuted)
            }
        }
    }
}

@Composable
private fun QueueRow(item: QueueItem, deleting: Boolean, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val (color, label) = when (item.status) {
        "processing" -> StudioColors.Cyan to "PROCESSING"
        "done", "completed" -> StudioColors.Emerald to "DONE"
        "failed" -> StudioColors.Rose to "FAILED"
        else -> StudioColors.Amber to "PENDING"
    }
    var expanded by remember { mutableStateOf(false) }
    GlassCard(modifier.fillMaxWidth().bouncyClick { expanded = !expanded }, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.HourglassTop, null, tint = color, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.filename,
                    color = StudioColors.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = if (expanded) 4 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Pill(label, color)
            }
            Spacer(Modifier.width(8.dp))
            IconChipButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Remove",
                tint = if (deleting) StudioColors.TextMuted else StudioColors.Rose,
                onClick = onDelete,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(250, easing = FastOutSlowInEasing)) + fadeIn(),
            exit = shrinkVertically(tween(200)) + fadeOut(),
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                Text(item.url, style = MonoStyle, color = StudioColors.Cyan, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (item.error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(item.error, style = MonoStyle, color = StudioColors.Rose)
                }
                if (item.createdAt.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(item.createdAt, style = MaterialTheme.typography.labelSmall, color = StudioColors.TextMuted)
                }
            }
        }
    }
}
