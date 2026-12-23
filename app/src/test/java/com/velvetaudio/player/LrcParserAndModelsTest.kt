package com.velvetaudio.player

import com.velvetaudio.player.data.local.prefs.AppIconVariant
import com.velvetaudio.player.data.local.prefs.AppThemeMode
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.data.remote.artwork.MotionCoverClient
import com.velvetaudio.player.data.remote.lyrics.LrcParser
import com.velvetaudio.player.data.remote.lyrics.LyricsRomanizer
import com.velvetaudio.player.data.remote.lyrics.LyricsTranslator
import com.velvetaudio.player.data.remote.lyrics.resolveTargetTranslationTag
import com.velvetaudio.player.data.remote.party.ListenTogetherRelayClient
import com.velvetaudio.player.data.remote.party.ServerUrlValidationResult
import com.velvetaudio.player.data.remote.sources.AddonClient
import com.velvetaudio.player.data.remote.sources.JioSaavnClient
import com.velvetaudio.player.data.remote.sources.SmbConfig
import com.velvetaudio.player.data.remote.sources.WebDavClient
import com.velvetaudio.player.data.remote.sources.WebDavConfig
import com.velvetaudio.player.data.remote.spotify.SpotifyPlaylistImporter
import com.velvetaudio.player.data.remote.stats.ArtistGenreClient
import com.velvetaudio.player.player.VersionAudioAligner
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import com.velvetaudio.player.data.remote.youtube.DownloaderImpl
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.DiscoveryItem
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.ui.components.formatDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserAndModelsTest {

    @Test
    fun parsesStandardSyncedLrcAndInterpolatesWords() {
        val sampleLrc = """
            [ar:Test Artist]
            [ti:Midnight Pulse]
            [00:12.50] Neon lights across the sky
            [00:16.00] We keep dancing through the night
        """.trimIndent()

        val lines = LrcParser.parse(sampleLrc, totalDurationMs = 22_000L)
        assertEquals(2, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("Neon lights across the sky", lines[0].text)
        assertEquals(5, lines[0].words.size)
        assertEquals(16_000L, lines[1].timeMs)
        assertTrue(lines[1].endTimeMs >= 22_000L)
    }

    @Test
    fun parsesEnhancedWordLevelLrc() {
        val enhanced = "[00:05.00] <00:05.10>Turn <00:05.50>the <00:05.90>volume <00:06.40>up"
        val lines = LrcParser.parse(enhanced, totalDurationMs = 10_000L)

        assertEquals(1, lines.size)
        assertEquals("Turn the volume up", lines[0].text)
        assertEquals(4, lines[0].words.size)
        assertEquals(5100L, lines[0].words[0].startTimeMs)
        assertEquals("volume", lines[0].words[2].text)
        assertEquals(6400L, lines[0].words[3].startTimeMs)
    }

    @Test
    fun discoveryItemMapsToTrackAndFormatsDuration() {
        val item = DiscoveryItem(
            id = "dQw4w9WgXcQ",
            title = "Synthwave Horizon",
            subtitle = "Velvet Ensemble • Neon Nights",
            artworkUrl = "https://example.com/art.jpg",
            type = DiscoveryItemType.SONG,
            videoId = "dQw4w9WgXcQ",
            durationMs = 215_000L,
            isExplicit = true
        )

        val track = item.toTrack()
        assertEquals("dQw4w9WgXcQ", track.id)
        assertEquals("Velvet Ensemble", track.artist)
        assertEquals("Neon Nights", track.album)
        assertEquals(TrackSource.YOUTUBE, track.source)
        assertTrue(track.isExplicit)
        assertEquals("3:35", formatDurationMs(track.durationMs))
    }

    @Test
    fun equalizerBuiltinPresetsHaveFiveBands() {
        assertTrue(EqualizerState.BUILTIN_PRESETS.containsKey("Velvet Warm"))
        EqualizerState.BUILTIN_PRESETS.values.forEach { levels ->
            assertEquals(5, levels.size)
        }
    }

    @Test
    fun spotifyPlaylistIdExtractsFromUrlAndUri() {
        val httpClient = DownloaderImpl.defaultOkHttpClient()
        val importer = SpotifyPlaylistImporter(httpClient, InnertubeClient(httpClient))
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            importer.extractSpotifyPlaylistId("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc")
        )
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            importer.extractSpotifyPlaylistId("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        )
        assertNull(importer.extractSpotifyPlaylistId("https://example.com/not-spotify"))
    }

    @Test
    fun radioRankerDeduplicatesTitlesFiltersNoiseAndSpreadsArtists() {
        val client = InnertubeClient(DownloaderImpl.defaultOkHttpClient())
        val candidates = listOf(
            Track(id = "seed1", title = "Starlight", artist = "Artist A", source = TrackSource.YOUTUBE),
            Track(id = "dup_remix", title = "Starlight (Lyric Video)", artist = "Artist A", source = TrackSource.YOUTUBE),
            Track(id = "karaoke_1", title = "Moonbeam (Karaoke Version)", artist = "Karaoke Pro", source = TrackSource.YOUTUBE),
            Track(id = "explicit_1", title = "Midnight City", artist = "Artist B", source = TrackSource.YOUTUBE, isExplicit = true),
            Track(id = "a2", title = "Ocean Drive", artist = "Artist A", source = TrackSource.YOUTUBE),
            Track(id = "c1", title = "Electric Dreams", artist = "Artist C", source = TrackSource.YOUTUBE),
            Track(id = "a3", title = "Skyline", artist = "Artist A", source = TrackSource.YOUTUBE)
        )

        val ranked = client.rankAndSpreadRadioQueue(
            seedVideoId = "seed1",
            seedTitle = "Starlight",
            seedArtist = "Artist A",
            candidates = candidates,
            recentlyPlayedIds = setOf("a3"),
            hideExplicit = true
        )

        val ids = ranked.map { it.id }
        assertFalse(ids.contains("seed1"))
        assertFalse(ids.contains("dup_remix"))
        assertFalse(ids.contains("karaoke_1"))
        assertFalse(ids.contains("explicit_1"))
        assertFalse(ids.contains("a3"))
        assertEquals(listOf("c1", "a2"), ids)
    }

    @Test
    fun userSettingsExposeExpectedNetworkAndGlassDefaults() {
        val settings = UserSettings()
        assertEquals(AudioQualityPreference.HIGH, settings.wifiAudioQuality)
        assertEquals(AudioQualityPreference.MEDIUM, settings.mobileAudioQuality)
        assertEquals(SourceOrderMode.LOCAL_FIRST, settings.sourceOrderMode)
        assertTrue(settings.liquidGlassEnabled)
        assertTrue(settings.directSourceStream)
    }

    @Test
    fun lyricsRomanizerDetectsNonLatinScriptsAndParsesMarkedResponses() {
        assertTrue(LyricsRomanizer.containsNonLatinScript("നീയൊരു പുഴയായി"))
        assertTrue(LyricsRomanizer.containsNonLatinScript("तुम ही हो"))
        assertTrue(LyricsRomanizer.containsNonLatinScript("夜に駆ける"))
        assertFalse(LyricsRomanizer.containsNonLatinScript("Midnight drive in Tokyo"))

        val marked = "\uE0000\uE001 neeyoru puzhayayi\n\uE0002\uE001 tum hi ho"
        val parsed = LyricsRomanizer.parseMarkedResponse(marked)
        assertEquals("neeyoru puzhayayi", parsed[0])
        assertEquals("tum hi ho", parsed[2])
        assertNull(parsed[1])

        val romanizer = LyricsRomanizer(DownloaderImpl.defaultOkHttpClient())
        val sampleJson = """
            [
              [
                [null, null, null, "\uE0000\uE001 neeyoru puzhayayi\n"],
                [null, null, "fallback text", null]
              ],
              null,
              "ml"
            ]
        """.trimIndent()
        val extracted = romanizer.extractTranslitFromJson(sampleJson)
        assertTrue(extracted!!.contains("neeyoru puzhayayi"))
    }

    @Test
    fun streamResolverSelectsMatchingUserAgentForClientQueryParam() {
        assertEquals(
            YouTubeStreamResolver.DEFAULT_ANDROID_VR_UA,
            YouTubeStreamResolver.userAgentForStreamUrl("https://rr1.googlevideo.com/videoplayback?c=ANDROID_VR&itag=251")
        )
        assertEquals(
            YouTubeStreamResolver.DEFAULT_IOS_UA,
            YouTubeStreamResolver.userAgentForStreamUrl("https://rr1.googlevideo.com/videoplayback?c=IOS&itag=140")
        )
        assertEquals(
            YouTubeStreamResolver.DEFAULT_ANDROID_MUSIC_UA,
            YouTubeStreamResolver.userAgentForStreamUrl("https://rr1.googlevideo.com/videoplayback?c=ANDROID_MUSIC&itag=251")
        )
        assertEquals(
            YouTubeStreamResolver.DEFAULT_VISIONOS_UA,
            YouTubeStreamResolver.userAgentForStreamUrl("https://rr1.googlevideo.com/videoplayback?c=VISIONOS&itag=251")
        )
        assertEquals(
            YouTubeStreamResolver.DEFAULT_IOS_UA,
            YouTubeStreamResolver.userAgentForStreamUrl("https://rr1.googlevideo.com/videoplayback?itag=251")
        )

        val vrHeaders = YouTubeStreamResolver.buildHeadersForUrl("https://rr1.googlevideo.com/videoplayback?c=ANDROID_VR&itag=251")
        assertEquals(YouTubeStreamResolver.DEFAULT_ANDROID_VR_UA, vrHeaders["User-Agent"])
        assertNull(vrHeaders["Origin"])
        assertNull(vrHeaders["Referer"])

        val webRemixHeaders = YouTubeStreamResolver.buildHeadersForUrl("https://rr1.googlevideo.com/videoplayback?c=WEB_REMIX&itag=251")
        assertEquals("https://music.youtube.com", webRemixHeaders["Origin"])
        assertEquals("https://music.youtube.com/", webRemixHeaders["Referer"])
    }

    @Test
    fun streamResolverFetchesVisitorIdAndResolvesVrOpusStreamWithProbe() {
        var sawVisitorCall = false
        var sawPlayerVisitorHeader = false
        var sawPlayerBodyVisitor = false
        var playerOriginHeader: String? = "unexpected"
        val sawProbeRangeHeaders = mutableListOf<String?>()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                when {
                    urlStr.contains("/youtubei/v1/visitor_id") -> {
                        sawVisitorCall = true
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"responseContext":{"visitorData":"VISITOR_TEST_123"}}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    urlStr.startsWith("https://www.youtube.com/youtubei/v1/player") -> {
                        sawPlayerVisitorHeader = req.header("X-Goog-Visitor-Id") == "VISITOR_TEST_123"
                        playerOriginHeader = req.header("Origin")
                        val buf = Buffer()
                        req.body?.writeTo(buf)
                        val bodyText = buf.readUtf8()
                        sawPlayerBodyVisitor = bodyText.contains("VISITOR_TEST_123")
                        val playerJson = """
                            {
                              "playabilityStatus": { "status": "OK" },
                              "videoDetails": { "lengthSeconds": "210", "title": "Test Song", "author": "Test Artist" },
                              "streamingData": {
                                "adaptiveFormats": [
                                  {
                                    "itag": 251,
                                    "url": "https://rr1.googlevideo.com/videoplayback?c=ANDROID_VR&itag=251&clen=3000000",
                                    "mimeType": "audio/webm; codecs=\"opus\"",
                                    "bitrate": 148000,
                                    "averageBitrate": 136000,
                                    "audioSampleRate": "48000"
                                  }
                                ]
                              }
                            }
                        """.trimIndent()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(playerJson.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    urlStr.startsWith("https://rr1.googlevideo.com/videoplayback") -> {
                        sawProbeRangeHeaders += req.header("Range")
                        val bytes = ByteArray(16 * 1024) { 1 }
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Type", "audio/webm")
                            .body(bytes.toResponseBody("audio/webm".toMediaType()))
                            .build()
                    }
                    else -> Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body(ByteArray(0).toResponseBody(null))
                        .build()
                }
            }
            .build()

        val resolver = YouTubeStreamResolver(httpClient = mockClient)
        val result = runBlocking { resolver.resolve("vid_test_01", AudioQualityPreference.HIGH) }
        assertTrue(result.isSuccess)
        val stream = result.getOrThrow()
        assertTrue(sawVisitorCall)
        assertTrue(sawPlayerVisitorHeader)
        assertTrue(sawPlayerBodyVisitor)
        assertNull(playerOriginHeader)
        assertEquals(listOf("bytes=0-16383", "bytes=1048576-1310719"), sawProbeRangeHeaders)
        assertEquals(136, stream.audioBitrateKbps)
        assertEquals(YouTubeStreamResolver.DEFAULT_ANDROID_VR_UA, stream.userAgent)
    }

    @Test
    fun radioRankerPreservesDifferentArtistsWithSameSongTitle() {
        val client = InnertubeClient(DownloaderImpl.defaultOkHttpClient())
        val candidates = listOf(
            Track(id = "seed_x", title = "Humsafar", artist = "Akhil Sachdeva", source = TrackSource.YOUTUBE),
            Track(id = "dup_lyric", title = "Humsafar (Lyric Video)", artist = "Akhil Sachdeva", source = TrackSource.YOUTUBE),
            Track(id = "other_song", title = "Humsafar", artist = "Sachet Tandon", source = TrackSource.YOUTUBE),
            Track(id = "alt_1", title = "Tera Yaar Hoon Main", artist = "Arijit Singh", source = TrackSource.YOUTUBE)
        )
        val ranked = client.rankAndSpreadRadioQueue(
            seedVideoId = "seed_x",
            seedTitle = "Humsafar",
            seedArtist = "Akhil Sachdeva",
            candidates = candidates,
            recentlyPlayedIds = emptySet(),
            hideExplicit = false
        )
        val ids = ranked.map { it.id }
        assertFalse(ids.contains("dup_lyric"))
        assertTrue(ids.contains("other_song"))
        assertTrue(ids.contains("alt_1"))
    }

    @Test
    fun userSettingsExposeAudiophileAndRefreshRateDefaults() {
        val settings = UserSettings()
        assertEquals(BitPerfectMode.OFF, settings.bitPerfectMode)
        assertTrue(settings.outputPrecision32Bit)
        assertTrue(settings.preferUsbDac)
        assertEquals(120, settings.refreshRateHz)
        assertTrue(settings.playNextOnSwipe)
        assertTrue(settings.dontRepeatInSession)
        assertEquals(1411, AudioQualityPreference.LOSSLESS.targetMaxBitrateKbps)
        assertEquals(-1, PlayerUiState().autoplayStartIndex)
        assertEquals(AppThemeMode.DARK, settings.appThemeMode)
        assertEquals(AppIconVariant.DEFAULT, settings.appIconVariant)
        assertFalse(settings.hideVolumeBar)
        assertTrue(settings.fullScreenCollectionCover)
        assertFalse(settings.exportCompatibleDownloads)
        assertFalse(settings.keepPlaylistsUpdated)
    }

    @Test
    fun jioSaavnDecryptsDesUrlAndUpgrades320KbpsWhilePreservingQuery() {
        val rawUrl = "https://aac.saavncdn.com/123/abc_96.mp4?Expires=1700000"
        val key = SecretKeySpec("38346591".toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = Base64.getEncoder().encodeToString(cipher.doFinal(rawUrl.toByteArray(Charsets.UTF_8)))

        val decrypted = JioSaavnClient.decryptUrl(encrypted)
        assertEquals(rawUrl, decrypted)

        val upgraded = JioSaavnClient.selectBestSaavnStream(decrypted, supports320 = true)
        assertEquals("https://aac.saavncdn.com/123/abc_320.mp4?Expires=1700000", upgraded?.url)
        assertEquals(320, upgraded?.kbps)

        val capped = JioSaavnClient.selectBestSaavnStream(decrypted, supports320 = false)
        assertEquals(rawUrl, capped?.url)
        assertEquals(96, capped?.kbps)
    }

    @Test
    fun addonAndNetworkShareHelpersNormalizeAndParseXml() {
        assertEquals("https://addon.example.com", AddonClient.normalizeBaseUrl("addon.example.com/manifest.json/"))
        val encoded = AddonClient.encodeAddonTrackId("tidal_proxy", "trk_99")
        assertEquals("tidal_proxy" to "trk_99", AddonClient.decodeAddonTrackId(encoded))

        assertEquals("https://nas.local/music", WebDavConfig.normalizeUrl("nas.local/music/"))
        assertEquals("Basic dXNlcjpwYXNz", WebDavConfig.basicAuthHeader("user", "pass"))
        assertEquals(
            "https://nas.local/music/song.flac",
            WebDavConfig.fileUrlOf(WebDavConfig.idFor("https://nas.local/music/song.flac"))
        )

        val multiStatus = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/music/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/music/01%20-%20Aurora.flac</D:href>
                <D:propstat><D:prop><D:resourcetype/></D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent().toByteArray()
        val davEntries = WebDavClient(DownloaderImpl.defaultOkHttpClient())
            .parseMultiStatus("https://nas.local/music/", multiStatus)
        assertEquals(1, davEntries.size)
        assertFalse(davEntries[0].isCollection)
        assertEquals("https://nas.local/music/01%20-%20Aurora.flac", davEntries[0].url)

        assertEquals("192.168.1.50" to 445, SmbConfig.splitHostPort("smb://192.168.1.50/music"))
        assertEquals("::1" to 1445, SmbConfig.splitHostPort("[::1]:1445"))
        assertEquals("Albums/Track.flac", SmbConfig.relativePath("smb://nas/Music/Albums/Track.flac", "Music"))
    }

    @Test
    fun versionAudioAlignerFindsExactSyntheticLagViaFftCorrelation() {
        val len = 600
        val source = FloatArray(len) { idx ->
            val peak1 = kotlin.math.exp(-((idx - 120.0) * (idx - 120.0)) / 18.0)
            val peak2 = kotlin.math.exp(-((idx - 310.0) * (idx - 310.0)) / 24.0) * 0.7
            val peak3 = kotlin.math.exp(-((idx - 440.0) * (idx - 440.0)) / 16.0) * 0.9
            (0.05 + peak1 + peak2 + peak3).toFloat()
        }
        val trueLag = 42
        val target = FloatArray(len) { idx ->
            val srcIdx = idx - trueLag
            if (srcIdx in source.indices) source[srcIdx] else 0.05f
        }
        val corr = VersionAudioAligner.crossCorrelate(source, target, hopMs = 20.0, maxLagSec = 10.0)
        assertEquals(trueLag, corr.lagFrames)
        assertTrue("Expected high correlation confidence but got ${corr.confidence}", corr.confidence > 0.9)
    }

    @Test
    fun translationGenresAndRelayUrlHelpersBehaveAsDesigned() {
        val joined = "Hello\n\uE0000001\uE001World\n\uE0000002\uE001Again"
        assertEquals(listOf("Hello", "World", "Again"), LyricsTranslator.splitMarked(joined))
        assertEquals("es", resolveTargetTranslationTag("es", "en"))
        assertEquals("ml", resolveTargetTranslationTag("", "ml"))

        assertEquals("Hip-Hop", ArtistGenreClient.canonicalGenre("hiphop"))
        assertEquals("Bollywood", ArtistGenreClient.canonicalGenre("filmi"))
        assertNull(ArtistGenreClient.canonicalGenre("seen live"))

        val valid = ListenTogetherRelayClient.parseAndNormalizeServerUrl("relay.velvet.audio:8443/v1/")
        assertTrue(valid is ServerUrlValidationResult.Valid)
        assertEquals("https://relay.velvet.audio:8443/v1", (valid as ServerUrlValidationResult.Valid).normalizedUrl)
        assertTrue(ListenTogetherRelayClient.parseAndNormalizeServerUrl("ftp://bad.host") is ServerUrlValidationResult.Invalid)
    }

    @Test
    fun motionCoverExtractorFindsEditorialVideoAndDiscoveryCarriesArtistId() {
        val sampleHtml = """
            <div class="artwork">
              <amp-ambient-video class="editorial-video svelte-k5wvu3 editorial-video--cover" src="https://mvod.itunes.apple.com/itunes-assets/HLSMusic116/v4/f6/c0/52/P380938669_default.m3u8"></amp-ambient-video>
            </div>
        """.trimIndent()
        val client = MotionCoverClient(DownloaderImpl.defaultOkHttpClient())
        assertEquals(
            "https://mvod.itunes.apple.com/itunes-assets/HLSMusic116/v4/f6/c0/52/P380938669_default.m3u8",
            client.extractMvodUrlFromHtml(sampleHtml)
        )
        assertNull(client.extractMvodUrlFromHtml("<html><body>No animated art</body></html>"))

        val discovery = DiscoveryItem(
            id = "xTvyyoF_LZY",
            title = "Shape of You",
            subtitle = "Ed Sheeran • ÷ (Deluxe)",
            artworkUrl = null,
            type = DiscoveryItemType.SONG,
            videoId = "xTvyyoF_LZY",
            artistId = "UC0C-w0YjGpqDXGB8IHb662A"
        )
        assertEquals("UC0C-w0YjGpqDXGB8IHb662A", discovery.toTrack().artistId)
    }

    @Test
    fun streamResolverFallsBackFrom403OpusToWorkingM4aAndInvalidatesCache() = runBlocking {
        var opusCalls = 0
        var m4aCalls = 0
        var playerCalls = 0
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    url.contains("visitor_id") -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"responseContext":{"visitorData":"test_vd"}}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    url.contains("/youtubei/v1/player") -> {
                        playerCalls += 1
                        val tag = "v$playerCalls"
                        val json = """
                            {
                              "playabilityStatus": {"status": "OK"},
                              "videoDetails": {"lengthSeconds": "200", "title": "Track", "author": "Artist"},
                              "streamingData": {
                                "adaptiveFormats": [
                                  {"url": "https://cdn.example.com/opus_$tag?clen=3000000", "mimeType": "audio/webm; codecs=\"opus\"", "bitrate": 160000},
                                  {"url": "https://cdn.example.com/m4a_$tag?clen=3000000", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000}
                                ]
                              }
                            }
                        """.trimIndent()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(json.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    url.contains("opus_") -> {
                        opusCalls += 1
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(403)
                            .message("Forbidden")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                    url.contains("m4a_") -> {
                        m4aCalls += 1
                        val bytes = ByteArray(5000) { 1 }
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Type", "audio/mp4")
                            .body(bytes.toResponseBody("audio/mp4".toMediaType()))
                            .build()
                    }
                    else -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(404).message("Not Found").body(ByteArray(0).toResponseBody(null)).build()
                }
            }
            .build()

        val resolver = YouTubeStreamResolver(mockHttp)
        val first = resolver.resolve("testVid1234", AudioQualityPreference.HIGH).getOrThrow()
        assertEquals("https://cdn.example.com/m4a_v1?clen=3000000", first.audioUrl)
        assertTrue(opusCalls >= 1)
        assertEquals(2, m4aCalls)

        // Cached hit does not trigger another /player call
        val cached = resolver.resolve("testVid1234", AudioQualityPreference.HIGH).getOrThrow()
        assertEquals(1, playerCalls)
        assertEquals(first.audioUrl, cached.audioUrl)

        // Cache invalidation forces a fresh resolution on retry
        resolver.invalidateCache("testVid1234")
        val refreshed = resolver.resolve("testVid1234", AudioQualityPreference.HIGH).getOrThrow()
        assertTrue(playerCalls >= 2)
        assertEquals("https://cdn.example.com/m4a_v2?clen=3000000", refreshed.audioUrl)
    }

    @Test
    fun streamResolverRejectsOneMb403TrapAndSettingsEnableAppLogAndCellularCanvasByDefault() = runBlocking {
        val settings = UserSettings()
        assertTrue(settings.appLoggingEnabled)
        assertTrue(settings.canvasOverCellular)

        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val rng = req.header("Range").orEmpty()
                when {
                    url.contains("visitor_id") -> Response.Builder()
                        .request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body("""{"responseContext":{"visitorData":"vd_trap"}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                    url.contains("/youtubei/v1/player") -> {
                        val json = """
                            {
                              "playabilityStatus": {"status": "OK"},
                              "videoDetails": {"lengthSeconds": "200", "title": "TrapSong", "author": "Artist"},
                              "streamingData": {
                                "adaptiveFormats": [
                                  {"url": "https://rr1.googlevideo.com/videoplayback?id=trap&clen=3000000", "mimeType": "audio/webm; codecs=\"opus\"", "bitrate": 160000},
                                  {"url": "https://rr1.googlevideo.com/videoplayback?id=good&clen=3000000", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000}
                                ]
                              }
                            }
                        """.trimIndent()
                        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                            .body(json.toResponseBody("application/json".toMediaType())).build()
                    }
                    url.contains("id=trap") -> {
                        val code = if (rng.startsWith("bytes=1048576")) 403 else 206
                        val bodyBytes = if (code == 206) ByteArray(8192) { 1 } else ByteArray(0)
                        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("Trap")
                            .header("Content-Type", "audio/webm")
                            .body(bodyBytes.toResponseBody("audio/webm".toMediaType())).build()
                    }
                    url.contains("id=good") -> {
                        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(206).message("Partial")
                            .header("Content-Type", "audio/mp4")
                            .body(ByteArray(8192) { 2 }.toResponseBody("audio/mp4".toMediaType())).build()
                    }
                    else -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(404).message("NF")
                        .body(ByteArray(0).toResponseBody(null)).build()
                }
            }
            .build()

        val resolver = YouTubeStreamResolver(mockHttp)
        val picked = resolver.resolve("trapVid9999", AudioQualityPreference.HIGH).getOrThrow()
        assertEquals("https://rr1.googlevideo.com/videoplayback?id=good&clen=3000000", picked.audioUrl)
    }
}
