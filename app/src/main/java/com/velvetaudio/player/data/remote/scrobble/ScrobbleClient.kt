package com.velvetaudio.player.data.remote.scrobble

import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.TreeMap

class ScrobbleClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun validateListenBrainzToken(token: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = token.trim()
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Token required"))
        val req = Request.Builder()
            .url("$LISTENBRAINZ_BASE/1/validate-token")
            .header("Authorization", "Token $clean")
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    AppLogger.w("ScrobbleClient", "validateListenBrainzToken HTTP ${res.code}")
                    error("ListenBrainz HTTP ${res.code}")
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val valid = obj["valid"]?.jsonPrimitive?.booleanOrNull == true
                if (!valid) {
                    AppLogger.w("ScrobbleClient", "validateListenBrainzToken rejected token")
                    error("Invalid ListenBrainz token")
                }
                val name = obj["user_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "ListenBrainz User"
                AppLogger.i("ScrobbleClient", "ListenBrainz connected user=$name")
                name
            }
        }
    }

    suspend fun submitListenBrainz(
        token: String,
        track: Track,
        isNowPlaying: Boolean,
        listenedAtSec: Long = System.currentTimeMillis() / 1000L
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = token.trim()
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Token required"))
        val payloadObj = buildJsonObject {
            put("listen_type", if (isNowPlaying) "playing_now" else "single")
            put("payload", buildJsonArray {
                add(buildJsonObject {
                    if (!isNowPlaying) put("listened_at", listenedAtSec)
                    put("track_metadata", buildJsonObject {
                        put("artist_name", track.artist)
                        put("track_name", track.title)
                        track.album?.takeIf { it.isNotBlank() }?.let { put("release_name", it) }
                        put("additional_info", buildJsonObject {
                            put("media_player", "VelvetAudio")
                            if (track.durationMs > 0L) {
                                put("duration_ms", track.durationMs)
                            }
                        })
                    })
                })
            })
        }
        val req = Request.Builder()
            .url("$LISTENBRAINZ_BASE/1/submit-listens")
            .header("Authorization", "Token $clean")
            .post(payloadObj.toString().toRequestBody(jsonMedia))
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    AppLogger.w("ScrobbleClient", "ListenBrainz scrobble HTTP ${res.code} track=${track.id}")
                    error("ListenBrainz scrobble HTTP ${res.code}")
                }
                AppLogger.d("ScrobbleClient", "ListenBrainz ok nowPlaying=$isNowPlaying track=${track.id}")
            }
        }
    }

    suspend fun getLastFmMobileSession(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "method" to "auth.getMobileSession",
            "username" to username.trim(),
            "password" to password,
            "api_key" to apiKey.trim()
        )
        val sig = buildLastFmApiSignature(params, apiSecret.trim())
        val form = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
            add("api_sig", sig)
            add("format", "json")
        }.build()

        val req = Request.Builder()
            .url(LASTFM_API_BASE)
            .post(form)
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) error("Last.fm HTTP ${res.code}")
                val root = json.parseToJsonElement(body).jsonObject
                root["error"]?.let {
                    val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "Last.fm auth failed"
                    error(msg)
                }
                val session = root["session"]?.jsonObject ?: error("Missing Last.fm session")
                val key = session["key"]?.jsonPrimitive?.contentOrNull ?: error("Missing session key")
                val name = session["name"]?.jsonPrimitive?.contentOrNull ?: username.trim()
                key to name
            }
        }
    }

    suspend fun submitLastFm(
        apiKey: String,
        apiSecret: String,
        sessionKey: String,
        track: Track,
        isNowPlaying: Boolean,
        timestampSec: Long = System.currentTimeMillis() / 1000L
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "method" to if (isNowPlaying) "track.updateNowPlaying" else "track.scrobble",
            "api_key" to apiKey.trim(),
            "sk" to sessionKey.trim(),
            "artist" to track.artist,
            "track" to track.title
        )
        if (!track.album.isNullOrBlank()) {
            params["album"] = track.album
        }
        if (track.durationMs > 1000L) {
            params["duration"] = (track.durationMs / 1000L).toString()
        }
        if (!isNowPlaying) {
            params["timestamp"] = timestampSec.toString()
        }
        val sig = buildLastFmApiSignature(params, apiSecret.trim())
        val form = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
            add("api_sig", sig)
            add("format", "json")
        }.build()

        val req = Request.Builder()
            .url(LASTFM_API_BASE)
            .post(form)
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    AppLogger.w("ScrobbleClient", "Last.fm scrobble HTTP ${res.code} track=${track.id}")
                    error("Last.fm scrobble HTTP ${res.code}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                root["error"]?.let {
                    val msg = root["message"]?.jsonPrimitive?.contentOrNull ?: "Last.fm scrobble error"
                    AppLogger.w("ScrobbleClient", "Last.fm API error '$msg' track=${track.id}")
                    error(msg)
                }
                AppLogger.d("ScrobbleClient", "Last.fm ok nowPlaying=$isNowPlaying track=${track.id}")
            }
            Unit
        }
    }

    companion object {
        private const val LISTENBRAINZ_BASE = "https://api.listenbrainz.org"
        private const val LASTFM_API_BASE = "https://ws.audioscrobbler.com/2.0/"

        /**
         * Generates standard Last.fm MD5 `api_sig`: parameters sorted lexicographically by key
         * (`format` excluded), concatenated `<key><value>`, followed by `secret`.
         */
        fun buildLastFmApiSignature(params: Map<String, String>, secret: String): String {
            val sorted = TreeMap<String, String>(params.filterKeys { it != "format" && it != "callback" })
            val sb = StringBuilder()
            sorted.forEach { (k, v) ->
                sb.append(k).append(v)
            }
            sb.append(secret)
            val digest = MessageDigest.getInstance("MD5").digest(sb.toString().toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { byte -> "%02x".format(byte) }
        }
    }
}
