package com.velvetaudio.player.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.velvetaudio.player.domain.model.AudioDeviceProfile
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.ReverbPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.velvetDataStore: DataStore<Preferences> by preferencesDataStore(name = "velvet_settings")

enum class SourceOrderMode(val label: String, val description: String) {
    LOCAL_FIRST("Offline & Local First", "Play downloaded or local high-res files before streaming"),
    STREAM_FIRST("YouTube Stream First", "Always resolve fresh online streams first"),
    LOSSLESS_PRIORITY("Highest Bitrate Priority", "Prefer highest available quality regardless of source")
}

enum class BitPerfectMode(val title: String, val subtitle: String) {
    OFF("Off", "Audio goes through Android's mixer and VelvetAudio's effects."),
    USB_DAC_DIRECT("USB DAC (direct driver)", "VelvetAudio routes directly to the USB DAC and lets hardware manage level."),
    BUILT_IN_AAUDIO("Built-in DAC (AAudio exclusive)", "Requests exclusive direct hardware output when supported by Android 14+ HAL."),
    USB_DAC_ANDROID14("USB DAC (Android 14+ Bit-Perfect)", "Requests Android 14 MIXER_BEHAVIOR_BIT_PERFECT without resampling or DSP.")
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class PlayerThemeStyle(val label: String) {
    DEFAULT("Default"),
    LEGACY("Legacy"),
    SIMPLE("Simple")
}

enum class AppIconVariant(val label: String) {
    DEFAULT("Default"),
    MONOCHROME("Monochrome"),
    LIQUID_GLASS("Liquid Glass"),
    LIQUID_GLASS_DARK("Liquid Glass Dark")
}

enum class AutomixPerformanceMode(
    val label: String,
    val subtitle: String,
    val workerThreads: Int,
    val hopMs: Double,
    val scanWindowSec: Double
) {
    BATTERY("Battery", "Single thread · coarse beat envelope · pauses in battery saver", 1, 40.0, 6.0),
    BALANCED("Balanced", "Dual threads · adaptive lookahead · low overhead", 2, 20.0, 10.0),
    PERFORMANCE("Performance", "Multi-thread · 10ms high-precision beat & RMS transition scan", 4, 10.0, 15.0)
}

enum class DriveBackupFrequency(val label: String, val intervalHours: Long) {
    OFF("Off", 0L),
    DAILY("Daily", 24L),
    WEEKLY("Weekly", 168L),
    MONTHLY("Monthly", 720L)
}

@Serializable
data class AddonSourceConfig(
    val id: String,
    val baseUrl: String,
    val name: String = "",
    val pickedQuality: String? = null,
    val enabled: Boolean = true
)

data class UserSettings(
    // Playback & Audio Quality
    val crossfadeSeconds: Int = 4,
    val automixEnabled: Boolean = true,
    val automixPerformanceMode: AutomixPerformanceMode = AutomixPerformanceMode.BALANCED,
    val artTransitionEnabled: Boolean = true,
    val miniPlayerArtTransitionEnabled: Boolean = true,
    val gaplessEnabled: Boolean = true,
    val audioQuality: AudioQualityPreference = AudioQualityPreference.HIGH,
    val wifiAudioQuality: AudioQualityPreference = AudioQualityPreference.HIGH,
    val mobileAudioQuality: AudioQualityPreference = AudioQualityPreference.MEDIUM,
    val downloadQuality: AudioQualityPreference = AudioQualityPreference.HIGH,
    val directSourceStream: Boolean = true,
    val sourceOrderMode: SourceOrderMode = SourceOrderMode.LOCAL_FIRST,
    val jiosaavnSourceEnabled: Boolean = false,
    val trackLengthToleranceSeconds: Int = 6,
    val addons: List<AddonSourceConfig> = emptyList(),
    val webDavEnabled: Boolean = false,
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val smbEnabled: Boolean = false,
    val smbHost: String = "",
    val smbShare: String = "",
    val smbBasePath: String = "",
    val smbUsername: String = "",
    val smbPassword: String = "",
    val smartAudioAlignment: Boolean = true,
    val outputPrecision32Bit: Boolean = true,
    val preferUsbDac: Boolean = true,
    val bitPerfectMode: BitPerfectMode = BitPerfectMode.OFF,
    val loudnessNormalization: Boolean = false,
    val disableNormalizationOnSpeaker: Boolean = false,
    val fadeOutBeforePausing: Boolean = true,
    val spatialAtmosEnabled: Boolean = false,

    // Downloads & Storage
    val wifiOnlyDownloads: Boolean = false,
    val exportCompatibleDownloads: Boolean = false,
    val keepPlaylistsUpdated: Boolean = false,
    val downloadLikedSongs: Boolean = false,
    val showCachedSongsFolder: Boolean = false,
    val songCacheLimitMb: Int = 512,

    // Content Preferences
    val hideExplicitContent: Boolean = false,
    val preferMusicVideoMode: Boolean = false,
    val preferMusicOnlyVersion: Boolean = true,
    val hideRecents: Boolean = false,
    val hideVideosFromHome: Boolean = false,
    val hideTopPicksForYou: Boolean = false,
    val hideFindYourMood: Boolean = false,
    val squareVideoThumbnails: Boolean = false,
    val contentRegionCode: String = "US",
    val contentLanguageCode: String = "en",

    // Appearance
    val appThemeMode: AppThemeMode = AppThemeMode.DARK,
    val appFontStyle: String = "Default",
    val reduceAnimation: Boolean = false,
    val reduceDynamicBlur: Boolean = false,
    val disableBlendEffects: Boolean = false,
    val liquidGlassEnabled: Boolean = true,
    val lowPowerBackdrop: Boolean = false,
    val progressiveBlurEnabled: Boolean = true,
    val fullScreenCoverArt: Boolean = false,
    val fullScreenCollectionCover: Boolean = true,
    val showTotalDuration: Boolean = false,
    val playerThemeStyle: PlayerThemeStyle = PlayerThemeStyle.DEFAULT,
    val animatedCoverArt: Boolean = true,
    val canvasOverCellular: Boolean = true,
    val prioritizeSpotifyCanvas: Boolean = true,
    val disableSpotifyCanvas: Boolean = false,
    val hideLyricsPreview: Boolean = false,
    val blurUnfocusedLyrics: Boolean = true,
    val romanizedOnlyLyrics: Boolean = false,
    val translationLanguageCode: String = "",
    val dynamicArtworkTheme: Boolean = true,
    val seasonalEffectsEnabled: Boolean = true,

    // Performance
    val highPerformanceMode: Boolean = true,
    val refreshRateHz: Int = 120,
    val prefetchNextTrack: Boolean = true,

    // Local & Language
    val minLocalDurationSeconds: Int = 10,
    val appLanguage: String = "English",

    // Miscellaneous & Behavior
    val playNextOnSwipe: Boolean = true,
    val dontRepeatInSession: Boolean = true,
    val stopMusicOnCloseFromRecents: Boolean = true,
    val hideVolumeBar: Boolean = false,
    val showListenTogetherButton: Boolean = false,
    val hideStatusBarInPlayer: Boolean = false,
    val showQueueHistory: Boolean = false,
    val hideSongStatus: Boolean = false,
    val bestPartButton: Boolean = true,
    val showStatsForNerds: Boolean = true,
    val appLoggingEnabled: Boolean = true,
    val autoCheckUpdatesEnabled: Boolean = true,
    val skippedUpdateTag: String? = null,
    val appIconVariant: AppIconVariant = AppIconVariant.DEFAULT,

    // Backup & Genre Enrichment + Listen Together Relay
    val workOutGenresEnabled: Boolean = true,
    val driveBackupAccount: String? = null,
    val driveBackupAccountName: String? = null,
    val driveBackupFrequency: DriveBackupFrequency = DriveBackupFrequency.DAILY,
    val driveBackupOverCellular: Boolean = false,
    val lastDriveBackupAt: Long = 0L,
    val customPartyServerUrl: String = "",

    // Studio & Equalizer
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val reverbPreset: ReverbPreset = ReverbPreset.NONE,
    val skipSilence: Boolean = false,
    val autoRadioQueue: Boolean = true,
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: String = "Velvet Warm",
    val equalizerBandLevelsMb: List<Int> = EqualizerState.BUILTIN_PRESETS["Velvet Warm"] ?: listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val preampGainDb: Float = 0f,
    val channelBalance: Float = 0f,
    val vocalCutEnabled: Boolean = false,
    val useParametric10BandEq: Boolean = true,
    val autoDeviceProfilesEnabled: Boolean = true,
    val savedDeviceProfiles: List<AudioDeviceProfile> = emptyList(),

    // Scrobbling, Recognition, Lyrics Offset & Widgets
    val listenBrainzToken: String? = null,
    val listenBrainzUsername: String? = null,
    val lastFmApiKey: String? = null,
    val lastFmApiSecret: String? = null,
    val lastFmSessionKey: String? = null,
    val lastFmUsername: String? = null,
    val lyricOffsetsMs: Map<String, Long> = emptyMap(),
    val autoCacheOfflineLyrics: Boolean = true,
    val widgetDynamicTint: Boolean = true,

    // Account Sync
    val ytGoogleAccount: String? = null,
    val ytAccountName: String? = null,
    val ytAccountHandle: String? = null,
    val ytAccountAvatarUrl: String? = null,
    val lastYtSyncAt: Long = 0L,
    val hasDismissedConnectPrompt: Boolean = false,
    val spotifySpDcCookie: String? = null,
    val spotifyAccountName: String? = null,
    val spotifyAccountAvatarUrl: String? = null,
    val spotifyAccessToken: String? = null,
    val spotifyTokenExpiryMs: Long = 0L
) {
    val isYtConnected: Boolean
        get() = !ytGoogleAccount.isNullOrBlank()

    val isSpotifyConnected: Boolean
        get() = !spotifySpDcCookie.isNullOrBlank()
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val AUTOMIX_ENABLED = booleanPreferencesKey("automix_enabled")
        val AUTOMIX_PERFORMANCE_MODE = stringPreferencesKey("automix_performance_mode")
        val ART_TRANSITION = booleanPreferencesKey("art_transition_enabled")
        val MINI_ART_TRANSITION = booleanPreferencesKey("mini_art_transition_enabled")
        val GAPLESS_ENABLED = booleanPreferencesKey("gapless_enabled")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val WIFI_QUALITY = stringPreferencesKey("wifi_audio_quality")
        val MOBILE_QUALITY = stringPreferencesKey("mobile_audio_quality")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_audio_quality")
        val DIRECT_SOURCE_STREAM = booleanPreferencesKey("direct_source_stream")
        val SOURCE_ORDER_MODE = stringPreferencesKey("source_order_mode")
        val JIOSAAVN_ENABLED = booleanPreferencesKey("jiosaavn_source_enabled")
        val TRACK_LENGTH_TOLERANCE = intPreferencesKey("track_length_tolerance_sec")
        val ADDONS_JSON = stringPreferencesKey("addons_json")
        val WEBDAV_ENABLED = booleanPreferencesKey("webdav_enabled")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USERNAME = stringPreferencesKey("webdav_username")
        val WEBDAV_PASSWORD = stringPreferencesKey("webdav_password")
        val SMB_ENABLED = booleanPreferencesKey("smb_enabled")
        val SMB_HOST = stringPreferencesKey("smb_host")
        val SMB_SHARE = stringPreferencesKey("smb_share")
        val SMB_BASE_PATH = stringPreferencesKey("smb_base_path")
        val SMB_USERNAME = stringPreferencesKey("smb_username")
        val SMB_PASSWORD = stringPreferencesKey("smb_password")
        val SMART_AUDIO_ALIGNMENT = booleanPreferencesKey("smart_audio_alignment")
        val OUTPUT_PRECISION_32BIT = booleanPreferencesKey("output_precision_32bit")
        val PREFER_USB_DAC = booleanPreferencesKey("prefer_usb_dac")
        val BIT_PERFECT_MODE = stringPreferencesKey("bit_perfect_mode")
        val LOUDNESS_NORMALIZATION = booleanPreferencesKey("loudness_normalization")
        val DISABLE_NORM_SPEAKER = booleanPreferencesKey("disable_norm_on_speaker")
        val FADE_OUT_BEFORE_PAUSE = booleanPreferencesKey("fade_out_before_pause")
        val SPATIAL_ATMOS = booleanPreferencesKey("spatial_atmos_enabled")

        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val EXPORT_COMPATIBLE_DL = booleanPreferencesKey("export_compatible_downloads")
        val KEEP_PLAYLISTS_UPDATED = booleanPreferencesKey("keep_playlists_updated")
        val DOWNLOAD_LIKED_SONGS = booleanPreferencesKey("download_liked_songs")
        val SHOW_CACHED_FOLDER = booleanPreferencesKey("show_cached_songs_folder")
        val SONG_CACHE_LIMIT_MB = intPreferencesKey("song_cache_limit_mb")

        val HIDE_EXPLICIT = booleanPreferencesKey("hide_explicit_content")
        val PREFER_VIDEO_MODE = booleanPreferencesKey("prefer_music_video_mode")
        val PREFER_MUSIC_ONLY = booleanPreferencesKey("prefer_music_only_version")
        val HIDE_RECENTS = booleanPreferencesKey("hide_recents")
        val HIDE_VIDEOS_HOME = booleanPreferencesKey("hide_videos_from_home")
        val HIDE_TOP_PICKS = booleanPreferencesKey("hide_top_picks_for_you")
        val HIDE_FIND_MOOD = booleanPreferencesKey("hide_find_your_mood")
        val SQUARE_VIDEO_THUMBS = booleanPreferencesKey("square_video_thumbnails")
        val CONTENT_REGION = stringPreferencesKey("content_region_code")
        val CONTENT_LANG = stringPreferencesKey("content_language_code")

        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val APP_FONT_STYLE = stringPreferencesKey("app_font_style")
        val REDUCE_ANIMATION = booleanPreferencesKey("reduce_animation")
        val REDUCE_DYNAMIC_BLUR = booleanPreferencesKey("reduce_dynamic_blur")
        val DISABLE_BLEND_EFFECTS = booleanPreferencesKey("disable_blend_effects")
        val LIQUID_GLASS = booleanPreferencesKey("liquid_glass_enabled")
        val LOW_POWER_BACKDROP = booleanPreferencesKey("low_power_backdrop")
        val PROGRESSIVE_BLUR = booleanPreferencesKey("progressive_blur_enabled")
        val FULLSCREEN_COVER_ART = booleanPreferencesKey("fullscreen_cover_art")
        val FULLSCREEN_COLLECTION_COVER = booleanPreferencesKey("fullscreen_collection_cover")
        val SHOW_TOTAL_DURATION = booleanPreferencesKey("show_total_duration")
        val PLAYER_THEME_STYLE = stringPreferencesKey("player_theme_style")
        val ANIMATED_COVER_ART = booleanPreferencesKey("animated_cover_art")
        val CANVAS_OVER_CELLULAR = booleanPreferencesKey("canvas_over_cellular")
        val PRIORITIZE_SPOTIFY_CANVAS = booleanPreferencesKey("prioritize_spotify_canvas")
        val DISABLE_SPOTIFY_CANVAS = booleanPreferencesKey("disable_spotify_canvas")
        val HIDE_LYRICS_PREVIEW = booleanPreferencesKey("hide_lyrics_preview")
        val BLUR_UNFOCUSED_LYRICS = booleanPreferencesKey("blur_unfocused_lyrics")
        val ROMANIZED_ONLY_LYRICS = booleanPreferencesKey("romanized_only_lyrics")
        val TRANSLATION_LANG_CODE = stringPreferencesKey("translation_language_code")
        val DYNAMIC_ARTWORK_THEME = booleanPreferencesKey("dynamic_artwork_theme")
        val SEASONAL_EFFECTS_ENABLED = booleanPreferencesKey("seasonal_effects_enabled")

        val HIGH_PERFORMANCE_MODE = booleanPreferencesKey("high_performance_mode")
        val REFRESH_RATE_HZ = intPreferencesKey("refresh_rate_hz")
        val PREFETCH_NEXT = booleanPreferencesKey("prefetch_next_track")

        val MIN_LOCAL_DURATION = intPreferencesKey("min_local_duration_sec")
        val APP_LANGUAGE = stringPreferencesKey("app_language")

        val PLAY_NEXT_ON_SWIPE = booleanPreferencesKey("play_next_on_swipe")
        val DONT_REPEAT_IN_SESSION = booleanPreferencesKey("dont_repeat_in_session")
        val STOP_MUSIC_ON_RECENTS_CLOSE = booleanPreferencesKey("stop_music_on_recents_close")
        val HIDE_VOLUME_BAR = booleanPreferencesKey("hide_volume_bar")
        val SHOW_LISTEN_TOGETHER_BTN = booleanPreferencesKey("show_listen_together_btn")
        val HIDE_STATUS_BAR_PLAYER = booleanPreferencesKey("hide_status_bar_player")
        val SHOW_QUEUE_HISTORY = booleanPreferencesKey("show_queue_history")
        val HIDE_SONG_STATUS = booleanPreferencesKey("hide_song_status")
        val BEST_PART_BUTTON = booleanPreferencesKey("best_part_button")
        val SHOW_STATS_FOR_NERDS = booleanPreferencesKey("show_stats_for_nerds")
        val APP_LOGGING_ENABLED = booleanPreferencesKey("app_logging_enabled")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates_enabled")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val APP_ICON_VARIANT = stringPreferencesKey("app_icon_variant")

        val WORK_OUT_GENRES = booleanPreferencesKey("work_out_genres_enabled")
        val DRIVE_BACKUP_ACCOUNT = stringPreferencesKey("drive_backup_account")
        val DRIVE_BACKUP_NAME = stringPreferencesKey("drive_backup_name")
        val DRIVE_BACKUP_FREQ = stringPreferencesKey("drive_backup_frequency")
        val DRIVE_BACKUP_CELLULAR = booleanPreferencesKey("drive_backup_over_cellular")
        val LAST_DRIVE_BACKUP_AT = longPreferencesKey("last_drive_backup_at")
        val CUSTOM_PARTY_SERVER = stringPreferencesKey("custom_party_server_url")

        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val REVERB_PRESET = stringPreferencesKey("reverb_preset")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val AUTO_RADIO_QUEUE = booleanPreferencesKey("auto_radio_queue")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost_strength")
        val VIRTUALIZER = intPreferencesKey("virtualizer_strength")
        val PREAMP_GAIN_DB = floatPreferencesKey("eq_preamp_gain_db")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val VOCAL_CUT_ENABLED = booleanPreferencesKey("vocal_cut_enabled")
        val USE_PARAMETRIC_10_BAND = booleanPreferencesKey("use_parametric_10_band_eq")
        val AUTO_DEVICE_PROFILES = booleanPreferencesKey("auto_device_profiles_enabled")
        val DEVICE_PROFILES_JSON = stringPreferencesKey("device_profiles_json")
        val LISTENBRAINZ_TOKEN = stringPreferencesKey("listenbrainz_token")
        val LISTENBRAINZ_USER = stringPreferencesKey("listenbrainz_username")
        val LASTFM_API_KEY = stringPreferencesKey("lastfm_api_key")
        val LASTFM_API_SECRET = stringPreferencesKey("lastfm_api_secret")
        val LASTFM_SESSION_KEY = stringPreferencesKey("lastfm_session_key")
        val LASTFM_USERNAME = stringPreferencesKey("lastfm_username")
        val LYRIC_OFFSETS_JSON = stringPreferencesKey("lyric_offsets_json")
        val AUTO_CACHE_OFFLINE_LYRICS = booleanPreferencesKey("auto_cache_offline_lyrics")
        val WIDGET_DYNAMIC_TINT = booleanPreferencesKey("widget_dynamic_tint")
        val YT_GOOGLE_ACCOUNT = stringPreferencesKey("yt_google_account")
        val YT_ACCOUNT_NAME = stringPreferencesKey("yt_account_name")
        val YT_ACCOUNT_HANDLE = stringPreferencesKey("yt_account_handle")
        val YT_ACCOUNT_AVATAR = stringPreferencesKey("yt_account_avatar")
        val YT_LAST_SYNC_AT = longPreferencesKey("yt_last_sync_at")
        val DISMISSED_CONNECT_PROMPT = booleanPreferencesKey("dismissed_connect_prompt")
        val SPOTIFY_SP_DC = stringPreferencesKey("spotify_sp_dc")
        val SPOTIFY_ACCOUNT_NAME = stringPreferencesKey("spotify_account_name")
        val SPOTIFY_ACCOUNT_AVATAR = stringPreferencesKey("spotify_account_avatar")
        val SPOTIFY_ACCESS_TOKEN = stringPreferencesKey("spotify_access_token")
        val SPOTIFY_TOKEN_EXPIRY_MS = longPreferencesKey("spotify_token_expiry_ms")
    }

    val settingsFlow: Flow<UserSettings> = context.velvetDataStore.data.map(::mapUserSettings)

    private fun mapUserSettings(prefs: Preferences): UserSettings {
        val defaultLevels = EqualizerState.BUILTIN_PRESETS["Velvet Warm"] ?: listOf(0, 0, 0, 0, 0)
        val parsedLevels = prefs.safeGet(Keys.EQ_BANDS_CSV)
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: defaultLevels

        val legacyQuality = parseEnum(prefs.safeGet(Keys.AUDIO_QUALITY), AudioQualityPreference.HIGH)
        val reduceBlur = prefs.safeGet(Keys.REDUCE_DYNAMIC_BLUR) ?: false
        val parsedAddons = prefs.safeGet(Keys.ADDONS_JSON)
            ?.let { raw -> runCatching { settingsJson.decodeFromString<List<AddonSourceConfig>>(raw) }.getOrNull() }
            ?: emptyList()
        val parsedDeviceProfiles = prefs.safeGet(Keys.DEVICE_PROFILES_JSON)
            ?.let { raw -> runCatching { settingsJson.decodeFromString<List<AudioDeviceProfile>>(raw) }.getOrNull() }
            ?: emptyList()
        val parsedLyricOffsets = prefs.safeGet(Keys.LYRIC_OFFSETS_JSON)
            ?.let { raw -> runCatching { settingsJson.decodeFromString<Map<String, Long>>(raw) }.getOrNull() }
            ?: emptyMap()

        return UserSettings(
            crossfadeSeconds = (prefs.safeGet(Keys.CROSSFADE_SECONDS) ?: 4).coerceIn(0, 12),
            automixEnabled = prefs.safeGet(Keys.AUTOMIX_ENABLED) ?: true,
            automixPerformanceMode = parseEnum(prefs.safeGet(Keys.AUTOMIX_PERFORMANCE_MODE), AutomixPerformanceMode.BALANCED),
            artTransitionEnabled = prefs.safeGet(Keys.ART_TRANSITION) ?: true,
            miniPlayerArtTransitionEnabled = prefs.safeGet(Keys.MINI_ART_TRANSITION) ?: true,
            gaplessEnabled = prefs.safeGet(Keys.GAPLESS_ENABLED) ?: true,
            audioQuality = legacyQuality,
            wifiAudioQuality = parseEnum(prefs.safeGet(Keys.WIFI_QUALITY), legacyQuality),
            mobileAudioQuality = parseEnum(prefs.safeGet(Keys.MOBILE_QUALITY), AudioQualityPreference.MEDIUM),
            downloadQuality = parseEnum(prefs.safeGet(Keys.DOWNLOAD_QUALITY), AudioQualityPreference.HIGH),
            directSourceStream = prefs.safeGet(Keys.DIRECT_SOURCE_STREAM) ?: true,
            sourceOrderMode = parseEnum(prefs.safeGet(Keys.SOURCE_ORDER_MODE), SourceOrderMode.LOCAL_FIRST),
            jiosaavnSourceEnabled = prefs.safeGet(Keys.JIOSAAVN_ENABLED) ?: false,
            trackLengthToleranceSeconds = (prefs.safeGet(Keys.TRACK_LENGTH_TOLERANCE) ?: 6).coerceIn(2, 30),
            addons = parsedAddons,
            webDavEnabled = prefs.safeGet(Keys.WEBDAV_ENABLED) ?: false,
            webDavUrl = prefs.safeGet(Keys.WEBDAV_URL) ?: "",
            webDavUsername = prefs.safeGet(Keys.WEBDAV_USERNAME) ?: "",
            webDavPassword = prefs.safeGet(Keys.WEBDAV_PASSWORD) ?: "",
            smbEnabled = prefs.safeGet(Keys.SMB_ENABLED) ?: false,
            smbHost = prefs.safeGet(Keys.SMB_HOST) ?: "",
            smbShare = prefs.safeGet(Keys.SMB_SHARE) ?: "",
            smbBasePath = prefs.safeGet(Keys.SMB_BASE_PATH) ?: "",
            smbUsername = prefs.safeGet(Keys.SMB_USERNAME) ?: "",
            smbPassword = prefs.safeGet(Keys.SMB_PASSWORD) ?: "",
            smartAudioAlignment = prefs.safeGet(Keys.SMART_AUDIO_ALIGNMENT) ?: true,
            outputPrecision32Bit = prefs.safeGet(Keys.OUTPUT_PRECISION_32BIT) ?: true,
            preferUsbDac = prefs.safeGet(Keys.PREFER_USB_DAC) ?: true,
            bitPerfectMode = parseEnum(prefs.safeGet(Keys.BIT_PERFECT_MODE), BitPerfectMode.OFF),
            loudnessNormalization = prefs.safeGet(Keys.LOUDNESS_NORMALIZATION) ?: false,
            disableNormalizationOnSpeaker = prefs.safeGet(Keys.DISABLE_NORM_SPEAKER) ?: false,
            fadeOutBeforePausing = prefs.safeGet(Keys.FADE_OUT_BEFORE_PAUSE) ?: true,
            spatialAtmosEnabled = prefs.safeGet(Keys.SPATIAL_ATMOS) ?: false,

            wifiOnlyDownloads = prefs.safeGet(Keys.WIFI_ONLY_DOWNLOADS) ?: false,
            exportCompatibleDownloads = prefs.safeGet(Keys.EXPORT_COMPATIBLE_DL) ?: false,
            keepPlaylistsUpdated = prefs.safeGet(Keys.KEEP_PLAYLISTS_UPDATED) ?: false,
            downloadLikedSongs = prefs.safeGet(Keys.DOWNLOAD_LIKED_SONGS) ?: false,
            showCachedSongsFolder = prefs.safeGet(Keys.SHOW_CACHED_FOLDER) ?: false,
            songCacheLimitMb = prefs.safeGet(Keys.SONG_CACHE_LIMIT_MB) ?: 512,

            hideExplicitContent = prefs.safeGet(Keys.HIDE_EXPLICIT) ?: false,
            preferMusicVideoMode = prefs.safeGet(Keys.PREFER_VIDEO_MODE) ?: false,
            preferMusicOnlyVersion = prefs.safeGet(Keys.PREFER_MUSIC_ONLY) ?: true,
            hideRecents = prefs.safeGet(Keys.HIDE_RECENTS) ?: false,
            hideVideosFromHome = prefs.safeGet(Keys.HIDE_VIDEOS_HOME) ?: false,
            hideTopPicksForYou = prefs.safeGet(Keys.HIDE_TOP_PICKS) ?: false,
            hideFindYourMood = prefs.safeGet(Keys.HIDE_FIND_MOOD) ?: false,
            squareVideoThumbnails = prefs.safeGet(Keys.SQUARE_VIDEO_THUMBS) ?: false,
            contentRegionCode = prefs.safeGet(Keys.CONTENT_REGION) ?: "US",
            contentLanguageCode = prefs.safeGet(Keys.CONTENT_LANG) ?: "en",

            appThemeMode = parseEnum(prefs.safeGet(Keys.APP_THEME_MODE), AppThemeMode.DARK),
            appFontStyle = prefs.safeGet(Keys.APP_FONT_STYLE) ?: "Default",
            reduceAnimation = prefs.safeGet(Keys.REDUCE_ANIMATION) ?: false,
            reduceDynamicBlur = reduceBlur,
            disableBlendEffects = prefs.safeGet(Keys.DISABLE_BLEND_EFFECTS) ?: false,
            liquidGlassEnabled = (prefs.safeGet(Keys.LIQUID_GLASS) ?: true) && !reduceBlur,
            lowPowerBackdrop = prefs.safeGet(Keys.LOW_POWER_BACKDROP) ?: false,
            progressiveBlurEnabled = (prefs.safeGet(Keys.PROGRESSIVE_BLUR) ?: true) && !reduceBlur,
            fullScreenCoverArt = prefs.safeGet(Keys.FULLSCREEN_COVER_ART) ?: false,
            fullScreenCollectionCover = prefs.safeGet(Keys.FULLSCREEN_COLLECTION_COVER) ?: true,
            showTotalDuration = prefs.safeGet(Keys.SHOW_TOTAL_DURATION) ?: false,
            playerThemeStyle = parseEnum(prefs.safeGet(Keys.PLAYER_THEME_STYLE), PlayerThemeStyle.DEFAULT),
            animatedCoverArt = prefs.safeGet(Keys.ANIMATED_COVER_ART) ?: true,
            canvasOverCellular = prefs.safeGet(Keys.CANVAS_OVER_CELLULAR) ?: true,
            prioritizeSpotifyCanvas = prefs.safeGet(Keys.PRIORITIZE_SPOTIFY_CANVAS) ?: true,
            disableSpotifyCanvas = prefs.safeGet(Keys.DISABLE_SPOTIFY_CANVAS) ?: false,
            hideLyricsPreview = prefs.safeGet(Keys.HIDE_LYRICS_PREVIEW) ?: false,
            blurUnfocusedLyrics = prefs.safeGet(Keys.BLUR_UNFOCUSED_LYRICS) ?: true,
            romanizedOnlyLyrics = prefs.safeGet(Keys.ROMANIZED_ONLY_LYRICS) ?: false,
            translationLanguageCode = prefs.safeGet(Keys.TRANSLATION_LANG_CODE) ?: "",
            dynamicArtworkTheme = prefs.safeGet(Keys.DYNAMIC_ARTWORK_THEME) ?: true,
            seasonalEffectsEnabled = prefs.safeGet(Keys.SEASONAL_EFFECTS_ENABLED) ?: true,

            highPerformanceMode = prefs.safeGet(Keys.HIGH_PERFORMANCE_MODE) ?: true,
            refreshRateHz = prefs.safeGet(Keys.REFRESH_RATE_HZ) ?: 120,
            prefetchNextTrack = prefs.safeGet(Keys.PREFETCH_NEXT) ?: true,

            minLocalDurationSeconds = prefs.safeGet(Keys.MIN_LOCAL_DURATION) ?: 10,
            appLanguage = prefs.safeGet(Keys.APP_LANGUAGE) ?: "English",

            playNextOnSwipe = prefs.safeGet(Keys.PLAY_NEXT_ON_SWIPE) ?: true,
            dontRepeatInSession = prefs.safeGet(Keys.DONT_REPEAT_IN_SESSION) ?: true,
            stopMusicOnCloseFromRecents = prefs.safeGet(Keys.STOP_MUSIC_ON_RECENTS_CLOSE) ?: true,
            hideVolumeBar = prefs.safeGet(Keys.HIDE_VOLUME_BAR) ?: false,
            showListenTogetherButton = prefs.safeGet(Keys.SHOW_LISTEN_TOGETHER_BTN) ?: false,
            hideStatusBarInPlayer = prefs.safeGet(Keys.HIDE_STATUS_BAR_PLAYER) ?: false,
            showQueueHistory = prefs.safeGet(Keys.SHOW_QUEUE_HISTORY) ?: false,
            hideSongStatus = prefs.safeGet(Keys.HIDE_SONG_STATUS) ?: false,
            bestPartButton = prefs.safeGet(Keys.BEST_PART_BUTTON) ?: true,
            showStatsForNerds = prefs.safeGet(Keys.SHOW_STATS_FOR_NERDS) ?: true,
            appLoggingEnabled = prefs.safeGet(Keys.APP_LOGGING_ENABLED) ?: true,
            autoCheckUpdatesEnabled = prefs.safeGet(Keys.AUTO_CHECK_UPDATES) ?: true,
            skippedUpdateTag = prefs.safeGet(Keys.SKIPPED_UPDATE_TAG),
            appIconVariant = parseEnum(prefs.safeGet(Keys.APP_ICON_VARIANT), AppIconVariant.DEFAULT),

            workOutGenresEnabled = prefs.safeGet(Keys.WORK_OUT_GENRES) ?: true,
            driveBackupAccount = prefs.safeGet(Keys.DRIVE_BACKUP_ACCOUNT),
            driveBackupAccountName = prefs.safeGet(Keys.DRIVE_BACKUP_NAME),
            driveBackupFrequency = parseEnum(prefs.safeGet(Keys.DRIVE_BACKUP_FREQ), DriveBackupFrequency.DAILY),
            driveBackupOverCellular = prefs.safeGet(Keys.DRIVE_BACKUP_CELLULAR) ?: false,
            lastDriveBackupAt = prefs.safeGet(Keys.LAST_DRIVE_BACKUP_AT) ?: 0L,
            customPartyServerUrl = prefs.safeGet(Keys.CUSTOM_PARTY_SERVER) ?: "",

            playbackSpeed = (prefs.safeGet(Keys.PLAYBACK_SPEED) ?: 1.0f).coerceIn(0.5f, 2.0f),
            playbackPitch = (prefs.safeGet(Keys.PLAYBACK_PITCH) ?: 1.0f).coerceIn(0.5f, 1.6f),
            reverbPreset = parseEnum(prefs.safeGet(Keys.REVERB_PRESET), ReverbPreset.NONE),
            skipSilence = prefs.safeGet(Keys.SKIP_SILENCE) ?: false,
            autoRadioQueue = prefs.safeGet(Keys.AUTO_RADIO_QUEUE) ?: true,
            equalizerEnabled = prefs.safeGet(Keys.EQ_ENABLED) ?: false,
            equalizerPreset = prefs.safeGet(Keys.EQ_PRESET) ?: "Velvet Warm",
            equalizerBandLevelsMb = parsedLevels,
            bassBoostStrength = (prefs.safeGet(Keys.BASS_BOOST) ?: 0).coerceIn(0, 1000),
            virtualizerStrength = (prefs.safeGet(Keys.VIRTUALIZER) ?: 0).coerceIn(0, 1000),
            preampGainDb = (prefs.safeGet(Keys.PREAMP_GAIN_DB) ?: 0f).coerceIn(-12f, 12f),
            channelBalance = (prefs.safeGet(Keys.CHANNEL_BALANCE) ?: 0f).coerceIn(-1f, 1f),
            vocalCutEnabled = prefs.safeGet(Keys.VOCAL_CUT_ENABLED) ?: false,
            useParametric10BandEq = prefs.safeGet(Keys.USE_PARAMETRIC_10_BAND) ?: true,
            autoDeviceProfilesEnabled = prefs.safeGet(Keys.AUTO_DEVICE_PROFILES) ?: true,
            savedDeviceProfiles = parsedDeviceProfiles,
            listenBrainzToken = prefs.safeGet(Keys.LISTENBRAINZ_TOKEN),
            listenBrainzUsername = prefs.safeGet(Keys.LISTENBRAINZ_USER),
            lastFmApiKey = prefs.safeGet(Keys.LASTFM_API_KEY),
            lastFmApiSecret = prefs.safeGet(Keys.LASTFM_API_SECRET),
            lastFmSessionKey = prefs.safeGet(Keys.LASTFM_SESSION_KEY),
            lastFmUsername = prefs.safeGet(Keys.LASTFM_USERNAME),
            lyricOffsetsMs = parsedLyricOffsets,
            autoCacheOfflineLyrics = prefs.safeGet(Keys.AUTO_CACHE_OFFLINE_LYRICS) ?: true,
            widgetDynamicTint = prefs.safeGet(Keys.WIDGET_DYNAMIC_TINT) ?: true,
            ytGoogleAccount = prefs.safeGet(Keys.YT_GOOGLE_ACCOUNT),
            ytAccountName = prefs.safeGet(Keys.YT_ACCOUNT_NAME),
            ytAccountHandle = prefs.safeGet(Keys.YT_ACCOUNT_HANDLE),
            ytAccountAvatarUrl = prefs.safeGet(Keys.YT_ACCOUNT_AVATAR),
            lastYtSyncAt = prefs.safeGet(Keys.YT_LAST_SYNC_AT) ?: 0L,
            hasDismissedConnectPrompt = prefs.safeGet(Keys.DISMISSED_CONNECT_PROMPT) ?: false,
            spotifySpDcCookie = prefs.safeGet(Keys.SPOTIFY_SP_DC),
            spotifyAccountName = prefs.safeGet(Keys.SPOTIFY_ACCOUNT_NAME),
            spotifyAccountAvatarUrl = prefs.safeGet(Keys.SPOTIFY_ACCOUNT_AVATAR),
            spotifyAccessToken = prefs.safeGet(Keys.SPOTIFY_ACCESS_TOKEN),
            spotifyTokenExpiryMs = prefs.safeGet(Keys.SPOTIFY_TOKEN_EXPIRY_MS) ?: 0L
        )
    }

    private fun <T> Preferences.safeGet(key: Preferences.Key<T>): T? =
        runCatching { this[key] }.getOrNull()

    private val settingsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    private suspend fun setBool(key: Preferences.Key<Boolean>, value: Boolean) {
        context.velvetDataStore.edit { it[key] = value }
    }

    private suspend fun setInt(key: Preferences.Key<Int>, value: Int) {
        context.velvetDataStore.edit { it[key] = value }
    }

    private suspend fun setStr(key: Preferences.Key<String>, value: String) {
        context.velvetDataStore.edit { it[key] = value }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) = setInt(Keys.CROSSFADE_SECONDS, seconds.coerceIn(0, 12))
    suspend fun setAutomixEnabled(enabled: Boolean) = setBool(Keys.AUTOMIX_ENABLED, enabled)
    suspend fun setAutomixPerformanceMode(mode: AutomixPerformanceMode) = setStr(Keys.AUTOMIX_PERFORMANCE_MODE, mode.name)
    suspend fun setArtTransitionEnabled(enabled: Boolean) = setBool(Keys.ART_TRANSITION, enabled)
    suspend fun setMiniPlayerArtTransitionEnabled(enabled: Boolean) = setBool(Keys.MINI_ART_TRANSITION, enabled)
    suspend fun setGaplessEnabled(enabled: Boolean) = setBool(Keys.GAPLESS_ENABLED, enabled)
    suspend fun setAudioQuality(quality: AudioQualityPreference) = setStr(Keys.AUDIO_QUALITY, quality.name)
    suspend fun setWifiAudioQuality(quality: AudioQualityPreference) = setStr(Keys.WIFI_QUALITY, quality.name)
    suspend fun setMobileAudioQuality(quality: AudioQualityPreference) = setStr(Keys.MOBILE_QUALITY, quality.name)
    suspend fun setDownloadQuality(quality: AudioQualityPreference) = setStr(Keys.DOWNLOAD_QUALITY, quality.name)
    suspend fun setDirectSourceStream(enabled: Boolean) = setBool(Keys.DIRECT_SOURCE_STREAM, enabled)
    suspend fun setSourceOrderMode(mode: SourceOrderMode) = setStr(Keys.SOURCE_ORDER_MODE, mode.name)
    suspend fun setJiosaavnSourceEnabled(enabled: Boolean) = setBool(Keys.JIOSAAVN_ENABLED, enabled)
    suspend fun setTrackLengthToleranceSeconds(sec: Int) = setInt(Keys.TRACK_LENGTH_TOLERANCE, sec.coerceIn(2, 30))
    suspend fun setAddons(addons: List<AddonSourceConfig>) =
        setStr(Keys.ADDONS_JSON, settingsJson.encodeToString(addons))
    suspend fun setWebDavConfig(enabled: Boolean, url: String, username: String, password: String) {
        context.velvetDataStore.edit {
            it[Keys.WEBDAV_ENABLED] = enabled
            it[Keys.WEBDAV_URL] = url.trim()
            it[Keys.WEBDAV_USERNAME] = username.trim()
            it[Keys.WEBDAV_PASSWORD] = password
        }
    }
    suspend fun setSmbConfig(
        enabled: Boolean,
        host: String,
        share: String,
        basePath: String,
        username: String,
        password: String
    ) {
        context.velvetDataStore.edit {
            it[Keys.SMB_ENABLED] = enabled
            it[Keys.SMB_HOST] = host.trim()
            it[Keys.SMB_SHARE] = share.trim()
            it[Keys.SMB_BASE_PATH] = basePath.trim()
            it[Keys.SMB_USERNAME] = username.trim()
            it[Keys.SMB_PASSWORD] = password
        }
    }
    suspend fun setSmartAudioAlignment(enabled: Boolean) = setBool(Keys.SMART_AUDIO_ALIGNMENT, enabled)
    suspend fun setOutputPrecision32Bit(enabled: Boolean) = setBool(Keys.OUTPUT_PRECISION_32BIT, enabled)
    suspend fun setPreferUsbDac(enabled: Boolean) = setBool(Keys.PREFER_USB_DAC, enabled)
    suspend fun setBitPerfectMode(mode: BitPerfectMode) = setStr(Keys.BIT_PERFECT_MODE, mode.name)
    suspend fun setLoudnessNormalization(enabled: Boolean) = setBool(Keys.LOUDNESS_NORMALIZATION, enabled)
    suspend fun setDisableNormalizationOnSpeaker(enabled: Boolean) = setBool(Keys.DISABLE_NORM_SPEAKER, enabled)
    suspend fun setFadeOutBeforePausing(enabled: Boolean) = setBool(Keys.FADE_OUT_BEFORE_PAUSE, enabled)
    suspend fun setSpatialAtmosEnabled(enabled: Boolean) = setBool(Keys.SPATIAL_ATMOS, enabled)

    suspend fun setWifiOnlyDownloads(enabled: Boolean) = setBool(Keys.WIFI_ONLY_DOWNLOADS, enabled)
    suspend fun setExportCompatibleDownloads(enabled: Boolean) = setBool(Keys.EXPORT_COMPATIBLE_DL, enabled)
    suspend fun setKeepPlaylistsUpdated(enabled: Boolean) = setBool(Keys.KEEP_PLAYLISTS_UPDATED, enabled)
    suspend fun setDownloadLikedSongs(enabled: Boolean) = setBool(Keys.DOWNLOAD_LIKED_SONGS, enabled)
    suspend fun setShowCachedSongsFolder(enabled: Boolean) = setBool(Keys.SHOW_CACHED_FOLDER, enabled)
    suspend fun setSongCacheLimitMb(mb: Int) = setInt(Keys.SONG_CACHE_LIMIT_MB, mb)

    suspend fun setHideExplicitContent(enabled: Boolean) = setBool(Keys.HIDE_EXPLICIT, enabled)
    suspend fun setPreferMusicVideoMode(enabled: Boolean) = setBool(Keys.PREFER_VIDEO_MODE, enabled)
    suspend fun setPreferMusicOnlyVersion(enabled: Boolean) = setBool(Keys.PREFER_MUSIC_ONLY, enabled)
    suspend fun setHideRecents(enabled: Boolean) = setBool(Keys.HIDE_RECENTS, enabled)
    suspend fun setHideVideosFromHome(enabled: Boolean) = setBool(Keys.HIDE_VIDEOS_HOME, enabled)
    suspend fun setHideTopPicksForYou(enabled: Boolean) = setBool(Keys.HIDE_TOP_PICKS, enabled)
    suspend fun setHideFindYourMood(enabled: Boolean) = setBool(Keys.HIDE_FIND_MOOD, enabled)
    suspend fun setSquareVideoThumbnails(enabled: Boolean) = setBool(Keys.SQUARE_VIDEO_THUMBS, enabled)
    suspend fun setContentRegion(regionCode: String) = setStr(Keys.CONTENT_REGION, regionCode)
    suspend fun setContentLanguage(languageCode: String) = setStr(Keys.CONTENT_LANG, languageCode)

    suspend fun setAppThemeMode(mode: AppThemeMode) = setStr(Keys.APP_THEME_MODE, mode.name)
    suspend fun setAppFontStyle(font: String) = setStr(Keys.APP_FONT_STYLE, font)
    suspend fun setReduceAnimation(enabled: Boolean) = setBool(Keys.REDUCE_ANIMATION, enabled)
    suspend fun setReduceDynamicBlur(enabled: Boolean) = setBool(Keys.REDUCE_DYNAMIC_BLUR, enabled)
    suspend fun setDisableBlendEffects(enabled: Boolean) = setBool(Keys.DISABLE_BLEND_EFFECTS, enabled)
    suspend fun setLiquidGlassEnabled(enabled: Boolean) = setBool(Keys.LIQUID_GLASS, enabled)
    suspend fun setLowPowerBackdrop(enabled: Boolean) = setBool(Keys.LOW_POWER_BACKDROP, enabled)
    suspend fun setProgressiveBlurEnabled(enabled: Boolean) = setBool(Keys.PROGRESSIVE_BLUR, enabled)
    suspend fun setFullScreenCoverArt(enabled: Boolean) = setBool(Keys.FULLSCREEN_COVER_ART, enabled)
    suspend fun setFullScreenCollectionCover(enabled: Boolean) = setBool(Keys.FULLSCREEN_COLLECTION_COVER, enabled)
    suspend fun setShowTotalDuration(enabled: Boolean) = setBool(Keys.SHOW_TOTAL_DURATION, enabled)
    suspend fun setPlayerThemeStyle(style: PlayerThemeStyle) = setStr(Keys.PLAYER_THEME_STYLE, style.name)
    suspend fun setAnimatedCoverArt(enabled: Boolean) = setBool(Keys.ANIMATED_COVER_ART, enabled)
    suspend fun setCanvasOverCellular(enabled: Boolean) = setBool(Keys.CANVAS_OVER_CELLULAR, enabled)
    suspend fun setPrioritizeSpotifyCanvas(enabled: Boolean) = setBool(Keys.PRIORITIZE_SPOTIFY_CANVAS, enabled)
    suspend fun setDisableSpotifyCanvas(enabled: Boolean) = setBool(Keys.DISABLE_SPOTIFY_CANVAS, enabled)
    suspend fun setHideLyricsPreview(enabled: Boolean) = setBool(Keys.HIDE_LYRICS_PREVIEW, enabled)
    suspend fun setBlurUnfocusedLyrics(enabled: Boolean) = setBool(Keys.BLUR_UNFOCUSED_LYRICS, enabled)
    suspend fun setRomanizedOnlyLyrics(enabled: Boolean) = setBool(Keys.ROMANIZED_ONLY_LYRICS, enabled)
    suspend fun setTranslationLanguageCode(code: String) = setStr(Keys.TRANSLATION_LANG_CODE, code.trim())
    suspend fun setDynamicArtworkTheme(enabled: Boolean) = setBool(Keys.DYNAMIC_ARTWORK_THEME, enabled)
    suspend fun setSeasonalEffectsEnabled(enabled: Boolean) = setBool(Keys.SEASONAL_EFFECTS_ENABLED, enabled)

    suspend fun setHighPerformanceMode(enabled: Boolean) = setBool(Keys.HIGH_PERFORMANCE_MODE, enabled)
    suspend fun setRefreshRateHz(hz: Int) = setInt(Keys.REFRESH_RATE_HZ, hz)
    suspend fun setPrefetchNextTrack(enabled: Boolean) = setBool(Keys.PREFETCH_NEXT, enabled)

    suspend fun setMinLocalDurationSeconds(seconds: Int) = setInt(Keys.MIN_LOCAL_DURATION, seconds)
    suspend fun setAppLanguage(language: String) = setStr(Keys.APP_LANGUAGE, language)

    suspend fun setPlayNextOnSwipe(enabled: Boolean) = setBool(Keys.PLAY_NEXT_ON_SWIPE, enabled)
    suspend fun setDontRepeatInSession(enabled: Boolean) = setBool(Keys.DONT_REPEAT_IN_SESSION, enabled)
    suspend fun setStopMusicOnCloseFromRecents(enabled: Boolean) = setBool(Keys.STOP_MUSIC_ON_RECENTS_CLOSE, enabled)
    suspend fun setHideVolumeBar(enabled: Boolean) = setBool(Keys.HIDE_VOLUME_BAR, enabled)
    suspend fun setShowListenTogetherButton(enabled: Boolean) = setBool(Keys.SHOW_LISTEN_TOGETHER_BTN, enabled)
    suspend fun setHideStatusBarInPlayer(enabled: Boolean) = setBool(Keys.HIDE_STATUS_BAR_PLAYER, enabled)
    suspend fun setShowQueueHistory(enabled: Boolean) = setBool(Keys.SHOW_QUEUE_HISTORY, enabled)
    suspend fun setHideSongStatus(enabled: Boolean) = setBool(Keys.HIDE_SONG_STATUS, enabled)
    suspend fun setBestPartButton(enabled: Boolean) = setBool(Keys.BEST_PART_BUTTON, enabled)
    suspend fun setShowStatsForNerds(enabled: Boolean) = setBool(Keys.SHOW_STATS_FOR_NERDS, enabled)
    suspend fun setAppLoggingEnabled(enabled: Boolean) = setBool(Keys.APP_LOGGING_ENABLED, enabled)
    suspend fun setAppIconVariant(variant: AppIconVariant) = setStr(Keys.APP_ICON_VARIANT, variant.name)

    suspend fun setWorkOutGenresEnabled(enabled: Boolean) = setBool(Keys.WORK_OUT_GENRES, enabled)
    suspend fun setDriveBackupAccount(email: String?, displayName: String?) {
        context.velvetDataStore.edit {
            if (email.isNullOrBlank()) {
                it.remove(Keys.DRIVE_BACKUP_ACCOUNT)
                it.remove(Keys.DRIVE_BACKUP_NAME)
            } else {
                it[Keys.DRIVE_BACKUP_ACCOUNT] = email
                if (!displayName.isNullOrBlank()) it[Keys.DRIVE_BACKUP_NAME] = displayName else it.remove(Keys.DRIVE_BACKUP_NAME)
            }
        }
    }
    suspend fun setDriveBackupFrequency(freq: DriveBackupFrequency) = setStr(Keys.DRIVE_BACKUP_FREQ, freq.name)
    suspend fun setDriveBackupOverCellular(enabled: Boolean) = setBool(Keys.DRIVE_BACKUP_CELLULAR, enabled)
    suspend fun updateLastDriveBackupTimestamp(timestampMs: Long) {
        context.velvetDataStore.edit { it[Keys.LAST_DRIVE_BACKUP_AT] = timestampMs }
    }
    suspend fun setCustomPartyServerUrl(url: String) = setStr(Keys.CUSTOM_PARTY_SERVER, url.trim())

    suspend fun setPlaybackSpeed(speed: Float) =
        context.velvetDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }

    suspend fun setPlaybackPitch(pitch: Float) =
        context.velvetDataStore.edit { it[Keys.PLAYBACK_PITCH] = pitch.coerceIn(0.5f, 1.6f) }

    suspend fun setReverbPreset(preset: ReverbPreset) = setStr(Keys.REVERB_PRESET, preset.name)
    suspend fun setSkipSilence(enabled: Boolean) = setBool(Keys.SKIP_SILENCE, enabled)
    suspend fun setAutoRadioQueue(enabled: Boolean) = setBool(Keys.AUTO_RADIO_QUEUE, enabled)
    suspend fun setEqualizerEnabled(enabled: Boolean) = setBool(Keys.EQ_ENABLED, enabled)

    suspend fun setEqualizerPreset(presetName: String, bandLevelsMb: List<Int>) {
        context.velvetDataStore.edit {
            it[Keys.EQ_PRESET] = presetName
            it[Keys.EQ_BANDS_CSV] = bandLevelsMb.joinToString(",")
        }
    }

    suspend fun setBassBoostStrength(strength: Int) = setInt(Keys.BASS_BOOST, strength.coerceIn(0, 1000))
    suspend fun setVirtualizerStrength(strength: Int) = setInt(Keys.VIRTUALIZER, strength.coerceIn(0, 1000))
    suspend fun setPreampGainDb(gainDb: Float) =
        context.velvetDataStore.edit { it[Keys.PREAMP_GAIN_DB] = gainDb.coerceIn(-12f, 12f) }
    suspend fun setChannelBalance(balance: Float) =
        context.velvetDataStore.edit { it[Keys.CHANNEL_BALANCE] = balance.coerceIn(-1f, 1f) }
    suspend fun setVocalCutEnabled(enabled: Boolean) = setBool(Keys.VOCAL_CUT_ENABLED, enabled)
    suspend fun setUseParametric10BandEq(enabled: Boolean) = setBool(Keys.USE_PARAMETRIC_10_BAND, enabled)
    suspend fun setAutoDeviceProfilesEnabled(enabled: Boolean) = setBool(Keys.AUTO_DEVICE_PROFILES, enabled)

    suspend fun upsertDeviceProfile(profile: AudioDeviceProfile) {
        context.velvetDataStore.edit { prefs ->
            val current = prefs.safeGet(Keys.DEVICE_PROFILES_JSON)
                ?.let { raw -> runCatching { settingsJson.decodeFromString<List<AudioDeviceProfile>>(raw) }.getOrNull() }
                .orEmpty()
                .filterNot { it.deviceKey == profile.deviceKey }
            prefs[Keys.DEVICE_PROFILES_JSON] = settingsJson.encodeToString(current + profile)
        }
    }

    suspend fun deleteDeviceProfile(deviceKey: String) {
        context.velvetDataStore.edit { prefs ->
            val updated = prefs.safeGet(Keys.DEVICE_PROFILES_JSON)
                ?.let { raw -> runCatching { settingsJson.decodeFromString<List<AudioDeviceProfile>>(raw) }.getOrNull() }
                .orEmpty()
                .filterNot { it.deviceKey == deviceKey }
            prefs[Keys.DEVICE_PROFILES_JSON] = settingsJson.encodeToString(updated)
        }
    }

    suspend fun saveListenBrainzCredentials(token: String?, username: String?) {
        context.velvetDataStore.edit { prefs ->
            if (token.isNullOrBlank()) {
                prefs.remove(Keys.LISTENBRAINZ_TOKEN)
                prefs.remove(Keys.LISTENBRAINZ_USER)
            } else {
                prefs[Keys.LISTENBRAINZ_TOKEN] = token.trim()
                if (!username.isNullOrBlank()) prefs[Keys.LISTENBRAINZ_USER] = username.trim() else prefs.remove(Keys.LISTENBRAINZ_USER)
            }
        }
    }

    suspend fun saveLastFmCredentials(apiKey: String, apiSecret: String, sessionKey: String, username: String) {
        context.velvetDataStore.edit { prefs ->
            if (sessionKey.isBlank()) {
                prefs.remove(Keys.LASTFM_API_KEY)
                prefs.remove(Keys.LASTFM_API_SECRET)
                prefs.remove(Keys.LASTFM_SESSION_KEY)
                prefs.remove(Keys.LASTFM_USERNAME)
            } else {
                prefs[Keys.LASTFM_API_KEY] = apiKey.trim()
                prefs[Keys.LASTFM_API_SECRET] = apiSecret.trim()
                prefs[Keys.LASTFM_SESSION_KEY] = sessionKey.trim()
                prefs[Keys.LASTFM_USERNAME] = username.trim()
            }
        }
    }

    suspend fun setLyricOffsetMs(trackId: String, offsetMs: Long) {
        context.velvetDataStore.edit { prefs ->
            val current = prefs.safeGet(Keys.LYRIC_OFFSETS_JSON)
                ?.let { raw -> runCatching { settingsJson.decodeFromString<Map<String, Long>>(raw) }.getOrNull() }
                ?.toMutableMap()
                ?: mutableMapOf()
            if (offsetMs == 0L) {
                current.remove(trackId)
            } else {
                // Cap map size cleanly to most recent 200 customized tracks
                if (current.size >= 200 && trackId !in current) {
                    current.keys.firstOrNull()?.let(current::remove)
                }
                current[trackId] = offsetMs.coerceIn(-5000L, 5000L)
            }
            prefs[Keys.LYRIC_OFFSETS_JSON] = settingsJson.encodeToString(current)
        }
    }

    suspend fun setAutoCacheOfflineLyrics(enabled: Boolean) = setBool(Keys.AUTO_CACHE_OFFLINE_LYRICS, enabled)
    suspend fun setWidgetDynamicTint(enabled: Boolean) = setBool(Keys.WIDGET_DYNAMIC_TINT, enabled)
    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) = setBool(Keys.AUTO_CHECK_UPDATES, enabled)

    suspend fun setSkippedUpdateTag(tag: String?) {
        context.velvetDataStore.edit { prefs ->
            if (tag.isNullOrBlank()) prefs.remove(Keys.SKIPPED_UPDATE_TAG)
            else prefs[Keys.SKIPPED_UPDATE_TAG] = tag.trim()
        }
    }

    suspend fun saveYouTubeAccount(
        account: String,
        name: String,
        handle: String?,
        avatarUrl: String?
    ) {
        context.velvetDataStore.edit {
            it[Keys.YT_GOOGLE_ACCOUNT] = account
            it[Keys.YT_ACCOUNT_NAME] = name
            if (handle != null) it[Keys.YT_ACCOUNT_HANDLE] = handle else it.remove(Keys.YT_ACCOUNT_HANDLE)
            if (avatarUrl != null) it[Keys.YT_ACCOUNT_AVATAR] = avatarUrl else it.remove(Keys.YT_ACCOUNT_AVATAR)
            it[Keys.DISMISSED_CONNECT_PROMPT] = true
        }
    }

    suspend fun updateYouTubeSyncTimestamp() =
        context.velvetDataStore.edit { it[Keys.YT_LAST_SYNC_AT] = System.currentTimeMillis() }

    suspend fun clearYouTubeAccount() {
        context.velvetDataStore.edit {
            it.remove(Keys.YT_GOOGLE_ACCOUNT)
            it.remove(Keys.YT_ACCOUNT_NAME)
            it.remove(Keys.YT_ACCOUNT_HANDLE)
            it.remove(Keys.YT_ACCOUNT_AVATAR)
            it.remove(Keys.YT_LAST_SYNC_AT)
        }
    }

    suspend fun dismissConnectPrompt() = setBool(Keys.DISMISSED_CONNECT_PROMPT, true)

    suspend fun saveSpotifyAccount(
        spDcCookie: String,
        displayName: String?,
        avatarUrl: String?,
        accessToken: String?,
        tokenExpiryMs: Long
    ) {
        context.velvetDataStore.edit {
            it[Keys.SPOTIFY_SP_DC] = spDcCookie
            if (!displayName.isNullOrBlank()) it[Keys.SPOTIFY_ACCOUNT_NAME] = displayName else it.remove(Keys.SPOTIFY_ACCOUNT_NAME)
            if (!avatarUrl.isNullOrBlank()) it[Keys.SPOTIFY_ACCOUNT_AVATAR] = avatarUrl else it.remove(Keys.SPOTIFY_ACCOUNT_AVATAR)
            if (!accessToken.isNullOrBlank()) it[Keys.SPOTIFY_ACCESS_TOKEN] = accessToken else it.remove(Keys.SPOTIFY_ACCESS_TOKEN)
            it[Keys.SPOTIFY_TOKEN_EXPIRY_MS] = tokenExpiryMs
        }
    }

    suspend fun updateSpotifyToken(accessToken: String, tokenExpiryMs: Long) {
        context.velvetDataStore.edit {
            it[Keys.SPOTIFY_ACCESS_TOKEN] = accessToken
            it[Keys.SPOTIFY_TOKEN_EXPIRY_MS] = tokenExpiryMs
        }
    }

    suspend fun clearSpotifyAccount() {
        context.velvetDataStore.edit {
            it.remove(Keys.SPOTIFY_SP_DC)
            it.remove(Keys.SPOTIFY_ACCOUNT_NAME)
            it.remove(Keys.SPOTIFY_ACCOUNT_AVATAR)
            it.remove(Keys.SPOTIFY_ACCESS_TOKEN)
            it.remove(Keys.SPOTIFY_TOKEN_EXPIRY_MS)
        }
    }
}
