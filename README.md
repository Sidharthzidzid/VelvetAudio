# VelvetAudio — Kinetic Glass Android Music Player

An original Android music streaming & lossless local audio studio built with **Kotlin**, **Jetpack Compose**, **Haze 2.2 Liquid Glass (`haze-glass`)**, **Media3 ExoPlayer**, **Room**, and **NewPipeExtractor**.

## Signature Features
 <img src="screen.png" alt="BitChord banner" width="100%" />

- **Liquid glass dock.** The dock samples the artwork-colored backdrop, so scrolling the feed can reuse the same glass background.
- **YouTube library and discovery.** Connect through Google's Android account picker and consent screen to import playlists you own and liked videos. Home combines public discovery with recent plays and a shelf of your likes. Search, Explore and Auto-Radio remain available to guests.
- **Spotify Playlist Importer:** Paste or share any public Spotify playlist URL (`open.spotify.com/playlist/...`) to parse tracks and automatically build a playable VelvetAudio playlist.
- **Spinning Vinyl Turntable & Live Spectrum Visualizer:** 4-mode Now Playing stage (`Cover`, `Vinyl`, `Video`, `Lyrics`) featuring a rotating vinyl platter with animated tonearm, a 28-bar reactive FFT/envelope spectrum visualizer, and swipe/double-tap gestures.
- **Velvet Sound Studio & Spatial Reverb:** Independent Speed (`0.5x–2.0x`), Pitch (`0.5x–1.6x`), hardware `PresetReverb` (`Small Room`, `Lounge`, `Concert Hall`, `Lush Plate`), and instant presets (`Slowed + Reverb`, `Nightcore`, `Tape Warmth`, `Velvet Plate`).
- **Offline Ambient Soundscape Mixer:** Procedural PCM synthesizer layering Midnight Rain, Vinyl Crackle, Deep Drift brown noise, and Velvet Lounge underneath active music.
- **Dual-Deck Kinetic DJ Mixing & Drive Mode:** Pre-resolved gapless playback, equal-power crossfade (`0–12s`), tempo-blended beat transitions, manual **"Mix Now"** trigger, and high-contrast one-handed Drive Mode.
- **Live Synced Lyrics & Shareable Quote Cards:** LRCLIB line/word-synced tap-to-seek lyrics with Room caching and PNG Lyric Quote Card export.
- **Listening Insights Dashboard:** Room-tracked total listening time, daily streaks, top artists, and heavy rotation tracks.

## Build Toolchain

- **Gradle `9.3.1`** / **AGP `9.1.0`** / **Kotlin `2.3.10`** / **KSP `2.3.6`** / **`compileSdk = 37`** (`minSdk = 26`, `targetSdk = 35`)
- Run `./gradlew.bat testDebugUnitTest assembleDebug` to execute unit tests and build `app/build/outputs/apk/debug/app-debug.apk`.

## Configure YouTube sign-in

1. In the app owner's Google Cloud project, enable **YouTube Data API v3**. [API Library](https://console.cloud.google.com/apis/library/youtube.googleapis.com)
2. Configure Google Auth Platform branding and audience. Add the scope `https://www.googleapis.com/auth/youtube.readonly` under Data Access. For an external project in Testing, add the Google accounts that will test the app under Audience.
3. Create an **Android** OAuth client for each distributed package and signing certificate. The debug package is `com.velvetaudio.player.debug`. The release package is `com.velvetaudio.player`. Get the local SHA-1 with `.\gradlew.bat :app:signingReport`. For Play distribution, use the Play app-signing certificate. [Android authorization setup](https://developer.android.com/identity/authorization)
4. On a device with Google Play services, open **Accounts & Library Sync → Connect YouTube Music Account**, select an account with a YouTube channel, and grant read-only access. Accounts connected through the old embedded login will need to reconnect once. Previously imported tracks and playlists stay in the local library.
