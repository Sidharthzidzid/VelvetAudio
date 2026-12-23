package com.velvetaudio.player

import com.velvetaudio.player.data.remote.artwork.MotionCoverMatcher
import com.velvetaudio.player.data.remote.artwork.MotionCoverSource
import com.velvetaudio.player.data.remote.artwork.ResolvedMotionCandidate
import com.velvetaudio.player.data.remote.artwork.TidalCanvasSource
import com.velvetaudio.player.data.remote.spotify.SpotifyCanvasClient
import okhttp3.OkHttpClient
import com.velvetaudio.player.domain.model.isPlaceholderArtistName
import com.velvetaudio.player.domain.model.parseDiscoverySubtitle
import com.velvetaudio.player.domain.model.splitArtistCredits
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class SpotifyCanvasClientTest {

    @Test
    fun `encodeCanvasRequestProto serializes track URIs into valid EntityCanvazRequest wire format`() {
        val uri = "spotify:track:7qiZfU4dY1lWllzX7mPBI3"
        val encoded = SpotifyCanvasClient.encodeCanvasRequestProto(listOf(uri))

        val uriBytes = uri.toByteArray(StandardCharsets.UTF_8)
        val inner = byteArrayOf(0x0A, uriBytes.size.toByte()) + uriBytes
        val expected = byteArrayOf(0x0A, inner.size.toByte()) + inner

        assertArrayEquals(expected, encoded)
    }

    @Test
    fun `decodeCanvasResponseProto extracts canvas url, track uri, artist, and skips ttl`() {
        fun fieldString(field: Int, value: String): ByteArray {
            val b = value.toByteArray(StandardCharsets.UTF_8)
            return byteArrayOf(((field shl 3) or 2).toByte(), b.size.toByte()) + b
        }

        val artistMsg = fieldString(2, "Ed Sheeran")
        val canvasMsg = ByteArrayOutputStream().apply {
            write(fieldString(1, "canvas_123"))
            write(fieldString(2, "https://canvaz.scdn.co/upload/artist/abc.cnvs.mp4"))
            write(byteArrayOf((4 shl 3).toByte(), 2)) // VIDEO_LOOPING
            write(fieldString(5, "spotify:track:7qiZfU4dY1lWllzX7mPBI3"))
            write(byteArrayOf(((6 shl 3) or 2).toByte(), artistMsg.size.toByte()))
            write(artistMsg)
        }.toByteArray()

        val responseBytes = ByteArrayOutputStream().apply {
            write(byteArrayOf(((1 shl 3) or 2).toByte(), canvasMsg.size.toByte()))
            write(canvasMsg)
            write(byteArrayOf(0x10, 0x90.toByte(), 0x1C)) // ttl_in_seconds = 3600
        }.toByteArray()

        val parsed = SpotifyCanvasClient.decodeCanvasResponseProto(responseBytes)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("canvas_123", item.id)
        assertTrue(item.url.endsWith(".cnvs.mp4"))
        assertEquals("spotify:track:7qiZfU4dY1lWllzX7mPBI3", item.trackUri)
        assertEquals("Ed Sheeran", item.artistName)
    }

    @Test
    fun `parseDiscoverySubtitle skips Song and Video media labels and extracts artist cleanly`() {
        val (artist1, album1) = parseDiscoverySubtitle(
            "Song • Jakes Bejoy, Sid Sriram, Mohammed Maqbool Mansoor & Muthu • Asalayavale (From \"Khalifa\") • 5:01"
        )
        assertEquals("Jakes Bejoy, Sid Sriram, Mohammed Maqbool Mansoor & Muthu", artist1)
        assertEquals("Asalayavale (From \"Khalifa\")", album1)

        val (artist2, album2) = parseDiscoverySubtitle("Video • Ed Sheeran • 6.2B views")
        assertEquals("Ed Sheeran", artist2)
        assertEquals(null, album2)

        assertTrue(isPlaceholderArtistName("Song"))
        assertFalse(isPlaceholderArtistName("Jakes Bejoy"))
    }

    @Test
    fun `splitArtistCredits extracts individual collaborators including feat credits`() {
        val credits1 = splitArtistCredits("Jakes Bejoy, Sid Sriram, Mohammed Maqbool Mansoor & Muthu")
        assertEquals(listOf("Jakes Bejoy", "Sid Sriram", "Mohammed Maqbool Mansoor", "Muthu"), credits1)

        val credits2 = splitArtistCredits("Camila Cabello", "Havana (feat. Young Thug)")
        assertEquals(listOf("Camila Cabello", "Young Thug"), credits2)
    }

    @Test
    fun `extractPathfinderTrackCandidates parses real Spotify Pathfinder track nodes`() {
        val sampleJson = """
            {
              "data": {
                "searchV2": {
                  "topResults": {
                    "items": [
                      {
                        "item": {
                          "data": {
                            "uri": "spotify:track:50VZxKGM9I6VfHYGXKaAJn",
                            "name": "Asalayavale (From \"Khalifa\")",
                            "artists": {
                              "items": [
                                { "profile": { "name": "Jakes Bejoy" } },
                                { "profile": { "name": "Sid Sriram" } }
                              ]
                            },
                            "duration": { "totalMilliseconds": 301000 }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val parsed = SpotifyCanvasClient.extractPathfinderTrackCandidates(Json.parseToJsonElement(sampleJson))
        assertEquals(1, parsed.size)
        assertEquals("spotify:track:50VZxKGM9I6VfHYGXKaAJn", parsed.first().uri)
        assertEquals(listOf("Jakes Bejoy", "Sid Sriram"), parsed.first().artists)
        assertEquals(301000L, parsed.first().durationMs)
    }

    @Test
    fun `parseCanvasGraphQlResponse handles Found NoCanvas and stale PersistedQueryNotFound`() {
        val foundJson = """
            {"data":{"trackUnion":{"canvas":{"url":"https://canvaz.scdn.co/upload/x/y.cnvs.mp4","type":"VIDEO_LOOPING"}}}}
        """.trimIndent()
        val found = SpotifyCanvasClient.parseCanvasGraphQlResponse(foundJson)
        assertTrue(found is SpotifyCanvasClient.CanvasQueryAnswer.Found)
        assertEquals("https://canvaz.scdn.co/upload/x/y.cnvs.mp4", (found as SpotifyCanvasClient.CanvasQueryAnswer.Found).url)

        val staleJson = """{"errors":[{"message":"PersistedQueryNotFound"}]}"""
        val stale = SpotifyCanvasClient.parseCanvasGraphQlResponse(staleJson)
        assertTrue(stale is SpotifyCanvasClient.CanvasQueryAnswer.Failed)
        assertTrue((stale as SpotifyCanvasClient.CanvasQueryAnswer.Failed).staleHash)

        val imageOnly = """{"data":{"trackUnion":{"canvas":{"url":"https://i.scdn.co/image/abc","type":"IMAGE"}}}}"""
        assertTrue(SpotifyCanvasClient.parseCanvasGraphQlResponse(imageOnly) is SpotifyCanvasClient.CanvasQueryAnswer.NoCanvas)
    }

    @Test
    fun `findCanvasQueryHash scrapes bundle hash and TidalCanvasSource expands videoCover UUID`() {
        val js = """e("artistOverview","query","aaa111"),e("canvas","query","575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f")"""
        assertEquals("575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f", SpotifyCanvasClient.findCanvasQueryHash(js))

        val tidal = TidalCanvasSource(OkHttpClient())
        assertEquals(
            "https://resources.tidal.com/videos/1111/2222/3333/4444/5555/1280x1280.mp4",
            tidal.coverUrl("1111-2222-3333-4444-5555")
        )
        assertEquals(null, tidal.coverUrl("invalid"))
    }

    @Test
    fun `ResolvedMotionCandidate validates title and multi-credit performers safely`() {
        val candidate = ResolvedMotionCandidate(
            url = "https://canvaz.scdn.co/upload/x/0b06.cnvs.mp4",
            title = "Asalayavale (From \"Khalifa\")",
            artist = "Jakes Bejoy, Sid Sriram",
            source = MotionCoverSource.SPOTIFY
        )
        assertTrue(candidate.matches("Asalayavale", "Jakes Bejoy, Sid Sriram, Mohammed Maqbool Mansoor & Muthu", null))
        assertFalse(candidate.matches("Different Song", "Jakes Bejoy, Sid Sriram", null))
        assertFalse(candidate.matches("Asalayavale", "Ed Sheeran", null))
        assertEquals("Asalayavale", MotionCoverMatcher.cleanReleaseTitle("Asalayavale (From \"Khalifa\")"))
    }
}
