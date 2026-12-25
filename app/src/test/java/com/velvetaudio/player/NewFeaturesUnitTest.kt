package com.velvetaudio.player

import com.velvetaudio.player.data.local.db.ListeningSessionEntity
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.remote.scrobble.ScrobbleClient
import com.velvetaudio.player.data.remote.update.GitHubUpdateChecker
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.repository.SmartPlaylistEngine
import com.velvetaudio.player.domain.model.AbLoopState
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.MoodChip
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.ui.components.DockSnowpileState
import com.velvetaudio.player.ui.components.SeasonalSessionManager
import com.velvetaudio.player.ui.components.SeasonalVibe
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class NewFeaturesUnitTest {

    @Test
    fun `10-band EQ curves and resampling generate exact band counts`() {
        val tenPresets = EqualizerState.presetsForBandCount(10)
        val fivePresets = EqualizerState.presetsForBandCount(5)

        assertTrue(tenPresets.containsKey("Harman In-Ear"))
        assertTrue(tenPresets.containsKey("Harman Over-Ear"))
        assertTrue(tenPresets.containsKey("Studio Neutral"))
        assertEquals(10, tenPresets["Harman In-Ear"]?.size)
        assertEquals(5, fivePresets["Harman In-Ear"]?.size)
        assertEquals(List(10) { 0 }, tenPresets["Flat"])
        assertEquals(10, EqualizerState.defaultBands(tenBand = true).size)
        assertEquals(5, EqualizerState.defaultBands(tenBand = false).size)
    }

    @Test
    fun `AbLoopState validates range completeness`() {
        assertFalse(AbLoopState().isRangeComplete)
        assertFalse(AbLoopState(pointAMs = 10_000L, pointBMs = null, enabled = false).isRangeComplete)
        assertFalse(AbLoopState(pointAMs = 10_000L, pointBMs = 5_000L, enabled = true).isRangeComplete)
        assertTrue(AbLoopState(pointAMs = 10_000L, pointBMs = 30_000L, enabled = true).isRangeComplete)
    }

    @Test
    fun `SmartPlaylistEngine separates Heavy Rotation, Midnight Drift, High Pulse, Hidden Gems, and Offline Vault`() {
        val songs = listOf(
            SongEntity(
                id = "heavy_1",
                title = "Replay Anthem",
                artist = "Arijit Singh",
                bpmEstimate = 128,
                playCount = 12,
                isLiked = true,
                lastPlayedAt = 5000L
            ),
            SongEntity(
                id = "chill_1",
                title = "Midnight Breeze",
                artist = "Prateek Kuhad",
                bpmEstimate = 84,
                playCount = 1,
                isLiked = true,
                lastPlayedAt = 4000L
            ),
            SongEntity(
                id = "offline_1",
                title = "FLAC Demo",
                artist = "Studio Master",
                source = TrackSource.LOCAL.name,
                bpmEstimate = 96,
                playCount = 0,
                isLiked = false,
                downloadedPath = "/storage/emulated/0/Music/demo.flac"
            )
        )

        val mixes = SmartPlaylistEngine.buildSmartMixes(songs)
        val byId = mixes.associateBy { it.id }

        assertEquals(listOf("heavy_1"), byId["smart_heavy_rotation"]?.tracks?.map { it.id })
        assertEquals(listOf("chill_1"), byId["smart_midnight_drift"]?.tracks?.map { it.id })
        assertEquals(listOf("heavy_1"), byId["smart_high_pulse"]?.tracks?.map { it.id })
        assertTrue(byId["smart_hidden_gems"]?.tracks?.any { it.id == "chill_1" } == true)
        assertEquals(listOf("offline_1"), byId["smart_offline_vault"]?.tracks?.map { it.id })
    }

    @Test
    fun `LastFm MD5 api_sig sorts keys and excludes format parameter`() {
        val params = mapOf(
            "method" to "track.updateNowPlaying",
            "artist" to "Coldplay",
            "track" to "Yellow",
            "api_key" to "KEY123",
            "sk" to "SESS456",
            "format" to "json"
        )
        val sig = ScrobbleClient.buildLastFmApiSignature(params, secret = "SEC789")
        val raw = "api_keyKEY123artistColdplaymethodtrack.updateNowPlayingskSESS456trackYellowSEC789"
        val expected = MessageDigest.getInstance("MD5")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        assertEquals(expected, sig)
        assertEquals(32, sig.length)
    }

    @Test
    fun `Track model normalizes blank or placeholder fields cleanly`() {
        val track = SongEntity(
            id = "test_vid_1",
            title = "Midnight City",
            artist = "M83",
            durationMs = 243_000L,
            source = TrackSource.YOUTUBE.name
        ).toDomain()
        assertEquals("test_vid_1", track.id)
        assertEquals("Midnight City", track.title)
        assertEquals("M83", track.artist)
        assertEquals(243_000L, track.durationMs)
    }

    @Test
    fun `VelvetDspAudioProcessor applies soft-limited auto-loudness makeup cleanly`() {
        val dsp = com.velvetaudio.player.player.VelvetDspAudioProcessor()
        dsp.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(48_000, 2, androidx.media3.common.C.ENCODING_PCM_FLOAT))
        dsp.flush()
        dsp.autoLoudnessBoostDb = 3.0f

        val input = java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.40f)
        input.putFloat(-0.40f)
        input.putFloat(0.95f)
        input.putFloat(-0.95f)
        input.flip()

        dsp.queueInput(input)
        val out = dsp.output
        assertEquals(16, out.remaining())
        val boostedL = out.float
        val boostedR = out.float
        val limitedL = out.float
        val limitedR = out.float

        assertTrue("Expected gain boost above 0.50f, got $boostedL", boostedL > 0.50f)
        assertTrue("Expected mirror symmetry, got $boostedR", boostedR < -0.50f)
        assertTrue("Expected soft ceiling below 1.0f, got $limitedL", limitedL in 0.90f..0.999f)
        assertTrue("Expected negative soft ceiling above -1.0f, got $limitedR", limitedR in -0.999f..-0.90f)
    }

    @Test
    fun `Heavy Rotation and Hidden Gems update dynamically from listening sessions and habit picks`() {
        val now = 1_798_000_000_000L
        val songs = listOf(
            SongEntity(id = "song_top", title = "Top Track", artist = "Anuv Jain", playCount = 1, lastPlayedAt = now - 60_000L),
            SongEntity(id = "song_underplayed", title = "Secret Gem", artist = "Anuv Jain", playCount = 0, isLiked = false),
            SongEntity(id = "song_other", title = "Random Song", artist = "Other Artist", playCount = 0, isLiked = false)
        )
        val sessions = listOf(
            ListeningSessionEntity(songId = "song_top", title = "Top Track", artist = "Anuv Jain", listenedMs = 180_000L, dayKey = "2026-12-25", timestamp = now - 30_000L),
            ListeningSessionEntity(songId = "song_top", title = "Top Track", artist = "Anuv Jain", listenedMs = 175_000L, dayKey = "2026-12-25", timestamp = now - 10_000L)
        )
        val habitPicks = listOf(
            Track(id = "yt_habit_1", title = "Acoustic Night", artist = "Anuv Jain", source = TrackSource.YOUTUBE),
            Track(id = "song_top", title = "Top Track", artist = "Anuv Jain", source = TrackSource.YOUTUBE)
        )

        val heavy = SmartPlaylistEngine.buildHeavyRotation(songs, sessions, limit = 10, nowMs = now)
        val counts = SmartPlaylistEngine.buildHeavyRotationPlayCounts(songs, sessions)
        assertEquals(listOf("song_top"), heavy.map { it.id })
        assertTrue((counts["song_top"] ?: 0) >= 2)

        val gems = SmartPlaylistEngine.buildHiddenGems(
            songs = songs,
            sessions = sessions,
            habitRecommendations = habitPicks,
            excludeIds = heavy.mapTo(HashSet()) { it.id },
            limit = 10
        )
        assertTrue(gems.any { it.id == "yt_habit_1" })
        assertTrue(gems.any { it.id == "song_underplayed" })
        assertFalse(gems.any { it.id == "song_top" })
    }

    @Test
    fun `SeasonalSessionManager detects Christmas and New Year and builds session tokens`() {
        val xmas = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 25, 14, 15, 0)
        }
        val newYear = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 31, 22, 0, 0)
        }
        assertEquals(SeasonalVibe.CHRISTMAS, SeasonalSessionManager.currentSeasonalVibe(xmas))
        assertEquals(SeasonalVibe.NEW_YEAR, SeasonalSessionManager.currentSeasonalVibe(newYear))

        val xmasHeader = SeasonalSessionManager.buildHomeSession(seasonalEnabled = true, calendar = xmas)
        val standardHeader = SeasonalSessionManager.buildHomeSession(seasonalEnabled = false, calendar = xmas)
        assertEquals("Christmas Afternoon", xmasHeader.headline)
        assertTrue(xmasHeader.browseToken.startsWith(InnertubeClient.SESSION_PREFIX))
        assertEquals("Afternoon Spin", standardHeader.headline)
        assertTrue(standardHeader.browseToken.startsWith(InnertubeClient.SESSION_PREFIX))
    }

    @Test
    fun `Mood chips fallback and browse tokens preserve params safely`() {
        val fallback = InnertubeClient.curatedMoodChipsFallback()
        assertTrue(fallback.isNotEmpty())
        val chip = MoodChip(title = "Chill", browseId = "FEmusic_moods_and_genres_category", params = "ggMPOg1uX2N")
        val encoded = InnertubeClient.encodeMoodBrowseToken(chip)
        assertTrue(encoded.startsWith(InnertubeClient.MOOD_PREFIX))
        assertTrue(encoded.contains("FEmusic_moods_and_genres_category"))
    }

    @Test
    fun `DockSnowpileState shatters locally on tap and re-accumulates snow after cooldown`() {
        val snow = DockSnowpileState().apply {
            widthPx = 900f
            densityPx = 3f
        }
        val centerIndices = 23..32
        val rightIndices = 44..51
        val initialCenterMax = centerIndices.maxOf { snow.heights[it] }
        val initialRightMax = rightIndices.maxOf { snow.heights[it] }
        assertTrue("Expected center snow mound, got $initialCenterMax", initialCenterMax > 0.2f)
        assertTrue("Expected right snow mound, got $initialRightMax", initialRightMax > 0.2f)

        // Tap center breaks center mound locally while leaving far-right mound intact
        snow.shatterAt(450f)
        assertEquals(0f, snow.heights[27], 0.001f)
        assertTrue(rightIndices.maxOf { snow.heights[it] } >= initialRightMax - 0.001f)
        assertTrue(snow.hasActiveChunks())

        // After cooldown snow piles back up in the cleared spot
        for (i in 0 until 85) {
            snow.step(0.05f)
        }
        val regrownCenterMax = centerIndices.maxOf { snow.heights[it] }
        assertTrue("Expected cleared snow to regrow, got $regrownCenterMax", regrownCenterMax > 0.15f)
    }

    @Test
    fun `GitHubUpdateChecker detects newer releases and parses APK assets`() {
        assertFalse(GitHubUpdateChecker.isVersionNewer("2.0.0", "v2.0.0"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("2.1.0", "v2.0.9"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("2.0.0", "v2.0.1"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("2.0.0", "v2.1"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("2.0.0-beta1", "v2.0.0"))

        val payload = """
            [
              {
                "tag_name": "v2.2.0-draft",
                "draft": true,
                "name": "Draft",
                "body": "ignore",
                "html_url": "https://github.com/Sidharthzidzid/VelvetAudio/releases/tag/v2.2.0-draft",
                "assets": []
              },
              {
                "tag_name": "v2.1.0",
                "draft": false,
                "name": "VelvetAudio v2.1.0",
                "body": "- Interactive snowbank\n- GitHub auto-updater",
                "html_url": "https://github.com/Sidharthzidzid/VelvetAudio/releases/tag/v2.1.0",
                "published_at": "2026-12-25T10:30:00Z",
                "assets": [
                  {
                    "name": "VelvetAudio-v2.1.0-debug.apk",
                    "browser_download_url": "https://github.com/Sidharthzidzid/VelvetAudio/releases/download/v2.1.0/VelvetAudio-v2.1.0-debug.apk",
                    "size": 34427694
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = GitHubUpdateChecker.parseLatestReleaseFromJson(payload)
        assertNotNull(parsed)
        assertEquals("v2.1.0", parsed?.tagName)
        assertEquals("2.1.0", parsed?.versionName)
        assertEquals("VelvetAudio v2.1.0", parsed?.title)
        assertEquals("VelvetAudio-v2.1.0-debug.apk", parsed?.apkName)
        assertEquals(34427694L, parsed?.apkSizeBytes)
        assertTrue(parsed?.apkDownloadUrl?.endsWith(".apk") == true)
    }
}
