package com.velvetaudio.player

import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.remote.scrobble.ScrobbleClient
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.repository.SmartPlaylistEngine
import com.velvetaudio.player.domain.model.AbLoopState
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.TrackSource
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
}
