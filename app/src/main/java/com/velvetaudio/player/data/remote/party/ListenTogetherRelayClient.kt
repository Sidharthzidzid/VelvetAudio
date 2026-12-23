package com.velvetaudio.player.data.remote.party

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URI
import java.util.UUID

sealed interface ServerUrlValidationResult {
    data class Valid(val normalizedUrl: String) : ServerUrlValidationResult
    data class Invalid(val errorMessage: String) : ServerUrlValidationResult
}

data class RelayProbeResult(
    val isOnline: Boolean,
    val latencyMs: Long = 0L,
    val message: String = ""
)

data class PartyRelayState(
    val serverUrl: String = "",
    val partyCode: String? = null,
    val memberToken: String? = null,
    val connected: Boolean = false,
    val latencyMs: Long? = null,
    val lastStatus: String = "Local Queue Share",
    val remoteTrackId: String? = null,
    val remotePositionMs: Long? = null,
    val remoteIsPlaying: Boolean? = null
)

@Serializable
private data class RelayJoinBody(
    val userId: String,
    val deviceId: String,
    val name: String,
    val avatar: String? = null,
    val maxMembers: Int = 5
)

class ListenTogetherRelayClient(private val httpClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val deviceId = UUID.randomUUID().toString()
    private var webSocket: WebSocket? = null

    private val _relayState = MutableStateFlow(PartyRelayState())
    val relayState: StateFlow<PartyRelayState> = _relayState.asStateFlow()

    suspend fun probeHealth(rawUrl: String): RelayProbeResult = withContext(Dispatchers.IO) {
        when (val check = parseAndNormalizeServerUrl(rawUrl)) {
            is ServerUrlValidationResult.Invalid -> return@withContext RelayProbeResult(false, 0L, check.errorMessage)
            is ServerUrlValidationResult.Valid -> {
                if (check.normalizedUrl.isBlank()) {
                    return@withContext RelayProbeResult(false, 0L, "Using local offline party code sharing")
                }
                val startNs = System.nanoTime()
                val endpoints = listOf("${check.normalizedUrl}/healthz", "${check.normalizedUrl}/health", check.normalizedUrl)
                for (endpoint in endpoints) {
                    val ok = runCatching {
                        val req = Request.Builder().url(endpoint).get().build()
                        httpClient.newCall(req).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                    if (ok) {
                        val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        _relayState.value = _relayState.value.copy(
                            serverUrl = check.normalizedUrl,
                            latencyMs = ms,
                            lastStatus = "Connected (${ms} ms)"
                        )
                        return@withContext RelayProbeResult(true, ms, "Online (${ms} ms)")
                    }
                }
                _relayState.value = _relayState.value.copy(
                    serverUrl = check.normalizedUrl,
                    latencyMs = null,
                    lastStatus = "Relay offline"
                )
                RelayProbeResult(false, 0L, "Server unreachable or did not answer /health")
            }
        }
    }

    suspend fun createRemoteParty(
        serverBaseUrl: String,
        displayName: String,
        avatarUrl: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = (parseAndNormalizeServerUrl(serverBaseUrl) as? ServerUrlValidationResult.Valid)
            ?.normalizedUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure(IllegalStateException("No custom relay server URL configured"))

        runCatching {
            val payload = json.encodeToString(
                RelayJoinBody.serializer(),
                RelayJoinBody(
                    userId = displayName.ifBlank { "velvet-host" },
                    deviceId = deviceId,
                    name = displayName.ifBlank { "Velvet Host" },
                    avatar = avatarUrl
                )
            ).toRequestBody("application/json; charset=utf-8".toMediaType())

            val req = Request.Builder().url("$base/api/parties").post(payload).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Relay answered HTTP ${resp.code}")
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val code = obj["code"]?.jsonPrimitive?.contentOrNull
                    ?: error("Relay missing party code")
                val tok = obj["token"]?.jsonPrimitive?.contentOrNull
                _relayState.value = _relayState.value.copy(
                    serverUrl = base,
                    partyCode = code,
                    memberToken = tok,
                    lastStatus = "Hosted $code"
                )
                openSocket(base, code, tok)
                code
            }
        }
    }

    suspend fun joinRemoteParty(
        serverBaseUrl: String,
        code: String,
        displayName: String,
        avatarUrl: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = (parseAndNormalizeServerUrl(serverBaseUrl) as? ServerUrlValidationResult.Valid)
            ?.normalizedUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure(IllegalStateException("No custom relay server URL configured"))
        val cleanCode = code.trim().uppercase()
        if (cleanCode.length != 6 || !cleanCode.all { it.isLetterOrDigit() }) {
            return@withContext Result.failure(IllegalArgumentException("Relay party codes must be 6 letters or digits"))
        }

        runCatching {
            val payload = json.encodeToString(
                RelayJoinBody.serializer(),
                RelayJoinBody(
                    userId = displayName.ifBlank { "velvet-guest" },
                    deviceId = deviceId,
                    name = displayName.ifBlank { "Velvet Listener" },
                    avatar = avatarUrl
                )
            ).toRequestBody("application/json; charset=utf-8".toMediaType())

            val req = Request.Builder().url("$base/api/parties/$cleanCode/join").post(payload).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Relay join failed (${resp.code})")
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val tok = obj["token"]?.jsonPrimitive?.contentOrNull
                _relayState.value = _relayState.value.copy(
                    serverUrl = base,
                    partyCode = cleanCode,
                    memberToken = tok,
                    lastStatus = "Joined $cleanCode"
                )
                openSocket(base, cleanCode, tok)
                cleanCode
            }
        }
    }

    fun sendPlaybackSync(trackId: String, positionMs: Long, isPlaying: Boolean) {
        val sock = webSocket ?: return
        val msg = buildJsonObject {
            put("type", "sync")
            put("trackId", trackId)
            put("positionMs", positionMs)
            put("isPlaying", isPlaying)
            put("clientTimeMs", System.currentTimeMillis())
        }.toString()
        sock.send(msg)
    }

    fun leaveParty() {
        val prev = _relayState.value
        webSocket?.close(1000, "Left party")
        webSocket = null
        _relayState.value = PartyRelayState(serverUrl = prev.serverUrl, latencyMs = prev.latencyMs)
    }

    private fun openSocket(httpBase: String, code: String, token: String?) {
        webSocket?.close(1000, "Reconnect")
        val wsBase = httpBase
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val url = "$wsBase/api/parties/$code/ws" + if (!token.isNullOrBlank()) "?token=$token" else ""
        val req = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _relayState.value = _relayState.value.copy(
                    connected = true,
                    lastStatus = "Synced live ($code)"
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj: JsonObject = json.parseToJsonElement(text).jsonObject
                    val trackId = obj["trackId"]?.jsonPrimitive?.contentOrNull
                    val posMs = obj["positionMs"]?.jsonPrimitive?.longOrNull
                    val playing = obj["isPlaying"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                    if (trackId != null || posMs != null || playing != null) {
                        _relayState.value = _relayState.value.copy(
                            remoteTrackId = trackId ?: _relayState.value.remoteTrackId,
                            remotePositionMs = posMs ?: _relayState.value.remotePositionMs,
                            remoteIsPlaying = playing ?: _relayState.value.remoteIsPlaying
                        )
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _relayState.value = _relayState.value.copy(connected = false)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _relayState.value = _relayState.value.copy(
                    connected = false,
                    lastStatus = "Relay socket disconnected"
                )
            }
        })
    }

    companion object {
        fun parseAndNormalizeServerUrl(raw: String): ServerUrlValidationResult {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ServerUrlValidationResult.Valid("")
            if (trimmed.any { it.isWhitespace() }) {
                return ServerUrlValidationResult.Invalid("Server address cannot contain spaces")
            }
            val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val uri = runCatching { URI(candidate) }.getOrNull()
                ?: return ServerUrlValidationResult.Invalid("Malformed server URL")
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") {
                return ServerUrlValidationResult.Invalid("Only http:// or https:// relay servers are supported")
            }
            val host = uri.host
            if (host.isNullOrBlank()) {
                return ServerUrlValidationResult.Invalid("Server URL must contain a valid hostname or IP")
            }
            if (!uri.query.isNullOrBlank() || !uri.fragment.isNullOrBlank()) {
                return ServerUrlValidationResult.Invalid("Remove query parameters or fragments from relay URL")
            }
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            return ServerUrlValidationResult.Valid("$scheme://$host$portPart$path")
        }
    }
}
