package com.velvetaudio.player.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import kotlin.math.roundToInt

enum class SettingsCategorySheet {
    NONE,
    SOURCES,
    WIFI_QUALITY,
    MOBILE_QUALITY,
    LISTEN_TOGETHER,
    DOWNLOADS,
    PLAYBACK,
    CONTENT_PREFS,
    APPEARANCE,
    PERFORMANCE,
    LOCAL_MUSIC,
    STORAGE,
    BACKUP_RESTORE,
    MISCELLANEOUS,
    LANGUAGE
}

data class StorageStats(
    val downloadsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val downloadedCount: Int = 0
)

data class SettingsSheetCallbacks(
    val onSourceOrderSelect: (SourceOrderMode) -> Unit,
    val onWifiQualitySelect: (AudioQualityPreference) -> Unit,
    val onMobileQualitySelect: (AudioQualityPreference) -> Unit,
    val onCrossfadeChange: (Int) -> Unit,
    val onAutomixToggle: (Boolean) -> Unit,
    val onGaplessToggle: (Boolean) -> Unit,
    val onSkipSilenceToggle: (Boolean) -> Unit,
    val onAutoRadioToggle: (Boolean) -> Unit,
    val onWifiOnlyDownloadsToggle: (Boolean) -> Unit,
    val onHideExplicitToggle: (Boolean) -> Unit,
    val onPreferVideoModeToggle: (Boolean) -> Unit,
    val onContentRegionSelect: (String) -> Unit,
    val onContentLanguageSelect: (String) -> Unit,
    val onDynamicThemeToggle: (Boolean) -> Unit,
    val onLiquidGlassToggle: (Boolean) -> Unit,
    val onSeasonalEffectsToggle: (Boolean) -> Unit = {},
    val onPrefetchNextToggle: (Boolean) -> Unit,
    val onLowPowerBackdropToggle: (Boolean) -> Unit,
    val onMinLocalDurationSelect: (Int) -> Unit,
    val onOpenEqualizer: () -> Unit,
    val onScanLocalAudio: () -> Unit,
    val onImportLocalAudioFile: (Uri) -> Unit,
    val onClearStreamCache: () -> Unit,
    val onClearLyricsCache: () -> Unit,
    val onClearAllDownloads: () -> Unit,
    val onExportBackup: (Uri) -> Unit,
    val onRestoreBackup: (Uri) -> Unit,
    val onExportJamCode: () -> String,
    val onJoinJamCode: (String) -> Boolean,
    val onSetSleepTimer: (Int?, Boolean) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsCategoryModalSheet(
    sheet: SettingsCategorySheet,
    settings: UserSettings,
    storageStats: StorageStats,
    sleepTimerState: SleepTimerState,
    backupStatus: String?,
    callbacks: SettingsSheetCallbacks,
    onDismiss: () -> Unit
) {
    if (sheet == SettingsCategorySheet.NONE) return
    val palette = LocalArtworkPalette.current
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) callbacks.onExportBackup(uri) }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) callbacks.onRestoreBackup(uri) }

    val audioFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) callbacks.onImportLocalAudioFile(uri) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) callbacks.onScanLocalAudio()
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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (sheet) {
                SettingsCategorySheet.SOURCES -> {
                    Text("Audio Source Order", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Choose how VelvetAudio prioritizes offline, local, and high-res streaming sources.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                    SourceOrderMode.entries.forEach { mode ->
                        val selected = settings.sourceOrderMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    callbacks.onSourceOrderSelect(mode)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    callbacks.onSourceOrderSelect(mode)
                                    onDismiss()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = palette.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(mode.label, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                                Text(mode.description, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                SettingsCategorySheet.WIFI_QUALITY, SettingsCategorySheet.MOBILE_QUALITY -> {
                    val isMobile = sheet == SettingsCategorySheet.MOBILE_QUALITY
                    val current = if (isMobile) settings.mobileAudioQuality else settings.wifiAudioQuality
                    Text(
                        text = if (isMobile) "Mobile Data Audio Quality" else "Wi-Fi Audio Quality",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (isMobile) {
                            "Choose streaming bitrate when using cellular mobile data."
                        } else {
                            "Choose streaming bitrate when connected to Wi-Fi."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                    AudioQualityPreference.entries.forEach { q ->
                        val selected = current == q
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isMobile) callbacks.onMobileQualitySelect(q)
                                    else callbacks.onWifiQualitySelect(q)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    if (isMobile) callbacks.onMobileQualitySelect(q)
                                    else callbacks.onWifiQualitySelect(q)
                                    onDismiss()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = palette.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = q.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) palette.primaryAccent else Color.White
                            )
                        }
                    }
                }

                SettingsCategorySheet.LISTEN_TOGETHER -> {
                    Text("Listen Together · Jam Sync", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Share your live queue code with a friend so both devices load the exact same songs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )

                    val jamCode = remember { callbacks.onExportJamCode() }
                    var joinCodeInput by remember { mutableStateOf("") }
                    var joinError by remember { mutableStateOf<String?>(null) }

                    if (jamCode.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Your Active Queue Code", style = MaterialTheme.typography.labelLarge, color = palette.primaryAccent)
                                Text(
                                    text = jamCode,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("VelvetAudio Jam Code", jamCode))
                                            Toast.makeText(context, "Jam code copied!", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy Code")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Join my VelvetAudio Listen Together session:\n$jamCode")
                                            }
                                            val chooser = Intent.createChooser(intent, "Share Jam Code").apply {
                                                if (context !is android.app.Activity) {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            }
                                            runCatching { context.startActivity(chooser) }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            "Start playing a track first to generate your own shareable Jam code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Text("Join Friend's Session", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = joinCodeInput,
                        onValueChange = {
                            joinCodeInput = it
                            joinError = null
                        },
                        placeholder = { Text("Paste VELVET-JAM-... code here") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.primaryAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    joinError?.let { err ->
                        Text(err, color = Color(0xFFFF7B7B), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            val ok = callbacks.onJoinJamCode(joinCodeInput.trim())
                            if (ok) {
                                Toast.makeText(context, "Synced friend's queue!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else {
                                joinError = "Invalid VelvetAudio Jam code"
                            }
                        },
                        enabled = joinCodeInput.isNotBlank(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Load & Play Shared Queue", fontWeight = FontWeight.Bold)
                    }
                }

                SettingsCategorySheet.DOWNLOADS -> {
                    Text("Downloads", style = MaterialTheme.typography.titleLarge)
                    SheetToggleRow(
                        title = "Wi-Fi Only Downloads",
                        subtitle = "Pause offline track downloads when on mobile data",
                        checked = settings.wifiOnlyDownloads,
                        accent = palette.primaryAccent,
                        onCheckedChange = callbacks.onWifiOnlyDownloadsToggle
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Saved Offline Tracks", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${storageStats.downloadedCount} tracks • ${formatBytes(storageStats.downloadsBytes)}",
                                    color = palette.primaryAccent,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    callbacks.onClearAllDownloads()
                                    Toast.makeText(context, "Cleared offline downloads", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                }

                SettingsCategorySheet.PLAYBACK -> {
                    Text("Playback", style = MaterialTheme.typography.titleLarge)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Crossfade Duration", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = if (settings.crossfadeSeconds == 0) "Off" else "${settings.crossfadeSeconds}s",
                                color = palette.primaryAccent
                            )
                        }
                        Slider(
                            value = settings.crossfadeSeconds.toFloat(),
                            onValueChange = { callbacks.onCrossfadeChange(it.roundToInt()) },
                            valueRange = 0f..12f,
                            steps = 11,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.primaryAccent,
                                activeTrackColor = palette.primaryAccent
                            )
                        )
                    }
                    SheetToggleRow("Automix BPM Transition", "Beat-matched DJ transitions between compatible songs", settings.automixEnabled, palette.primaryAccent, callbacks.onAutomixToggle)
                    SheetToggleRow("Gapless Playback", "Seamless continuous album transitions", settings.gaplessEnabled, palette.primaryAccent, callbacks.onGaplessToggle)
                    SheetToggleRow("Skip Silence", "Trim extended quiet intros & outros automatically", settings.skipSilence, palette.primaryAccent, callbacks.onSkipSilenceToggle)
                    SheetToggleRow("Smart Up-Next Radio", "Automatically extend single tracks with curated YouTube Music mixes", settings.autoRadioQueue, palette.primaryAccent, callbacks.onAutoRadioToggle)

                    Button(
                        onClick = {
                            onDismiss()
                            callbacks.onOpenEqualizer()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open 5-Band Equalizer & Spatial", fontWeight = FontWeight.Bold)
                    }
                }

                SettingsCategorySheet.CONTENT_PREFS -> {
                    Text("Content Preferences", style = MaterialTheme.typography.titleLarge)
                    SheetToggleRow("Hide Explicit Tracks", "Filter explicit-badged tracks in search and Smart Radio", settings.hideExplicitContent, palette.primaryAccent, callbacks.onHideExplicitToggle)
                    SheetToggleRow("Prefer Music Video Mode", "Start YouTube Music tracks with video stage when available", settings.preferMusicVideoMode, palette.primaryAccent, callbacks.onPreferVideoModeToggle)

                    Text("Discovery Region (YouTube Music)", style = MaterialTheme.typography.titleMedium)
                    val regions = listOf("US" to "United States", "IN" to "India", "GB" to "UK", "CA" to "Canada", "JP" to "Japan", "KR" to "Korea", "DE" to "Germany", "BR" to "Brazil")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        regions.forEach { (code, label) ->
                            val selected = settings.contentRegionCode.equals(code, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { callbacks.onContentRegionSelect(code) },
                                label = { Text("$code · $label") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primaryAccent.copy(alpha = 0.25f),
                                    selectedLabelColor = palette.primaryAccent
                                )
                            )
                        }
                    }
                }

                SettingsCategorySheet.APPEARANCE -> {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    SheetToggleRow("Liquid Glass Refraction", "Live optical light bending across bars, search, and dock", settings.liquidGlassEnabled, palette.primaryAccent, callbacks.onLiquidGlassToggle)
                    SheetToggleRow("Seasonal Effects", "Christmas snowfall, New Year sparkles & seasonal Home mixes", settings.seasonalEffectsEnabled, palette.primaryAccent, callbacks.onSeasonalEffectsToggle)
                    SheetToggleRow("Dynamic Artwork Theme", "Extract ambient color aura from current album art", settings.dynamicArtworkTheme, palette.primaryAccent, callbacks.onDynamicThemeToggle)
                }

                SettingsCategorySheet.PERFORMANCE -> {
                    Text("Performance", style = MaterialTheme.typography.titleLarge)
                    SheetToggleRow("Prefetch Next Track", "Resolve next stream URL 25s before current song finishes", settings.prefetchNextTrack, palette.primaryAccent, callbacks.onPrefetchNextToggle)
                    SheetToggleRow("Low-Power Player Backdrop", "Disable animated backdrop shader in Now Playing to save battery", settings.lowPowerBackdrop, palette.primaryAccent, callbacks.onLowPowerBackdropToggle)
                    OutlinedButton(
                        onClick = {
                            callbacks.onClearStreamCache()
                            Toast.makeText(context, "Stream resolver cache cleared", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Resolved Stream Cache", color = Color.White)
                    }
                }

                SettingsCategorySheet.LOCAL_MUSIC -> {
                    Text("Local Music", style = MaterialTheme.typography.titleLarge)
                    Text("Manage high-res FLAC, ALAC, WAV, M4A & MP3 files stored on this device.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val perm = if (Build.VERSION.SDK_INT >= 33) {
                                    Manifest.permission.READ_MEDIA_AUDIO
                                } else {
                                    Manifest.permission.READ_EXTERNAL_STORAGE
                                }
                                audioPermissionLauncher.launch(perm)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Scan Device", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { audioFilePicker.launch(arrayOf("audio/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick File")
                        }
                    }
                    Text("Minimum Local Track Length", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 10, 30, 60).forEach { sec ->
                            val selected = settings.minLocalDurationSeconds == sec
                            FilterChip(
                                selected = selected,
                                onClick = { callbacks.onMinLocalDurationSelect(sec) },
                                label = { Text(if (sec == 0) "Show All" else "${sec}s+") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primaryAccent.copy(alpha = 0.25f),
                                    selectedLabelColor = palette.primaryAccent
                                )
                            )
                        }
                    }
                }

                SettingsCategorySheet.STORAGE -> {
                    Text("Storage", style = MaterialTheme.typography.titleLarge)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Offline Downloads (${storageStats.downloadedCount})", color = Color.White)
                                Text(formatBytes(storageStats.downloadsBytes), color = palette.primaryAccent, fontWeight = FontWeight.SemiBold)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("App & Artwork Cache", color = Color.White)
                                Text(formatBytes(storageStats.cacheBytes), color = palette.primaryAccent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            callbacks.onClearStreamCache()
                            Toast.makeText(context, "Cache cleared", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Image & Stream Cache", color = Color.White)
                    }
                    OutlinedButton(
                        onClick = {
                            callbacks.onClearLyricsCache()
                            Toast.makeText(context, "Lyrics cache cleared", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Cached Lyrics", color = Color.White)
                    }
                    OutlinedButton(
                        onClick = {
                            callbacks.onClearAllDownloads()
                            Toast.makeText(context, "Downloads cleared", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear All Offline Downloads", color = Color(0xFFFF8888))
                    }
                }

                SettingsCategorySheet.BACKUP_RESTORE -> {
                    Text("Backup and Restore", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Export your liked songs, playlists, and library history as a portable VelvetAudio JSON archive.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    if (!backupStatus.isNullOrBlank()) {
                        Text(backupStatus, color = palette.primaryAccent, style = MaterialTheme.typography.bodyMedium)
                    }
                    Button(
                        onClick = { exportLauncher.launch("velvetaudio_backup.json") },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export Library Backup (.json)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Restore from Backup (.json)", color = Color.White)
                    }
                }

                SettingsCategorySheet.MISCELLANEOUS -> {
                    Text("Miscellaneous", style = MaterialTheme.typography.titleLarge)
                    Text("Sleep Timer", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            Triple("Off", null, false),
                            Triple("Track End", null, true),
                            Triple("15 min", 15, false),
                            Triple("30 min", 30, false),
                            Triple("60 min", 60, false)
                        ).forEach { (label, mins, endOfTrack) ->
                            val active = if (mins == null && !endOfTrack) {
                                !sleepTimerState.active
                            } else if (endOfTrack) {
                                sleepTimerState.active && sleepTimerState.stopAtEndOfTrack
                            } else {
                                sleepTimerState.active && !sleepTimerState.stopAtEndOfTrack
                            }
                            FilterChip(
                                selected = active,
                                onClick = { callbacks.onSetSleepTimer(mins, endOfTrack) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                SettingsCategorySheet.LANGUAGE -> {
                    Text("Language", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Choose the preferred language for YouTube Music Home & Explore suggestions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    val langs = listOf(
                        "en" to "English",
                        "hi" to "Hindi",
                        "ta" to "Tamil",
                        "te" to "Telugu",
                        "es" to "Spanish",
                        "ja" to "Japanese",
                        "ko" to "Korean"
                    )
                    langs.forEach { (code, name) ->
                        val selected = settings.contentLanguageCode == code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    callbacks.onContentLanguageSelect(code)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    callbacks.onContentLanguageSelect(code)
                                    onDismiss()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = palette.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(name, color = if (selected) palette.primaryAccent else Color.White)
                        }
                    }
                }

                SettingsCategorySheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun SheetToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, color = Color.White.copy(alpha = 0.62f), style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF22C55E),
                uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                uncheckedTrackColor = accent.copy(alpha = 0.14f)
            )
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
