package com.velvetaudio.player.ui.screens

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.velvetaudio.player.BuildConfig
import com.velvetaudio.player.util.AppLogger
import com.velvetaudio.player.data.local.prefs.AppIconVariant
import com.velvetaudio.player.data.local.prefs.AppThemeMode
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.data.local.prefs.PlayerThemeStyle
import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.player.AudioPipelineSnapshot
import com.velvetaudio.player.ui.MainViewModel
import com.velvetaudio.player.ui.components.ArtworkThumbnail
import com.velvetaudio.player.ui.components.LiquidGlassSurface
import com.velvetaudio.player.ui.components.SeasonalSessionManager
import com.velvetaudio.player.ui.components.StorageStats
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import android.app.Activity
import android.text.format.DateUtils
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.velvetaudio.player.data.local.prefs.AddonSourceConfig
import com.velvetaudio.player.data.local.prefs.AutomixPerformanceMode
import com.velvetaudio.player.data.local.prefs.DriveBackupFrequency
import com.velvetaudio.player.data.remote.lyrics.TRANSLATION_LANGUAGES
import com.velvetaudio.player.data.remote.lyrics.translationLanguageName
import com.velvetaudio.player.data.remote.sources.AddonManifest
import com.velvetaudio.player.ui.components.safeHorizontalPadding
import com.velvetaudio.player.widget.VelvetAppWidgetProvider
import com.velvetaudio.player.widget.VelvetExpandedWidgetProvider
import java.util.Locale
import kotlin.math.roundToInt

enum class SettingsPageRoute(val route: String) {
    SOURCES("settings/sources"),
    WIFI_QUALITY("settings/wifi_quality"),
    MOBILE_QUALITY("settings/mobile_quality"),
    DOWNLOAD_QUALITY("settings/download_quality"),
    LISTEN_TOGETHER("settings/listen_together"),
    DOWNLOADS("settings/downloads"),
    PLAYBACK("settings/playback"),
    BIT_PERFECT("settings/bit_perfect"),
    CONTENT_PREFS("settings/content_prefs"),
    APPEARANCE("settings/appearance"),
    PERFORMANCE("settings/performance"),
    LOCAL_MUSIC("settings/local_music"),
    STORAGE("settings/storage"),
    BACKUP_RESTORE("settings/backup_restore"),
    MISCELLANEOUS("settings/miscellaneous"),
    LANGUAGE("settings/language")
}

@Composable
fun SettingsDetailPageHost(
    page: SettingsPageRoute,
    settings: UserSettings,
    audioPipelineSnapshot: AudioPipelineSnapshot,
    storageStats: StorageStats,
    sleepTimerState: SleepTimerState,
    backupStatus: String?,
    viewModel: MainViewModel,
    onNavigatePage: (SettingsPageRoute) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenAudioPipeline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalArtworkPalette.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackupJson(uri) }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importBackupJson(uri) }

    val audioFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importLocalAudioUri(uri) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) viewModel.scanLocalLibrary() }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.handleDriveConsentIntent(res.data)
        }
    }

    val partyRelayState by viewModel.partyRelayState.collectAsState()
    val sourceActionStatus by viewModel.sourceActionStatus.collectAsState()
    val isScanningRemote by viewModel.isScanningRemote.collectAsState()
    val webDavTracks by viewModel.webDavTracks.collectAsState()
    val smbTracks by viewModel.smbTracks.collectAsState()

    when (page) {
        SettingsPageRoute.WIFI_QUALITY -> QualitySelectionPage(
            title = "On Wi-Fi",
            selected = settings.wifiAudioQuality,
            footer = "While on wi-fi",
            onSelect = viewModel::setWifiAudioQuality,
            modifier = modifier
        )

        SettingsPageRoute.MOBILE_QUALITY -> QualitySelectionPage(
            title = "On mobile data",
            selected = settings.mobileAudioQuality,
            footer = "While on mobile data",
            onSelect = viewModel::setMobileAudioQuality,
            modifier = modifier
        )

        SettingsPageRoute.DOWNLOAD_QUALITY -> QualitySelectionPage(
            title = "Download quality",
            selected = settings.downloadQuality,
            footer = "Applied to newly downloaded tracks and offline playlists.",
            onSelect = viewModel::setDownloadQuality,
            modifier = modifier
        )

        SettingsPageRoute.DOWNLOADS -> {
            SettingsPageScaffold(title = "Downloads", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Download,
                            title = "Download quality",
                            subtitle = settings.downloadQuality.label,
                            trailingLabel = qualityShortLabel(settings.downloadQuality),
                            onClick = { onNavigatePage(SettingsPageRoute.DOWNLOAD_QUALITY) }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Download over Wi-Fi only",
                            checked = settings.wifiOnlyDownloads,
                            onCheckedChange = viewModel::setWifiOnlyDownloads
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Export compatible downloads",
                            subtitle = "Copies completed offline audio into Music/VelvetAudio",
                            checked = settings.exportCompatibleDownloads,
                            onCheckedChange = viewModel::setExportCompatibleDownloads
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Keep playlists updated",
                            subtitle = "Auto-downloads newly added tracks in your offline playlists during sync",
                            checked = settings.keepPlaylistsUpdated,
                            onCheckedChange = viewModel::setKeepPlaylistsUpdated
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Download liked songs",
                            subtitle = "Downloads your Liked Music and every song you like from now on",
                            checked = settings.downloadLikedSongs,
                            onCheckedChange = viewModel::setDownloadLikedSongs
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Auto-cache offline lyrics",
                            subtitle = "Saves synced .lrc lyrics alongside downloaded songs for offline playback",
                            checked = settings.autoCacheOfflineLyrics,
                            onCheckedChange = viewModel::setAutoCacheOfflineLyrics
                        )
                    }
                }
            }
        }

        SettingsPageRoute.BIT_PERFECT -> {
            SettingsPageScaffold(
                title = "Bit-perfect output",
                footer = "Sends the track to the DAC unchanged. The equalizer, loudness normalization, crossfade, Automix, playback speed and VelvetAudio's volume are bypassed.",
                modifier = modifier
            ) {
                item {
                    GlassSettingsCard {
                        BitPerfectMode.entries.forEachIndexed { idx, mode ->
                            SettingsRadioOptionRow(
                                title = mode.title,
                                subtitle = mode.subtitle,
                                selected = settings.bitPerfectMode == mode,
                                onClick = { viewModel.setBitPerfectMode(mode) }
                            )
                            if (idx < BitPerfectMode.entries.lastIndex) SettingsDivider()
                        }
                    }
                }
            }
        }

        SettingsPageRoute.PLAYBACK -> {
            SettingsPageScaffold(title = "Playback", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.GraphicEq, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Output precision", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(
                                        text = "${audioPipelineSnapshot.transportMode} · ${audioPipelineSnapshot.deviceName} · ${audioPipelineSnapshot.sampleRatesKhz.firstOrNull() ?: "48 kHz"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.56f),
                                        maxLines = 2
                                    )
                                }
                            }
                            SettingsSegmentedControl(
                                options = listOf("16-bit PCM", "32-bit float"),
                                selectedIndex = if (settings.outputPrecision32Bit) 1 else 0,
                                onSelect = { idx -> viewModel.setOutputPrecision32Bit(idx == 1) }
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Prefer USB DAC",
                            subtitle = "Routes playback directly to connected USB DAC devices when available",
                            checked = settings.preferUsbDac,
                            onCheckedChange = viewModel::setPreferUsbDac
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Usb,
                            title = "Bit-perfect output",
                            subtitle = settings.bitPerfectMode.subtitle,
                            trailingLabel = if (settings.bitPerfectMode == BitPerfectMode.OFF) "Off" else settings.bitPerfectMode.title.substringBefore(" "),
                            onClick = { onNavigatePage(SettingsPageRoute.BIT_PERFECT) }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Memory,
                            title = "Inspect live Signal Path",
                            subtitle = "${audioPipelineSnapshot.bitDepthLabel} · ${audioPipelineSnapshot.sourceFormatLabel}",
                            onClick = onOpenAudioPipeline
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Loudness normalization",
                            subtitle = "Levels every track to the same -14 LUFS loudness target",
                            checked = settings.loudnessNormalization,
                            onCheckedChange = viewModel::setLoudnessNormalization
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Disable on Phone Speaker",
                            checked = settings.disableNormalizationOnSpeaker,
                            onCheckedChange = viewModel::setDisableNormalizationOnSpeaker
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Automix",
                            subtitle = "Matches tempo and smoothly blends transitions between tracks",
                            checked = settings.automixEnabled,
                            onCheckedChange = viewModel::setAutomixEnabled
                        )
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Automix performance", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                text = settings.automixPerformanceMode.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.56f)
                            )
                            SettingsSegmentedControl(
                                options = AutomixPerformanceMode.entries.map { it.label },
                                selectedIndex = settings.automixPerformanceMode.ordinal,
                                onSelect = { idx ->
                                    viewModel.setAutomixPerformanceMode(AutomixPerformanceMode.entries[idx])
                                }
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Art transition",
                            subtitle = "Smoothly crossfades cover art between tracks in Now Playing",
                            checked = settings.artTransitionEnabled,
                            onCheckedChange = viewModel::setArtTransitionEnabled
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Mini-player art transition",
                            subtitle = "Smoothly crossfades artwork inside the floating mini-player",
                            checked = settings.miniPlayerArtTransitionEnabled,
                            onCheckedChange = viewModel::setMiniPlayerArtTransitionEnabled
                        )
                        SettingsDivider()
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Crossfade duration", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(
                                    text = if (settings.crossfadeSeconds == 0) "Off" else "${settings.crossfadeSeconds}s",
                                    color = palette.primaryAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = settings.crossfadeSeconds.toFloat(),
                                onValueChange = { viewModel.setCrossfadeSeconds(it.roundToInt()) },
                                valueRange = 0f..12f,
                                steps = 11,
                                colors = SliderDefaults.colors(thumbColor = palette.primaryAccent, activeTrackColor = palette.primaryAccent)
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Speed,
                            title = "Skip silence",
                            subtitle = "Trim silent gaps between segments",
                            checked = settings.skipSilence,
                            onCheckedChange = viewModel::setSkipSilence
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Waves,
                            title = "Fade out before pausing",
                            subtitle = "Gradually lowers gain over a smooth pause ramp",
                            checked = settings.fadeOutBeforePausing,
                            onCheckedChange = viewModel::setFadeOutBeforePausing
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.SurroundSound,
                            title = "Spatial audio",
                            subtitle = "Widens stereo tracks for a more immersive soundstage",
                            checked = settings.spatialAtmosEnabled,
                            onCheckedChange = viewModel::setSpatialAtmosEnabled
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Tune,
                            title = "Equalizer",
                            subtitle = "10-band EQ, Harman presets, preamp, L/R balance & reverb",
                            onClick = onOpenEqualizer
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Audiotrack,
                            title = "Per-Device Audio Profiles",
                            subtitle = "Auto-switch saved EQ, Bass & Bit-Perfect mode per headset or DAC",
                            checked = settings.autoDeviceProfilesEnabled,
                            onCheckedChange = viewModel::setAutoDeviceProfilesEnabled
                        )
                    }
                }
            }
        }

        SettingsPageRoute.APPEARANCE -> {
            val fonts = listOf("Default", "Editorial", "Rounded", "Monospace")
            var showTranslationLangDialog by remember { mutableStateOf(false) }
            SettingsPageScaffold(title = "Appearance", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Palette, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Theme", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                            SettingsSegmentedControl(
                                options = AppThemeMode.entries.map { it.label },
                                selectedIndex = settings.appThemeMode.ordinal,
                                onSelect = { idx -> viewModel.setAppThemeMode(AppThemeMode.entries[idx]) }
                            )
                        }
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.FormatSize,
                            title = "Font",
                            subtitle = "Typography style used across VelvetAudio",
                            trailingLabel = settings.appFontStyle,
                            onClick = {
                                val next = fonts[(fonts.indexOf(settings.appFontStyle) + 1) % fonts.size]
                                viewModel.setAppFontStyle(next)
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Animation,
                            title = "Reduce animation",
                            subtitle = "Freezes the player's animated gradient and motion transitions",
                            checked = settings.reduceAnimation,
                            onCheckedChange = viewModel::setReduceAnimation
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.BlurOn,
                            title = "Reduce dynamic blur",
                            subtitle = "Swaps frosted glass for clean solid fills across the app",
                            checked = settings.reduceDynamicBlur,
                            onCheckedChange = viewModel::setReduceDynamicBlur
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Disable blend effects",
                            subtitle = "Shows player icons, text and accents in crisp white instead of artwork tint",
                            checked = settings.disableBlendEffects,
                            onCheckedChange = viewModel::setDisableBlendEffects
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Liquid Glass",
                            subtitle = "Real light-bending glass on floating navigation and player controls",
                            checked = settings.liquidGlassEnabled,
                            onCheckedChange = viewModel::setLiquidGlassEnabled
                        )
                        SettingsDivider()
                        val activeSeasonalVibe = remember { SeasonalSessionManager.currentSeasonalVibe() }
                        SettingsSwitchRow(
                            icon = Icons.Rounded.AcUnit,
                            title = "Seasonal effects",
                            subtitle = "Festive particles & seasonal mixes across Home (Active: ${activeSeasonalVibe.effectLabel})",
                            checked = settings.seasonalEffectsEnabled,
                            onCheckedChange = viewModel::setSeasonalEffectsEnabled
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Better Performance for Glass",
                            subtitle = "Use lighter frosted glass passes while scrolling",
                            checked = settings.lowPowerBackdrop,
                            onCheckedChange = viewModel::setLowPowerBackdrop
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.BlurOn,
                            title = "Progressive Blur",
                            subtitle = "Smooth top gradient blur strip behind floating navigation controls",
                            checked = settings.progressiveBlurEnabled,
                            onCheckedChange = viewModel::setProgressiveBlurEnabled
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Image,
                            title = "Full-screen cover art",
                            subtitle = "Expands the cover to the edges of the player instead of a framed sleeve",
                            checked = settings.fullScreenCoverArt,
                            onCheckedChange = viewModel::setFullScreenCoverArt
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Full-screen album/playlist cover",
                            subtitle = "Expands collection header artwork edge-to-edge on detail screens",
                            checked = settings.fullScreenCollectionCover,
                            onCheckedChange = viewModel::setFullScreenCollectionCover
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Timer,
                            title = "Show total duration",
                            subtitle = "Shows the song's full length instead of time remaining",
                            checked = settings.showTotalDuration,
                            onCheckedChange = viewModel::setShowTotalDuration
                        )
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Player theme", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                text = "Controls how artwork colors carry across Now Playing",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.56f)
                            )
                            SettingsSegmentedControl(
                                options = PlayerThemeStyle.entries.map { it.label },
                                selectedIndex = settings.playerThemeStyle.ordinal,
                                onSelect = { idx -> viewModel.setPlayerThemeStyle(PlayerThemeStyle.entries[idx]) }
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Animated cover art",
                            subtitle = "Plays Spotify Canvas videos, Apple Motion covers & video loops",
                            checked = settings.animatedCoverArt,
                            onCheckedChange = viewModel::setAnimatedCoverArt
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Play animated cover over cellular",
                            subtitle = "Allows looping Spotify Canvas & motion covers on metered mobile data",
                            checked = settings.canvasOverCellular,
                            onCheckedChange = viewModel::setCanvasOverCellular
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Prioritize Spotify Canvas",
                            subtitle = "Checks your connected Spotify Canvas before Apple Music, Tidal & Community covers",
                            checked = settings.prioritizeSpotifyCanvas,
                            onCheckedChange = viewModel::setPrioritizeSpotifyCanvas
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Disable Spotify Canvas",
                            subtitle = "Skips Spotify Canvas lookups and uses Apple Music, Tidal & Community covers only",
                            checked = settings.disableSpotifyCanvas,
                            onCheckedChange = viewModel::setDisableSpotifyCanvas
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = "Hide Lyrics Preview",
                            subtitle = "Hides the inline live lyric preview line on the main player screen",
                            checked = settings.hideLyricsPreview,
                            onCheckedChange = viewModel::setHideLyricsPreview
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Lyrics,
                            title = "Blur unfocused lyrics",
                            subtitle = "Softly blurs inactive lyric lines so focus stays on the current line",
                            checked = settings.blurUnfocusedLyrics,
                            onCheckedChange = viewModel::setBlurUnfocusedLyrics
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Translate,
                            title = "Romanized-only lyrics",
                            subtitle = "Shows only romanized text full size like standard lyrics when active",
                            checked = settings.romanizedOnlyLyrics,
                            onCheckedChange = viewModel::setRomanizedOnlyLyrics
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Translate,
                            title = "Translation target",
                            subtitle = translationLanguageName(settings.translationLanguageCode),
                            trailingLabel = if (settings.translationLanguageCode.isBlank()) "Auto" else settings.translationLanguageCode.uppercase(Locale.ROOT),
                            onClick = { showTranslationLangDialog = true }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Language,
                            title = "Lyrics & Romanization",
                            subtitle = "LRCLIB (Synced & Word-level) + On-demand Phonetic Romanizer",
                            onClick = {
                                Toast.makeText(context, "LRCLIB + Phonetic Romanizer active", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Home Widget (Compact)",
                            subtitle = "Pin the Liquid Glass Now Playing bar widget to your launcher",
                            trailingLabel = "Add",
                            onClick = {
                                val mgr = AppWidgetManager.getInstance(context)
                                val provider = ComponentName(context, VelvetAppWidgetProvider::class.java)
                                if (mgr.isRequestPinAppWidgetSupported) {
                                    mgr.requestPinAppWidget(provider, null, null)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Long-press your home screen -> Widgets -> VelvetAudio Compact",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Home Widget (Expanded Lyric Stage)",
                            subtitle = "Pin the 4x2 album art + live active lyric line widget",
                            trailingLabel = "Add",
                            onClick = {
                                val mgr = AppWidgetManager.getInstance(context)
                                val provider = ComponentName(context, VelvetExpandedWidgetProvider::class.java)
                                if (mgr.isRequestPinAppWidgetSupported) {
                                    mgr.requestPinAppWidget(provider, null, null)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Long-press your home screen -> Widgets -> VelvetAudio Lyric Stage",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Palette,
                            title = "Widget album tint",
                            subtitle = "Subtly tints the Expanded Lyric Stage widget using artwork accent",
                            checked = settings.widgetDynamicTint,
                            onCheckedChange = viewModel::setWidgetDynamicTint
                        )
                    }
                }
            }
            if (showTranslationLangDialog) {
                TranslationLanguagePickerDialog(
                    selectedCode = settings.translationLanguageCode,
                    onSelect = { code ->
                        viewModel.setTranslationLanguageCode(code)
                        showTranslationLangDialog = false
                    },
                    onDismiss = { showTranslationLangDialog = false }
                )
            }
        }

        SettingsPageRoute.STORAGE -> {
            val cacheLimitStops = listOf(128, 256, 512, 1024, 2048, 4096)
            var sliderIdx by remember(settings.songCacheLimitMb) {
                mutableFloatStateOf(cacheLimitStops.indexOfFirst { it >= settings.songCacheLimitMb }.coerceAtLeast(2).toFloat())
            }
            val selectedMb = cacheLimitStops[sliderIdx.roundToInt().coerceIn(0, cacheLimitStops.lastIndex)]
            val limitLabel = when {
                selectedMb >= 4096 -> "Unlimited"
                selectedMb >= 1024 -> "${selectedMb / 1024} GB"
                else -> "$selectedMb MB"
            }

            SettingsPageScaffold(title = "Storage", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Show cached songs folder",
                            subtitle = "Adds a Cached songs shortcut card inside Library",
                            checked = settings.showCachedSongsFolder,
                            onCheckedChange = viewModel::setShowCachedSongsFolder
                        )
                        SettingsDivider()
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Storage, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text("Cache size limit", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                        Text(
                                            text = "Automatically prunes oldest cached artwork & stream temp files above limit",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.54f)
                                        )
                                    }
                                }
                                Text(limitLabel, color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = sliderIdx,
                                onValueChange = { sliderIdx = it },
                                onValueChangeFinished = {
                                    viewModel.setSongCacheLimitMb(cacheLimitStops[sliderIdx.roundToInt().coerceIn(0, cacheLimitStops.lastIndex)])
                                },
                                valueRange = 0f..(cacheLimitStops.lastIndex.toFloat()),
                                steps = cacheLimitStops.size - 2,
                                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
                            )
                        }
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.DeleteOutline,
                            title = "Clear all downloads",
                            subtitle = "Frees ${formatBytesMb(storageStats.downloadsBytes)} of saved offline audio",
                            onClick = {
                                viewModel.clearAllDownloads()
                                Toast.makeText(context, "Downloaded songs cleared", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.DeleteOutline,
                            title = "Clear image & stream cache",
                            subtitle = "Frees ${formatBytesMb(storageStats.cacheBytes)} used by artwork & cached streams",
                            onClick = {
                                viewModel.clearStreamAndImageCache()
                                Toast.makeText(context, "Image & stream cache cleared", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.DeleteOutline,
                            title = "Clear lyrics cache",
                            subtitle = "Removes locally stored synced LRC lyrics",
                            onClick = {
                                viewModel.clearLyricsCache()
                                Toast.makeText(context, "Lyrics cache cleared", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }

        SettingsPageRoute.CONTENT_PREFS -> {
            val regions = listOf("US", "IN", "GB", "JP", "KR", "DE", "BR", "CA")
            val langs = listOf("en" to "English", "hi" to "Hindi", "ml" to "Malayalam", "ta" to "Tamil", "ja" to "Japanese", "ko" to "Korean")
            SettingsPageScaffold(title = "Content Preferences", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Videocam,
                            title = "Prefer music-only version",
                            subtitle = "Plays official audio versions instead of switching into Music Video mode",
                            checked = settings.preferMusicOnlyVersion,
                            onCheckedChange = viewModel::setPreferMusicOnlyVersion
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = "Hide Recents",
                            checked = settings.hideRecents,
                            onCheckedChange = viewModel::setHideRecents
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = "Hide videos from Home",
                            subtitle = "Filters music videos out of Home shelves while keeping them in Search",
                            checked = settings.hideVideosFromHome,
                            onCheckedChange = viewModel::setHideVideosFromHome
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Hide Top Picks for You",
                            checked = settings.hideTopPicksForYou,
                            onCheckedChange = viewModel::setHideTopPicksForYou
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.StarOutline,
                            title = "Hide Find Your Mood",
                            checked = settings.hideFindYourMood,
                            onCheckedChange = viewModel::setHideFindYourMood
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Image,
                            title = "Square video thumbnails",
                            subtitle = "When off, music videos display as 16:9 widescreen thumbnails in discovery carousels",
                            checked = settings.squareVideoThumbnails,
                            onCheckedChange = viewModel::setSquareVideoThumbnails
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Hide Explicit Content",
                            checked = settings.hideExplicitContent,
                            onCheckedChange = viewModel::setHideExplicitContent
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Auto-fill Similar Up-Next Radio",
                            checked = settings.autoRadioQueue,
                            onCheckedChange = viewModel::setAutoRadioQueue
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Language,
                            title = "Content Region",
                            trailingLabel = settings.contentRegionCode,
                            onClick = {
                                val next = regions[(regions.indexOf(settings.contentRegionCode) + 1) % regions.size]
                                viewModel.setContentRegion(next)
                            }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Translate,
                            title = "Catalog Language",
                            trailingLabel = langs.firstOrNull { it.first == settings.contentLanguageCode }?.second ?: settings.contentLanguageCode,
                            onClick = {
                                val idx = langs.indexOfFirst { it.first == settings.contentLanguageCode }
                                val next = langs[(idx + 1) % langs.size].first
                                viewModel.setContentLanguage(next)
                            }
                        )
                    }
                }
            }
        }

        SettingsPageRoute.PERFORMANCE -> {
            val rates = listOf(60, 90, 120)
            val rateIdx = rates.indexOf(settings.refreshRateHz).coerceAtLeast(2)
            SettingsPageScaffold(title = "Performance", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Speed,
                            title = "High performance mode",
                            subtitle = "120 Hz requested. Android may lower it when needed.",
                            checked = settings.highPerformanceMode,
                            onCheckedChange = viewModel::setHighPerformanceMode
                        )
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Timer, null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Refresh rate", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                            SettingsSegmentedControl(
                                options = rates.map { "$it Hz" },
                                selectedIndex = rateIdx,
                                onSelect = { idx -> viewModel.setRefreshRateHz(rates[idx]) }
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Prefetch Next Track",
                            subtitle = "Pre-resolves the next queue stream before current song finishes",
                            checked = settings.prefetchNextTrack,
                            onCheckedChange = viewModel::setPrefetchNextTrack
                        )
                    }
                }
            }
        }

        SettingsPageRoute.BACKUP_RESTORE -> {
            var showDriveDialog by remember { mutableStateOf(false) }
            val driveSubtitle = remember(
                settings.driveBackupAccount,
                settings.driveBackupFrequency,
                settings.lastDriveBackupAt
            ) {
                val acct = settings.driveBackupAccount
                if (acct.isNullOrBlank()) {
                    "Connect Google Drive AppData sync for automatic backups"
                } else {
                    val lastText = if (settings.lastDriveBackupAt > 0L) {
                        "Last: " + DateUtils.getRelativeTimeSpanString(
                            settings.lastDriveBackupAt,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS
                        )
                    } else {
                        "Not backed up yet"
                    }
                    "$acct · $lastText"
                }
            }
            SettingsPageScaffold(title = "Backup and Restore", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Assessment,
                            title = "Replay",
                            subtitle = "Your top songs, artists, and listening insights",
                            onClick = onOpenInsights
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Tag,
                            title = "Work out genres",
                            subtitle = "Enriches Insights artist charts with iTunes & MusicBrainz genres",
                            checked = settings.workOutGenresEnabled,
                            onCheckedChange = viewModel::setWorkOutGenresEnabled
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Cloud,
                            title = "Google Drive backup",
                            subtitle = driveSubtitle,
                            trailingLabel = if (settings.driveBackupAccount != null) settings.driveBackupFrequency.label else "Off",
                            onClick = { showDriveDialog = true }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.FileUpload,
                            title = "Export data",
                            subtitle = "Saves playlists, liked songs & play history as a JSON file",
                            onClick = { exportLauncher.launch("velvetaudio_backup.json") }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.FileDownload,
                            title = "Import data",
                            subtitle = "Restores playlists and listening history from a VelvetAudio backup",
                            onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) }
                        )
                    }
                    if (!backupStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = backupStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.primaryAccent,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
            if (showDriveDialog) {
                GoogleDriveBackupDialog(
                    settings = settings,
                    backupStatus = backupStatus,
                    onBackupNow = {
                        viewModel.connectOrSyncGoogleDrive(restoreInstead = false) { pendingIntent ->
                            driveConsentLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                        }
                    },
                    onRestoreFromDrive = {
                        viewModel.connectOrSyncGoogleDrive(restoreInstead = true) { pendingIntent ->
                            driveConsentLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                        }
                    },
                    onFrequencyChange = viewModel::setDriveBackupFrequency,
                    onOverCellularChange = viewModel::setDriveBackupOverCellular,
                    onDisconnect = viewModel::disconnectGoogleDrive,
                    onDismiss = { showDriveDialog = false }
                )
            }
        }

        SettingsPageRoute.LANGUAGE -> {
            var showLangPicker by remember { mutableStateOf(false) }
            val appLanguages = listOf(
                "English", "Spanish", "French", "German", "Polish",
                "Portuguese", "Indonesian", "Hindi", "Malayalam", "Tamil"
            )
            SettingsPageScaffold(title = "Language", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Language,
                            title = "Catalog & App language",
                            subtitle = "${settings.appLanguage} · Synced with music feed localization",
                            onClick = { showLangPicker = true }
                        )
                    }
                }
            }
            if (showLangPicker) {
                AlertDialog(
                    onDismissRequest = { showLangPicker = false },
                    containerColor = Color(0xFF15131B),
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text("Catalog & App language", style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Choose the localization used by VelvetAudio feeds.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.65f),
                                textAlign = TextAlign.Center
                            )
                        }
                    },
                    text = {
                        Column {
                            appLanguages.forEachIndexed { idx, lang ->
                                SettingsRadioOptionRow(
                                    title = lang,
                                    selected = settings.appLanguage == lang,
                                    onClick = {
                                        viewModel.setAppLanguage(lang)
                                        showLangPicker = false
                                    }
                                )
                                if (idx < appLanguages.lastIndex) SettingsDivider()
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showLangPicker = false }) { Text("Close") }
                    }
                )
            }
        }

        SettingsPageRoute.MISCELLANEOUS -> {
            var showLogViewer by remember { mutableStateOf(false) }
            var logBytes by remember { mutableStateOf(AppLogger.getTotalLogBytes()) }
            val isCheckingForUpdate by viewModel.isCheckingForUpdate.collectAsState()
            val updateCheckStatus by viewModel.updateCheckStatus.collectAsState()
            SettingsPageScaffold(title = "Miscellaneous", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Sync,
                            title = "Auto-check GitHub updates",
                            subtitle = "Checks for new VelvetAudio releases when opening the app",
                            checked = settings.autoCheckUpdatesEnabled,
                            onCheckedChange = viewModel::setAutoCheckUpdatesEnabled
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Download,
                            title = if (isCheckingForUpdate) "Checking GitHub releases..." else "Check for updates",
                            subtitle = updateCheckStatus ?: "Current version v${BuildConfig.VERSION_NAME}",
                            trailingLabel = "v${BuildConfig.VERSION_NAME}",
                            onClick = { viewModel.checkForUpdates(manual = true) }
                        )
                    }
                }
                item {
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.SwipeRight,
                            title = "Play next on swipe",
                            subtitle = "Swiping right on any song row inserts it right after Now Playing",
                            checked = settings.playNextOnSwipe,
                            onCheckedChange = viewModel::setPlayNextOnSwipe
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Repeat,
                            title = "Don't repeat songs in current session",
                            subtitle = "AutoPlay skips tracks already played or queued this session",
                            checked = settings.dontRepeatInSession,
                            onCheckedChange = viewModel::setDontRepeatInSession
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.PowerSettingsNew,
                            title = "Stop music on close from recents",
                            subtitle = "Stops background service when swiped away from recent apps",
                            checked = settings.stopMusicOnCloseFromRecents,
                            onCheckedChange = viewModel::setStopMusicOnCloseFromRecents
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Hide volume bar",
                            subtitle = "Removes the volume slider from the main player",
                            checked = settings.hideVolumeBar,
                            onCheckedChange = viewModel::setHideVolumeBar
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Group,
                            title = "Show Listen Together button",
                            subtitle = "Displays Listen Together party button on the player dock",
                            checked = settings.showListenTogetherButton,
                            onCheckedChange = viewModel::setShowListenTogetherButton
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Hide status bar in player",
                            subtitle = "Hides the system clock & status bar while main player is open",
                            checked = settings.hideStatusBarInPlayer,
                            onCheckedChange = viewModel::setHideStatusBarInPlayer
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.History,
                            title = "Show queue history",
                            subtitle = "Shows previously played tracks above Now Playing in queue",
                            checked = settings.showQueueHistory,
                            onCheckedChange = viewModel::setShowQueueHistory
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Smart audio alignment",
                            subtitle = "Cross-correlates waveforms when switching between audio & video",
                            checked = settings.smartAudioAlignment,
                            onCheckedChange = viewModel::setSmartAudioAlignment
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = "Hide Song Status",
                            subtitle = "Hides route and stream format info in the main player",
                            checked = settings.hideSongStatus,
                            onCheckedChange = viewModel::setHideSongStatus
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.MusicNote,
                            title = "Best Part button",
                            subtitle = "Button on artwork that skips to the song's chorus hook",
                            checked = settings.bestPartButton,
                            onCheckedChange = viewModel::setBestPartButton
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Memory,
                            title = "Show stats for nerds",
                            subtitle = "Codec, bitrate and sample rate telemetry badge on the player",
                            checked = settings.showStatsForNerds,
                            onCheckedChange = viewModel::setShowStatsForNerds
                        )
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("App icon", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconVariant.entries.forEach { variant ->
                                    val selected = settings.appIconVariant == variant
                                    val bg = when (variant) {
                                        AppIconVariant.DEFAULT -> Color(0xFFFB2D52)
                                        AppIconVariant.MONOCHROME -> Color(0xFFF3F3F6)
                                        AppIconVariant.LIQUID_GLASS -> Color(0xFFCD334E)
                                        AppIconVariant.LIQUID_GLASS_DARK -> Color(0xFF1A161E)
                                    }
                                    val iconTint = when (variant) {
                                        AppIconVariant.MONOCHROME -> Color(0xFF111116)
                                        AppIconVariant.LIQUID_GLASS_DARK -> Color(0xFFD93B58)
                                        else -> Color.White
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                viewModel.setAppIconVariant(variant)
                                                Toast.makeText(context, "Launcher icon set to ${variant.label}", Toast.LENGTH_SHORT).show()
                                            },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(bg)
                                                .border(
                                                    width = if (selected) 2.dp else 1.dp,
                                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(14.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Waves, contentDescription = variant.label, tint = iconTint, modifier = Modifier.size(28.dp))
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = variant.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.54f),
                                            maxLines = 2,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Bedtime,
                            title = "Sleep Timer",
                            trailingLabel = when {
                                !sleepTimerState.active -> "Off"
                                sleepTimerState.stopAtEndOfTrack -> "Track End"
                                else -> "${(sleepTimerState.remainingMs / 60_000L).coerceAtLeast(1)}m"
                            },
                            onClick = {
                                val nextMin = if (sleepTimerState.active) null else 30
                                viewModel.setSleepTimer(nextMin, false)
                            }
                        )
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "DIAGNOSTICS & AUTO-SAVED LOGS",
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    GlassSettingsCard {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.BugReport,
                            title = "Auto-save app logs",
                            subtitle = "Writes playback, network and crash diagnostics to ${AppLogger.getLogPathDisplay()}",
                            checked = settings.appLoggingEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setAppLoggingEnabled(enabled)
                                logBytes = AppLogger.getTotalLogBytes()
                            }
                        )
                        SettingsDivider()
                        val sizeText = when {
                            logBytes <= 0L -> "Empty"
                            logBytes < 1024L -> "$logBytes B"
                            else -> "${(logBytes / 1024L).coerceAtLeast(1L)} KB"
                        }
                        SettingsChevronRow(
                            icon = Icons.Rounded.Description,
                            title = "View or share saved log",
                            subtitle = "Inspect the auto-saved log file or share it for troubleshooting",
                            trailingLabel = sizeText,
                            onClick = {
                                logBytes = AppLogger.getTotalLogBytes()
                                showLogViewer = true
                            }
                        )
                    }
                }
            }

            if (showLogViewer) {
                AppLogViewerDialog(
                    onDismiss = {
                        logBytes = AppLogger.getTotalLogBytes()
                        showLogViewer = false
                    },
                    onLogsCleared = {
                        logBytes = 0L
                    }
                )
            }
        }

        SettingsPageRoute.LOCAL_MUSIC -> {
            val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            SettingsPageScaffold(title = "Local Music", modifier = modifier) {
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Sync,
                            title = "Scan device audio folders",
                            subtitle = "Detects FLAC, WAV, ALAC, M4A and MP3 tracks",
                            onClick = { audioPermissionLauncher.launch(audioPermission) }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Audiotrack,
                            title = "Open single audio file",
                            subtitle = "Import audio directly via system document picker",
                            onClick = { audioFilePicker.launch(arrayOf("audio/*")) }
                        )
                        SettingsDivider()
                        listOf(5, 10, 30, 60).forEachIndexed { idx, sec ->
                            SettingsRadioOptionRow(
                                title = "Ignore clips shorter than ${sec}s",
                                selected = settings.minLocalDurationSeconds == sec,
                                onClick = { viewModel.setMinLocalDurationSeconds(sec) }
                            )
                            if (idx < 3) SettingsDivider()
                        }
                    }
                }
            }
        }

        SettingsPageRoute.LISTEN_TOGETHER -> {
            var showJoinDialog by remember { mutableStateOf(false) }
            var showRelayServerDialog by remember { mutableStateOf(false) }
            var joinInput by remember { mutableStateOf("") }
            var generatedCode by remember { mutableStateOf<String?>(null) }

            SettingsPageScaffold(
                title = "Listen together",
                footer = "Share an offline VELVET-JAM code or connect a WebSocket party relay server for live synchronized playback.",
                modifier = modifier
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (settings.isYtConnected && !settings.ytAccountAvatarUrl.isNullOrBlank()) {
                                ArtworkThumbnail(
                                    artworkUrl = settings.ytAccountAvatarUrl,
                                    contentDescription = "Host Avatar",
                                    isCircular = true,
                                    decodeSizePx = 220,
                                    modifier = Modifier.size(88.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.AccountCircle, null, tint = Color.White, modifier = Modifier.size(84.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = "Start a party",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Generate a VelvetAudio Queue Party code or live relay room so everyone hears the exact same lineup.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                        Button(
                            onClick = {
                                viewModel.createPartyWithRelayOrCode { code, isRelay ->
                                    if (code.isNotBlank()) {
                                        generatedCode = code
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("VelvetAudio Party Code", code))
                                        Toast.makeText(
                                            context,
                                            if (isRelay) "Live relay party $code copied" else "Party code copied to clipboard",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        Toast.makeText(context, "Start a song first to create a party code", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Text("Create a party", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = { showJoinDialog = true }) {
                            Text("Join existing", color = Color.White.copy(alpha = 0.72f), fontSize = 15.sp)
                        }
                        if (!generatedCode.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (partyRelayState.connected) "Live relay active: $generatedCode" else "Party code copied · Share via any chat app",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.primaryAccent
                            )
                        }
                        if (partyRelayState.connected || !partyRelayState.partyCode.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = viewModel::leaveRemoteParty) {
                                Text("Leave relay party (${partyRelayState.partyCode.orEmpty()})", color = Color.White)
                            }
                        }
                    }
                }
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Dns,
                            title = "Use your own server",
                            subtitle = if (settings.customPartyServerUrl.isBlank()) {
                                "Built-in Velvet-Jam queue codes · ${partyRelayState.lastStatus}"
                            } else {
                                "${settings.customPartyServerUrl} · ${partyRelayState.lastStatus}"
                            },
                            trailingLabel = partyRelayState.latencyMs?.let { "${it}ms" }
                                ?: if (settings.customPartyServerUrl.isBlank()) "Default" else "Custom",
                            onClick = { showRelayServerDialog = true }
                        )
                    }
                }
            }

            if (showJoinDialog) {
                AlertDialog(
                    onDismissRequest = { showJoinDialog = false },
                    containerColor = Color(0xFF15131B),
                    title = { Text("Join Party", color = Color.White) },
                    text = {
                        OutlinedTextField(
                            value = joinInput,
                            onValueChange = { joinInput = it },
                            label = { Text("VELVET-JAM-... or relay code") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.joinPartyWithRelayOrCode(joinInput) { ok, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (ok) showJoinDialog = false
                            }
                        }) { Text("Join") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showJoinDialog = false }) { Text("Cancel") }
                    }
                )
            }
            if (showRelayServerDialog) {
                CustomRelayServerDialog(
                    currentUrl = settings.customPartyServerUrl,
                    onProbe = { url, cb -> viewModel.probeCustomPartyServer(url, cb) },
                    onSave = { url, cb -> viewModel.saveCustomPartyServerUrl(url, cb) },
                    onDismiss = { showRelayServerDialog = false }
                )
            }
        }

        SettingsPageRoute.SOURCES -> {
            var showAddAddonDialog by remember { mutableStateOf(false) }
            var editingAddon by remember { mutableStateOf<AddonSourceConfig?>(null) }
            var showWebDavDialog by remember { mutableStateOf(false) }
            var showSmbDialog by remember { mutableStateOf(false) }

            SettingsPageScaffold(
                title = "Sources",
                footer = "VelvetAudio routes playback across YouTube Music, JioSaavn, custom addons, WebDAV, and SMB shares according to your source priority.",
                modifier = modifier
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ACTIVE STREAM SOURCES",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GlassSettingsCard {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.GraphicEq,
                                title = "Direct Source Stream",
                                subtitle = "Use high-bitrate native client extraction before extractor fallbacks",
                                checked = settings.directSourceStream,
                                onCheckedChange = viewModel::setDirectSourceStream
                            )
                            SettingsDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.MusicNote,
                                title = "JioSaavn",
                                subtitle = "Up to 320 kbps AAC streams when duration matches track tolerance",
                                checked = settings.jiosaavnSourceEnabled,
                                onCheckedChange = viewModel::setJiosaavnSourceEnabled
                            )
                            SettingsDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.PlayCircleOutline, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(23.dp))
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("YouTube Music", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text("Opus / AAC · Full catalogue · Up-Next Radio", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.54f))
                                }
                                Text("Always on", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.52f))
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ADDONS & MATCHING",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GlassSettingsCard {
                            settings.addons.forEach { addon ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { editingAddon = addon }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Extension, null, tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = addon.name.ifBlank { addon.baseUrl },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(addon.baseUrl)
                                                if (!addon.pickedQuality.isNullOrBlank()) {
                                                    append(" · Quality: ").append(addon.pickedQuality)
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.54f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Switch(
                                        checked = addon.enabled,
                                        onCheckedChange = { viewModel.toggleAddonEnabled(addon.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFF22C55E),
                                            uncheckedThumbColor = Color.White.copy(alpha = 0.78f),
                                            uncheckedTrackColor = Color.White.copy(alpha = 0.16f)
                                        )
                                    )
                                }
                                SettingsDivider()
                            }
                            SettingsChevronRow(
                                icon = Icons.Rounded.Extension,
                                title = "Add an addon",
                                subtitle = "Connect a compatible manifest/search/stream HTTP source",
                                onClick = { showAddAddonDialog = true }
                            )
                            SettingsDivider()
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Track length tolerance", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(
                                        text = "±${settings.trackLengthToleranceSeconds}s",
                                        color = palette.primaryAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "Max duration difference when matching alternate source streams",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.54f)
                                )
                                Slider(
                                    value = settings.trackLengthToleranceSeconds.toFloat(),
                                    onValueChange = { viewModel.setTrackLengthToleranceSeconds(it.roundToInt()) },
                                    valueRange = 2f..20f,
                                    steps = 17,
                                    colors = SliderDefaults.colors(thumbColor = palette.primaryAccent, activeTrackColor = palette.primaryAccent)
                                )
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "NETWORK SHARES (WEBDAV & SMB)",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GlassSettingsCard {
                            SettingsChevronRow(
                                icon = Icons.Rounded.Cloud,
                                title = "WebDAV",
                                subtitle = if (settings.webDavEnabled && settings.webDavUrl.isNotBlank()) {
                                    "${settings.webDavUrl} · ${webDavTracks.size} tracks"
                                } else {
                                    "Connect Nextcloud, ownCloud, or any HTTP WebDAV audio folder"
                                },
                                trailingLabel = if (settings.webDavEnabled) "On" else "Off",
                                onClick = { showWebDavDialog = true }
                            )
                            SettingsDivider()
                            SettingsChevronRow(
                                icon = Icons.Rounded.Storage,
                                title = "SMB share",
                                subtitle = if (settings.smbEnabled && settings.smbHost.isNotBlank()) {
                                    "smb://${settings.smbHost}/${settings.smbShare} · ${smbTracks.size} tracks"
                                } else {
                                    "Stream FLAC, ALAC, or MP3 directly over SMB2/3 from a NAS or PC"
                                },
                                trailingLabel = if (settings.smbEnabled) "On" else "Off",
                                onClick = { showSmbDialog = true }
                            )
                        }
                        if (!sourceActionStatus.isNullOrBlank()) {
                            Text(
                                text = sourceActionStatus.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.primaryAccent,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "RESOLUTION PRIORITY",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GlassSettingsCard {
                            SourceOrderMode.entries.forEachIndexed { idx, mode ->
                                SettingsRadioOptionRow(
                                    title = mode.label,
                                    subtitle = mode.description,
                                    selected = settings.sourceOrderMode == mode,
                                    onClick = { viewModel.setSourceOrderMode(mode) }
                                )
                                if (idx < SourceOrderMode.entries.lastIndex) SettingsDivider()
                            }
                        }
                    }
                }
            }
            if (showAddAddonDialog) {
                AddAddonDialog(
                    onConnect = { url, cb -> viewModel.addOrTestAddon(url, cb) },
                    onDismiss = { showAddAddonDialog = false }
                )
            }
            editingAddon?.let { target ->
                AddonQualityDialog(
                    addon = target,
                    fetchManifest = { url -> viewModel.fetchAddonManifest(url) },
                    onPickQuality = { quality ->
                        viewModel.setAddonQuality(target.id, quality)
                        editingAddon = null
                    },
                    onRemove = {
                        viewModel.removeAddon(target.id)
                        editingAddon = null
                    },
                    onDismiss = { editingAddon = null }
                )
            }
            if (showWebDavDialog) {
                WebDavConfigDialog(
                    settings = settings,
                    isScanning = isScanningRemote,
                    onScanNow = viewModel::scanWebDavLibrary,
                    onSaveAndTest = { enabled, url, user, pass, cb ->
                        viewModel.saveAndTestWebDav(enabled, url, user, pass, cb)
                    },
                    onDismiss = { showWebDavDialog = false }
                )
            }
            if (showSmbDialog) {
                SmbConfigDialog(
                    settings = settings,
                    isScanning = isScanningRemote,
                    onScanNow = viewModel::scanSmbLibrary,
                    onSaveAndTest = { enabled, host, share, path, user, pass, cb ->
                        viewModel.saveAndTestSmb(enabled, host, share, path, user, pass, cb)
                    },
                    onDismiss = { showSmbDialog = false }
                )
            }
        }
    }
}

@Composable
private fun QualitySelectionPage(
    title: String,
    selected: AudioQualityPreference,
    footer: String,
    onSelect: (AudioQualityPreference) -> Unit,
    modifier: Modifier = Modifier
) {
    val tiers = listOf(
        Triple(AudioQualityPreference.LOSSLESS, "Lossless", "Prefers local FLAC/hi-res & highest available catalog stream · 300+ MB/hr"),
        Triple(AudioQualityPreference.HIGH, "High", "Best catalog quality up to 320 kbps · 144 MB/hr"),
        Triple(AudioQualityPreference.MEDIUM, "Medium", "Best balanced · ~171 kbps Opus · 77 MB/hr"),
        Triple(AudioQualityPreference.LOW, "Low", "~64 kbps · smallest download · 29 MB/hr")
    )
    SettingsPageScaffold(title = title, footer = footer, modifier = modifier) {
        item {
            GlassSettingsCard {
                tiers.forEachIndexed { idx, (pref, label, desc) ->
                    SettingsRadioOptionRow(
                        title = label,
                        subtitle = desc,
                        selected = selected == pref,
                        onClick = { onSelect(pref) }
                    )
                    if (idx < tiers.lastIndex) SettingsDivider()
                }
            }
        }
    }
}

@Composable
fun SwitchAccountPopup(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(26.dp),
            clearGlass = true,
            tintAlpha = 0.56f,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp)
            ) {
                Text(
                    text = "Switch account",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = settings.ytAccountHandle ?: "YouTube Music guest mode",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.56f),
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onManageAccounts()
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (settings.isYtConnected && !settings.ytAccountAvatarUrl.isNullOrBlank()) {
                        ArtworkThumbnail(
                            artworkUrl = settings.ytAccountAvatarUrl,
                            contentDescription = "Profile",
                            isCircular = true,
                            decodeSizePx = 128,
                            modifier = Modifier.size(38.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.AccountCircle, null, tint = Color.White, modifier = Modifier.size(38.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.isYtConnected) settings.ytAccountName ?: "Connected Account" else "Guest Session",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (settings.isYtConnected) settings.ytAccountHandle ?: "Synced with YouTube Music" else "Tap Add account to sync library",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (settings.isYtConnected) {
                        Icon(Icons.Rounded.Check, contentDescription = "Active", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                PopupActionRow(Icons.Rounded.Add, "Add account") {
                    onDismiss()
                    onAddAccount()
                }
                PopupActionRow(Icons.Rounded.Close, "Manage accounts") {
                    onDismiss()
                    onManageAccounts()
                }
                PopupActionRow(Icons.Rounded.Settings, "Settings") {
                    onDismiss()
                    onOpenSettings()
                }
            }
        }
    }
}

@Composable
private fun PopupActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
fun SettingsPageScaffold(
    title: String,
    footer: String? = null,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding(),
        contentPadding = PaddingValues(top = 62.dp, bottom = 190.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 31.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        content()
        if (!footer.isNullOrBlank()) {
            item {
                Text(
                    text = footer,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.54f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
fun GlassSettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF141319).copy(alpha = 0.90f),
        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.07f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
fun SettingsSwitchRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.90f), modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                color = Color.White
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = Color.White.copy(alpha = 0.54f)
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF22C55E),
                uncheckedThumbColor = Color.White.copy(alpha = 0.78f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}

@Composable
fun SettingsRadioOptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                color = Color.White
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = Color.White.copy(alpha = 0.54f)
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun SettingsSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable { onSelect(idx) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.68f),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsChevronRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    inUseBadge: Boolean = false,
    trailingLabel: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(23.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                    color = Color.White
                )
                if (inUseBadge) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "IN USE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = Color.White.copy(alpha = 0.54f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingLabel.isNullOrBlank()) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.56f),
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.42f)
        )
    }
}

private fun qualityShortLabel(pref: AudioQualityPreference): String = when (pref) {
    AudioQualityPreference.LOSSLESS -> "Lossless"
    AudioQualityPreference.AUTO -> "Auto"
    AudioQualityPreference.HIGH -> "High"
    AudioQualityPreference.MEDIUM -> "Medium"
    AudioQualityPreference.LOW -> "Low"
}

private fun formatBytesMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format("%.2f GB", mb / 1024.0) else String.format("%.1f MB", mb)
}

@Composable
private fun TranslationLanguagePickerDialog(
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) TRANSLATION_LANGUAGES
        else TRANSLATION_LANGUAGES.filter {
            it.fallbackName.lowercase(Locale.ROOT).contains(q) ||
                it.code.lowercase(Locale.ROOT).contains(q)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("Translation target", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Search language") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    item {
                        SettingsRadioOptionRow(
                            title = "Follow app language",
                            selected = selectedCode.isBlank(),
                            onClick = { onSelect("") }
                        )
                        SettingsDivider()
                    }
                    itemsIndexed(filtered, key = { idx, lang -> "lang_${idx}_${lang.code}" }) { _, lang ->
                        SettingsRadioOptionRow(
                            title = translationLanguageName(lang.code),
                            subtitle = lang.code,
                            selected = selectedCode.equals(lang.code, ignoreCase = true),
                            onClick = { onSelect(lang.code) }
                        )
                        SettingsDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun GoogleDriveBackupDialog(
    settings: UserSettings,
    backupStatus: String?,
    onBackupNow: () -> Unit,
    onRestoreFromDrive: () -> Unit,
    onFrequencyChange: (DriveBackupFrequency) -> Unit,
    onOverCellularChange: (Boolean) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("Google Drive backup", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = settings.driveBackupAccount?.let { "Signed in as $it" }
                        ?: "Stores an encrypted gzipped backup of your library, playlists, and history in Google Drive AppData.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Text("Backup schedule", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
                SettingsSegmentedControl(
                    options = DriveBackupFrequency.entries.map { it.label },
                    selectedIndex = settings.driveBackupFrequency.ordinal,
                    onSelect = { idx -> onFrequencyChange(DriveBackupFrequency.entries[idx]) }
                )
                SettingsSwitchRow(
                    title = "Back up over mobile data",
                    checked = settings.driveBackupOverCellular,
                    onCheckedChange = onOverCellularChange
                )
                if (!backupStatus.isNullOrBlank()) {
                    Text(backupStatus, style = MaterialTheme.typography.bodySmall, color = LocalArtworkPalette.current.primaryAccent)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onBackupNow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (settings.driveBackupAccount == null) "Connect & Backup" else "Back up now")
                    }
                    OutlinedButton(
                        onClick = onRestoreFromDrive,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restore", color = Color.White)
                    }
                }
                if (settings.driveBackupAccount != null) {
                    TextButton(
                        onClick = {
                            onDisconnect()
                            Toast.makeText(context, "Google Drive disconnected", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Disconnect Drive account", color = Color(0xFFF87171))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun AddAddonDialog(
    onConnect: (String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    var isTesting by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("Add an addon", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter an addon server base URL exposing /manifest.json, /search, and /stream/{id}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Addon URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isTesting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Testing manifest...", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    }
                }
                if (!statusMsg.isNullOrBlank()) {
                    Text(statusMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = LocalArtworkPalette.current.primaryAccent)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isTesting && urlInput.isNotBlank(),
                onClick = {
                    isTesting = true
                    statusMsg = null
                    onConnect(urlInput) { ok, msg ->
                        isTesting = false
                        statusMsg = msg
                        if (ok) onDismiss()
                    }
                }
            ) { Text("Connect") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddonQualityDialog(
    addon: AddonSourceConfig,
    fetchManifest: suspend (String) -> Result<AddonManifest>,
    onPickQuality: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var manifest by remember { mutableStateOf<AddonManifest?>(null) }
    var loading by remember { mutableStateOf(true) }

    androidx.compose.runtime.LaunchedEffect(addon.baseUrl) {
        loading = true
        manifest = fetchManifest(addon.baseUrl).getOrNull()
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text(addon.name.ifBlank { "Addon options" }, color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(addon.baseUrl, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Fetching addon manifest...", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    }
                } else {
                    val options = manifest?.qualityOptions.orEmpty()
                    if (options.isEmpty()) {
                        Text(
                            text = "This addon uses default quality selection.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    } else {
                        options.forEach { (value, label) ->
                            SettingsRadioOptionRow(
                                title = label,
                                selected = addon.pickedQuality == value,
                                onClick = { onPickQuality(value) }
                            )
                            SettingsDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRemove) { Text("Remove", color = Color(0xFFF87171)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun WebDavConfigDialog(
    settings: UserSettings,
    isScanning: Boolean,
    onScanNow: () -> Unit,
    onSaveAndTest: (Boolean, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember { mutableStateOf(settings.webDavEnabled) }
    var url by remember { mutableStateOf(settings.webDavUrl) }
    var username by remember { mutableStateOf(settings.webDavUsername) }
    var password by remember { mutableStateOf(settings.webDavPassword) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("WebDAV server", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsSwitchRow(title = "Enable WebDAV library", checked = enabled, onCheckedChange = { enabled = it })
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("WebDAV URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (enabled && settings.webDavUrl.isNotBlank()) {
                    OutlinedButton(onClick = onScanNow, enabled = !isScanning) {
                        Text(if (isScanning) "Scanning..." else "Scan WebDAV library", color = Color.White)
                    }
                }
                if (!status.isNullOrBlank()) {
                    Text(status.orEmpty(), style = MaterialTheme.typography.bodySmall, color = LocalArtworkPalette.current.primaryAccent)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !testing,
                onClick = {
                    testing = true
                    onSaveAndTest(enabled, url, username, password) { ok, msg ->
                        testing = false
                        status = msg
                        if (ok) onDismiss()
                    }
                }
            ) { Text(if (testing) "Testing..." else "Test & Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SmbConfigDialog(
    settings: UserSettings,
    isScanning: Boolean,
    onScanNow: () -> Unit,
    onSaveAndTest: (Boolean, String, String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember { mutableStateOf(settings.smbEnabled) }
    var host by remember { mutableStateOf(settings.smbHost) }
    var share by remember { mutableStateOf(settings.smbShare) }
    var basePath by remember { mutableStateOf(settings.smbBasePath) }
    var username by remember { mutableStateOf(settings.smbUsername) }
    var password by remember { mutableStateOf(settings.smbPassword) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("SMB2/3 share", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSwitchRow(title = "Enable SMB share", checked = enabled, onCheckedChange = { enabled = it })
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host or IP[:445]") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = share,
                    onValueChange = { share = it },
                    label = { Text("Share name (e.g. Music)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it },
                    label = { Text("Subfolder (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (blank for guest)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (enabled && settings.smbHost.isNotBlank() && settings.smbShare.isNotBlank()) {
                    OutlinedButton(onClick = onScanNow, enabled = !isScanning) {
                        Text(if (isScanning) "Scanning..." else "Scan SMB share", color = Color.White)
                    }
                }
                if (!status.isNullOrBlank()) {
                    Text(status.orEmpty(), style = MaterialTheme.typography.bodySmall, color = LocalArtworkPalette.current.primaryAccent)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !testing,
                onClick = {
                    testing = true
                    onSaveAndTest(enabled, host, share, basePath, username, password) { ok, msg ->
                        testing = false
                        status = msg
                        if (ok) onDismiss()
                    }
                }
            ) { Text(if (testing) "Testing..." else "Test & Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CustomRelayServerDialog(
    currentUrl: String,
    onProbe: (String, (Boolean, String) -> Unit) -> Unit,
    onSave: (String, (Boolean, String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var urlInput by remember { mutableStateOf(currentUrl) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15131B),
        title = { Text("Listen Together relay", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Point to your own Listen Together relay server (/healthz, /api/parties) or leave empty to use offline Velvet-Jam queue codes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("https://relay.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && urlInput.isNotBlank(),
                        onClick = {
                            busy = true
                            onProbe(urlInput) { _, msg ->
                                busy = false
                                status = msg
                            }
                        }
                    ) { Text("Test health", color = Color.White) }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            onSave("") { ok, msg ->
                                busy = false
                                status = msg
                                if (ok) onDismiss()
                            }
                        }
                    ) { Text("Use default") }
                }
                if (!status.isNullOrBlank()) {
                    Text(status.orEmpty(), style = MaterialTheme.typography.bodySmall, color = LocalArtworkPalette.current.primaryAccent)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    onSave(urlInput) { ok, msg ->
                        busy = false
                        status = msg
                        if (ok || urlInput.isBlank()) onDismiss()
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AppLogViewerDialog(
    onDismiss: () -> Unit,
    onLogsCleared: () -> Unit
) {
    val context = LocalContext.current
    var logText by remember { mutableStateOf(AppLogger.readRecentLogs()) }
    var selectedCategory by remember { mutableStateOf("All") }
    var reverseOrder by remember { mutableStateOf(true) }
    val categories = listOf("All", "Err/Warn", "Playback", "Network", "Search", "Audio/EQ")

    val filteredText = remember(logText, selectedCategory, reverseOrder) {
        val lines = logText.lineSequence().toList()
        val matched = when (selectedCategory) {
            "Err/Warn" -> lines.filter { it.contains(" E/") || it.contains(" W/") }
            "Playback" -> lines.filter {
                it.contains("PlaybackEngine") || it.contains("VelvetMediaService") ||
                    it.contains("VelvetQuickTile") || it.contains("VelvetWidget")
            }
            "Network" -> lines.filter {
                it.contains("Stream") || it.contains("OkHttp") || it.contains("Innertube") ||
                    it.contains("SourceCoordinator") || it.contains("OfflineDownload")
            }
            "Search" -> lines.filter { it.contains("Search") || it.contains("suggestions(") }
            "Audio/EQ" -> lines.filter {
                it.contains("Audio") || it.contains("Equalizer") || it.contains("Pipeline") || it.contains("Route changed")
            }
            else -> lines
        }
        val ordered = if (reverseOrder) matched.asReversed() else matched
        ordered.joinToString("\n").ifBlank { "No matching log entries for '$selectedCategory'." }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF14151D),
        title = {
            Text("Auto-saved App Logs", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = AppLogger.getLogPathDisplay(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.56f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(categories.size) { idx ->
                        val cat = categories[idx]
                        val selected = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    item {
                        Surface(
                            onClick = { reverseOrder = !reverseOrder },
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = if (reverseOrder) "Newest first" else "Oldest first",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 340.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0B10))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = filteredText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        ),
                        color = Color(0xFFD8DCE6)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("VelvetAudio Logs", filteredText))
                            Toast.makeText(context, "Copied logs to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Copy") }
                    TextButton(
                        onClick = {
                            val share = AppLogger.buildShareIntent(context)
                            if (share != null) {
                                runCatching {
                                    context.startActivity(android.content.Intent.createChooser(share, "Share VelvetAudio Log"))
                                }
                            } else {
                                Toast.makeText(context, "No saved log file to share yet", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) { Text("Share") }
                    TextButton(
                        onClick = {
                            AppLogger.clearLogs()
                            logText = "Cleared."
                            onLogsCleared()
                        }
                    ) { Text("Clear", color = Color(0xFFFF7A7A)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { logText = AppLogger.readRecentLogs() }) {
                Text("Refresh")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
