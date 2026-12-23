package com.velvetaudio.player.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.domain.model.AbLoopState
import com.velvetaudio.player.domain.model.AmbientMixState
import com.velvetaudio.player.domain.model.AmbientSoundType
import com.velvetaudio.player.domain.model.AudioMoodPreset
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.domain.model.ReverbPreset
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.domain.model.SyncedLyricLine
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    playerState: PlayerUiState,
    showQueueHistory: Boolean = false,
    onDismiss: () -> Unit,
    onJumpToIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit
) {
    val palette = LocalArtworkPalette.current
    val curIdx = playerState.currentIndex.coerceAtLeast(0)
    val startIdx = if (showQueueHistory) 0 else curIdx

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Up Next", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${(playerState.queue.size - startIdx).coerceAtLeast(0)} tracks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            val compactLandscape = isCompactLandscapeScreen()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (compactLandscape) 240.dp else 440.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                val indexedSlice = playerState.queue.mapIndexed { idx, t -> idx to t }
                    .drop(startIdx)

                itemsIndexed(indexedSlice, key = { _, pair -> "${pair.second.id}_${pair.first}" }) { _, (index, track) ->
                    if (showQueueHistory && index == 0 && curIdx > 0) {
                        Text(
                            text = "PREVIOUSLY PLAYED",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    if (playerState.autoplayStartIndex in (curIdx + 1)..playerState.queue.lastIndex &&
                        index == playerState.autoplayStartIndex
                    ) {
                        Text(
                            text = "AUTOPLAY · SIMILAR TRACKS",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primaryAccent,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    val isCurrent = index == playerState.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isCurrent) palette.primaryAccent.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onJumpToIndex(index) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtworkThumbnail(
                            artworkUrl = track.artworkUrl,
                            contentDescription = track.title,
                            modifier = Modifier.size(46.dp),
                            cornerRadius = 8.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                color = if (isCurrent) palette.primaryAccent else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Playing",
                                tint = palette.primaryAccent,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        } else {
                            IconButton(
                                onClick = { if (index > 0) onMoveItem(index, index - 1) },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { if (index < playerState.queue.lastIndex) onMoveItem(index, index + 1) },
                                enabled = index < playerState.queue.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onRemoveItem(index) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    state: EqualizerState,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleParametric10Band: (Boolean) -> Unit = {},
    onSelectPreset: (String) -> Unit,
    onBandLevelChange: (Int, Int) -> Unit,
    onPreampChange: (Float) -> Unit = {},
    onBalanceChange: (Float) -> Unit = {},
    onBassBoostChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit
) {
    val palette = LocalArtworkPalette.current
    val presetsMap = remember(state.bands.size) {
        EqualizerState.presetsForBandCount(state.bands.size)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (state.isParametric10Band) "10-Band Parametric EQ" else "Equalizer & Spatial",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = when {
                            state.isHardwareAttached && state.isParametric10Band -> "DynamicsProcessing 10-band active"
                            state.isHardwareAttached -> "Hardware AudioFX 5-band active"
                            else -> "Starts on active playback"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = palette.primaryAccent
                    )
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Precision 10-Band Mode (DynamicsProcessing)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Switch(
                        checked = state.isParametric10Band,
                        onCheckedChange = onToggleParametric10Band,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = palette.primaryAccent
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presetsMap.keys.toList()) { preset ->
                    val selected = state.selectedPreset == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryAccent.copy(alpha = 0.28f),
                            selectedLabelColor = palette.primaryAccent,
                            containerColor = Color.White.copy(alpha = 0.08f),
                            labelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                state.bands.forEach { band ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        val db = band.currentLevelMb / 100f
                        Text(
                            text = String.format(Locale.US, "%+.0f", db),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = palette.primaryAccent
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        VerticalSlider(
                            value = band.currentLevelMb.toFloat(),
                            valueRange = band.minLevelMb.toFloat()..band.maxLevelMb.toFloat(),
                            enabled = state.enabled,
                            accent = palette.primaryAccent,
                            onValueChange = { onBandLevelChange(band.index, it.roundToInt()) },
                            modifier = Modifier.height(150.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val freqLabel = if (band.centerFreqHz >= 1000) {
                            "${band.centerFreqHz / 1000}k"
                        } else {
                            "${band.centerFreqHz}"
                        }
                        Text(
                            text = freqLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Preamp Gain", style = MaterialTheme.typography.bodyMedium)
                Text(String.format(Locale.US, "%+.1f dB", state.preampGainDb), style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
            }
            Slider(
                value = state.preampGainDb,
                onValueChange = { onPreampChange((it * 2f).roundToInt() / 2f) },
                valueRange = -12f..12f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("L / R Channel Balance", style = MaterialTheme.typography.bodyMedium)
                val balLabel = when {
                    state.channelBalance < -0.05f -> "L ${(-state.channelBalance * 100).roundToInt()}%"
                    state.channelBalance > 0.05f -> "R ${(state.channelBalance * 100).roundToInt()}%"
                    else -> "Center"
                }
                Text(balLabel, style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
            }
            Slider(
                value = state.channelBalance,
                onValueChange = {
                    val snapped = if (kotlin.math.abs(it) < 0.06f) 0f else (it * 20f).roundToInt() / 20f
                    onBalanceChange(snapped)
                },
                valueRange = -1f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Bass Boost", style = MaterialTheme.typography.bodyMedium)
                Text("${state.bassBoostStrength / 10}%", style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
            }
            Slider(
                value = state.bassBoostStrength.toFloat(),
                onValueChange = { onBassBoostChange(it.roundToInt()) },
                valueRange = 0f..1000f,
                enabled = state.enabled,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Spatial Virtualizer", style = MaterialTheme.typography.bodyMedium)
                Text("${state.virtualizerStrength / 10}%", style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
            }
            Slider(
                value = state.virtualizerStrength.toFloat(),
                onValueChange = { onVirtualizerChange(it.roundToInt()) },
                valueRange = 0f..1000f,
                enabled = state.enabled,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SoundStudioBottomSheet(
    playbackSpeed: Float,
    playbackPitch: Float,
    reverbPreset: ReverbPreset,
    activeMoodPreset: AudioMoodPreset,
    skipSilence: Boolean,
    vocalCutEnabled: Boolean = false,
    abLoopState: AbLoopState = AbLoopState(),
    sleepTimerState: SleepTimerState,
    onDismiss: () -> Unit,
    onApplyMoodPreset: (AudioMoodPreset) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (ReverbPreset) -> Unit,
    onSkipSilenceChange: (Boolean) -> Unit,
    onVocalCutChange: (Boolean) -> Unit = {},
    onSetLoopA: () -> Unit = {},
    onSetLoopB: () -> Unit = {},
    onClearLoop: () -> Unit = {},
    onSetSleepTimer: (Int?, Boolean) -> Unit
) {
    val palette = LocalArtworkPalette.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Velvet Sound Studio", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Transform speed, pitch & concert hall reverb in real time",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.62f)
            )
            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AudioMoodPreset.entries) { preset ->
                    val selected = activeMoodPreset == preset &&
                        kotlin.math.abs(playbackSpeed - preset.speed) < 0.02f &&
                        kotlin.math.abs(playbackPitch - preset.pitch) < 0.02f &&
                        reverbPreset == preset.reverb
                    Surface(
                        onClick = { onApplyMoodPreset(preset) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) palette.primaryAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                color = if (selected) palette.primaryAccent else Color.White
                            )
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Speed", style = MaterialTheme.typography.titleMedium)
                Text(String.format(Locale.US, "%.2fx", playbackSpeed), color = palette.primaryAccent)
            }
            Slider(
                value = playbackSpeed,
                onValueChange = { onSpeedChange((it * 20f).roundToInt() / 20f) },
                valueRange = 0.5f..2.0f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Pitch", style = MaterialTheme.typography.titleMedium)
                Text(String.format(Locale.US, "%.2fx", playbackPitch), color = palette.primaryAccent)
            }
            Slider(
                value = playbackPitch,
                onValueChange = { onPitchChange((it * 20f).roundToInt() / 20f) },
                valueRange = 0.5f..1.6f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text("Acoustic Reverb", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReverbPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = reverbPreset == preset,
                        onClick = { onReverbChange(preset) },
                        label = { Text(preset.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryAccent.copy(alpha = 0.28f),
                            selectedLabelColor = palette.primaryAccent
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Skip Silence", style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = skipSilence,
                    onCheckedChange = onSkipSilenceChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = palette.primaryAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Karaoke Vocal Cut", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Reduces center vocals while keeping sub-bass kick",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
                Switch(
                    checked = vocalCutEnabled,
                    onCheckedChange = onVocalCutChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = palette.primaryAccent
                    )
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.08f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("A–B Section Loop", style = MaterialTheme.typography.titleMedium)
                val loopLabel = when {
                    abLoopState.isRangeComplete -> "${formatDurationMs(abLoopState.pointAMs ?: 0L)} ↔ ${formatDurationMs(abLoopState.pointBMs ?: 0L)}"
                    abLoopState.pointAMs != null -> "Start ${formatDurationMs(abLoopState.pointAMs)} · Tap B"
                    else -> "Off"
                }
                Text(loopLabel, style = MaterialTheme.typography.labelMedium, color = palette.primaryAccent)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = abLoopState.pointAMs != null,
                    onClick = onSetLoopA,
                    label = { Text(abLoopState.pointAMs?.let { "A · ${formatDurationMs(it)}" } ?: "Set A") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primaryAccent.copy(alpha = 0.28f),
                        selectedLabelColor = palette.primaryAccent
                    )
                )
                FilterChip(
                    selected = abLoopState.isRangeComplete,
                    enabled = abLoopState.pointAMs != null,
                    onClick = onSetLoopB,
                    label = { Text(abLoopState.pointBMs?.let { "B · ${formatDurationMs(it)}" } ?: "Set B") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primaryAccent.copy(alpha = 0.28f),
                        selectedLabelColor = palette.primaryAccent
                    )
                )
                if (abLoopState.pointAMs != null) {
                    FilterChip(
                        selected = false,
                        onClick = onClearLoop,
                        label = { Text("Clear") }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.White.copy(alpha = 0.08f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sleep Timer", style = MaterialTheme.typography.titleLarge)
                if (sleepTimerState.active) {
                    Text(
                        text = if (sleepTimerState.stopAtEndOfTrack) {
                            "Stops after track"
                        } else {
                            formatDurationMs(sleepTimerState.remainingMs)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.primaryAccent
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val options = listOf<Triple<String, Int?, Boolean>>(
                    Triple("Off", null, false),
                    Triple("15 min", 15, false),
                    Triple("30 min", 30, false),
                    Triple("45 min", 45, false),
                    Triple("60 min", 60, false),
                    Triple("End of Track", null, true)
                )
                options.forEach { (label, mins, endOfTrack) ->
                    val selected = when {
                        !sleepTimerState.active && mins == null && !endOfTrack -> true
                        sleepTimerState.active && endOfTrack && sleepTimerState.stopAtEndOfTrack -> true
                        else -> false
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onSetSleepTimer(mins, endOfTrack) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryAccent.copy(alpha = 0.28f),
                            selectedLabelColor = palette.primaryAccent
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbientMixerBottomSheet(
    state: AmbientMixState,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onLayerLevelChange: (AmbientSoundType, Float) -> Unit
) {
    val palette = LocalArtworkPalette.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Ambient Soundscape Mixer", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Blend offline focus layers beneath any track",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = palette.primaryAccent
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Master Mix", style = MaterialTheme.typography.titleMedium)
                Text("${(state.masterVolume * 100).roundToInt()}%", color = palette.primaryAccent)
            }
            Slider(
                value = state.masterVolume,
                onValueChange = onMasterVolumeChange,
                valueRange = 0f..1f,
                enabled = state.enabled,
                colors = SliderDefaults.colors(
                    thumbColor = palette.primaryAccent,
                    activeTrackColor = palette.primaryAccent
                )
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            AmbientSoundType.entries.forEach { layer ->
                val level = state.layerLevels[layer] ?: 0f
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(layer.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                layer.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.58f)
                            )
                        }
                        Text("${(level * 100).roundToInt()}%", color = palette.primaryAccent)
                    }
                    Slider(
                        value = level,
                        onValueChange = { onLayerLevelChange(layer, it) },
                        valueRange = 0f..1f,
                        enabled = state.enabled,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.primaryAccent,
                            activeTrackColor = palette.primaryAccent
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricCardShareSheet(
    lines: List<SyncedLyricLine>,
    initialSelectedIndex: Int,
    preferRomanized: Boolean = false,
    onDismiss: () -> Unit,
    onExportLines: (List<String>) -> Unit
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()
    val selectedIndices = remember {
        mutableStateListOf<Int>().apply {
            val start = initialSelectedIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
            if (lines.isNotEmpty()) {
                add(start)
                if (start + 1 < lines.size) add(start + 1)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121018),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Create Lyric Quote Card", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Tap up to 4 lines to render a custom VelvetAudio share card",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.65f)
            )
            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (compactLandscape) 190.dp else 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(lines) { index, line ->
                    val isSelected = index in selectedIndices
                    val displayLine = if (preferRomanized && !line.romanizedText.isNullOrBlank()) {
                        line.romanizedText
                    } else {
                        line.text
                    }
                    Surface(
                        onClick = {
                            if (isSelected) {
                                selectedIndices.remove(index)
                            } else if (selectedIndices.size < 4) {
                                selectedIndices.add(index)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) palette.primaryAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayLine,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = {
                    val chosen = selectedIndices.sorted().mapNotNull { idx ->
                        lines.getOrNull(idx)?.let { line ->
                            if (preferRomanized && !line.romanizedText.isNullOrBlank()) {
                                line.romanizedText
                            } else {
                                line.text
                            }
                        }
                    }
                    if (chosen.isNotEmpty()) {
                        onExportLines(chosen)
                        onDismiss()
                    }
                },
                enabled = selectedIndices.isNotEmpty(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Export & Share PNG Card", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun VerticalSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            ),
            modifier = Modifier
                .graphicsLayer {
                    rotationZ = 270f
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = constraints.minHeight,
                            maxWidth = constraints.maxHeight,
                            minHeight = constraints.minWidth,
                            maxHeight = constraints.maxHeight
                        )
                    )
                    layout(placeable.height, placeable.width) {
                        placeable.place(
                            x = -(placeable.width - placeable.height) / 2,
                            y = (placeable.width - placeable.height) / 2
                        )
                    }
                }
        )
    }
}
