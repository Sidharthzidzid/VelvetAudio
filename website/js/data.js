window.VelvetData = (function () {
  const DEFAULT_ARTWORK =
    "data:image/svg+xml," +
    encodeURIComponent(
      `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 300">
        <defs>
          <radialGradient id="g1" cx="30%" cy="25%" r="75%">
            <stop offset="0%" stop-color="#E8A87C" stop-opacity="0.85"/>
            <stop offset="55%" stop-color="#D9468F" stop-opacity="0.45"/>
            <stop offset="100%" stop-color="#111018"/>
          </radialGradient>
        </defs>
        <rect width="300" height="300" fill="url(#g1)"/>
        <circle cx="150" cy="150" r="80" fill="none" stroke="#F4D3BE" stroke-opacity="0.4" stroke-width="5"/>
        <path d="M98,104h18l34,74l34,-74h18l-43,92h-18z" fill="#ffffff" fill-opacity="0.95"/>
        <circle cx="150" cy="184" r="11" fill="#E8A87C"/>
      </svg>`
    );

  const EQ_BAND_FREQS = [60, 230, 910, 3600, 14000];
  const EQ_BAND_LABELS = ["60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"];

  // Millibels from PlayerModels.kt converted to Web Audio dB (-15 .. +15)
  const EQ_PRESETS = {
    Flat: [0, 0, 0, 0, 0],
    "Velvet Warm": [2.8, 1.4, 0.4, 1.1, 1.9],
    "Sub Bass": [5.8, 3.8, 0.8, 0, 0.6],
    "Vocal Silk": [-1.2, 0.6, 3.4, 2.6, 1.2],
    "Club Energy": [4.2, 2.4, -0.6, 2.4, 3.8],
    Acoustic: [1.8, 1.2, 1.8, 2.2, 1.6],
    "Late Night": [-1.8, 0.8, 1.6, 1.2, -1.0]
  };

  const MOOD_PRESETS = [
    { id: "ORIGINAL", label: "Original", speed: 1.0, reverb: "NONE" },
    { id: "SLOWED_REVERB", label: "Slowed + Reverb", speed: 0.85, reverb: "LARGE_HALL" },
    { id: "NIGHTCORE", label: "Nightcore", speed: 1.22, reverb: "NONE" },
    { id: "VINYL_WARM", label: "Tape Warmth", speed: 0.96, reverb: "SMALL_ROOM" },
    { id: "SPATIAL_PLATE", label: "Velvet Plate", speed: 1.0, reverb: "PLATE" }
  ];

  const REVERB_PRESETS = [
    { id: "NONE", label: "Dry Studio", seconds: 0.0, decay: 1.0, wet: 0.0 },
    { id: "SMALL_ROOM", label: "Intimate Room", seconds: 0.85, decay: 2.2, wet: 0.16 },
    { id: "MEDIUM_ROOM", label: "Warm Lounge", seconds: 1.4, decay: 2.4, wet: 0.22 },
    { id: "LARGE_HALL", label: "Concert Hall", seconds: 2.8, decay: 2.8, wet: 0.34 },
    { id: "PLATE", label: "Lush Plate", seconds: 2.1, decay: 3.1, wet: 0.28 }
  ];

  const AMBIENT_LAYERS = [
    { id: "RAIN", label: "Midnight Rain", defaultLevel: 0.5 },
    { id: "VINYL_CRACKLE", label: "Vinyl Crackle", defaultLevel: 0.35 },
    { id: "BROWN_NOISE", label: "Deep Drift", defaultLevel: 0.0 },
    { id: "NIGHT_CAFE", label: "Velvet Lounge", defaultLevel: 0.0 }
  ];

  function formatTime(sec) {
    if (!Number.isFinite(sec) || sec < 0) return "0:00";
    const whole = Math.floor(sec);
    const m = Math.floor(whole / 60);
    const s = whole % 60;
    return m + ":" + (s < 10 ? "0" + s : s);
  }

  function cleanReleaseTitle(raw) {
    return String(raw || "")
      .split(" | ")[0]
      .replace(/\((?:from|feat|ft|official|lyrical|lyric|lyrics|video|audio|remaster|version)[^)]*\)/gi, " ")
      .replace(/\[[^\]]*\]/g, " ")
      .replace(/\s+/g, " ")
      .trim() || String(raw || "").trim();
  }

  /**
   * Generates a soothing multi-harmonic offline WAV track so even if the user previews
   * the static website completely offline, local Studio DSP, Equalizer, Reverb & Vinyl work live.
   */
  function createStudioChordWavBlobUrl(baseFreqHz, durationSec) {
    const sampleRate = 22050;
    const numSamples = Math.floor(sampleRate * durationSec);
    const buffer = new ArrayBuffer(44 + numSamples * 2);
    const view = new DataView(buffer);

    function writeStr(offset, str) {
      for (let i = 0; i < str.length; i++) view.setUint8(offset + i, str.charCodeAt(i));
    }

    writeStr(0, "RIFF");
    view.setUint32(4, 36 + numSamples * 2, true);
    writeStr(8, "WAVE");
    writeStr(12, "fmt ");
    view.setUint32(16, 16, true);
    view.setUint16(20, 1, true);
    view.setUint16(22, 1, true);
    view.setUint32(24, sampleRate, true);
    view.setUint32(28, sampleRate * 2, true);
    view.setUint16(32, 2, true);
    view.setUint16(34, 16, true);
    writeStr(36, "data");
    view.setUint32(40, numSamples * 2, true);

    const ratios = [1.0, 1.25, 1.5, 1.875];
    for (let i = 0; i < numSamples; i++) {
      const t = i / sampleRate;
      const env = Math.min(1, t / 0.6) * Math.min(1, (durationSec - t) / 0.8);
      const pulse = 0.72 + 0.28 * Math.sin(2 * Math.PI * 0.45 * t);
      let sample = 0;
      for (let r = 0; r < ratios.length; r++) {
        sample += Math.sin(2 * Math.PI * baseFreqHz * ratios[r] * t) / (r + 1.4);
      }
      const val = Math.max(-0.9, Math.min(0.9, sample * 0.24 * env * pulse));
      view.setInt16(44 + i * 2, Math.round(val * 32767), true);
    }

    return URL.createObjectURL(new Blob([buffer], { type: "audio/wav" }));
  }

  let offlineTracksCache = null;
  function getOfflineStudioTracks() {
    if (offlineTracksCache) return offlineTracksCache;
    offlineTracksCache = [
      {
        id: "studio_velvet_horizon",
        title: "Velvet Horizon (Studio Reference)",
        artist: "VelvetAudio DSP Lab",
        album: "Liquid Glass Sessions",
        durationSec: 28,
        artworkUrl: DEFAULT_ARTWORK,
        streamUrl: createStudioChordWavBlobUrl(196, 28),
        source: "local",
        sourceLabel: "Studio WAV · DSP Ready",
        qualityLabel: "PCM · 16-bit WAV",
        isLocal: true,
        supportsFullDsp: true
      },
      {
        id: "studio_amber_lounge",
        title: "Amber Nocturne (Analog Synth)",
        artist: "VelvetAudio DSP Lab",
        album: "Liquid Glass Sessions",
        durationSec: 28,
        artworkUrl: DEFAULT_ARTWORK,
        streamUrl: createStudioChordWavBlobUrl(220, 28),
        source: "local",
        sourceLabel: "Studio WAV · DSP Ready",
        qualityLabel: "PCM · 16-bit WAV",
        isLocal: true,
        supportsFullDsp: true
      }
    ];
    return offlineTracksCache;
  }

  return {
    DEFAULT_ARTWORK,
    EQ_BAND_FREQS,
    EQ_BAND_LABELS,
    EQ_PRESETS,
    MOOD_PRESETS,
    REVERB_PRESETS,
    AMBIENT_LAYERS,
    formatTime,
    cleanReleaseTitle,
    getOfflineStudioTracks
  };
})();
