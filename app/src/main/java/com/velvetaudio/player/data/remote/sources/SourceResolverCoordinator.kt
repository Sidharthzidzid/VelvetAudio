package com.velvetaudio.player.data.remote.sources

import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.youtube.ResolvedStreamResult
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource

data class ResolvedPlaybackTarget(
    val stream: ResolvedStreamResult,
    val sourceLabel: String,
    val requestHeaders: Map<String, String> = emptyMap()
)

class SourceResolverCoordinator(
    private val youTubeResolver: YouTubeStreamResolver,
    val jioSaavnClient: JioSaavnClient,
    val addonClient: AddonClient,
    val webDavClient: WebDavClient,
    val smbClient: SmbClient
) {
    suspend fun resolveForTrack(
        track: Track,
        quality: AudioQualityPreference,
        settings: UserSettings,
        videoMode: Boolean
    ): Result<ResolvedPlaybackTarget> {
        if (track.source == TrackSource.SMB) {
            val uri = track.localUri ?: track.id.removePrefix("smb:")
            return Result.success(
                ResolvedPlaybackTarget(
                    stream = ResolvedStreamResult(
                        videoId = track.id,
                        audioUrl = uri,
                        audioBitrateKbps = track.bitrateKbps ?: 1411,
                        audioMimeType = "audio/flac",
                        audioSampleRateHz = track.sampleRateHz ?: 44_100,
                        durationMs = track.durationMs,
                        title = track.title,
                        artist = track.artist,
                        artworkUrl = track.artworkUrl
                    ),
                    sourceLabel = "SMB Share"
                )
            )
        }

        if (track.source == TrackSource.WEBDAV) {
            val url = track.localUri ?: WebDavConfig.fileUrlOf(track.id)
                ?: return Result.failure(IllegalArgumentException("Missing WebDAV URL"))
            val headers = WebDavConfig.basicAuthHeader(settings.webDavUsername, settings.webDavPassword)
                ?.let { mapOf("Authorization" to it) }
                ?: emptyMap()
            return Result.success(
                ResolvedPlaybackTarget(
                    stream = ResolvedStreamResult(
                        videoId = track.id,
                        audioUrl = url,
                        audioBitrateKbps = track.bitrateKbps ?: 1411,
                        audioMimeType = "audio/flac",
                        audioSampleRateHz = track.sampleRateHz ?: 44_100,
                        durationMs = track.durationMs,
                        title = track.title,
                        artist = track.artist,
                        artworkUrl = track.artworkUrl
                    ),
                    sourceLabel = "WebDAV",
                    requestHeaders = headers
                )
            )
        }

        if (track.source == TrackSource.JIOSAAVN) {
            val stream = jioSaavnClient.getStreamUrl(track.id)
                ?: return Result.failure(IllegalStateException("JioSaavn stream unavailable"))
            return Result.success(
                ResolvedPlaybackTarget(
                    stream = ResolvedStreamResult(
                        videoId = track.id,
                        audioUrl = stream.url,
                        audioBitrateKbps = stream.kbps ?: 320,
                        audioMimeType = "audio/mp4",
                        audioSampleRateHz = 44_100,
                        durationMs = track.durationMs,
                        title = track.title,
                        artist = track.artist,
                        artworkUrl = track.artworkUrl
                    ),
                    sourceLabel = "JioSaavn · ${stream.kbps ?: 320} kbps"
                )
            )
        }

        if (track.source == TrackSource.ADDON) {
            val decoded = AddonClient.decodeAddonTrackId(track.id)
            if (decoded != null) {
                val (configId, rawId) = decoded
                val cfg = settings.addons.firstOrNull { it.id == configId }
                if (cfg != null) {
                    val resolved = addonClient.resolveStream(cfg, rawId, quality)
                    if (resolved != null) {
                        return Result.success(
                            ResolvedPlaybackTarget(
                                stream = ResolvedStreamResult(
                                    videoId = track.id,
                                    audioUrl = resolved.url,
                                    audioBitrateKbps = resolved.bitrateKbps,
                                    audioMimeType = resolved.mimeType,
                                    audioSampleRateHz = resolved.sampleRateHz,
                                    durationMs = track.durationMs,
                                    title = track.title,
                                    artist = track.artist,
                                    artworkUrl = track.artworkUrl
                                ),
                                sourceLabel = resolved.addonName,
                                requestHeaders = resolved.headers
                            )
                        )
                    }
                }
            }
        }

        // Standard catalog track: check configured upgrade sources (Addons -> JioSaavn) before YouTube
        com.velvetaudio.player.util.AppLogger.d(
            "SourceCoordinator",
            "Resolving track=${track.id} title='${track.title}' source=${track.source} order=${settings.sourceOrderMode} video=$videoMode quality=$quality"
        )
        if (!videoMode && settings.sourceOrderMode != SourceOrderMode.STREAM_FIRST) {
            for (addonCfg in settings.addons) {
                if (!addonCfg.enabled) continue
                val hit = addonClient.findMatchingStream(
                    config = addonCfg,
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    toleranceSeconds = settings.trackLengthToleranceSeconds,
                    qualityPref = quality
                )
                if (hit != null) {
                    com.velvetaudio.player.util.AppLogger.i("SourceCoordinator", "Matched addon '${hit.addonName}' for track=${track.id} (${hit.bitrateKbps}kbps)")
                    return Result.success(
                        ResolvedPlaybackTarget(
                            stream = ResolvedStreamResult(
                                videoId = track.id,
                                audioUrl = hit.url,
                                audioBitrateKbps = hit.bitrateKbps,
                                audioMimeType = hit.mimeType,
                                audioSampleRateHz = hit.sampleRateHz,
                                durationMs = track.durationMs,
                                title = track.title,
                                artist = track.artist,
                                artworkUrl = track.artworkUrl
                            ),
                            sourceLabel = hit.addonName,
                            requestHeaders = hit.headers
                        )
                    )
                }
            }

            if (settings.jiosaavnSourceEnabled && quality.targetMaxBitrateKbps >= 160) {
                val saavn = jioSaavnClient.findMatchingStream(
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    toleranceSeconds = settings.trackLengthToleranceSeconds
                )
                if (saavn != null) {
                    com.velvetaudio.player.util.AppLogger.i("SourceCoordinator", "Matched JioSaavn (${saavn.kbps ?: 320}kbps) for track=${track.id}")
                    return Result.success(
                        ResolvedPlaybackTarget(
                            stream = ResolvedStreamResult(
                                videoId = track.id,
                                audioUrl = saavn.url,
                                audioBitrateKbps = saavn.kbps ?: 320,
                                audioMimeType = "audio/mp4",
                                audioSampleRateHz = 44_100,
                                durationMs = saavn.durationMs.takeIf { it > 0L } ?: track.durationMs,
                                title = track.title,
                                artist = track.artist,
                                artworkUrl = track.artworkUrl
                            ),
                            sourceLabel = "JioSaavn · ${saavn.kbps ?: 320} kbps"
                        )
                    )
                }
            }
        }

        // Default YouTube catalog fallback / stream-first resolution
        val yt = youTubeResolver.resolve(track.id, quality)
        if (yt.isSuccess) {
            return yt.map { res ->
                ResolvedPlaybackTarget(
                    stream = res,
                    sourceLabel = if (videoMode) "YouTube Video" else "YouTube Music",
                    requestHeaders = res.streamHeaders
                )
            }
        }
        val ytErr = yt.exceptionOrNull()
        com.velvetaudio.player.util.AppLogger.w("SourceCoordinator", "YouTube resolve failed track=${track.id}: ${ytErr?.message}")
        if (!videoMode && track.source == TrackSource.YOUTUBE) {
            val saavnBackup = runCatching {
                jioSaavnClient.findMatchingStream(
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    toleranceSeconds = settings.trackLengthToleranceSeconds
                )
            }.getOrNull()
            if (saavnBackup != null) {
                com.velvetaudio.player.util.AppLogger.i("SourceCoordinator", "Rescued failed YouTube stream via JioSaavn (${saavnBackup.kbps ?: 320}kbps) for track=${track.id}")
                return Result.success(
                    ResolvedPlaybackTarget(
                        stream = ResolvedStreamResult(
                            videoId = track.id,
                            audioUrl = saavnBackup.url,
                            audioBitrateKbps = saavnBackup.kbps ?: 320,
                            audioMimeType = "audio/mp4",
                            audioSampleRateHz = 44_100,
                            durationMs = saavnBackup.durationMs.takeIf { it > 0L } ?: track.durationMs,
                            title = track.title,
                            artist = track.artist,
                            artworkUrl = track.artworkUrl
                        ),
                        sourceLabel = "JioSaavn Failsafe · ${saavnBackup.kbps ?: 320} kbps"
                    )
                )
            }
        }
        return Result.failure(ytErr ?: IllegalStateException("Track stream unavailable"))
    }
}
