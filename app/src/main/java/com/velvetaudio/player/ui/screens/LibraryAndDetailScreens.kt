package com.velvetaudio.player.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import com.velvetaudio.player.data.local.db.PlaylistEntity
import com.velvetaudio.player.data.local.db.PlaylistSummary
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.repository.SmartMix
import com.velvetaudio.player.domain.model.CollectionDetail
import com.velvetaudio.player.domain.model.DownloadStatus
import com.velvetaudio.player.domain.model.DownloadTaskState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.components.ArtworkThumbnail
import com.velvetaudio.player.ui.components.CollectionGhostSkeleton
import com.velvetaudio.player.ui.components.FrostedCardSurface
import com.velvetaudio.player.ui.components.TrackListGhostSkeleton
import com.velvetaudio.player.ui.components.TrackRowItem
import com.velvetaudio.player.ui.components.isCompactLandscapeScreen
import com.velvetaudio.player.ui.components.safeHorizontalPadding
import com.velvetaudio.player.ui.theme.LocalArtworkPalette

enum class LibraryFilterTab(val label: String) {
    PLAYLISTS("Playlists"),
    LIKED("Liked Songs"),
    DOWNLOADS("Downloads"),
    LOCAL("Local Files"),
    NETWORK("WebDAV / SMB")
}

@Composable
fun LibraryScreen(
    settings: UserSettings,
    playlists: List<PlaylistSummary>,
    smartMixes: List<SmartMix> = emptyList(),
    likedSongs: List<Track>,
    downloadedSongs: List<Track>,
    localSongs: List<Track>,
    remoteNetworkSongs: List<Track> = emptyList(),
    isScanningRemote: Boolean = false,
    downloadStates: Map<String, DownloadTaskState>,
    isScanningLocal: Boolean,
    isSyncingYt: Boolean,
    currentTrackId: String?,
    onScanLocal: () -> Unit,
    onScanRemote: () -> Unit = {},
    onImportAudioFile: (Uri) -> Unit,
    onOpenAccounts: () -> Unit,
    onSyncYtLibrary: () -> Unit,
    onOpenSpotifyImport: () -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartMix: (SmartMix) -> Unit = {},
    onPlayQueue: (List<Track>, Int) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalArtworkPalette.current
    var selectedTab by remember { mutableStateOf(LibraryFilterTab.PLAYLISTS) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var newPlaylistDesc by remember { mutableStateOf("") }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PermissionChecker.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) onScanLocal()
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportAudioFile)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding()
            .padding(top = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Row {
                IconButton(onClick = { filePickerLauncher.launch(arrayOf("audio/*")) }) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = "Open Audio File",
                        tint = Color.White
                    )
                }
                IconButton(onClick = { showCreateDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New Playlist",
                        tint = Color.White
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibraryFilterTab.entries) { tab ->
                val selected = selectedTab == tab
                FilterChip(
                    selected = selected,
                    onClick = { selectedTab = tab },
                    label = { Text(tab.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primaryAccent.copy(alpha = 0.25f),
                        selectedLabelColor = palette.primaryAccent,
                        containerColor = Color.White.copy(alpha = 0.08f),
                        labelColor = Color.White.copy(alpha = 0.8f)
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = Color.White.copy(alpha = 0.12f),
                        selectedBorderColor = palette.primaryAccent
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 190.dp, top = 4.dp)
        ) {
            when (selectedTab) {
                LibraryFilterTab.PLAYLISTS -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LibrarySummaryShortcutCard(
                                    title = "Liked Songs",
                                    subtitle = "${likedSongs.size} tracks",
                                    icon = Icons.Rounded.Favorite,
                                    accentColor = palette.primaryAccent,
                                    onClick = { selectedTab = LibraryFilterTab.LIKED },
                                    modifier = Modifier.weight(1f)
                                )
                                LibrarySummaryShortcutCard(
                                    title = "Downloaded",
                                    subtitle = "${downloadedSongs.size} offline",
                                    icon = Icons.Rounded.DownloadDone,
                                    accentColor = palette.secondaryGlow,
                                    onClick = { selectedTab = LibraryFilterTab.DOWNLOADS },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LibrarySummaryShortcutCard(
                                    title = if (settings.isYtConnected) "Sync YT Music" else "Connect YT Music",
                                    subtitle = when {
                                        isSyncingYt -> "Syncing..."
                                        settings.isYtConnected -> settings.ytAccountName ?: "Connected"
                                        else -> "Sync playlists & likes"
                                    },
                                    icon = Icons.Rounded.CloudSync,
                                    accentColor = Color(0xFFFF5A5F),
                                    onClick = {
                                        if (settings.isYtConnected) onSyncYtLibrary() else onOpenAccounts()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                LibrarySummaryShortcutCard(
                                    title = "Spotify Import",
                                    subtitle = "Import public playlist",
                                    icon = Icons.Rounded.LibraryAdd,
                                    accentColor = Color(0xFF1DB954),
                                    onClick = onOpenSpotifyImport,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (settings.showCachedSongsFolder) {
                                LibrarySummaryShortcutCard(
                                    title = "Cached Songs",
                                    subtitle = "${downloadedSongs.size} cached & saved tracks",
                                    icon = Icons.Rounded.FolderOpen,
                                    accentColor = palette.primaryAccent,
                                    onClick = { selectedTab = LibraryFilterTab.DOWNLOADS },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (smartMixes.isNotEmpty()) {
                        item {
                            Column(modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                                Text(
                                    text = "Smart Auto-Mixes",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(smartMixes, key = { it.id }) { mix ->
                                        FrostedCardSurface(
                                            shape = RoundedCornerShape(18.dp),
                                            tintAlpha = 0.12f,
                                            modifier = Modifier
                                                .width(196.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .clickable { onOpenSmartMix(mix) }
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = Color(mix.accentHex),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = mix.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = mix.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color.White.copy(alpha = 0.68f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (playlists.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "No playlists yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { showCreateDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primaryAccent,
                                        contentColor = Color.Black
                                    )
                                ) {
                                    Text("Create Playlist")
                                }
                            }
                        }
                    } else {
                        itemsIndexed(playlists, key = { idx, pl -> "pl_${idx}_${pl.id}" }) { _, pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenPlaylist(pl.id) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkThumbnail(
                                    artworkUrl = pl.customCoverUri ?: pl.fallbackArtworkUrl,
                                    contentDescription = pl.name,
                                    modifier = Modifier.size(60.dp),
                                    cornerRadius = 12.dp
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pl.songCount} songs",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                LibraryFilterTab.LIKED -> {
                    if (likedSongs.isEmpty()) {
                        item {
                            EmptyLibraryState(
                                title = "No Liked Songs",
                                subtitle = "Tap the heart icon while listening or sync YouTube Music to populate Liked Songs."
                            )
                        }
                    } else {
                        itemsIndexed(likedSongs, key = { idx, t -> "liked_${idx}_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isPlayingCurrent = track.id == currentTrackId,
                                onClick = { onPlayQueue(likedSongs, idx) },
                                onMoreClick = { onTrackMoreClick(track) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                LibraryFilterTab.DOWNLOADS -> {
                    val activeDownloads = downloadStates.values.filter {
                        it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
                    }
                    if (activeDownloads.isNotEmpty()) {
                        items(activeDownloads, key = { it.trackId }) { task ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.08f)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Downloading ${task.title}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { task.progress },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = palette.primaryAccent
                                    )
                                }
                            }
                        }
                    }
                    if (downloadedSongs.isEmpty() && activeDownloads.isEmpty()) {
                        item {
                            EmptyLibraryState(
                                title = "No Offline Downloads",
                                subtitle = "Download any song from the player or track menu to listen offline."
                            )
                        }
                    } else {
                        itemsIndexed(downloadedSongs, key = { idx, t -> "dl_${idx}_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isPlayingCurrent = track.id == currentTrackId,
                                onClick = { onPlayQueue(downloadedSongs, idx) },
                                onMoreClick = { onTrackMoreClick(track) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                LibraryFilterTab.LOCAL -> {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "On-Device Audio Library",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "MP3, FLAC, ALAC, WAV & M4A",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (hasAudioPermission) {
                                            onScanLocal()
                                        } else {
                                            permissionLauncher.launch(audioPermission)
                                        }
                                    },
                                    enabled = !isScanningLocal,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primaryAccent,
                                        contentColor = Color.Black
                                    )
                                ) {
                                    if (isScanningLocal) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.Black,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (hasAudioPermission) "Scan" else "Grant Access")
                                    }
                                }
                            }
                        }
                    }

                    if (isScanningLocal && localSongs.isEmpty()) {
                        item {
                            TrackListGhostSkeleton(count = 5, reduceAnimation = settings.reduceAnimation)
                        }
                    } else if (localSongs.isEmpty()) {
                        item {
                            EmptyLibraryState(
                                title = "No Local Tracks Scanned",
                                subtitle = "Tap Scan to discover music stored on your device or open an audio file directly."
                            )
                        }
                    } else {
                        itemsIndexed(localSongs, key = { idx, t -> "loc_${idx}_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isPlayingCurrent = track.id == currentTrackId,
                                onClick = { onPlayQueue(localSongs, idx) },
                                onMoreClick = { onTrackMoreClick(track) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                LibraryFilterTab.NETWORK -> {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "WebDAV & SMB Network Audio",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Remote Nextcloud, OwnCloud & NAS shares",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                                Button(
                                    onClick = onScanRemote,
                                    enabled = !isScanningRemote,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primaryAccent,
                                        contentColor = Color.Black
                                    )
                                ) {
                                    if (isScanningRemote) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.Black,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Refresh")
                                    }
                                }
                            }
                        }
                    }

                    if (isScanningRemote && remoteNetworkSongs.isEmpty()) {
                        item {
                            TrackListGhostSkeleton(count = 4, reduceAnimation = settings.reduceAnimation)
                        }
                    } else if (remoteNetworkSongs.isEmpty()) {
                        item {
                            EmptyLibraryState(
                                title = "No Remote Network Tracks",
                                subtitle = "Configure WebDAV or an SMB file share in Settings -> Sources to stream your remote music folder."
                            )
                        }
                    } else {
                        itemsIndexed(remoteNetworkSongs, key = { idx, t -> "net_${idx}_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isPlayingCurrent = track.id == currentTrackId,
                                onClick = { onPlayQueue(remoteNetworkSongs, idx) },
                                onMoreClick = { onTrackMoreClick(track) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = Color(0xFF16131E),
            title = { Text("Create Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Playlist Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPlaylistDesc,
                        onValueChange = { newPlaylistDesc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName, newPlaylistDesc)
                            newPlaylistName = ""
                            newPlaylistDesc = ""
                            showCreateDialog = false
                        }
                    }
                ) {
                    Text("Create", color = palette.primaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: PlaylistEntity?,
    tracks: List<Track>,
    currentTrackId: String?,
    fullScreenCover: Boolean = true,
    onBack: () -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onUpdateCover: (Uri?) -> Unit,
    onRenamePlaylist: (String) -> Unit = {},
    onReorderTracks: (List<String>) -> Unit = {},
    onDeletePlaylist: () -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()
    var isReorderMode by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(playlist?.name) { mutableStateOf(playlist?.name.orEmpty()) }
    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUpdateCover(uri)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .then(if (!fullScreenCover) Modifier.statusBarsPadding() else Modifier),
        contentPadding = PaddingValues(bottom = if (compactLandscape) 152.dp else 190.dp)
    ) {
        if (!fullScreenCover) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .safeHorizontalPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(48.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrostedCardSurface(
                            shape = CircleShape,
                            tintAlpha = 0.10f,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    coverPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Custom Cover", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                        FrostedCardSurface(
                            shape = CircleShape,
                            tintAlpha = 0.10f,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onDeletePlaylist()
                                    onBack()
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Playlist", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (fullScreenCover) 0.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (fullScreenCover) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compactLandscape) 200.dp else 340.dp)
                    ) {
                        ArtworkThumbnail(
                            artworkUrl = playlist?.customCoverUri ?: tracks.firstOrNull()?.artworkUrl,
                            contentDescription = playlist?.name,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 0.dp,
                            decodeSizePx = 1080
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Black.copy(alpha = 0.42f),
                                        0.35f to Color.Transparent,
                                        0.72f to Color(0xFF06060A).copy(alpha = 0.72f),
                                        1.0f to Color(0xFF06060A)
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .safeHorizontalPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FrostedCardSurface(
                                shape = CircleShape,
                                tintAlpha = if (isReorderMode) 0.36f else 0.16f,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { isReorderMode = !isReorderMode }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = if (isReorderMode) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                                        contentDescription = "Reorder Tracks",
                                        tint = if (isReorderMode) palette.primaryAccent else Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            FrostedCardSurface(
                                shape = CircleShape,
                                tintAlpha = 0.16f,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        renameText = playlist?.name.orEmpty()
                                        showRenameDialog = true
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Rename Playlist", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                            FrostedCardSurface(
                                shape = CircleShape,
                                tintAlpha = 0.16f,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        coverPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Custom Cover", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                            FrostedCardSurface(
                                shape = CircleShape,
                                tintAlpha = 0.16f,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onDeletePlaylist()
                                        onBack()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Playlist", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                } else {
                    ArtworkThumbnail(
                        artworkUrl = playlist?.customCoverUri ?: tracks.firstOrNull()?.artworkUrl,
                        contentDescription = playlist?.name,
                        modifier = Modifier.size(196.dp),
                        cornerRadius = 22.dp
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .safeHorizontalPadding()
                        .padding(horizontal = if (fullScreenCover) 20.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                Text(
                    text = playlist?.name ?: "Playlist",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                if (!playlist?.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = playlist?.description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { if (tracks.isNotEmpty()) onPlayQueue(tracks, 0) },
                        enabled = tracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAccent,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = {
                            if (tracks.isNotEmpty()) onPlayQueue(tracks.shuffled(), 0)
                        },
                        enabled = tracks.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle", color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }

        itemsIndexed(tracks, key = { idx, t -> "pltrack_${idx}_${t.id}" }) { idx, track ->
            if (isReorderMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkThumbnail(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.size(48.dp),
                        cornerRadius = 8.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(
                        onClick = {
                            if (idx > 0) {
                                val mutable = tracks.map { it.id }.toMutableList()
                                val item = mutable.removeAt(idx)
                                mutable.add(idx - 1, item)
                                onReorderTracks(mutable)
                            }
                        },
                        enabled = idx > 0
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            if (idx < tracks.lastIndex) {
                                val mutable = tracks.map { it.id }.toMutableList()
                                val item = mutable.removeAt(idx)
                                mutable.add(idx + 1, item)
                                onReorderTracks(mutable)
                            }
                        },
                        enabled = idx < tracks.lastIndex
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down", tint = Color.White)
                    }
                }
            } else {
                TrackRowItem(
                    track = track,
                    isPlayingCurrent = track.id == currentTrackId,
                    onClick = { onPlayQueue(tracks, idx) },
                    onMoreClick = { onTrackMoreClick(track) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = Color(0xFF1A1B24),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Rename Playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameText.isNotBlank()) {
                            onRenamePlaylist(renameText)
                            showRenameDialog = false
                        }
                    }
                ) {
                    Text("Save", color = palette.primaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun SmartMixDetailScreen(
    mix: SmartMix,
    currentTrackId: String?,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onSaveAsPlaylist: () -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .safeHorizontalPadding(),
        contentPadding = PaddingValues(top = 60.dp, bottom = if (compactLandscape) 152.dp else 190.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(mix.accentHex).copy(alpha = 0.22f),
                    modifier = Modifier.size(164.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = mix.title,
                            tint = Color(mix.accentHex),
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(mix.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(mix.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { if (mix.tracks.isNotEmpty()) onPlayQueue(mix.tracks, 0) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAccent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = onSaveAsPlaylist,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.LibraryAdd, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Mix", color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
        itemsIndexed(mix.tracks, key = { idx, t -> "sm_${mix.id}_${idx}_${t.id}" }) { idx, track ->
            TrackRowItem(
                track = track,
                isPlayingCurrent = track.id == currentTrackId,
                onClick = { onPlayQueue(mix.tracks, idx) },
                onMoreClick = { onTrackMoreClick(track) },
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
fun CollectionDetailScreen(
    detail: CollectionDetail?,
    isLoading: Boolean,
    currentTrackId: String?,
    fullScreenCover: Boolean = true,
    onBack: () -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalArtworkPalette.current
    val compactLandscape = isCompactLandscapeScreen()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .then(if (!fullScreenCover) Modifier.statusBarsPadding() else Modifier),
        contentPadding = PaddingValues(bottom = if (compactLandscape) 152.dp else 190.dp)
    ) {
        if (!fullScreenCover) {
            item {
                Spacer(modifier = Modifier.height(54.dp))
            }
        }

        if (isLoading) {
            item {
                CollectionGhostSkeleton(fullScreenCover = fullScreenCover)
            }
        } else if (detail != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (fullScreenCover) 0.dp else 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (fullScreenCover) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (compactLandscape) 200.dp else 340.dp)
                        ) {
                            ArtworkThumbnail(
                                artworkUrl = detail.artworkUrl,
                                contentDescription = detail.title,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 0.dp,
                                decodeSizePx = 1080
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Black.copy(alpha = 0.42f),
                                            0.35f to Color.Transparent,
                                            0.72f to Color(0xFF06060A).copy(alpha = 0.72f),
                                            1.0f to Color(0xFF06060A)
                                        )
                                    )
                            )
                        }
                    } else {
                        ArtworkThumbnail(
                            artworkUrl = detail.artworkUrl,
                            contentDescription = detail.title,
                            modifier = Modifier.size(200.dp),
                            cornerRadius = 22.dp
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .safeHorizontalPadding()
                            .padding(horizontal = if (fullScreenCover) 20.dp else 0.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                    Text(
                        text = detail.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = detail.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { if (detail.tracks.isNotEmpty()) onPlayQueue(detail.tracks, 0) },
                            enabled = detail.tracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primaryAccent,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play")
                        }
                        OutlinedButton(
                            onClick = {
                                if (detail.tracks.isNotEmpty()) onPlayQueue(detail.tracks.shuffled(), 0)
                            },
                            enabled = detail.tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Shuffle", color = Color.White)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            itemsIndexed(detail.tracks, key = { idx, t -> "col_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    isPlayingCurrent = track.id == currentTrackId,
                    onClick = { onPlayQueue(detail.tracks, idx) },
                    onMoreClick = { onTrackMoreClick(track) },
                    modifier = Modifier
                        .safeHorizontalPadding()
                        .padding(horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LibrarySummaryShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.16f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(imageVector = icon, contentDescription = title, tint = accentColor)
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EmptyLibraryState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = Color.White)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.65f)
        )
    }
}
