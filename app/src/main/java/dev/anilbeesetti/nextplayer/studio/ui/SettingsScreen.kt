package dev.anilbeesetti.nextplayer.studio.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.studio.StudioUiState
import dev.anilbeesetti.nextplayer.studio.download.DownloadSettings

@Composable
fun SettingsScreen(
    state: StudioUiState,
    downloadSettings: DownloadSettings,
    contentPadding: PaddingValues,
    versionName: String,
    onSaveServer: (String) -> Unit,
    onPollChange: (Long) -> Unit,
    onUpdateDownloadSettings: ((DownloadSettings) -> DownloadSettings) -> Unit,
    onOpenPlayerSettings: () -> Unit,
    onOpenLocalLibrary: () -> Unit,
) {
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item(key = "server") { ServerCard(state.serverUrl, onSaveServer) }
        item(key = "poll") { PollCard(state.pollMs, onPollChange) }
        item(key = "downloader") {
            AdmEngineSettingsCard(
                settings = downloadSettings,
                onUpdate = onUpdateDownloadSettings,
            )
        }
        item(key = "player") {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                NavRow(
                    icon = Icons.Rounded.Tune,
                    brush = StudioColors.Brand,
                    title = "Player settings",
                    subtitle = "Decoder, gestures, audio, subtitles, appearance — Next Player engine",
                    onClick = onOpenPlayerSettings,
                )
                NavRow(
                    icon = Icons.Rounded.Folder,
                    brush = Brush.linearGradient(listOf(StudioColors.Amber, StudioColors.Pink)),
                    title = "Local video library",
                    subtitle = "Browse & play videos stored on this device",
                    onClick = onOpenLocalLibrary,
                )
            }
        }
        item(key = "about") {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StudioLogo(size = 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "Encoder Studio",
                            color = StudioColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "v$versionName • Next Player Core • ADM Turbo Downloader",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.Info, null, tint = StudioColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun ServerCard(current: String, onSave: (String) -> Unit) {
    var text by rememberSaveable(current) { mutableStateOf(current) }
    val focus = LocalFocusManager.current
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconBadge(Icons.Rounded.Dns, StudioColors.Brand, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Studio server", color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Web panel address (port 7000)",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioColors.Bg.copy(alpha = 0.7f))
                .border(1.dp, StudioColors.Stroke, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 16.dp),
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = MonoStyle.copy(color = StudioColors.TextPrimary),
                cursorBrush = SolidColor(StudioColors.Cyan),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        onSave(text)
                        focus.clearFocus()
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        GradientButton(
            text = "Save & reconnect",
            icon = Icons.Rounded.Save,
            enabled = text.isNotBlank() && text.trim() != current,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                onSave(text)
                focus.clearFocus()
            },
        )
    }
}

@Composable
private fun PollCard(current: Long, onChange: (Long) -> Unit) {
    val options = listOf(1000L to "1s", 1500L to "1.5s", 3000L to "3s", 5000L to "5s")
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconBadge(
                Icons.Rounded.Timer,
                Brush.linearGradient(listOf(StudioColors.Cyan, StudioColors.Emerald)),
                size = 36.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Live refresh rate", color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Auto-relaxes when idle to save battery",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        SegmentedSelector(
            options = options.map { it.second },
            selectedIndex = options.indexOfFirst { it.first == current }.coerceAtLeast(0),
            onSelect = { onChange(options[it].first) },
        )
    }
}

@Composable
private fun NavRow(icon: ImageVector, brush: Brush, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClick(onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconBadge(icon, brush, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = StudioColors.TextPrimary, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, color = StudioColors.TextMuted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            null,
            tint = StudioColors.TextMuted,
            modifier = Modifier.size(22.dp),
        )
    }
}
