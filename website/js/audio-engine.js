window.VelvetAudioEngine = (function () {
  const { EQ_BAND_FREQS, REVERB_PRESETS } = window.VelvetData;

  class Engine {
    constructor(callbacks) {
      this.callbacks = callbacks || {};
      this.ctx = null;
      this.eqFilters = [];
      this.masterGain = null;
      this.dryGain = null;
      this.wetGain = null;
      this.convolver = null;
      this.connectedElements = new WeakMap();

      this.decks = [new Audio(), new Audio()];
      this.decks.forEach((d) => {
        d.preload = "auto";
      });
      this.activeIdx = 0;
      this.crossfadeSec = 4;
      this.masterVolume = 0.88;
      this.playbackSpeed = 1.0;
      this.eqEnabled = true;
      this.eqBandsDb = [2.8, 1.4, 0.4, 1.1, 1.9];
      this.reverbId = "NONE";
      this.isFading = false;
      this.fadeAnimId = null;
      this.currentTrack = null;

      // Procedural Ambient Soundscape state
      this.ambientEnabled = false;
      this.ambientMaster = null;
      this.ambientNodes = null;
      this.ambientLevels = {
        RAIN: 0.5,
        VINYL_CRACKLE: 0.35,
        BROWN_NOISE: 0.0,
        NIGHT_CAFE: 0.0
      };

      this._bindDeckEvents(0);
      this._bindDeckEvents(1);
    }

    get activeDeck() {
      return this.decks[this.activeIdx];
    }

    get standbyDeck() {
      return this.decks[1 - this.activeIdx];
    }

    _ensureContext() {
      if (this.ctx) {
        if (this.ctx.state === "suspended") {
          this.ctx.resume().catch(() => {});
        }
        return this.ctx;
      }
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return null;
      const ctx = new AudioCtx();
      this.ctx = ctx;

      this.eqFilters = EQ_BAND_FREQS.map((freq, idx) => {
        const filter = ctx.createBiquadFilter();
        filter.type =
          idx === 0 ? "lowshelf" : idx === EQ_BAND_FREQS.length - 1 ? "highshelf" : "peaking";
        filter.frequency.value = freq;
        filter.Q.value = 1.1;
        filter.gain.value = this.eqEnabled ? this.eqBandsDb[idx] || 0 : 0;
        return filter;
      });

      this.dryGain = ctx.createGain();
      this.wetGain = ctx.createGain();
      this.convolver = ctx.createConvolver();
      this.masterGain = ctx.createGain();
      this.masterGain.gain.value = this.masterVolume;

      for (let i = 0; i < this.eqFilters.length - 1; i++) {
        this.eqFilters[i].connect(this.eqFilters[i + 1]);
      }
      const lastEq = this.eqFilters[this.eqFilters.length - 1];
      lastEq.connect(this.dryGain);
      lastEq.connect(this.convolver);
      this.convolver.connect(this.wetGain);
      this.dryGain.connect(this.masterGain);
      this.wetGain.connect(this.masterGain);
      this.masterGain.connect(ctx.destination);

      this._applyReverb();
      return ctx;
    }

    _attachToDspIfSupported(deck, track) {
      if (!track || !track.supportsFullDsp) return false;
      const ctx = this._ensureContext();
      if (!ctx) return false;
      try {
        let src = this.connectedElements.get(deck);
        if (!src) {
          src = ctx.createMediaElementSource(deck);
          this.connectedElements.set(deck, src);
          src.connect(this.eqFilters[0]);
        }
        return true;
      } catch (_) {
        return false;
      }
    }

    _bindDeckEvents(deckIndex) {
      const deck = this.decks[deckIndex];
      deck.addEventListener("timeupdate", () => {
        if (deckIndex !== this.activeIdx) return;
        const cur = deck.currentTime || 0;
        const dur = Number.isFinite(deck.duration) ? deck.duration : 0;
        this.callbacks.onProgress?.(cur, dur);
        if (
          this.crossfadeSec > 0 &&
          dur > this.crossfadeSec + 4 &&
          !this.isFading &&
          !deck.paused &&
          dur - cur <= this.crossfadeSec
        ) {
          this.callbacks.onCrossfadeWindow?.();
        }
      });

      deck.addEventListener("play", () => {
        if (deckIndex === this.activeIdx) this.callbacks.onPlayStateChange?.(true);
      });

      deck.addEventListener("pause", () => {
        if (deckIndex === this.activeIdx && !this.isFading) {
          this.callbacks.onPlayStateChange?.(false);
        }
      });

      deck.addEventListener("ended", () => {
        if (deckIndex === this.activeIdx && !this.isFading) {
          this.callbacks.onEnded?.();
        }
      });

      deck.addEventListener("waiting", () => {
        if (deckIndex === this.activeIdx) this.callbacks.onBuffering?.(true);
      });

      deck.addEventListener("canplay", () => {
        if (deckIndex === this.activeIdx) this.callbacks.onBuffering?.(false);
      });

      deck.addEventListener("error", () => {
        if (deckIndex === this.activeIdx) {
          this.callbacks.onError?.(this.currentTrack);
        }
      });
    }

    async playTrack(track, { crossfade = false } = {}) {
      if (!track || !track.streamUrl) return;
      this.cancelFade();
      this.currentTrack = track;

      const useStandby = crossfade && this.activeDeck.src && !this.activeDeck.paused && this.crossfadeSec > 0;
      const targetIdx = useStandby ? 1 - this.activeIdx : this.activeIdx;
      let targetDeck = this.decks[targetIdx];
      const outgoingDeck = this.decks[this.activeIdx];

      // Replace previously wired Web Audio deck when switching back to a remote CORS-strict CDN stream
      if (this.connectedElements.has(targetDeck) && !track.supportsFullDsp) {
        try {
          targetDeck.pause();
          targetDeck.removeAttribute("src");
        } catch (_) {}
        const freshDeck = new Audio();
        freshDeck.preload = "auto";
        this.decks[targetIdx] = freshDeck;
        this._bindDeckEvents(targetIdx);
        targetDeck = freshDeck;
      }

      if (track.supportsFullDsp) {
        targetDeck.crossOrigin = "anonymous";
      } else {
        targetDeck.removeAttribute("crossorigin");
      }

      targetDeck.src = track.streamUrl;
      targetDeck.playbackRate = this.playbackSpeed;
      if ("preservesPitch" in targetDeck) {
        targetDeck.preservesPitch = this.playbackSpeed === 1.0 || this.reverbId === "NONE";
      }

      const dspAttached = this._attachToDspIfSupported(targetDeck, track);
      this.callbacks.onDspModeChange?.(dspAttached);

      if (useStandby) {
        targetDeck.volume = 0;
        this.activeIdx = targetIdx;
        try {
          await targetDeck.play();
        } catch (err) {
          this.callbacks.onError?.(track, err);
          return;
        }
        this._runCrossfade(outgoingDeck, targetDeck, this.crossfadeSec);
      } else {
        outgoingDeck.pause();
        targetDeck.volume = this.masterVolume;
        this.activeIdx = targetIdx;
        try {
          await targetDeck.play();
        } catch (err) {
          this.callbacks.onError?.(track, err);
        }
      }
    }

    _runCrossfade(outDeck, inDeck, durationSec) {
      this.isFading = true;
      const start = performance.now();
      const durationMs = Math.max(400, durationSec * 1000);
      const step = (now) => {
        const p = Math.min(1, (now - start) / durationMs);
        const fadeOut = Math.cos(p * Math.PI * 0.5);
        const fadeIn = Math.sin(p * Math.PI * 0.5);
        outDeck.volume = Math.max(0, Math.min(1, fadeOut * this.masterVolume));
        inDeck.volume = Math.max(0, Math.min(1, fadeIn * this.masterVolume));
        if (p < 1) {
          this.fadeAnimId = requestAnimationFrame(step);
        } else {
          outDeck.pause();
          outDeck.volume = this.masterVolume;
          this.isFading = false;
          this.fadeAnimId = null;
        }
      };
      this.fadeAnimId = requestAnimationFrame(step);
    }

    cancelFade() {
      if (this.fadeAnimId) {
        cancelAnimationFrame(this.fadeAnimId);
        this.fadeAnimId = null;
      }
      this.isFading = false;
    }

    togglePlayPause() {
      const deck = this.activeDeck;
      if (!deck.src) return false;
      if (deck.paused) {
        if (this.ctx && this.ctx.state === "suspended") this.ctx.resume().catch(() => {});
        deck.play().catch(() => {});
        return true;
      } else {
        deck.pause();
        return false;
      }
    }

    seekToFraction(fraction) {
      const deck = this.activeDeck;
      if (Number.isFinite(deck.duration) && deck.duration > 0) {
        deck.currentTime = Math.max(0, Math.min(deck.duration, deck.duration * fraction));
      }
    }

    seekToSeconds(seconds) {
      const deck = this.activeDeck;
      if (Number.isFinite(deck.duration) && deck.duration > 0) {
        deck.currentTime = Math.max(0, Math.min(deck.duration, seconds));
      }
    }

    setVolume(val) {
      this.masterVolume = Math.max(0, Math.min(1, val));
      if (!this.isFading) {
        this.activeDeck.volume = this.masterVolume;
      }
      if (this.masterGain && this.ctx) {
        this.masterGain.gain.setTargetAtTime(this.masterVolume, this.ctx.currentTime, 0.03);
      }
    }

    setSpeed(speed) {
      this.playbackSpeed = Math.max(0.5, Math.min(2.0, speed));
      this.decks.forEach((d) => {
        d.playbackRate = this.playbackSpeed;
      });
    }

    setCrossfade(sec) {
      this.crossfadeSec = Math.max(0, Math.min(12, sec));
    }

    setEqEnabled(enabled) {
      this.eqEnabled = Boolean(enabled);
      if (this.ctx && this.eqFilters.length) {
        this.eqFilters.forEach((f, idx) => {
          f.gain.setTargetAtTime(this.eqEnabled ? this.eqBandsDb[idx] || 0 : 0, this.ctx.currentTime, 0.03);
        });
      }
    }

    setEqBandDb(index, db) {
      this.eqBandsDb[index] = db;
      if (this.ctx && this.eqFilters[index]) {
        this.eqFilters[index].gain.setTargetAtTime(this.eqEnabled ? db : 0, this.ctx.currentTime, 0.03);
      }
    }

    setReverbPreset(id) {
      this.reverbId = id;
      this._applyReverb();
    }

    _applyReverb() {
      if (!this.ctx || !this.convolver || !this.dryGain || !this.wetGain) return;
      const preset = REVERB_PRESETS.find((r) => r.id === this.reverbId) || REVERB_PRESETS[0];
      if (!this.eqEnabled || preset.id === "NONE") {
        this.dryGain.gain.setTargetAtTime(1.0, this.ctx.currentTime, 0.04);
        this.wetGain.gain.setTargetAtTime(0.0, this.ctx.currentTime, 0.04);
        return;
      }
      const len = Math.floor(this.ctx.sampleRate * preset.seconds);
      const ir = this.ctx.createBuffer(2, len, this.ctx.sampleRate);
      for (let c = 0; c < 2; c++) {
        const ch = ir.getChannelData(c);
        for (let i = 0; i < len; i++) {
          ch[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, preset.decay);
        }
      }
      this.convolver.buffer = ir;
      this.dryGain.gain.setTargetAtTime(1.0 - preset.wet * 0.45, this.ctx.currentTime, 0.04);
      this.wetGain.gain.setTargetAtTime(preset.wet, this.ctx.currentTime, 0.04);
    }

    setAmbientEnabled(enabled) {
      this.ambientEnabled = Boolean(enabled);
      if (this.ambientEnabled) {
        this._startAmbient();
      } else if (this.ambientMaster && this.ctx) {
        this.ambientMaster.gain.setTargetAtTime(0, this.ctx.currentTime, 0.12);
      }
    }

    setAmbientLayerLevel(id, level) {
      this.ambientLevels[id] = Math.max(0, Math.min(1, level));
      if (this.ambientNodes && this.ctx && this.ambientNodes[id]) {
        this.ambientNodes[id].setTargetAtTime(
          this.ambientLevels[id] * 0.45,
          this.ctx.currentTime,
          0.08
        );
      }
    }

    _startAmbient() {
      const ctx = this._ensureContext();
      if (!ctx) return;
      if (!this.ambientMaster) {
        this.ambientMaster = ctx.createGain();
        this.ambientMaster.gain.value = 0;
        this.ambientMaster.connect(ctx.destination);

        const bufLen = ctx.sampleRate * 3;
        const rainBuf = ctx.createBuffer(1, bufLen, ctx.sampleRate);
        const brownBuf = ctx.createBuffer(1, bufLen, ctx.sampleRate);
        const crackleBuf = ctx.createBuffer(1, bufLen, ctx.sampleRate);

        let lastBrown = 0;
        const rData = rainBuf.getChannelData(0);
        const bData = brownBuf.getChannelData(0);
        const cData = crackleBuf.getChannelData(0);
        for (let i = 0; i < bufLen; i++) {
          const w = Math.random() * 2 - 1;
          rData[i] = w * 0.35;
          lastBrown = (lastBrown + 0.02 * w) / 1.02;
          bData[i] = lastBrown * 2.4;
          cData[i] = Math.random() > 0.9975 ? (Math.random() * 2 - 1) * 0.75 : w * 0.025;
        }

        const mkNoiseGain = (buf, filterType, freqHz, gainKey) => {
          const src = ctx.createBufferSource();
          src.buffer = buf;
          src.loop = true;
          const filter = ctx.createBiquadFilter();
          filter.type = filterType;
          filter.frequency.value = freqHz;
          const g = ctx.createGain();
          g.gain.value = (this.ambientLevels[gainKey] || 0) * 0.45;
          src.connect(filter);
          filter.connect(g);
          g.connect(this.ambientMaster);
          src.start();
          return g.gain;
        };

        const rainGain = mkNoiseGain(rainBuf, "bandpass", 1350, "RAIN");
        const crackleGain = mkNoiseGain(crackleBuf, "highpass", 1800, "VINYL_CRACKLE");
        const brownGain = mkNoiseGain(brownBuf, "lowpass", 340, "BROWN_NOISE");

        // Velvet Lounge warm low-pad chord
        const cafeGain = ctx.createGain();
        cafeGain.gain.value = (this.ambientLevels.NIGHT_CAFE || 0) * 0.25;
        [146.83, 220.0, 277.18].forEach((freq) => {
          const osc = ctx.createOscillator();
          osc.type = "sine";
          osc.frequency.value = freq;
          const lp = ctx.createBiquadFilter();
          lp.type = "lowpass";
          lp.frequency.value = 420;
          osc.connect(lp);
          lp.connect(cafeGain);
          osc.start();
        });
        cafeGain.connect(this.ambientMaster);

        this.ambientNodes = {
          RAIN: rainGain,
          VINYL_CRACKLE: crackleGain,
          BROWN_NOISE: brownGain,
          NIGHT_CAFE: cafeGain.gain
        };
      }
      this.ambientMaster.gain.setTargetAtTime(0.42, ctx.currentTime, 0.16);
    }
  }

  function extractArtworkPalette(artworkUrl, onColors) {
    if (!artworkUrl || artworkUrl.startsWith("data:")) {
      onColors("rgba(232, 168, 124, 0.34)", "rgba(217, 70, 143, 0.24)", "rgba(96, 134, 255, 0.18)");
      return;
    }

    const sameOrigin =
      typeof window !== "undefined" &&
      (artworkUrl.startsWith("blob:") || artworkUrl.startsWith(window.location.origin));
    if (!sameOrigin) {
      let hash = 0;
      for (let i = 0; i < artworkUrl.length; i++) {
        hash = (hash * 31 + artworkUrl.charCodeAt(i)) | 0;
      }
      const h1 = Math.abs(hash) % 360;
      const h2 = (h1 + 48) % 360;
      const h3 = (h1 + 195) % 360;
      onColors(
        `hsla(${h1}, 76%, 62%, 0.34)`,
        `hsla(${h2}, 74%, 56%, 0.25)`,
        `hsla(${h3}, 78%, 62%, 0.18)`
      );
      return;
    }

    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onerror = () => {};
    img.onload = () => {
      try {
        const canvas = document.createElement("canvas");
        canvas.width = 24;
        canvas.height = 24;
        const c2d = canvas.getContext("2d");
        c2d.drawImage(img, 0, 0, 24, 24);
        const data = c2d.getImageData(0, 0, 24, 24).data;
        let r = 0, g = 0, b = 0, count = 0;
        let r2 = 217, g2 = 70, b2 = 143;
        for (let i = 0; i < data.length; i += 4) {
          const pr = data[i], pg = data[i + 1], pb = data[i + 2];
          if (pr + pg + pb > 45) {
            r += pr;
            g += pg;
            b += pb;
            count++;
            if (Math.max(pr, pg, pb) - Math.min(pr, pg, pb) > 40) {
              r2 = pr;
              g2 = pg;
              b2 = pb;
            }
          }
        }
        if (count > 0) {
          r = Math.min(255, Math.round((r / count) * 1.15));
          g = Math.min(255, Math.round((g / count) * 1.15));
          b = Math.min(255, Math.round((b / count) * 1.15));
          onColors(
            `rgba(${r}, ${g}, ${b}, 0.38)`,
            `rgba(${r2}, ${g2}, ${b2}, 0.28)`,
            `rgba(${Math.round((r + r2) / 2)}, 140, 255, 0.18)`
          );
        }
      } catch (_) {}
    };
    img.src = artworkUrl;
  }

  return { Engine, extractArtworkPalette };
})();
