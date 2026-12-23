package com.velvetaudio.player.domain.model

data class SyncedLyricWord(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String
)

data class SyncedLyricLine(
    val timeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val words: List<SyncedLyricWord> = emptyList(),
    val romanizedText: String? = null,
    val translatedText: String? = null
)

data class LyricsDocument(
    val trackId: String,
    val syncedLines: List<SyncedLyricLine>,
    val plainLyrics: String? = null,
    val source: String = "LRCLIB",
    val isInstrumental: Boolean = false,
    val romanizedPlainLines: List<String>? = null,
    val translatedPlainLines: List<String>? = null,
    val translatedLanguageTag: String? = null
) {
    val hasSyncedLyrics: Boolean
        get() = syncedLines.isNotEmpty()

    val hasRomanizedLyrics: Boolean
        get() = syncedLines.any { !it.romanizedText.isNullOrBlank() } || !romanizedPlainLines.isNullOrEmpty()

    val hasTranslatedLyrics: Boolean
        get() = syncedLines.any { !it.translatedText.isNullOrBlank() } || !translatedPlainLines.isNullOrEmpty()
}
