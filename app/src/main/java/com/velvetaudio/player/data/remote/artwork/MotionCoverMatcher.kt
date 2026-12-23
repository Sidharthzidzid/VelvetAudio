package com.velvetaudio.player.data.remote.artwork

import java.text.Normalizer
import java.util.Locale

enum class MotionCoverSource {
    SPOTIFY,
    APPLE,
    TIDAL,
    COMMUNITY
}

data class ResolvedMotionCandidate(
    val url: String,
    val fallbackUrl: String? = null,
    val portraitUrl: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val source: MotionCoverSource
) {
    /**
     * Re-checks the returned metadata against the requested track so free-text
     * catalogue searches never attach the wrong song's or album's motion loop.
     */
    fun matches(wantTitle: String, wantArtist: String, wantAlbum: String?): Boolean {
        val normWantTitle = MotionCoverMatcher.cleanReleaseTitle(wantTitle).normalizeForMatch()
        val normGotTitle = title?.let { MotionCoverMatcher.cleanReleaseTitle(it).normalizeForMatch() }.orEmpty()
        val titleOk = title == null || normWantTitle.isBlank() || normGotTitle == normWantTitle

        val wantedArtists = splitArtistsForMatch(wantArtist)
        val ourArtists = splitArtistsForMatch(artist.orEmpty())
        val artistOk = artist == null || wantArtist.isBlank() ||
            MotionCoverMatcher.artistsCompatible(wantedArtists, ourArtists)

        val normWantAlbum = wantAlbum?.let { MotionCoverMatcher.cleanReleaseTitle(it).normalizeForMatch() }.orEmpty()
        val normGotAlbum = album?.let { MotionCoverMatcher.cleanReleaseTitle(it).normalizeForMatch() }.orEmpty()
        val albumOk = normGotAlbum.isBlank() || normWantAlbum.isBlank() ||
            normGotAlbum == normWantAlbum ||
            normGotAlbum.contains(normWantAlbum) ||
            normWantAlbum.contains(normGotAlbum)

        return titleOk && artistOk && albumOk
    }
}

internal object MotionCoverMatcher {
    private val TITLE_NOISE_REGEX = Regex(
        """\((?:from|feat|ft|official|lyrical|lyric|lyrics|video|audio|remaster|version)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official\s+(?:video|audio|music\s+video)|lyrical|full\s+song|4k\s+video)\b""",
        RegexOption.IGNORE_CASE
    )

    fun cleanReleaseTitle(raw: String): String = raw
        .substringBefore(" | ")
        .replace(TITLE_NOISE_REGEX, " ")
        .replace(Regex("""\s*-\s*from\s+["'“].*$""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .ifBlank { raw.trim() }

    fun cleanArtistCredit(raw: String): String = raw
        .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .trim()

    /**
     * Checks that two artist lists refer to the same recording. Accepts when either
     * all requested credits appear in the candidate (featured collaborators added) or
     * all candidate artists appear in the requested credits (e.g. YouTube lists lyricists/
     * composers alongside performers while Spotify/Apple credit only performers).
     */
    fun artistsCompatible(wanted: List<String>, credited: List<String>): Boolean {
        if (wanted.isEmpty() || credited.isEmpty()) return false
        val allWantedPresent = wanted.all { w -> credited.any { it == w } }
        val allCreditedSubsetOfWanted = credited.all { c -> wanted.any { it == c } }
        return allWantedPresent || allCreditedSubsetOfWanted
    }
}

internal fun String.normalizeForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

internal fun splitArtistsForMatch(raw: String): List<String> =
    raw.split(
        Regex(
            """(?:\s*,\s*|\s*&\s*|\s+×\s+|\s+x\s+|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)""",
            RegexOption.IGNORE_CASE
        )
    )
        .map { it.normalizeForMatch() }
        .filter { it.isNotBlank() }
