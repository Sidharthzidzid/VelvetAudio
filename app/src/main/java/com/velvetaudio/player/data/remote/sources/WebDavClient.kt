package com.velvetaudio.player.data.remote.sources

import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

object WebDavConfig {
    val audioExtensions = setOf(
        "mp3", "m4a", "flac", "ogg", "opus", "aac", "wav", "wma", "aif", "aiff", "webm"
    )
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun isConfigured(url: String): Boolean {
        val normalized = normalizeUrl(url)
        if (!normalized.startsWith("http://", true) && !normalized.startsWith("https://", true)) {
            return false
        }
        return runCatching { URI(normalized).host?.isNotBlank() == true }.getOrDefault(false)
    }

    fun basicAuthHeader(username: String, password: String): String? {
        if (username.isBlank() && password.isBlank()) return null
        val creds = "$username:$password"
        val encoded = Base64.getEncoder().encodeToString(creds.toByteArray(Charsets.UTF_8))
        return "Basic $encoded"
    }

    fun isAudioFile(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in audioExtensions

    fun isImageFile(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in imageExtensions

    fun idFor(fileUrl: String): String = "webdav:$fileUrl"

    fun isWebDavId(id: String): Boolean = id.startsWith("webdav:")

    fun fileUrlOf(id: String): String? =
        id.removePrefix("webdav:").takeIf { isWebDavId(id) && it.startsWith("http") }

    fun buildTrackFromUrl(fileUrl: String, coverUrl: String? = null): Track {
        val decoded = runCatching {
            URLDecoder.decode(fileUrl.substringAfterLast('/'), "UTF-8")
        }.getOrDefault(fileUrl.substringAfterLast('/'))
        val stem = decoded.substringBeforeLast('.')
        val ext = decoded.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val (artist, title) = if (" - " in stem) {
            stem.substringBefore(" - ").trim() to stem.substringAfter(" - ").trim()
        } else {
            "WebDAV Library" to stem
        }
        val parentFolder = runCatching {
            val segments = URI(fileUrl).path.split('/').filter { it.isNotBlank() }
            if (segments.size >= 2) URLDecoder.decode(segments[segments.size - 2], "UTF-8") else null
        }.getOrNull()

        val badge = when (ext) {
            "flac", "wav", "aif", "aiff" -> AudioQualityBadge.LOSSLESS
            "mp3" -> AudioQualityBadge.MP3
            "m4a", "aac" -> AudioQualityBadge.AAC
            else -> AudioQualityBadge.HIGH_OPUS
        }
        return Track(
            id = idFor(fileUrl),
            title = title.ifBlank { decoded },
            artist = artist.ifBlank { "WebDAV Library" },
            album = parentFolder,
            artworkUrl = coverUrl,
            source = TrackSource.WEBDAV,
            localUri = fileUrl,
            qualityBadge = badge,
            hasVideo = false
        )
    }
}

class WebDavClient(private val httpClient: OkHttpClient) {

    data class Entry(
        val url: String,
        val displayName: String,
        val isCollection: Boolean
    )

    private val propfindBody = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:">
  <d:prop>
    <d:displayname/>
    <d:resourcetype/>
    <d:getcontenttype/>
  </d:prop>
</d:propfind>
""".trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

    suspend fun testConnection(url: String, username: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = WebDavConfig.normalizeUrl(url)
                require(WebDavConfig.isConfigured(target)) { "Enter a valid HTTP/HTTPS WebDAV URL" }
                val req = propfindRequest(target, depth = "0", username, password)
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code !in 200..299 && resp.code != 207) {
                        error("WebDAV answered HTTP ${resp.code}")
                    }
                }
            }
        }

    suspend fun listLibrary(
        baseUrl: String,
        username: String,
        password: String,
        maxFiles: Int = 5_000
    ): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = WebDavConfig.normalizeUrl(baseUrl)
            require(WebDavConfig.isConfigured(root)) { "WebDAV URL is not configured" }
            val foundAudio = LinkedHashMap<String, Entry>()
            val coverByDir = HashMap<String, String>()
            val queue = ArrayDeque<String>()
            val visited = HashSet<String>()
            queue.add(root)

            while (queue.isNotEmpty() && foundAudio.size < maxFiles) {
                val dir = queue.removeFirst()
                if (!visited.add(dir.lowercase(Locale.ROOT))) continue
                val children = propfind(dir, username, password).getOrThrow()
                for (entry in children) {
                    if (entry.isCollection) {
                        if (!visited.contains(entry.url.lowercase(Locale.ROOT))) {
                            queue.add(entry.url)
                        }
                    } else {
                        val name = entry.displayName.ifBlank { entry.url.substringAfterLast('/') }
                        when {
                            WebDavConfig.isAudioFile(name) -> foundAudio.putIfAbsent(entry.url, entry)
                            WebDavConfig.isImageFile(name) -> {
                                val parent = entry.url.substringBeforeLast('/')
                                coverByDir.putIfAbsent(parent, entry.url)
                            }
                        }
                    }
                }
            }

            foundAudio.values.map { entry ->
                val parent = entry.url.substringBeforeLast('/')
                WebDavConfig.buildTrackFromUrl(entry.url, coverByDir[parent])
            }
        }
    }

    private fun propfind(dirUrl: String, username: String, password: String): Result<List<Entry>> =
        runCatching {
            val req = propfindRequest(dirUrl, depth = "1", username, password)
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299 && resp.code != 207) {
                    error("PROPFIND failed with HTTP ${resp.code}")
                }
                val xml = resp.body?.bytes() ?: return@use emptyList()
                parseMultiStatus(dirUrl, xml)
            }
        }

    private fun propfindRequest(url: String, depth: String, username: String, password: String): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Depth", depth)
            .method("PROPFIND", propfindBody)
        WebDavConfig.basicAuthHeader(username, password)?.let { builder.header("Authorization", it) }
        return builder.build()
    }

    internal fun parseMultiStatus(requestUrl: String, xmlBytes: ByteArray): List<Entry> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val baseUri = URI(requestUrl)
        val normRequest = requestUrl.trimEnd('/')
        val nodes = doc.getElementsByTagNameNS("*", "response")
        val entries = ArrayList<Entry>(nodes.length)

        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val hrefRaw = el.firstChildText("href")?.trim().orEmpty()
            if (hrefRaw.isBlank()) continue
            val resolved = runCatching { baseUri.resolve(hrefRaw).toString().trimEnd('/') }
                .getOrNull() ?: continue
            if (resolved.equals(normRequest, ignoreCase = true)) continue

            val resTypeNodes = el.getElementsByTagNameNS("*", "resourcetype")
            val isDir = if (resTypeNodes.length > 0) {
                val rt = resTypeNodes.item(0) as? Element
                (rt?.getElementsByTagNameNS("*", "collection")?.length ?: 0) > 0
            } else {
                hrefRaw.endsWith("/")
            }
            val displayName = el.firstChildText("displayname")
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { URLDecoder.decode(resolved.substringAfterLast('/'), "UTF-8") }
                    .getOrDefault(resolved.substringAfterLast('/'))

            entries += Entry(url = resolved, displayName = displayName, isCollection = isDir)
        }
        return entries
    }

    private fun Element.firstChildText(localName: String): String? {
        val list = getElementsByTagNameNS("*", localName)
        return if (list.length > 0) list.item(0)?.textContent else null
    }
}
