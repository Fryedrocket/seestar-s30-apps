/* Seestar S30 Pro — Independent Dual-Camera Cockpit (v3.0.0) */
(() => {
  "use strict";

  const CATALOG = [
    { name: "Orion Nebula", code: "M42", type: "Nebula", ra: 5.5881, dec: -5.3911, size: "85′×60′", maj: 85, min: 60, pa: 10 },
    { name: "Andromeda Galaxy", code: "M31", type: "Galaxy", ra: 0.7123, dec: 41.2692, size: "178′×63′", maj: 178, min: 63, pa: 35 },
    { name: "Pleiades", code: "M45", type: "Cluster", ra: 3.7903, dec: 24.1050, size: "110′", maj: 110, min: 110, pa: 0 },
    { name: "Horsehead Nebula", code: "IC 434", type: "Nebula", ra: 5.6833, dec: -2.45, size: "60′×10′", maj: 60, min: 10, pa: 0 },
    { name: "Rosette Nebula", code: "NGC 2237", type: "Nebula", ra: 6.5333, dec: 4.95, size: "80′×60′", maj: 80, min: 60, pa: 0 },
    { name: "Flame Nebula", code: "NGC 2024", type: "Nebula", ra: 5.6986, dec: -1.85, size: "30′×30′", maj: 30, min: 30, pa: 0 },
    { name: "California Nebula", code: "NGC 1499", type: "Nebula", ra: 4.0533, dec: 36.42, size: "145′×40′", maj: 145, min: 40, pa: -40 },
    { name: "Heart Nebula", code: "IC 1805", type: "Nebula", ra: 2.5450, dec: 61.45, size: "150′×150′", maj: 150, min: 150, pa: 0 },
    { name: "Soul Nebula", code: "IC 1848", type: "Nebula", ra: 2.8533, dec: 60.40, size: "150′×75′", maj: 150, min: 75, pa: 20 },
    { name: "Crab Nebula", code: "M1", type: "Nebula", ra: 5.5756, dec: 22.0144, size: "6′×4′", maj: 6, min: 4, pa: -40 },
    { name: "North America", code: "NGC 7000", type: "Nebula", ra: 20.9883, dec: 44.33, size: "120′×100′", maj: 120, min: 100, pa: 0 },
    { name: "Pelican Nebula", code: "IC 5070", type: "Nebula", ra: 20.8467, dec: 44.36, size: "60′×50′", maj: 60, min: 50, pa: 0 },
    { name: "Elephant's Trunk", code: "IC 1396", type: "Nebula", ra: 21.6517, dec: 57.50, size: "170′×140′", maj: 170, min: 140, pa: 0 },
    { name: "Western Veil", code: "NGC 6960", type: "Nebula", ra: 20.7611, dec: 30.71, size: "70′×6′", maj: 70, min: 6, pa: 10 },
    { name: "Eastern Veil", code: "NGC 6992", type: "Nebula", ra: 20.9400, dec: 31.72, size: "60′×8′", maj: 60, min: 8, pa: -25 },
    { name: "Lagoon Nebula", code: "M8", type: "Nebula", ra: 18.0603, dec: -24.3867, size: "90′×40′", maj: 90, min: 40, pa: 10 },
    { name: "Trifid Nebula", code: "M20", type: "Nebula", ra: 18.0433, dec: -23.03, size: "28′", maj: 28, min: 28, pa: 0 },
    { name: "Eagle Nebula", code: "M16", type: "Nebula", ra: 18.3133, dec: -13.8067, size: "35′×28′", maj: 35, min: 28, pa: 0 },
    { name: "Omega Nebula", code: "M17", type: "Nebula", ra: 18.3464, dec: -16.1717, size: "46′×37′", maj: 46, min: 37, pa: 0 },
    { name: "Ring Nebula", code: "M57", type: "Nebula", ra: 18.8931, dec: 33.0292, size: "1.4′", maj: 1.4, min: 1.0, pa: 60 },
    { name: "Dumbbell Nebula", code: "M27", type: "Nebula", ra: 19.9933, dec: 22.7211, size: "8′×6′", maj: 8, min: 6, pa: 35 },
    { name: "Helix Nebula", code: "NGC 7293", type: "Nebula", ra: 22.4940, dec: -20.837, size: "25′", maj: 25, min: 25, pa: 0 },
    { name: "Triangulum Galaxy", code: "M33", type: "Galaxy", ra: 1.5642, dec: 30.6602, size: "73′×45′", maj: 73, min: 45, pa: 23 },
    { name: "Bode's Galaxy", code: "M81", type: "Galaxy", ra: 9.9259, dec: 69.0653, size: "27′×14′", maj: 27, min: 14, pa: -23 },
    { name: "Cigar Galaxy", code: "M82", type: "Galaxy", ra: 9.9312, dec: 69.6797, size: "11′×4′", maj: 11, min: 4, pa: 65 },
    { name: "Whirlpool Galaxy", code: "M51", type: "Galaxy", ra: 13.4979, dec: 47.1952, size: "11′×7′", maj: 11, min: 7, pa: -8 },
    { name: "Pinwheel Galaxy", code: "M101", type: "Galaxy", ra: 14.0535, dec: 54.3488, size: "29′×27′", maj: 29, min: 27, pa: 0 },
    { name: "Sombrero Galaxy", code: "M104", type: "Galaxy", ra: 12.6665, dec: -11.6231, size: "9′×4′", maj: 9, min: 4, pa: 90 },
    { name: "Sculptor Galaxy", code: "NGC 253", type: "Galaxy", ra: 0.7925, dec: -25.288, size: "28′×7′", maj: 28, min: 7, pa: 52 },
    { name: "Needle Galaxy", code: "NGC 4565", type: "Galaxy", ra: 12.6056, dec: 25.987, size: "16′×2′", maj: 16, min: 2, pa: -45 },
    { name: "Double Cluster", code: "NGC 869", type: "Cluster", ra: 2.3167, dec: 57.133, size: "30′", maj: 30, min: 30, pa: 0 },
    { name: "Hercules Cluster", code: "M13", type: "Cluster", ra: 16.6950, dec: 36.4603, size: "20′", maj: 20, min: 20, pa: 0 },
    { name: "Beehive Cluster", code: "M44", type: "Cluster", ra: 8.6675, dec: 19.6667, size: "95′", maj: 95, min: 95, pa: 0 },
    { name: "Vega", code: "α Lyr", type: "Star", ra: 18.6156, dec: 38.7837, size: "Point", maj: 0, min: 0, pa: 0 },
  ];

  const CAM_STATES = ["Ready", "Waiting", "Exposing", "Reading", "Saving", "Error"];
  const STF_PRESETS = {
    linear: { black: 0.0, mid: 0.5, white: 1.0 },
    mild: { black: 0.05, mid: 0.25, white: 0.92 },
    deep: { black: 0.08, mid: 0.14, white: 0.78 },
  };

  function defaultCamState(id) {
    return {
      id,
      // Independent per-camera exposure parameters!
      exp: id === 1 ? 1.0 : 10.0,
      gain: id === 1 ? 120 : 80,
      bin: 1,
      light: true,
      loop: false,
      loopScheduled: false,
      exposing: false,
      busy: false,
      pct: 0,
      expStartedAtMs: 0,
      expDurationSec: 0,
      // Frame & Live Stack
      frameLoaded: false,
      shownFrameSeq: 0,
      pullSeq: 0,
      lastErrorShown: "",
      imageObj: null,
      prevImageObj: null,
      showPrev: false,
      viewStack: false,
      stack: { active: false, frameCount: 0, rejectedCount: 0, totalExposureSec: 0, lastShiftX: 0, lastShiftY: 0, hasStack: false, align: true, maxHfd: 0 },
      // Fast Live Stream (RTSP 20fps → Turbo Alpaca MJPEG)
      fastLoop: false,
      fastRunning: false,
      fastAbort: null,
      fastExp: 0.05,
      fastBin: 4,
      fastMaxDim: id === 1 ? 480 : 640,
      fastRoi: 1,
      fastSource: "auto",
      fastMode: "expose",
      fps: 0,
      lastFrameMs: 0,
      // Stretch & Metadata
      stf: { black: 0.0, mid: 0.25, white: 1.0 },
      autoStf: { black: 0.0, mid: 0.25, white: 1.0 },
      stats: null,
      meta: null,
    };
  }

  const state = {
    attached: false,
    hostLabel: "",
    viewMode: "dual",
    overlayMode: "off",
    mosaicGrid: "1x1",
    targetArcmin: 0,
    targetMinArcmin: 0,
    targetName: "",
    targetRa: null,
    targetDec: null,
    targetCatalogPa: 0,
    frameTab: "comp",
    frameSensorCam: 0,
    frameOffsetX: 0,
    frameOffsetY: 0,
    framePaDeg: 0,
    frameOverlapPct: 20,
    frameOverlapYPct: 20,
    mosaicPanels: [],
    selectedPanelId: null,
    mosaicPanelSeq: 1,
    mosaicCustomLayout: false,
    tapFrameEnabled: false,
    frameMarker: null,
    cfgCam: 0,
    stackCam: 0,
    lastFullStatusMs: 0,
    devices: { telescope: [], camera: [], focuser: [], filterwheel: [], switch: [] },
    active: { telescope: 0, camera: 0, focuser: 0, filterwheel: 0, switch: 0 },
    latestStatus: null,
    pollTimer: null,
    polling: false,
    cams: { 0: defaultCamState(0), 1: defaultCamState(1) },
    af: null,
    lastAfState: "idle",
    stfDebounce: null,
    toastTimer: null,
    lastLogsRefresh: 0,
    lastTargetAltRefresh: 0,
    renderedFwSig: "",
    renderedSwSig: "",
    sessionFrames: [],
    storageFiles: [],
    storageFilter: "all",
    activePreviewFile: null,
    seq: {
      active: false, paused: false, total: 10, done: 0, cam: "0", exp: 10.0, gain: 80,
      ditherEvery: 3, afEvery: 0, filterSlot: -1, waitingAf: false,
    },
  };

  const $ = (id) => document.getElementById(id);

  // ---- Service Worker ----
  if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => navigator.serviceWorker.register("/sw.js").catch(() => {}));
  }

  // ---- Utilities ----
  function escapeHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }

  function formatRA(h) {
    if (typeof h !== "number" || !Number.isFinite(h)) return "--h --m";
    const x = ((h % 24) + 24) % 24;
    const hh = Math.floor(x);
    const mm = Math.floor((x - hh) * 60);
    return `${String(hh).padStart(2, "0")}h ${String(mm).padStart(2, "0")}m`;
  }

  function formatDec(deg) {
    if (typeof deg !== "number" || !Number.isFinite(deg)) return "--°";
    const sign = deg < 0 ? "−" : "+";
    const a = Math.abs(deg);
    const dd = Math.floor(a);
    const mm = Math.floor((a - dd) * 60);
    return `${sign}${String(dd).padStart(2, "0")}° ${String(mm).padStart(2, "0")}′`;
  }

  function fmtExp(sec) {
    const n = Number(sec);
    if (!Number.isFinite(n)) return "--";
    return n < 1 ? `${n.toFixed(1)}s` : (Number.isInteger(n) ? `${n}s` : `${n.toFixed(1)}s`);
  }

  function fmtBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes < 0) return "--";
    if (bytes >= 1073741824) return `${(bytes / 1073741824).toFixed(1)} GB`;
    if (bytes >= 1048576) return `${(bytes / 1048576).toFixed(1)} MB`;
    if (bytes >= 1024) return `${(bytes / 1024).toFixed(0)} KB`;
    return `${bytes} B`;
  }

  function fmtDuration(sec) {
    const s = Math.max(0, Math.round(sec));
    const m = Math.floor(s / 60);
    return m > 0 ? `${m}m ${s % 60}s` : `${s}s`;
  }

  function showToast(msg, isError = false) {
    const bar = $("toast-bar");
    $("toast-icon").textContent = isError ? "⚠" : "ℹ";
    $("toast-text").textContent = msg;
    bar.classList.toggle("is-error", isError);
    bar.hidden = false;
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => { bar.hidden = true; }, isError ? 5800 : 3000);
  }
  $("toast-close").addEventListener("click", () => { $("toast-bar").hidden = true; });

  async function apiGet(path) {
    const res = await fetch(path, { cache: "no-store" });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
    return data;
  }

  async function apiPost(path, body = {}) {
    const res = await fetch(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
    return data;
  }

  function isNightVision() {
    return document.documentElement.dataset.theme === "night-vision";
  }

  function setNightVision(enabled) {
    const btn = $("btn-night-vision");
    if (enabled) {
      document.documentElement.dataset.theme = "night-vision";
      btn.setAttribute("aria-pressed", "true");
      document.querySelector('meta[name="theme-color"]')?.setAttribute("content", "#050101");
    } else {
      delete document.documentElement.dataset.theme;
      btn.setAttribute("aria-pressed", "false");
      document.querySelector('meta[name="theme-color"]')?.setAttribute("content", "#04070d");
    }
    try { localStorage.setItem("s30pro-night-vision", enabled ? "1" : "0"); } catch {}
    drawSkyChart(state.latestStatus?.telescope);
    drawPreviewCanvas(0);
    drawPreviewCanvas(1);
    if (typeof drawFramingDialogCanvas === "function") drawFramingDialogCanvas();
    drawHistogram(state.cams[state.active.camera]?.stats?.histogram || []);
    drawAfCurve(state.af);
  }
  $("btn-night-vision").addEventListener("click", () => setNightVision(!isNightVision()));

  // ---- Native Dialog Light-Dismiss Fallback ----
  const dialogs = [
    "connect-dialog", "settings-dialog", "stack-dialog", "framing-dialog",
    "filter-dialog", "seq-dialog", "file-preview-dialog"
  ].map((id) => $(id)).filter(Boolean);

  if (!("closedBy" in HTMLDialogElement.prototype)) {
    for (const dlg of dialogs) {
      let downOut = false;
      const out = (e) => {
        const r = dlg.getBoundingClientRect();
        return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
      };
      dlg.addEventListener("pointerdown", (e) => { downOut = out(e); });
      dlg.addEventListener("pointerup", (e) => { if (downOut && out(e)) dlg.close(); });
    }
  }

  // ---- Accessible 5-Tab Bar ----
  const tabs = Array.from(document.querySelectorAll('[role="tab"]'));
  const panels = Array.from(document.querySelectorAll('[role="tabpanel"]'));

  function selectTab(tab) {
    for (const t of tabs) {
      const sel = t === tab;
      t.setAttribute("aria-selected", String(sel));
      t.tabIndex = sel ? 0 : -1;
    }
    const targetId = tab.dataset.panel;
    for (const p of panels) {
      if (p.id === targetId) p.removeAttribute("hidden");
      else p.setAttribute("hidden", "until-found");
    }
    if (targetId === "panel-sky") { drawSkyChart(state.latestStatus?.telescope); renderCatalog(); }
    if (targetId === "panel-focus") drawAfCurve(state.af);
    if (targetId === "panel-files") refreshStorage();
    if (targetId === "panel-more") refreshLogs();
  }

  for (let i = 0; i < tabs.length; i++) {
    tabs[i].addEventListener("click", () => selectTab(tabs[i]));
    tabs[i].addEventListener("keydown", (e) => {
      let idx = null;
      if (e.key === "ArrowRight") idx = (i + 1) % tabs.length;
      else if (e.key === "ArrowLeft") idx = (i - 1 + tabs.length) % tabs.length;
      if (idx !== null) { e.preventDefault(); tabs[idx].focus(); selectTab(tabs[idx]); }
    });
  }
  for (const p of panels) {
    p.addEventListener("beforematch", () => {
      const tab = tabs.find((t) => t.dataset.panel === p.id);
      if (tab) selectTab(tab);
    });
  }

  // ---- Quick Optics & Header ----
  $("btn-open-connect").addEventListener("click", () => $("connect-dialog").showModal());
  $("btn-empty-connect").addEventListener("click", () => $("connect-dialog").showModal());
  $("btn-more-connect").addEventListener("click", () => $("connect-dialog").showModal());
  $("btn-quick-filter").addEventListener("click", () => {
    if (!state.attached) { $("connect-dialog").showModal(); return; }
    $("filter-dialog").showModal();
  });
  $("btn-quick-af").addEventListener("click", () => {
    selectTab($("tab-focus"));
    if (state.attached && state.af?.state !== "running") startAutofocus();
  });
  $("btn-af-banner-view").addEventListener("click", () => selectTab($("tab-focus")));
  $("btn-quick-dew").addEventListener("click", async () => {
    const sw = state.latestStatus?.switches?.[0];
    if (!state.attached || !sw) { $("connect-dialog").showModal(); return; }
    try {
      await apiPost("/api/switch/set", { id: sw.id, state: !sw.state });
      showToast(sw.state ? "Dew heater off." : "Dew heater on.");
      schedulePoll(150);
    } catch (err) { showToast(err.message, true); }
  });

  // ---- Independent Camera Settings Sheet ----
  function syncCamStripLabels(id) {
    const cs = state.cams[id];
    $(`cam-exp-lbl-${id}`).textContent = fmtExp(cs.exp);
    $(`cam-gain-lbl-${id}`).textContent = `G${cs.gain}`;
    $(`btn-loop-${id}`).setAttribute("aria-pressed", String(cs.loop));
    const stBtn = $(`btn-stack-${id}`);
    stBtn.setAttribute("aria-pressed", String(cs.stack.active));
    $(`lbl-stack-${id}`).textContent = cs.stack.active
      ? `${cs.stack.frameCount}×`
      : (cs.stack.hasStack ? `${cs.stack.frameCount}×` : "Stack");
    const stBadge = $(`cam-stack-badge-${id}`);
    stBadge.hidden = !cs.stack.hasStack;
    if (cs.stack.hasStack) {
      stBadge.textContent = `${cs.viewStack ? "STACK " : ""}${cs.stack.frameCount}×`;
    }
    const shut = $(`btn-shutter-${id}`);
    const ring = $(`shutter-ring-${id}`);
    shut.classList.toggle("is-exposing", cs.exposing);
    shut.disabled = !state.attached || (state.af?.state === "running" && state.af.cameraNumber === id);
    ring.classList.toggle("is-active", cs.exposing);
  }

  function effectiveExpPct(cs, serverPct) {
    const sp = Math.max(0, Math.min(100, Math.round(Number(serverPct || 0))));
    if (sp > 0) return sp;
    if (cs.expStartedAtMs > 0 && cs.expDurationSec > 0) {
      const elapsed = (Date.now() - cs.expStartedAtMs) / 1000;
      return Math.max(1, Math.min(99, Math.round((elapsed / cs.expDurationSec) * 100)));
    }
    return 0;
  }

  let expTickTimer = null;
  function ensureExpTicker() {
    const anyExp = Boolean(state.cams[0].exposing || state.cams[1].exposing);
    if (anyExp && !expTickTimer) {
      expTickTimer = setInterval(() => {
        let active = false;
        for (const id of [0, 1]) {
          const cs = state.cams[id];
          if (!cs.exposing || cs.fastLoop) continue;
          active = true;
          const pct = effectiveExpPct(cs, cs.pct);
          const pill = $(`cam-pill-${id}`);
          const prog = $(`exposure-progress-${id}`);
          const ovTxt = $(`preview-overlay-text-${id}`);
          if (pill) pill.textContent = `Exp ${pct}%`;
          if (prog) prog.value = pct;
          if (ovTxt) ovTxt.textContent = `Exposing ${pct}%`;
        }
        if (!active && expTickTimer) {
          clearInterval(expTickTimer);
          expTickTimer = null;
        }
      }, 200);
    } else if (!anyExp && expTickTimer) {
      clearInterval(expTickTimer);
      expTickTimer = null;
    }
  }

  function openCamSettings(camId) {
    state.cfgCam = camId;
    const cs = state.cams[camId];
    $("settings-dialog-title").textContent = camId === 1 ? "Wide-Angle Settings (IMX586)" : "Telephoto Settings (IMX585)";
    $("exp-duration").value = String(cs.exp);
    $("exp-gain").value = String(cs.gain);
    $("exp-bin").value = String(cs.bin);
    $("exp-light").value = cs.light ? "true" : "false";
    $("btn-preset-cloudwatch").hidden = camId !== 1;
    $("settings-dialog").showModal();
  }

  function saveCfgFromModal() {
    const cs = state.cams[state.cfgCam];
    cs.exp = Math.max(0.01, Math.min(120, Number($("exp-duration").value || 1.0)));
    cs.gain = Math.max(0, Math.min(400, Number($("exp-gain").value || 80)));
    cs.bin = Number($("exp-bin").value || 1);
    cs.light = $("exp-light").value === "true";
    syncCamStripLabels(state.cfgCam);
    persistCamPrefs();
  }

  function persistCamPrefs() {
    try {
      localStorage.setItem("s30pro-cam-prefs", JSON.stringify({
        0: { exp: state.cams[0].exp, gain: state.cams[0].gain, bin: state.cams[0].bin },
        1: { exp: state.cams[1].exp, gain: state.cams[1].gain, bin: state.cams[1].bin },
      }));
    } catch {}
  }

  for (const b of document.querySelectorAll("[data-cfg-cam]")) {
    b.addEventListener("click", () => openCamSettings(Number(b.dataset.cfgCam)));
  }
  for (const b of document.querySelectorAll("[data-exp-preset]")) {
    b.addEventListener("click", () => { $("exp-duration").value = b.dataset.expPreset; saveCfgFromModal(); });
  }
  for (const b of document.querySelectorAll("[data-gain-preset]")) {
    b.addEventListener("click", () => { $("exp-gain").value = b.dataset.gainPreset; saveCfgFromModal(); });
  }
  for (const id of ["exp-duration", "exp-gain", "exp-bin", "exp-light"]) {
    $(id).addEventListener("change", saveCfgFromModal);
    $(id).addEventListener("input", saveCfgFromModal);
  }
  $("btn-preset-cloudwatch").addEventListener("click", () => {
    const cs = state.cams[1];
    cs.exp = 0.5; cs.gain = 140; cs.bin = 2; cs.light = true; cs.loop = false; cs.fastLoop = true;
    $("exp-duration").value = "0.5"; $("exp-gain").value = "140"; $("exp-bin").value = "2"; $("exp-light").value = "true";
    const fb = $("btn-fast-1");
    if (fb) fb.setAttribute("aria-pressed", "true");
    syncCamStripLabels(1);
    persistCamPrefs();
    $("settings-dialog").close();
    showToast("⚡ Fast Cloud-Watch active (0.5s · G140 · Bin 2×2 · JPEG)");
    if (state.attached) runFastLoop(1);
  });

  // ---- Independent Loop, Shutter & Stack Buttons ----
  for (const b of document.querySelectorAll("[data-loop-cam]")) {
    b.addEventListener("click", () => {
      const id = Number(b.dataset.loopCam);
      const cs = state.cams[id];
      cs.loop = !cs.loop;
      syncCamStripLabels(id);
      if (cs.loop) {
        if (!state.attached) { $("connect-dialog").showModal(); return; }
        showToast(`${id === 1 ? "Wide-Angle" : "Telephoto"} looping (${fmtExp(cs.exp)} · G${cs.gain})`);
        if (!cs.exposing && !cs.busy) triggerExposure(id);
      } else {
        showToast(`${id === 1 ? "Wide-Angle" : "Telephoto"} loop stopped.`);
      }
    });
  }

  function updateFpsChip(id, fps, ms, src = "") {
    const el = $(`cam-fps-${id}`);
    if (!el) return;
    if (!fps && !ms) { el.hidden = true; return; }
    el.hidden = false;
    const prefix = src === "rtsp" ? "RTSP " : src === "pull" ? "PULL " : "";
    el.textContent = fps > 0 ? `${prefix}${fps.toFixed(1)} fps · ${ms}ms` : `${prefix}${ms}ms`;
  }

  function updateFastDiagFromHeaders(id, getHdr, totalMs) {
    const el = $(`fast-diag-${id}`);
    const banner = $(`rtsp-banner-${id}`);
    const cs = state.cams[id];
    const src = (getHdr("x-source") || "").toLowerCase();
    const expMs = Number(getHdr("x-timing-exp-ms") || 0);
    const dlMs = Number(getHdr("x-timing-dl-ms") || 0);
    const encMs = Number(getHdr("x-timing-enc-ms") || 0);
    const rawBytes = Number(getHdr("x-raw-bytes") || 0);
    const rawW = Number(getHdr("x-raw-w") || 0);
    const rawH = Number(getHdr("x-raw-h") || 0);
    const binApplied = Number(getHdr("x-bin-applied") || 0);
    const fastRo = getHdr("x-fast-readout") === "1";
    const rtspOpen = getHdr("x-rtsp-open");
    const rtspTransport = getHdr("x-rtsp-transport") || "";
    const keepAlive = getHdr("x-keep-alive");
    const rtspHint = getHdr("x-rtsp-hint") || "";
    const parts = [];
    if (src === "rtsp") parts.push(`RTSP H.264${rtspTransport ? `/${rtspTransport}` : ""}`);
    else if (src === "alpaca") parts.push(keepAlive === "0" ? "Alpaca (close)" : "Alpaca");
    else if (src === "pull") parts.push("Pull");
    if (src !== "rtsp" && binApplied > 0) parts.push(`bin ${binApplied}×${binApplied}`);
    if (expMs > 0) parts.push(`exp ${expMs}ms`);
    if (dlMs > 0) parts.push(`dl ${dlMs}ms`);
    if (encMs > 0) parts.push(`enc ${encMs}ms`);
    if (rawW > 0 && rawH > 0) {
      const sz = rawBytes > 0 ? (rawBytes >= 1048576 ? ` ${(rawBytes / 1048576).toFixed(1)}MB` : ` ${Math.round(rawBytes / 1024)}KB`) : "";
      parts.push(`${rawW}×${rawH}${sz}`);
    }
    if (fastRo) parts.push("fastRO");
    if (rtspHint && (!banner || src !== "alpaca" || cs?.fastSource !== "auto")) {
      parts.push(rtspHint);
    }
    if (!parts.length) parts.push(`${totalMs}ms`);
    if (el) {
      el.textContent = parts.join(" · ");
      el.title = rtspHint || el.textContent;
    }
    if (banner) {
      const rtspPort = id === 1 ? 4555 : 4554;
      const showRtspWarn = src === "alpaca" && cs?.fastSource === "auto" && (rtspOpen === "0" || /RTSP/i.test(rtspHint));
      if (showRtspWarn) {
        banner.textContent = rtspHint || `RTSP :${rtspPort} closed — open ZWO Seestar app → Scenery or Solar System mode for 20 fps, then tap Fast again.`;
        banner.hidden = false;
      } else if (src === "rtsp" || cs?.fastSource !== "auto") {
        banner.hidden = true;
      } else if (rtspHint) {
        banner.textContent = rtspHint;
        banner.hidden = false;
      } else {
        banner.hidden = true;
      }
    }
  }

  function indexOfBytes(buf, pat, from = 0) {
    outer: for (let i = from; i <= buf.length - pat.length; i++) {
      for (let j = 0; j < pat.length; j++) {
        if (buf[i + j] !== pat[j]) continue outer;
      }
      return i;
    }
    return -1;
  }

  function concatBytes(a, b) {
    if (!a.length) return b;
    const out = new Uint8Array(a.length + b.length);
    out.set(a, 0);
    out.set(b, a.length);
    return out;
  }

  function parsePartHeaders(text) {
    const map = {};
    for (const line of text.split(/\r?\n/)) {
      const idx = line.indexOf(":");
      if (idx > 0) map[line.slice(0, idx).trim().toLowerCase()] = line.slice(idx + 1).trim();
    }
    return map;
  }

  async function renderFastFrameBlob(id, blob, getHdr, dtMs) {
    const cs = state.cams[id];
    let drawable = null;
    if (typeof createImageBitmap === "function") {
      try { drawable = await createImageBitmap(blob); } catch { drawable = null; }
    }
    if (drawable) {
      const prevOld = cs.prevImageObj;
      cs.prevImageObj = cs.imageObj;
      cs.imageObj = drawable;
      if (prevOld && prevOld !== cs.imageObj && typeof prevOld.close === "function") {
        try { prevOld.close(); } catch {}
      }
    } else {
      const url = URL.createObjectURL(blob);
      const img = new Image();
      await new Promise((resolve, reject) => {
        img.onload = resolve;
        img.onerror = reject;
        img.src = url;
      });
      cs.prevImageObj = cs.imageObj;
      cs.imageObj = img;
      setTimeout(() => URL.revokeObjectURL(url), 4000);
    }
    cs.frameLoaded = true;
    const empty = $(`preview-empty-${id}`);
    if (empty) empty.hidden = true;
    const ov = $(`preview-overlay-${id}`);
    if (ov) ov.hidden = true;
    const src = (getHdr("x-source") || "").toLowerCase();
    const hdrFrameMs = Number(getHdr("x-frame-ms") || 0);
    const effMs = Math.max(1, Math.round(dtMs || hdrFrameMs || 1));
    cs.lastFrameMs = effMs;
    cs.fps = cs.fps ? cs.fps * 0.6 + (1000 / effMs) * 0.4 : 1000 / effMs;
    updateFpsChip(id, cs.fps, effMs, src);
    updateFastDiagFromHeaders(id, getHdr, effMs);
    const alertHdr = getHdr("x-cloud-alert");
    const alertEl = $("cloud-alert-banner");
    if (alertEl && id === 1) alertEl.hidden = alertHdr !== "1";
    drawPreviewCanvas(id);
  }

  function buildFastQuery(id) {
    const cs = state.cams[id];
    const source = cs.fastSource || "auto";
    const exp = Math.min(2.0, Math.max(0.02, Number(cs.fastExp || 0.05)));
    const gain = Number(cs.gain || 140);
    const bin = Number(cs.fastBin || 4);
    const roi = Number(cs.fastRoi || 1);
    const maxDim = Number(cs.fastMaxDim || (id === 1 ? 480 : 640));
    return new URLSearchParams({
      cam: String(id),
      source,
      expose: source === "pull" ? "0" : "1",
      exp: String(exp),
      gain: String(gain),
      bin: String(bin),
      roi: String(roi),
      maxDim: String(maxDim),
      quality: maxDim <= 480 ? "66" : "70",
    });
  }

  async function runFastMjpegStream(id, signal) {
    const cs = state.cams[id];
    const qs = buildFastQuery(id);
    const resp = await fetch(`/api/camera/stream.mjpeg?${qs.toString()}`, { cache: "no-store", signal });
    const ct = (resp.headers.get("content-type") || "").toLowerCase();
    if (!resp.ok || !ct.includes("multipart") || !resp.body || typeof resp.body.getReader !== "function") {
      let errMsg = `HTTP ${resp.status}`;
      try {
        const j = await resp.json();
        if (j?.error) errMsg = j.error;
      } catch {}
      const err = new Error(errMsg);
      err.status = resp.status;
      err.noFallback = cs.fastSource === "rtsp" && resp.status === 503;
      throw err;
    }

    const bMatch = /boundary=([^;\s]+)/i.exec(ct);
    const boundaryStr = `--${(bMatch ? bMatch[1] : "s30frame").replace(/^["']|["']$/g, "")}`;
    const enc = new TextEncoder();
    const dec = new TextDecoder("utf-8");
    const boundaryBytes = enc.encode(boundaryStr);
    const headerSep = new Uint8Array([13, 10, 13, 10]);
    const reader = resp.body.getReader();
    let acc = new Uint8Array(0);
    let lastDrawMs = 0;

    while (cs.fastLoop && state.attached && !signal.aborted) {
      const { value, done } = await reader.read();
      if (done) break;
      if (value && value.length) acc = concatBytes(acc, value);

      while (true) {
        const bIdx = indexOfBytes(acc, boundaryBytes, 0);
        if (bIdx < 0) break;
        const hdrStart = bIdx + boundaryBytes.length;
        // Skip optional leading CRLF after boundary
        let p = hdrStart;
        if (p + 1 < acc.length && acc[p] === 13 && acc[p + 1] === 10) p += 2;
        else if (p < acc.length && acc[p] === 10) p += 1;
        const hEnd = indexOfBytes(acc, headerSep, p);
        if (hEnd < 0) break;
        const hdrText = dec.decode(acc.subarray(p, hEnd));
        const headers = parsePartHeaders(hdrText);
        const bodyStart = hEnd + 4;
        const cl = Number(headers["content-length"] || -1);
        if (cl < 0) {
          // Wait for next boundary if content-length missing
          const nextB = indexOfBytes(acc, boundaryBytes, bodyStart);
          if (nextB < 0) break;
          const endTrim = nextB >= 2 && acc[nextB - 2] === 13 && acc[nextB - 1] === 10 ? nextB - 2 : nextB;
          const jpgSlice = acc.slice(bodyStart, endTrim);
          acc = acc.subarray(nextB);
          if (jpgSlice.length > 0) {
            const now = performance.now();
            const deltaMs = lastDrawMs > 0 ? Math.max(1, now - lastDrawMs) : 0;
            await renderFastFrameBlob(id, new Blob([jpgSlice], { type: "image/jpeg" }), (k) => headers[k] || "", deltaMs);
            lastDrawMs = now;
          }
          continue;
        }
        if (acc.length < bodyStart + cl) break;
        const jpgSlice = acc.slice(bodyStart, bodyStart + cl);
        acc = acc.subarray(bodyStart + cl);
        const now = performance.now();
        const deltaMs = lastDrawMs > 0 ? Math.max(1, now - lastDrawMs) : 0;
        await renderFastFrameBlob(id, new Blob([jpgSlice], { type: "image/jpeg" }), (k) => headers[k] || "", deltaMs);
        lastDrawMs = now;
      }
      // Keep buffer bounded if stream ever desyncs
      if (acc.length > 4 * 1024 * 1024) acc = new Uint8Array(0);
    }
  }

  async function runFastLoop(id) {
    const cs = state.cams[id];
    if (cs.fastRunning) return;
    cs.fastRunning = true;
    cs.fps = 0;
    const strip = $(`fast-ctrl-strip-${id}`);
    if (strip) strip.hidden = false;

    while (cs.fastLoop && state.attached) {
      const ac = typeof AbortController === "function" ? new AbortController() : null;
      cs.fastAbort = ac;
      let triedMjpeg = false;
      try {
        triedMjpeg = true;
        await runFastMjpegStream(id, ac?.signal);
        if (!cs.fastLoop || ac?.signal?.aborted) {
          if (!cs.fastLoop) break;
          continue;
        }
        await new Promise((r) => setTimeout(r, 600));
      } catch (e) {
        if (!cs.fastLoop || e?.name === "AbortError") {
          if (!cs.fastLoop) break;
          continue;
        }
        const diag = $(`fast-diag-${id}`);
        if (e.noFallback) {
          if (diag) diag.textContent = e.message;
          const banner = $(`rtsp-banner-${id}`);
          if (banner) { banner.textContent = e.message; banner.hidden = false; }
          showToast(e.message, true);
          await new Promise((r) => setTimeout(r, 1500));
          continue;
        }
        // Fallback single-frame /api/camera/fast.jpg (also keeps older native APKs & mock audits working)
        const t0 = performance.now();
        try {
          if (diag && triedMjpeg) diag.textContent = `Using single-frame fast.jpg (${e.message || "stream closed"})`;
          const qs = buildFastQuery(id);
          const resp = await fetch(`/api/camera/fast.jpg?${qs.toString()}`, { cache: "no-store", signal: ac?.signal });
          if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
          const blob = await resp.blob();
          const dtMs = Math.max(1, Math.round(performance.now() - t0));
          await renderFastFrameBlob(id, blob, (k) => resp.headers.get(k) || "", dtMs);
        } catch (fe) {
          if (!cs.fastLoop || fe?.name === "AbortError") {
            if (!cs.fastLoop) break;
            continue;
          }
          if (diag) diag.textContent = `Retry: ${fe.message || "stream error"}`;
          await new Promise((r) => setTimeout(r, 380));
        }
      } finally {
        if (cs.fastAbort === ac) cs.fastAbort = null;
      }
    }
    cs.fastRunning = false;
    cs.fastAbort = null;
    if (!cs.fastLoop) {
      updateFpsChip(id, 0, 0);
      if (strip) strip.hidden = true;
      const banner = $(`rtsp-banner-${id}`);
      if (banner) banner.hidden = true;
    }
  }

  function restartFastIfRunning(id) {
    const cs = state.cams[id];
    if (!cs?.fastLoop) return;
    cs.fps = 0;
    try { cs.fastAbort?.abort(); } catch {}
    apiPost("/api/fast/stop", { cam: id }).catch(() => {});
  }

  for (const sel of document.querySelectorAll("[data-fast-opt]")) {
    sel.addEventListener("change", (e) => {
      const id = Number(sel.dataset.cam);
      const key = sel.dataset.fastOpt;
      const cs = state.cams[id];
      if (!cs) return;
      if (key === "exp") cs.fastExp = Number(e.target.value || 0.05);
      else if (key === "bin") cs.fastBin = Number(e.target.value || 4);
      else if (key === "maxDim") cs.fastMaxDim = Number(e.target.value || 640);
      else if (key === "roi") cs.fastRoi = Number(e.target.value || 1);
      else if (key === "source" || key === "mode") {
        cs.fastSource = e.target.value || "auto";
        cs.fastMode = cs.fastSource === "pull" ? "pull" : "expose";
      }
      const banner = $(`rtsp-banner-${id}`);
      if (banner && cs.fastSource !== "auto") banner.hidden = true;
      restartFastIfRunning(id);
    });
  }

  for (const b of document.querySelectorAll("[data-fast-cam]")) {
    b.addEventListener("click", () => {
      const id = Number(b.dataset.fastCam);
      const cs = state.cams[id];
      cs.fastLoop = !cs.fastLoop;
      const strip = $(`fast-ctrl-strip-${id}`);
      if (cs.fastLoop) {
        if (!state.attached) { cs.fastLoop = false; $("connect-dialog").showModal(); return; }
        cs.loop = false;
        const expEl = $(`fast-exp-${id}`), binEl = $(`fast-bin-${id}`), resEl = $(`fast-res-${id}`), modeEl = $(`fast-mode-${id}`), roiEl = $(`fast-roi-${id}`);
        if (expEl) cs.fastExp = Number(expEl.value || cs.fastExp);
        if (binEl) cs.fastBin = Number(binEl.value || cs.fastBin);
        if (resEl) cs.fastMaxDim = Number(resEl.value || cs.fastMaxDim);
        if (roiEl) cs.fastRoi = Number(roiEl.value || 1);
        if (modeEl) {
          cs.fastSource = modeEl.value || "auto";
          cs.fastMode = cs.fastSource === "pull" ? "pull" : "expose";
        }
        b.setAttribute("aria-pressed", "true");
        if (strip) strip.hidden = false;
        const ov = $(`preview-overlay-${id}`);
        if (ov) ov.hidden = true;
        syncCamStripLabels(id);
        const srcLbl = cs.fastSource === "auto" ? "Auto RTSP→Alpaca" : cs.fastSource.toUpperCase();
        showToast(`⚡ Fast ${id === 1 ? "Wide" : "Tele"} (${srcLbl} · ${cs.fastExp}s · ${cs.fastBin}×${cs.fastBin})`);
        runFastLoop(id);
      } else {
        b.setAttribute("aria-pressed", "false");
        try { cs.fastAbort?.abort(); } catch {}
        apiPost("/api/fast/stop", { cam: id }).catch(() => {});
        if (strip) strip.hidden = true;
        const banner = $(`rtsp-banner-${id}`);
        if (banner) banner.hidden = true;
        updateFpsChip(id, 0, 0);
        showToast(`Fast ${id === 1 ? "Wide" : "Tele"} stream stopped.`);
      }
    });
  }

  $("btn-clear-sky-reset")?.addEventListener("click", async () => {
    try {
      await apiPost("/api/cloudwatch/baseline", { deviceNumber: 1 });
      $("cloud-alert-banner").hidden = true;
      showToast("Clear-sky brightness baseline updated.");
    } catch (e) { showToast(e.message, true); }
  });

  // ---- Fast / RTSP Diagnostics Modal ----
  let fdiagCam = 0;
  let lastFastDiagData = null;

  function setFdiagCam(id) {
    fdiagCam = id === 1 ? 1 : 0;
    const b0 = $("btn-fdiag-cam-0"), b1 = $("btn-fdiag-cam-1");
    if (b0) b0.setAttribute("aria-pressed", fdiagCam === 0 ? "true" : "false");
    if (b1) b1.setAttribute("aria-pressed", fdiagCam === 1 ? "true" : "false");
  }

  function formatProbeCard(badgeEl, detailEl, p) {
    if (!badgeEl || !detailEl) return;
    if (!p) {
      badgeEl.textContent = "--";
      badgeEl.className = "badge";
      detailEl.textContent = "Not available.";
      return;
    }
    const ok = Boolean(p.open && (!p.codec || p.codec === "H264"));
    badgeEl.textContent = p.open ? (ok ? "OPEN" : "WARN") : "CLOSED";
    badgeEl.className = `badge ${ok ? "badge-ok" : "badge-warn"}`;
    const parts = [];
    if (p.latencyMs) parts.push(`${p.latencyMs}ms`);
    if (p.statusLine) parts.push(p.statusLine);
    if (p.codec) parts.push(p.codec);
    if (p.width > 0 && p.height > 0) parts.push(`${p.width}×${p.height}`);
    if (p.spsPresent || p.ppsPresent) parts.push(`SPS:${p.spsPresent ? "ok" : "no"} PPS:${p.ppsPresent ? "ok" : "no"}`);
    if (p.controlUrl) parts.push(`ctrl: ${p.controlUrl}`);
    if (p.error) parts.push(`Error: ${p.error}`);
    detailEl.textContent = parts.join(" · ") || "No response";
  }

  function renderFastDiagReport(data) {
    lastFastDiagData = data;
    const recEl = $("fdiag-rec");
    const targetProbe = fdiagCam === 1 ? data?.rtsp?.wide : data?.rtsp?.tele;
    if (recEl) {
      recEl.textContent = data?.recommendation || "Diagnostic completed.";
      const isOk = Boolean(targetProbe?.open && (!targetProbe?.codec || targetProbe.codec === "H264"));
      recEl.className = `fdiag-rec ${isOk ? "is-ok" : "is-warn"}`;
    }
    formatProbeCard($("fdiag-tele-badge"), $("fdiag-tele-detail"), data?.rtsp?.tele);
    formatProbeCard($("fdiag-wide-badge"), $("fdiag-wide-detail"), data?.rtsp?.wide);

    const a = data?.alpaca || {};
    const kaBadge = $("fdiag-ka-badge");
    if (kaBadge) {
      kaBadge.textContent = a.keepAliveActive ? "KA ON" : "KA CLOSE";
      kaBadge.className = `badge ${a.keepAliveActive ? "badge-ok" : "badge-warn"}`;
    }
    const aDetail = $("fdiag-alpaca-detail");
    if (aDetail) {
      const lines = [
        `canFastReadout: ${a.canFastReadout ? "true" : "false"} (applied=${a.fastReadoutApplied ? "true" : "false"}, failed=${a.fastReadoutFailed ? "true" : "false"})`,
        `maxBin: ${a.maxBin ?? "unknown"} · appliedBin: ${a.appliedBin ?? 1} · sensor: ${a.sensorWidth && a.sensorHeight ? `${a.sensorWidth}×${a.sensorHeight}` : "unknown"} · bayer: ${a.bayerPattern || "unknown"}`,
        `keepAlive: ${a.keepAliveActive ? "active" : `disabled (${a.keepAliveReason || "close mode"})`}`,
        `lastSource: ${a.lastSource || "none"} · lastError: ${a.lastError || "none"}`,
        `camActions: ${Array.isArray(a.cameraActions) && a.cameraActions.length ? a.cameraActions.join(", ") : "(none)"}`,
        `telActions: ${Array.isArray(a.telescopeActions) && a.telescopeActions.length ? a.telescopeActions.join(", ") : "(none)"}`,
      ];
      aDetail.textContent = lines.join("\n");
      aDetail.style.whiteSpace = "pre-wrap";
    }

    const bBadge = $("fdiag-bench-badge");
    const bDetail = $("fdiag-bench-detail");
    const b = data?.bench;
    if (bBadge && bDetail) {
      if (!b) {
        bBadge.textContent = "SKIPPED";
        bBadge.className = "badge";
        bDetail.textContent = "Tap Run Test to time one 0.05s frame.";
      } else if (!b.ok) {
        bBadge.textContent = "FAIL";
        bBadge.className = "badge badge-warn";
        bDetail.textContent = b.error || "Benchmark failed.";
      } else {
        bBadge.textContent = `${b.estFps} fps`;
        bBadge.className = `badge ${b.estFps >= 5 ? "badge-ok" : "badge-warn"}`;
        const mb = b.rawBytes >= 1048576 ? `${(b.rawBytes / 1048576).toFixed(2)} MB` : `${Math.round((b.rawBytes || 0) / 1024)} KB`;
        bDetail.textContent = `total ${b.totalMs}ms (exp ${b.expMs}ms · dl ${b.dlMs}ms · enc ${b.encMs}ms) · raw ${b.rawW}×${b.rawH} (${mb}) · jpeg ${Math.round((b.jpegBytes || 0) / 1024)} KB · bin ${b.binApplied}×${b.binApplied} · fastRO=${b.fastReadoutUsed ? "on" : "off"}`;
      }
    }

    const rawEl = $("fdiag-raw");
    if (rawEl) rawEl.textContent = JSON.stringify(data, null, 2);
  }

  async function runFastDiagnostic(withBench) {
    if (!state.attached) {
      $("fast-diag-dialog")?.close();
      $("connect-dialog")?.showModal();
      return;
    }
    const runBtn = $("btn-fdiag-run");
    const probeBtn = $("btn-fdiag-probe");
    const recEl = $("fdiag-rec");
    if (withBench && state.cams[fdiagCam]?.fastLoop) {
      const cs = state.cams[fdiagCam];
      cs.fastLoop = false;
      try { cs.fastAbort?.abort(); } catch {}
      const fb = $(`btn-fast-${fdiagCam}`);
      if (fb) fb.setAttribute("aria-pressed", "false");
      const st = $(`fast-ctrl-strip-${fdiagCam}`);
      if (st) st.hidden = true;
      updateFpsChip(fdiagCam, 0, 0);
    }
    if (runBtn) runBtn.disabled = true;
    if (probeBtn) probeBtn.disabled = true;
    if (recEl) {
      recEl.textContent = withBench
        ? "Probing RTSP :4554/:4555, checking Alpaca capabilities, and timing one 0.05s frame…"
        : "Probing RTSP :4554/:4555 and Alpaca capabilities…";
      recEl.className = "fdiag-rec";
    }
    try {
      const cs = state.cams[fdiagCam] || {};
      const qs = new URLSearchParams({
        cam: String(fdiagCam),
        bench: withBench ? "1" : "0",
        bin: String(cs.fastBin || 4),
        roi: String(cs.fastRoi || 1),
        exp: String(cs.fastExp || 0.05),
      });
      const data = await apiGet(`/api/fast/diagnose?${qs.toString()}`);
      renderFastDiagReport(data);
    } catch (err) {
      if (recEl) {
        recEl.textContent = `Diagnostics failed: ${err.message}`;
        recEl.className = "fdiag-rec is-warn";
      }
      const rawEl = $("fdiag-raw");
      if (rawEl) rawEl.textContent = String(err.message || err);
    } finally {
      if (runBtn) runBtn.disabled = false;
      if (probeBtn) probeBtn.disabled = false;
    }
  }

  function openFastDiagDialog(camId) {
    setFdiagCam(camId);
    const dlg = $("fast-diag-dialog");
    if (!dlg) return;
    if (!dlg.open) dlg.showModal();
    if (state.attached) runFastDiagnostic(false);
    else {
      const recEl = $("fdiag-rec");
      if (recEl) {
        recEl.textContent = "Connect to your Seestar S30 Pro first, then tap Run Test.";
        recEl.className = "fdiag-rec is-warn";
      }
    }
  }

  for (const b of document.querySelectorAll("[data-open-fast-diag]")) {
    b.addEventListener("click", () => openFastDiagDialog(Number(b.dataset.openFastDiag)));
  }
  $("btn-more-fast-diag")?.addEventListener("click", () => openFastDiagDialog(fdiagCam));
  $("btn-fdiag-cam-0")?.addEventListener("click", () => setFdiagCam(0));
  $("btn-fdiag-cam-1")?.addEventListener("click", () => setFdiagCam(1));
  $("btn-fdiag-run")?.addEventListener("click", () => runFastDiagnostic(true));
  $("btn-fdiag-probe")?.addEventListener("click", () => runFastDiagnostic(false));
  $("btn-fdiag-copy")?.addEventListener("click", async () => {
    const text = lastFastDiagData
      ? `Seestar S30 Pro Fast/RTSP Diag\n${lastFastDiagData.recommendation || ""}\n\n${JSON.stringify(lastFastDiagData, null, 2)}`
      : ($("fdiag-raw")?.textContent || "No report yet");
    try {
      await navigator.clipboard.writeText(text);
      showToast("Diagnostic report copied.");
    } catch {
      const ta = document.createElement("textarea");
      ta.value = text;
      ta.style.position = "fixed";
      ta.style.opacity = "0";
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand("copy"); showToast("Diagnostic report copied."); } catch { showToast("Copy failed — select Raw JSON below.", true); }
      document.body.removeChild(ta);
    }
  });

  for (const b of document.querySelectorAll("[data-shutter-cam]")) {
    b.addEventListener("click", () => {
      const id = Number(b.dataset.shutterCam);
      if (!state.attached) { $("connect-dialog").showModal(); return; }
      if (state.cams[id].exposing) abortCamera(id);
      else triggerExposure(id);
    });
  }

  for (const b of document.querySelectorAll("[data-refresh-cam]")) {
    b.addEventListener("click", () => pullFrame(Number(b.dataset.refreshCam), true));
  }

  $("btn-fire-both").addEventListener("click", () => {
    if (!state.attached) { $("connect-dialog").showModal(); return; }
    triggerExposure(0);
    triggerExposure(1);
  });

  $("btn-stop-all").addEventListener("click", async () => {
    state.seq.active = false; state.seq.paused = false; renderSeqBanner();
    state.cams[0].loop = false; state.cams[1].loop = false;
    syncCamStripLabels(0); syncCamStripLabels(1);
    await Promise.allSettled([abortCamera(0), abortCamera(1)]);
    showToast("All camera exposures stopped.");
  });

  async function triggerExposure(camNum) {
    const id = Number(camNum);
    const cs = state.cams[id];
    try {
      await apiPost("/api/camera/expose", {
        deviceNumber: id,
        duration: cs.exp,
        gain: cs.gain,
        bin: cs.bin,
        light: cs.light,
      });
      cs.exposing = true;
      cs.pct = 1;
      cs.expStartedAtMs = Date.now();
      cs.expDurationSec = Math.max(0.05, Number(cs.exp || 1.0));
      syncCamStripLabels(id);
      ensureExpTicker();
      schedulePoll(160);
    } catch (err) {
      cs.loop = false;
      syncCamStripLabels(id);
      showToast(`${id === 1 ? "Wide" : "Tele"}: ${err.message}`, true);
    }
  }

  async function abortCamera(camNum) {
    const id = Number(camNum);
    const cs = state.cams[id];
    cs.loop = false;
    cs.exposing = false;
    syncCamStripLabels(id);
    try { await apiPost("/api/camera/abort", { deviceNumber: id }); } catch {}
    schedulePoll(150);
  }

  // ---- Live Stacker UI ----
  function refreshStackDialog(id) {
    const cs = state.cams[id];
    const st = cs.stack;
    $("stack-dialog-title").textContent = `Live Stack · ${id === 1 ? "Wide-Angle" : "Telephoto"}`;
    $("stk-frames").textContent = `${st.frameCount || 0}×`;
    $("stk-exp").textContent = fmtDuration(st.totalExposureSec || 0);
    $("stk-rej").textContent = String(st.rejectedCount || 0);
    $("stk-shift").textContent = `${st.lastShiftX || 0},${st.lastShiftY || 0}`;
    $("btn-stk-toggle").textContent = st.active ? "Pause Live Stack" : "Start Live Stack";
    $("btn-stk-view-mode").textContent = cs.viewStack ? "Show Single Frame" : "Show Stacked View";
    $("btn-stk-fits").href = `/api/camera/stack.fits?cam=${id}&t=${Date.now()}`;
  }

  for (const b of document.querySelectorAll("[data-stack-cam]")) {
    b.addEventListener("click", () => {
      state.stackCam = Number(b.dataset.stackCam);
      refreshStackDialog(state.stackCam);
      $("stack-dialog").showModal();
    });
  }

  $("btn-stk-toggle").addEventListener("click", async () => {
    const id = state.stackCam;
    const cs = state.cams[id];
    try {
      const st = cs.stack.active
        ? await apiPost("/api/stack/stop", { cam: id })
        : await apiPost("/api/stack/start", {
            cam: id,
            align: $("stk-align").checked,
            maxHfd: Number($("stk-max-hfd").value || 0),
          });
      cs.stack = st;
      if (st.active && st.hasStack) {
        cs.viewStack = true;
        loadPreviewPng(id, cs.stf, false);
      }
      syncCamStripLabels(id);
      refreshStackDialog(id);
      showToast(st.active ? `Live Stack started on ${id === 1 ? "Wide" : "Tele"}` : "Live Stack paused.");
    } catch (err) { showToast(err.message, true); }
  });

  $("btn-stk-clear").addEventListener("click", async () => {
    const id = state.stackCam;
    try {
      state.cams[id].stack = await apiPost("/api/stack/clear", { cam: id });
      state.cams[id].viewStack = false;
      syncCamStripLabels(id);
      refreshStackDialog(id);
      loadPreviewPng(id, state.cams[id].stf, false).catch(() => {});
      showToast("Stack cleared.");
    } catch (err) { showToast(err.message, true); }
  });

  $("btn-stk-view-mode").addEventListener("click", () => {
    const id = state.stackCam;
    const cs = state.cams[id];
    if (!cs.stack.hasStack && !cs.viewStack) {
      showToast("Stack at least 1 frame first.", true);
      return;
    }
    cs.viewStack = !cs.viewStack;
    syncCamStripLabels(id);
    refreshStackDialog(id);
    loadPreviewPng(id, cs.stf, false).catch(() => {});
  });

  $("btn-stk-png").addEventListener("click", () => {
    const id = state.stackCam;
    if (!state.cams[id].stack.hasStack) { showToast("No stacked frame yet.", true); return; }
    const ch = id === 1 ? "wide" : "tele";
    const cs = state.cams[id];
    const url = `/api/camera/stack.png?cam=${id}&black=${cs.stf.black}&mid=${cs.stf.mid}&white=${cs.stf.white}&t=${Date.now()}`;
    const a = document.createElement("a");
    a.href = url;
    a.download = `seestar_s30pro_${ch}_stack_${cs.stack.frameCount}x_${Date.now()}.png`;
    a.click();
  });

  // ---- Framing Assistant ----
  function sensorFovArcmin(camId) {
    return Number(camId) === 1 ? { w: 63 * 60, h: 35 * 60, label: "63°×35°" } : { w: 276, h: 156, label: "276′×156′" };
  }

  function computeFovFit(maj, min, camId = 0, paDeg = 0) {
    if (!maj || maj <= 0) return { text: "Pick a target or enter size to check S30 Pro FOV fit.", badge: sensorFovArcmin(camId).label, cls: "" };
    const m = Math.max(maj, min || maj);
    const n = Math.min(maj, min || maj);
    const fov = sensorFovArcmin(camId);
    const rad = (paDeg * Math.PI) / 180;
    const effW = Math.abs(m * Math.cos(rad)) + Math.abs(n * Math.sin(rad));
    const effH = Math.abs(m * Math.sin(rad)) + Math.abs(n * Math.cos(rad));
    const fillW = Math.round((effW / fov.w) * 100);
    const fillH = Math.round((effH / fov.h) * 100);
    const peakFill = Math.max(fillW, fillH);
    if (camId === 1) {
      return { text: `${m}′×${n}′ spans ${peakFill}% of Wide-Angle (63°×35°).`, badge: `${peakFill}% FOV`, cls: peakFill >= 8 && peakFill <= 85 ? "is-good" : "" };
    }
    if (effW > fov.w * 1.05 || effH > fov.h * 1.05) {
      const cols = Math.max(1, Math.ceil(effW / (fov.w * 0.85)));
      const rows = Math.max(1, Math.ceil(effH / (fov.h * 0.85)));
      return { text: `Exceeds single Tele frame (${peakFill}%). Rotate PA or try ${cols}×${rows} mosaic.`, badge: `Try ${cols}×${rows}`, cls: "is-tight" };
    }
    if (peakFill < 8) {
      return { text: `Small target (${m}′×${n}′, ${peakFill}% of Tele FOV). Center well & plan crop.`, badge: `${peakFill}% (Small)`, cls: "" };
    }
    if (peakFill > 80) {
      return { text: `Tight single frame (${peakFill}% fill). Fine-tune offset & PA!`, badge: `${peakFill}% Tight`, cls: "is-tight" };
    }
    return { text: `Great single-frame fit! Uses ${fillW}% width × ${fillH}% height.`, badge: `${peakFill}% Fit`, cls: "is-good" };
  }

  function populateFrameTargetSelect() {
    const sel = $("frame-target-size");
    if (!sel || sel.options.length > 1) return;
    for (const it of CATALOG) {
      if (!it.maj || it.maj <= 0) continue;
      const opt = document.createElement("option");
      opt.value = `${it.code}`;
      opt.textContent = `${it.code} ${it.name} (${it.size})`;
      sel.appendChild(opt);
    }
  }

  function getMosaicCellSize(camId, w, h) {
    const ovX = Math.max(0, Math.min(0.6, (state.frameOverlapPct ?? 20) / 100));
    const ovY = Math.max(0, Math.min(0.6, (state.frameOverlapYPct ?? 20) / 100));
    const [cols, rows] = (state.mosaicGrid || "1x1").split("x").map(Number);
    const cellW = camId === 1 ? w * (4.6 / 63) : (w * 0.62) / Math.max(1, cols - (cols - 1) * ovX);
    const cellH = camId === 1 ? h * (2.6 / 35) : (h * 0.62) / Math.max(1, rows - (rows - 1) * ovY);
    return { cellW, cellH, ovX, ovY };
  }

  function buildGridPanels(gridStr = state.mosaicGrid || "1x1") {
    const [cols, rows] = gridStr.split("x").map(Number);
    const c = Math.max(1, cols || 1);
    const r = Math.max(1, rows || 1);
    const ovX = Math.max(0, Math.min(0.6, (state.frameOverlapPct ?? 20) / 100));
    const ovY = Math.max(0, Math.min(0.6, (state.frameOverlapYPct ?? 20) / 100));
    const fovW = 276, fovH = 156;
    const stepX = fovW * (1 - ovX);
    const stepY = fovH * (1 - ovY);
    const pa = Number(state.framePaDeg || 0);
    const cosR = Math.cos((pa * Math.PI) / 180);
    const sinR = Math.sin((pa * Math.PI) / 180);
    const panels = [];
    let idx = 1;
    for (let ry = 0; ry < r; ry++) {
      for (let cxIdx = 0; cxIdx < c; cxIdx++) {
        const dx = (cxIdx - (c - 1) / 2) * stepX;
        const dy = ((r - 1) / 2 - ry) * stepY;
        const rx = dx * cosR - dy * sinR;
        const ryRot = dx * sinR + dy * cosR;
        panels.push({
          id: `p_${idx}`,
          label: `P${idx}`,
          dxMin: Number(rx.toFixed(1)),
          dyMin: Number(ryRot.toFixed(1)),
          rotDeg: pa,
        });
        idx++;
      }
    }
    state.mosaicPanels = panels;
    state.mosaicPanelSeq = idx;
    state.selectedPanelId = panels[0]?.id || null;
    state.mosaicCustomLayout = false;
    renderMosaicPanelChips();
  }

  function selectedMosaicPanel() {
    if (!state.mosaicPanels.length) return null;
    return state.mosaicPanels.find((p) => p.id === state.selectedPanelId) || state.mosaicPanels[0];
  }

  function getBaseFrameCoords() {
    if (typeof state.targetRa === "number" && typeof state.targetDec === "number" && Number.isFinite(state.targetRa) && Number.isFinite(state.targetDec)) {
      return { ra: state.targetRa, dec: state.targetDec, source: state.targetName || "Target" };
    }
    const tel = state.latestStatus?.telescope;
    if (tel?.connected && typeof tel.ra === "number" && typeof tel.dec === "number") {
      return { ra: tel.ra, dec: tel.dec, source: "Mount" };
    }
    const raIn = parseFloat($("goto-ra")?.value);
    const decIn = parseFloat($("goto-dec")?.value);
    if (Number.isFinite(raIn) && Number.isFinite(decIn)) {
      return { ra: raIn, dec: decIn, source: "GoTo" };
    }
    return null;
  }

  function offsetCoords(base, dxMin, dyMin) {
    if (!base) return null;
    const dec = Math.max(-89.9, Math.min(89.9, base.dec + dyMin / 60));
    const cosDec = Math.max(0.08, Math.cos((dec * Math.PI) / 180));
    // Preview canvas has E left, W right -> moving center right (+dxMin) decreases RA
    const ra = ((base.ra - dxMin / (60 * 15 * cosDec)) % 24 + 24) % 24;
    return { ra, dec };
  }

  function fmtRaShort(raHours) {
    const h = Math.floor(raHours);
    const m = Math.round((raHours - h) * 60);
    return `${String(h).padStart(2, "0")}h${String(m % 60).padStart(2, "0")}m`;
  }

  function renderMosaicPanelChips() {
    const wrap = $("mosaic-panel-chips");
    if (wrap) {
      wrap.innerHTML = "";
      for (const p of state.mosaicPanels) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "panel-chip";
        btn.setAttribute("aria-pressed", String(p.id === state.selectedPanelId));
        btn.textContent = p.label;
        btn.addEventListener("click", () => {
          state.selectedPanelId = p.id;
          syncSelectedPanelUI();
          renderMosaicPanelChips();
          drawFramingDialogCanvas();
          drawPreviewCanvas(0); drawPreviewCanvas(1);
        });
        wrap.appendChild(btn);
      }
    }
    renderMosaicPanelList();
    syncSelectedPanelUI();
  }

  function renderMosaicPanelList() {
    const list = $("frame-panel-list");
    if (!list) return;
    list.innerHTML = "";
    const base = getBaseFrameCoords();
    for (const p of state.mosaicPanels) {
      const row = document.createElement("div");
      row.className = `panel-list-row${p.id === state.selectedPanelId ? " is-selected" : ""}`;
      const coords = offsetCoords(base, state.frameOffsetX + p.dxMin, state.frameOffsetY + p.dyMin);
      const meta = document.createElement("div");
      meta.className = "panel-list-meta";
      const title = document.createElement("strong");
      title.textContent = `${p.label} · PA ${p.rotDeg || 0}°`;
      const sub = document.createElement("span");
      sub.className = "mono";
      sub.textContent = coords
        ? `RA ${fmtRaShort(coords.ra)} · Dec ${coords.dec >= 0 ? "+" : ""}${coords.dec.toFixed(2)}°`
        : `ΔX ${p.dxMin >= 0 ? "+" : ""}${p.dxMin.toFixed(0)}′ · ΔY ${p.dyMin >= 0 ? "+" : ""}${p.dyMin.toFixed(0)}′`;
      meta.append(title, sub);

      const actions = document.createElement("div");
      actions.className = "panel-list-actions";
      const btnGo = document.createElement("button");
      btnGo.type = "button";
      btnGo.className = "btn btn-surface btn-sm";
      btnGo.textContent = "GoTo";
      btnGo.addEventListener("click", () => {
        state.selectedPanelId = p.id;
        renderMosaicPanelChips();
        drawFramingDialogCanvas();
        const c = offsetCoords(getBaseFrameCoords(), state.frameOffsetX + p.dxMin, state.frameOffsetY + p.dyMin);
        if (!c) { showToast("Pick a target or connect mount first to GoTo panel.", true); return; }
        $("goto-ra").value = c.ra.toFixed(4);
        $("goto-dec").value = c.dec.toFixed(4);
        sendGoTo(c.ra, c.dec, `${state.targetName || "Mosaic"} ${p.label}`);
      });
      const btnShoot = document.createElement("button");
      btnShoot.type = "button";
      btnShoot.className = "btn btn-primary btn-sm";
      btnShoot.textContent = "Shoot";
      btnShoot.addEventListener("click", async () => {
        if (!state.attached) { showToast("Connect to Seestar first.", true); return; }
        state.selectedPanelId = p.id;
        renderMosaicPanelChips();
        drawFramingDialogCanvas();
        const c = offsetCoords(getBaseFrameCoords(), state.frameOffsetX + p.dxMin, state.frameOffsetY + p.dyMin);
        if (c) {
          $("goto-ra").value = c.ra.toFixed(4);
          $("goto-dec").value = c.dec.toFixed(4);
          await sendGoTo(c.ra, c.dec, `${state.targetName || "Mosaic"} ${p.label}`);
        }
        $("framing-dialog").close();
        triggerExposure(0);
      });
      actions.append(btnGo, btnShoot);
      row.append(meta, actions);
      list.appendChild(row);
    }
  }

  function syncSelectedPanelUI() {
    const p = selectedMosaicPanel();
    const sl = $("panel-rot-slider");
    const out = $("out-panel-rot");
    const ro = $("frame-panel-readout");
    if (p) {
      if (sl) sl.value = String(p.rotDeg || 0);
      if (out) out.textContent = `${p.rotDeg || 0}°`;
      if (ro) ro.textContent = `${p.label}: ΔX ${p.dxMin >= 0 ? "+" : ""}${p.dxMin.toFixed(0)}′ · ΔY ${p.dyMin >= 0 ? "+" : ""}${p.dyMin.toFixed(0)}′ · PA ${p.rotDeg || 0}° (drag panel on canvas)`;
    } else {
      if (ro) ro.textContent = "No mosaic panels — pick a grid or tap + Panel.";
    }
  }

  function updateMosaicSummary() {
    const el = $("frame-mosaic-summary");
    if (!el) return;
    const panels = state.mosaicPanels;
    if (!panels.length || (panels.length === 1 && state.mosaicGrid === "1x1")) {
      el.textContent = `Single frame: 4.6° × 2.6° (276′ × 156′)`;
      return;
    }
    let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
    for (const p of panels) {
      minX = Math.min(minX, p.dxMin - 138);
      maxX = Math.max(maxX, p.dxMin + 138);
      minY = Math.min(minY, p.dyMin - 78);
      maxY = Math.max(maxY, p.dyMin + 78);
    }
    const totW = ((maxX - minX) / 60).toFixed(1);
    const totH = ((maxY - minY) / 60).toFixed(1);
    el.textContent = `${panels.length} panel${panels.length === 1 ? "" : "s"} (Overlap X ${state.frameOverlapPct}% · Y ${state.frameOverlapYPct}%) · Footprint ~${totW}° × ${totH}°`;
  }

  function updateFramingReadouts() {
    const fit = computeFovFit(state.targetArcmin, state.targetMinArcmin, state.frameSensorCam, state.framePaDeg);
    const bar = $("frame-fit-bar");
    const txt = $("frame-fit-text");
    const badge = $("frame-fit-badge");
    if (bar) {
      bar.classList.toggle("is-good", fit.cls === "is-good");
      bar.classList.toggle("is-tight", fit.cls === "is-tight");
    }
    if (txt) txt.textContent = state.targetName ? `${state.targetName}: ${fit.text}` : fit.text;
    if (badge) badge.textContent = fit.badge;
    const offEl = $("frame-offset-readout");
    if (offEl) {
      if (Math.abs(state.frameOffsetX) < 0.2 && Math.abs(state.frameOffsetY) < 0.2) {
        offEl.textContent = "Offset: centered (ΔAz 0.0′, ΔAlt 0.0′)";
      } else {
        offEl.textContent = `Offset: ΔAz ${state.frameOffsetX >= 0 ? "+" : ""}${state.frameOffsetX.toFixed(1)}′, ΔAlt ${state.frameOffsetY >= 0 ? "+" : ""}${state.frameOffsetY.toFixed(1)}′`;
      }
    }
    const majEl = $("frame-maj"), minEl = $("frame-min");
    if (majEl && document.activeElement !== majEl) majEl.value = String(state.targetArcmin || 0);
    if (minEl && document.activeElement !== minEl) minEl.value = String(state.targetMinArcmin || 0);
    syncSelectedPanelUI();
    updateMosaicSummary();
    renderMosaicPanelList();
  }

  function framingMosaicScale(camId, w, h) {
    if (camId === 1) return { pxPerMinX: w / (63 * 60), pxPerMinY: h / (35 * 60) };
    let spanW = 276, spanH = 156;
    if (state.mosaicPanels.length > 1) {
      let maxAbsX = 138, maxAbsY = 78;
      for (const p of state.mosaicPanels) {
        maxAbsX = Math.max(maxAbsX, Math.abs(p.dxMin) + 150);
        maxAbsY = Math.max(maxAbsY, Math.abs(p.dyMin) + 90);
      }
      spanW = Math.max(276, maxAbsX * 2.25);
      spanH = Math.max(156, maxAbsY * 2.25);
    }
    const px = Math.min(w / spanW, h / spanH);
    return { pxPerMinX: px, pxPerMinY: px };
  }

  function drawFramingDialogCanvas() {
    const cv = $("frame-preview-canvas");
    if (!cv) return;
    const ctx = cv.getContext("2d");
    const w = cv.width, h = cv.height;
    const cx = w / 2, cy = h / 2;
    const camId = state.frameSensorCam;
    const night = isNightVision();
    const cs = state.cams[camId];
    const srcImg = cs?.showPrev && cs?.prevImageObj ? cs.prevImageObj : cs?.imageObj;
    const useMosaicScale = state.frameTab === "mosaic";
    const fov = sensorFovArcmin(camId);
    const sc = useMosaicScale ? framingMosaicScale(camId, w, h) : { pxPerMinX: w / fov.w, pxPerMinY: h / fov.h };

    ctx.clearRect(0, 0, w, h);
    if (srcImg) {
      ctx.save();
      ctx.filter = night ? "grayscale(100%) sepia(100%) hue-rotate(-50deg) saturate(420%) brightness(0.7)" : "brightness(0.82)";
      ctx.drawImage(srcImg, 0, 0, w, h);
      ctx.restore();
    } else {
      ctx.fillStyle = night ? "#120303" : "#070c16";
      ctx.fillRect(0, 0, w, h);
      ctx.strokeStyle = night ? "rgba(255,80,80,0.1)" : "rgba(148,163,184,0.12)";
      ctx.lineWidth = 1;
      for (let i = 1; i < 6; i++) {
        ctx.beginPath(); ctx.moveTo((w * i) / 6, 0); ctx.lineTo((w * i) / 6, h); ctx.stroke();
        if (i < 4) { ctx.beginPath(); ctx.moveTo(0, (h * i) / 4); ctx.lineTo(w, (h * i) / 4); ctx.stroke(); }
      }
    }

    // Compass ticks
    ctx.save();
    ctx.fillStyle = night ? "rgba(255,140,140,0.75)" : "rgba(148,163,184,0.78)";
    ctx.font = "700 11px ui-monospace, monospace";
    ctx.textAlign = "center";
    ctx.fillText("N", cx, 14);
    ctx.fillText("S", cx, h - 6);
    ctx.textAlign = "left";
    ctx.fillText("E", 7, cy + 4);
    ctx.textAlign = "right";
    ctx.fillText("W", w - 7, cy + 4);
    ctx.restore();

    const mode = state.overlayMode;
    const paRad = ((state.framePaDeg || 0) * Math.PI) / 180;

    // Composition & reticle overlays matching live preview modes
    ctx.save();
    if (!useMosaicScale && mode === "thirds") {
      ctx.strokeStyle = night ? "rgba(255,90,90,0.38)" : "rgba(148,163,184,0.40)";
      ctx.lineWidth = 1.1;
      ctx.setLineDash([4, 4]);
      ctx.beginPath();
      ctx.moveTo(w / 3, 0); ctx.lineTo(w / 3, h);
      ctx.moveTo((2 * w) / 3, 0); ctx.lineTo((2 * w) / 3, h);
      ctx.moveTo(0, h / 3); ctx.lineTo(w, h / 3);
      ctx.moveTo(0, (2 * h) / 3); ctx.lineTo(w, (2 * h) / 3);
      ctx.stroke();
      ctx.setLineDash([]);
    }
    if (!useMosaicScale && mode === "golden") {
      const g1 = 0.382, g2 = 0.618;
      ctx.strokeStyle = night ? "rgba(255,140,80,0.52)" : "rgba(250,204,21,0.52)";
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.moveTo(w * g1, 0); ctx.lineTo(w * g1, h);
      ctx.moveTo(w * g2, 0); ctx.lineTo(w * g2, h);
      ctx.moveTo(0, h * g1); ctx.lineTo(w, h * g1);
      ctx.moveTo(0, h * g2); ctx.lineTo(w, h * g2);
      ctx.stroke();
    }
    if (!useMosaicScale && (mode === "cross" || mode === "bullseye" || mode === "all")) {
      ctx.strokeStyle = night ? "rgba(255,95,95,0.68)" : "rgba(56,189,248,0.68)";
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      ctx.moveTo(cx - 34, cy); ctx.lineTo(cx - 8, cy);
      ctx.moveTo(cx + 8, cy); ctx.lineTo(cx + 34, cy);
      ctx.moveTo(cx, cy - 34); ctx.lineTo(cx, cy - 8);
      ctx.moveTo(cx, cy + 8); ctx.lineTo(cx, cy + 34);
      ctx.stroke();
      ctx.beginPath(); ctx.arc(cx, cy, 15, 0, Math.PI * 2); ctx.stroke();
    } else {
      // Subtle center reference crosshair
      ctx.strokeStyle = night ? "rgba(255,95,95,0.38)" : "rgba(56,189,248,0.38)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(cx - 12, cy); ctx.lineTo(cx - 4, cy);
      ctx.moveTo(cx + 4, cy); ctx.lineTo(cx + 12, cy);
      ctx.moveTo(cx, cy - 12); ctx.lineTo(cx, cy - 4);
      ctx.moveTo(cx, cy + 4); ctx.lineTo(cx, cy + 12);
      ctx.stroke();
    }
    if (!useMosaicScale && (mode === "bullseye" || mode === "all")) {
      ctx.setLineDash([5, 5]);
      ctx.strokeStyle = night ? "rgba(255,90,90,0.45)" : "rgba(56,189,248,0.45)";
      ctx.beginPath(); ctx.arc(cx, cy, 58, 0, Math.PI * 2); ctx.stroke();
      ctx.beginPath(); ctx.arc(cx, cy, 114, 0, Math.PI * 2); ctx.stroke();
      ctx.setLineDash([]);
    }
    if (!useMosaicScale && mode === "all") {
      ctx.strokeStyle = night ? "rgba(255,90,90,0.22)" : "rgba(148,163,184,0.22)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(w / 3, 0); ctx.lineTo(w / 3, h);
      ctx.moveTo((2 * w) / 3, 0); ctx.lineTo((2 * w) / 3, h);
      ctx.moveTo(0, h / 3); ctx.lineTo(w, h / 3);
      ctx.moveTo(0, (2 * h) / 3); ctx.lineTo(w, (2 * h) / 3);
      ctx.stroke();
    }

    // Target footprint OR always-visible draggable offset reticle!
    const tx = cx + state.frameOffsetX * sc.pxPerMinX;
    const ty = cy - state.frameOffsetY * sc.pxPerMinY;
    if (state.targetArcmin > 0) {
      const maj = state.targetArcmin;
      const min = state.targetMinArcmin > 0 ? state.targetMinArcmin : maj;
      const rx = Math.max(6, (maj * 0.5) * sc.pxPerMinX);
      const ry = Math.max(4, (min * 0.5) * sc.pxPerMinY);
      ctx.save();
      if (Math.abs(tx - cx) > 3 || Math.abs(ty - cy) > 3) {
        ctx.setLineDash([4, 4]);
        ctx.strokeStyle = night ? "rgba(255,140,120,0.65)" : "rgba(250,204,21,0.7)";
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(tx, ty); ctx.stroke();
        ctx.setLineDash([]);
      }
      ctx.translate(tx, ty);
      ctx.rotate(paRad);
      ctx.fillStyle = night ? "rgba(255,80,80,0.18)" : "rgba(52,211,153,0.18)";
      ctx.strokeStyle = night ? "#ff8080" : "#34d399";
      ctx.lineWidth = 2.0;
      ctx.beginPath();
      ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
      ctx.lineWidth = 1;
      ctx.setLineDash([3, 3]);
      ctx.beginPath(); ctx.moveTo(-rx, 0); ctx.lineTo(rx, 0); ctx.moveTo(0, -ry); ctx.lineTo(0, ry); ctx.stroke();
      ctx.setLineDash([]);
      ctx.fillStyle = night ? "#ffaaaa" : "#a7f3d0";
      ctx.font = "700 11px ui-monospace, monospace";
      ctx.textAlign = "center";
      const lbl = `${state.targetName ? `${state.targetName} ` : ""}${maj}′${min !== maj ? `×${min}′` : ""}`;
      ctx.fillText(lbl, 0, -ry - 6);
      ctx.restore();
    } else if (!useMosaicScale) {
      // Draggable diamond reticle even when no target preset is selected
      const hasOff = Math.abs(tx - cx) > 2 || Math.abs(ty - cy) > 2;
      ctx.save();
      if (hasOff) {
        ctx.setLineDash([4, 4]);
        ctx.strokeStyle = night ? "rgba(255,140,120,0.7)" : "rgba(250,204,21,0.72)";
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(tx, ty); ctx.stroke();
        ctx.setLineDash([]);
      }
      ctx.translate(tx, ty);
      ctx.rotate(paRad);
      ctx.strokeStyle = hasOff ? (night ? "#ff9090" : "#facc15") : (night ? "rgba(255,115,115,0.68)" : "rgba(250,204,21,0.65)");
      ctx.lineWidth = hasOff ? 2.2 : 1.5;
      ctx.beginPath();
      ctx.moveTo(0, -10); ctx.lineTo(10, 0); ctx.lineTo(0, 10); ctx.lineTo(-10, 0); ctx.closePath();
      ctx.stroke();
      ctx.restore();
    }

    // Draw arbitrary per-panel mosaic rectangles in Mosaic tab OR when mosaic/all guide selected
    const showPanelsInDialog = useMosaicScale || mode === "mosaic" || (mode === "all" && state.mosaicPanels.length > 1);
    if (showPanelsInDialog && state.mosaicPanels.length > 0) {
      const pw = Math.max(20, 276 * sc.pxPerMinX);
      const ph = Math.max(12, 156 * sc.pxPerMinY);
      for (const p of state.mosaicPanels) {
        const px = cx + p.dxMin * sc.pxPerMinX;
        const py = cy - p.dyMin * sc.pxPerMinY;
        const isSel = p.id === state.selectedPanelId;
        ctx.save();
        ctx.translate(px, py);
        ctx.rotate(((p.rotDeg || 0) * Math.PI) / 180);
        ctx.fillStyle = isSel
          ? (night ? "rgba(255,100,100,0.22)" : "rgba(56,189,248,0.22)")
          : (night ? "rgba(255,80,80,0.10)" : "rgba(56,189,248,0.10)");
        ctx.strokeStyle = isSel
          ? (night ? "#ff9090" : "#facc15")
          : (night ? "rgba(255,110,110,0.85)" : "rgba(56,189,248,0.88)");
        ctx.lineWidth = isSel ? 2.6 : 1.5;
        ctx.fillRect(-pw / 2, -ph / 2, pw, ph);
        ctx.strokeRect(-pw / 2, -ph / 2, pw, ph);
        ctx.fillStyle = isSel ? (night ? "#ffb4b4" : "#fef08a") : (night ? "#ff9999" : "#e0f2fe");
        ctx.font = "700 11px ui-monospace, monospace";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(p.label, 0, 0);
        ctx.restore();
      }
    } else if (camId === 1 && (mode === "telebox" || mode === "all" || mode === "off")) {
      const bw = w * (4.6 / 63), bh = h * (2.6 / 35);
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(paRad);
      ctx.strokeStyle = night ? "#ff6868" : "#facc15";
      ctx.lineWidth = 2;
      ctx.strokeRect(-bw / 2, -bh / 2, bw, bh);
      ctx.fillStyle = night ? "#ff8888" : "#facc15";
      ctx.font = "700 10px ui-monospace, monospace";
      ctx.textAlign = "center";
      ctx.fillText("TELE 4.6°×2.6°", 0, -bh / 2 - 6);
      ctx.restore();
    }

    // Border readout
    ctx.strokeStyle = night ? "rgba(255,95,95,0.5)" : "rgba(56,189,248,0.5)";
    ctx.lineWidth = 1.5;
    ctx.strokeRect(1, 1, w - 2, h - 2);
    ctx.fillStyle = night ? "#ff9999" : "#bae6fd";
    ctx.font = "700 10px ui-monospace, monospace";
    ctx.textAlign = "right";
    ctx.fillText(
      useMosaicScale
        ? `MOSAIC (${state.mosaicPanels.length}p) · OV ${state.frameOverlapPct}%/${state.frameOverlapYPct}%`
        : `${camId === 1 ? "WIDE 63°×35°" : "TELE 276′×156′"} · PA ${state.framePaDeg}°`,
      w - 8, 15
    );
    ctx.restore();
  }

  function setFrameTab(tab) {
    state.frameTab = tab === "mosaic" ? "mosaic" : "comp";
    $("btn-frame-tab-comp")?.setAttribute("aria-pressed", String(state.frameTab === "comp"));
    $("btn-frame-tab-mosaic")?.setAttribute("aria-pressed", String(state.frameTab === "mosaic"));
    if ($("frame-panel-comp")) $("frame-panel-comp").hidden = state.frameTab !== "comp";
    if ($("frame-panel-mosaic")) $("frame-panel-mosaic").hidden = state.frameTab !== "mosaic";
    const hint = $("frame-canvas-hint");
    if (hint) hint.textContent = state.frameTab === "mosaic" ? "Drag any panel to frame" : "Drag target or reticle to offset";
    if (state.frameTab === "mosaic" && state.mosaicPanels.length === 0) buildGridPanels(state.mosaicGrid || "2x1");
    renderMosaicPanelChips();
    updateFramingReadouts();
    drawFramingDialogCanvas();
  }

  function loadTargetIntoFraming(item, openDialog = false) {
    populateFrameTargetSelect();
    state.targetName = item.code || item.name || "";
    state.targetRa = typeof item.ra === "number" ? item.ra : null;
    state.targetDec = typeof item.dec === "number" ? item.dec : null;
    state.targetArcmin = Number(item.maj || 0);
    state.targetMinArcmin = Number(item.min || item.maj || 0);
    state.targetCatalogPa = Number(item.pa || 0);
    state.framePaDeg = state.targetCatalogPa;
    state.frameOffsetX = 0;
    state.frameOffsetY = 0;
    if (state.targetRa != null && $("goto-ra")) $("goto-ra").value = state.targetRa.toFixed(4);
    if (state.targetDec != null && $("goto-dec")) $("goto-dec").value = state.targetDec.toFixed(4);
    if ($("frame-target-size")) $("frame-target-size").value = item.code || "0";
    if ($("frame-pa")) $("frame-pa").value = String(state.framePaDeg);
    if ($("out-frame-pa")) $("out-frame-pa").textContent = `${state.framePaDeg}°`;
    if (state.overlayMode === "off") {
      state.overlayMode = "thirds";
      for (const b of document.querySelectorAll("[data-overlay-mode]")) b.setAttribute("aria-pressed", String(b.dataset.overlayMode === "thirds"));
    }
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1);
    if (openDialog) {
      refreshFrameClearance();
      setFrameTab(state.frameTab);
      $("framing-dialog").showModal();
    }
    drawFramingDialogCanvas();
  }

  function refreshFrameClearance() {
    const tel = state.latestStatus?.telescope;
    const el = $("frame-pointing");
    if (!el) return;
    if (!tel?.connected) { el.textContent = "--"; return; }
    const alt = Number(tel.alt || 0);
    const label = alt >= 30 ? "Good" : alt >= 15 ? "Fair" : "Low ⚠";
    el.textContent = `${alt.toFixed(0)}° (${label})`;
  }

  $("btn-frame-tab-comp")?.addEventListener("click", () => setFrameTab("comp"));
  $("btn-frame-tab-mosaic")?.addEventListener("click", () => setFrameTab("mosaic"));
  $("btn-quick-frame").addEventListener("click", () => {
    populateFrameTargetSelect();
    refreshFrameClearance();
    if (!state.mosaicPanels.length) buildGridPanels(state.mosaicGrid || "1x1");
    setFrameTab(state.frameTab);
    $("framing-dialog").showModal();
    drawFramingDialogCanvas();
  });
  $("btn-dlg-toggle-stretch").addEventListener("click", () => {
    $("framing-dialog").close();
    $("stretch-drawer").open = true;
    $("stretch-drawer").scrollIntoView({ behavior: "smooth", block: "nearest" });
  });
  $("btn-frame-sky").addEventListener("click", () => { $("framing-dialog").close(); launchSkyApp(); });
  $("btn-frame-goto")?.addEventListener("click", () => {
    const base = getBaseFrameCoords();
    const selP = state.frameTab === "mosaic" ? selectedMosaicPanel() : null;
    const dx = state.frameOffsetX + (selP ? selP.dxMin : 0);
    const dy = state.frameOffsetY + (selP ? selP.dyMin : 0);
    const c = offsetCoords(base, dx, dy);
    if (!c) { showToast("Select a target or connect mount first to GoTo frame.", true); return; }
    $("goto-ra").value = c.ra.toFixed(4);
    $("goto-dec").value = c.dec.toFixed(4);
    const lbl = selP ? `${state.targetName || "Frame"} ${selP.label}` : (state.targetName || "Framed target");
    sendGoTo(c.ra, c.dec, lbl);
  });

  // Interactive Drag: rotation-aware panel hit-test in Mosaic tab, OR target/reticle offset in Single Frame tab!
  let frameDrag = false;
  let frameDragMode = "target";
  let frameDragStart = null;
  const fpc = $("frame-preview-canvas");
  if (fpc) {
    fpc.addEventListener("pointerdown", (ev) => {
      const r = fpc.getBoundingClientRect();
      const useMos = state.frameTab === "mosaic";
      const sc = useMos ? framingMosaicScale(state.frameSensorCam, fpc.width, fpc.height) : { pxPerMinX: fpc.width / sensorFovArcmin(state.frameSensorCam).w, pxPerMinY: fpc.height / sensorFovArcmin(state.frameSensorCam).h };
      const mx = ((ev.clientX - r.left) / r.width) * fpc.width;
      const my = ((ev.clientY - r.top) / r.height) * fpc.height;
      const cx = fpc.width / 2, cy = fpc.height / 2;

      if (useMos && state.mosaicPanels.length > 0) {
        let hit = null;
        let bestDist = 1e9;
        const hw = Math.max(16, 138 * sc.pxPerMinX);
        const hh = Math.max(12, 78 * sc.pxPerMinY);
        for (const p of state.mosaicPanels) {
          const px = cx + p.dxMin * sc.pxPerMinX;
          const py = cy - p.dyMin * sc.pxPerMinY;
          const ang = -((p.rotDeg || 0) * Math.PI) / 180;
          const dx = mx - px, dy = my - py;
          const rx = dx * Math.cos(ang) - dy * Math.sin(ang);
          const ry = dx * Math.sin(ang) + dy * Math.cos(ang);
          const d = Math.hypot(dx, dy);
          if (Math.abs(rx) <= hw + 10 && Math.abs(ry) <= hh + 10 && d < bestDist) {
            bestDist = d;
            hit = p;
          }
        }
        if (hit) {
          state.selectedPanelId = hit.id;
          frameDragMode = "panel";
          frameDragStart = { x: ev.clientX, y: ev.clientY, ox: hit.dxMin, oy: hit.dyMin, panelId: hit.id, sc };
          renderMosaicPanelChips();
          drawFramingDialogCanvas();
        } else {
          frameDragMode = "target";
          frameDragStart = { x: ev.clientX, y: ev.clientY, ox: state.frameOffsetX, oy: state.frameOffsetY, sc };
        }
      } else {
        frameDragMode = "target";
        frameDragStart = { x: ev.clientX, y: ev.clientY, ox: state.frameOffsetX, oy: state.frameOffsetY, sc };
      }
      frameDrag = true;
      try { fpc.setPointerCapture(ev.pointerId); } catch {}
    });
    fpc.addEventListener("pointermove", (ev) => {
      if (!frameDrag || !frameDragStart) return;
      const r = fpc.getBoundingClientRect();
      const sc = frameDragStart.sc;
      const dxPx = ((ev.clientX - frameDragStart.x) / r.width) * fpc.width;
      const dyPx = ((ev.clientY - frameDragStart.y) / r.height) * fpc.height;
      const dxMin = dxPx / sc.pxPerMinX;
      const dyMin = -dyPx / sc.pxPerMinY;
      if (frameDragMode === "panel") {
        const p = state.mosaicPanels.find((it) => it.id === frameDragStart.panelId);
        if (p) {
          p.dxMin = Math.max(-900, Math.min(900, frameDragStart.ox + dxMin));
          p.dyMin = Math.max(-900, Math.min(900, frameDragStart.oy + dyMin));
          state.mosaicCustomLayout = true;
        }
      } else {
        state.frameOffsetX = Math.max(-600, Math.min(600, frameDragStart.ox + dxMin));
        state.frameOffsetY = Math.max(-600, Math.min(600, frameDragStart.oy + dyMin));
      }
      updateFramingReadouts();
      drawFramingDialogCanvas();
      drawPreviewCanvas(0); drawPreviewCanvas(1);
    });
    const endDrag = () => { frameDrag = false; frameDragStart = null; };
    fpc.addEventListener("pointerup", endDrag);
    fpc.addEventListener("pointercancel", endDrag);
  }

  for (const btn of document.querySelectorAll("[data-overlay-mode]")) {
    btn.addEventListener("click", () => {
      state.overlayMode = btn.dataset.overlayMode;
      for (const b of document.querySelectorAll("[data-overlay-mode]")) b.setAttribute("aria-pressed", String(b === btn));
      if (state.overlayMode === "mosaic") {
        if (state.mosaicPanels.length <= 1) {
          state.mosaicGrid = state.mosaicGrid === "1x1" ? "2x1" : state.mosaicGrid;
          if ($("frame-mosaic-grid")) $("frame-mosaic-grid").value = state.mosaicGrid;
          buildGridPanels(state.mosaicGrid);
        }
        setFrameTab("mosaic");
      }
      drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
    });
  }
  $("frame-mosaic-grid")?.addEventListener("change", (e) => {
    state.mosaicGrid = e.target.value;
    buildGridPanels(state.mosaicGrid);
    if (state.mosaicGrid !== "1x1" && state.overlayMode === "off") {
      state.overlayMode = "mosaic";
      for (const b of document.querySelectorAll("[data-overlay-mode]")) b.setAttribute("aria-pressed", String(b.dataset.overlayMode === "mosaic"));
    }
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("btn-mos-add-panel")?.addEventListener("click", () => {
    const base = selectedMosaicPanel() || { dxMin: 0, dyMin: 0, rotDeg: state.framePaDeg || 0 };
    const id = `p_${state.mosaicPanelSeq}`;
    const label = `P${state.mosaicPanelSeq++}`;
    const ovX = (state.frameOverlapPct ?? 20) / 100;
    state.mosaicPanels.push({
      id, label,
      dxMin: Number((base.dxMin + 276 * (1 - ovX) * 0.65).toFixed(1)),
      dyMin: Number((base.dyMin + 40).toFixed(1)),
      rotDeg: base.rotDeg || 0,
    });
    state.selectedPanelId = id;
    state.mosaicCustomLayout = true;
    if (state.overlayMode === "off") state.overlayMode = "mosaic";
    renderMosaicPanelChips();
    updateFramingReadouts();
    drawFramingDialogCanvas(); drawPreviewCanvas(0); drawPreviewCanvas(1);
  });
  $("btn-mos-del-panel")?.addEventListener("click", () => {
    if (state.mosaicPanels.length <= 1) { showToast("Keep at least 1 panel."); return; }
    state.mosaicPanels = state.mosaicPanels.filter((p) => p.id !== state.selectedPanelId);
    state.selectedPanelId = state.mosaicPanels[0]?.id || null;
    state.mosaicCustomLayout = true;
    renderMosaicPanelChips();
    updateFramingReadouts();
    drawFramingDialogCanvas(); drawPreviewCanvas(0); drawPreviewCanvas(1);
  });
  $("btn-mos-reset-grid")?.addEventListener("click", () => {
    buildGridPanels(state.mosaicGrid || "2x1");
    updateFramingReadouts();
    drawFramingDialogCanvas(); drawPreviewCanvas(0); drawPreviewCanvas(1);
  });
  $("panel-rot-slider")?.addEventListener("input", (e) => {
    const p = selectedMosaicPanel();
    if (!p) return;
    p.rotDeg = Number(e.target.value || 0);
    state.mosaicCustomLayout = true;
    syncSelectedPanelUI();
    renderMosaicPanelList();
    drawFramingDialogCanvas(); drawPreviewCanvas(0); drawPreviewCanvas(1);
  });
  $("frame-overlap")?.addEventListener("input", (e) => {
    state.frameOverlapPct = Number(e.target.value);
    $("out-frame-overlap").textContent = `${state.frameOverlapPct}%`;
    if (state.mosaicCustomLayout) {
      showToast("Custom panel layout kept — tap Reset Grid to apply overlap.");
    } else if (state.mosaicGrid !== "1x1") {
      buildGridPanels(state.mosaicGrid);
    }
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("frame-overlap-y")?.addEventListener("input", (e) => {
    state.frameOverlapYPct = Number(e.target.value);
    if ($("out-frame-overlap-y")) $("out-frame-overlap-y").textContent = `${state.frameOverlapYPct}%`;
    if (state.mosaicCustomLayout) {
      showToast("Custom panel layout kept — tap Reset Grid to apply overlap.");
    } else if (state.mosaicGrid !== "1x1") {
      buildGridPanels(state.mosaicGrid);
    }
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("frame-sensor-cam")?.addEventListener("change", (e) => {
    state.frameSensorCam = Number(e.target.value) === 1 ? 1 : 0;
    updateFramingReadouts();
    drawFramingDialogCanvas();
  });
  $("frame-target-size")?.addEventListener("change", (e) => {
    const val = e.target.value;
    if (val === "0") {
      state.targetName = ""; state.targetRa = null; state.targetDec = null;
      state.targetArcmin = 0; state.targetMinArcmin = 0; state.targetCatalogPa = 0;
    } else {
      const hit = CATALOG.find((it) => it.code === val);
      if (hit) {
        state.targetName = hit.code;
        state.targetRa = hit.ra;
        state.targetDec = hit.dec;
        state.targetArcmin = hit.maj;
        state.targetMinArcmin = hit.min || hit.maj;
        state.targetCatalogPa = hit.pa || 0;
        state.framePaDeg = state.targetCatalogPa;
        if ($("goto-ra")) $("goto-ra").value = hit.ra.toFixed(4);
        if ($("goto-dec")) $("goto-dec").value = hit.dec.toFixed(4);
        if ($("frame-pa")) $("frame-pa").value = String(state.framePaDeg);
        if ($("out-frame-pa")) $("out-frame-pa").textContent = `${state.framePaDeg}°`;
      }
    }
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("frame-maj")?.addEventListener("input", (e) => {
    state.targetArcmin = Math.max(0, Number(e.target.value || 0));
    if (state.targetMinArcmin <= 0 || state.targetMinArcmin > state.targetArcmin) state.targetMinArcmin = state.targetArcmin;
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("frame-min")?.addEventListener("input", (e) => {
    state.targetMinArcmin = Math.max(0, Number(e.target.value || 0));
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("btn-frame-auto-pa")?.addEventListener("click", () => {
    state.framePaDeg = state.targetCatalogPa || 0;
    if ($("frame-pa")) $("frame-pa").value = String(state.framePaDeg);
    if ($("out-frame-pa")) $("out-frame-pa").textContent = `${state.framePaDeg}°`;
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("btn-frame-reset-offset")?.addEventListener("click", () => {
    state.frameOffsetX = 0; state.frameOffsetY = 0;
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("frame-pa")?.addEventListener("input", (e) => {
    state.framePaDeg = Number(e.target.value || 0);
    $("out-frame-pa").textContent = `${state.framePaDeg}°`;
    updateFramingReadouts();
    drawPreviewCanvas(0); drawPreviewCanvas(1); drawFramingDialogCanvas();
  });
  $("opt-tap-frame")?.addEventListener("change", (e) => {
    state.tapFrameEnabled = !!e.target.checked;
    if (!state.tapFrameEnabled) {
      state.frameMarker = null;
      $("frame-marker-bar").hidden = true;
      drawPreviewCanvas(0); drawPreviewCanvas(1);
    } else {
      showToast("Tap anywhere on Wide or Tele preview to place a framing marker.");
    }
  });
  for (const id of [0, 1]) {
    $(`preview-canvas-${id}`)?.addEventListener("click", (ev) => {
      if (!state.tapFrameEnabled) return;
      const cv = ev.currentTarget;
      const r = cv.getBoundingClientRect();
      const nx = Math.max(0, Math.min(1, (ev.clientX - r.left) / r.width));
      const ny = Math.max(0, Math.min(1, (ev.clientY - r.top) / r.height));
      const fovW = id === 1 ? 63.0 : 4.6;
      const fovH = id === 1 ? 35.0 : 2.6;
      const dAz = (nx - 0.5) * fovW;
      const dAlt = (0.5 - ny) * fovH;
      state.frameMarker = { cam: id, nx, ny, dAz, dAlt };
      const bar = $("frame-marker-bar");
      $("frame-marker-readout").textContent = `ΔAz ${dAz >= 0 ? "+" : ""}${dAz.toFixed(1)}° · ΔAlt ${dAlt >= 0 ? "+" : ""}${dAlt.toFixed(1)}°`;
      bar.hidden = false;
      drawPreviewCanvas(0); drawPreviewCanvas(1);
    });
  }
  $("btn-clear-marker")?.addEventListener("click", () => {
    state.frameMarker = null;
    $("frame-marker-bar").hidden = true;
    drawPreviewCanvas(0); drawPreviewCanvas(1);
  });
  $("btn-nudge-marker")?.addEventListener("click", async () => {
    const m = state.frameMarker;
    if (!m) return;
    if (!state.attached) { showToast("Connect to Seestar first to nudge mount.", true); return; }
    try {
      const rateAz = Math.sign(m.dAz) * Math.min(4.0, Math.max(0.25, Math.abs(m.dAz) / 2.0));
      const rateAlt = Math.sign(m.dAlt) * Math.min(4.0, Math.max(0.25, Math.abs(m.dAlt) / 2.0));
      if (Math.abs(m.dAz) > 0.1) {
        await apiPost("/api/telescope/moveaxis", { axis: 0, rate: Number(rateAz.toFixed(2)) });
        setTimeout(() => apiPost("/api/telescope/moveaxis", { axis: 0, rate: 0 }).catch(() => {}), 850);
      }
      if (Math.abs(m.dAlt) > 0.1) {
        await apiPost("/api/telescope/moveaxis", { axis: 1, rate: Number(rateAlt.toFixed(2)) });
        setTimeout(() => apiPost("/api/telescope/moveaxis", { axis: 1, rate: 0 }).catch(() => {}), 850);
      }
      showToast(`Nudging toward marker (ΔAz ${m.dAz.toFixed(1)}°, ΔAlt ${m.dAlt.toFixed(1)}°)`);
    } catch (e) { showToast(e.message, true); }
  });
  let nudgeStopTimer = null;
  for (const pad of document.querySelectorAll(".frame-pad[data-axis]")) {
    pad.addEventListener("click", async () => {
      if (!state.attached) { showToast("Connect to Seestar first to nudge mount.", true); return; }
      const axis = Number(pad.dataset.axis);
      const rate = Number($("frame-slew-rate").value || 0.5) * Number(pad.dataset.sign);
      try {
        clearTimeout(nudgeStopTimer);
        await apiPost("/api/telescope/moveaxis", { axis, rate });
        nudgeStopTimer = setTimeout(() => {
          apiPost("/api/telescope/moveaxis", { axis, rate: 0 }).catch(() => {});
        }, 600);
        schedulePoll(200);
      } catch (err) { showToast(err.message, true); }
    });
  }
  $("btn-frame-stop").addEventListener("click", () => {
    clearTimeout(nudgeStopTimer);
    if (!state.attached) { showToast("Connect to Seestar first.", true); return; }
    apiPost("/api/telescope/abort").catch(() => {});
  });

  // ---- Camera Layout & Preview ----
  function setViewMode(mode) {
    state.viewMode = mode === "tele" || mode === "wide" ? mode : "dual";
    const isDual = state.viewMode === "dual";
    if (state.viewMode === "tele") setActiveCamera(0);
    if (state.viewMode === "wide") setActiveCamera(1);
    const grid = $("preview-grid");
    grid.classList.toggle("is-dual", isDual);
    grid.classList.toggle("is-single", !isDual);
    $("btn-mode-dual").setAttribute("aria-pressed", String(isDual));
    $("btn-mode-tele").setAttribute("aria-pressed", String(state.viewMode === "tele"));
    $("btn-mode-wide").setAttribute("aria-pressed", String(state.viewMode === "wide"));
    try { localStorage.setItem("s30pro-view-mode", state.viewMode); } catch {}
  }

  function setActiveCamera(camNum) {
    const id = Number(camNum) === 1 ? 1 : 0;
    state.active.camera = id;
    $("cam-pane-0").classList.toggle("is-active", id === 0);
    $("cam-pane-1").classList.toggle("is-active", id === 1);
    apiPost("/api/active", { camera: id }).catch(() => {});
    syncActiveStfPanel();
  }

  $("btn-mode-dual").addEventListener("click", () => setViewMode("dual"));
  $("btn-mode-tele").addEventListener("click", () => setViewMode("tele"));
  $("btn-mode-wide").addEventListener("click", () => setViewMode("wide"));
  for (const pane of document.querySelectorAll(".cam-pane[data-cam]")) {
    pane.addEventListener("click", (e) => {
      if (e.target.closest("button, a, input, select")) return;
      setActiveCamera(Number(pane.dataset.cam));
    });
  }

  function syncActiveStfPanel() {
    const id = state.active.camera;
    const cs = state.cams[id];
    const lbl = id === 1 ? "Wide" : "Tele";
    syncStfInputs(cs.stf);
    if (cs.stats) {
      drawHistogram(cs.stats.histogram);
      $("drawer-summary-stats").textContent = `${lbl} · Med ${cs.stats.median}`;
    } else {
      drawHistogram([]);
      $("drawer-summary-stats").textContent = lbl;
    }
    if (cs.meta) {
      const bay = cs.meta.bayerPattern ? ` · ${cs.meta.bayerPattern}` : "";
      $("cam-fmt").textContent = `${cs.meta.sourceFormat}${bay}`;
    }
  }

  function syncStfInputs(stf) {
    $("stf-black").value = stf.black; $("stf-mid").value = stf.mid; $("stf-white").value = stf.white;
    $("out-black").textContent = stf.black.toFixed(2);
    $("out-mid").textContent = stf.mid.toFixed(2);
    $("out-white").textContent = stf.white.toFixed(2);
  }

  function formatFocusBadge(f) {
    if (!f) return "";
    if (typeof f.hfd === "number" && Number.isFinite(f.hfd)) return `HFD ${f.hfd.toFixed(1)} · ${f.starCount || 0}★`;
    if (typeof f.sharpness === "number" && f.sharpness > 1) return `Sharp ${Math.round(f.sharpness)}`;
    return "";
  }

  async function pullFrame(camNum, forceRefresh = false) {
    if (!state.attached) return;
    const id = Number(camNum);
    const cs = state.cams[id];
    const mySeq = ++cs.pullSeq;
    try {
      const statsRes = await apiGet(`/api/camera/stats?cam=${id}&refresh=${forceRefresh ? 1 : 0}`);
      if (mySeq !== cs.pullSeq) return;
      if (statsRes?.empty) return;
      cs.stats = statsRes.stats;
      cs.meta = statsRes.meta;
      if (cs.meta?.frameSeq) cs.shownFrameSeq = Math.max(cs.shownFrameSeq, cs.meta.frameSeq);
      const badge = $(`cam-metrics-${id}`);
      const txt = formatFocusBadge(cs.stats?.focus);
      badge.textContent = txt;
      badge.hidden = !txt;
      $(`btn-save-fits-${id}`).href = `/api/camera/image.fits?cam=${id}&t=${Date.now()}`;
      cs.autoStf = { black: cs.stats.autoBlack, mid: cs.stats.autoMid, white: cs.stats.autoWhite };
      cs.stf = { ...cs.autoStf };
      if (id === state.active.camera) syncActiveStfPanel();
      await loadPreviewPng(id, cs.stf, true);
    } catch (err) {
      if (mySeq === cs.pullSeq) showToast(`${id === 1 ? "Wide" : "Tele"}: ${err.message}`, true);
    }
  }

  function loadPreviewPng(camNum, stf, isNewFrame = false) {
    const id = Number(camNum);
    const cs = state.cams[id];
    const useStack = cs.viewStack && cs.stack.hasStack;
    const ep = useStack ? "stack.png" : "image.png";
    return new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => {
        if (isNewFrame && !useStack && cs.imageObj && cs.imageObj !== img) {
          cs.prevImageObj = cs.imageObj;
          $(`btn-blink-${id}`).hidden = false;
        }
        cs.imageObj = img;
        cs.showPrev = false;
        $(`btn-blink-${id}`).setAttribute("aria-pressed", "false");
        cs.frameLoaded = true;
        $(`preview-empty-${id}`).hidden = true;
        drawPreviewCanvas(id);
        resolve();
      };
      img.onerror = () => reject(new Error(`Could not decode camera ${id} PNG`));
      img.src = `/api/camera/${ep}?cam=${id}&black=${stf.black}&mid=${stf.mid}&white=${stf.white}&t=${Date.now()}`;
    });
  }

  function drawPreviewCanvas(camNum) {
    const id = Number(camNum);
    const canvas = $(`preview-canvas-${id}`);
    const cs = state.cams[id];
    const srcImg = cs?.showPrev && cs?.prevImageObj ? cs.prevImageObj : cs?.imageObj;
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    const w = canvas.width, h = canvas.height;
    ctx.clearRect(0, 0, w, h);
    if (srcImg) {
      ctx.filter = isNightVision() ? "grayscale(100%) sepia(100%) hue-rotate(-50deg) saturate(420%) brightness(0.75)" : "none";
      ctx.drawImage(srcImg, 0, 0, w, h);
      ctx.filter = "none";
    }

    if (cs.showPrev && cs.prevImageObj) {
      ctx.save();
      ctx.fillStyle = "rgba(245, 158, 11, 0.9)";
      ctx.font = "700 18px ui-monospace, monospace";
      ctx.fillText("PREV FRAME", 18, h - 54);
      ctx.restore();
    }

    const mode = state.overlayMode;
    const cx = w / 2, cy = h / 2;
    const night = isNightVision();
    const paRad = ((state.framePaDeg || 0) * Math.PI) / 180;
    const showTeleBox = (mode === "telebox" || mode === "all") && id === 1;
    const showMosaic = (mode === "mosaic" || mode === "all") && (state.mosaicGrid !== "1x1" || state.mosaicPanels.length > 1);
    const showCross = mode === "cross" || mode === "bullseye" || mode === "all";
    const showBullseye = mode === "bullseye";
    const showThirds = mode === "thirds";
    const showGolden = mode === "golden";
    const targetMin = Number(state.targetArcmin || 0);

    if (mode !== "off" || targetMin > 0 || state.frameMarker?.cam === id) {
      ctx.save();
      ctx.strokeStyle = night ? "rgba(255,80,80,0.7)" : "rgba(56,189,248,0.72)";
      ctx.lineWidth = 1.6;
      if (showCross) {
        ctx.beginPath();
        ctx.moveTo(cx - 56, cy); ctx.lineTo(cx - 12, cy);
        ctx.moveTo(cx + 12, cy); ctx.lineTo(cx + 56, cy);
        ctx.moveTo(cx, cy - 56); ctx.lineTo(cx, cy - 12);
        ctx.moveTo(cx, cy + 12); ctx.lineTo(cx, cy + 56);
        ctx.stroke();
        ctx.beginPath(); ctx.arc(cx, cy, 24, 0, Math.PI * 2); ctx.stroke();
      }
      if (showBullseye) {
        ctx.setLineDash([6, 6]);
        ctx.strokeStyle = night ? "rgba(255,80,80,0.44)" : "rgba(56,189,248,0.44)";
        ctx.beginPath(); ctx.arc(cx, cy, 90, 0, Math.PI * 2); ctx.stroke();
        ctx.beginPath(); ctx.arc(cx, cy, 175, 0, Math.PI * 2); ctx.stroke();
        ctx.setLineDash([]);
      }
      if (showThirds) {
        ctx.strokeStyle = night ? "rgba(255,80,80,0.38)" : "rgba(148,163,184,0.44)";
        ctx.lineWidth = 1.3;
        ctx.beginPath();
        ctx.moveTo(w / 3, 0); ctx.lineTo(w / 3, h);
        ctx.moveTo((2 * w) / 3, 0); ctx.lineTo((2 * w) / 3, h);
        ctx.moveTo(0, h / 3); ctx.lineTo(w, h / 3);
        ctx.moveTo(0, (2 * h) / 3); ctx.lineTo(w, (2 * h) / 3);
        ctx.stroke();
      }
      if (showGolden) {
        const g1 = 0.382, g2 = 0.618;
        ctx.strokeStyle = night ? "rgba(255,140,80,0.46)" : "rgba(250,204,21,0.46)";
        ctx.lineWidth = 1.3;
        ctx.beginPath();
        ctx.moveTo(w * g1, 0); ctx.lineTo(w * g1, h);
        ctx.moveTo(w * g2, 0); ctx.lineTo(w * g2, h);
        ctx.moveTo(0, h * g1); ctx.lineTo(w, h * g1);
        ctx.moveTo(0, h * g2); ctx.lineTo(w, h * g2);
        ctx.stroke();
      }
      if (showTeleBox) {
        // Exact Telephoto (4.6°×2.6°) inside Wide-Angle (63°×35°), rotated by PA
        const bw = w * (4.6 / 63);
        const bh = h * (2.6 / 35);
        ctx.save();
        ctx.translate(cx, cy);
        ctx.rotate(paRad);
        ctx.strokeStyle = night ? "#ff6868" : "#facc15";
        ctx.lineWidth = 2.2;
        ctx.strokeRect(-bw / 2, -bh / 2, bw, bh);
        // Subtle corner ticks for visibility
        const tk = 10;
        ctx.lineWidth = 3;
        ctx.beginPath();
        ctx.moveTo(-bw / 2 - 4, -bh / 2 - 4 + tk); ctx.lineTo(-bw / 2 - 4, -bh / 2 - 4); ctx.lineTo(-bw / 2 - 4 + tk, -bh / 2 - 4);
        ctx.moveTo(bw / 2 + 4 - tk, -bh / 2 - 4); ctx.lineTo(bw / 2 + 4, -bh / 2 - 4); ctx.lineTo(bw / 2 + 4, -bh / 2 - 4 + tk);
        ctx.moveTo(-bw / 2 - 4, bh / 2 + 4 - tk); ctx.lineTo(-bw / 2 - 4, bh / 2 + 4); ctx.lineTo(-bw / 2 - 4 + tk, bh / 2 + 4);
        ctx.moveTo(bw / 2 + 4 - tk, bh / 2 + 4); ctx.lineTo(bw / 2 + 4, bh / 2 + 4); ctx.lineTo(bw / 2 + 4, bh / 2 + 4 - tk);
        ctx.stroke();
        ctx.fillStyle = night ? "#ff8888" : "#facc15";
        ctx.font = "700 13px ui-monospace, monospace";
        ctx.textAlign = "center";
        ctx.fillText(`TELE 4.6°×2.6°${state.framePaDeg ? ` (${state.framePaDeg}°)` : ""}`, 0, -bh / 2 - 10);
        ctx.restore();
      }
      if (showMosaic) {
        if (!state.mosaicPanels.length) buildGridPanels(state.mosaicGrid || "2x1");
        const sc = framingMosaicScale(id, w, h);
        const pw = Math.max(20, 276 * sc.pxPerMinX);
        const ph = Math.max(12, 156 * sc.pxPerMinY);
        ctx.save();
        ctx.font = "700 12px ui-monospace, monospace";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        for (const p of state.mosaicPanels) {
          const px = cx + p.dxMin * sc.pxPerMinX;
          const py = cy - p.dyMin * sc.pxPerMinY;
          const isSel = p.id === state.selectedPanelId;
          ctx.save();
          ctx.translate(px, py);
          ctx.rotate(((p.rotDeg || 0) * Math.PI) / 180);
          ctx.fillStyle = isSel
            ? (night ? "rgba(255,100,100,0.16)" : "rgba(250,204,21,0.12)")
            : (night ? "rgba(255,80,80,0.06)" : "rgba(56,189,248,0.08)");
          ctx.strokeStyle = isSel
            ? (night ? "#ff9090" : "#facc15")
            : (night ? "rgba(255,110,110,0.85)" : "rgba(56,189,248,0.88)");
          ctx.lineWidth = isSel ? 2.4 : 1.6;
          ctx.fillRect(-pw / 2, -ph / 2, pw, ph);
          ctx.strokeRect(-pw / 2, -ph / 2, pw, ph);
          ctx.fillStyle = isSel ? (night ? "#ffb4b4" : "#fef08a") : (night ? "rgba(255,130,130,0.9)" : "rgba(186,230,253,0.92)");
          if (pw > 28 && ph > 18) ctx.fillText(p.label, 0, 0);
          ctx.restore();
        }
        ctx.restore();
      }
      if (targetMin > 0) {
        const maj = targetMin;
        const min = state.targetMinArcmin > 0 ? state.targetMinArcmin : maj;
        const fovMinW = id === 1 ? 63 * 60 : 4.6 * 60;
        const fovMinH = id === 1 ? 35 * 60 : 2.6 * 60;
        const tx = cx + (state.frameOffsetX / fovMinW) * w;
        const ty = cy - (state.frameOffsetY / fovMinH) * h;
        const rx = Math.max(7, (maj * 0.5 / fovMinW) * w);
        const ry = Math.max(4, (min * 0.5 / fovMinH) * h);
        ctx.save();
        if (Math.abs(tx - cx) > 3 || Math.abs(ty - cy) > 3) {
          ctx.setLineDash([4, 4]);
          ctx.strokeStyle = night ? "rgba(255,140,120,0.65)" : "rgba(250,204,21,0.65)";
          ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(tx, ty); ctx.stroke();
          ctx.setLineDash([]);
        }
        ctx.translate(tx, ty);
        ctx.rotate(paRad);
        ctx.setLineDash([7, 5]);
        ctx.fillStyle = night ? "rgba(255,80,80,0.10)" : "rgba(52,211,153,0.10)";
        ctx.strokeStyle = night ? "rgba(255,140,120,0.85)" : "rgba(52,211,153,0.88)";
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.setLineDash([]);
        ctx.fillStyle = night ? "#ff9999" : "#6ee7b7";
        ctx.font = "700 12px ui-monospace, monospace";
        ctx.textAlign = "center";
        const tLbl = `${state.targetName ? `${state.targetName} ` : ""}${maj}′${min !== maj ? `×${min}′` : ""}`;
        ctx.fillText(tLbl, 0, ry + 14);
        ctx.restore();
      }
      if (state.frameMarker && state.frameMarker.cam === id) {
        const mx = state.frameMarker.nx * w;
        const my = state.frameMarker.ny * h;
        ctx.save();
        ctx.setLineDash([4, 4]);
        ctx.strokeStyle = night ? "#ff8080" : "#38bdf8";
        ctx.lineWidth = 1.6;
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(mx, my); ctx.stroke();
        ctx.setLineDash([]);
        ctx.beginPath(); ctx.arc(mx, my, 12, 0, Math.PI * 2); ctx.stroke();
        ctx.beginPath();
        ctx.moveTo(mx - 18, my); ctx.lineTo(mx + 18, my);
        ctx.moveTo(mx, my - 18); ctx.lineTo(mx, my + 18);
        ctx.stroke();
        ctx.fillStyle = night ? "#ff9999" : "#bae6fd";
        ctx.font = "700 12px ui-monospace, monospace";
        ctx.textAlign = "center";
        ctx.fillText(`Δ${state.frameMarker.dAz.toFixed(1)}°, ${state.frameMarker.dAlt.toFixed(1)}°`, mx, my - 22);
        ctx.restore();
      }
      ctx.restore();
    }
  }

  for (const btn of document.querySelectorAll("[data-blink-cam]")) {
    btn.addEventListener("click", () => {
      const id = Number(btn.dataset.blinkCam);
      const cs = state.cams[id];
      if (!cs.prevImageObj) return;
      cs.showPrev = !cs.showPrev;
      btn.setAttribute("aria-pressed", String(cs.showPrev));
      drawPreviewCanvas(id);
    });
  }

  for (const btn of document.querySelectorAll("[data-png-cam]")) {
    btn.addEventListener("click", () => {
      const id = Number(btn.dataset.pngCam);
      const cs = state.cams[id];
      if (!cs.frameLoaded) { showToast("Capture a frame first.", true); return; }
      const ch = id === 1 ? "wide" : "tele";
      const fileName = `seestar_s30pro_${ch}${cs.viewStack ? "_stack" : ""}_${Date.now()}.png`;
      const dataUrl = $(`preview-canvas-${id}`).toDataURL("image/png");
      if (window.AndroidBridge?.saveDataUrl) { window.AndroidBridge.saveDataUrl(dataUrl, fileName); return; }
      const a = document.createElement("a"); a.href = dataUrl; a.download = fileName; a.click();
    });
  }

  function drawHistogram(hist) {
    const canvas = $("hist-canvas");
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    if (!hist?.length) return;
    const maxLog = Math.max(1, Math.log10(Math.max(...hist) + 1));
    const barW = canvas.width / hist.length;
    ctx.fillStyle = isNightVision() ? "#ff4545" : "#38bdf8";
    hist.forEach((c, i) => {
      const h = (Math.log10(c + 1) / maxLog) * (canvas.height - 4);
      ctx.fillRect(i * barW, canvas.height - h, Math.max(1, barW - 0.5), h);
    });
  }

  function onStfSlide() {
    let b = Number($("stf-black").value), m = Number($("stf-mid").value), w = Number($("stf-white").value);
    if (w <= b + 0.05) w = Math.min(1.0, b + 0.05);
    const id = state.active.camera;
    state.cams[id].stf = { black: b, mid: m, white: w };
    syncStfInputs(state.cams[id].stf);
    clearTimeout(state.stfDebounce);
    state.stfDebounce = setTimeout(() => { if (state.attached) loadPreviewPng(id, state.cams[id].stf, false).catch(() => {}); }, 120);
  }
  $("stf-black").addEventListener("input", onStfSlide);
  $("stf-mid").addEventListener("input", onStfSlide);
  $("stf-white").addEventListener("input", onStfSlide);
  $("btn-auto-stf").addEventListener("click", () => {
    const id = state.active.camera;
    state.cams[id].stf = { ...state.cams[id].autoStf };
    syncStfInputs(state.cams[id].stf);
    if (state.attached) loadPreviewPng(id, state.cams[id].stf, false).catch(() => {});
  });
  for (const btn of document.querySelectorAll("[data-stf-preset]")) {
    btn.addEventListener("click", () => {
      const key = btn.dataset.stfPreset;
      for (const b of document.querySelectorAll("[data-stf-preset]")) b.setAttribute("aria-pressed", String(b === btn));
      const id = state.active.camera;
      state.cams[id].stf = key === "auto" ? { ...state.cams[id].autoStf } : { ...STF_PRESETS[key] };
      syncStfInputs(state.cams[id].stf);
      if (state.attached) loadPreviewPng(id, state.cams[id].stf, false).catch(() => {});
    });
  }

  // ---- Session Frame History ----
  function recordSessionFrame(camNum) {
    const cs = state.cams[camNum];
    const hfd = cs?.stats?.focus?.hfd;
    const stars = cs?.stats?.focus?.starCount;
    const fw = state.latestStatus?.filterwheel;
    const flt = fw?.names?.[fw.position] || "";
    const ts = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" });
    state.sessionFrames.unshift({
      ts, cam: camNum === 1 ? "Wide" : "Tele", exp: cs.exp, gain: cs.gain, filter: flt,
      hfd: typeof hfd === "number" ? hfd.toFixed(2) : null, stars: typeof stars === "number" ? stars : null,
    });
    if (state.sessionFrames.length > 40) state.sessionFrames.length = 40;
    const cnt = state.sessionFrames.length;
    $("tel-strip-frames").textContent = `${cnt} frame${cnt === 1 ? "" : "s"}`;
    $("session-log-count").textContent = `${cnt} captured`;
    $("session-log-list").innerHTML = state.sessionFrames.slice(0, 12).map((f) => {
      const meta = [fmtExp(f.exp), `G${f.gain}`, f.filter].filter(Boolean).join(" · ");
      const q = f.hfd ? `HFD ${f.hfd} · ${f.stars ?? 0}★` : "OK";
      return `<div class="session-log-row"><div><strong>${escapeHtml(f.cam)}</strong> <span class="muted mono">${escapeHtml(f.ts)}</span><div class="muted mono" style="font-size:0.7rem">${escapeHtml(meta)}</div></div><span class="mono" style="color:var(--ok)">${escapeHtml(q)}</span></div>`;
    }).join("");
  }

  // ---- Capture Sequencer ----
  function updateSeqEtaPreview() {
    const n = Math.max(1, Number($("seq-count").value || 10));
    const exp = Math.max(0.1, Number($("seq-exp").value || 10));
    const dith = Number($("seq-dither-every").value || 0);
    const afE = Number($("seq-af-every").value || 0);
    let total = n * (exp + 1.8);
    if (dith > 0) total += Math.floor(n / dith) * 2.0;
    if (afE > 0) total += Math.floor(n / afE) * 28.0;
    $("seq-eta-preview").textContent = `Estimated total: ~${fmtDuration(total)}`;
  }
  for (const id of ["seq-count", "seq-exp", "seq-dither-every", "seq-af-every"]) $(id).addEventListener("input", updateSeqEtaPreview);
  for (const b of document.querySelectorAll("[data-seq-count]")) {
    b.addEventListener("click", () => { $("seq-count").value = b.dataset.seqCount; updateSeqEtaPreview(); });
  }
  $("btn-quick-seq").addEventListener("click", () => { updateSeqEtaPreview(); $("seq-dialog").showModal(); });

  function renderSeqBanner() {
    const s = state.seq;
    $("seq-live-banner").hidden = !s.active;
    if (!s.active) { $("chip-seq-val").textContent = "Plan"; return; }
    const pct = Math.round((s.done / Math.max(1, s.total)) * 100);
    const rem = Math.max(0, s.total - s.done) * (s.exp + 1.8);
    $("seq-live-title").textContent = `${s.paused ? "Paused" : "Sequence"} ${s.done}/${s.total}`;
    $("seq-live-sub").textContent = s.paused ? "Tap Resume" : `ETA ~${fmtDuration(rem)}`;
    $("seq-live-progress").value = pct;
    $("btn-seq-pause").textContent = s.paused ? "Resume" : "Pause";
    $("chip-seq-val").textContent = `${s.done}/${s.total}`;
  }

  async function fireNextSeqFrame() {
    const s = state.seq;
    if (!s.active || s.paused || !state.attached) return;
    const targets = s.cam === "dual" ? [0, 1] : [Number(s.cam)];
    for (const id of targets) {
      state.cams[id].exp = s.exp;
      state.cams[id].gain = s.gain;
      syncCamStripLabels(id);
      await triggerExposure(id);
    }
  }

  async function onSequenceTargetFrameDone() {
    const s = state.seq;
    if (!s.active || s.paused) return;
    s.done++;
    renderSeqBanner();
    if (s.done >= s.total) { s.active = false; renderSeqBanner(); showToast(`Sequence complete (${s.total} frames)!`); return; }
    if (s.afEvery > 0 && s.done % s.afEvery === 0) {
      s.waitingAf = true;
      showToast(`Sequence: running autofocus after frame ${s.done}…`);
      await startAutofocus();
      return;
    }
    if (s.ditherEvery > 0 && s.done % s.ditherEvery === 0) {
      try { await apiPost("/api/telescope/pulseguide", { direction: Math.floor(Math.random() * 4), duration: 500 }); } catch {}
    }
    setTimeout(fireNextSeqFrame, 350);
  }

  $("btn-seq-start").addEventListener("click", async () => {
    if (!state.attached) { $("seq-dialog").close(); $("connect-dialog").showModal(); return; }
    const s = state.seq;
    s.total = Math.max(1, Math.min(200, Number($("seq-count").value || 10)));
    s.done = 0; s.cam = $("seq-cam").value || "0";
    s.exp = Math.max(0.1, Number($("seq-exp").value || 10));
    s.gain = Math.max(0, Number($("seq-gain").value || 80));
    s.ditherEvery = Math.max(0, Number($("seq-dither-every").value || 0));
    s.afEvery = Math.max(0, Number($("seq-af-every").value || 0));
    s.filterSlot = Number($("seq-filter").value ?? -1);
    s.paused = false; s.waitingAf = false; s.active = true;
    // Only stop loop on the camera(s) used by the sequence so the OTHER camera stays free for cloud-watching!
    if (s.cam === "dual" || s.cam === "0") state.cams[0].loop = false;
    if (s.cam === "dual" || s.cam === "1") state.cams[1].loop = false;
    syncCamStripLabels(0); syncCamStripLabels(1);
    $("seq-dialog").close(); renderSeqBanner();
    if (s.filterSlot >= 0) {
      try { await apiPost("/api/filterwheel/position", { position: s.filterSlot }); } catch (e) { showToast(e.message, true); }
    }
    showToast(`Started sequence: ${s.total} × ${fmtExp(s.exp)}`);
    setTimeout(fireNextSeqFrame, s.filterSlot >= 0 ? 1200 : 200);
  });
  $("btn-seq-pause").addEventListener("click", () => {
    state.seq.paused = !state.seq.paused;
    renderSeqBanner();
    if (!state.seq.paused) fireNextSeqFrame();
  });
  $("btn-seq-stop").addEventListener("click", async () => {
    const camSel = state.seq.cam;
    state.seq.active = false; state.seq.paused = false; renderSeqBanner();
    if (camSel === "dual" || camSel === "0") await abortCamera(0);
    if (camSel === "dual" || camSel === "1") await abortCamera(1);
    showToast("Sequence stopped.");
  });

  // ---- Internal Storage Browser (Files Tab) ----
  async function refreshStorage() {
    const list = $("storage-list");
    try {
      const data = await apiGet("/api/storage");
      const ph = data.phone || {};
      if (ph.folder) $("storage-folder-label").textContent = ph.folder;
      if (typeof ph.freeBytes === "number" && typeof ph.totalBytes === "number" && ph.totalBytes > 0) {
        const usedPct = Math.round(((ph.totalBytes - ph.freeBytes) / ph.totalBytes) * 100);
        $("storage-bar-fill").style.inlineSize = `${Math.max(2, Math.min(100, usedPct))}%`;
        $("storage-used-txt").textContent = `${fmtBytes(ph.freeBytes)} free of ${fmtBytes(ph.totalBytes)}`;
      }
      if (data.telescope?.note) $("scope-storage-note").textContent = data.telescope.note;
      state.storageFiles = Array.isArray(data.files) ? data.files : [];
      $("storage-count-txt").textContent = `${state.storageFiles.length} file${state.storageFiles.length === 1 ? "" : "s"}`;
      renderStorageFiles();
    } catch (err) {
      list.innerHTML = `<p class="muted" style="margin:0;font-size:0.82rem">${escapeHtml(err.message)}</p>`;
    }
  }

  function renderStorageFiles() {
    const wrap = $("storage-list");
    const cat = state.storageFilter;
    const files = state.storageFiles.filter((f) => {
      if (cat === "png") return f.isPng;
      if (cat === "fits") return f.isFits;
      if (cat === "tele") return f.cam === "tele";
      if (cat === "wide") return f.cam === "wide";
      if (cat === "stack") return f.isStack;
      return true;
    });
    if (!files.length) {
      wrap.innerHTML = '<p class="muted" style="margin:0;font-size:0.84rem;grid-column:1/-1">No matching captures saved yet. Tap PNG or FITS on either camera.</p>';
      return;
    }
    wrap.innerHTML = "";
    for (const f of files) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "file-card";
      const url = `/api/storage/file?name=${encodeURIComponent(f.name)}`;
      const thumb = f.isPng
        ? `<img class="file-thumb" src="${url}" loading="lazy" alt="">`
        : `<div class="file-thumb mono">FITS</div>`;
      const dt = f.modifiedMs ? new Date(f.modifiedMs).toLocaleDateString([], { month: "short", day: "numeric" }) : "";
      btn.innerHTML = `${thumb}<div class="file-card-meta"><strong>${escapeHtml(f.name)}</strong><small class="mono">${escapeHtml(fmtBytes(f.sizeBytes))}${dt ? ` · ${escapeHtml(dt)}` : ""}</small></div>`;
      btn.addEventListener("click", () => {
        state.activePreviewFile = f;
        $("file-preview-title").textContent = f.isStack ? "Stacked Capture" : (f.isFits ? "FITS Frame" : "PNG Capture");
        const img = $("file-preview-img");
        if (f.isPng) { img.src = url; img.hidden = false; } else { img.hidden = true; }
        $("file-preview-meta").textContent = `${f.name} · ${fmtBytes(f.sizeBytes)}`;
        $("btn-file-download").href = `${url}&download=1`;
        $("btn-file-download").download = f.name;
        $("file-preview-dialog").showModal();
      });
      wrap.appendChild(btn);
    }
  }
  $("btn-storage-refresh").addEventListener("click", refreshStorage);
  for (const ch of document.querySelectorAll(".cat-chip[data-fcat]")) {
    ch.addEventListener("click", () => {
      state.storageFilter = ch.dataset.fcat;
      for (const c of document.querySelectorAll(".cat-chip[data-fcat]")) c.setAttribute("aria-pressed", String(c === ch));
      renderStorageFiles();
    });
  }
  $("btn-file-delete").addEventListener("click", async () => {
    const f = state.activePreviewFile;
    if (!f) return;
    try {
      await apiPost("/api/storage/delete", { name: f.name });
      $("file-preview-dialog").close();
      showToast(`Deleted ${f.name}`);
      refreshStorage();
    } catch (err) { showToast(err.message, true); }
  });

  // ---- Sky Targets with Live Altitude ----
  function computeTargetAltDeg(raHours, decDeg) {
    const tel = state.latestStatus?.telescope;
    const lat = typeof tel?.siteLatitude === "number" ? tel.siteLatitude : Number($("site-lat")?.value || 37.7749);
    const lon = typeof tel?.siteLongitude === "number" ? tel.siteLongitude : Number($("site-lon")?.value || -122.4194);
    const jd = Date.now() / 86400000 + 2440587.5;
    const T = (jd - 2451545.0) / 36525.0;
    let gmst = 280.46061837 + 360.98564736629 * (jd - 2451545.0) + 0.000387933 * T * T - (T * T * T) / 38710000.0;
    gmst = ((gmst % 360) + 360) % 360;
    const lst = ((gmst / 15 + lon / 15) % 24 + 24) % 24;
    const ha = ((((lst - raHours) * 15) % 360) + 360) % 360 * (Math.PI / 180);
    const dec = decDeg * (Math.PI / 180), latR = lat * (Math.PI / 180);
    return Math.asin(Math.max(-1, Math.min(1, Math.sin(dec) * Math.sin(latR) + Math.cos(dec) * Math.cos(latR) * Math.cos(ha)))) * (180 / Math.PI);
  }

  let targetCat = "all";
  function renderCatalog(filterText = $("catalog-search")?.value || "") {
    state.lastTargetAltRefresh = Date.now();
    const q = filterText.trim().toLowerCase();
    let items = CATALOG.map((it) => ({ ...it, alt: computeTargetAltDeg(it.ra, it.dec) })).filter((it) => {
      if (targetCat === "up" && it.alt < 15) return false;
      if (targetCat !== "all" && targetCat !== "up" && it.type !== targetCat) return false;
      if (q && !`${it.name} ${it.code} ${it.type} ${it.size || ""}`.toLowerCase().includes(q)) return false;
      return true;
    });
    if (targetCat === "up") items.sort((a, b) => b.alt - a.alt);
    const wrap = $("catalog-list");
    wrap.innerHTML = "";
    if (!items.length) { wrap.innerHTML = '<p class="muted" style="margin:0">No matching targets above 15°.</p>'; return; }
    for (const item of items) {
      const card = document.createElement("div");
      card.className = "target-card-wrap";
      const cls = item.alt >= 25 ? "" : item.alt >= 0 ? " is-low" : " is-down";
      const fit = item.maj > 0 ? computeFovFit(item.maj, item.min || item.maj, 0, item.pa || 0) : null;
      const sizeHtml = item.size ? `<span class="target-size-pill">${escapeHtml(item.size)}</span>` : "";
      const fitHtml = fit ? `<span class="muted mono" style="font-size:0.65rem;white-space:nowrap">${escapeHtml(fit.badge)}</span>` : "";
      card.innerHTML = `
        <div class="target-btn-top"><strong>${escapeHtml(item.name)}</strong><span class="target-alt mono${cls}">${item.alt >= 0 ? `${Math.round(item.alt)}°` : "Low"}</span></div>
        <div class="target-meta-line"><span>${escapeHtml(item.code)} · ${escapeHtml(item.type)}</span>${sizeHtml}</div>
        <div class="target-meta-line" style="margin-top:0.04rem">${fitHtml}<span></span></div>
        <div class="target-actions-row">
          <button type="button" class="btn btn-primary btn-sm btn-grow" data-tgoto>GoTo</button>
          ${item.maj > 0 ? '<button type="button" class="btn btn-surface btn-sm" data-tframe>Frame</button>' : ""}
        </div>`;
      card.querySelector("[data-tgoto]").addEventListener("click", () => {
        $("goto-ra").value = item.ra.toFixed(3); $("goto-dec").value = item.dec.toFixed(3);
        if (item.alt < 15) showToast(`${item.name} is low (${Math.round(item.alt)}°).`, true);
        if (item.maj > 0) loadTargetIntoFraming(item, false);
        sendGoTo(item.ra, item.dec, item.name);
      });
      const fb = card.querySelector("[data-tframe]");
      if (fb) fb.addEventListener("click", () => {
        $("goto-ra").value = item.ra.toFixed(3); $("goto-dec").value = item.dec.toFixed(3);
        loadTargetIntoFraming(item, true);
      });
      wrap.appendChild(card);
    }
  }
  $("catalog-search").addEventListener("input", (e) => renderCatalog(e.target.value));
  for (const ch of document.querySelectorAll(".cat-chip[data-tcat]")) {
    ch.addEventListener("click", () => {
      targetCat = ch.dataset.tcat;
      for (const c of document.querySelectorAll(".cat-chip[data-tcat]")) c.setAttribute("aria-pressed", String(c === ch));
      renderCatalog();
    });
  }

  // ---- Mount & Sky Dome ----
  async function sendGoTo(ra, dec, label = "") {
    if (!state.attached) { $("connect-dialog").showModal(); return; }
    try { await apiPost("/api/telescope/goto", { ra: Number(ra), dec: Number(dec) }); showToast(`Slewing to ${label || `RA ${Number(ra).toFixed(2)}h`}…`); schedulePoll(200); }
    catch (err) { showToast(err.message, true); }
  }
  $("btn-goto").addEventListener("click", () => sendGoTo($("goto-ra").value, $("goto-dec").value));
  $("btn-sync").addEventListener("click", async () => {
    try { await apiPost("/api/telescope/sync", { ra: Number($("goto-ra").value), dec: Number($("goto-dec").value) }); showToast("Mount synced."); } catch (err) { showToast(err.message, true); }
  });
  $("btn-track-toggle").addEventListener("click", async () => {
    try { await apiPost("/api/telescope/tracking", { enabled: !state.latestStatus?.telescope?.tracking }); schedulePoll(200); } catch (err) { showToast(err.message, true); }
  });
  $("btn-park").addEventListener("click", async () => { try { await apiPost("/api/telescope/park"); showToast("Parked."); schedulePoll(200); } catch (e) { showToast(e.message, true); } });
  $("btn-unpark").addEventListener("click", async () => { try { await apiPost("/api/telescope/unpark"); showToast("Unparked."); schedulePoll(200); } catch (e) { showToast(e.message, true); } });
  $("btn-abort-slew").addEventListener("click", async () => { try { await apiPost("/api/telescope/abort"); showToast("Stopped."); } catch (e) { showToast(e.message, true); } });
  $("btn-pad-stop").addEventListener("click", () => apiPost("/api/telescope/abort").catch(() => {}));
  for (const b of document.querySelectorAll(".pad-btn[data-axis]:not(.frame-pad)")) {
    b.addEventListener("click", async () => {
      try { await apiPost("/api/telescope/moveaxis", { axis: Number(b.dataset.axis), rate: Number($("slew-rate").value || 1.5) * Number(b.dataset.sign) }); schedulePoll(200); }
      catch (err) { showToast(err.message, true); }
    });
  }
  $("btn-pulse-dither").addEventListener("click", async () => {
    try { await apiPost("/api/telescope/pulseguide", { direction: Math.floor(Math.random() * 4), duration: 500 }); showToast("Dither sent."); } catch (e) { showToast(e.message, true); }
  });

  function drawSkyChart(tel) {
    const cv = $("sky-canvas");
    if (!cv) return;
    const ctx = cv.getContext("2d");
    const w = cv.width, h = cv.height, cx = w / 2, cy = h / 2, r = Math.min(cx, cy) - 26;
    const night = isNightVision();
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = night ? "#0c0202" : "#070b12";
    ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.fill();
    ctx.strokeStyle = night ? "#5c1717" : "#253449"; ctx.lineWidth = 1.2;
    for (const f of [1, 2/3, 1/3]) { ctx.beginPath(); ctx.arc(cx, cy, r * f, 0, Math.PI * 2); ctx.stroke(); }
    ctx.beginPath(); ctx.moveTo(cx - r, cy); ctx.lineTo(cx + r, cy); ctx.moveTo(cx, cy - r); ctx.lineTo(cx, cy + r); ctx.stroke();
    ctx.fillStyle = night ? "#ff6868" : "#93a4bd"; ctx.font = "700 13px ui-monospace, monospace"; ctx.textAlign = "center"; ctx.textBaseline = "middle";
    ctx.fillText("N", cx, cy - r - 12); ctx.fillText("S", cx, cy + r + 13); ctx.fillText("E", cx - r - 13, cy); ctx.fillText("W", cx + r + 13, cy);
    if (tel?.connected && typeof tel.alt === "number" && typeof tel.az === "number") {
      const d = r * (1 - Math.max(0, Math.min(90, tel.alt)) / 90);
      const rad = (tel.az * Math.PI) / 180;
      const px = cx - Math.sin(rad) * d, py = cy - Math.cos(rad) * d;
      const col = night ? "#ff4545" : tel.slewing ? "#f59e0b" : "#38bdf8";
      ctx.strokeStyle = col; ctx.lineWidth = 2;
      ctx.beginPath(); ctx.arc(px, py, 10, 0, Math.PI * 2); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(px - 16, py); ctx.lineTo(px + 16, py); ctx.moveTo(px, py - 16); ctx.lineTo(px, py + 16); ctx.stroke();
      ctx.fillStyle = col; ctx.font = "600 12px ui-monospace, monospace";
      ctx.fillText(`${tel.alt.toFixed(0)}° / ${tel.az.toFixed(0)}°`, Math.min(cx + r - 56, Math.max(cx - r + 56, px)), py > cy + r - 28 ? py - 24 : py + 24);
    } else {
      ctx.fillStyle = night ? "#c94949" : "#64748b"; ctx.font = "500 13px system-ui, sans-serif";
      ctx.fillText("Connect to see live pointing", cx, cy);
    }
  }

  // ---- Upgraded Focus & Autofocus (Hyperbolic/Parabolic + History) ----
  async function selectFocuser(focNum) {
    state.active.focuser = focNum;
    $("btn-foc-tele").setAttribute("aria-pressed", String(focNum === 0));
    $("btn-foc-wide").setAttribute("aria-pressed", String(focNum === 1));
    try { await apiPost("/api/active", { focuser: focNum }); schedulePoll(120); } catch (e) { showToast(e.message, true); }
  }
  $("btn-foc-tele").addEventListener("click", () => selectFocuser(0));
  $("btn-foc-wide").addEventListener("click", () => selectFocuser(1));
  for (const b of document.querySelectorAll("[data-foc-delta]")) {
    b.addEventListener("click", async () => {
      const cur = Number(state.latestStatus?.focuser?.position ?? 0);
      const maxS = Number(state.latestStatus?.focuser?.maxStep ?? 10000);
      const t = Math.max(0, Math.min(maxS, cur + Number(b.dataset.focDelta)));
      $("foc-target").value = String(t);
      try { await apiPost("/api/focuser/move", { deviceNumber: state.active.focuser, position: t }); schedulePoll(150); } catch (e) { showToast(e.message, true); }
    });
  }
  $("btn-foc-move").addEventListener("click", async () => {
    try { await apiPost("/api/focuser/move", { deviceNumber: state.active.focuser, position: Number($("foc-target").value) }); schedulePoll(150); } catch (e) { showToast(e.message, true); }
  });
  $("btn-foc-halt").addEventListener("click", async () => {
    try { await apiPost("/api/focuser/halt", { deviceNumber: state.active.focuser }); showToast("Focuser halted."); } catch (e) { showToast(e.message, true); }
  });

  function renderAutofocus(af) {
    state.af = af;
    const pill = $("af-state-pill"), msg = $("af-message"), banner = $("af-live-banner");
    if (!af) {
      pill.textContent = "Idle"; msg.textContent = "Hyperbolic & parabolic V-curve auto-select.";
      $("af-best-pos").textContent = "--"; $("af-best-hfd").textContent = "--"; $("af-stars").textContent = "--"; $("af-r2").textContent = "--";
      $("btn-af-start").disabled = !state.attached; $("btn-af-abort").disabled = true; banner.hidden = true;
      drawAfCurve(null); return;
    }
    const running = af.state === "running";
    const labels = { idle: "Idle", running: af.pass ? `${af.pass}…` : "Focusing…", done: "Focused", aborted: "Stopped", error: "Error" };
    pill.textContent = labels[af.state] || af.state;
    pill.classList.toggle("badge-warn", af.state === "error" || af.state === "aborted");
    pill.classList.toggle("badge-ok", af.state === "done");
    msg.textContent = af.message || "Ready.";
    $("af-best-pos").textContent = typeof af.bestPosition === "number" ? String(af.bestPosition) : (af.fit?.clampedPos != null ? `~${af.fit.clampedPos}` : "--");
    const hfdV = typeof af.finalHfd === "number" ? af.finalHfd : af.bestHfd;
    $("af-best-hfd").textContent = typeof hfdV === "number" ? hfdV.toFixed(2) : "--";
    const lastPt = Array.isArray(af.points) && af.points.length ? af.points[af.points.length - 1] : null;
    $("af-stars").textContent = af.state === "done" ? String(af.finalStars ?? 0) : (lastPt ? String(lastPt.starCount ?? 0) : "--");
    const modelShort = af.fit?.model === "hyperbolic" ? "Hyp" : "Para";
    $("af-r2").textContent = af.fit && typeof af.fit.r2 === "number" ? `${modelShort} ${af.fit.r2.toFixed(2)}` : "--";
    $("btn-af-start").disabled = !state.attached || running;
    $("btn-af-abort").disabled = !running;
    banner.hidden = !running;
    if (running) {
      $("af-live-title").textContent = `Autofocus ${af.pass ? `(${af.pass}) ` : ""}${af.stepIndex}/${af.totalSteps}`;
      $("af-live-sub").textContent = af.message || "";
    }
    if (Array.isArray(af.history) && af.history.length) {
      $("af-history-list").innerHTML = af.history.map((h) => {
        const meta = [`${h.cameraNumber === 1 ? "Wide" : "Tele"}`, h.tempC != null ? `${h.tempC}°C` : "", h.filter || "", h.method || ""].filter(Boolean).join(" · ");
        return `<div class="session-log-row"><div><strong>Pos ${escapeHtml(h.position)}</strong> <span class="muted mono">${escapeHtml(h.ts)}</span><div class="muted mono" style="font-size:0.7rem">${escapeHtml(meta)}</div></div><span class="mono" style="color:var(--ok)">${h.hfd != null ? `HFD ${h.hfd}` : "OK"}</span></div>`;
      }).join("");
    }
    if (state.lastAfState === "running" && !running) {
      if (af.state === "done") showToast(af.message || "Autofocus complete!");
      else if (af.state === "error") showToast(af.message || "Autofocus failed.", true);
    }
    state.lastAfState = af.state;
    if (!$("panel-focus").hidden || running) drawAfCurve(af);
  }

  function drawAfCurve(af) {
    const cv = $("af-canvas");
    if (!cv) return;
    const ctx = cv.getContext("2d");
    const w = cv.width, h = cv.height, night = isNightVision();
    const padL = 52, padR = 18, padT = 24, padB = 30, pw = w - padL - padR, ph = h - padT - padB;
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = night ? "#0b0202" : "#070b12"; ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = night ? "rgba(255,80,80,0.18)" : "rgba(148,163,184,0.16)"; ctx.lineWidth = 1;
    for (let i = 0; i <= 3; i++) { const y = padT + (ph * i) / 3; ctx.beginPath(); ctx.moveTo(padL, y); ctx.lineTo(w - padR, y); ctx.stroke(); }

    const rawPts = Array.isArray(af?.points) ? af.points : [];
    const useHfd = af?.metricMode !== "sharpness" && rawPts.some((p) => typeof p.hfd === "number" && Number.isFinite(p.hfd));
    const pts = rawPts.map((p) => ({ x: p.position, y: useHfd ? p.hfd : p.score })).filter((p) => typeof p.x === "number" && Number.isFinite(p.y));
    if (!pts.length) {
      ctx.fillStyle = night ? "#cc4e4e" : "#7c8ea8"; ctx.font = "500 13px system-ui, sans-serif";
      ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillText("Your sharpness curve will appear here", padL + pw / 2, padT + ph / 2); return;
    }

    let minX = Math.min(...pts.map((p) => p.x)), maxX = Math.max(...pts.map((p) => p.x));
    if (maxX - minX < 10) { minX -= 10; maxX += 10; }
    let minY = Math.min(...pts.map((p) => p.y)), maxY = Math.max(...pts.map((p) => p.y));
    if (af?.fit?.predictedMin != null && Number.isFinite(af.fit.predictedMin)) minY = Math.min(minY, af.fit.predictedMin);
    const ySpan = Math.max(0.25, maxY - minY);
    minY = Math.max(0, minY - ySpan * 0.12); maxY = maxY + ySpan * 0.15;
    const toPx = (x) => padL + ((x - minX) / (maxX - minX)) * pw;
    const toPy = (y) => padT + ph - ((y - minY) / (maxY - minY)) * ph;

    ctx.fillStyle = night ? "#cc4e4e" : "#93a4bd"; ctx.font = "500 11px ui-monospace, monospace";
    ctx.textAlign = "right"; ctx.textBaseline = "middle";
    ctx.fillText(useHfd ? maxY.toFixed(1) : maxY.toFixed(0), padL - 8, padT + 4);
    ctx.fillText(useHfd ? minY.toFixed(1) : minY.toFixed(0), padL - 8, padT + ph - 4);
    ctx.textBaseline = "top";
    ctx.textAlign = "left"; ctx.fillText(String(Math.round(minX)), padL, padT + ph + 9);
    ctx.textAlign = "center"; ctx.fillText(String(Math.round((minX + maxX) / 2)), padL + pw / 2, padT + ph + 9);
    ctx.textAlign = "right"; ctx.fillText(String(Math.round(maxX)), w - padR, padT + ph + 9);
    const modelLbl = af?.fit?.model === "hyperbolic" ? "Hyperbolic fit" : af?.fit ? "Parabolic fit" : "Focus curve";
    ctx.textAlign = "left"; ctx.fillText(useHfd ? `HFD · ${modelLbl}` : "Sharpness score", padL, 6);

    if (af?.fit && Number.isFinite(af.fit.a)) {
      const isHyp = af.fit.model === "hyperbolic";
      ctx.strokeStyle = night ? "rgba(255,110,110,0.9)" : "rgba(56,189,248,0.9)";
      ctx.lineWidth = 2.2;
      ctx.beginPath();
      for (let i = 0; i <= 52; i++) {
        const x = minX + ((maxX - minX) * i) / 52;
        const val = af.fit.a * x * x + af.fit.b * x + af.fit.c;
        const y = isHyp ? Math.sqrt(Math.max(0.01, val)) : val;
        const px = toPx(x), py = Math.max(padT - 4, Math.min(padT + ph + 4, toPy(y)));
        if (i === 0) ctx.moveTo(px, py); else ctx.lineTo(px, py);
      }
      ctx.stroke();
    }

    const bestX = typeof af?.bestPosition === "number" ? af.bestPosition : af?.fit?.clampedPos;
    if (typeof bestX === "number" && bestX >= minX && bestX <= maxX) {
      const bx = toPx(bestX);
      ctx.save(); ctx.setLineDash([4, 4]); ctx.strokeStyle = night ? "#ff8547" : "#22c55e"; ctx.lineWidth = 1.6;
      ctx.beginPath(); ctx.moveTo(bx, padT); ctx.lineTo(bx, padT + ph); ctx.stroke(); ctx.restore();
    }
    ctx.fillStyle = night ? "#ff5959" : "#f1f5f9"; ctx.strokeStyle = night ? "#ff4545" : "#38bdf8"; ctx.lineWidth = 2;
    for (const p of pts) { ctx.beginPath(); ctx.arc(toPx(p.x), toPy(p.y), 4.2, 0, Math.PI * 2); ctx.fill(); ctx.stroke(); }
  }

  async function startAutofocus() {
    if (!state.attached) { $("connect-dialog").showModal(); return; }
    const focNum = state.active.focuser;
    try {
      const af = await apiPost("/api/autofocus/start", {
        focuserNumber: focNum, cameraNumber: focNum,
        stepSize: Number($("af-step").value || 20),
        points: Number($("af-points").value || 7),
        overshoot: Number($("af-overshoot").value || 45),
        exposure: Number($("af-exp").value || 2.0),
        gain: Number($("af-gain").value || 80),
        framesPerStep: Number($("af-frames-per-step").value || 1),
        twoPass: $("af-two-pass").checked,
      });
      renderAutofocus(af);
      showToast(`Autofocus started on ${focNum === 1 ? "Wide" : "Tele"}.`);
      schedulePoll(200);
    } catch (err) { showToast(err.message, true); }
  }
  async function abortAutofocus() { try { renderAutofocus(await apiPost("/api/autofocus/abort", {})); } catch (e) { showToast(e.message, true); } }
  $("btn-af-start").addEventListener("click", startAutofocus);
  $("btn-af-abort").addEventListener("click", abortAutofocus);
  $("btn-af-banner-stop").addEventListener("click", abortAutofocus);

  // ---- Filter Wheel & Dew Heater ----
  function renderFilterButtons(names, activePos) {
    const html = names.length ? names.map((n, i) =>
      `<button type="button" class="filter-choice" data-fw-idx="${i}" aria-pressed="${i === activePos}"><span>${escapeHtml(n || `Slot ${i}`)}</span><span class="mono">${i === activePos ? "● Active" : "Select"}</span></button>`
    ).join("") : '<p class="muted">No filter wheel.</p>';
    for (const boxId of ["fw-buttons", "quick-fw-buttons"]) {
      const box = $(boxId); box.innerHTML = html;
      for (const b of box.querySelectorAll("[data-fw-idx]")) {
        b.addEventListener("click", async () => {
          try { await apiPost("/api/filterwheel/position", { position: Number(b.dataset.fwIdx) }); $("filter-dialog").close(); showToast("Filter changed."); schedulePoll(200); }
          catch (err) { showToast(err.message, true); }
        });
      }
    }
  }

  function renderSwitches(switches) {
    const box = $("switch-container");
    box.innerHTML = switches.map((sw) =>
      `<div class="switch-card"><div class="row-between"><strong>${escapeHtml(sw.name)}</strong><button type="button" class="btn ${sw.state ? "btn-primary" : "btn-surface"} btn-sm" data-sw-toggle="${sw.id}">${sw.state ? "On" : "Off"}</button></div><input type="range" class="dew-slider" data-sw-val="${sw.id}" min="${sw.min ?? 0}" max="${sw.max ?? 100}" step="${sw.step || 5}" value="${sw.value ?? 0}"></div>`
    ).join("");
    for (const b of box.querySelectorAll("[data-sw-toggle]")) {
      b.addEventListener("click", async () => {
        const sw = switches.find((x) => x.id === Number(b.dataset.swToggle));
        try { await apiPost("/api/switch/set", { id: sw.id, state: !sw.state }); schedulePoll(200); } catch (e) { showToast(e.message, true); }
      });
    }
    for (const sl of box.querySelectorAll("[data-sw-val]")) {
      sl.addEventListener("change", async () => {
        try { await apiPost("/api/switch/set", { id: Number(sl.dataset.swVal), value: Number(sl.value) }); schedulePoll(200); } catch (e) { showToast(e.message, true); }
      });
    }
  }

  // ---- Discovery & Connection ----
  function formatChannelTag(ch) {
    return ch === "wide" ? "Wide-Angle" : ch === "telephoto" ? "Telephoto" : ch || "";
  }

  function applySession(session) {
    state.attached = Boolean(session?.attached);
    state.devices = session?.devices || state.devices;
    if (session?.active) state.active = { ...state.active, ...session.active };
    state.hostLabel = state.attached ? (session.server?.host || "Seestar") : "";
    const pill = $("btn-open-connect");
    pill.classList.toggle("is-online", state.attached);
    pill.classList.toggle("is-offline", !state.attached);
    $("conn-badge-text").textContent = state.attached ? state.hostLabel : "Connect S30 Pro";
    $("more-conn-pill").textContent = state.attached ? "Connected" : "Offline";
    $("more-conn-pill").classList.toggle("badge-ok", state.attached);
    $("more-conn-desc").textContent = state.attached ? `Connected to ${state.hostLabel}:${session.server?.port || 32323}.` : "Not connected to a Seestar S30 Pro.";
    $("btn-more-disconnect").hidden = !state.attached;
    $("btn-disconnect").hidden = !state.attached;
    $("offline-card").hidden = state.attached;
    $("preview-grid").hidden = !state.attached;
    $("telemetry-strip").hidden = !state.attached;

    const hwBox = $("device-list-box");
    const rows = [];
    for (const [k, arr] of Object.entries(state.devices)) {
      for (const d of arr || []) rows.push(`<div class="session-log-row"><strong>${escapeHtml(d.deviceName || k)}</strong><span class="muted mono">${escapeHtml(formatChannelTag(d.channel) || k)}</span></div>`);
    }
    hwBox.innerHTML = rows.length ? rows.join("") : '<p class="muted">Not connected.</p>';
    syncCamStripLabels(0); syncCamStripLabels(1);
  }

  async function runDiscover() {
    const box = $("discovery-results");
    box.innerHTML = '<p class="muted" style="font-size:0.84rem;margin:0">Scanning Wi-Fi for Seestar S30 Pro…</p>';
    try {
      const data = await apiPost("/api/discover", { timeout: 2.5 });
      const servers = data.servers || [];
      box.innerHTML = "";
      if (!servers.length) { box.innerHTML = '<p class="muted" style="font-size:0.84rem;margin:0">No Seestar found. Ensure Seestar Alpaca is ON on the same Wi-Fi, or enter its IP below.</p>'; return; }
      for (const s of servers) {
        const btn = document.createElement("button");
        btn.type = "button"; btn.className = "discovery-item";
        const label = s.displayName || s.serverName || "Seestar S30 Pro";
        const badge = s.modelBadge || (s.isSeestar ? "S30 Pro" : "Alpaca");
        const tags = Array.isArray(s.deviceTags) ? s.deviceTags : [];
        const meta = [`${s.host}:${Number(s.port)}`, s.latencyMs ? `${s.latencyMs} ms` : "", s.firmware ? `fw ${s.firmware}` : ""].filter(Boolean).join(" · ");
        const tagsHtml = tags.map((t) => `<span class="disc-tag">${escapeHtml(t)}</span>`).join("");
        btn.innerHTML = `<div class="disc-left"><div class="disc-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="3"/></svg></div><div class="disc-info"><div class="disc-title-row"><span class="disc-dot"></span><strong>${escapeHtml(label)}</strong><span class="disc-model-badge">${escapeHtml(badge)}</span></div><small class="mono muted">${escapeHtml(meta)}</small>${tagsHtml ? `<div class="disc-tags">${tagsHtml}</div>` : ""}</div></div><span class="badge badge-ok">Connect</span>`;
        btn.addEventListener("click", () => connectManual(s.host, s.port));
        box.appendChild(btn);
      }
    } catch (err) { box.innerHTML = `<p class="err-cell" style="margin:0">${escapeHtml(err.message)}</p>`; }
  }

  async function connectManual(host, port) {
    try {
      const data = await apiPost("/api/connect", { host: String(host).trim(), port: Number(port || 32323) });
      applySession(data.session);
      $("connect-dialog").close();
      showToast(`Connected to ${host}`);
      await pollStatus();
      const cams = state.latestStatus?.cameras || {};
      const pulls = [];
      for (const id of [0, 1]) {
        if (cams[id]?.connected && (cams[id]?.imageReady || cams[id]?.frameSeq > 0)) {
          pulls.push(pullFrame(id, false));
        }
      }
      if (pulls.length) await Promise.allSettled(pulls);
    } catch (err) { showToast(err.message, true); }
  }

  async function disconnectAll() {
    try {
      state.cams[0].loop = false; state.cams[1].loop = false;
      state.cams[0].fastLoop = false; state.cams[1].fastLoop = false;
      for (const id of [0, 1]) {
        const fb = $(`btn-fast-${id}`);
        if (fb) fb.setAttribute("aria-pressed", "false");
        const st = $(`fast-ctrl-strip-${id}`);
        if (st) st.hidden = true;
        const rb = $(`rtsp-banner-${id}`);
        if (rb) rb.hidden = true;
        updateFpsChip(id, 0, 0);
      }
      state.seq.active = false; renderSeqBanner();
      const data = await apiPost("/api/disconnect");
      applySession(data.session);
      showToast("Disconnected.");
    } catch (err) { showToast(err.message, true); }
  }
  $("btn-dlg-discover").addEventListener("click", runDiscover);
  $("btn-manual-connect").addEventListener("click", () => connectManual($("input-host").value, $("input-port").value));
  $("btn-preset-ap").addEventListener("click", () => { $("input-host").value = "10.0.0.1"; $("input-port").value = "32323"; });
  $("btn-preset-mdns").addEventListener("click", () => { $("input-host").value = "seestar.local"; $("input-port").value = "32323"; });
  $("btn-disconnect").addEventListener("click", disconnectAll);
  $("btn-more-disconnect").addEventListener("click", disconnectAll);

  // ---- Main Independent Polling Loop ----
  function schedulePoll(ms = 900) {
    clearTimeout(state.pollTimer);
    state.pollTimer = setTimeout(pollStatus, ms);
  }

  async function pollStatus() {
    if (state.polling) return;
    state.polling = true;
    let nextDelay = 900;
    try {
      const anyFast = Boolean(state.cams[0].fastLoop || state.cams[1].fastLoop);
      const anyExpActive = Boolean(state.cams[0].exposing || state.cams[1].exposing || state.cams[0].busy || state.cams[1].busy);
      const useLite = anyFast && !anyExpActive;
      const snap = await apiGet(useLite ? "/api/status?lite=1" : "/api/status");
      if (!useLite) state.lastFullStatusMs = Date.now();
      state.latestStatus = snap;
      if (!snap.attached) {
        $("mount-state-pill").textContent = "Offline";
        $("park-badge").hidden = true;
        $("telemetry-strip").hidden = true;
        $("sky-low-alt-warn").hidden = true;
        renderAutofocus(null);
        return;
      }
      $("telemetry-strip").hidden = false;

      const tel = snap.telescope;
      if (tel?.connected) {
        const mStatus = tel.atPark ? "Parked" : tel.slewing ? "Slewing" : tel.tracking ? "Tracking" : "Idle";
        $("mount-state-pill").textContent = mStatus;
        $("mount-coords-summary").textContent = `RA ${formatRA(tel.ra)} · Dec ${formatDec(tel.dec)} · Alt ${tel.alt.toFixed(0)}°`;
        $("tel-altaz-badge").textContent = `${tel.alt.toFixed(0)}° / ${tel.az.toFixed(0)}°`;
        $("park-badge").hidden = !tel.atPark;
        $("btn-track-label").textContent = tel.tracking ? "Tracking On" : "Track";
        const lowAlt = !tel.atPark && tel.alt < 15;
        $("sky-low-alt-warn").hidden = !lowAlt;
        $("tel-strip-state").textContent = mStatus;
        $("tel-strip-state").classList.toggle("is-ok", mStatus === "Tracking");
        $("tel-strip-state").classList.toggle("is-warn", mStatus === "Slewing" || mStatus === "Parked");
        $("tel-strip-alt").textContent = `Alt ${Math.round(tel.alt)}°${lowAlt ? " ⚠" : ""}`;
        $("tel-strip-alt").classList.toggle("is-warn", lowAlt);
        if (document.activeElement !== $("site-lat") && typeof tel.siteLatitude === "number") $("site-lat").value = tel.siteLatitude;
        if (document.activeElement !== $("site-lon") && typeof tel.siteLongitude === "number") $("site-lon").value = tel.siteLongitude;
      }
      $("site-elev-note").hidden = snap.siteElevationSupported !== false;

      const af = snap.autofocus || null;
      const afRunning = Boolean(af && af.state === "running");
      if (afRunning) nextDelay = 250;
      renderAutofocus(af);

      // Update per-camera Live Stack telemetry
      const ls = snap.livestack || {};
      for (const id of [0, 1]) {
        if (ls[id]) state.cams[id].stack = ls[id];
      }
      if ($("stack-dialog").open) refreshStackDialog(state.stackCam);

      // Per-camera independent state, progress, frame pull, AND independent loop!
      const camsMap = snap.cameras || {};
      let anyBusy = false;
      let anyExposing = false;
      for (const id of [0, 1]) {
        const cInfo = camsMap[id];
        const cs = state.cams[id];
        const pill = $(`cam-pill-${id}`);
        const ov = $(`preview-overlay-${id}`);
        const ovTxt = $(`preview-overlay-text-${id}`);
        const prog = $(`exposure-progress-${id}`);
        if (!cInfo || !cInfo.connected) {
          pill.textContent = "Offline"; ov.hidden = true; cs.exposing = false; cs.busy = false;
          syncCamStripLabels(id); continue;
        }
        const exposing = cInfo.cameraState === 2;
        const pulling = Boolean(cInfo.pulling);
        const watching = Boolean(cInfo.watching);
        if (exposing && !cs.exposing) {
          cs.expStartedAtMs = cs.expStartedAtMs || Date.now();
          cs.expDurationSec = cs.expDurationSec || Math.max(0.05, Number(cs.exp || 1.0));
        } else if (!exposing) {
          cs.expStartedAtMs = 0;
        }
        cs.exposing = exposing;
        cs.busy = exposing || pulling || watching;
        cs.pct = exposing ? effectiveExpPct(cs, cInfo.percentCompleted) : 0;
        if (exposing) anyExposing = true;
        if (cs.busy) anyBusy = true;

        pill.textContent = cs.fastLoop ? "Fast" : pulling ? "Pulling…" : exposing ? `Exp ${cs.pct}%` : (cs.loop ? "Loop" : (CAM_STATES[cInfo.cameraState] || "Ready"));
        ov.hidden = cs.fastLoop || !(exposing || pulling);
        if (!cs.fastLoop) {
          if (pulling) { prog.removeAttribute("value"); ovTxt.textContent = "Pulling…"; }
          else if (exposing) { prog.value = cs.pct; ovTxt.textContent = `Exposing ${cs.pct}%`; }
        }
        if (exposing) ensureExpTicker();
        if (cInfo.cameraXSize && cInfo.cameraYSize) $(`cam-sub-${id}`).textContent = `${cInfo.cameraXSize}×${cInfo.cameraYSize}`;

        if (cInfo.lastPullError && cInfo.lastPullError !== cs.lastErrorShown) {
          cs.lastErrorShown = cInfo.lastPullError; showToast(`${id === 1 ? "Wide" : "Tele"}: ${cInfo.lastPullError}`, true);
        } else if (!cInfo.lastPullError) { cs.lastErrorShown = ""; }

        let gotNew = false;
        const remoteSeq = Number(cInfo.frameSeq || 0);
        if (remoteSeq > cs.shownFrameSeq && !pulling) {
          cs.shownFrameSeq = remoteSeq;
          await pullFrame(id, false);
          recordSessionFrame(id);
          gotNew = true;
        }
        syncCamStripLabels(id);

        // Advance Sequence if this camera belongs to it, ELSE advance this camera's own independent Loop!
        const inSeq = state.seq.active && !state.seq.paused && (state.seq.cam === String(id) || (state.seq.cam === "dual" && id === 0));
        if (inSeq) {
          if (state.seq.waitingAf && !afRunning) state.seq.waitingAf = false;
          if (gotNew && !cs.busy && !afRunning && !state.seq.waitingAf) await onSequenceTargetFrameDone();
        } else if (cs.loop && gotNew && !cs.busy && !(afRunning && af.cameraNumber === id) && !cs.loopScheduled) {
          cs.loopScheduled = true;
          setTimeout(() => {
            cs.loopScheduled = false;
            if (!cs.loop || !state.attached || (state.af?.state === "running" && state.af.cameraNumber === id)) return;
            triggerExposure(id);
          }, 220);
        }
      }

      $("btn-stop-all").hidden = !anyExposing && !state.cams[0].loop && !state.cams[1].loop && !state.seq.active;
      if (anyBusy) nextDelay = 250;

      const activeCam = camsMap[state.active.camera];
      if (activeCam?.connected) {
        $("cam-sensor").textContent = activeCam.sensorName || activeCam.name;
        $("cam-dims").textContent = `${activeCam.cameraXSize} × ${activeCam.cameraYSize}`;
        $("cam-temp").textContent = typeof activeCam.ccdTemperature === "number" ? `${activeCam.ccdTemperature.toFixed(1)} °C` : "--";
      }

      const foc = snap.focuser;
      if (foc?.connected) {
        $("foc-position").textContent = String(foc.position);
        $("chip-focus-val").textContent = afRunning ? `AF ${af.stepIndex}/${af.totalSteps}` : String(foc.position);
        $("foc-meta").textContent = `${foc.maxStep} max${typeof foc.temperature === "number" ? ` · ${foc.temperature.toFixed(1)}°C` : ""}`;
        $("tel-strip-temp").textContent = typeof foc.temperature === "number" ? `${foc.temperature.toFixed(1)}°C` : "--°C";
      }

      const fw = snap.filterwheel;
      if (fw?.connected) {
        const names = fw.names || [];
        const curName = names[fw.position] || `Slot ${fw.position}`;
        $("fw-current-pill").textContent = curName;
        $("chip-filter-val").textContent = curName;
        $("tel-strip-filter").textContent = curName;
        const sig = JSON.stringify({ names, pos: fw.position });
        if (sig !== state.renderedFwSig) {
          state.renderedFwSig = sig;
          renderFilterButtons(names, fw.position);
          const sel = $("seq-filter"), prev = sel.value || "-1";
          sel.innerHTML = '<option value="-1">Keep current filter</option>' + names.map((n, i) => `<option value="${i}">${escapeHtml(n || `Slot ${i}`)}</option>`).join("");
          sel.value = prev;
        }
      }

      const switches = snap.switches || [];
      if (switches.length > 0) {
        const dew = switches[0];
        const dewLbl = dew.state ? `${Math.round(dew.value)}%` : "Off";
        $("sw-state-pill").textContent = dewLbl;
        $("chip-dew-val").textContent = dewLbl;
        const sig = JSON.stringify(switches);
        if (sig !== state.renderedSwSig && !document.activeElement?.matches?.(".dew-slider")) {
          state.renderedSwSig = sig;
          renderSwitches(switches);
        }
      }

      const lx = snap.lx200;
      if (lx) {
        const running = Boolean(lx.running);
        $("lx200-state-pill").textContent = running ? `Port ${lx.port}` : "LX200 Off";
        $("lx200-state-pill").classList.toggle("badge-ok", running);
        $("btn-lx200-toggle").textContent = running ? "Stop LX200" : "Start LX200";
        $("lx200-active-box").hidden = !running;
        if (running) {
          $("lx200-endpoint").textContent = `${lx.ip}:${lx.port} (${lx.clients || 0} connected)`;
          const logEl = $("lx200-log"), logs = Array.isArray(lx.logs) ? lx.logs : [];
          if (logs.length) { logEl.textContent = logs.join("\n"); logEl.hidden = false; } else logEl.hidden = true;
        }
        $("lx200-error").hidden = running || !lx.error;
        if (!running && lx.error) $("lx200-error").textContent = `LX200 error: ${lx.error}`;
      }

      if (!$("panel-sky").hidden) {
        drawSkyChart(tel);
        if (Date.now() - state.lastTargetAltRefresh > 15000) renderCatalog();
      }
      if (!$("panel-more").hidden && Date.now() - state.lastLogsRefresh > 2500) refreshLogs();
    } catch {
    } finally {
      state.polling = false;
      schedulePoll(nextDelay);
    }
  }

  // ---- Site, Diagnostics & Planetarium Link ----
  $("btn-site-save").addEventListener("click", async () => {
    try { await apiPost("/api/telescope/site", { latitude: Number($("site-lat").value), longitude: Number($("site-lon").value), syncTime: true }); showToast("Location & clock saved."); }
    catch (err) { showToast(err.message, true); }
  });
  async function refreshLogs() {
    state.lastLogsRefresh = Date.now();
    try {
      const data = await apiGet("/api/logs?limit=80");
      const logs = data.logs || [];
      const tbody = $("log-tbody");
      if (!logs.length) { tbody.innerHTML = '<tr><td colspan="6" class="muted">No requests logged yet.</td></tr>'; return; }
      tbody.innerHTML = logs.map((e) => {
        const ok = e.status >= 200 && e.status < 300 && e.errorNumber === 0;
        return `<tr><td class="mono">${escapeHtml(e.ts)}</td><td class="mono"><strong>${escapeHtml(e.method)}</strong></td><td class="mono">${escapeHtml(e.path)}</td><td class="mono ${ok ? "ok-cell" : "err-cell"}">${escapeHtml(e.status || "ERR")} / ${Number(e.errorNumber)}</td><td class="mono">${escapeHtml(e.latencyMs)} ms</td><td class="mono">${escapeHtml(e.errorMessage || e.summary || "")}</td></tr>`;
      }).join("");
    } catch {}
  }
  $("btn-refresh-logs").addEventListener("click", refreshLogs);
  $("btn-clear-logs").addEventListener("click", async () => { await apiPost("/api/logs/clear"); refreshLogs(); });
  $("btn-run-action").addEventListener("click", async () => {
    const action = $("action-name").value.trim(), parameters = $("action-params").value;
    if (!action) { showToast("Enter an action name first.", true); return; }
    const out = $("action-output");
    try {
      const d = await apiPost("/api/telescope/action", { action, parameters });
      out.textContent = typeof d.result === "string" ? d.result : JSON.stringify(d.result, null, 2);
      out.hidden = false; refreshLogs();
    } catch (e) { out.textContent = `Error: ${e.message}`; out.hidden = false; }
  });

  function launchSkyApp() {
    const tel = state.latestStatus?.telescope;
    const host = state.hostLabel || "", port = Number($("input-port").value || 32323);
    const lat = typeof tel?.siteLatitude === "number" ? tel.siteLatitude : Number($("site-lat").value || 37.7749);
    const lon = typeof tel?.siteLongitude === "number" ? tel.siteLongitude : Number($("site-lon").value || -122.4194);
    let ra = typeof tel?.ra === "number" ? tel.ra : NaN;
    let dec = typeof tel?.dec === "number" ? tel.dec : NaN;
    if (typeof state.targetRa === "number" && typeof state.targetDec === "number") {
      const c = offsetCoords({ ra: state.targetRa, dec: state.targetDec }, state.frameOffsetX, state.frameOffsetY);
      if (c) { ra = c.ra; dec = c.dec; }
    }
    if (window.AndroidBridge?.openSkyApp) window.AndroidBridge.openSkyApp(host, port, lat, lon, ra, dec, isNightVision());
    else showToast("Install S30 Pro Sky APK on your phone to open the star map.", true);
  }
  $("btn-header-sky").addEventListener("click", launchSkyApp);
  $("btn-open-sky-app").addEventListener("click", launchSkyApp);
  $("btn-more-open-sky").addEventListener("click", launchSkyApp);
  $("btn-lx200-copy").addEventListener("click", async () => {
    const lx = state.latestStatus?.lx200;
    const addr = lx ? `${lx.ip}:${lx.port}` : "";
    if (!addr) return;
    try { await navigator.clipboard.writeText(addr); showToast(`Copied ${addr}`); } catch { showToast(addr); }
  });
  $("btn-lx200-toggle").addEventListener("click", async () => {
    const cur = Boolean(state.latestStatus?.lx200?.running);
    try {
      const lx = await apiPost("/api/lx200/toggle", { enabled: !cur });
      if (state.latestStatus) state.latestStatus.lx200 = lx;
      const endpoint = `${lx.ip}:${lx.port}`;
      window.AndroidBridge?.setLx200KeepAlive?.(Boolean(lx.running), endpoint);
      showToast(lx.running ? `LX200 bridge active on ${endpoint}` : "LX200 bridge stopped.");
      schedulePoll(120);
    } catch (err) { showToast(err.message, true); }
  });

  window.onCameraDeepLink = async (link) => {
    if (!link) return;
    if (typeof link.night === "boolean") setNightVision(link.night);
    if (link.switchTo === "shoot") selectTab($("tab-shoot"));
    if (!state.attached && link.host) await connectManual(link.host, link.port || 32323);
    if (link.action === "goto" && typeof link.ra === "number" && typeof link.dec === "number") {
      $("goto-ra").value = link.ra.toFixed(3); $("goto-dec").value = link.dec.toFixed(3);
      await sendGoTo(link.ra, link.dec, link.target || "Sky target");
    }
  };

  // ---- In-App GitHub Updater ----
  function fmtBytes(n) {
    if (!n || n <= 0) return "";
    if (n >= 1048576) return `${(n / 1048576).toFixed(1)} MB`;
    if (n >= 1024) return `${Math.round(n / 1024)} KB`;
    return `${n} B`;
  }

  function autoOtaEnabled() {
    try { return localStorage.getItem("s30pro-auto-ota") !== "0"; } catch { return true; }
  }

  function applyUpdateResult(res, silent = false) {
    const pill = $("update-state-pill");
    const status = $("update-status-text");
    const notes = $("update-notes");
    const btnCheck = $("btn-update-check");
    const btnOta = $("btn-update-ota");
    const btnInstall = $("btn-update-install");
    const btnReset = $("btn-update-reset-ota");
    const dot = $("more-update-dot");
    if (btnCheck) btnCheck.disabled = false;
    if (!res) return;

    if (btnReset) btnReset.hidden = !res.otaActive;
    const shownVer = res.activeOtaVersion || res.currentVersion;
    if (shownVer && pill && !res.otaAvailable && !res.updateAvailable) {
      pill.textContent = res.otaActive ? `v${shownVer} (OTA)` : `v${shownVer}`;
      pill.className = "badge";
    }

    let otaBannerAction = null;
    function showOtaBanner(text, btnLabel, action) {
      const banner = $("ota-ready-banner");
      const txt = $("ota-ready-text");
      const btn = $("btn-ota-banner-apply");
      if (!banner || !txt || !btn) return;
      txt.textContent = text;
      btn.textContent = btnLabel;
      otaBannerAction = action;
      banner.hidden = false;
    }

    if (res.otaAvailable) {
      if (dot) dot.hidden = false;
      if (pill) { pill.textContent = `UI v${res.otaLatestVersion}`; pill.className = "badge is-good"; }
      const sizeStr = res.otaSizeBytes ? ` (${fmtBytes(res.otaSizeBytes)})` : "";
      if (status) status.textContent = `Web-only live update v${res.otaLatestVersion} ready${sizeStr} — applies instantly with NO APK download.`;
      if (notes) {
        if (res.otaNotes) { notes.textContent = res.otaNotes.slice(0, 340); notes.hidden = false; }
        else notes.hidden = true;
      }
      if (btnOta) { btnOta.textContent = "Update Now"; btnOta.hidden = false; }
      if (btnInstall) btnInstall.hidden = true;
      showOtaBanner(
        `Web-only live update v${res.otaLatestVersion} ready — no APK download needed.`,
        "Update Now",
        () => {
          if (window.AndroidBridge?.applyOtaUpdate) {
            const b = $("btn-ota-banner-apply");
            if (b) b.disabled = true;
            window.AndroidBridge.applyOtaUpdate("__onAlpacaOtaApplied");
          }
        }
      );
      if (silent && autoOtaEnabled() && window.AndroidBridge?.applyOtaUpdate) {
        if (status) status.textContent = `Applying web-only live update v${res.otaLatestVersion}…`;
        window.AndroidBridge.applyOtaUpdate("__onAlpacaOtaAppliedSilent");
      } else if (!silent) {
        showToast(`Web-only live update v${res.otaLatestVersion} ready (no APK needed).`, false);
      }
    } else if (res.otaNeedsNative) {
      if (dot) dot.hidden = false;
      const targetVer = res.latestVersion || res.otaLatestVersion || "";
      if (pill) { pill.textContent = `v${targetVer} APK`; pill.className = "badge is-good"; }
      const sizeStr = res.sizeBytes ? ` (${fmtBytes(res.sizeBytes)})` : "";
      const why = res.otaNeedsNativeReason || (res.otaMinNativeCode ? `Requires native APK code ${res.otaMinNativeCode}+` : "Contains native Kotlin changes");
      if (status) status.textContent = `Native APK update v${targetVer} required${sizeStr} — ${why}. Android only allows Kotlin changes via APK install.`;
      if (notes) {
        const parts = [];
        if (res.notes || res.otaNotes) parts.push((res.notes || res.otaNotes).slice(0, 300));
        if (res.sha256) parts.push(`SHA-256: ${res.sha256.slice(0, 16)}…`);
        if (parts.length) { notes.textContent = parts.join("\n"); notes.hidden = false; }
        else notes.hidden = true;
      }
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) { btnInstall.textContent = "APK ↗"; btnInstall.hidden = false; }
      showOtaBanner(
        `Native APK v${targetVer} required (${why}) — install via APK or Obtainium.`,
        "Get APK ↗",
        () => {
          if (window.AndroidBridge?.installAppUpdate) window.AndroidBridge.installAppUpdate("__onAlpacaUpdateInstall", "");
        }
      );
      if (!silent) showToast(`Native APK v${targetVer} required (${why}).`, false);
    } else if (res.updateAvailable && !res.otaAvailable && res.otaOk === false) {
      if (dot) dot.hidden = false;
      if (pill) { pill.textContent = `v${res.latestVersion} · OTA err`; pill.className = "badge badge-warn"; }
      const errDetail = res.otaError || "Could not load ota.json";
      if (status) status.textContent = `Update v${res.latestVersion} found, but live OTA manifest check failed (${errDetail}). Retry Check on internet, or use APK.`;
      if (notes) {
        const parts = [];
        if (res.notes) parts.push(res.notes.slice(0, 260));
        parts.push(`OTA error: ${errDetail}`);
        notes.textContent = parts.join("\n");
        notes.hidden = false;
      }
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) { btnInstall.textContent = "APK ↗"; btnInstall.hidden = false; }
      showOtaBanner(
        `Live OTA check failed (${errDetail}) — retry or download v${res.latestVersion}.`,
        "Get APK ↗",
        () => {
          if (window.AndroidBridge?.installAppUpdate) window.AndroidBridge.installAppUpdate("__onAlpacaUpdateInstall", "");
        }
      );
      if (!silent) showToast(`OTA check failed: ${errDetail}`, true);
    } else if (res.updateAvailable && !res.otaAvailable) {
      if (dot) dot.hidden = false;
      if (pill) { pill.textContent = `v${res.latestVersion}`; pill.className = "badge is-good"; }
      const sizeStr = res.sizeBytes ? ` (${fmtBytes(res.sizeBytes)})` : "";
      if (status) status.textContent = `Update v${res.latestVersion} available${sizeStr} (no compatible live OTA bundle reported).`;
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) { btnInstall.textContent = "APK ↗"; btnInstall.hidden = false; }
      if (!silent) showToast(`Update v${res.latestVersion} available.`, false);
    } else if (res.ok || res.otaOk) {
      if (dot) dot.hidden = true;
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) btnInstall.hidden = true;
      if (notes) notes.hidden = true;
      if ($("ota-ready-banner")) $("ota-ready-banner").hidden = true;
      if (status) status.textContent = res.otaActive
        ? `Up to date on web-only live UI v${res.activeOtaVersion} (native v${res.currentVersion}).`
        : `You're up to date on v${res.currentVersion}.`;
      if (!silent) showToast("Already on the latest version.", false);
    } else if (!silent) {
      if (status) status.textContent = res.error || res.otaError || "Could not check GitHub Releases.";
      if (res.offline) showToast("Offline — connect to internet to check updates.", true);
      else if (res.error || res.otaError) showToast(res.error || res.otaError, true);
    }
    window.__otaBannerActionRef = otaBannerAction;
  }

  window.__onAlpacaUpdateCheck = (res) => applyUpdateResult(res, false);
  window.__onAlpacaUpdateCheckSilent = (res) => applyUpdateResult(res, true);
  window.__onAlpacaOtaApplied = (res) => {
    const btnOta = $("btn-update-ota");
    if (btnOta) btnOta.disabled = false;
    const bannerBtn = $("btn-ota-banner-apply");
    if (bannerBtn) bannerBtn.disabled = false;
    if (res?.ok) {
      showToast(`Updated to v${res.appliedVersion}! Reloading…`, false);
      setTimeout(() => { window.AndroidBridge?.reloadApp?.() || location.reload(); }, 650);
    } else {
      $("update-status-text").textContent = res?.error || "Live update failed.";
      showToast(res?.error || "Live update failed.", true);
    }
  };
  window.__onAlpacaOtaAppliedSilent = (res) => {
    if (res?.ok) {
      const reloadNow = () => window.AndroidBridge?.reloadApp?.() || location.reload();
      const btnOta = $("btn-update-ota");
      if (btnOta) {
        btnOta.textContent = "Reload to Apply";
        btnOta.hidden = false;
        btnOta.onclick = reloadNow;
      }
      const banner = $("ota-ready-banner");
      const txt = $("ota-ready-text");
      const bannerBtn = $("btn-ota-banner-apply");
      if (banner && txt && bannerBtn) {
        txt.textContent = `Live update v${res.appliedVersion} ready — tap Apply Now (no APK download).`;
        bannerBtn.textContent = "Apply Now";
        bannerBtn.disabled = false;
        banner.hidden = false;
        window.__otaBannerActionRef = reloadNow;
      }
      $("update-status-text").textContent = `Live update v${res.appliedVersion} downloaded & verified! Tap Apply Now.`;
      showToast(`Live update v${res.appliedVersion} ready — tap Apply Now at top.`, false);
    }
  };
  window.__onAlpacaOtaReset = (res) => {
    if (res?.ok) {
      showToast("Reset to built-in UI. Reloading…", false);
      setTimeout(() => { window.AndroidBridge?.reloadApp?.() || location.reload(); }, 500);
    }
  };
  window.__onAlpacaUpdateInstall = (res) => {
    const btnInstall = $("btn-update-install");
    const status = $("update-status-text");
    if (btnInstall) btnInstall.disabled = false;
    if (res?.ok) {
      if (status) status.textContent = `Opened v${res.latestVersion} APK download in your browser.`;
      showToast("Download started in browser.", false);
    } else {
      if (status) status.textContent = res?.error || "Could not open download link.";
      showToast(res?.error || "Could not open download link.", true);
    }
  };

  function bindUpdater() {
    $("btn-ota-banner-apply")?.addEventListener("click", () => {
      if (typeof window.__otaBannerActionRef === "function") window.__otaBannerActionRef();
      else window.AndroidBridge?.reloadApp?.() || location.reload();
    });

    const autoBox = $("opt-auto-ota");
    if (autoBox) {
      autoBox.checked = autoOtaEnabled();
      autoBox.addEventListener("change", () => {
        try { localStorage.setItem("s30pro-auto-ota", autoBox.checked ? "1" : "0"); } catch {}
        showToast(autoBox.checked ? "Auto live UI updates enabled." : "Auto live UI updates disabled.");
      });
    }

    let cur = null;
    try {
      const raw = window.AndroidBridge?.getAppVersion?.();
      if (raw) cur = JSON.parse(raw);
    } catch {}
    if (cur?.versionName) {
      const shown = cur.otaVersion || cur.versionName;
      $("update-state-pill").textContent = cur.otaActive ? `v${shown} (OTA)` : `v${shown}`;
      if ($("btn-update-reset-ota")) $("btn-update-reset-ota").hidden = !cur.otaActive;
    }

    $("btn-update-check")?.addEventListener("click", () => {
      if (!window.AndroidBridge?.checkAppUpdate) {
        $("update-status-text").textContent = "Live OTA updater runs inside the installed Android APK.";
        return;
      }
      $("btn-update-check").disabled = true;
      $("update-status-text").textContent = "Checking GitHub Releases…";
      window.AndroidBridge.checkAppUpdate("__onAlpacaUpdateCheck");
    });

    $("btn-update-ota")?.addEventListener("click", () => {
      if (!window.AndroidBridge?.applyOtaUpdate) return;
      $("btn-update-ota").disabled = true;
      $("update-status-text").textContent = "Downloading & verifying live UI bundle…";
      window.AndroidBridge.applyOtaUpdate("__onAlpacaOtaApplied");
    });

    $("btn-update-reset-ota")?.addEventListener("click", () => {
      window.AndroidBridge?.resetOtaUpdate?.("__onAlpacaOtaReset");
    });

    $("btn-update-install")?.addEventListener("click", () => {
      if (!window.AndroidBridge?.installAppUpdate) return;
      $("btn-update-install").disabled = true;
      window.AndroidBridge.installAppUpdate("__onAlpacaUpdateInstall", "");
    });

    $("btn-update-releases")?.addEventListener("click", () => {
      if (window.AndroidBridge?.openReleasesPage) window.AndroidBridge.openReleasesPage();
      else window.open("https://github.com/Fryedrocket/seestar-s30-apps/releases", "_blank", "noopener");
    });

    $("btn-update-obtainium")?.addEventListener("click", () => {
      const url = "obtainium://add/https://github.com/Fryedrocket/seestar-s30-apps";
      if (window.AndroidBridge?.openObtainium) {
        window.AndroidBridge.openObtainium(url);
      } else {
        window.open(url, "_blank", "noopener");
      }
      showToast("Opening Obtainium (for one-tap native APK updates).", false);
    });

    if (window.AndroidBridge?.checkAppUpdate) {
      setTimeout(() => {
        try { window.AndroidBridge.checkAppUpdate("__onAlpacaUpdateCheckSilent"); } catch {}
      }, 3500);
    }
  }

  // ---- Init ----
  async function init() {
    try {
      const p = JSON.parse(localStorage.getItem("s30pro-cam-prefs") || "{}");
      for (const id of [0, 1]) {
        if (p[id]?.exp) state.cams[id].exp = p[id].exp;
        if (p[id]?.gain != null) state.cams[id].gain = p[id].gain;
        if (p[id]?.bin) state.cams[id].bin = p[id].bin;
      }
      if (localStorage.getItem("s30pro-night-vision") === "1") setNightVision(true);
      const savedMode = localStorage.getItem("s30pro-view-mode");
      setViewMode(savedMode === "tele" || savedMode === "wide" ? savedMode : "dual");
    } catch { setViewMode("dual"); }
    renderCatalog(); drawSkyChart(null); drawAfCurve(null);
    syncCamStripLabels(0); syncCamStripLabels(1);
    bindUpdater();
    try {
      const data = await apiGet("/api/session");
      if (data.lastHost && !$("input-host").value) $("input-host").value = data.lastHost;
      if (data.lastPort) $("input-port").value = String(data.lastPort);
      applySession(data.session);
      if (data.session?.attached) {
        await pollStatus();
        const cams = state.latestStatus?.cameras || {};
        const toPull = [0, 1].filter((id) => cams[id]?.connected && (cams[id]?.imageReady || (cams[id]?.frameSeq || 0) > 0));
        if (toPull.length) await Promise.allSettled(toPull.map((id) => pullFrame(id, false)));
      }
    } catch {}
    try {
      const rawLink = window.AndroidBridge?.consumePendingDeepLink?.();
      if (rawLink) await window.onCameraDeepLink(JSON.parse(rawLink));
    } catch {}
    schedulePoll(900);
  }
  init();
})();
