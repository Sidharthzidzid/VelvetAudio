package com.velvetaudio.player.data.remote.lyrics

import com.velvetaudio.player.domain.model.LyricsDocument
import com.velvetaudio.player.domain.model.SyncedLyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Generates phonetic Latin romanization for non-Latin lyrics (Malayalam, Hindi, Tamil,
 * Telugu, Korean, Japanese, Arabic, etc.) on demand with in-memory caching.
 */
class LyricsRomanizer(private val httpClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, LyricsDocument>()

    suspend fun romanizeDocument(document: LyricsDocument): LyricsDocument = withContext(Dispatchers.IO) {
        if (document.isInstrumental) return@withContext document
        if (document.hasRomanizedLyrics) return@withContext document

        cache[document.trackId]?.let { return@withContext it }

        val updated = if (document.hasSyncedLyrics) {
            val nonLatinEntries = document.syncedLines
                .mapIndexedNotNull { idx, line ->
                    val text = line.text.trim()
                    if (text.isNotEmpty() && containsNonLatinScript(text)) idx to text else null
                }
            if (nonLatinEntries.isEmpty()) {
                document
            } else {
                val mapped = romanizeEntries(nonLatinEntries)
                val nextSynced = document.syncedLines.mapIndexed { idx, line ->
                    val rom = mapped[idx]
                    if (!rom.isNullOrBlank() && !rom.equals(line.text.trim(), ignoreCase = true)) {
                        line.copy(romanizedText = rom)
                    } else {
                        line
                    }
                }
                document.copy(syncedLines = nextSynced)
            }
        } else {
            val rawPlain = document.plainLyrics.orEmpty()
            val plainLines = rawPlain.lines()
            val nonLatinEntries = plainLines.mapIndexedNotNull { idx, line ->
                val text = line.trim()
                if (text.isNotEmpty() && containsNonLatinScript(text)) idx to text else null
            }
            if (nonLatinEntries.isEmpty()) {
                document
            } else {
                val mapped = romanizeEntries(nonLatinEntries)
                val resolvedPlain = plainLines.mapIndexed { idx, line ->
                    mapped[idx].orEmpty()
                }
                document.copy(romanizedPlainLines = resolvedPlain)
            }
        }

        if (cache.size > 48) {
            cache.keys.firstOrNull()?.let { cache.remove(it) }
        }
        cache[document.trackId] = updated
        updated
    }

    private fun romanizeEntries(entries: List<Pair<Int, String>>): Map<Int, String> {
        val output = LinkedHashMap<Int, String>(entries.size)
        val chunks = chunkEntries(entries, maxLines = 18, maxChars = 1500)
        for (chunk in chunks) {
            val queryPayload = chunk.joinToString("\n") { (idx, line) ->
                "$MARKER_START$idx$MARKER_END $line"
            }
            val rawTranslit = requestTransliteration(queryPayload) ?: continue
            val parsed = parseMarkedResponse(rawTranslit)
            if (parsed.isNotEmpty()) {
                output.putAll(parsed)
            } else {
                // Fallback if upstream stripped PUA markers: align non-empty lines by order
                val splitLines = rawTranslit.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (splitLines.size == chunk.size) {
                    chunk.forEachIndexed { offset, (idx, _) ->
                        output[idx] = splitLines[offset]
                    }
                }
            }
        }
        return output
    }

    private fun requestTransliteration(text: String): String? {
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", "auto")
            .addQueryParameter("tl", "en")
            .addQueryParameter("dt", "rm")
            .addQueryParameter("q", text)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                extractTranslitFromJson(body)
            }
        }.getOrNull()
    }

    internal fun extractTranslitFromJson(rawJson: String): String? {
        val root = json.parseToJsonElement(rawJson).jsonArray
        val sentences = root.firstOrNull()?.jsonArray ?: return null
        val sb = StringBuilder()
        for (item in sentences) {
            val arr = runCatching { item.jsonArray }.getOrNull() ?: continue
            val srcRoman = arr.getOrNull(3)?.jsonPrimitive?.contentOrNull
            val tgtRoman = arr.getOrNull(2)?.jsonPrimitive?.contentOrNull
            val chosen = when {
                !srcRoman.isNullOrBlank() -> srcRoman
                !tgtRoman.isNullOrBlank() -> tgtRoman
                else -> null
            }
            if (!chosen.isNullOrBlank()) {
                sb.append(chosen)
                if (!chosen.endsWith("\n")) sb.append('\n')
            }
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    companion object {
        private const val MARKER_START = "\uE000"
        private const val MARKER_END = "\uE001"
        private val MARKER_REGEX = Regex("""\uE000\s*(\d+)\s*\uE001""")

        fun containsNonLatinScript(text: String): Boolean {
            return text.any { ch ->
                Character.isLetter(ch) && ch.code > 0x024F
            }
        }

        fun documentNeedsRomanization(document: LyricsDocument?): Boolean {
            if (document == null || document.isInstrumental) return false
            if (document.hasSyncedLyrics) {
                return document.syncedLines.any { containsNonLatinScript(it.text) }
            }
            val plain = document.plainLyrics.orEmpty()
            return plain.isNotBlank() && containsNonLatinScript(plain)
        }

        internal fun parseMarkedResponse(combinedText: String): Map<Int, String> {
            val matches = MARKER_REGEX.findAll(combinedText).toList()
            if (matches.isEmpty()) return emptyMap()
            val result = LinkedHashMap<Int, String>(matches.size)
            for (i in matches.indices) {
                val idx = matches[i].groupValues[1].toIntOrNull() ?: continue
                val start = matches[i].range.last + 1
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else combinedText.length
                if (start <= end) {
                    val value = combinedText.substring(start, end)
                        .replace("\r", "")
                        .trim()
                        .trimStart(':', '-', ' ')
                        .trim()
                    if (value.isNotEmpty()) {
                        result[idx] = value
                    }
                }
            }
            return result
        }

        internal fun chunkEntries(
            entries: List<Pair<Int, String>>,
            maxLines: Int = 18,
            maxChars: Int = 1500
        ): List<List<Pair<Int, String>>> {
            if (entries.isEmpty()) return emptyList()
            val batches = mutableListOf<List<Pair<Int, String>>>()
            var current = mutableListOf<Pair<Int, String>>()
            var charCount = 0
            for (entry in entries) {
                val entryChars = entry.second.length + 12
                if (current.isNotEmpty() && (current.size >= maxLines || charCount + entryChars > maxChars)) {
                    batches.add(current)
                    current = mutableListOf()
                    charCount = 0
                }
                current.add(entry)
                charCount += entryChars
            }
            if (current.isNotEmpty()) batches.add(current)
            return batches
        }
    }
}
