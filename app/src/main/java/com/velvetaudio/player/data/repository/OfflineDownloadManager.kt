package com.velvetaudio.player.data.repository

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.velvetaudio.player.data.local.db.VelvetDao
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.remote.lyrics.LrclibClient
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.util.AppLogger
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.DownloadStatus
import com.velvetaudio.player.domain.model.DownloadTaskState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

class OfflineDownloadManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val streamResolver: YouTubeStreamResolver,
    private val dao: VelvetDao,
    private val lrclibClient: LrclibClient? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    private val downloadDir: File by lazy {
        File(context.filesDir, "downloads").apply { mkdirs() }
    }

    fun enqueueDownload(
        track: Track,
        qualityPreference: AudioQualityPreference,
        exportCompatible: Boolean = false,
        autoCacheLyrics: Boolean = true
    ) {
        if (track.source == TrackSource.LOCAL) return
        if (activeJobs[track.id]?.isActive == true) return

        AppLogger.i("OfflineDownloadManager", "Enqueue download '${track.title}' (${track.id}) quality=$qualityPreference export=$exportCompatible")
        updateTask(track.id, DownloadTaskState(track.id, track.title, 0f, DownloadStatus.QUEUED))

        val job = scope.launch {
            try {
                val existing = dao.getSongById(track.id)
                if (existing == null) {
                    dao.upsertSong(SongEntity.fromDomain(track))
                }

                val resolved = streamResolver.resolve(track.id, qualityPreference).getOrThrow()
                val ext = when {
                    resolved.audioMimeType?.contains("mp4", ignoreCase = true) == true ||
                        resolved.audioMimeType?.contains("m4a", ignoreCase = true) == true -> "m4a"
                    resolved.audioMimeType?.contains("webm", ignoreCase = true) == true ||
                        resolved.audioMimeType?.contains("opus", ignoreCase = true) == true -> "webm"
                    else -> "m4a"
                }

                val safeName = track.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val tempFile = File(downloadDir, "$safeName.$ext.part")
                val targetFile = File(downloadDir, "$safeName.$ext")

                updateTask(
                    track.id,
                    DownloadTaskState(track.id, track.title, 0.02f, DownloadStatus.DOWNLOADING)
                )

                val urlHttp = resolved.audioUrl
                val isChunkedYouTube = urlHttp.contains("googlevideo.com", ignoreCase = true)
                var totalBytes = android.net.Uri.parse(urlHttp).getQueryParameter("clen")?.toLongOrNull() ?: -1L
                var downloadedBytes = 0L
                var lastEmitTime = 0L

                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    if (isChunkedYouTube) {
                        val chunkSize = 512L * 1024L
                        while (true) {
                            val chunkEnd = if (totalBytes > 0L) {
                                minOf(downloadedBytes + chunkSize - 1L, totalBytes - 1L)
                            } else {
                                downloadedBytes + chunkSize - 1L
                            }
                            if (chunkEnd < downloadedBytes) break
                            val reqBuilder = Request.Builder()
                                .url(urlHttp)
                                .header("User-Agent", resolved.userAgent)
                                .header("Range", "bytes=$downloadedBytes-$chunkEnd")
                            resolved.streamHeaders.forEach { (k, v) ->
                                if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Range", ignoreCase = true)) {
                                    reqBuilder.header(k, v)
                                }
                            }
                            streamResolver.activeOkHttpClient().newCall(reqBuilder.get().build()).execute().use { response ->
                                if (response.code == 416 && downloadedBytes > 0L) {
                                    totalBytes = downloadedBytes
                                    return@use
                                }
                                if (!response.isSuccessful) {
                                    throw IllegalStateException("Download HTTP ${response.code}")
                                }
                                val cr = response.header("Content-Range")
                                val parsedTotal = cr?.substringAfterLast('/')?.trim()?.toLongOrNull()
                                if (parsedTotal != null && parsedTotal > 0L) {
                                    totalBytes = parsedTotal
                                } else if (totalBytes <= 0L && response.code == 200) {
                                    totalBytes = response.body?.contentLength() ?: -1L
                                }
                                val body = response.body ?: throw IllegalStateException("Empty download body")
                                body.byteStream().use { input ->
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        downloadedBytes += read
                                        val now = System.currentTimeMillis()
                                        if (now - lastEmitTime > 120L && totalBytes > 0L) {
                                            lastEmitTime = now
                                            val progress = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                            updateTask(
                                                track.id,
                                                DownloadTaskState(track.id, track.title, progress, DownloadStatus.DOWNLOADING)
                                            )
                                        }
                                    }
                                }
                            }
                            if (totalBytes in 1L..downloadedBytes) break
                        }
                    } else {
                        val reqBuilder = Request.Builder()
                            .url(urlHttp)
                            .header("User-Agent", resolved.userAgent)
                        resolved.streamHeaders.forEach { (k, v) ->
                            if (!k.equals("User-Agent", ignoreCase = true)) {
                                reqBuilder.header(k, v)
                            }
                        }
                        httpClient.newCall(reqBuilder.get().build()).execute().use { response ->
                            if (!response.isSuccessful) {
                                throw IllegalStateException("Download HTTP ${response.code}")
                            }
                            val body = response.body ?: throw IllegalStateException("Empty download body")
                            totalBytes = body.contentLength()
                            body.byteStream().use { input ->
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloadedBytes += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitTime > 120L && totalBytes > 0L) {
                                        lastEmitTime = now
                                        val progress = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                        updateTask(
                                            track.id,
                                            DownloadTaskState(track.id, track.title, progress, DownloadStatus.DOWNLOADING)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    output.flush()
                }
                AppLogger.i("OfflineDownloadManager", "Downloaded '${track.title}' ($downloadedBytes bytes)")

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                val badge = if (ext == "webm") AudioQualityBadge.HIGH_OPUS else AudioQualityBadge.AAC
                dao.updateDownloadPath(
                    songId = track.id,
                    path = targetFile.absolutePath,
                    downloadedAt = System.currentTimeMillis(),
                    qualityBadge = badge.name
                )

                if (exportCompatible) {
                    exportToPublicMusicLibrary(targetFile, track, ext)
                }

                if (autoCacheLyrics && lrclibClient != null) {
                    runCatching {
                        val doc = lrclibClient.getLyrics(track)
                        if (doc != null && doc.hasSyncedLyrics) {
                            val lrcText = buildLrcString(doc)
                            File(downloadDir, "$safeName.lrc").writeText(lrcText)
                        }
                    }
                }

                AppLogger.i("OfflineDownloadManager", "Completed download '${track.title}' (${track.id}) bytes=$downloadedBytes ext=$ext")
                updateTask(
                    track.id,
                    DownloadTaskState(track.id, track.title, 1f, DownloadStatus.COMPLETED)
                )
            } catch (e: Exception) {
                AppLogger.e("OfflineDownloadManager", "Download failed for '${track.title}' (${track.id})", e)
                updateTask(
                    track.id,
                    DownloadTaskState(track.id, track.title, 0f, DownloadStatus.FAILED)
                )
            } finally {
                activeJobs.remove(track.id)
            }
        }
        activeJobs[track.id] = job
    }

    fun cancelOrDeleteDownload(track: Track) {
        activeJobs[track.id]?.cancel()
        activeJobs.remove(track.id)

        scope.launch {
            val safeName = track.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            downloadDir.listFiles()?.forEach { file ->
                if (file.name.startsWith(safeName)) {
                    file.delete()
                }
            }
            track.downloadedPath?.let { path ->
                runCatching { File(path).delete() }
            }
            dao.updateDownloadPath(
                songId = track.id,
                path = null,
                downloadedAt = null,
                qualityBadge = AudioQualityBadge.HIGH_OPUS.name
            )
            val mutable = _downloads.value.toMutableMap()
            mutable.remove(track.id)
            _downloads.value = mutable
        }
    }

    private fun exportToPublicMusicLibrary(sourceFile: File, track: Track, ext: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val mime = if (ext == "m4a") "audio/mp4" else "audio/webm"
            val cleanName = "${track.artist} - ${track.title}".replace(Regex("""[\\/:*?"<>|]"""), "_").take(80)
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$cleanName.$ext")
                put(MediaStore.Audio.Media.TITLE, track.title)
                put(MediaStore.Audio.Media.ARTIST, track.artist)
                track.album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/VelvetAudio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
        }
    }

    private fun buildLrcString(doc: com.velvetaudio.player.domain.model.LyricsDocument): String {
        return doc.syncedLines.joinToString("\n") { line ->
            val mins = (line.timeMs / 60_000L).toInt()
            val secs = ((line.timeMs % 60_000L) / 1000L).toInt()
            val cs = ((line.timeMs % 1000L) / 10L).toInt()
            "[%02d:%02d.%02d]%s".format(java.util.Locale.US, mins, secs, cs, line.text)
        }
    }

    private fun updateTask(trackId: String, state: DownloadTaskState) {
        val mutable = _downloads.value.toMutableMap()
        mutable[trackId] = state
        _downloads.value = mutable
    }
}
