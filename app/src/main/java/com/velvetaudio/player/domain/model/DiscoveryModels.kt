package com.velvetaudio.player.domain.model

enum class DiscoveryItemType {
    SONG,
    VIDEO,
    ALBUM,
    ARTIST,
    PLAYLIST
}

enum class SearchFilter(val label: String, val innertubeParams: String?) {
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"),
    VIDEOS("Videos", "EgWKAQIQAWoKEAMQBBAJEAoQBQ%3D%3D"),
    ALBUMS("Albums", "EgWKAQIYAWoKEAMQBBAJEAoQBQ%3D%3D"),
    ARTISTS("Artists", "EgWKAQIgAWoKEAMQBBAJEAoQBQ%3D%3D"),
    PLAYLISTS("Playlists", "EgWKAQIoAWoKEAMQBBAJEAoQBQ%3D%3D")
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class AudioQualityPreference(val label: String, val targetMaxBitrateKbps: Int) {
    LOSSLESS("Lossless (Bit-exact where available)", 1411),
    AUTO("Auto (Adaptive)", 320),
    HIGH("High (Up to 320 kbps)", 320),
    MEDIUM("Medium (~171 kbps Opus)", 171),
    LOW("Low (~64 kbps)", 64)
}

data class HomeSection(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val isCarousel: Boolean = true,
    val items: List<DiscoveryItem>
)

data class DiscoveryItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val type: DiscoveryItemType,
    val browseId: String? = null,
    val videoId: String? = null,
    val playlistId: String? = null,
    val artistId: String? = null,
    val durationMs: Long = 0L,
    val isExplicit: Boolean = false
) {
    fun toTrack(): Track {
        val (parsedArtist, parsedAlbum) = parseDiscoverySubtitle(subtitle)
        return Track(
            id = videoId ?: id,
            title = title,
            artist = parsedArtist,
            artistId = artistId,
            album = parsedAlbum,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            source = TrackSource.YOUTUBE,
            isExplicit = isExplicit,
            qualityBadge = if (type == DiscoveryItemType.VIDEO) AudioQualityBadge.VIDEO else AudioQualityBadge.HIGH_OPUS,
            hasVideo = true
        )
    }
}

private val DISCOVERY_MEDIA_PREFIXES = setOf(
    "song",
    "video",
    "single",
    "ep",
    "album",
    "playlist",
    "podcast",
    "episode",
    "youtube music"
)

private val DISCOVERY_DURATION_REGEX = Regex("""^\d+:\d{2}(:\d{2})?$""")
private val DISCOVERY_STATS_REGEX = Regex(
    """^[\d.,]+\s*[kKmMbB]?\s*(?:views|plays|subscribers|monthly listeners|listeners)$""",
    RegexOption.IGNORE_CASE
)
private val DISCOVERY_YEAR_REGEX = Regex("""^\d{4}$""")
private val FEAT_IN_TITLE_REGEX = Regex("""[\(\[]\s*(?:feat\.?|ft\.?)\s*([^\)\]]+)[\)\]]""", RegexOption.IGNORE_CASE)
private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:,|&|•|·|;|\bfeat\.?\b|\bft\.?\b|\bwith\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)

fun isPlaceholderArtistName(raw: String?): Boolean {
    val clean = raw?.trim()?.lowercase() ?: return true
    return clean.isBlank() ||
        clean in DISCOVERY_MEDIA_PREFIXES ||
        clean == "unknown" ||
        clean == "unknown artist" ||
        clean == "various artists"
}

fun parseDiscoverySubtitle(rawSubtitle: String): Pair<String, String?> {
    val cleanTokens = rawSubtitle
        .split("•", "·")
        .map { it.trim() }
        .filter { token ->
            token.isNotBlank() &&
                token.lowercase() !in DISCOVERY_MEDIA_PREFIXES &&
                !DISCOVERY_DURATION_REGEX.matches(token) &&
                !DISCOVERY_STATS_REGEX.matches(token) &&
                !DISCOVERY_YEAR_REGEX.matches(token)
        }
    val artist = cleanTokens.firstOrNull().orEmpty().ifBlank { "YouTube Music" }
    val album = cleanTokens.getOrNull(1)?.takeIf { it.isNotBlank() }
    return artist to album
}

fun splitArtistCredits(rawArtist: String, trackTitle: String = ""): List<String> {
    val cleanedMain = rawArtist
        .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .trim()
    val fromTitle = FEAT_IN_TITLE_REGEX.findAll(trackTitle)
        .map { it.groupValues[1].trim() }
        .joinToString(", ")

    val combined = listOf(cleanedMain, fromTitle)
        .filter { it.isNotBlank() }
        .joinToString(", ")

    val result = ArrayList<String>()
    val seen = HashSet<String>()
    combined.split(ARTIST_SPLIT_REGEX).forEach { part ->
        val candidate = part
            .trim()
            .trim('(', ')', '[', ']')
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (candidate.length >= 2 && !isPlaceholderArtistName(candidate)) {
            val key = candidate.lowercase()
            if (seen.add(key)) {
                result.add(candidate)
            }
        }
    }
    if (result.isEmpty() && cleanedMain.isNotBlank() && !isPlaceholderArtistName(cleanedMain)) {
        result.add(cleanedMain)
    }
    return result
}

data class CollectionDetail(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val description: String? = null,
    val artworkUrl: String? = null,
    val year: String? = null,
    val type: DiscoveryItemType,
    val tracks: List<Track>
)

data class MoodChip(
    val title: String,
    val browseId: String,
    val params: String? = null,
    val accentHex: Long = 0xFFE8A87C
)
