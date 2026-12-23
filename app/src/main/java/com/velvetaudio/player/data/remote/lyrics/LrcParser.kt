package com.velvetaudio.player.data.remote.lyrics

import com.velvetaudio.player.domain.model.SyncedLyricLine
import com.velvetaudio.player.domain.model.SyncedLyricWord

object LrcParser {

    private val lineTimestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordTimestampRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val metadataTagRegex = Regex("""^\[[a-zA-Z]+:.*]$""")

    fun parse(lrcContent: String?, totalDurationMs: Long = 0L): List<SyncedLyricLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        val rawLines = mutableListOf<Pair<Long, String>>()

        lrcContent.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || metadataTagRegex.matches(trimmed)) return@forEach

            val matches = lineTimestampRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) return@forEach

            val textPart = trimmed.replace(lineTimestampRegex, "").trim()
            matches.forEach { match ->
                val timeMs = parseTimestampMs(
                    minutesStr = match.groupValues[1],
                    secondsStr = match.groupValues[2],
                    fractionStr = match.groupValues[3]
                )
                rawLines += timeMs to textPart
            }
        }

        val sorted = rawLines.sortedBy { it.first }
        if (sorted.isEmpty()) return emptyList()

        return sorted.mapIndexed { index, (startMs, rawText) ->
            val nextStartMs = sorted.getOrNull(index + 1)?.first
                ?: if (totalDurationMs > startMs) totalDurationMs else startMs + 5000L
            val endMs = maxOf(startMs + 600L, nextStartMs)

            val parsedWords = parseEnhancedWords(rawText, startMs, endMs)
            val cleanText = rawText.replace(wordTimestampRegex, "").replace(Regex("\\s+"), " ").trim()

            val words = if (parsedWords.isNotEmpty()) {
                parsedWords
            } else {
                buildInterpolatedWords(cleanText, startMs, endMs)
            }

            SyncedLyricLine(
                timeMs = startMs,
                endTimeMs = endMs,
                text = cleanText.ifEmpty { "♪" },
                words = words
            )
        }
    }

    private fun parseEnhancedWords(
        rawText: String,
        lineStartMs: Long,
        lineEndMs: Long
    ): List<SyncedLyricWord> {
        val matches = wordTimestampRegex.findAll(rawText).toList()
        if (matches.isEmpty()) return emptyList()

        val words = mutableListOf<SyncedLyricWord>()
        for (i in matches.indices) {
            val currentMatch = matches[i]
            val startMs = parseTimestampMs(
                currentMatch.groupValues[1],
                currentMatch.groupValues[2],
                currentMatch.groupValues[3]
            ).coerceAtLeast(lineStartMs)

            val endMs = if (i + 1 < matches.size) {
                val next = matches[i + 1]
                parseTimestampMs(next.groupValues[1], next.groupValues[2], next.groupValues[3])
            } else {
                lineEndMs
            }

            val tokenEnd = if (i + 1 < matches.size) matches[i + 1].range.first else rawText.length
            val tokenText = rawText.substring(currentMatch.range.last + 1, tokenEnd).trim()
            if (tokenText.isNotEmpty()) {
                words += SyncedLyricWord(
                    startTimeMs = startMs,
                    endTimeMs = maxOf(startMs + 120L, endMs),
                    text = tokenText
                )
            }
        }
        return words
    }

    private fun buildInterpolatedWords(
        cleanText: String,
        lineStartMs: Long,
        lineEndMs: Long
    ): List<SyncedLyricWord> {
        if (cleanText.isBlank()) return emptyList()
        val tokens = cleanText.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        val totalChars = tokens.sumOf { it.length.coerceAtLeast(1) }.toFloat()
        val spanMs = (lineEndMs - lineStartMs).coerceAtLeast(500L)
        var cursorMs = lineStartMs.toFloat()

        return tokens.map { word ->
            val share = (word.length.coerceAtLeast(1) / totalChars) * spanMs
            val start = cursorMs.toLong()
            val end = (cursorMs + share).toLong().coerceAtLeast(start + 80L)
            cursorMs += share
            SyncedLyricWord(
                startTimeMs = start,
                endTimeMs = end,
                text = word
            )
        }
    }

    private fun parseTimestampMs(
        minutesStr: String,
        secondsStr: String,
        fractionStr: String
    ): Long {
        val minutes = minutesStr.toLongOrNull() ?: 0L
        val seconds = secondsStr.toLongOrNull() ?: 0L
        val millis = when (fractionStr.length) {
            0 -> 0L
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            else -> fractionStr.take(3).toLongOrNull() ?: 0L
        }
        return (minutes * 60_000L) + (seconds * 1000L) + millis
    }
}
