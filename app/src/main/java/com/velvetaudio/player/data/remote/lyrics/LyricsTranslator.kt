package com.velvetaudio.player.data.remote.lyrics

import com.velvetaudio.player.domain.model.LyricsDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale

class LyricsTranslator(
    private val httpClient: OkHttpClient,
    private val cacheDir: File? = null
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val memoryCache = object : LinkedHashMap<String, CachedEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>): Boolean = size > 24
    }

    @Serializable
    private data class CachedEntry(
        val version: Int = CACHE_VERSION,
        val sourceLanguage: String,
        val targetLanguage: String,
        val lines: List<String>
    )

    private data class LineSlot(val index: Int, val text: String)
    private data class Batch(val slots: List<LineSlot>, val payload: String)
    private data class BatchAnswer(val lines: List<String>, val sourceLang: String, val weight: Int)

    suspend fun translateDocument(
        document: LyricsDocument,
        targetLanguageTag: String
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val target = targetLanguageTag.trim().ifBlank { "en" }
        if (document.isInstrumental) return@withContext document
        if (document.hasTranslatedLyrics && document.translatedLanguageTag.equals(target, ignoreCase = true)) {
            return@withContext document
        }

        val slots = if (document.hasSyncedLyrics) {
            document.syncedLines.mapIndexedNotNull { idx, line ->
                val txt = line.text.trim()
                if (txt.isNotEmpty()) LineSlot(idx, txt) else null
            }
        } else {
            document.plainLyrics.orEmpty().lines().mapIndexedNotNull { idx, line ->
                val txt = line.trim()
                if (txt.isNotEmpty()) LineSlot(idx, txt) else null
            }
        }
        if (slots.isEmpty()) return@withContext document

        val key = buildCacheKey(document.trackId, target, slots)
        val cached = synchronized(memoryCache) { memoryCache[key] } ?: readDiskCache(key)?.also {
            synchronized(memoryCache) { memoryCache[key] = it }
        }
        if (cached != null && cached.version == CACHE_VERSION && cached.lines.size == slots.size) {
            return@withContext applyTranslation(document, slots, cached.lines, target)
        }

        val batches = buildBatches(slots)
        val answers = coroutineScope {
            batches.chunked(2).flatMap { group ->
                group.map { batch -> async { requestTranslateBatch(batch, target) } }.awaitAll()
            }
        }
        if (answers.any { it == null }) return@withContext document
        val complete = answers.filterNotNull()
        val detectedSource = complete
            .groupBy { canonicalLang(it.sourceLang) }
            .maxByOrNull { (_, vals) -> vals.sumOf { it.weight } }
            ?.key.orEmpty()
        var translated = complete.flatMap { it.lines }
        if (translated.size != slots.size) return@withContext document

        // Retry Latin-script transliterated lyrics via native script restoration if mostly unchanged
        if (!sameLanguage(detectedSource, target) &&
            predominantlyLatin(slots) &&
            unchangedWeight(slots, translated) * 3 >= slots.sumOf { it.text.length }
        ) {
            val retried = retryRomanizedSource(batches, detectedSource, target)
            if (retried != null && retried.size == slots.size &&
                unchangedWeight(slots, retried) < unchangedWeight(slots, translated)
            ) {
                translated = retried
            }
        }

        val entry = CachedEntry(
            sourceLanguage = detectedSource,
            targetLanguage = target,
            lines = translated
        )
        synchronized(memoryCache) { memoryCache[key] = entry }
        writeDiskCache(key, entry)
        applyTranslation(document, slots, translated, target)
    }

    private fun applyTranslation(
        document: LyricsDocument,
        slots: List<LineSlot>,
        translated: List<String>,
        target: String
    ): LyricsDocument {
        val byIndex = HashMap<Int, String>(slots.size)
        slots.forEachIndexed { offset, slot ->
            byIndex[slot.index] = translated[offset]
        }
        return if (document.hasSyncedLyrics) {
            val nextLines = document.syncedLines.mapIndexed { idx, line ->
                val tr = byIndex[idx]
                if (!tr.isNullOrBlank()) line.copy(translatedText = tr) else line
            }
            document.copy(syncedLines = nextLines, translatedLanguageTag = target)
        } else {
            val plainCount = document.plainLyrics.orEmpty().lines().size
            val nextPlain = (0 until plainCount).map { idx -> byIndex[idx].orEmpty() }
            document.copy(translatedPlainLines = nextPlain, translatedLanguageTag = target)
        }
    }

    private fun buildBatches(slots: List<LineSlot>): List<Batch> {
        val out = ArrayList<Batch>()
        var current = ArrayList<LineSlot>()
        var len = 0
        fun flush() {
            if (current.isEmpty()) return
            val payload = buildString {
                current.forEachIndexed { i, slot ->
                    if (i > 0) append('\n').append(marker(i)).append('\n')
                    append(slot.text)
                }
            }
            out += Batch(current.toList(), payload)
            current = ArrayList()
            len = 0
        }
        slots.forEach { slot ->
            val add = slot.text.length + 10
            if (current.isNotEmpty() && len + add > 3_400) flush()
            current += slot
            len += add
        }
        flush()
        return out
    }

    private fun requestTranslateBatch(
        batch: Batch,
        target: String,
        sourceLang: String = "auto"
    ): BatchAnswer? {
        val form = FormBody.Builder()
            .add("client", "dict-chrome-ex")
            .add("sl", sourceLang)
            .add("tl", target)
            .add("dt", "t")
            .add("q", batch.payload)
            .build()
        val req = Request.Builder()
            .url(TRANSLATE_ENDPOINT)
            .header("User-Agent", "VelvetAudio/2.0")
            .header("Accept", "application/json")
            .post(form)
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(raw).jsonArray
                val body = root[0].jsonArray.joinToString("") { seg ->
                    seg.jsonArray.getOrNull(0)?.jsonPrimitive?.contentOrNull.orEmpty()
                }
                val src = root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty()
                val parts = splitMarked(body)
                if (parts.size != batch.slots.size || parts.any { it.isBlank() }) return@use null
                BatchAnswer(parts, src, batch.payload.length)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun retryRomanizedSource(
        batches: List<Batch>,
        detectedSource: String,
        target: String
    ): List<String>? = coroutineScope {
        val src = canonicalLang(detectedSource)
        if (src.isBlank() || src == "en") return@coroutineScope null
        val answers = batches.chunked(2).flatMap { group ->
            group.map { batch ->
                async {
                    val nativeText = requestNativeScript(batch.payload, src) ?: return@async null
                    requestTranslateBatch(batch.copy(payload = nativeText), target, src)
                }
            }.awaitAll()
        }
        if (answers.any { it == null }) null else answers.filterNotNull().flatMap { it.lines }
    }

    private fun requestNativeScript(text: String, sourceLang: String): String? {
        val form = FormBody.Builder()
            .add("text", text)
            .add("itc", "$sourceLang-t-i0-und")
            .add("num", "1")
            .add("cp", "0")
            .add("cs", "1")
            .add("ie", "utf-8")
            .add("oe", "utf-8")
            .build()
        val req = Request.Builder()
            .url(INPUT_TOOLS_ENDPOINT)
            .header("User-Agent", "VelvetAudio/2.0")
            .post(form)
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(raw).jsonArray
                if (root.getOrNull(0)?.jsonPrimitive?.contentOrNull != "SUCCESS") return@use null
                root[1].jsonArray[0].jsonArray[1].jsonArray[0].jsonPrimitive.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun predominantlyLatin(slots: List<LineSlot>): Boolean {
        var latin = 0
        var other = 0
        slots.forEach { slot ->
            slot.text.codePoints().forEach { cp ->
                if (Character.isLetter(cp)) {
                    if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN) latin++ else other++
                }
            }
        }
        return latin > 0 && latin >= other * 4
    }

    private fun unchangedWeight(slots: List<LineSlot>, translated: List<String>): Int =
        slots.zip(translated).sumOf { (slot, out) ->
            if (slot.text.trim().lowercase(Locale.ROOT) == out.trim().lowercase(Locale.ROOT)) slot.text.length else 0
        }

    private fun buildCacheKey(trackId: String, target: String, slots: List<LineSlot>): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("$CACHE_VERSION|$trackId|$target|".toByteArray())
        slots.forEach { md.update(it.text.toByteArray()); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }.take(24)
    }

    private fun readDiskCache(key: String): CachedEntry? {
        val dir = cacheDir?.let { File(it, CACHE_DIR_NAME) } ?: return null
        val file = File(dir, "$key.json")
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(CachedEntry.serializer(), file.readText()) }.getOrNull()
    }

    private fun writeDiskCache(key: String, entry: CachedEntry) {
        val dir = cacheDir?.let { File(it, CACHE_DIR_NAME) } ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            File(dir, "$key.json").writeText(json.encodeToString(entry))
        }
    }

    companion object {
        private const val CACHE_VERSION = 3
        private const val CACHE_DIR_NAME = "lyrics_translation_v3"
        private const val TRANSLATE_ENDPOINT = "https://translate.googleapis.com/translate_a/single"
        private const val INPUT_TOOLS_ENDPOINT = "https://inputtools.google.com/request"
        private val MARKER_REGEX = Regex("\\uE000[^\\uE000\\uE001]*[\\uE000\\uE001]")

        private fun marker(idx: Int): String = "\uE000${idx.toString().padStart(4, '0')}\uE001"

        internal fun splitMarked(body: String): List<String> = body.split(MARKER_REGEX).map(String::trim)

        private fun canonicalLang(tag: String): String = tag.trim().substringBefore('-').lowercase(Locale.ROOT)

        private fun sameLanguage(a: String, b: String): Boolean =
            canonicalLang(a).isNotBlank() && canonicalLang(a) == canonicalLang(b)
    }
}
