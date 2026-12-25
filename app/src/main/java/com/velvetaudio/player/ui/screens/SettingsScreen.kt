package com.velvetaudio.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.player.BuildConfig
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.player.AudioPipelineSnapshot
import com.velvetaudio.player.ui.components.ArtworkThumbnail
import com.velvetaudio.player.ui.components.FrostedCardSurface
import com.velvetaudio.player.ui.components.SettingsSheetCallbacks
import com.velvetaudio.player.ui.components.StorageStats
import com.velvetaudio.player.ui.components.safeHorizontalPadding
import com.velvetaudio.player.ui.theme.LocalArtworkPalette

@Composable
fun SettingsScreen(
    settings: UserSettings,
    isMobileNetworkActive: Boolean,
    isSpatialAudioSupported: Boolean,
    audioPipelineSnapshot: AudioPipelineSnapshot = AudioPipelineSnapshot(),
    storageStats: StorageStats,
    sleepTimerState: SleepTimerState,
    backupStatus: String?,
    isCheckingUpdate: Boolean = false,
    updateCheckStatus: String? = null,
    sheetCallbacks: SettingsSheetCallbacks,
    onBack: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSpotifyImport: () -> Unit,
    onOpenAudioPipeline: () -> Unit = {},
    onNavigatePage: (SettingsPageRoute) -> Unit = {},
    onDirectSourceToggle: (Boolean) -> Unit,
    onSpatialAtmosToggle: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    var searchQuery by remember { mutableStateOf("") }

    val q = searchQuery.trim().lowercase()
    fun matches(vararg keywords: String): Boolean =
        q.isEmpty() || keywords.any { it.contains(q, ignoreCase = true) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .safeHorizontalPadding(),
            contentPadding = PaddingValues(top = 62.dp, bottom = 190.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // Search settings pill
            item {
                FrostedCardSurface(
                    shape = RoundedCornerShape(16.dp),
                    tintAlpha = 0.08f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search settings",
                                color = Color.White.copy(alpha = 0.48f)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.55f)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        Icons.Rounded.Clear,
                                        contentDescription = "Clear",
                                        tint = Color.White.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Account & Listen Together Card
            if (matches("account", "youtube", "spotify", "integrations", "listen together", "jam", "scrobble", "lastfm", "listenbrainz")) {
                item {
                    GlassSettingsCard {
                        if (matches("account", "youtube", "spotify", "integrations", "scrobble", "lastfm", "listenbrainz")) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenAccounts)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (settings.isYtConnected && !settings.ytAccountAvatarUrl.isNullOrBlank()) {
                                    ArtworkThumbnail(
                                        artworkUrl = settings.ytAccountAvatarUrl,
                                        contentDescription = "Account Avatar",
                                        isCircular = true,
                                        modifier = Modifier.size(30.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = if (settings.isYtConnected) palette.primaryAccent else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Account & integrations",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                                        color = Color.White
                                    )
                                    Text(
                                        text = when {
                                            settings.isYtConnected && settings.isSpotifyConnected ->
                                                "${settings.ytAccountHandle ?: settings.ytAccountName ?: "YouTube"} · Spotify Canvas"
                                            settings.isYtConnected && !settings.ytAccountHandle.isNullOrBlank() -> settings.ytAccountHandle
                                            settings.isYtConnected -> settings.ytAccountName ?: "YouTube Music Connected"
                                            settings.isSpotifyConnected -> "Spotify Canvas (${settings.spotifyAccountName ?: "Connected"})"
                                            else -> "Connect YouTube Music & Spotify Canvas"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                        color = Color.White.copy(alpha = 0.56f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f)
                                )
                            }
                        }

                        if (matches("account", "youtube") && matches("listen together", "jam")) {
                            SettingsDivider()
                        }

                        if (matches("listen together", "jam", "share")) {
                            SettingsChevronRow(
                                icon = Icons.Rounded.Group,
                                title = "Listen together",
                                subtitle = "Share a code and play the same music, in time",
                                onClick = { onNavigatePage(SettingsPageRoute.LISTEN_TOGETHER) }
                            )
                        }
                    }
                }
            }

            // AUDIO QUALITY Section
            if (matches("audio", "quality", "sources", "direct", "wifi", "mobile", "lossless", "atmos", "spatial", "dac", "pipeline", "usb", "float")) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "AUDIO QUALITY",
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GlassSettingsCard {
                            if (matches("sources", "order", "audio", "local", "youtube", "lossless", "jiosaavn", "addon", "webdav", "smb")) {
                                SettingsChevronRow(
                                    icon = Icons.Rounded.Extension,
                                    title = "Sources",
                                    subtitle = "Where audio comes from and the order used",
                                    trailingLabel = settings.sourceOrderMode.label,
                                    onClick = { onNavigatePage(SettingsPageRoute.SOURCES) }
                                )
                                SettingsDivider()
                            }

                            if (matches("direct", "stream", "lossless", "audio")) {
                                SettingsSwitchRow(
                                    title = "Direct Source Stream",
                                    checked = settings.directSourceStream,
                                    onCheckedChange = onDirectSourceToggle
                                )
                                SettingsDivider()
                            }

                            if (matches("wifi", "wi-fi", "quality", "lossless")) {
                                SettingsChevronRow(
                                    icon = Icons.Rounded.Wifi,
                                    title = "On Wi-Fi",
                                    inUseBadge = !isMobileNetworkActive,
                                    trailingLabel = qualityShort(settings.wifiAudioQuality),
                                    onClick = { onNavigatePage(SettingsPageRoute.WIFI_QUALITY) }
                                )
                                SettingsDivider()
                            }

                            if (matches("mobile", "cellular", "data", "quality", "lossless")) {
                                SettingsChevronRow(
                                    icon = Icons.Rounded.SignalCellularAlt,
                                    title = "On mobile data",
                                    inUseBadge = isMobileNetworkActive,
                                    trailingLabel = qualityShort(settings.mobileAudioQuality),
                                    onClick = { onNavigatePage(SettingsPageRoute.MOBILE_QUALITY) }
                                )
                                SettingsDivider()
                            }

                            if (matches("atmos", "dolby", "spatial", "audio")) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSpatialAtmosToggle(!settings.spatialAtmosEnabled) }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SurroundSound,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = if (isSpatialAudioSupported) 0.9f else 0.55f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "Dolby Atmos / Spatial",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                                            color = if (isSpatialAudioSupported) Color.White else Color.White.copy(alpha = 0.6f)
                                        )
                                        Text(
                                            text = if (isSpatialAudioSupported) {
                                                "Hardware Spatializer & 3D soundstage enabled"
                                            } else {
                                                "This device uses Velvet Virtualizer fallback when Atmos isn't available"
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                            color = Color.White.copy(alpha = 0.5f)
                                        )
                                    }
                                    Switch(
                                        checked = settings.spatialAtmosEnabled,
                                        onCheckedChange = onSpatialAtmosToggle,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFF22C55E),
                                            uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                                            uncheckedTrackColor = Color.White.copy(alpha = 0.14f)
                                        )
                                    )
                                }
                            }

                            if (matches("dac", "pipeline", "usb", "float", "bit", "audio", "quality")) {
                                SettingsDivider()
                                SettingsChevronRow(
                                    icon = Icons.Rounded.Memory,
                                    title = "DAC & Signal Path",
                                    subtitle = "${audioPipelineSnapshot.deviceName} · ${audioPipelineSnapshot.bitDepthLabel}",
                                    trailingLabel = audioPipelineSnapshot.routeCategory.label,
                                    onClick = onOpenAudioPipeline
                                )
                            }
                        }
                    }
                }
            }

            // Main Categorized Settings Block (10 full-screen sections)
            item {
                val entries = listOf(
                    SettingCategoryItem(SettingsPageRoute.DOWNLOADS, Icons.Rounded.DownloadForOffline, "Downloads", listOf("downloads", "offline", "wifi", "liked", "lyrics")),
                    SettingCategoryItem(SettingsPageRoute.PLAYBACK, Icons.Rounded.PlayCircleOutline, "Playback", listOf("playback", "crossfade", "automix", "performance", "bit-perfect", "dac", "gapless", "silence", "normalization", "profile", "10-band", "equalizer")),
                    SettingCategoryItem(SettingsPageRoute.CONTENT_PREFS, Icons.Rounded.Videocam, "Content Preferences", listOf("content", "explicit", "video", "region", "recents", "mood")),
                    SettingCategoryItem(SettingsPageRoute.APPEARANCE, Icons.Rounded.Brush, "Appearance", listOf("appearance", "theme", "liquid", "glass", "progressive", "cellular", "font", "blur", "lyrics", "romanized", "translation", "widget", "tint", "seasonal", "christmas", "snowfall", "new year", "effects")),
                    SettingCategoryItem(SettingsPageRoute.PERFORMANCE, Icons.Rounded.Speed, "Performance", listOf("performance", "refresh", "120hz", "90hz", "prefetch", "cache")),
                    SettingCategoryItem(SettingsPageRoute.LOCAL_MUSIC, Icons.Rounded.Home, "Local Music", listOf("local", "flac", "mp3", "scan", "folders")),
                    SettingCategoryItem(SettingsPageRoute.STORAGE, Icons.Rounded.Storage, "Storage", listOf("storage", "cache", "space", "lyrics", "downloads")),
                    SettingCategoryItem(SettingsPageRoute.BACKUP_RESTORE, Icons.Rounded.Archive, "Backup and Restore", listOf("backup", "restore", "export", "import", "json", "replay", "genres", "drive")),
                    SettingCategoryItem(SettingsPageRoute.MISCELLANEOUS, Icons.Rounded.MoreHoriz, "Miscellaneous", listOf("misc", "sleep", "timer", "swipe", "stats", "best part", "alignment", "icon", "log", "logs", "logging", "debug", "diagnostics", "update", "updates", "release", "github", "version")),
                    SettingCategoryItem(SettingsPageRoute.LANGUAGE, Icons.Rounded.Language, "Language", listOf("language", "english", "hindi", "tamil", "malayalam"))
                ).filter { item ->
                    q.isEmpty() || item.title.contains(q, true) || item.keywords.any { it.contains(q, true) }
                }

                if (entries.isNotEmpty()) {
                    GlassSettingsCard {
                        entries.forEachIndexed { idx, entry ->
                            SettingsChevronRow(
                                icon = entry.icon,
                                title = entry.title,
                                onClick = { onNavigatePage(entry.route) }
                            )
                            if (idx < entries.lastIndex) {
                                SettingsDivider()
                            }
                        }
                    }
                }
            }

            // VelvetAudio Tools & Updates Card
            if (matches("equalizer", "studio", "spotify", "import", "update", "updates", "release", "github", "version")) {
                item {
                    GlassSettingsCard {
                        SettingsChevronRow(
                            icon = Icons.Rounded.Tune,
                            title = "VelvetAudio Studio & 5-Band EQ",
                            subtitle = "Bass boost, Reverb presets & Spatializer",
                            onClick = { sheetCallbacks.onOpenEqualizer() }
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Import Spotify Playlist",
                            subtitle = "Bring public playlists into VelvetAudio",
                            onClick = onOpenSpotifyImport
                        )
                        SettingsDivider()
                        SettingsChevronRow(
                            icon = Icons.Rounded.Sync,
                            title = if (isCheckingUpdate) "Checking GitHub releases..." else "Check for GitHub updates",
                            subtitle = updateCheckStatus ?: "Current version v${BuildConfig.VERSION_NAME}",
                            trailingLabel = "v${BuildConfig.VERSION_NAME}",
                            onClick = onCheckUpdates
                        )
                    }
                }
            }

            // VelvetAudio Brand Footer
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "velvetaudio ${BuildConfig.VERSION_NAME}  •  Liquid Glass Audio Engine",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.45f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "YouTube Music Sync · Listen Together Party · Bit-Perfect DAC Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.35f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private data class SettingCategoryItem(
    val route: SettingsPageRoute,
    val icon: ImageVector,
    val title: String,
    val keywords: List<String>
)

private fun qualityShort(pref: AudioQualityPreference): String = when (pref) {
    AudioQualityPreference.LOSSLESS -> "Lossless"
    AudioQualityPreference.AUTO -> "Auto"
    AudioQualityPreference.HIGH -> "High"
    AudioQualityPreference.MEDIUM -> "Medium"
    AudioQualityPreference.LOW -> "Low"
}
