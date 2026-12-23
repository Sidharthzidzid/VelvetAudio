package com.velvetaudio.player.data.remote.youtube

import com.velvetaudio.player.domain.model.SyncedLyricLine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Locale

enum class BestPartSource(val shortLabel: String, val displayName: String) {
    MOST_REPLAYED("Replayed", "Most Replayed"),
    CHORUS_HOOK("Chorus", "Chorus Hook"),
    HEURISTIC("", "Best Part")
}

data class BestPartResolution(
    val trackId: String,
    val positionMs: Long,
    val source: BestPartSource
)

internal data class HeatmapBucket(
    val startMs: Long,
    val durationMs: Long,
    val intensity: Double
)

object BestPartAnalyzer {

    private const val MIN_VALID_PEAK_INTENSITY = 0.28

    /**
     * Parses YouTube's Most Replayed heatmap from either modern `macroMarkersListEntity` mutations
     * or legacy `heatMarkerRenderer` nodes and returns the strongest middle-section peak timestamp.
     */
    fun extractMostReplayedPeakMs(root: JsonObject, trackDurationMs: Long = 0L): Long? {
        val buckets = collectHeatmapBuckets(root)
        if (buckets.isEmpty()) return null

        val maxEndMs = buckets.maxOfOrNull { it.startMs + it.durationMs.coerceAtLeast(0L) } ?: 0L
        val effectiveDur = maxOf(trackDurationMs, maxEndMs)
        if (effectiveDur <= 0L) return null

        val middleRange = if (effectiveDur >= 40_000L) {
            val introCutoff = minOf(12_000L, (effectiveDur * 0.12f).toLong())
            val outroCutoff = effectiveDur - minOf(10_000L, (effectiveDur * 0.10f).toLong())
            buckets.indices.filter { idx ->
                val t = buckets[idx].startMs
                t in introCutoff..outroCutoff
            }.ifEmpty { buckets.indices.toList() }
        } else {
            buckets.indices.toList()
        }

        var bestIdx = -1
        var bestScore = -1.0
        for (idx in middleRange) {
            val cur = buckets[idx].intensity
            val next = buckets.getOrNull(idx + 1)?.intensity ?: cur
            val smoothed = cur * 0.70 + next * 0.30
            if (smoothed > bestScore) {
                bestScore = smoothed
                bestIdx = idx
            }
        }
        if (bestIdx < 0) return null

        val peakIntensity = buckets[bestIdx].intensity
        if (peakIntensity < MIN_VALID_PEAK_INTENSITY) return null

        val safeMax = (effectiveDur - 5_000L).coerceAtLeast(0L)
        return buckets[bestIdx].startMs.coerceIn(0L, safeMax)
    }

    /**
     * Finds the first entry of the most-repeated chorus/hook block in synced lyrics outside the intro.
     */
    fun findChorusHookMs(lines: List<SyncedLyricLine>, trackDurationMs: Long = 0L): Long? {
        if (lines.size < 4) return null
        val effectiveDur = maxOf(trackDurationMs, lines.lastOrNull()?.timeMs ?: 0L)
        if (effectiveDur < 30_000L) return null

        val normalized = lines.map { normalizeLyricForChorusMatch(it.text) }
        val freq = HashMap<String, Int>(normalized.size)
        normalized.forEach { key ->
            if (key.length >= 8) {
                freq[key] = (freq[key] ?: 0) + 1
            }
        }

        val introFloorMs = minOf(14_000L, (effectiveDur * 0.12f).toLong())
        val outroCeilingMs = (effectiveDur * 0.85f).toLong()

        var bestIdx = -1
        var bestRank = 0
        for (i in lines.indices) {
            val t = lines[i].timeMs
            if (t < introFloorMs || t > outroCeilingMs) continue
            val count = freq[normalized[i]] ?: 0
            if (count < 2) continue

            val nextCount = freq[normalized.getOrElse(i + 1) { "" }] ?: 0
            val prevCount = freq[normalized.getOrElse(i - 1) { "" }] ?: 0
            // Prefer the opening line of a repeated multi-line chorus block
            var rank = count * 10
            if (nextCount >= 2) rank += 25
            if (prevCount < 2) rank += 12

            if (rank > bestRank) {
                bestRank = rank
                bestIdx = i
            }
        }
        return if (bestIdx >= 0) lines[bestIdx].timeMs else null
    }

    private fun normalizeLyricForChorusMatch(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("""\[[^]]*]|\([^)]*\)"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun collectHeatmapBuckets(root: JsonObject): List<HeatmapBucket> {
        val out = ArrayList<HeatmapBucket>()
        collectNamedObjects(root, "macroMarkersListEntity").forEach { entity ->
            val markersList = entity["markersList"]?.jsonObject ?: return@forEach
            val markerType = markersList["markerType"]?.jsonPrimitive?.contentOrNull
            if (markerType != null && !markerType.contains("HEATMAP", ignoreCase = true)) {
                return@forEach
            }
            markersList["markers"]?.jsonArray.orEmpty().forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val start = obj["startMillis"].asLongOrNull() ?: return@forEach
                val dur = obj["durationMillis"].asLongOrNull() ?: 0L
                val intensity = obj["intensityScoreNormalized"].asDoubleOrNull() ?: return@forEach
                out += HeatmapBucket(start, dur, intensity)
            }
        }
        if (out.isEmpty()) {
            collectNamedObjects(root, "heatMarkerRenderer").forEach { renderer ->
                val start = (renderer["timeRangeStartMillis"] ?: renderer["startMillis"]).asLongOrNull()
                    ?: return@forEach
                val dur = (renderer["markerDurationMillis"] ?: renderer["durationMillis"]).asLongOrNull() ?: 0L
                val intensity = (renderer["heatMarkerIntensityScoreNormalized"]
                    ?: renderer["intensityScoreNormalized"]).asDoubleOrNull() ?: return@forEach
                out += HeatmapBucket(start, dur, intensity)
            }
        }
        return out.sortedBy { it.startMs }
    }

    private fun collectNamedObjects(
        element: JsonElement,
        targetKey: String,
        out: MutableList<JsonObject> = mutableListOf()
    ): List<JsonObject> {
        when (element) {
            is JsonObject -> {
                element[targetKey]?.let { child ->
                    if (child is JsonObject) out += child
                }
                element.values.forEach { child -> collectNamedObjects(child, targetKey, out) }
            }
            is JsonArray -> element.forEach { child -> collectNamedObjects(child, targetKey, out) }
            is JsonPrimitive -> Unit
        }
        return out
    }

    private fun JsonElement?.asLongOrNull(): Long? {
        val p = this as? JsonPrimitive ?: return null
        return p.longOrNull ?: p.contentOrNull?.toLongOrNull()
    }

    private fun JsonElement?.asDoubleOrNull(): Double? {
        val p = this as? JsonPrimitive ?: return null
        return p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull()
    }
}
