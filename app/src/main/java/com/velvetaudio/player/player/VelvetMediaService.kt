package com.velvetaudio.player.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.velvetaudio.player.MainActivity
import com.velvetaudio.player.R
import com.velvetaudio.player.VelvetApplication
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.SearchFilter
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

@OptIn(UnstableApi::class)
class VelvetMediaService : MediaLibraryService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaLibrarySession: MediaLibrarySession? = null
    private var boundPlayer: ExoPlayer? = null
    private val cachedAutoTracks = ConcurrentHashMap<String, Track>()
    private val lastSearchResults = ConcurrentHashMap<String, List<MediaItem>>()

    override fun onCreate() {
        super.onCreate()
        AppLogger.i("VelvetMediaService", "onCreate")
        createPlaybackChannel()

        val app = application as VelvetApplication
        val engine = app.container.playbackEngine

        val initialDeck = engine.activePlayerFlow.value
        boundPlayer = initialDeck

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val session = MediaLibrarySession.Builder(
            this,
            VelvetSessionPlayer(initialDeck, engine),
            VelvetLibraryCallback(app)
        )
            .setId("Velvet_media_session")
            .setSessionActivity(launchIntent)
            .build()
        mediaLibrarySession = session
        addSession(session)

        serviceScope.launch {
            engine.activePlayerFlow.collectLatest { activeExoPlayer ->
                if (boundPlayer !== activeExoPlayer) {
                    AppLogger.d("VelvetMediaService", "Rebinding MediaSession to switched ExoPlayer deck")
                    boundPlayer = activeExoPlayer
                    mediaLibrarySession?.player = VelvetSessionPlayer(activeExoPlayer, engine)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val engine = (application as? VelvetApplication)?.container?.playbackEngine
        AppLogger.i("VelvetMediaService", "onTaskRemoved stopOnRecentsClose=${engine?.stopOnRecentsClose}")
        if (engine != null && engine.stopOnRecentsClose) {
            engine.pause()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        AppLogger.i("VelvetMediaService", "onDestroy")
        serviceScope.cancel()
        mediaLibrarySession?.let { session ->
            removeSession(session)
            session.release()
            mediaLibrarySession = null
        }
        super.onDestroy()
    }

    private fun createPlaybackChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.playback_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active audio & video playback controls"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private inner class VelvetLibraryCallback(
        private val app: VelvetApplication
    ) : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("VelvetAudio")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future(Dispatchers.IO) {
            val dao = app.container.dao
            val items: List<MediaItem> = when {
                parentId == ROOT_ID -> listOf(
                    buildFolderItem(NODE_RECENTS, "Recently Played", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    buildFolderItem(NODE_LIKED, "Liked Songs", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    buildFolderItem(NODE_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    buildFolderItem(NODE_LOCAL, "Local Hi-Res", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
                )

                parentId == NODE_RECENTS -> dao.observeRecentlyPlayed(30).first().map { entity ->
                    entity.toDomain().also { cachedAutoTracks[it.id] = it }.toMediaItem(NODE_RECENTS)
                }

                parentId == NODE_LIKED -> dao.observeLikedSongs().first().map { entity ->
                    entity.toDomain().also { cachedAutoTracks[it.id] = it }.toMediaItem(NODE_LIKED)
                }

                parentId == NODE_LOCAL -> dao.observeLocalSongs().first().map { entity ->
                    entity.toDomain().also { cachedAutoTracks[it.id] = it }.toMediaItem(NODE_LOCAL)
                }

                parentId == NODE_PLAYLISTS -> dao.observePlaylistSummaries().first().map { summary ->
                    val artUri = (summary.customCoverUri ?: summary.fallbackArtworkUrl)?.let(Uri::parse)
                    MediaItem.Builder()
                        .setMediaId("$PREFIX_PLAYLIST${summary.id}")
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(summary.name)
                                .setSubtitle("${summary.songCount} tracks")
                                .setArtworkUri(artUri)
                                .setIsBrowsable(true)
                                .setIsPlayable(false)
                                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                                .build()
                        )
                        .build()
                }

                parentId.startsWith(PREFIX_PLAYLIST) -> {
                    val plId = parentId.removePrefix(PREFIX_PLAYLIST).toLongOrNull()
                    if (plId == null) emptyList()
                    else dao.getPlaylistSongsSnapshot(plId).map { entity ->
                        entity.toDomain().also { cachedAutoTracks[it.id] = it }.toMediaItem(parentId)
                    }
                }

                else -> emptyList()
            }

            val paged = items.drop(page * pageSize).take(pageSize.coerceAtLeast(1))
            LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future(Dispatchers.IO) {
            val rawId = extractTrackId(mediaId)
            val track = cachedAutoTracks[rawId] ?: app.container.dao.getSongById(rawId)?.toDomain()
            if (track != null) {
                LibraryResult.ofItem(track.toMediaItem(), null)
            } else {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = serviceScope.future(Dispatchers.IO) {
            val dao = app.container.dao
            val localMatches = dao.getAllSongsSnapshot()
                .filter { it.title.contains(query, true) || it.artist.contains(query, true) }
                .take(10)
                .map { it.toDomain() }

            val ytMatches = app.container.innertubeClient.search(query, SearchFilter.SONGS)
                .getOrNull()
                ?.filter { it.type == DiscoveryItemType.SONG || it.type == DiscoveryItemType.VIDEO }
                ?.map { it.toTrack() }
                ?.take(15)
                .orEmpty()

            val merged = (localMatches + ytMatches).distinctBy { it.id }
            val items = merged.map { track ->
                cachedAutoTracks[track.id] = track
                track.toMediaItem(NODE_SEARCH)
            }
            lastSearchResults[query] = items
            session.notifySearchResultChanged(browser, query, items.size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val results = lastSearchResults[query].orEmpty()
                .drop(page * pageSize)
                .take(pageSize.coerceAtLeast(1))
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(results), params))
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future(Dispatchers.IO) {
            val dao = app.container.dao
            val first = mediaItems.firstOrNull()
            val firstId = first?.mediaId.orEmpty()
            val resolvedTracks = when {
                firstId.startsWith("$NODE_RECENTS:") -> dao.observeRecentlyPlayed(30).first().map { it.toDomain() }
                firstId.startsWith("$NODE_LIKED:") -> dao.observeLikedSongs().first().map { it.toDomain() }
                firstId.startsWith("$NODE_LOCAL:") -> dao.observeLocalSongs().first().map { it.toDomain() }
                firstId.startsWith("$PREFIX_PLAYLIST") -> {
                    val afterPrefix = firstId.removePrefix(PREFIX_PLAYLIST)
                    val plId = afterPrefix.substringBefore(":").toLongOrNull()
                    if (plId != null) dao.getPlaylistSongsSnapshot(plId).map { it.toDomain() } else emptyList()
                }
                else -> mediaItems.mapNotNull { item ->
                    val tid = extractTrackId(item.mediaId)
                    cachedAutoTracks[tid] ?: dao.getSongById(tid)?.toDomain()
                }
            }

            if (resolvedTracks.isNotEmpty()) {
                val targetTrackId = extractTrackId(firstId)
                val targetIndex = resolvedTracks.indexOfFirst { it.id == targetTrackId }
                    .let { idx -> if (idx >= 0) idx else startIndex.coerceIn(0, resolvedTracks.lastIndex) }
                serviceScope.launch(Dispatchers.Main.immediate) {
                    app.container.playbackEngine.playQueue(resolvedTracks, targetIndex)
                }
            }
            MediaSession.MediaItemsWithStartPosition(
                mediaItems,
                startIndex.coerceAtLeast(0),
                startPositionMs.coerceAtLeast(0L)
            )
        }
    }

    private fun buildFolderItem(id: String, title: String, mediaType: Int): MediaItem {
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build()
            )
            .build()
    }

    private fun Track.toMediaItem(folderPrefix: String? = null): MediaItem {
        val fullId = if (folderPrefix.isNullOrBlank()) id else "$folderPrefix:$id"
        val extras = Bundle().apply { putString("track_id", id) }
        return MediaItem.Builder()
            .setMediaId(fullId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artworkUrl?.let(Uri::parse))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setExtras(extras)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()
    }

    private fun extractTrackId(mediaId: String): String {
        return mediaId.substringAfterLast(':')
    }

    private class VelvetSessionPlayer(
        delegate: ExoPlayer,
        private val engine: PlaybackEngine
    ) : ForwardingPlayer(delegate) {

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands()
                .buildUpon()
                .addAll(
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_PLAY_PAUSE
                )
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> engine.hasNext()
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> engine.hasPrevious()
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasNextMediaItem(): Boolean = engine.hasNext()

        override fun hasPreviousMediaItem(): Boolean = engine.hasPrevious()

        override fun seekToNext() {
            engine.skipToNext()
        }

        override fun seekToNextMediaItem() {
            engine.skipToNext()
        }

        override fun seekToPrevious() {
            engine.skipToPrevious()
        }

        override fun seekToPreviousMediaItem() {
            engine.skipToPrevious()
        }

        override fun play() {
            engine.play()
        }

        override fun pause() {
            engine.pause()
        }
    }

    companion object {
        const val CHANNEL_ID = "Velvet_playback"
        private const val ROOT_ID = "velvet_root"
        private const val NODE_RECENTS = "velvet_recents"
        private const val NODE_LIKED = "velvet_liked"
        private const val NODE_PLAYLISTS = "velvet_playlists"
        private const val NODE_LOCAL = "velvet_local"
        private const val NODE_SEARCH = "velvet_search"
        private const val PREFIX_PLAYLIST = "playlist_"
    }
}
