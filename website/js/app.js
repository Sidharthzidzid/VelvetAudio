(function () {
  const {
    DEFAULT_ARTWORK,
    EQ_BAND_LABELS,
    EQ_PRESETS,
    MOOD_PRESETS,
    REVERB_PRESETS,
    AMBIENT_LAYERS,
    formatTime,
    getOfflineStudioTracks
  } = window.VelvetData;

  const { Engine, extractArtworkPalette } = window.VelvetAudioEngine;
  const MusicApi = window.VelvetMusicApi;

  const STORAGE_LIKED = "velvetaudio_web_liked_v1";
  const STORAGE_RECENTS = "velvetaudio_web_recents_v1";

  const state = {
    mode: "showcase",
    playerTab: "listen",
    sourceFilter: "all",
    npStageMode: "artwork",
    romanizeEnabled: false,
    shuffle: false,
    repeatMode: "off", // off | all | one
    queue: [],
    queueIndex: -1,
    featuredTracks: [],
    catalogTracks: [],
    searchTracks: [],
    localTracks: [],
    likedTracks: loadJson(STORAGE_LIKED, []),
    recentTracks: loadJson(STORAGE_RECENTS, []),
    activeLyrics: null,
    activeLyricIndex: -1,
    isPlaying: false,
    currentSec: 0,
    durationSec: 0,
    selectedMoodId: "ORIGINAL",
    selectedEqPreset: "Velvet Warm"
  };

  function loadJson(key, fallback) {
    try {
      const raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (_) {
      return fallback;
    }
  }

  function saveJson(key, val) {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch (_) {}
  }

  // ==================== DOM Elements ====================
  const el = {
    body: document.body,
    showcaseView: document.getElementById("showcaseView"),
    webPlayerView: document.getElementById("webPlayerView"),
    showcaseNavLinks: document.getElementById("showcaseNavLinks"),
    navSwitchShowcaseBtn: document.getElementById("navSwitchShowcaseBtn"),
    launchPlayerTopBtn: document.getElementById("launchPlayerTopBtn"),
    heroLaunchPlayerBtn: document.getElementById("heroLaunchPlayerBtn"),
    studioLaunchPlayerBtn: document.getElementById("studioLaunchPlayerBtn"),
    footerOpenPlayerBtn: document.getElementById("footerOpenPlayerBtn"),
    navApkBtn: document.getElementById("navApkBtn"),
    orbPrimary: document.getElementById("orbPrimary"),
    orbSecondary: document.getElementById("orbSecondary"),
    orbTertiary: document.getElementById("orbTertiary"),

    // Hero phone interactive demo
    demoVinylDisc: document.getElementById("demoVinylDisc"),
    demoPlayToggle: document.getElementById("demoPlayToggle"),
    demoLikeBtn: document.getElementById("demoLikeBtn"),

    // Player view
    playerSearchInput: document.getElementById("playerSearchInput"),
    playerSearchClearBtn: document.getElementById("playerSearchClearBtn"),
    localAudioInput: document.getElementById("localAudioInput"),
    dropZoneBanner: document.getElementById("dropZoneBanner"),
    refreshTrendingBtn: document.getElementById("refreshTrendingBtn"),
    featuredTracksShelf: document.getElementById("featuredTracksShelf"),
    quickPicksGrid: document.getElementById("quickPicksGrid"),
    audiusStatusBadge: document.getElementById("audiusStatusBadge"),
    searchResultsTitle: document.getElementById("searchResultsTitle"),
    searchStatusMeta: document.getElementById("searchStatusMeta"),
    searchResultsList: document.getElementById("searchResultsList"),
    libraryTracksList: document.getElementById("libraryTracksList"),
    libLikedCount: document.getElementById("libLikedCount"),
    libLocalCount: document.getElementById("libLocalCount"),
    libRecentCount: document.getElementById("libRecentCount"),
    clearHistoryBtn: document.getElementById("clearHistoryBtn"),

    // Now Playing Stage
    nowPlayingPanel: document.getElementById("nowPlayingPanel"),
    npBackdropImg: document.getElementById("npBackdropImg"),
    npMotionVideo: document.getElementById("npMotionVideo"),
    npMotionBadge: document.getElementById("npMotionBadge"),
    npCoverArt: document.getElementById("npCoverArt"),
    npVinylPlatter: document.getElementById("npVinylPlatter"),
    npVinylCenterArt: document.getElementById("npVinylCenterArt"),
    npVinylArm: document.getElementById("npVinylArm"),
    lyricsScrollContainer: document.getElementById("lyricsScrollContainer"),
    lyricsSourceBadge: document.getElementById("lyricsSourceBadge"),
    romanizeLyricsBtn: document.getElementById("romanizeLyricsBtn"),
    reloadLyricsBtn: document.getElementById("reloadLyricsBtn"),
    npInlineLyric: document.getElementById("npInlineLyric"),
    npQualityPill: document.getElementById("npQualityPill"),
    npSignalPathPill: document.getElementById("npSignalPathPill"),
    bestPartBtn: document.getElementById("bestPartBtn"),
    npTitle: document.getElementById("npTitle"),
    npArtistBtn: document.getElementById("npArtistBtn"),
    npLikeBtn: document.getElementById("npLikeBtn"),
    seekSlider: document.getElementById("seekSlider"),
    npCurrentTime: document.getElementById("npCurrentTime"),
    npStatusText: document.getElementById("npStatusText"),
    npTotalTime: document.getElementById("npTotalTime"),
    shuffleBtn: document.getElementById("shuffleBtn"),
    prevBtn: document.getElementById("prevBtn"),
    playPauseBtn: document.getElementById("playPauseBtn"),
    nextBtn: document.getElementById("nextBtn"),
    repeatBtn: document.getElementById("repeatBtn"),
    volumeSlider: document.getElementById("volumeSlider"),
    expandNpBtn: document.getElementById("expandNpBtn"),
    collapseNpBtn: document.getElementById("collapseNpBtn"),
    quickLyricsToggleBtn: document.getElementById("quickLyricsToggleBtn"),
    quickCrossfadeBtn: document.getElementById("quickCrossfadeBtn"),
    quickStudioBtn: document.getElementById("quickStudioBtn"),
    quickQueueBtn: document.getElementById("quickQueueBtn"),

    // MiniPlayer
    miniPlayerDock: document.getElementById("miniPlayerDock"),
    miniProgressLine: document.getElementById("miniProgressLine"),
    miniTrackExpandArea: document.getElementById("miniTrackExpandArea"),
    miniArtwork: document.getElementById("miniArtwork"),
    miniTitle: document.getElementById("miniTitle"),
    miniArtist: document.getElementById("miniArtist"),
    miniPlayPauseBtn: document.getElementById("miniPlayPauseBtn"),
    miniNextBtn: document.getElementById("miniNextBtn"),

    // Modals & Counts
    queueCountBadge: document.getElementById("queueCountBadge"),
    queueListContainer: document.getElementById("queueListContainer"),
    studioModal: document.getElementById("studioModal"),
    queueModal: document.getElementById("queueModal"),
    importModal: document.getElementById("importModal"),
    openStudioModalBtn: document.getElementById("openStudioModalBtn"),
    openQueueDrawerBtn: document.getElementById("openQueueDrawerBtn"),
    openSpotifyImportModalBtn: document.getElementById("openSpotifyImportModalBtn"),
    dspRoutingStatus: document.getElementById("dspRoutingStatus"),
    moodPresetsRow: document.getElementById("moodPresetsRow"),
    eqPresetsRow: document.getElementById("eqPresetsRow"),
    eqBandsGrid: document.getElementById("eqBandsGrid"),
    reverbPresetsRow: document.getElementById("reverbPresetsRow"),
    ambientLayersGrid: document.getElementById("ambientLayersGrid"),
    eqToggleSwitch: document.getElementById("eqToggleSwitch"),
    ambientToggleSwitch: document.getElementById("ambientToggleSwitch"),
    speedSlider: document.getElementById("speedSlider"),
    speedValText: document.getElementById("speedValText"),
    studioSpeedLabel: document.getElementById("studioSpeedLabel"),
    crossfadeSlider: document.getElementById("crossfadeSlider"),
    crossfadeValText: document.getElementById("crossfadeValText"),
    playlistImportTextarea: document.getElementById("playlistImportTextarea"),
    importStatusMessage: document.getElementById("importStatusMessage"),
    runPlaylistImportBtn: document.getElementById("runPlaylistImportBtn"),
    toastBanner: document.getElementById("toastBanner")
  };

  let toastTimer = null;
  function showToast(msg) {
    el.toastBanner.textContent = msg;
    el.toastBanner.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      el.toastBanner.hidden = true;
    }, 3200);
  }

  // ==================== Audio Engine Initialization ====================
  let crossfadeTriggeredForTrackId = null;

  const audioEngine = new Engine({
    onProgress: (cur, dur) => {
      state.currentSec = cur;
      state.durationSec = dur || state.queue[state.queueIndex]?.durationSec || 0;
      el.npCurrentTime.textContent = formatTime(cur);
      el.npTotalTime.textContent = formatTime(state.durationSec);
      if (state.durationSec > 0) {
        const pct = Math.min(100, Math.max(0, (cur / state.durationSec) * 100));
        el.seekSlider.value = String(Math.round(pct * 10));
        el.miniProgressLine.style.width = pct.toFixed(2) + "%";
      }
      syncActiveLyricLine(cur);
    },
    onPlayStateChange: (playing) => {
      state.isPlaying = playing;
      updateTransportUi();
    },
    onBuffering: (buffering) => {
      el.npStatusText.textContent = buffering ? "Buffering..." : state.isPlaying ? "Playing" : "Paused";
    },
    onCrossfadeWindow: () => {
      const curTrack = state.queue[state.queueIndex];
      if (!curTrack || crossfadeTriggeredForTrackId === curTrack.id) return;
      if (state.repeatMode === "one") return;
      const nextIdx = computeNextIndex();
      if (nextIdx !== -1 && nextIdx !== state.queueIndex) {
        crossfadeTriggeredForTrackId = curTrack.id;
        playQueueIndex(nextIdx, { crossfade: true });
      }
    },
    onEnded: () => {
      if (state.repeatMode === "one") {
        audioEngine.seekToSeconds(0);
        audioEngine.togglePlayPause();
        return;
      }
      playNext({ crossfade: false });
    },
    onDspModeChange: (fullDsp) => {
      const label = fullDsp ? "Web Audio 5-Band DSP · Active" : "Direct Browser Media · Crossfade + Ambient Ready";
      el.npSignalPathPill.textContent = fullDsp ? "5-Band DSP · WebAudio" : "Browser Audio · Direct";
      el.dspRoutingStatus.textContent = label;
    },
    onError: (track) => {
      showToast(`Stream error on "${track?.title || "track"}". Skipping to next...`);
      el.npStatusText.textContent = "Stream unavailable";
      const nextIdx = computeNextIndex();
      if (nextIdx !== -1 && nextIdx !== state.queueIndex) {
        setTimeout(() => playQueueIndex(nextIdx), 600);
      }
    }
  });

  // ==================== Navigation & View Switching ====================
  function setAppMode(mode) {
    state.mode = mode === "player" ? "player" : "showcase";
    const isPlayer = state.mode === "player";
    el.showcaseView.hidden = isPlayer;
    el.webPlayerView.hidden = !isPlayer;
    el.showcaseNavLinks.hidden = isPlayer;
    el.navApkBtn.hidden = isPlayer;
    el.navSwitchShowcaseBtn.hidden = !isPlayer;
    el.launchPlayerTopBtn.hidden = isPlayer;
    el.body.classList.toggle("mode-player", isPlayer);
    el.body.classList.toggle("mode-showcase", !isPlayer);
    if (isPlayer) {
      window.scrollTo({ top: 0, behavior: "smooth" });
      if (window.location.hash !== "#player") {
        history.replaceState(null, "", "#player");
      }
    } else if (window.location.hash === "#player") {
      history.replaceState(null, "", "#overview");
    }
  }

  function setPlayerTab(tab) {
    state.playerTab = tab;
    document.querySelectorAll(".player-tab").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.playerTab === tab);
    });
    document.getElementById("tabListen").classList.toggle("active", tab === "listen");
    document.getElementById("tabSearch").classList.toggle("active", tab === "search");
    document.getElementById("tabLibrary").classList.toggle("active", tab === "library");
    if (tab === "library") renderLibrary();
  }

  function setNowPlayingStageMode(mode) {
    state.npStageMode = mode;
    document.querySelectorAll(".np-mode-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.npMode === mode);
    });
    document.getElementById("npPaneArtwork").classList.toggle("active", mode === "artwork");
    document.getElementById("npPaneVinyl").classList.toggle("active", mode === "vinyl");
    document.getElementById("npPaneLyrics").classList.toggle("active", mode === "lyrics");
  }

  // ==================== Playback & Queue Logic ====================
  function computeNextIndex() {
    if (!state.queue.length) return -1;
    if (state.shuffle && state.queue.length > 1) {
      let rand = state.queueIndex;
      while (rand === state.queueIndex) {
        rand = Math.floor(Math.random() * state.queue.length);
      }
      return rand;
    }
    const next = state.queueIndex + 1;
    if (next < state.queue.length) return next;
    return state.repeatMode === "all" ? 0 : -1;
  }

  async function playTrackList(tracks, startIndex = 0) {
    if (!tracks || !tracks.length) return;
    state.queue = tracks.slice();
    renderQueueModal();
    await playQueueIndex(Math.max(0, Math.min(startIndex, tracks.length - 1)));
  }

  async function enqueueNext(track) {
    if (!track) return;
    if (!state.queue.length) {
      await playTrackList([track], 0);
      return;
    }
    const existing = state.queue.findIndex((t) => t.id === track.id);
    if (existing !== -1 && existing !== state.queueIndex) {
      state.queue.splice(existing, 1);
      if (existing < state.queueIndex) state.queueIndex--;
    }
    state.queue.splice(state.queueIndex + 1, 0, track);
    renderQueueModal();
    showToast(`Added "${track.title}" up next`);
  }

  async function playQueueIndex(index, { crossfade = false } = {}) {
    if (index < 0 || index >= state.queue.length) return;
    state.queueIndex = index;
    crossfadeTriggeredForTrackId = null;
    const track = state.queue[index];

    updateNowPlayingMeta(track);
    recordRecentTrack(track);
    renderAllListsActiveState();
    renderQueueModal();

    audioEngine.playTrack(track, { crossfade });
    loadLyricsForTrack(track);
    loadMotionCoverForTrack(track);
  }

  function playNext(opts) {
    const next = computeNextIndex();
    if (next !== -1) {
      playQueueIndex(next, opts);
    } else {
      showToast("Reached end of queue");
    }
  }

  function playPrev() {
    if (state.currentSec > 4) {
      audioEngine.seekToSeconds(0);
      return;
    }
    if (!state.queue.length) return;
    const prev = state.queueIndex > 0 ? state.queueIndex - 1 : state.queue.length - 1;
    playQueueIndex(prev);
  }

  function updateTransportUi() {
    el.playPauseBtn.textContent = state.isPlaying ? "❚❚" : "▶";
    el.miniPlayPauseBtn.textContent = state.isPlaying ? "❚❚" : "▶";
    el.npStatusText.textContent = state.isPlaying ? "Playing" : state.queueIndex >= 0 ? "Paused" : "Idle";
    el.npVinylPlatter.classList.toggle("spinning", state.isPlaying);
    el.npVinylArm.classList.toggle("engaged", state.isPlaying);
    if (state.isPlaying && el.npMotionVideo.src && !el.npMotionVideo.hidden) {
      el.npMotionVideo.play().catch(() => {});
    } else if (!state.isPlaying && !el.npMotionVideo.hidden) {
      el.npMotionVideo.pause();
    }
  }

  function updateNowPlayingMeta(track) {
    const art = track.artworkUrl || DEFAULT_ARTWORK;
    el.npTitle.textContent = track.title;
    el.npArtistBtn.textContent = track.artist;
    el.npCoverArt.src = art;
    el.npBackdropImg.src = art;
    el.npVinylCenterArt.src = art;
    el.npQualityPill.textContent = track.qualityLabel || track.sourceLabel;
    el.npCurrentTime.textContent = "0:00";
    el.npTotalTime.textContent = formatTime(track.durationSec);
    el.seekSlider.value = "0";
    el.miniProgressLine.style.width = "0%";

    el.miniPlayerDock.hidden = false;
    el.miniArtwork.src = art;
    el.miniTitle.textContent = track.title;
    el.miniArtist.textContent = track.artist;

    const isLiked = state.likedTracks.some((t) => t.id === track.id);
    el.npLikeBtn.textContent = isLiked ? "♥" : "♡";
    el.npLikeBtn.classList.toggle("active", isLiked);

    extractArtworkPalette(art, (c1, c2, c3) => {
      document.documentElement.style.setProperty("--orb-1", c1);
      document.documentElement.style.setProperty("--orb-2", c2);
      document.documentElement.style.setProperty("--orb-3", c3);
    });
  }

  async function loadMotionCoverForTrack(track) {
    el.npMotionVideo.hidden = true;
    el.npMotionVideo.removeAttribute("src");
    el.npMotionBadge.hidden = true;

    const videoUrl = await MusicApi.resolveMotionCover(track);
    if (!videoUrl || state.queue[state.queueIndex]?.id !== track.id) return;

    el.npMotionVideo.src = videoUrl;
    el.npMotionVideo.oncanplay = () => {
      if (state.queue[state.queueIndex]?.id === track.id) {
        el.npMotionVideo.hidden = false;
        el.npMotionBadge.hidden = false;
        if (state.isPlaying) el.npMotionVideo.play().catch(() => {});
      }
    };
    el.npMotionVideo.onerror = () => {
      el.npMotionVideo.hidden = true;
      el.npMotionBadge.hidden = true;
    };
  }

  async function loadLyricsForTrack(track) {
    state.activeLyrics = null;
    state.activeLyricIndex = -1;
    el.npInlineLyric.textContent = "";
    el.lyricsSourceBadge.textContent = "Fetching LRCLIB...";
    el.lyricsScrollContainer.innerHTML = `<p class="lyrics-empty">Loading synchronized lyrics for ${escapeHtml(track.title)}...</p>`;

    const res = await MusicApi.fetchLyrics(track);
    if (state.queue[state.queueIndex]?.id !== track.id) return;

    if (!res || !res.lines.length) {
      el.lyricsSourceBadge.textContent = "LRCLIB · Unavailable";
      el.lyricsScrollContainer.innerHTML = `<p class="lyrics-empty">No synchronized lyrics found on LRCLIB for this track.</p>`;
      return;
    }

    state.activeLyrics = res;
    el.lyricsSourceBadge.textContent = res.synced ? "LRCLIB · Synced" : "LRCLIB · Plain";
    renderLyricsLines();
  }

  function renderLyricsLines() {
    const doc = state.activeLyrics;
    if (!doc || !doc.lines.length) return;
    el.lyricsScrollContainer.innerHTML = doc.lines
      .map((line, idx) => {
        const romanHtml =
          state.romanizeEnabled && line.romanized
            ? `<span class="lyric-roman-sub">${escapeHtml(line.romanized)}</span>`
            : "";
        return `<button class="lyric-line-btn ${idx === state.activeLyricIndex ? "active" : ""}" data-lyric-idx="${idx}" type="button">
          <span>${escapeHtml(line.text)}</span>
          ${romanHtml}
        </button>`;
      })
      .join("");
  }

  function syncActiveLyricLine(sec) {
    const doc = state.activeLyrics;
    if (!doc || !doc.synced || !doc.lines.length) return;
    let foundIdx = -1;
    for (let i = 0; i < doc.lines.length; i++) {
      if (doc.lines[i].timeSec !== null && doc.lines[i].timeSec <= sec + 0.15) {
        foundIdx = i;
      } else {
        break;
      }
    }
    if (foundIdx === state.activeLyricIndex) return;
    state.activeLyricIndex = foundIdx;
    const activeLine = foundIdx >= 0 ? doc.lines[foundIdx] : null;
    el.npInlineLyric.textContent = activeLine
      ? state.romanizeEnabled && activeLine.romanized
        ? activeLine.romanized
        : activeLine.text
      : "";

    el.lyricsScrollContainer.querySelectorAll(".lyric-line-btn").forEach((node, idx) => {
      node.classList.toggle("active", idx === foundIdx);
    });
    const activeNode = el.lyricsScrollContainer.querySelector(`.lyric-line-btn[data-lyric-idx="${foundIdx}"]`);
    if (activeNode) {
      activeNode.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }

  // ==================== Track Persistence & Rendering ====================
  function toggleLikeCurrent() {
    const track = state.queue[state.queueIndex];
    if (!track) return;
    const idx = state.likedTracks.findIndex((t) => t.id === track.id);
    if (idx >= 0) {
      state.likedTracks.splice(idx, 1);
      el.npLikeBtn.textContent = "♡";
      el.npLikeBtn.classList.remove("active");
      showToast("Removed from Liked Songs");
    } else {
      state.likedTracks.unshift(track);
      el.npLikeBtn.textContent = "♥";
      el.npLikeBtn.classList.add("active");
      showToast("Saved to Liked Songs");
    }
    saveJson(STORAGE_LIKED, state.likedTracks.slice(0, 120));
    if (state.playerTab === "library") renderLibrary();
  }

  function recordRecentTrack(track) {
    state.recentTracks = [track, ...state.recentTracks.filter((t) => t.id !== track.id)].slice(0, 30);
    saveJson(STORAGE_RECENTS, state.recentTracks);
  }

  function applySourceFilter(tracks) {
    if (state.sourceFilter === "all") return tracks;
    return tracks.filter((t) => t.source === state.sourceFilter);
  }

  function buildTrackRowHtml(track, idx, listKey) {
    const current = state.queue[state.queueIndex];
    const isActive = current && current.id === track.id;
    return `
      <div class="track-row ${isActive ? "active" : ""}" data-track-idx="${idx}" data-list-key="${listKey}">
        <img src="${escapeAttr(track.artworkUrl || DEFAULT_ARTWORK)}" alt="" loading="lazy" />
        <div class="track-row-info" data-action="play">
          <strong>${escapeHtml(track.title)}</strong>
          <span>${escapeHtml(track.artist)}${track.durationSec ? " · " + formatTime(track.durationSec) : ""}</span>
        </div>
        <div class="track-row-actions">
          <span class="source-badge">${escapeHtml(track.sourceLabel)}</span>
          <button class="glass-icon-btn" data-action="enqueue" title="Play Next" type="button">+</button>
        </div>
      </div>
    `;
  }

  function renderFeaturedAndQuickPicks() {
    const combined = [
      ...state.localTracks,
      ...state.featuredTracks,
      ...state.catalogTracks
    ];
    const filtered = applySourceFilter(combined);

    const heroItems = (filtered.length ? filtered : combined).slice(0, 3);
    el.featuredTracksShelf.innerHTML = heroItems
      .map(
        (t, idx) => `
        <article class="hero-track-card" data-hero-idx="${idx}">
          <img src="${escapeAttr(t.artworkUrl || DEFAULT_ARTWORK)}" alt="${escapeAttr(t.title)}" />
          <span class="glass-mini-pill">${escapeHtml(t.sourceLabel)}</span>
          <h3>${escapeHtml(t.title)}</h3>
          <p>${escapeHtml(t.artist)}</p>
        </article>
      `
      )
      .join("");

    const rest = (filtered.length ? filtered : getOfflineStudioTracks()).slice(0, 12);
    state._renderedListenList = rest;
    el.quickPicksGrid.innerHTML = rest.map((t, idx) => buildTrackRowHtml(t, idx, "listen")).join("");
  }

  function renderSearchResults() {
    const filtered = applySourceFilter(state.searchTracks);
    state._renderedSearchList = filtered;
    el.searchResultsList.innerHTML = filtered.length
      ? filtered.map((t, idx) => buildTrackRowHtml(t, idx, "search")).join("")
      : `<p class="lyrics-empty">No matching tracks found for the selected filter.</p>`;
  }

  function renderLibrary() {
    el.libLikedCount.textContent = String(state.likedTracks.length);
    el.libLocalCount.textContent = String(state.localTracks.length);
    el.libRecentCount.textContent = String(state.recentTracks.length);

    const merged = [
      ...state.localTracks,
      ...state.likedTracks,
      ...state.recentTracks.filter((r) => !state.likedTracks.some((l) => l.id === r.id))
    ];
    const filtered = applySourceFilter(merged);
    state._renderedLibraryList = filtered;
    el.libraryTracksList.innerHTML = filtered.length
      ? filtered.map((t, idx) => buildTrackRowHtml(t, idx, "library")).join("")
      : `<p class="lyrics-empty">Like songs, stream tracks, or drop FLAC/MP3 files to build your library.</p>`;
  }

  function renderQueueModal() {
    el.queueCountBadge.textContent = String(state.queue.length);
    el.queueListContainer.innerHTML = state.queue.length
      ? state.queue
          .map(
            (t, idx) => `
          <div class="track-row ${idx === state.queueIndex ? "active" : ""}" data-queue-idx="${idx}">
            <img src="${escapeAttr(t.artworkUrl || DEFAULT_ARTWORK)}" alt="" />
            <div class="track-row-info" data-action="jump-queue">
              <strong>${escapeHtml(t.title)}</strong>
              <span>${escapeHtml(t.artist)} · ${escapeHtml(t.sourceLabel)}</span>
            </div>
            <button class="glass-icon-btn" data-action="remove-queue" title="Remove" type="button">✕</button>
          </div>
        `
          )
          .join("")
      : `<p class="lyrics-empty">Your playback queue is empty.</p>`;
  }

  function renderAllListsActiveState() {
    renderFeaturedAndQuickPicks();
    if (state.playerTab === "search") renderSearchResults();
    if (state.playerTab === "library") renderLibrary();
  }

  // ==================== Search & Discovery ====================
  async function loadInitialDiscoveryFeeds() {
    el.audiusStatusBadge.textContent = "Connecting to Audius & catalog feeds...";
    const studioDefaults = getOfflineStudioTracks();
    state.featuredTracks = studioDefaults;
    if (state.queueIndex === -1 && studioDefaults.length) {
      state.queue = [...studioDefaults];
      updateNowPlayingMeta(state.queue[0]);
      renderQueueModal();
    }
    renderFeaturedAndQuickPicks();

    const [audius, itunes] = await Promise.all([
      MusicApi.fetchAudiusTrending(),
      MusicApi.searchItunes("Arijit Singh")
    ]);

    if (audius.length || itunes.length) {
      state.featuredTracks = audius.length ? audius : studioDefaults;
      state.catalogTracks = itunes;
      el.audiusStatusBadge.textContent =
        audius.length
          ? `${audius.length} full streams · ${itunes.length} catalog previews`
          : `${itunes.length} catalog previews · Offline Studio WAV ready`;
      renderFeaturedAndQuickPicks();
      if (state.queueIndex === -1 && state.featuredTracks.length) {
        state.queue = [...state.featuredTracks, ...state.catalogTracks];
        updateNowPlayingMeta(state.queue[0]);
        renderQueueModal();
      }
    } else {
      el.audiusStatusBadge.textContent = "Offline Studio DSP active · Drop local files or reconnect";
    }
  }

  async function performSearch(query) {
    const clean = String(query || "").trim();
    el.playerSearchClearBtn.hidden = !clean;
    if (!clean) return;

    setPlayerTab("search");
    el.searchResultsTitle.textContent = `Results for "${clean}"`;
    el.searchStatusMeta.textContent = "Searching Audius full tracks & global catalog...";
    el.searchResultsList.innerHTML = `<p class="lyrics-empty">Searching...</p>`;

    const localMatches = state.localTracks.filter(
      (t) =>
        t.title.toLowerCase().includes(clean.toLowerCase()) ||
        t.artist.toLowerCase().includes(clean.toLowerCase())
    );
    const online = await MusicApi.searchAllSources(clean);
    state.searchTracks = [...localMatches, ...online];
    el.searchStatusMeta.textContent = `${state.searchTracks.length} track(s) found`;
    renderSearchResults();
  }

  // ==================== Local Audio Upload / Drag & Drop ====================
  function ingestLocalAudioFiles(fileList) {
    const allFiles = Array.from(fileList || []);
    const motionVideos = new Map();
    for (const f of allFiles) {
      if (f.type.startsWith("video/") || /\.(mp4|webm|mov)$/i.test(f.name)) {
        const baseKey = f.name.replace(/\.[^/.]+$/, "").toLowerCase().trim();
        motionVideos.set(baseKey, URL.createObjectURL(f));
      }
    }

    const files = allFiles.filter(
      (f) => f.type.startsWith("audio/") || /\.(mp3|flac|wav|m4a|ogg|aac|opus)$/i.test(f.name)
    );
    if (!files.length) {
      if (motionVideos.size > 0 && state.queueIndex >= 0 && state.queue[state.queueIndex]) {
        const firstVideoUrl = motionVideos.values().next().value;
        state.queue[state.queueIndex].motionCoverUrl = firstVideoUrl;
        loadMotionCoverForTrack(state.queue[state.queueIndex]);
        showToast("Attached motion cover clip to current track");
        return;
      }
      showToast("No supported audio files detected");
      return;
    }

    const added = files.map((file, i) => {
      const base = file.name.replace(/\.[^/.]+$/, "");
      const baseKey = base.toLowerCase().trim();
      const parts = base.split(/\s+-\s+/);
      const artist = parts.length > 1 ? parts[0].trim() : "Local Hi-Res";
      const title = parts.length > 1 ? parts.slice(1).join(" - ").trim() : base;
      const ext = (file.name.split(".").pop() || "AUDIO").toUpperCase();
      return {
        id: "loc_" + Date.now() + "_" + i + "_" + Math.random().toString(36).slice(2, 6),
        title,
        artist,
        album: "Local Device Library",
        durationSec: 0,
        artworkUrl: DEFAULT_ARTWORK,
        motionCoverUrl: motionVideos.get(baseKey) || null,
        streamUrl: URL.createObjectURL(file),
        source: "local",
        sourceLabel: `Local · ${ext}`,
        qualityLabel: `${ext} · Full Web Audio DSP`,
        isLocal: true,
        supportsFullDsp: true
      };
    });

    state.localTracks = [...added, ...state.localTracks];
    renderAllListsActiveState();
    playTrackList(added, 0);
    showToast(`Loaded ${added.length} local file(s) with full 5-band DSP`);
  }

  // ==================== Studio Modal Population ====================
  function buildStudioControls() {
    el.moodPresetsRow.innerHTML = MOOD_PRESETS.map(
      (m) =>
        `<button class="filter-chip ${m.id === state.selectedMoodId ? "active" : ""}" data-mood-id="${m.id}" type="button">${escapeHtml(m.label)}</button>`
    ).join("");

    el.eqPresetsRow.innerHTML = Object.keys(EQ_PRESETS)
      .map(
        (name) =>
          `<button class="filter-chip ${name === state.selectedEqPreset ? "active" : ""}" data-eq-preset="${escapeAttr(name)}" type="button">${escapeHtml(name)}</button>`
      )
      .join("");

    const defaultBands = EQ_PRESETS[state.selectedEqPreset];
    el.eqBandsGrid.innerHTML = EQ_BAND_LABELS.map(
      (label, i) => `
      <div class="eq-band-col">
        <strong id="eqBandVal_${i}">${defaultBands[i].toFixed(1)} dB</strong>
        <input type="range" min="-15" max="15" step="0.5" value="${defaultBands[i]}" data-eq-band="${i}" />
        <span>${label}</span>
      </div>
    `
    ).join("");

    el.reverbPresetsRow.innerHTML = REVERB_PRESETS.map(
      (r) =>
        `<button class="filter-chip ${r.id === audioEngine.reverbId ? "active" : ""}" data-reverb-id="${r.id}" type="button">${escapeHtml(r.label)}</button>`
    ).join("");

    el.ambientLayersGrid.innerHTML = AMBIENT_LAYERS.map(
      (layer) => `
      <div class="ambient-tile">
        <div class="block-label-row">
          <span>${escapeHtml(layer.label)}</span>
          <em id="ambVal_${layer.id}">${Math.round(layer.defaultLevel * 100)}%</em>
        </div>
        <input type="range" min="0" max="1" step="0.05" value="${layer.defaultLevel}" data-ambient-layer="${layer.id}" />
      </div>
    `
    ).join("");
  }

  // ==================== Event Bindings ====================
  function bindEvents() {
    // Route switching
    [el.launchPlayerTopBtn, el.heroLaunchPlayerBtn, el.studioLaunchPlayerBtn, el.footerOpenPlayerBtn].forEach((btn) =>
      btn?.addEventListener("click", () => setAppMode("player"))
    );
    el.navSwitchShowcaseBtn.addEventListener("click", () => setAppMode("showcase"));
    document.querySelectorAll(".brand-lockup").forEach((a) =>
      a.addEventListener("click", (e) => {
        if (state.mode === "player") {
          e.preventDefault();
          setAppMode("showcase");
        }
      })
    );

    // Interactive Hero Phone Mockup
    document.querySelectorAll(".phone-mode-pill").forEach((btn) => {
      btn.addEventListener("click", () => {
        const mode = btn.dataset.demoMode;
        document.querySelectorAll(".phone-mode-pill").forEach((p) => p.classList.toggle("active", p === btn));
        document.getElementById("demoStageArtwork").classList.toggle("active", mode === "artwork");
        document.getElementById("demoStageVinyl").classList.toggle("active", mode === "vinyl");
        document.getElementById("demoStageLyrics").classList.toggle("active", mode === "lyrics");
      });
    });

    el.demoPlayToggle.addEventListener("click", () => {
      const paused = el.demoVinylDisc.classList.toggle("paused");
      el.demoPlayToggle.textContent = paused ? "▶" : "❚❚";
    });

    el.demoLikeBtn.addEventListener("click", () => {
      const active = el.demoLikeBtn.classList.toggle("active");
      el.demoLikeBtn.textContent = active ? "♥" : "♡";
    });

    // Player tabs & source filter
    document.querySelectorAll(".player-tab").forEach((btn) => {
      btn.addEventListener("click", () => setPlayerTab(btn.dataset.playerTab));
    });

    document.querySelectorAll(".filter-chip[data-source-filter]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.sourceFilter = btn.dataset.sourceFilter;
        document
          .querySelectorAll(".filter-chip[data-source-filter]")
          .forEach((b) => b.classList.toggle("active", b === btn));
        renderAllListsActiveState();
      });
    });

    // Search
    let searchDebounce = null;
    el.playerSearchInput.addEventListener("input", () => {
      const q = el.playerSearchInput.value.trim();
      el.playerSearchClearBtn.hidden = !q;
      clearTimeout(searchDebounce);
      if (q.length >= 2) {
        searchDebounce = setTimeout(() => performSearch(q), 380);
      }
    });
    el.playerSearchInput.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        clearTimeout(searchDebounce);
        performSearch(el.playerSearchInput.value);
      }
    });
    el.playerSearchClearBtn.addEventListener("click", () => {
      el.playerSearchInput.value = "";
      el.playerSearchClearBtn.hidden = true;
      setPlayerTab("listen");
    });

    document.querySelectorAll("[data-quick-query]").forEach((btn) => {
      btn.addEventListener("click", () => {
        el.playerSearchInput.value = btn.dataset.quickQuery;
        performSearch(btn.dataset.quickQuery);
      });
    });

    el.refreshTrendingBtn.addEventListener("click", loadInitialDiscoveryFeeds);

    // Local audio drop & input
    el.localAudioInput.addEventListener("change", (e) => {
      ingestLocalAudioFiles(e.target.files);
      e.target.value = "";
    });
    ["dragenter", "dragover"].forEach((evt) => {
      el.dropZoneBanner.addEventListener(evt, (e) => {
        e.preventDefault();
        el.dropZoneBanner.classList.add("dragover");
      });
    });
    ["dragleave", "drop"].forEach((evt) => {
      el.dropZoneBanner.addEventListener(evt, (e) => {
        e.preventDefault();
        el.dropZoneBanner.classList.remove("dragover");
      });
    });
    el.dropZoneBanner.addEventListener("drop", (e) => {
      ingestLocalAudioFiles(e.dataTransfer?.files);
    });

    // Shelf & Track list delegation
    el.featuredTracksShelf.addEventListener("click", (e) => {
      const card = e.target.closest(".hero-track-card");
      if (!card) return;
      const idx = Number(card.dataset.heroIdx);
      const pool = applySourceFilter([
        ...state.localTracks,
        ...state.featuredTracks,
        ...state.catalogTracks
      ]);
      playTrackList(pool.length ? pool : state.featuredTracks, idx);
    });

    [el.quickPicksGrid, el.searchResultsList, el.libraryTracksList].forEach((container) => {
      container.addEventListener("click", (e) => {
        const row = e.target.closest(".track-row");
        if (!row) return;
        const idx = Number(row.dataset.trackIdx);
        const key = row.dataset.listKey;
        const sourceList =
          key === "search"
            ? state._renderedSearchList
            : key === "library"
            ? state._renderedLibraryList
            : state._renderedListenList;
        if (!sourceList || !sourceList[idx]) return;
        if (e.target.closest('[data-action="enqueue"]')) {
          enqueueNext(sourceList[idx]);
        } else {
          playTrackList(sourceList, idx);
        }
      });
    });

    // Now Playing Stage
    document.querySelectorAll(".np-mode-btn").forEach((btn) => {
      btn.addEventListener("click", () => setNowPlayingStageMode(btn.dataset.npMode));
    });

    el.playPauseBtn.addEventListener("click", () => {
      if (state.queueIndex === -1 && state.featuredTracks.length) {
        playTrackList(state.featuredTracks, 0);
      } else {
        audioEngine.togglePlayPause();
      }
    });
    el.miniPlayPauseBtn.addEventListener("click", () => audioEngine.togglePlayPause());
    el.nextBtn.addEventListener("click", () => playNext({ crossfade: false }));
    el.miniNextBtn.addEventListener("click", () => playNext({ crossfade: false }));
    el.prevBtn.addEventListener("click", playPrev);
    el.npLikeBtn.addEventListener("click", toggleLikeCurrent);

    el.shuffleBtn.addEventListener("click", () => {
      state.shuffle = !state.shuffle;
      el.shuffleBtn.classList.toggle("active", state.shuffle);
      showToast(state.shuffle ? "Shuffle enabled" : "Shuffle off");
    });

    el.repeatBtn.addEventListener("click", () => {
      const order = ["off", "all", "one"];
      state.repeatMode = order[(order.indexOf(state.repeatMode) + 1) % order.length];
      el.repeatBtn.classList.toggle("active", state.repeatMode !== "off");
      el.repeatBtn.textContent = state.repeatMode === "one" ? "↻₁" : "↻";
      showToast("Repeat: " + state.repeatMode.toUpperCase());
    });

    el.seekSlider.addEventListener("input", () => {
      const frac = Number(el.seekSlider.value) / 1000;
      audioEngine.seekToFraction(frac);
    });

    el.volumeSlider.addEventListener("input", () => {
      audioEngine.setVolume(Number(el.volumeSlider.value));
    });

    el.bestPartBtn.addEventListener("click", () => {
      if (state.durationSec > 5) {
        audioEngine.seekToSeconds(state.durationSec * 0.32);
        showToast("Jumped to Best Part (32%)");
      }
    });

    el.npArtistBtn.addEventListener("click", () => {
      const track = state.queue[state.queueIndex];
      if (!track) return;
      const primary = track.artist.split(/[,&•]|feat\./i)[0].trim();
      el.playerSearchInput.value = primary;
      performSearch(primary);
    });

    // Lyrics interactions
    el.lyricsScrollContainer.addEventListener("click", (e) => {
      const btn = e.target.closest(".lyric-line-btn");
      if (!btn || !state.activeLyrics) return;
      const line = state.activeLyrics.lines[Number(btn.dataset.lyricIdx)];
      if (line && line.timeSec !== null) {
        audioEngine.seekToSeconds(line.timeSec);
      }
    });

    el.romanizeLyricsBtn.addEventListener("click", () => {
      state.romanizeEnabled = !state.romanizeEnabled;
      el.romanizeLyricsBtn.textContent = state.romanizeEnabled ? "Original + Roman" : "Romanize";
      renderLyricsLines();
      syncActiveLyricLine(state.currentSec);
    });

    el.reloadLyricsBtn.addEventListener("click", () => {
      const track = state.queue[state.queueIndex];
      if (track) loadLyricsForTrack(track);
    });

    el.quickLyricsToggleBtn.addEventListener("click", () => {
      setNowPlayingStageMode(state.npStageMode === "lyrics" ? "artwork" : "lyrics");
    });

    el.quickCrossfadeBtn.addEventListener("click", () => {
      const next = computeNextIndex();
      if (next !== -1) {
        playQueueIndex(next, { crossfade: true });
        showToast("Automix crossfade triggered");
      } else {
        showToast("No next track in queue to mix");
      }
    });

    // Expand / Collapse Now Playing on mobile & desktop
    el.expandNpBtn.addEventListener("click", () => {
      const expanded = el.nowPlayingPanel.classList.toggle("expanded");
      el.collapseNpBtn.hidden = !expanded;
      el.miniPlayerDock.classList.toggle("is-occluded", expanded || el.nowPlayingPanel.classList.contains("mobile-open"));
    });
    el.collapseNpBtn.addEventListener("click", () => {
      el.nowPlayingPanel.classList.remove("expanded");
      el.nowPlayingPanel.classList.remove("mobile-open");
      el.collapseNpBtn.hidden = true;
      el.miniPlayerDock.classList.remove("is-occluded");
    });
    el.miniTrackExpandArea.addEventListener("click", () => {
      setAppMode("player");
      if (window.innerWidth <= 1024) {
        el.nowPlayingPanel.classList.add("mobile-open");
        el.collapseNpBtn.hidden = false;
        el.miniPlayerDock.classList.add("is-occluded");
      } else {
        el.nowPlayingPanel.scrollIntoView({ behavior: "smooth", block: "nearest" });
      }
    });

    // Global capture-phase broken artwork fallback
    document.addEventListener(
      "error",
      (event) => {
        const target = event.target;
        if (target && target.tagName === "IMG" && target.src !== DEFAULT_ARTWORK) {
          target.src = DEFAULT_ARTWORK;
          if (target === el.npCoverArt || target === el.npBackdropImg) {
            el.npBackdropImg.src = DEFAULT_ARTWORK;
            el.npVinylCenterArt.src = DEFAULT_ARTWORK;
            el.miniArtwork.src = DEFAULT_ARTWORK;
          }
        }
      },
      true
    );

    el.clearHistoryBtn.addEventListener("click", () => {
      state.recentTracks = [];
      saveJson(STORAGE_RECENTS, []);
      renderLibrary();
      showToast("Cleared recent history");
    });

    // Modals
    el.openStudioModalBtn.addEventListener("click", () => (el.studioModal.hidden = false));
    el.quickStudioBtn.addEventListener("click", () => (el.studioModal.hidden = false));
    el.openQueueDrawerBtn.addEventListener("click", () => (el.queueModal.hidden = false));
    el.quickQueueBtn.addEventListener("click", () => (el.queueModal.hidden = false));
    el.openSpotifyImportModalBtn.addEventListener("click", () => (el.importModal.hidden = false));

    document.querySelectorAll("[data-close-modal]").forEach((btn) => {
      btn.addEventListener("click", () => {
        document.getElementById(btn.dataset.closeModal).hidden = true;
      });
    });
    document.querySelectorAll(".modal-backdrop").forEach((bd) => {
      bd.addEventListener("click", (e) => {
        if (e.target === bd) bd.hidden = true;
      });
    });

    // Queue Modal actions
    el.queueListContainer.addEventListener("click", (e) => {
      const row = e.target.closest("[data-queue-idx]");
      if (!row) return;
      const idx = Number(row.dataset.queueIdx);
      if (e.target.closest('[data-action="remove-queue"]')) {
        state.queue.splice(idx, 1);
        if (idx < state.queueIndex) state.queueIndex--;
        else if (idx === state.queueIndex && state.queue.length) {
          playQueueIndex(Math.min(idx, state.queue.length - 1));
        }
        renderQueueModal();
      } else {
        playQueueIndex(idx);
        el.queueModal.hidden = true;
      }
    });

    // Studio DSP bindings
    el.moodPresetsRow.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-mood-id]");
      if (!btn) return;
      const preset = MOOD_PRESETS.find((m) => m.id === btn.dataset.moodId);
      if (!preset) return;
      state.selectedMoodId = preset.id;
      audioEngine.setSpeed(preset.speed);
      audioEngine.setReverbPreset(preset.reverb);
      el.speedSlider.value = String(preset.speed);
      el.speedValText.textContent = preset.speed.toFixed(2) + "×";
      el.studioSpeedLabel.textContent = preset.speed.toFixed(2) + "×";
      el.moodPresetsRow.querySelectorAll("[data-mood-id]").forEach((b) => b.classList.toggle("active", b === btn));
      el.reverbPresetsRow.querySelectorAll("[data-reverb-id]").forEach((b) =>
        b.classList.toggle("active", b.dataset.reverbId === preset.reverb)
      );
    });

    el.speedSlider.addEventListener("input", () => {
      const s = Number(el.speedSlider.value);
      audioEngine.setSpeed(s);
      el.speedValText.textContent = s.toFixed(2) + "×";
      el.studioSpeedLabel.textContent = s.toFixed(2) + "×";
    });

    el.crossfadeSlider.addEventListener("input", () => {
      const sec = Number(el.crossfadeSlider.value);
      audioEngine.setCrossfade(sec);
      el.crossfadeValText.textContent = sec + "s";
    });

    el.eqToggleSwitch.addEventListener("change", () => {
      audioEngine.setEqEnabled(el.eqToggleSwitch.checked);
    });

    el.eqPresetsRow.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-eq-preset]");
      if (!btn) return;
      const name = btn.dataset.eqPreset;
      const vals = EQ_PRESETS[name];
      if (!vals) return;
      state.selectedEqPreset = name;
      el.eqPresetsRow.querySelectorAll("[data-eq-preset]").forEach((b) => b.classList.toggle("active", b === btn));
      vals.forEach((db, i) => {
        audioEngine.setEqBandDb(i, db);
        const slider = el.eqBandsGrid.querySelector(`input[data-eq-band="${i}"]`);
        const lbl = document.getElementById("eqBandVal_" + i);
        if (slider) slider.value = String(db);
        if (lbl) lbl.textContent = db.toFixed(1) + " dB";
      });
    });

    el.eqBandsGrid.addEventListener("input", (e) => {
      const slider = e.target.closest("[data-eq-band]");
      if (!slider) return;
      const idx = Number(slider.dataset.eqBand);
      const db = Number(slider.value);
      audioEngine.setEqBandDb(idx, db);
      const lbl = document.getElementById("eqBandVal_" + idx);
      if (lbl) lbl.textContent = db.toFixed(1) + " dB";
    });

    el.reverbPresetsRow.addEventListener("click", (e) => {
      const btn = e.target.closest("[data-reverb-id]");
      if (!btn) return;
      audioEngine.setReverbPreset(btn.dataset.reverbId);
      el.reverbPresetsRow.querySelectorAll("[data-reverb-id]").forEach((b) => b.classList.toggle("active", b === btn));
    });

    el.ambientToggleSwitch.addEventListener("change", () => {
      audioEngine.setAmbientEnabled(el.ambientToggleSwitch.checked);
    });

    el.ambientLayersGrid.addEventListener("input", (e) => {
      const slider = e.target.closest("[data-ambient-layer]");
      if (!slider) return;
      const id = slider.dataset.ambientLayer;
      const val = Number(slider.value);
      audioEngine.setAmbientLayerLevel(id, val);
      const lbl = document.getElementById("ambVal_" + id);
      if (lbl) lbl.textContent = Math.round(val * 100) + "%";
    });

    // Playlist Import
    el.runPlaylistImportBtn.addEventListener("click", async () => {
      const raw = el.playlistImportTextarea.value.trim();
      if (!raw) return;
      const lines = raw
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter((l) => l && !l.startsWith("http"));
      if (!lines.length && /open\.spotify\.com\/playlist/i.test(raw)) {
        el.importStatusMessage.textContent =
          "Spotify playlist URLs require the VelvetAudio Android app importer; paste track names below to stream directly in browser.";
        return;
      }
      el.importStatusMessage.textContent = `Matching ${Math.min(12, lines.length)} track(s)...`;
      const matched = [];
      for (const query of lines.slice(0, 12)) {
        const res = await MusicApi.searchAllSources(query);
        if (res[0]) matched.push(res[0]);
      }
      if (matched.length) {
        el.importModal.hidden = true;
        el.importStatusMessage.textContent = "";
        await playTrackList(matched, 0);
        showToast(`Queued ${matched.length} imported track(s)`);
      } else {
        el.importStatusMessage.textContent = "No playable matches returned for those lines.";
      }
    });
  }

  function escapeHtml(s) {
    return String(s || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function escapeAttr(s) {
    return escapeHtml(s).replace(/'/g, "&#39;");
  }

  // ==================== Boot ====================
  el.npCoverArt.src = DEFAULT_ARTWORK;
  el.npBackdropImg.src = DEFAULT_ARTWORK;
  el.npVinylCenterArt.src = DEFAULT_ARTWORK;
  el.miniArtwork.src = DEFAULT_ARTWORK;
  buildStudioControls();
  bindEvents();
  if (window.location.hash === "#player") {
    setAppMode("player");
  }
  loadInitialDiscoveryFeeds();
})();
