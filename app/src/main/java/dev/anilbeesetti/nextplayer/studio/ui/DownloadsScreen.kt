package dev.anilbeesetti.nextplayer.studio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import dev.anilbeesetti.nextplayer.studio.download.DownloadSettings
import dev.anilbeesetti.nextplayer.studio.download.DownloadStatus
import dev.anilbeesetti.nextplayer.studio.download.DownloadTask
import dev.anilbeesetti.nextplayer.studio.download.SegmentProgress
import dev.anilbeesetti.nextplayer.studio.download.formatBytes
import kotlin.math.roundToInt

private val SPEED_STEPS_KBPS = intArrayOf(
    0, // MAX (index 8 when reversed, handled below)
    512,
    1024,
    2048,
    5120,
    10240,
    20480,
    51200,
)

@Composable
fun DownloadsScreen(
    tasks: List<DownloadTask>,
    settings: DownloadSettings,
    contentPadding: PaddingValues,
    onAddDownloadUrl: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRemove: (taskId: String, deleteFile: Boolean) -> Unit,
    onPlayCompleted: (DownloadTask) -> Unit,
    onUpdateSettings: ((DownloadSettings) -> DownloadSettings) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = All, 1 = Active, 2 = Completed
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAddUrl by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<DownloadTask?>(null) }

    val latestTasks by rememberUpdatedState(tasks)
    val counts by remember {
        derivedStateOf {
            val active = latestTasks.count { it.status != DownloadStatus.COMPLETED }
            val completed = latestTasks.count { it.status == DownloadStatus.COMPLETED }
            active to completed
        }
    }
    val visibleTasks by remember {
        derivedStateOf {
            val q = query.trim()
            val byStatus = when (filterIndex) {
                1 -> latestTasks.filter { it.status != DownloadStatus.COMPLETED }
                2 -> latestTasks.filter { it.status == DownloadStatus.COMPLETED }
                else -> {
                    // Active / queued / paused first, then completed sorted by newest completion.
                    val ongoing = latestTasks.filter { it.status != DownloadStatus.COMPLETED }
                    val done = latestTasks
                        .filter { it.status == DownloadStatus.COMPLETED }
                        .sortedByDescending { it.completedAtMs }
                    ongoing + done
                }
            }
            if (q.isEmpty()) byStatus else byStatus.filter { it.filename.contains(q, ignoreCase = true) }
        }
    }

    val hasRunning = remember(tasks) {
        tasks.any { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
    }
    val hasPaused = remember(tasks) {
        tasks.any { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
    }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item(key = "search", contentType = "search") {
            DownloadSearchBar(
                query = query,
                onQueryChange = { query = it },
                count = visibleTasks.size,
            )
        }

        item(key = "header", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) {
                        SegmentedSelector(
                            options = listOf(
                                "All (${tasks.size})",
                                "Active (${counts.first})",
                                "Done (${counts.second})",
                            ),
                            selectedIndex = filterIndex,
                            onSelect = { filterIndex = it },
                        )
                    }
                    IconChipButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add direct download",
                        tint = if (showAddUrl) Color.White else StudioColors.Cyan,
                        background = if (showAddUrl) {
                            StudioColors.Violet.copy(alpha = 0.45f)
                        } else {
                            StudioColors.Card.copy(alpha = 0.9f)
                        },
                        onClick = { showAddUrl = !showAddUrl },
                    )
                    IconChipButton(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "Download engine settings",
                        tint = if (showSettings) Color.White else StudioColors.Violet,
                        background = if (showSettings) {
                            StudioColors.Violet.copy(alpha = 0.45f)
                        } else {
                            StudioColors.Card.copy(alpha = 0.9f)
                        },
                        onClick = { showSettings = !showSettings },
                    )
                }

                if (hasRunning || hasPaused) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasRunning) {
                            GhostButton(
                                text = "Pause all",
                                icon = Icons.Rounded.Pause,
                                tint = StudioColors.Amber,
                                modifier = Modifier.weight(1f),
                                onClick = onPauseAll,
                            )
                        }
                        if (hasPaused) {
                            GhostButton(
                                text = "Resume all",
                                icon = Icons.Rounded.PlayArrow,
                                tint = StudioColors.Emerald,
                                modifier = Modifier.weight(1f),
                                onClick = onResumeAll,
                            )
                        }
                    }
                }
            }
        }

        if (showAddUrl) {
            item(key = "directUrl", contentType = "directUrl") {
                DirectDownloadUrlCard(
                    onSubmit = { url ->
                        onAddDownloadUrl(url)
                        showAddUrl = false
                    },
                )
            }
        }

        if (showSettings) {
            item(key = "admSettings", contentType = "admSettings") {
                AdmEngineSettingsCard(
                    settings = settings,
                    onUpdate = onUpdateSettings,
                )
            }
        }

        if (visibleTasks.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyDownloadsCard(
                    filterIndex = filterIndex,
                    hasQuery = query.isNotBlank(),
                    threads = settings.threadsPerDownload,
                    onOpenSettings = { showSettings = true },
                )
            }
        }

        items(visibleTasks, key = { it.id }, contentType = { it.status.name }) { task ->
            if (task.status == DownloadStatus.COMPLETED) {
                CompletedDownloadCard(
                    task = task,
                    onPlay = { onPlayCompleted(task) },
                    onDelete = { pendingRemove = task },
                )
            } else {
                ActiveDownloadCard(
                    task = task,
                    configuredThreads = settings.threadsPerDownload,
                    onPause = { onPause(task.id) },
                    onResume = { onResume(task.id) },
                    onCancel = {
                        if (task.downloadedBytes > 5L * 1024 * 1024) {
                            pendingRemove = task
                        } else {
                            onRemove(task.id, true)
                        }
                    },
                )
            }
        }
    }

    pendingRemove?.let { target ->
        val isCompleted = target.status == DownloadStatus.COMPLETED
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            containerColor = StudioColors.CardHigh,
            title = {
                Text(
                    if (isCompleted) "Remove downloaded video?" else "Cancel download?",
                    color = StudioColors.TextPrimary,
                )
            },
            text = {
                Text(
                    if (isCompleted) {
                        "Choose whether to remove \"${target.filename}\" only from the list or also delete the video file from storage."
                    } else {
                        "Cancel \"${target.filename}\" and discard downloaded progress (${formatBytes(target.downloadedBytes)})?"
                    },
                    color = StudioColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemove(target.id, true)
                        pendingRemove = null
                    },
                ) {
                    Text(if (isCompleted) "Delete file" else "Cancel download", color = StudioColors.Rose)
                }
            },
            dismissButton = {
                Row {
                    if (isCompleted) {
                        TextButton(
                            onClick = {
                                onRemove(target.id, false)
                                pendingRemove = null
                            },
                        ) {
                            Text("List only", color = StudioColors.Cyan)
                        }
                    }
                    TextButton(onClick = { pendingRemove = null }) {
                        Text("Keep", color = StudioColors.TextSecondary)
                    }
                }
            },
        )
    }
}

@Composable
private fun DirectDownloadUrlCard(onSubmit: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val submit = {
        if (url.isNotBlank()) {
            onSubmit(url.trim())
            url = ""
            focus.clearFocus()
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Direct multi-thread download")
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioColors.Bg.copy(alpha = 0.75f))
                .border(1.dp, StudioColors.Stroke, RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Link, null, tint = StudioColors.TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                if (url.isEmpty()) {
                    Text(
                        "Paste video link to download…",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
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
            if (url.isEmpty()) {
                IconChipButton(Icons.Rounded.ContentPaste, "Paste", background = Color.Transparent) {
                    clipboard.getText()?.text?.let { url = it.trim() }
                }
            } else {
                IconChipButton(Icons.Rounded.Close, "Clear", background = Color.Transparent) { url = "" }
            }
        }
        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = "Start smart download",
            icon = Icons.Rounded.Download,
            enabled = url.isNotBlank(),
            height = 46.dp,
            modifier = Modifier.fillMaxWidth(),
            onClick = submit,
        )
    }
}

/** ADM-style Download Engine configuration card matching the user's reference layout. */
@Composable
fun AdmEngineSettingsCard(
    settings: DownloadSettings,
    onUpdate: ((DownloadSettings) -> DownloadSettings) -> Unit,
) {
    // Map speedLimitKbps -> slider position 0..7 where 7 = MAX (0 kbps unlimited).
    val speedSliderPos = remember(settings.speedLimitKbps) {
        if (settings.speedLimitKbps <= 0) {
            7f
        } else {
            val idx = (1..7).minByOrNull {
                kotlin.math.abs(SPEED_STEPS_KBPS[it] - settings.speedLimitKbps)
            } ?: 7
            (idx - 1).coerceIn(0, 6).toFloat()
        }
    }

    GlassCard(Modifier.fillMaxWidth(), highlight = true) {
        SectionTitle(
            title = "Download engine",
            trailing = { Pill("ADM TURBO", StudioColors.Cyan) },
        )
        Spacer(Modifier.height(14.dp))

        // Folder for files
        Text("Folder for files", color = StudioColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioColors.Bg.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.FolderOpen, null, tint = StudioColors.Cyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                settings.folderDisplay,
                color = StudioColors.Cyan,
                style = MonoStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(14.dp))

        // Simultaneous downloads (1..3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Simultaneous downloads",
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${settings.simultaneousDownloads}",
                color = StudioColors.Cyan,
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (settings.simultaneousDownloads == 1) "One-by-one queue" else "Parallel queue",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Slider(
            value = settings.simultaneousDownloads.toFloat(),
            onValueChange = { v ->
                val next = v.roundToInt().coerceIn(1, 3)
                if (next != settings.simultaneousDownloads) {
                    onUpdate { it.copy(simultaneousDownloads = next) }
                }
            },
            valueRange = 1f..3f,
            steps = 1,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.Cyan,
                activeTrackColor = StudioColors.Violet,
                inactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
        )

        // Threads per download (1..16)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Threads per download",
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${settings.threadsPerDownload}",
                color = StudioColors.Cyan,
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.weight(1f))
            Text("HTTP Range boost", color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
        }
        Slider(
            value = settings.threadsPerDownload.toFloat(),
            onValueChange = { v ->
                val next = v.roundToInt().coerceIn(1, 16)
                if (next != settings.threadsPerDownload) {
                    onUpdate { it.copy(threadsPerDownload = next) }
                }
            },
            valueRange = 1f..16f,
            steps = 14,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.Cyan,
                activeTrackColor = StudioColors.Violet,
                inactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
        )

        // Download speed limit (512 KB/s .. MAX)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Download speed",
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                settings.speedLimitLabel,
                color = StudioColors.Cyan,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Slider(
            value = speedSliderPos,
            onValueChange = { v ->
                val idx = v.roundToInt().coerceIn(0, 7)
                val kbps = if (idx == 7) 0 else SPEED_STEPS_KBPS[idx + 1]
                if (kbps != settings.speedLimitKbps) {
                    onUpdate { it.copy(speedLimitKbps = kbps) }
                }
            },
            valueRange = 0f..7f,
            steps = 6,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.Cyan,
                activeTrackColor = StudioColors.Emerald,
                inactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
        )

        Spacer(Modifier.height(4.dp))
        EngineToggleRow(
            title = "Smart download",
            subtitle = "One-by-one queue & dynamic thread work-stealing",
            checked = settings.smartDownload,
            onCheckedChange = { checked -> onUpdate { it.copy(smartDownload = checked) } },
        )
        Spacer(Modifier.height(8.dp))
        EngineToggleRow(
            title = "Auto-resume",
            subtitle = "Automatically resume interrupted downloads on reconnect",
            checked = settings.autoResume,
            onCheckedChange = { checked -> onUpdate { it.copy(autoResume = checked) } },
        )
    }
}

@Composable
private fun EngineToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .bouncyClick { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = StudioColors.Violet,
                uncheckedThumbColor = StudioColors.TextSecondary,
                uncheckedTrackColor = StudioColors.Bg,
            ),
        )
    }
}

@Composable
private fun ActiveDownloadCard(
    task: DownloadTask,
    configuredThreads: Int,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val (badgeColor, badgeText) = when (task.status) {
        DownloadStatus.DOWNLOADING -> StudioColors.Cyan to "DOWNLOADING"
        DownloadStatus.QUEUED -> StudioColors.Amber to "IN QUEUE"
        DownloadStatus.PAUSED -> StudioColors.Violet to "PAUSED"
        DownloadStatus.FAILED -> StudioColors.Rose to "PAUSED • RETRY"
        DownloadStatus.COMPLETED -> StudioColors.Emerald to "COMPLETED"
    }
    val threadCount = if (task.segments.isNotEmpty()) task.segments.size else configuredThreads

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        highlight = task.status == DownloadStatus.DOWNLOADING,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(badgeText, badgeColor)
            Spacer(Modifier.width(8.dp))
            if (task.supportsRange || task.segments.size > 1) {
                Pill("$threadCount threads", StudioColors.Emerald)
            }
            Spacer(Modifier.weight(1f))
            Text(
                task.progressPercentText,
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            task.filename,
            color = StudioColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(12.dp))
        // Single-Canvas multi-thread segment visualizer (zero child composables, ultra-low CPU).
        MultiSegmentProgressBar(
            fraction = task.progressFraction,
            totalBytes = task.totalBytes,
            segments = task.segments,
            active = task.status == DownloadStatus.DOWNLOADING,
            modifier = Modifier
                .fillMaxWidth()
                .height(11.dp),
        )

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.sizeProgressText, color = StudioColors.TextSecondary, style = MonoStyle)
            Spacer(Modifier.weight(1f))
            if (task.status == DownloadStatus.DOWNLOADING) {
                Icon(Icons.Rounded.Speed, null, tint = StudioColors.Cyan, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(task.speedText, color = StudioColors.Cyan, style = MonoStyle.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.width(10.dp))
                Icon(Icons.Rounded.Schedule, null, tint = StudioColors.Amber, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(task.etaText, color = StudioColors.Amber, style = MonoStyle)
            } else if (task.status == DownloadStatus.QUEUED) {
                Text("Waiting for active download…", color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            } else if (task.error.isNotBlank()) {
                Text(
                    task.error,
                    color = StudioColors.Rose,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text("Ready to resume", color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                GradientButton(
                    text = "Pause",
                    icon = Icons.Rounded.Pause,
                    brush = Brush.horizontalGradient(listOf(StudioColors.Violet, StudioColors.Indigo)),
                    height = 44.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onPause,
                )
            } else {
                GradientButton(
                    text = if (task.status == DownloadStatus.FAILED) "Retry" else "Resume",
                    icon = if (task.status == DownloadStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    brush = StudioColors.Success,
                    height = 44.dp,
                    modifier = Modifier.weight(1f),
                    onClick = onResume,
                )
            }
            IconChipButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Cancel download",
                tint = StudioColors.Rose,
                onClick = onCancel,
            )
        }
    }
}

/**
 * Draws all parallel HTTP Range segments on one lightweight Canvas so the user can watch
 * every thread fill its byte slice simultaneously (ADM-style) with zero layout overhead.
 */
@Composable
private fun MultiSegmentProgressBar(
    fraction: Float,
    totalBytes: Long,
    segments: List<SegmentProgress>,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val fillBrush = remember(active) {
        if (active) {
            Brush.horizontalGradient(listOf(StudioColors.Violet, StudioColors.Cyan))
        } else {
            Brush.horizontalGradient(
                listOf(StudioColors.Violet.copy(alpha = 0.6f), StudioColors.Indigo.copy(alpha = 0.6f)),
            )
        }
    }
    Canvas(
        modifier = modifier
            .clip(PillShape)
            .background(Color.White.copy(alpha = 0.07f)),
    ) {
        val w = size.width
        val h = size.height
        if (totalBytes > 0L && segments.size > 1) {
            val totalD = totalBytes.toDouble()
            segments.forEach { seg ->
                val doneBytes = (seg.current - seg.start).coerceAtLeast(0L)
                if (doneBytes > 0L) {
                    val xStart = ((seg.start.toDouble() / totalD) * w).toFloat().coerceIn(0f, w)
                    val segWidth = ((doneBytes.toDouble() / totalD) * w).toFloat().coerceAtLeast(1.5f)
                    drawRect(
                        brush = fillBrush,
                        topLeft = Offset(xStart, 0f),
                        size = Size((segWidth).coerceAtMost(w - xStart), h),
                    )
                }
                // Subtle segment divider tick
                if (seg.start > 0L) {
                    val dividerX = ((seg.start.toDouble() / totalD) * w).toFloat()
                    drawLine(
                        color = StudioColors.Bg.copy(alpha = 0.7f),
                        start = Offset(dividerX, 0f),
                        end = Offset(dividerX, h),
                        strokeWidth = 1.5f,
                    )
                }
            }
        } else if (fraction > 0f) {
            drawRoundRect(
                brush = fillBrush,
                size = Size(w * fraction.coerceIn(0f, 1f), h),
                cornerRadius = CornerRadius(h / 2f, h / 2f),
            )
        }
    }
}

@Composable
private fun CompletedDownloadCard(
    task: DownloadTask,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    var showPath by remember { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClick { showPath = !showPath },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(
                text = "COMPLETED",
                color = StudioColors.Emerald,
                leading = {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = StudioColors.Emerald,
                        modifier = Modifier.size(12.dp),
                    )
                },
            )
            Spacer(Modifier.width(8.dp))
            Pill(formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes)), StudioColors.Cyan)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            task.filename,
            color = StudioColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        AnimatedVisibility(
            visible = showPath,
            enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180)) + fadeOut(),
        ) {
            Text(
                task.displayPath,
                color = StudioColors.TextMuted,
                style = MonoStyle,
                modifier = Modifier.padding(top = 6.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GradientButton(
                text = "Play offline",
                icon = Icons.Rounded.PlayArrow,
                height = 46.dp,
                modifier = Modifier.weight(1f),
                onClick = onPlay,
            )
            IconChipButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete download",
                tint = StudioColors.Rose,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun DownloadSearchBar(query: String, onQueryChange: (String) -> Unit, count: Int) {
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
                    "Search downloaded videos…",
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

@Composable
private fun EmptyDownloadsCard(
    filterIndex: Int,
    hasQuery: Boolean,
    threads: Int,
    onOpenSettings: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircleIconBadge(
                if (hasQuery) Icons.Rounded.Search else Icons.Rounded.Download,
                StudioColors.Brand,
                size = 54.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    hasQuery -> "No matching downloads"
                    filterIndex == 1 -> "No active downloads"
                    filterIndex == 2 -> "No completed downloads yet"
                    else -> "In-built turbo downloader ready"
                },
                color = StudioColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (hasQuery) {
                    "Try another keyword."
                } else {
                    "Smart one-by-one queue • $threads parallel threads • Pause & Resume anytime."
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            if (!hasQuery) {
                Spacer(Modifier.height(14.dp))
                GhostButton(
                    text = "Configure engine ($threads threads)",
                    icon = Icons.Rounded.Tune,
                    tint = StudioColors.Cyan,
                    onClick = onOpenSettings,
                )
            }
        }
    }
}
