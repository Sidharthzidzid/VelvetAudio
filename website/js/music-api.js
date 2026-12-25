window.VelvetMusicApi = (function () {
  const { DEFAULT_ARTWORK } = window.VelvetData;

  let audiusHostPromise = null;

  async function discoverAudiusHost() {
    if (audiusHostPromise) return audiusHostPromise;
    audiusHostPromise = (async () => {
      try {
        const res = await fetch("https://api.audius.co", { cache: "no-store" });
        if (res.ok) {
          const json = await res.json();
          const list = Array.isArray(json.data) ? json.data : [];
          if (list.length > 0) {
            return list[Math.floor(Math.random() * Math.min(4, list.length))];
          }
        }
      } catch (_) {}
      return "https://discoveryprovider.audius.co";
    })();
    return audiusHostPromise;
  }

  function mapAudiusTrack(raw, host) {
    if (!raw || !raw.id || !raw.title) return null;
    const art =
      (raw.artwork && (raw.artwork["1000x1000"] || raw.artwork["480x480"] || raw.artwork["150x150"])) ||
      DEFAULT_ARTWORK;
    return {
      id: "aud_" + raw.id,
      title: raw.title,
      artist: (raw.user && (raw.user.name || raw.user.handle)) || "Independent Artist",
      album: raw.genre || "Audius Discovery",
      durationSec: Number(raw.duration) || 0,
      artworkUrl: art,
      streamUrl: `${host}/v1/tracks/${encodeURIComponent(raw.id)}/stream?app_name=VelvetAudio`,
      source: "audius",
      sourceLabel: "Full Stream",
      qualityLabel: "MP3 · 320 kbps",
      isLocal: false,
      supportsFullDsp: false
    };
  }

  async function fetchAudiusTrending() {
    try {
      const host = await discoverAudiusHost();
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 7000);
      const res = await fetch(`${host}/v1/tracks/trending?limit=15&app_name=VelvetAudio`, {
        signal: ctrl.signal
      });
      clearTimeout(timer);
      if (!res.ok) return [];
      const json = await res.json();
      return (json.data || []).map((t) => mapAudiusTrack(t, host)).filter(Boolean);
    } catch (_) {
      return [];
    }
  }

  async function searchAudius(query) {
    try {
      const host = await discoverAudiusHost();
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 7000);
      const url = `${host}/v1/tracks/search?query=${encodeURIComponent(query)}&limit=12&app_name=VelvetAudio`;
      const res = await fetch(url, { signal: ctrl.signal });
      clearTimeout(timer);
      if (!res.ok) return [];
      const json = await res.json();
      return (json.data || []).map((t) => mapAudiusTrack(t, host)).filter(Boolean);
    } catch (_) {
      return [];
    }
  }

  function jsonpItunesSearch(query) {
    return new Promise((resolve) => {
      const cbName = "velvetItunesCb_" + Math.random().toString(36).slice(2);
      const script = document.createElement("script");
      const timer = setTimeout(() => {
        cleanup();
        resolve([]);
      }, 6500);

      function cleanup() {
        clearTimeout(timer);
        delete window[cbName];
        if (script.parentNode) script.parentNode.removeChild(script);
      }

      window[cbName] = (data) => {
        cleanup();
        resolve((data && data.results) || []);
      };

      script.src =
        `https://itunes.apple.com/search?term=${encodeURIComponent(query)}&entity=song&limit=14&callback=${cbName}`;
      script.onerror = () => {
        cleanup();
        resolve([]);
      };
      document.head.appendChild(script);
    });
  }

  async function searchItunes(query) {
    let results = [];
    try {
      const res = await fetch(
        `https://itunes.apple.com/search?term=${encodeURIComponent(query)}&entity=song&limit=14`
      );
      if (res.ok) {
        const json = await res.json();
        results = json.results || [];
      } else {
        results = await jsonpItunesSearch(query);
      }
    } catch (_) {
      results = await jsonpItunesSearch(query);
    }

    return results
      .filter((r) => r.previewUrl && r.trackName)
      .map((r) => {
        const art = (r.artworkUrl100 || "")
          .replace("100x100bb", "600x600bb")
          .replace("100x100", "600x600");
        return {
          id: "itu_" + r.trackId,
          title: r.trackName,
          artist: r.artistName || "Artist",
          album: r.collectionName || "",
          durationSec: 30,
          artworkUrl: art || DEFAULT_ARTWORK,
          streamUrl: r.previewUrl,
          source: "itunes",
          sourceLabel: "Catalog Preview",
          qualityLabel: "AAC · 256k Preview",
          isLocal: false,
          supportsFullDsp: false
        };
      });
  }

  async function searchAllSources(query) {
    const clean = String(query || "").trim();
    if (!clean) return [];
    const [audius, itunes] = await Promise.all([searchAudius(clean), searchItunes(clean)]);
    const out = [];
    const maxLen = Math.max(audius.length, itunes.length);
    for (let i = 0; i < maxLen; i++) {
      if (audius[i]) out.push(audius[i]);
      if (itunes[i]) out.push(itunes[i]);
    }
    return out;
  }

  // ==================== Synced Lyrics (LRCLIB) + Script Romanizer ====================
  function parseLrc(lrcText) {
    if (!lrcText) return [];
    const lines = [];
    const rowRe = /\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\](.*)/;
    for (const raw of lrcText.split(/\r?\n/)) {
      const m = rowRe.exec(raw);
      if (!m) continue;
      const min = parseInt(m[1], 10);
      const sec = parseInt(m[2], 10);
      const msRaw = (m[3] || "0").padEnd(3, "0").slice(0, 3);
      const timeSec = min * 60 + sec + parseInt(msRaw, 10) / 1000;
      const text = m[4].replace(/<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>/g, "").trim();
      if (text) {
        lines.push({ timeSec, text, romanized: null });
      }
    }
    lines.sort((a, b) => a.timeSec - b.timeSec);
    return lines;
  }

  function hasNonLatinScript(text) {
    return /[\u0900-\u0D7F\u0600-\u06FF\u3040-\u30FF\uAC00-\uD7AF\u0400-\u04FF]/.test(text || "");
  }

  // Compact client-side phonetic script mapper (Indic / Japanese Hiragana-Katakana / Arabic basics)
  const CHAR_PHONETIC_MAP = {
    // Malayalam vowels & consonants
    "അ": "a", "ആ": "aa", "ഇ": "i", "ഈ": "ee", "ഉ": "u", "ഊ": "oo", "എ": "e", "ഏ": "eh", "ഐ": "ai", "ഒ": "o", "ഓ": "oh", "ഔ": "au",
    "ക": "ka", "ഖ": "kha", "ഗ": "ga", "ഘ": "gha", "ങ": "nga", "ച": "cha", "ഛ": "chha", "ജ": "ja", "ഞ": "nya",
    "ട": "ta", "ഠ": "tha", "ഡ": "da", "ണ": "na", "ത": "tha", "ഥ": "thha", "ദ": "da", "ധ": "dha", "ന": "na",
    "പ": "pa", "ഫ": "pha", "ബ": "ba", "ഭ": "bha", "മ": "ma", "യ": "ya", "ര": "ra", "ല": "la", "വ": "va",
    "ശ": "sha", "ഷ": "sha", "സ": "sa", "ഹ": "ha", "ള": "la", "ഴ": "zha", "റ": "ra", "ൺ": "n", "ൻ": "n", "ർ": "r", "ൽ": "l", "ൾ": "l",
    "ാ": "a", "ി": "i", "ീ": "ee", "ു": "u", "ൂ": "oo", "െ": "e", "േ": "eh", "ൈ": "ai", "ൊ": "o", "ോ": "oh", "ൗ": "au", "ം": "m", "്": "",
    // Devanagari core
    "अ": "a", "आ": "aa", "इ": "i", "ई": "ee", "उ": "u", "ऊ": "oo", "ए": "e", "ऐ": "ai", "ओ": "o", "औ": "au",
    "क": "ka", "ख": "kha", "ग": "ga", "घ": "gha", "च": "cha", "ज": "ja", "ट": "ta", "ड": "da", "ण": "na",
    "त": "ta", "थ": "tha", "द": "da", "ध": "dha", "न": "na", "प": "pa", "फ": "pha", "ब": "ba", "भ": "bha", "म": "ma",
    "य": "ya", "र": "ra", "ल": "la", "व": "va", "श": "sha", "ष": "sha", "स": "sa", "ह": "ha",
    "ा": "a", "ि": "i", "ी": "ee", "ु": "u", "ू": "oo", "े": "e", "ै": "ai", "ो": "o", "ौ": "au", "ं": "n", "्": "",
    // Arabic / Urdu essentials
    "ا": "a", "أ": "a", "إ": "i", "آ": "aa", "ب": "b", "ت": "t", "ث": "th", "ج": "j", "ح": "h", "خ": "kh",
    "د": "d", "ذ": "dh", "ر": "r", "ز": "z", "س": "s", "ش": "sh", "ص": "s", "ض": "d", "ط": "t", "ظ": "z",
    "ع": "a", "غ": "gh", "ف": "f", "ق": "q", "ك": "k", "ل": "l", "م": "m", "ن": "n", "ه": "h", "و": "w", "ي": "y", "ى": "a"
  };

  function romanizeLine(text) {
    if (!hasNonLatinScript(text)) return null;
    let out = "";
    for (const ch of text) {
      out += CHAR_PHONETIC_MAP[ch] !== undefined ? CHAR_PHONETIC_MAP[ch] : ch;
    }
    return out.replace(/a([aeiou])/g, "$1").replace(/\s+/g, " ").trim();
  }

  async function fetchLyrics(track) {
    if (!track || !track.title) return null;
    const cleanTitle = cleanReleaseTitle(track.title);
    const primaryArtist = String(track.artist || "").split(/[,&•]|feat\./i)[0].trim();
    try {
      const url = `https://lrclib.net/api/search?track_name=${encodeURIComponent(cleanTitle)}&artist_name=${encodeURIComponent(primaryArtist)}`;
      const res = await fetch(url);
      if (!res.ok) return null;
      const list = await res.json();
      if (!Array.isArray(list) || list.length === 0) return null;
      const best =
        list.find((r) => r.syncedLyrics) ||
        list.find((r) => r.plainLyrics) ||
        null;
      if (!best) return null;

      if (best.syncedLyrics) {
        const lines = parseLrc(best.syncedLyrics).map((l) => ({
          ...l,
          romanized: romanizeLine(l.text)
        }));
        return { synced: true, lines, plainText: best.plainLyrics || "" };
      }
      const plainLines = String(best.plainLyrics || "")
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter(Boolean)
        .map((text) => ({ timeSec: null, text, romanized: romanizeLine(text) }));
      return { synced: false, lines: plainLines, plainText: best.plainLyrics || "" };
    } catch (_) {
      return null;
    }
  }

  // ==================== Motion Cover Lookup ====================
  async function resolveMotionCover(track) {
    if (!track) return null;
    if (track.motionCoverUrl && (track.motionCoverUrl.startsWith("https://") || track.motionCoverUrl.startsWith("blob:"))) {
      return track.motionCoverUrl;
    }
    return null;
  }

  return {
    fetchAudiusTrending,
    searchAllSources,
    searchItunes,
    fetchLyrics,
    resolveMotionCover
  };
})();
