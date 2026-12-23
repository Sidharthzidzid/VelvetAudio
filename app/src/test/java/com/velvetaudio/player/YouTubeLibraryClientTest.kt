package com.velvetaudio.player

import com.velvetaudio.player.data.remote.youtube.YouTubeApiException
import com.velvetaudio.player.data.remote.youtube.YouTubeLibraryClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class YouTubeLibraryClientTest {
    private fun client(reply: (Request) -> Pair<Int, String>): YouTubeLibraryClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("www.googleapis.com", request.url.host)
            assertEquals("Bearer test-token", request.header("Authorization"))
            assertNull(request.header("Cookie"))
            val (code, body) = reply(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("test").body(body.toResponseBody()).build()
        }.build()
        return YouTubeLibraryClient(http)
    }

    @Test
    fun verifiesChannelBeforeConnecting() = runBlocking {
        val api = client { request ->
            assertEquals("/youtube/v3/channels", request.url.encodedPath)
            assertEquals("true", request.url.queryParameter("mine"))
            200 to """{"items":[{"id":"channel","snippet":{"title":"Test artist","customUrl":"@artist"}}]}"""
        }
        val profile = api.profile("test-token")
        assertEquals("Test artist", profile.name)
        assertEquals("@artist", profile.handle)
    }

    @Test
    fun rejectsMissingChannelAndExpiredGrant() {
        assertThrows(IOException::class.java) {
            runBlocking { client { 200 to """{"items":[]}""" }.profile("test-token") }
        }
        val error = assertThrows(YouTubeApiException::class.java) {
            runBlocking { client { 401 to "{}" }.profile("test-token") }
        }
        assertEquals(401, error.status)
    }

    @Test
    fun followsPlaylistPagesAndPreservesOrderWhenVideosAreUnavailable() = runBlocking {
        val api = client { request ->
            when (request.url.pathSegments.last()) {
                "playlistItems" -> {
                    assertEquals("PL-example", request.url.queryParameter("playlistId"))
                    if (request.url.queryParameter("pageToken") == null) {
                        200 to """{"items":[{"id":"1","contentDetails":{"videoId":"b"}},{"id":"2","contentDetails":{"videoId":"missing"}},{"id":"3","contentDetails":{"videoId":"a"}}],"nextPageToken":"next"}"""
                    } else {
                        assertEquals("next", request.url.queryParameter("pageToken"))
                        200 to """{"items":[{"id":"4","contentDetails":{"videoId":"c"}}]}"""
                    }
                }
                "videos" -> {
                    val ids = request.url.queryParameter("id")!!.split(",").filter { it != "missing" }.sorted()
                    val items = ids.joinToString(",") { id ->
                        """{"id":"$id","snippet":{"title":"$id","channelTitle":"Artist"},"contentDetails":{"duration":"PT2M5S"}}"""
                    }
                    200 to """{"items":[$items]}"""
                }
                else -> error("Unexpected resource")
            }
        }
        val tracks = api.playlistTracks("test-token", "PL-example")
        assertEquals(listOf("b", "a", "c"), tracks.map { it.id })
        assertEquals(125_000L, tracks.first().durationMs)
    }

    @Test
    fun propagatesFailureOnLaterPage() {
        val api = client { request ->
            if (request.url.queryParameter("pageToken") == null) {
                200 to """{"items":[],"nextPageToken":"next"}"""
            } else {
                503 to "{}"
            }
        }
        val error = assertThrows(YouTubeApiException::class.java) {
            runBlocking { api.playlistTracks("test-token", "PL-example") }
        }
        assertEquals(503, error.status)
    }
}
