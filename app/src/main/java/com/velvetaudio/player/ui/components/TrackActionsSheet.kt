package com.velvetaudio.player.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicVideo
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.velvetaudio.player.data.local.db.PlaylistSummary
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.domain.model.splitArtistCredits
import com.velvetaudio.player.ui.theme.LocalArtworkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsSheet(
    track: Track,
    playlists: List<PlaylistSummary>,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDownload: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onCreatePlaylistWithTrack: (String) -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    isVideoAvailable: Boolean = false,
    isVideoActive: Boolean = false,
    onToggleVideoMode: (() -> Unit)? = null,
    onOpenArtistName: ((String) -> Unit)? = null,
    isSpotifyConnected: Boolean = true,
    onOpenSpotifyConnect: (() -> Unit)? = null,
    onEditTrackMetadata: ((String, String, String?) -> Unit)? = null
) {
    val palette = LocalArtworkPalette.current
    val artistCredits = remember(track.artist, track.title) { splitArtistCredits(track.artist, track.title) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showEditTagsDialog by remember { mutableStateOf(false) }
    var editTitle by remember(track.id, track.title) { mutableStateOf(track.title) }
    var editArtist by remember(track.id, track.artist) { mutableStateOf(track.artist) }
    var editAlbum by remember(track.id, track.album) { mutableStateOf(track.album.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15151E),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArtworkThumbnail(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    modifier = Modifier.size(56.dp),
                    cornerRadius = 12.dp
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = Color.White.copy(alpha = 0.09f)
            )

            if (!showPlaylistPicker && !showArtistPicker) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    if (isVideoAvailable && onToggleVideoMode != null) {
                        SheetActionRow(
                            icon = if (isVideoActive) Icons.Rounded.Image else Icons.Rounded.MusicVideo,
                            label = if (isVideoActive) "Switch to Artwork Cover" else "Watch Music Video",
                            tint = if (isVideoActive) palette.primaryAccent else Color.White,
                            onClick = {
                                onToggleVideoMode()
                                onDismiss()
                            }
                        )
                    }
                    if (!isSpotifyConnected && onOpenSpotifyConnect != null && track.source == TrackSource.YOUTUBE) {
                        SheetActionRow(
                            icon = Icons.Rounded.PlayCircle,
                            label = "Connect Spotify for Canvas Covers",
                            tint = Color(0xFF1DB954),
                            onClick = {
                                onDismiss()
                                onOpenSpotifyConnect()
                            }
                        )
                    }
                if (onOpenArtistName != null && artistCredits.isNotEmpty()) {
                    SheetActionRow(
                        icon = Icons.Rounded.Person,
                        label = if (artistCredits.size == 1) {
                            "View ${artistCredits.first()}"
                        } else {
                            "View Artists (${artistCredits.size})"
                        },
                        onClick = {
                            if (artistCredits.size == 1) {
                                onOpenArtistName(artistCredits.first())
                                onDismiss()
                            } else {
                                showArtistPicker = true
                            }
                        }
                    )
                }
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    label = "Play Next",
                    onClick = {
                        onPlayNext()
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Add to Queue",
                    onClick = {
                        onAddToQueue()
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (track.isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
                    tint = if (track.isLiked) palette.primaryAccent else Color.White,
                    onClick = {
                        onToggleLike()
                        onDismiss()
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = "Add to Playlist",
                    onClick = { showPlaylistPicker = true }
                )
                if (onEditTrackMetadata != null) {
                    SheetActionRow(
                        icon = Icons.Rounded.Edit,
                        label = "Edit Song Info & Tags",
                        onClick = { showEditTagsDialog = true }
                    )
                }
                if (track.source == TrackSource.YOUTUBE) {
                    val isDownloaded = !track.downloadedPath.isNullOrBlank()
                    SheetActionRow(
                        icon = if (isDownloaded) Icons.Rounded.DeleteOutline else Icons.Rounded.Download,
                        label = if (isDownloaded) "Remove Offline Download" else "Download for Offline",
                        onClick = {
                            onToggleDownload()
                            onDismiss()
                        }
                    )
                }
                    if (onRemoveFromPlaylist != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Remove from This Playlist",
                            tint = Color(0xFFFF7B7B),
                            onClick = {
                                onRemoveFromPlaylist()
                                onDismiss()
                            }
                        )
                    }
                }
            } else if (showArtistPicker) {
                Text(
                    text = "Choose Artist",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )
                artistCredits.forEach { artistName ->
                    SheetActionRow(
                        icon = Icons.Rounded.Person,
                        label = artistName,
                        tint = Color.White,
                        trailingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        onClick = {
                            onOpenArtistName?.invoke(artistName)
                            onDismiss()
                        }
                    )
                }
            } else {
                Text(
                    text = "Choose Playlist",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )
                SheetActionRow(
                    icon = Icons.Rounded.Add,
                    label = "New Playlist",
                    tint = palette.primaryAccent,
                    onClick = { showNewPlaylistDialog = true }
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    itemsIndexed(playlists, key = { idx, pl -> "sheet_pl_${idx}_${pl.id}" }) { _, pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddToPlaylist(pl.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkThumbnail(
                                artworkUrl = pl.customCoverUri ?: pl.fallbackArtworkUrl,
                                contentDescription = pl.name,
                                modifier = Modifier.size(42.dp),
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${pl.songCount} songs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showNewPlaylistDialog = false },
            containerColor = Color(0xFF1A1A24),
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylistWithTrack(newPlaylistName)
                            showNewPlaylistDialog = false
                            onDismiss()
                        }
                    }
                ) {
                    Text("Create", color = palette.primaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaylistDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEditTagsDialog && onEditTrackMetadata != null) {
        AlertDialog(
            onDismissRequest = { showEditTagsDialog = false },
            containerColor = Color(0xFF1A1B24),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Edit Song Info") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editArtist,
                        onValueChange = { editArtist = it },
                        label = { Text("Artist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editAlbum,
                        onValueChange = { editAlbum = it },
                        label = { Text("Album (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editTitle.isNotBlank()) {
                            onEditTrackMetadata(editTitle, editArtist, editAlbum.takeIf { it.isNotBlank() })
                            showEditTagsDialog = false
                            onDismiss()
                        }
                    }
                ) {
                    Text("Save", color = palette.primaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditTagsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
