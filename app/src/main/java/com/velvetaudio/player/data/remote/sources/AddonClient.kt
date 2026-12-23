package com.velvetaudio.player.data.remote.sources

import com.velvetaudio.player.data.local.prefs.AddonSourceConfig
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import kotlin.math.abs

@Serializable
data class AddonSettingOption(
    val value: JsonElement? = null,
    val label: JsonElement? = null
) {
    val stringValue: String?
        get() = (value as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    val labelText: String?
        get() = (label as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}

@Serializable
data class AddonSettingSchema(
    val key: String = "",
    val default: JsonElement? = null,
    val options: List<AddonSettingOption> = emptyList()
) {
    val defaultValue: String?
        get() = (default as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}

@Serializable
data class AddonManifest(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val resources: List<String> = emptyList(),
    val settings: List<AddonSettingSchema> = emptyList(),
    val allowDownloads: JsonElement? = null
) {
    val isPlayable: Boolean
        get() = resources.isEmpty() || resources.any { it.equals("search", ignoreCase = true) }

    val displayName: String
        get() = name.ifBlank { id.ifBlank { "Custom Addon" } }

    val downloadsAllowed: Boolean
        get() = (allowDownloads as? JsonPrimitive)?.booleanOrNull ?: true

    val qualityOptions: List<Pair<String, String>>
        get() = settings.firstOrNull { it.key.equals("quality", ignoreCase = true) }
            ?.options.orEmpty()
            .mapNotNull { opt ->
                val v = opt.stringValue ?: return@mapNotNull null
                v to (opt.labelText ?: v)
            }
            .distinctBy { it.first }
}

@Serializable
data class AddonTrackDto(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val artwork: String? = null,
    @SerialName("cover") val cover: String? = null,
    val duration: Long = 0L,
    val durationMs: Long = 0L,
    val streamURL: String? = null,
    val explicit: Boolean = false
) {
    fun resolvedArtist(): String = artist.ifBlank { artists.joinToString(", ") }.ifBlank { "Unknown Artist" }
    fun resolvedDurationMs(): Long = when {
        durationMs > 0L -> durationMs
        duration > 10_000L -> duration
        duration > 0L -> duration * 1000L
        else -> 0L
    }
}

@Serializable
data class AddonSearchResponse(
    val tracks: List<AddonTrackDto> = emptyList(),
    val results: List<AddonTrackDto> = emptyList()
) {
    fun allTracks(): List<AddonTrackDto> = if (tracks.isNotEmpty()) tracks else results
}

@Serializable
data class AddonStreamResponse(
    val url: String = "",
    val streamURL: String = "",
    val mimeType: String? = null,
    val format: String? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
    val kbps: Int? = null,
    val sampleRate: Int? = null,
    val headers: Map<String, String> = emptyMap()
) {
    fun resolvedUrl(): String = url.ifBlank { streamURL }
}

data class ResolvedAddonStream(
    val url: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int?,
    val mimeType: String?,
    val headers: Map<String, String>,
    val addonName: String
)

class AddonClient(private val httpClient: OkHttpClient) {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    suspend fun fetchManifest(rawBaseUrl: String): Result<AddonManifest> = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(rawBaseUrl)
        if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("Enter a valid addon URL"))
        runCatching {
            val req = Request.Builder().url("$base/manifest.json").get().build()
            val manifest = httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    json.decodeFromString(AddonManifest.serializer(), body)
                } else {
                    null
                }
            }
            if (manifest != null && manifest.id.isNotBlank() && manifest.isPlayable) {
                return@runCatching manifest
            }
            // Fallback probe for manifest-less search servers
            val probeUrl = "$base/search?q=${URLEncoder.encode("test", "UTF-8")}"
            val probeReq = Request.Builder().url(probeUrl).get().build()
            httpClient.newCall(probeReq).execute().use { probeResp ->
                if (!probeResp.isSuccessful) error("Addon returned HTTP ${probeResp.code}")
                val parsed = json.decodeFromString(AddonSearchResponse.serializer(), probeResp.body?.string().orEmpty())
                manifest ?: AddonManifest(
                    id = base.substringAfter("://").substringBefore("/"),
                    name = base.substringAfter("://").substringBefore("/"),
                    resources = listOf("search", "stream"),
                    version = if (parsed.allTracks().isNotEmpty()) "1.0" else "0.9"
                )
            }
        }
    }

    suspend fun searchTracks(
        config: AddonSourceConfig,
        query: String,
        qualityPref: AudioQualityPreference
    ): List<Track> {
        val dtos = searchRaw(config, query, title = "", artist = "", qualityPref = qualityPref)
        return dtos.map { dto ->
            val rawId = dto.id.ifBlank { dto.streamURL ?: return@map null }
            Track(
                id = encodeAddonTrackId(config.id, rawId),
                title = dto.title.ifBlank { "Track" },
                artist = dto.resolvedArtist(),
                album = dto.album,
                durationMs = dto.resolvedDurationMs(),
                artworkUrl = dto.artwork ?: dto.cover,
                source = TrackSource.ADDON,
                isExplicit = dto.explicit,
                qualityBadge = if (qualityPref == AudioQualityPreference.LOSSLESS) {
                    AudioQualityBadge.LOSSLESS
                } else {
                    AudioQualityBadge.HIGH_OPUS
                },
                hasVideo = false
            )
        }.filterNotNull()
    }

    suspend fun resolveStream(
        config: AddonSourceConfig,
        rawTrackId: String,
        qualityPref: AudioQualityPreference
    ): ResolvedAddonStream? = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(config.baseUrl)
        if (base.isBlank()) return@withContext null
        if (rawTrackId.startsWith("http://") || rawTrackId.startsWith("https://")) {
            return@withContext ResolvedAddonStream(
                url = rawTrackId,
                bitrateKbps = qualityPref.targetMaxBitrateKbps,
                sampleRateHz = 48_000,
                mimeType = "audio/flac",
                headers = emptyMap(),
                addonName = config.name.ifBlank { "Addon" }
            )
        }
        val params = buildQueryParams(config, qualityPref)
        val encodedId = URLEncoder.encode(rawTrackId, "UTF-8").replace("+", "%20")
        val urlBuilder = "$base/stream/$encodedId".toHttpUrlOrNull()?.newBuilder() ?: return@withContext null
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        runCatching {
            val req = Request.Builder().url(urlBuilder.build()).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val dto = json.decodeFromString(AddonStreamResponse.serializer(), body)
                val targetUrl = dto.resolvedUrl()
                if (targetUrl.isBlank()) return@use null
                ResolvedAddonStream(
                    url = targetUrl,
                    bitrateKbps = dto.bitrate ?: dto.kbps ?: qualityPref.targetMaxBitrateKbps,
                    sampleRateHz = dto.sampleRate ?: 48_000,
                    mimeType = dto.mimeType ?: dto.codec ?: dto.format,
                    headers = dto.headers,
                    addonName = config.name.ifBlank { "Addon" }
                )
            }
        }.getOrNull()
    }

    suspend fun findMatchingStream(
        config: AddonSourceConfig,
        title: String,
        artist: String,
        durationMs: Long,
        toleranceSeconds: Int,
        qualityPref: AudioQualityPreference
    ): ResolvedAddonStream? {
        if (!config.enabled) return null
        val rows = searchRaw(config, query = "$title $artist".trim(), title = title, artist = artist, qualityPref = qualityPref)
        if (rows.isEmpty()) return null

        val normTitle = normalize(title)
        val normArtist = normalize(artist.substringBefore(",").trim())
        val matched = rows.firstOrNull { row ->
            val rTitle = normalize(row.title)
            val rArtist = normalize(row.resolvedArtist())
            val titleOk = rTitle == normTitle || rTitle.contains(normTitle) || normTitle.contains(rTitle)
            val artistOk = normArtist.isBlank() || rArtist.contains(normArtist) ||
                normArtist.split(" ").any { token -> token.length >= 3 && rArtist.contains(token) }
            val rDur = row.resolvedDurationMs()
            val durOk = durationMs <= 0L || rDur <= 0L || abs(rDur - durationMs) <= toleranceSeconds * 1000L
            titleOk && artistOk && durOk
        } ?: return null

        val fromEndpoint = matched.id.takeIf { it.isNotBlank() }?.let {
            resolveStream(config, it, qualityPref)
        }
        if (fromEndpoint != null) return fromEndpoint
        val fallbackUrl = matched.streamURL?.takeIf { it.isNotBlank() } ?: return null
        return ResolvedAddonStream(
            url = fallbackUrl,
            bitrateKbps = qualityPref.targetMaxBitrateKbps,
            sampleRateHz = 48_000,
            mimeType = "audio/flac",
            headers = emptyMap(),
            addonName = config.name.ifBlank { "Addon" }
        )
    }

    private suspend fun searchRaw(
        config: AddonSourceConfig,
        query: String,
        title: String,
        artist: String,
        qualityPref: AudioQualityPreference
    ): List<AddonTrackDto> = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(config.baseUrl)
        if (base.isBlank() || query.isBlank()) return@withContext emptyList()
        val builder = "$base/search".toHttpUrlOrNull()?.newBuilder() ?: return@withContext emptyList()
        builder.addQueryParameter("q", query)
        if (title.isNotBlank()) builder.addQueryParameter("title", title)
        if (artist.isNotBlank()) builder.addQueryParameter("artist", artist)
        buildQueryParams(config, qualityPref).forEach { (k, v) -> builder.addQueryParameter(k, v) }
        runCatching {
            val req = Request.Builder().url(builder.build()).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string().orEmpty()
                json.decodeFromString(AddonSearchResponse.serializer(), raw).allTracks()
            }
        }.getOrDefault(emptyList())
    }

    private fun buildQueryParams(
        config: AddonSourceConfig,
        qualityPref: AudioQualityPreference
    ): Map<String, String> {
        val qualityParam = when {
            !config.pickedQuality.isNullOrBlank() && qualityPref == AudioQualityPreference.LOSSLESS ->
                config.pickedQuality
            else -> qualityPref.name
        }
        return mapOf("quality" to qualityParam)
    }

    companion object {
        const val ADDON_PREFIX = "addon:"

        fun normalizeBaseUrl(raw: String): String = raw.trim()
            .trimEnd('/')
            .removeSuffix("/manifest.json")
            .trimEnd('/')
            .let { trimmed ->
                when {
                    trimmed.isBlank() -> ""
                    trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
                    else -> "https://$trimmed"
                }
            }

        fun encodeAddonTrackId(configId: String, rawTrackId: String): String =
            "$ADDON_PREFIX$configId::$rawTrackId"

        fun decodeAddonTrackId(fullId: String): Pair<String, String>? {
            if (!fullId.startsWith(ADDON_PREFIX)) return null
            val rest = fullId.removePrefix(ADDON_PREFIX)
            val sep = rest.indexOf("::")
            if (sep <= 0) return null
            return rest.substring(0, sep) to rest.substring(sep + 2)
        }

        private fun normalize(raw: String): String = raw
            .lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
