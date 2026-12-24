/* S30 Pro Sky — Interactive Full-Screen Planetarium Controller (v1.1.0) */
(() => {
  "use strict";

  const {
    DEG, normDeg, normHours, dateToJD, lstHours, eqToAltAz, altAzToEq, eclToEq,
    computeSolarSystem, parseSizeArcmin, projectAltAz, angSepDeg, bvToColor, fmtRA, fmtDec
  } = window.SkyMath;
  const { STARS, CONSTELLATIONS, DSOS, MILKY_WAY } = window.SkyCatalog;

  const starById = Object.create(null);
  const starObjects = STARS.map(([id, name, ra, dec, mag, bv]) => {
    const obj = { id, name, type: "Star", ra, dec, mag, bv, size: "" };
    starById[id] = obj;
    return obj;
  });
  const dsoObjects = DSOS.map(([id, name, type, ra, dec, mag, size]) => {
    const dim = parseSizeArcmin ? parseSizeArcmin(size) : { maj: 0, min: 0 };
    return {
      id, name, type, ra, dec, mag, size, maj: dim.maj, min: dim.min,
      displayName: name.startsWith(id) ? name : `${id} · ${name}`
    };
  });
  const constellationObjects = CONSTELLATIONS.map((c) => ({
    id: c.name, name: c.name, type: "Constellation", ra: c.ra, dec: c.dec, mag: 0, size: "Constellation", displayName: `${c.name} (Constellation)`
  }));

  const SHOWCASE_IDS = new Set([
    "M42", "M31", "M45", "M8", "M13", "M17", "M20", "M27", "M33", "M44",
    "M51", "M57", "M63", "M64", "M81", "M82", "M101", "M104", "M1",
    "NGC 7000", "NGC 2237", "NGC 6960", "NGC 6992", "NGC 2024", "IC 434",
    "NGC 869", "NGC 253", "C 14", "NGC 7293", "IC 1805", "IC 1396"
  ]);

  const ICONIC_REGIONS = [
    { name: "Orion", ra: 5.588, dec: -2.0, weight: 1.25 },
    { name: "Cygnus", ra: 20.75, dec: 42.5, weight: 1.15 },
    { name: "Sagittarius", ra: 18.06, dec: -24.0, weight: 1.2 },
    { name: "Andromeda", ra: 0.712, dec: 40.5, weight: 1.1 },
    { name: "Taurus", ra: 4.15, dec: 21.5, weight: 1.05 },
    { name: "Ursa Major", ra: 11.4, dec: 57.0, weight: 0.98 },
    { name: "Scorpius", ra: 16.49, dec: -26.4, weight: 0.95 },
    { name: "Lyra", ra: 18.8, dec: 35.0, weight: 0.96 },
  ];

  const state = {
    lat: 37.7749,
    lon: -122.4194,
    timeOffsetHours: 0,
    centerAlt: 42,
    centerAz: 180,
    fovDeg: 76,
    hasCustomView: false,
    arMode: false,
    connected: false,
    mountConnected: false,
    host: "",
    port: 32323,
    scope: null, // { ra, dec, alt, az, tracking, slewing, atPark }
    selected: null,
    searchCat: "up",
    layers: {
      constellations: true,
      dsos: true,
      milkyway: true,
      grid: true,
      ecliptic: true,
      telrad: false,
      fov: true,
      lock: false,
    },
    mosaic: {
      enabled: false,
      rows: 1,
      cols: 1,
      overlapPct: 20,
      overlapYPct: 20,
      rotDeg: 0,
      guide: "thirds",
      offRaDeg: 0,
      offDecDeg: 0,
      panels: [],
      selectedId: null,
      panelSeq: 1,
      customLayout: false,
      anchorObjId: null,
    },
    planets: [],
    lastPlanetCalcMs: 0,
    hitTargets: [],
    panelHitTargets: [],
    toastTimer: null,
    pollTimer: null,
    cbSeq: 0,
    callbacks: Object.create(null),
  };

  const $ = (id) => document.getElementById(id);
  const canvas = $("sky-canvas");
  const ctx = canvas.getContext("2d");

  // ---- Native Bridge Helper ----
  window.__skyCb = (id, data) => {
    const fn = state.callbacks[id];
    if (fn) {
      delete state.callbacks[id];
      fn(data);
    }
  };

  function callNative(method, ...args) {
    return new Promise((resolve) => {
      if (!window.SkyNative || typeof window.SkyNative[method] !== "function") {
        resolve({ error: "Native bridge unavailable" });
        return;
      }
      const id = `cb_${++state.cbSeq}`;
      state.callbacks[id] = resolve;
      window.SkyNative[method](...args, id);
    });
  }

  function escapeHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function showToast(msg, isError = false) {
    const el = $("toast");
    el.textContent = msg;
    el.classList.toggle("is-error", isError);
    el.hidden = false;
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => { el.hidden = true; }, isError ? 4800 : 2800);
  }

  function isNight() {
    return document.documentElement.dataset.theme === "night-vision";
  }

  function setNight(enabled) {
    if (enabled) {
      document.documentElement.dataset.theme = "night-vision";
      $("btn-night").setAttribute("aria-pressed", "true");
    } else {
      delete document.documentElement.dataset.theme;
      $("btn-night").setAttribute("aria-pressed", "false");
    }
    try { window.SkyNative?.savePrefs(state.lat, state.lon, enabled); } catch {}
    if (state.selected && !$("object-card").hidden) drawAltCurve(state.selected);
    render();
  }

  function effectiveDate() {
    return new Date(Date.now() + state.timeOffsetHours * 3600000);
  }

  function refreshPlanetsIfNeeded(nowDate) {
    const ms = nowDate.getTime();
    if (!state.planets.length || Math.abs(ms - state.lastPlanetCalcMs) > 60000) {
      state.planets = computeSolarSystem(nowDate);
      state.lastPlanetCalcMs = ms;
    }
  }

  function allSearchableObjects() {
    return [...state.planets, ...dsoObjects, ...constellationObjects, ...starObjects.filter((s) => s.mag <= 2.8)];
  }

  function compassDir(azDeg) {
    const dirs = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"];
    return dirs[Math.round(normDeg(azDeg) / 45) % 8];
  }

  function autoAimRichestRegion() {
    const lst = lstHours(effectiveDate(), state.lon);
    let best = null;
    let bestScore = -1;
    for (const reg of ICONIC_REGIONS) {
      const hz = eqToAltAz(reg.ra, reg.dec, lst, state.lat);
      if (hz.alt < 20) continue;
      const score = Math.sin(hz.alt * DEG) * reg.weight;
      if (score > bestScore) {
        bestScore = score;
        best = hz;
      }
    }
    if (best) {
      state.centerAlt = Math.max(24, Math.min(72, best.alt));
      state.centerAz = best.az;
    } else {
      state.centerAlt = 45;
      state.centerAz = 180;
    }
  }

  // ---- Screen-Space Label Collision Resolver ----
  function boxesOverlap(a, b, pad = 2) {
    return !(
      a.x2 + pad < b.x1 ||
      b.x2 + pad < a.x1 ||
      a.y2 + pad < b.y1 ||
      b.y2 + pad < a.y1
    );
  }

  function tryPlaceLabel(cand, placed, w, h) {
    ctx.font = cand.font;
    const tw = ctx.measureText(cand.text).width;
    const th = cand.fontSize || 11;
    const off = (cand.r || 4) + 5;
    const marginTop = 52;
    const marginBot = 58;
    const marginSide = 10;

    let slots;
    if (cand.centered) {
      slots = [
        { x: cand.x - tw / 2, y: cand.y + th * 0.35, align: "center", drawX: cand.x },
        { x: cand.x - tw / 2, y: cand.y - off - 2, align: "center", drawX: cand.x },
        { x: cand.x - tw / 2, y: cand.y + off + th, align: "center", drawX: cand.x },
      ];
    } else {
      slots = [
        { x: cand.x + off, y: cand.y + th * 0.35, align: "left", drawX: cand.x + off },
        { x: cand.x - off - tw, y: cand.y + th * 0.35, align: "right", drawX: cand.x - off },
        { x: cand.x - tw / 2, y: cand.y - off - 2, align: "center", drawX: cand.x },
        { x: cand.x - tw / 2, y: cand.y + off + th, align: "center", drawX: cand.x },
      ];
      if (cand.force) {
        slots.push(
          { x: cand.x + off, y: cand.y - off, align: "left", drawX: cand.x + off },
          { x: cand.x - off - tw, y: cand.y + off + th, align: "right", drawX: cand.x - off }
        );
      }
    }

    for (const s of slots) {
      const box = { x1: s.x, y1: s.y - th + 1, x2: s.x + tw, y2: s.y + 2 };
      if (box.x1 < marginSide || box.x2 > w - marginSide || box.y1 < marginTop || box.y2 > h - marginBot) continue;
      if (!cand.force && placed.some((b) => boxesOverlap(box, b, cand.pad ?? 3))) continue;
      if (cand.force && placed.some((b) => boxesOverlap(box, b, 1)) && s !== slots[slots.length - 1]) continue;
      placed.push(box);
      return { x: s.drawX, y: s.y, align: s.align };
    }
    return null;
  }

  // ---- Moon Phase Renderer ----
  function drawMoonDisk(x, y, rad, pl, night) {
    const phase = typeof pl.phase === "number" ? pl.phase : 0.5;
    const waxing = pl.waxing !== false;
    ctx.save();
    ctx.beginPath();
    ctx.arc(x, y, rad, 0, Math.PI * 2);
    ctx.fillStyle = night ? "#2b0808" : "#1e293b";
    ctx.fill();
    ctx.strokeStyle = night ? "rgba(255,95,95,0.6)" : "rgba(226,232,240,0.45)";
    ctx.lineWidth = 0.8;
    ctx.stroke();

    // Clip to Moon disk and draw illuminated side
    ctx.clip();
    ctx.fillStyle = night ? "#ff6868" : "#e2e8f0";
    ctx.beginPath();
    if (waxing) {
      ctx.arc(x, y, rad, -Math.PI / 2, Math.PI / 2, false);
    } else {
      ctx.arc(x, y, rad, Math.PI / 2, -Math.PI / 2, false);
    }
    ctx.closePath();
    ctx.fill();

    // Terminator ellipse: transitions from crescent (phase<0.5) to gibbous (phase>0.5)
    const k = Math.abs(phase * 2 - 1);
    const termRx = Math.max(0.2, rad * k);
    ctx.beginPath();
    ctx.ellipse(x, y, termRx, rad, 0, 0, Math.PI * 2);
    if (phase < 0.5) {
      ctx.fillStyle = night ? "#2b0808" : "#1e293b";
    } else {
      ctx.fillStyle = night ? "#ff6868" : "#e2e8f0";
    }
    ctx.fill();
    ctx.restore();
  }

  // ---- Canvas Sizing ----
  function resizeCanvas() {
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = window.innerWidth;
    const h = window.innerHeight;
    canvas.width = Math.max(1, Math.round(w * dpr));
    canvas.height = Math.max(1, Math.round(h * dpr));
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    render();
  }
  window.addEventListener("resize", resizeCanvas);

  // ---- Main Sky Renderer ----
  function render() {
    const w = window.innerWidth;
    const h = window.innerHeight;
    const cx = w / 2;
    const cy = h / 2;
    const minDim = Math.min(w, h);
    const scale = minDim / (2 * Math.tan((state.fovDeg * DEG) / 4));
    const night = isNight();

    const nowDate = effectiveDate();
    const dDays = dateToJD(nowDate) - 2451543.5;
    const lst = lstHours(nowDate, state.lon);
    refreshPlanetsIfNeeded(nowDate);

    // Sky gradient backdrop
    const bgGrad = ctx.createRadialGradient(cx, cy, minDim * 0.04, cx, cy, Math.max(w, h) * 0.85);
    if (night) {
      bgGrad.addColorStop(0, "#140303");
      bgGrad.addColorStop(1, "#040101");
    } else {
      bgGrad.addColorStop(0, "#0c172c");
      bgGrad.addColorStop(0.65, "#060d1a");
      bgGrad.addColorStop(1, "#03060c");
    }
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, w, h);

    const projEq = (ra, dec) => {
      const hz = eqToAltAz(ra, dec, lst, state.lat);
      const p = projectAltAz(hz.alt, hz.az, state.centerAlt, state.centerAz, scale);
      if (!p) return null;
      return { x: cx + p.x, y: cy + p.y, alt: hz.alt, az: hz.az };
    };

    const projHz = (alt, az) => {
      const p = projectAltAz(alt, az, state.centerAlt, state.centerAz, scale);
      return p ? { x: cx + p.x, y: cy + p.y } : null;
    };

    // Soft Milky Way Band (two layered strokes for natural softness)
    if (state.layers.milkyway) {
      ctx.save();
      ctx.lineCap = "round";
      ctx.lineJoin = "round";
      for (const [lwDeg, alpha] of [[18, 0.045], [8, 0.055]]) {
        ctx.strokeStyle = night ? `rgba(180,35,35,${alpha})` : `rgba(148,191,255,${alpha})`;
        ctx.lineWidth = Math.max(18, (lwDeg * DEG) * scale);
        ctx.beginPath();
        let started = false;
        for (const [mra, mdec] of MILKY_WAY) {
          const p = projEq(mra, mdec);
          if (p && Math.abs(p.x - cx) < w * 1.4 && Math.abs(p.y - cy) < h * 1.4) {
            if (!started) { ctx.moveTo(p.x, p.y); started = true; }
            else ctx.lineTo(p.x, p.y);
          } else {
            started = false;
          }
        }
        ctx.stroke();
      }
      ctx.restore();
    }

    // Alt/Az Grid & Ecliptic Line
    if (state.layers.grid) {
      ctx.save();
      ctx.strokeStyle = night ? "rgba(255,70,70,0.14)" : "rgba(148,163,184,0.13)";
      ctx.lineWidth = 1;
      for (const alt of [15, 30, 45, 60, 75]) {
        ctx.beginPath();
        let on = false;
        for (let az = 0; az <= 360; az += 6) {
          const p = projHz(alt, az);
          if (p && Math.abs(p.x - cx) < w * 1.5 && Math.abs(p.y - cy) < h * 1.5) {
            if (!on) { ctx.moveTo(p.x, p.y); on = true; } else ctx.lineTo(p.x, p.y);
          } else { on = false; }
        }
        ctx.stroke();
      }
      for (let az = 0; az < 360; az += 30) {
        ctx.beginPath();
        let on = false;
        for (let alt = 0; alt <= 90; alt += 5) {
          const p = projHz(alt, az);
          if (p && Math.abs(p.x - cx) < w * 1.5 && Math.abs(p.y - cy) < h * 1.5) {
            if (!on) { ctx.moveTo(p.x, p.y); on = true; } else ctx.lineTo(p.x, p.y);
          } else { on = false; }
        }
        ctx.stroke();
      }

      ctx.restore();
    }

    // Subtle dashed Ecliptic path (independent layer)
    if (state.layers.ecliptic && typeof eclToEq === "function") {
      ctx.save();
      ctx.strokeStyle = night ? "rgba(255,140,80,0.3)" : "rgba(250,204,21,0.26)";
      ctx.lineWidth = 1.15;
      ctx.setLineDash([5, 6]);
      ctx.beginPath();
      let eon = false;
      for (let elon = 0; elon <= 360; elon += 5) {
        const eq = eclToEq(elon, 0, dDays);
        const p = projEq(eq.ra, eq.dec);
        if (p && Math.abs(p.x - cx) < w * 1.5 && Math.abs(p.y - cy) < h * 1.5) {
          if (!eon) { ctx.moveTo(p.x, p.y); eon = true; } else ctx.lineTo(p.x, p.y);
        } else { eon = false; }
      }
      ctx.stroke();
      ctx.setLineDash([]);
      ctx.restore();
    }

    // Horizon line (Alt = 0)
    ctx.save();
    ctx.strokeStyle = night ? "rgba(255,82,82,0.55)" : "rgba(56,189,248,0.42)";
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    let hon = false;
    for (let az = 0; az <= 360; az += 3) {
      const p = projHz(0, az);
      if (p && Math.abs(p.x - cx) < w * 2.2 && Math.abs(p.y - cy) < h * 2.2) {
        if (!hon) { ctx.moveTo(p.x, p.y); hon = true; } else ctx.lineTo(p.x, p.y);
      } else { hon = false; }
    }
    ctx.stroke();
    ctx.restore();

    const labelQueue = [];
    const placedBoxes = [];

    // Cardinal compass labels along horizon (high priority so they read clearly)
    for (const [label, az] of [["N", 0], ["NE", 45], ["E", 90], ["SE", 135], ["S", 180], ["SW", 225], ["W", 270], ["NW", 315]]) {
      const isMain = label.length === 1;
      if (!isMain && state.fovDeg > 95) continue;
      const p = projHz(2.5, az);
      if (p && p.x > 16 && p.x < w - 16 && p.y > 52 && p.y < h - 60) {
        labelQueue.push({
          priority: isMain ? 86 : 45,
          text: label,
          x: p.x,
          y: p.y,
          r: 0,
          centered: true,
          font: isMain ? "700 12px ui-monospace, monospace" : "600 10px ui-monospace, monospace",
          fontSize: isMain ? 12 : 10,
          color: night ? "#ff6e6e" : (isMain ? "#38bdf8" : "#64748b"),
          pad: 4,
        });
      }
    }

    // Constellation Stick Figures
    if (state.layers.constellations) {
      ctx.save();
      ctx.strokeStyle = night ? "rgba(255,95,95,0.34)" : "rgba(125,211,252,0.3)";
      ctx.lineWidth = 1.15;
      for (const c of CONSTELLATIONS) {
        for (const [a, b] of c.lines) {
          const s1 = starById[a], s2 = starById[b];
          if (!s1 || !s2) continue;
          const p1 = projEq(s1.ra, s1.dec);
          const p2 = projEq(s2.ra, s2.dec);
          if (!p1 || !p2) continue;
          if (Math.hypot(p1.x - p2.x, p1.y - p2.y) > minDim * 1.4) continue;
          ctx.beginPath();
          ctx.moveTo(p1.x, p1.y);
          ctx.lineTo(p2.x, p2.y);
          ctx.stroke();
        }
      }
      ctx.restore();

      for (const c of CONSTELLATIONS) {
        const p = projEq(c.ra, c.dec);
        if (p && p.x > 24 && p.x < w - 24 && p.y > 58 && p.y < h - 66) {
          labelQueue.push({
            priority: 22,
            text: c.name.toUpperCase(),
            x: p.x,
            y: p.y,
            r: 0,
            centered: true,
            font: "600 9.5px system-ui, sans-serif",
            fontSize: 9.5,
            color: night ? "rgba(255,115,115,0.52)" : "rgba(148,163,184,0.52)",
            pad: 6,
          });
        }
      }
    }

    const hits = [];

    // Stars (with subtle radial glow halos for bright stars)
    for (const s of starObjects) {
      const p = projEq(s.ra, s.dec);
      if (!p || p.x < -16 || p.x > w + 16 || p.y < -16 || p.y > h + 16) continue;
      const r = Math.max(1.2, Math.min(4.6, 3.7 - s.mag * 0.62));
      const starCol = night ? "#ff6868" : bvToColor(s.bv);
      const alpha = p.alt < 0 ? 0.3 : 1;

      if (s.mag < 1.35) {
        const haloR = r * (s.mag < 0.2 ? 4.2 : 3.2);
        const halo = ctx.createRadialGradient(p.x, p.y, r * 0.4, p.x, p.y, haloR);
        halo.addColorStop(0, night ? "rgba(255,90,90,0.42)" : "rgba(226,240,255,0.34)");
        halo.addColorStop(1, "rgba(0,0,0,0)");
        ctx.save();
        ctx.globalAlpha = alpha;
        ctx.fillStyle = halo;
        ctx.beginPath();
        ctx.arc(p.x, p.y, haloR, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      ctx.save();
      ctx.fillStyle = starCol;
      ctx.globalAlpha = alpha;
      ctx.beginPath();
      ctx.arc(p.x, p.y, r, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      const isSelected = state.selected && state.selected.id === s.id && state.selected.type === "Star";
      if (isSelected || s.mag < 1.35 || (state.fovDeg < 52 && s.mag < 2.25)) {
        labelQueue.push({
          priority: isSelected ? 100 : (s.mag < 1.0 ? 74 : s.mag < 1.35 ? 68 : 48),
          text: s.name,
          x: p.x,
          y: p.y,
          r,
          font: s.mag < 1.2 ? "600 10.5px system-ui, sans-serif" : "500 10px system-ui, sans-serif",
          fontSize: 10.5,
          color: night ? "rgba(255,130,130,0.88)" : "rgba(226,232,240,0.86)",
          pad: 3,
          force: isSelected,
        });
      }
      if (s.mag < 2.8) hits.push({ x: p.x, y: p.y, obj: s, alt: p.alt, az: p.az, r: 16 });
    }

    // Deep-Sky Objects (M1-M110 + NGC/IC/Caldwell)
    if (state.layers.dsos) {
      for (const d of dsoObjects) {
        const isSelected = state.selected && state.selected.id === d.id;
        const isShowcase = SHOWCASE_IDS.has(d.id);
        if (!isSelected && state.fovDeg > 95 && d.mag > 7.5 && !isShowcase) continue;
        const p = projEq(d.ra, d.dec);
        if (!p || p.x < -22 || p.x > w + 22 || p.y < -22 || p.y > h + 22) continue;

        ctx.save();
        ctx.globalAlpha = p.alt < 0 ? 0.34 : 0.94;
        const majPx = d.maj > 0 ? ((d.maj / 60) * DEG * scale) * 0.5 : 0;
        const minPx = d.min > 0 ? ((d.min / 60) * DEG * scale) * 0.5 : majPx;
        if (d.type === "Galaxy") {
          const rx = Math.max(7.2, Math.min(260, majPx));
          const ry = Math.max(4.0, Math.min(200, minPx));
          ctx.fillStyle = night ? "rgba(255,80,80,0.16)" : "rgba(245,158,11,0.18)";
          ctx.strokeStyle = night ? "#ff5c5c" : "#f59e0b";
          ctx.lineWidth = rx > 18 ? 1.6 : 1.35;
          ctx.beginPath();
          ctx.ellipse(p.x, p.y, rx, ry, -0.45, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
        } else if (d.type === "Nebula") {
          const radX = Math.max(5.2, Math.min(260, majPx));
          const radY = Math.max(5.2, Math.min(220, minPx));
          const glowR = Math.max(12, radX * 1.18);
          const glow = ctx.createRadialGradient(p.x, p.y, 1, p.x, p.y, glowR);
          glow.addColorStop(0, night ? "rgba(255,70,70,0.22)" : "rgba(52,211,153,0.22)");
          glow.addColorStop(1, "rgba(0,0,0,0)");
          ctx.fillStyle = glow;
          ctx.beginPath();
          ctx.arc(p.x, p.y, glowR, 0, Math.PI * 2);
          ctx.fill();
          ctx.strokeStyle = night ? "#ff4c4c" : "#34d399";
          ctx.lineWidth = radX > 18 ? 1.6 : 1.35;
          if (radX > 9) {
            ctx.setLineDash([4, 3]);
            ctx.beginPath();
            ctx.ellipse(p.x, p.y, radX, radY, 0, 0, Math.PI * 2);
            ctx.stroke();
            ctx.setLineDash([]);
          } else {
            ctx.strokeRect(p.x - 5.2, p.y - 5.2, 10.4, 10.4);
          }
        } else {
          const rc = Math.max(5.2, Math.min(220, majPx));
          ctx.strokeStyle = night ? "#ff8547" : "#60a5fa";
          ctx.lineWidth = 1.25;
          ctx.setLineDash([2, 2]);
          ctx.beginPath();
          ctx.arc(p.x, p.y, rc, 0, Math.PI * 2);
          ctx.stroke();
          ctx.setLineDash([]);
        }
        ctx.restore();

        // Suppress tiny companion M43 when zoomed out past 14° so M42 reads cleanly
        const suppressM43 = d.id === "M43" && !isSelected && state.fovDeg > 14;
        const shouldLabel =
          isSelected ||
          (!suppressM43 && (
            state.fovDeg < 58 ||
            d.mag <= 7.2 ||
            isShowcase
          ));

        if (shouldLabel) {
          labelQueue.push({
            priority: isSelected ? 100 : (isShowcase && d.mag <= 6.8 ? 64 : d.id.startsWith("M") ? 56 : 42),
            text: d.id,
            x: p.x,
            y: p.y,
            r: 7,
            font: isSelected ? "700 10.5px ui-monospace, monospace" : "600 9.5px ui-monospace, monospace",
            fontSize: 10,
            color: night ? "#ff8585" : (d.type === "Galaxy" ? "#fcd34d" : d.type === "Nebula" ? "#6ee7b7" : "#93c5fd"),
            pad: 3,
            force: isSelected,
          });
        }
        hits.push({ x: p.x, y: p.y, obj: d, alt: p.alt, az: p.az, r: 18 });
      }
    }

    // Solar System (Sun, Moon with real phase terminator, Planets)
    for (const pl of state.planets) {
      const p = projEq(pl.ra, pl.dec);
      if (!p || p.x < -22 || p.x > w + 22 || p.y < -22 || p.y > h + 22) continue;
      ctx.save();
      ctx.globalAlpha = p.alt < 0 ? 0.38 : 1;
      const rad = pl.type === "Sun" || pl.type === "Moon" ? 9 : 4.8;
      if (pl.type === "Moon") {
        drawMoonDisk(p.x, p.y, rad, pl, night);
      } else {
        if (pl.type === "Sun") {
          const sunGlow = ctx.createRadialGradient(p.x, p.y, rad * 0.5, p.x, p.y, rad * 2.6);
          sunGlow.addColorStop(0, night ? "rgba(255,95,95,0.45)" : "rgba(253,224,71,0.42)");
          sunGlow.addColorStop(1, "rgba(0,0,0,0)");
          ctx.fillStyle = sunGlow;
          ctx.beginPath();
          ctx.arc(p.x, p.y, rad * 2.6, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.fillStyle = night ? "#ff5c5c" : pl.color;
        ctx.beginPath();
        ctx.arc(p.x, p.y, rad, 0, Math.PI * 2);
        ctx.fill();
        if (pl.name === "Saturn") {
          ctx.strokeStyle = night ? "#ff5c5c" : pl.color;
          ctx.lineWidth = 1.4;
          ctx.beginPath();
          ctx.ellipse(p.x, p.y, 10, 3.2, -0.35, 0, Math.PI * 2);
          ctx.stroke();
        }
      }
      ctx.restore();

      labelQueue.push({
        priority: 92,
        text: pl.name,
        x: p.x,
        y: p.y,
        r: rad + 2,
        font: "700 11px system-ui, sans-serif",
        fontSize: 11,
        color: night ? "#ff8080" : pl.color,
        pad: 4,
        force: true,
      });
      hits.push({ x: p.x, y: p.y, obj: pl, alt: p.alt, az: p.az, r: 22 });
    }

    // Selected object highlight ring
    if (state.selected) {
      const p = projEq(state.selected.ra, state.selected.dec);
      if (p) {
        ctx.save();
        ctx.strokeStyle = night ? "#ff8547" : "#facc15";
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(p.x, p.y, 14, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
        placedBoxes.push({ x1: p.x - 13, y1: p.y - 13, x2: p.x + 13, y2: p.y + 13 });
      }
    }

    // Telrad Aiming Circles (0.5°, 2°, 4°) at screen center
    if (state.layers.telrad) {
      ctx.save();
      ctx.strokeStyle = night ? "rgba(255,60,60,0.62)" : "rgba(239,68,68,0.62)";
      ctx.lineWidth = 1.3;
      for (const deg of [0.5, 2.0, 4.0]) {
        const rr = Math.max(4, (deg / 2) * DEG * scale);
        ctx.beginPath();
        ctx.arc(cx, cy, rr, 0, Math.PI * 2);
        ctx.stroke();
      }
      ctx.beginPath();
      ctx.moveTo(cx - 5, cy); ctx.lineTo(cx + 5, cy);
      ctx.moveTo(cx, cy - 5); ctx.lineTo(cx, cy + 5);
      ctx.stroke();
      ctx.restore();
    }

    // Framing Assistant / Mosaic Overlay (S30 Pro Telephoto 4.6° × 2.6° — arbitrary per-panel or grid)
    state.panelHitTargets = [];
    if (state.mosaic.enabled && state.mosaic.panels.length >= 1) {
      ctx.save();
      const fwPx = Math.max(14, 4.6 * DEG * scale);
      const fhPx = fwPx * (2.6 / 4.6);
      const guide = state.mosaic.guide || "thirds";
      for (const panel of state.mosaic.panels) {
        const pp = projEq(panel.ra, panel.dec);
        if (!pp) continue;
        const pRot = typeof panel.rotDeg === "number" ? panel.rotDeg : state.mosaic.rotDeg;
        const rotRad = -(pRot * DEG);
        const cosDecP = Math.max(0.15, Math.cos(panel.dec * DEG));
        const pDx = projEq(panel.ra + (0.2 / cosDecP) / 15, panel.dec);
        const pDy = projEq(panel.ra, Math.min(89.5, panel.dec + 0.2));
        state.panelHitTargets.push({
          id: panel.id,
          x: pp.x,
          y: pp.y,
          hw: fwPx / 2,
          hh: fhPx / 2,
          rotRad,
          jxx: pDx ? (pDx.x - pp.x) / 0.2 : 0,
          jyx: pDx ? (pDx.y - pp.y) / 0.2 : 0,
          jxy: pDy ? (pDy.x - pp.x) / 0.2 : 0,
          jyy: pDy ? (pDy.y - pp.y) / 0.2 : 0,
        });
        const isSel = state.mosaic.panels.length > 1 && panel.id === state.mosaic.selectedId;
        ctx.save();
        ctx.translate(pp.x, pp.y);
        ctx.rotate(rotRad);
        ctx.fillStyle = isSel
          ? (night ? "rgba(255,100,100,0.20)" : "rgba(250,204,21,0.16)")
          : (night ? "rgba(255,80,80,0.08)" : "rgba(56,189,248,0.09)");
        ctx.strokeStyle = isSel
          ? (night ? "#ff9595" : "#facc15")
          : (night ? "rgba(255,110,110,0.9)" : "rgba(56,189,248,0.92)");
        ctx.lineWidth = (state.mosaic.panels.length === 1 || isSel) ? 2.2 : 1.5;
        ctx.fillRect(-fwPx / 2, -fhPx / 2, fwPx, fhPx);
        ctx.strokeRect(-fwPx / 2, -fhPx / 2, fwPx, fhPx);

        // Internal composition guides when frame is readable
        if (fwPx >= 36 && guide !== "none") {
          ctx.strokeStyle = night ? "rgba(255,140,120,0.48)" : (guide === "golden" ? "rgba(250,204,21,0.52)" : "rgba(186,230,253,0.45)");
          ctx.lineWidth = 1;
          ctx.beginPath();
          if (guide === "thirds") {
            ctx.moveTo(-fwPx / 6, -fhPx / 2); ctx.lineTo(-fwPx / 6, fhPx / 2);
            ctx.moveTo(fwPx / 6, -fhPx / 2); ctx.lineTo(fwPx / 6, fhPx / 2);
            ctx.moveTo(-fwPx / 2, -fhPx / 6); ctx.lineTo(fwPx / 2, -fhPx / 6);
            ctx.moveTo(-fwPx / 2, fhPx / 6); ctx.lineTo(fwPx / 2, fhPx / 6);
          } else if (guide === "golden") {
            const gx = fwPx * 0.118, gy = fhPx * 0.118;
            ctx.moveTo(-gx, -fhPx / 2); ctx.lineTo(-gx, fhPx / 2);
            ctx.moveTo(gx, -fhPx / 2); ctx.lineTo(gx, fhPx / 2);
            ctx.moveTo(-fwPx / 2, -gy); ctx.lineTo(fwPx / 2, -gy);
            ctx.moveTo(-fwPx / 2, gy); ctx.lineTo(fwPx / 2, gy);
          } else if (guide === "cross") {
            ctx.moveTo(-fwPx / 2, 0); ctx.lineTo(fwPx / 2, 0);
            ctx.moveTo(0, -fhPx / 2); ctx.lineTo(0, fhPx / 2);
          }
          ctx.stroke();
        }
        ctx.fillStyle = isSel ? (night ? "#ffb4b4" : "#fef08a") : (night ? "#ff9090" : "#e0f2fe");
        ctx.font = "700 10px ui-monospace, monospace";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        if (state.mosaic.panels.length > 1) {
          ctx.fillText(panel.label, 0, 0);
        } else if (fwPx >= 48) {
          ctx.fillText(`FRAME 4.6°×2.6°${pRot ? ` (${pRot}°)` : ""}`, 0, -fhPx / 2 - 9);
        }
        ctx.restore();
      }
      ctx.restore();
    }

    // Live Seestar S30 Pro Reticle + Exact FOV Overlays (Tele 4.6x2.6°, Wide 63x35°)
    if (state.scope && Number.isFinite(state.scope.ra) && Number.isFinite(state.scope.dec)) {
      const p = projEq(state.scope.ra, state.scope.dec);
      if (p) {
        ctx.save();
        const col = night ? "#ff3838" : state.scope.slewing ? "#f59e0b" : "#38bdf8";
        if (state.layers.fov) {
          const wideW = Math.min(w * 2, (63 * DEG) * scale);
          const wideH = wideW * (9 / 16);
          ctx.strokeStyle = night ? "rgba(255,69,69,0.35)" : "rgba(56,189,248,0.3)";
          ctx.lineWidth = 1.2;
          ctx.setLineDash([6, 5]);
          ctx.strokeRect(p.x - wideW / 2, p.y - wideH / 2, wideW, wideH);
          ctx.setLineDash([]);

          const teleW = Math.max(12, (4.6 * DEG) * scale);
          const teleH = teleW * (9 / 16);
          ctx.strokeStyle = col;
          ctx.lineWidth = 1.8;
          ctx.strokeRect(p.x - teleW / 2, p.y - teleH / 2, teleW, teleH);
        }
        ctx.strokeStyle = col;
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(p.x, p.y, 11, 0, Math.PI * 2);
        ctx.moveTo(p.x - 18, p.y); ctx.lineTo(p.x - 6, p.y);
        ctx.moveTo(p.x + 6, p.y); ctx.lineTo(p.x + 18, p.y);
        ctx.moveTo(p.x, p.y - 18); ctx.lineTo(p.x, p.y - 6);
        ctx.moveTo(p.x, p.y + 6); ctx.lineTo(p.x, p.y + 18);
        ctx.stroke();
        ctx.restore();

        labelQueue.push({
          priority: 82,
          text: state.scope.slewing ? "SLEWING" : "S30 PRO",
          x: p.x,
          y: p.y - 20,
          r: 2,
          centered: true,
          font: "700 10px ui-monospace, monospace",
          fontSize: 10,
          color: col,
          force: true,
        });
      }
    }

    // Draw labels in strict priority order with collision avoidance + dark halo
    labelQueue.sort((a, b) => b.priority - a.priority);
    ctx.save();
    ctx.lineJoin = "round";
    ctx.lineWidth = 3;
    ctx.strokeStyle = night ? "rgba(8,1,1,0.88)" : "rgba(3,6,12,0.88)";
    for (const cand of labelQueue) {
      const pos = tryPlaceLabel(cand, placedBoxes, w, h);
      if (!pos) continue;
      ctx.font = cand.font;
      ctx.textAlign = pos.align;
      ctx.textBaseline = "alphabetic";
      ctx.strokeText(cand.text, pos.x, pos.y);
      ctx.fillStyle = cand.color;
      ctx.fillText(cand.text, pos.x, pos.y);
    }
    ctx.restore();

    state.hitTargets = hits;
    $("fov-label").textContent = `${Math.round(state.centerAlt)}° ${compassDir(state.centerAz)} · FOV ${Math.round(state.fovDeg)}°`;
  }

  // ---- Selection Sheet ----
  function updateStopButton() {
    $("btn-obj-stop").hidden = !(state.connected && state.scope?.slewing === true);
  }

  function fmtTimeShort(date) {
    return date.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  }

  function drawAltCurve(obj) {
    const cv = $("alt-curve-canvas");
    if (!cv || !obj) return;
    const c = cv.getContext("2d");
    const w = cv.width, h = cv.height;
    const night = isNight();
    c.clearRect(0, 0, w, h);

    const nowMs = effectiveDate().getTime();
    const samples = 48; // every 30 min across 24h centered around now - 2h .. +22h
    const startMs = nowMs - 2 * 3600000;
    const stepMs = 30 * 60000;
    const pts = [];
    let peakAlt = -99, peakMs = nowMs;
    let riseMs = null, setMs = null;

    for (let i = 0; i <= samples; i++) {
      const tMs = startMs + i * stepMs;
      const lst = lstHours(new Date(tMs), state.lon);
      const alt = eqToAltAz(obj.ra, obj.dec, lst, state.lat).alt;
      pts.push({ i, alt, tMs });
      if (alt > peakAlt) { peakAlt = alt; peakMs = tMs; }
      if (i > 0) {
        const prevAlt = pts[i - 1].alt;
        if (prevAlt < 0 && alt >= 0 && riseMs === null) riseMs = tMs;
        if (prevAlt >= 0 && alt < 0 && setMs === null) setMs = tMs;
      }
    }

    const toX = (i) => 6 + (i / samples) * (w - 12);
    const toY = (alt) => h - 8 - ((Math.max(-20, Math.min(90, alt)) + 20) / 110) * (h - 16);

    // Horizon (0°) & Imaging floor (15°)
    const y0 = toY(0);
    const y15 = toY(15);
    c.fillStyle = night ? "rgba(255,40,40,0.08)" : "rgba(15,23,42,0.55)";
    c.fillRect(0, y0, w, h - y0);

    c.strokeStyle = night ? "rgba(255,90,90,0.4)" : "rgba(56,189,248,0.35)";
    c.lineWidth = 1;
    c.beginPath(); c.moveTo(6, y0); c.lineTo(w - 6, y0); c.stroke();

    c.setLineDash([4, 4]);
    c.strokeStyle = night ? "rgba(255,140,80,0.28)" : "rgba(34,197,94,0.28)";
    c.beginPath(); c.moveTo(6, y15); c.lineTo(w - 6, y15); c.stroke();
    c.setLineDash([]);

    // Curve path
    c.strokeStyle = night ? "#ff6868" : "#38bdf8";
    c.lineWidth = 2;
    c.beginPath();
    for (let i = 0; i < pts.length; i++) {
      const px = toX(pts[i].i), py = toY(pts[i].alt);
      if (i === 0) c.moveTo(px, py); else c.lineTo(px, py);
    }
    c.stroke();

    // "Now" dot marker (index 4 = +2h from start)
    const nowIdx = 4;
    const nowAlt = pts[nowIdx].alt;
    c.fillStyle = night ? "#ff9595" : "#facc15";
    c.beginPath();
    c.arc(toX(nowIdx), toY(nowAlt), 4, 0, Math.PI * 2);
    c.fill();

    // Labels
    c.font = "600 9.5px ui-monospace, monospace";
    c.fillStyle = night ? "rgba(255,130,130,0.75)" : "rgba(148,163,184,0.8)";
    c.textAlign = "left";
    c.fillText("15°", 8, y15 - 3);

    const rtsEl = $("obj-rts");
    if (rtsEl) {
      const allUp = pts.every((p) => p.alt >= 0);
      const neverUp = pts.every((p) => p.alt < 0);
      if (allUp) {
        rtsEl.innerHTML = `<span>Circumpolar (always up)</span><span>Peak ${Math.round(peakAlt)}° at ${fmtTimeShort(new Date(peakMs))}</span>`;
      } else if (neverUp) {
        rtsEl.innerHTML = `<span>Never rises from this site</span><span>Max ${Math.round(peakAlt)}°</span>`;
      } else {
        rtsEl.innerHTML = `<span>Rise ${riseMs ? fmtTimeShort(new Date(riseMs)) : "—"}</span><span>Peak ${Math.round(peakAlt)}° (${fmtTimeShort(new Date(peakMs))})</span><span>Set ${setMs ? fmtTimeShort(new Date(setMs)) : "—"}</span>`;
      }
    }
  }

  function selectObject(obj, centerOn = false) {
    state.selected = obj;
    if (!obj) {
      $("object-card").hidden = true;
      render();
      return;
    }
    const lst = lstHours(effectiveDate(), state.lon);
    const hz = eqToAltAz(obj.ra, obj.dec, lst, state.lat);
    if (centerOn) {
      if (state.arMode) setArMode(false);
      state.centerAlt = Math.max(-5, Math.min(89, hz.alt));
      state.centerAz = hz.az;
      state.hasCustomView = true;
    }
    $("obj-name").textContent = obj.displayName || obj.name;
    const parts = [obj.type];
    if (typeof obj.mag === "number" && obj.type !== "Constellation") parts.push(`mag ${obj.mag.toFixed(1)}`);
    if (obj.size && obj.size !== "Constellation") parts.push(obj.size);
    if (obj.note) parts.push(obj.note);
    $("obj-meta").textContent = parts.join(" · ");

    const badge = $("obj-alt-badge");
    badge.textContent = hz.alt > 0 ? `Above horizon (${hz.alt.toFixed(0)}°)` : `Below horizon (${hz.alt.toFixed(0)}°)`;
    badge.className = `badge ${hz.alt > 0 ? "is-up" : "is-down"}`;

    const sizeEl = $("obj-size-badge");
    if (sizeEl) {
      if (obj.size && obj.size !== "Constellation") {
        sizeEl.textContent = `Size ${obj.size}`;
        sizeEl.hidden = false;
      } else {
        sizeEl.hidden = true;
      }
    }

    const moon = state.planets.find((p) => p.id === "Moon");
    const moonEl = $("obj-moon-sep");
    if (moon && obj.id !== "Moon" && typeof angSepDeg === "function") {
      const sep = angSepDeg(obj.ra, obj.dec, moon.ra, moon.dec);
      moonEl.textContent = `Moon ${Math.round(sep)}°`;
      moonEl.hidden = false;
    } else {
      moonEl.hidden = true;
    }

    $("obj-coords").textContent = `RA ${fmtRA(obj.ra)} · Dec ${fmtDec(obj.dec)}`;
    updateStopButton();
    drawAltCurve(obj);
    $("object-card").hidden = false;
    if (state.mosaic.enabled) recomputeMosaicPanels();
    render();
  }

  $("btn-obj-close").addEventListener("click", () => selectObject(null));
  $("btn-obj-center").addEventListener("click", () => {
    if (state.selected) selectObject(state.selected, true);
  });
  $("btn-obj-frame")?.addEventListener("click", () => {
    if (!state.selected) return;
    const switchedTarget = state.mosaic.anchorObjId !== state.selected.id;
    state.mosaic.anchorObjId = state.selected.id;
    if (switchedTarget) {
      state.mosaic.offRaDeg = 0;
      state.mosaic.offDecDeg = 0;
      state.mosaic.customLayout = false;
      state.mosaic.cols = 1;
      state.mosaic.rows = 1;
      for (const c of document.querySelectorAll(".chip[data-mos]")) c.setAttribute("aria-pressed", String(c.dataset.mos === "1x1"));
    }
    state.mosaic.enabled = true;
    selectObject(state.selected, true);
    state.fovDeg = Math.min(state.fovDeg, state.selected.maj > 100 ? 14 : 9);
    recomputeMosaicPanels(switchedTarget);
    $("mosaic-dialog").showModal();
  });

  $("btn-obj-goto").addEventListener("click", async () => {
    if (!state.selected) return;
    if (!state.connected) { $("connect-dialog").showModal(); return; }
    const res = await callNative("gotoTarget", state.selected.ra, state.selected.dec);
    if (res.error) showToast(res.error, true);
    else showToast(`Slewing to ${state.selected.displayName || state.selected.name}…`);
  });

  $("btn-obj-sync").addEventListener("click", async () => {
    if (!state.selected) return;
    if (!state.connected) { $("connect-dialog").showModal(); return; }
    const res = await callNative("syncTarget", state.selected.ra, state.selected.dec);
    if (res.error) showToast(res.error, true);
    else showToast("Mount synced to object.");
  });

  $("btn-obj-stop").addEventListener("click", async () => {
    const res = await callNative("abortSlew");
    if (res.error) showToast(res.error, true);
    else showToast("Slew stopped.");
  });

  $("btn-obj-shoot").addEventListener("click", () => {
    if (!state.selected) return;
    const obj = state.selected;
    window.SkyNative?.openCameraApp(obj.ra, obj.dec, obj.displayName || obj.name, true, isNight());
  });

  $("btn-camera-app").addEventListener("click", () => {
    const o = state.selected;
    window.SkyNative?.openCameraApp(o ? o.ra : NaN, o ? o.dec : NaN, o ? (o.displayName || o.name) : "", false, isNight());
  });

  // ---- Touch Gestures (Direct Mosaic Panel Drag, Pan, Pinch-to-Zoom, Tap to Pick) ----
  const pointers = new Map();
  let lastPinchDist = 0;
  let downPos = null;
  let moved = false;
  let dragPanel = null;

  function findHitPanel(x, y) {
    if (!state.mosaic.enabled || !state.panelHitTargets?.length) return null;
    for (let i = state.panelHitTargets.length - 1; i >= 0; i--) {
      const ht = state.panelHitTargets[i];
      const dx = x - ht.x;
      const dy = y - ht.y;
      const cosA = Math.cos(-ht.rotRad);
      const sinA = Math.sin(-ht.rotRad);
      const rx = dx * cosA - dy * sinA;
      const ry = dx * sinA + dy * cosA;
      if (Math.abs(rx) <= ht.hw + 8 && Math.abs(ry) <= ht.hh + 8) return ht;
    }
    return null;
  }

  canvas.addEventListener("pointerdown", (e) => {
    canvas.setPointerCapture(e.pointerId);
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pointers.size === 1) {
      downPos = { x: e.clientX, y: e.clientY };
      moved = false;
      const hitP = findHitPanel(e.clientX, e.clientY);
      if (hitP) {
        const panel = state.mosaic.panels.find((p) => p.id === hitP.id);
        const det = hitP.jxx * hitP.jyy - hitP.jxy * hitP.jyx;
        if (panel && Math.abs(det) > 1e-4) {
          dragPanel = {
            id: panel.id,
            ox: panel.dxDeg || 0,
            oy: panel.dyDeg || 0,
            startX: e.clientX,
            startY: e.clientY,
            jxx: hitP.jxx,
            jyx: hitP.jyx,
            jxy: hitP.jxy,
            jyy: hitP.jyy,
            det,
          };
          state.mosaic.selectedId = panel.id;
        } else {
          dragPanel = null;
        }
      } else {
        dragPanel = null;
      }
    } else if (pointers.size === 2) {
      dragPanel = null;
      const [a, b] = Array.from(pointers.values());
      lastPinchDist = Math.hypot(a.x - b.x, a.y - b.y);
      moved = true;
    }
  });

  canvas.addEventListener("pointermove", (e) => {
    if (!pointers.has(e.pointerId)) return;
    const prev = pointers.get(e.pointerId);
    pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });

    if (pointers.size === 1) {
      const dx = e.clientX - prev.x;
      const dy = e.clientY - prev.y;
      if (downPos && Math.hypot(e.clientX - downPos.x, e.clientY - downPos.y) > 6) moved = true;
      if (moved && dragPanel) {
        const panel = state.mosaic.panels.find((p) => p.id === dragPanel.id);
        if (panel) {
          const sx = e.clientX - dragPanel.startX;
          const sy = e.clientY - dragPanel.startY;
          const dDx = (dragPanel.jyy * sx - dragPanel.jxy * sy) / dragPanel.det;
          const dDy = (-dragPanel.jyx * sx + dragPanel.jxx * sy) / dragPanel.det;
          panel.dxDeg = Math.max(-18, Math.min(18, Number((dragPanel.ox + dDx).toFixed(2))));
          panel.dyDeg = Math.max(-18, Math.min(18, Number((dragPanel.oy + dDy).toFixed(2))));
          state.mosaic.customLayout = true;
          const anchor = mosaicAnchorEq();
          updatePanelsWorldCoords(anchor);
          syncSkyPanelUI();
          renderMosaicPanelList(anchor);
          updateFrameFitBar();
          render();
        }
      } else if (moved) {
        if (state.arMode) setArMode(false);
        state.layers.lock = false;
        state.hasCustomView = true;
        $("opt-lock").checked = false;
        const degPerPx = state.fovDeg / Math.min(window.innerWidth, window.innerHeight);
        state.centerAz = normDeg(state.centerAz + dx * degPerPx * 0.9);
        state.centerAlt = Math.max(-25, Math.min(89.5, state.centerAlt + dy * degPerPx * 0.9));
        render();
      }
    } else if (pointers.size === 2) {
      const [a, b] = Array.from(pointers.values());
      const dist = Math.hypot(a.x - b.x, a.y - b.y);
      if (lastPinchDist > 10 && dist > 10) {
        state.fovDeg = Math.max(8, Math.min(150, state.fovDeg * (lastPinchDist / dist)));
        render();
      }
      lastPinchDist = dist;
    }
  });

  function onPointerEnd(e) {
    pointers.delete(e.pointerId);
    if (pointers.size === 0 && !moved && downPos) {
      if (dragPanel) {
        state.mosaic.selectedId = dragPanel.id;
        syncSkyPanelUI();
        updateFrameFitBar();
        render();
      } else {
        let best = null, bestD = 26;
        for (const ht of state.hitTargets) {
          const d = Math.hypot(ht.x - e.clientX, ht.y - e.clientY);
          if (d < Math.max(ht.r, 18) && d < bestD) { best = ht.obj; bestD = d; }
        }
        selectObject(best, false);
      }
    }
    if (pointers.size === 0) dragPanel = null;
    if (pointers.size < 2) lastPinchDist = 0;
  }
  canvas.addEventListener("pointerup", onPointerEnd);
  canvas.addEventListener("pointercancel", onPointerEnd);
  canvas.addEventListener("wheel", (e) => {
    e.preventDefault();
    state.fovDeg = Math.max(8, Math.min(150, state.fovDeg * (e.deltaY > 0 ? 1.12 : 0.89)));
    render();
  }, { passive: false });

  // ---- Controls & Dialogs ----
  $("btn-zoom-in").addEventListener("click", () => { state.fovDeg = Math.max(8, state.fovDeg * 0.72); render(); });
  $("btn-zoom-out").addEventListener("click", () => { state.fovDeg = Math.min(150, state.fovDeg * 1.35); render(); });
  $("btn-night").addEventListener("click", () => setNight(!isNight()));
  $("btn-layers").addEventListener("click", () => $("layers-dialog").showModal());
  $("btn-time").addEventListener("click", () => $("time-dialog").showModal());
  $("btn-connect").addEventListener("click", () => $("connect-dialog").showModal());

  $("btn-center-scope").addEventListener("click", () => {
    if (state.scope && Number.isFinite(state.scope.alt) && Number.isFinite(state.scope.az)) {
      state.centerAlt = Math.max(-10, Math.min(89, state.scope.alt));
      state.centerAz = state.scope.az;
      state.fovDeg = Math.min(state.fovDeg, 45);
      state.hasCustomView = true;
      render();
      showToast("Centered on S30 Pro.");
    } else {
      showToast("Connect to center on telescope.");
    }
  });

  for (const [id, key] of [
    ["opt-constellations", "constellations"],
    ["opt-dsos", "dsos"],
    ["opt-milkyway", "milkyway"],
    ["opt-grid", "grid"],
    ["opt-ecliptic", "ecliptic"],
    ["opt-telrad", "telrad"],
    ["opt-fov", "fov"],
    ["opt-lock", "lock"],
  ]) {
    $(id).addEventListener("change", (e) => { state.layers[key] = e.target.checked; render(); });
  }

  // ---- AR Compass / Gyro Point-to-Sky Mode ----
  async function setArMode(enabled) {
    if (enabled) {
      const res = await callNative("setArMode", true);
      if (!res || res.error) {
        showToast(res?.error || "AR sensor unavailable on this device.", true);
        state.arMode = false;
      } else {
        state.arMode = true;
        state.layers.lock = false;
        $("opt-lock").checked = false;
        showToast("AR mode active — point phone at sky.");
      }
    } else {
      state.arMode = false;
      callNative("setArMode", false);
    }
    $("btn-ar").setAttribute("aria-pressed", String(state.arMode));
    $("ar-banner").hidden = !state.arMode;
  }
  window.onArPointing = (alt, az) => {
    if (!state.arMode || !Number.isFinite(alt) || !Number.isFinite(az)) return;
    state.centerAlt = Math.max(-35, Math.min(89.5, alt));
    state.centerAz = normDeg(az);
    state.hasCustomView = true;
    render();
  };
  $("btn-ar").addEventListener("click", () => setArMode(!state.arMode));
  $("btn-ar-exit").addEventListener("click", () => setArMode(false));

  // ---- Framing Assistant & Mosaic Planner (S30 Pro 4.6° × 2.6°) ----
  function mosaicAnchorEq() {
    let baseRa = 0, baseDec = 0, name = "View Center";
    if (state.selected && Number.isFinite(state.selected.ra) && Number.isFinite(state.selected.dec)) {
      baseRa = state.selected.ra;
      baseDec = state.selected.dec;
      name = state.selected.displayName || state.selected.name;
    } else {
      const lst = lstHours(effectiveDate(), state.lon);
      const eq = altAzToEq(state.centerAlt, state.centerAz, lst, state.lat);
      baseRa = eq.ra;
      baseDec = eq.dec;
    }
    const cosDec = Math.max(0.15, Math.cos(baseDec * DEG));
    const ra = normHours(baseRa + (state.mosaic.offRaDeg / cosDec) / 15);
    const dec = Math.max(-89.5, Math.min(89.5, baseDec + state.mosaic.offDecDeg));
    return { ra, dec, name };
  }

  function updateFrameFitBar() {
    const bar = $("frame-fit-bar");
    const txt = $("frame-fit-text");
    const offLbl = $("frame-off-lbl");
    const selPanel = state.mosaic.enabled && state.mosaic.panels.length > 1 ? selectedSkyPanel() : null;
    if (offLbl) {
      if (selPanel) {
        offLbl.textContent = `Nudge ${selPanel.label}: ${((selPanel.dxDeg || 0) * 60).toFixed(0)}′, ${((selPanel.dyDeg || 0) * 60).toFixed(0)}′`;
      } else {
        offLbl.textContent = `Offset: ${(state.mosaic.offRaDeg * 60).toFixed(0)}′, ${(state.mosaic.offDecDeg * 60).toFixed(0)}′`;
      }
    }
    if (!bar || !txt) return;
    const obj = state.selected;
    if (!obj || (!obj.maj && !obj.size)) {
      bar.className = "frame-fit-box";
      txt.textContent = "Select a target to evaluate S30 Pro FOV fit (276′×156′) & compose your frame.";
      return;
    }
    const maj = obj.maj || (parseSizeArcmin ? parseSizeArcmin(obj.size).maj : 0);
    const min = obj.min || (parseSizeArcmin ? parseSizeArcmin(obj.size).min : maj);
    if (!maj || maj <= 0) {
      bar.className = "frame-fit-box";
      txt.textContent = `${obj.displayName || obj.name} (${obj.size || "Point"}) — center in Tele 4.6°×2.6° FOV.`;
      return;
    }
    const activeRot = typeof selPanel?.rotDeg === "number" ? selPanel.rotDeg : (state.mosaic.rotDeg || 0);
    const rad = activeRot * DEG;
    const effW = Math.abs(maj * Math.cos(rad)) + Math.abs(min * Math.sin(rad));
    const effH = Math.abs(maj * Math.sin(rad)) + Math.abs(min * Math.cos(rad));
    const fillW = Math.round((effW / 276) * 100);
    const fillH = Math.round((effH / 156) * 100);
    const peak = Math.max(fillW, fillH);
    if (effW > 290 || effH > 165) {
      const cols = Math.max(1, Math.ceil(effW / (276 * 0.8)));
      const rows = Math.max(1, Math.ceil(effH / (156 * 0.8)));
      bar.className = "frame-fit-box is-tight";
      txt.textContent = `${obj.id} (${obj.size}) fills ${peak}% of Tele FOV — rotate PA or try ${cols}×${rows} mosaic.`;
    } else if (peak < 8) {
      bar.className = "frame-fit-box";
      txt.textContent = `${obj.id} (${obj.size}) is small (${peak}% of Tele FOV) — center accurately & crop in post.`;
    } else if (peak > 80) {
      bar.className = "frame-fit-box is-tight";
      txt.textContent = `${obj.id} (${obj.size}) is a tight fit (${peak}% of Tele FOV). Fine-tune PA & offset!`;
    } else {
      bar.className = "frame-fit-box is-good";
      txt.textContent = `${obj.id} (${obj.size}) fits great! ${fillW}% width × ${fillH}% height of Tele FOV.`;
    }
  }

  function selectedSkyPanel() {
    const m = state.mosaic;
    if (!m.panels.length) return null;
    return m.panels.find((p) => p.id === m.selectedId) || m.panels[0];
  }

  function syncSkyPanelUI() {
    const m = state.mosaic;
    const chips = $("sky-panel-chips");
    const meta = $("sky-panel-meta");
    const pRotEl = $("panel-rot-sky");
    const pRotOut = $("out-panel-rot-sky");
    if (chips) {
      chips.innerHTML = "";
      for (const p of m.panels) {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "panel-chip";
        b.textContent = p.label;
        b.setAttribute("aria-pressed", String(p.id === m.selectedId));
        b.addEventListener("click", () => {
          m.selectedId = p.id;
          syncSkyPanelUI();
          render();
        });
        chips.appendChild(b);
      }
    }
    const sel = selectedSkyPanel();
    if (sel) {
      const r = Math.round(sel.rotDeg || 0);
      if (pRotEl) pRotEl.value = String(r);
      if (pRotOut) pRotOut.textContent = `${r}°`;
      if (meta) {
        meta.textContent = m.panels.length > 1
          ? `${sel.label} · Δ${Math.round((sel.dxDeg || 0) * 60)}′, ${Math.round((sel.dyDeg || 0) * 60)}′ · PA ${r}° (drag on sky map)`
          : `Single Frame · PA ${r}° · Drag on sky map or tap + Panel.`;
      }
    } else if (meta) {
      meta.textContent = "Select a panel to drag, nudge, or rotate individually.";
    }
    updateFrameFitBar();
  }

  function updatePanelsWorldCoords(anchor) {
    const cosDec = Math.max(0.15, Math.cos(anchor.dec * DEG));
    for (const p of state.mosaic.panels) {
      p.dec = Math.max(-89.5, Math.min(89.5, anchor.dec + (p.dyDeg || 0)));
      p.ra = normHours(anchor.ra + ((p.dxDeg || 0) / cosDec) / 15);
    }
  }

  function renderMosaicPanelList(anchor) {
    const m = state.mosaic;
    const list = $("mosaic-panels");
    const summary = $("mosaic-summary");
    if (m.panels.length === 1) {
      summary.textContent = `Single frame on ${anchor.name} · 4.6° × 2.6° (PA ${Math.round(m.panels[0].rotDeg || 0)}°)`;
    } else {
      let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
      for (const p of m.panels) {
        minX = Math.min(minX, (p.dxDeg || 0) - 2.3);
        maxX = Math.max(maxX, (p.dxDeg || 0) + 2.3);
        minY = Math.min(minY, (p.dyDeg || 0) - 1.3);
        maxY = Math.max(maxY, (p.dyDeg || 0) + 1.3);
      }
      const totW = Math.max(4.6, maxX - minX).toFixed(1);
      const totH = Math.max(2.6, maxY - minY).toFixed(1);
      summary.textContent = `${m.panels.length} panels on ${anchor.name} · Overlap ${m.overlapPct}%/${m.overlapYPct}% · ~${totW}° × ${totH}°`;
    }

    list.innerHTML = "";
    for (const p of m.panels) {
      const row = document.createElement("div");
      row.className = "mosaic-panel-row";
      row.innerHTML = `<div><strong>${escapeHtml(p.label)}${m.panels.length > 1 ? ` · PA ${Math.round(p.rotDeg || 0)}°` : ""}</strong><div class="mono muted" style="font-size:0.72rem">RA ${escapeHtml(fmtRA(p.ra))} · Dec ${escapeHtml(fmtDec(p.dec))}</div></div><div class="mosaic-panel-actions"><button type="button" class="btn btn-surface btn-sm" data-pgo="${escapeHtml(p.id)}">GoTo</button><button type="button" class="btn btn-primary btn-sm" data-pshoot="${escapeHtml(p.id)}">Shoot</button></div>`;
      row.querySelector("[data-pgo]").addEventListener("click", async () => {
        if (!state.connected) { $("mosaic-dialog").close(); $("connect-dialog").showModal(); return; }
        const res = await callNative("gotoTarget", p.ra, p.dec);
        if (res.error) showToast(res.error, true);
        else showToast(`Slewing to ${p.label}…`);
      });
      row.querySelector("[data-pshoot]").addEventListener("click", () => {
        window.SkyNative?.openCameraApp(p.ra, p.dec, `${anchor.name} ${p.label}`, true, isNight());
      });
      list.appendChild(row);
    }
  }

  function recomputeMosaicPanels(forceGrid = false) {
    const m = state.mosaic;
    const btnMos = $("btn-mosaic");
    btnMos.setAttribute("aria-pressed", String(m.enabled));
    const list = $("mosaic-panels");
    const summary = $("mosaic-summary");
    updateFrameFitBar();
    if (!m.enabled) {
      m.panels = [];
      m.selectedId = null;
      m.customLayout = false;
      summary.textContent = "Turn on Single or Mosaic to frame on the star map.";
      list.innerHTML = "";
      syncSkyPanelUI();
      render();
      return;
    }

    const anchor = mosaicAnchorEq();
    if (forceGrid || !m.customLayout || m.panels.length === 0) {
      const ovX = Math.max(0, Math.min(60, m.overlapPct || 0));
      const ovY = Math.max(0, Math.min(60, m.overlapYPct || 0));
      const stepX = 4.6 * (1 - ovX / 100);
      const stepY = 2.6 * (1 - ovY / 100);
      const cosRot = Math.cos(m.rotDeg * DEG);
      const sinRot = Math.sin(m.rotDeg * DEG);
      const panels = [];
      let idx = 1;
      for (let r = 0; r < m.rows; r++) {
        for (let c = 0; c < m.cols; c++) {
          const dx = (c - (m.cols - 1) / 2) * stepX;
          const dy = ((m.rows - 1) / 2 - r) * stepY;
          const rx = dx * cosRot - dy * sinRot;
          const ry = dx * sinRot + dy * cosRot;
          const id = `p_${idx}`;
          panels.push({
            id,
            label: m.rows * m.cols === 1 ? "Single Frame" : `P${idx}`,
            dxDeg: rx,
            dyDeg: ry,
            rotDeg: m.rotDeg,
            ra: anchor.ra,
            dec: anchor.dec,
          });
          idx++;
        }
      }
      m.panelSeq = idx;
      m.panels = panels;
      m.selectedId = panels[0]?.id || null;
      m.customLayout = false;
    }

    updatePanelsWorldCoords(anchor);
    syncSkyPanelUI();
    renderMosaicPanelList(anchor);
    render();
  }

  $("btn-mosaic").addEventListener("click", () => {
    recomputeMosaicPanels(false);
    $("mosaic-dialog").showModal();
  });
  for (const ch of document.querySelectorAll(".chip[data-mos]")) {
    ch.addEventListener("click", () => {
      const v = ch.dataset.mos;
      if (v === "off") {
        state.mosaic.enabled = false;
      } else {
        const [cStr, rStr] = v.split("x");
        state.mosaic.enabled = true;
        state.mosaic.cols = Number(cStr) || 1;
        state.mosaic.rows = Number(rStr) || 1;
        state.mosaic.customLayout = false;
      }
      for (const c of document.querySelectorAll(".chip[data-mos]")) c.setAttribute("aria-pressed", String(c === ch));
      recomputeMosaicPanels(true);
    });
  }
  for (const ch of document.querySelectorAll(".chip[data-fguide]")) {
    ch.addEventListener("click", () => {
      state.mosaic.guide = ch.dataset.fguide || "thirds";
      for (const c of document.querySelectorAll(".chip[data-fguide]")) c.setAttribute("aria-pressed", String(c === ch));
      render();
    });
  }
  for (const nb of document.querySelectorAll("[data-fnudge]")) {
    nb.addEventListener("click", () => {
      const [dx, dy] = nb.dataset.fnudge.split(",").map(Number);
      if (state.mosaic.enabled && state.mosaic.panels.length > 1) {
        const sel = selectedSkyPanel();
        if (sel) {
          sel.dxDeg = Math.max(-15, Math.min(15, (sel.dxDeg || 0) + dx));
          sel.dyDeg = Math.max(-15, Math.min(15, (sel.dyDeg || 0) + dy));
          state.mosaic.customLayout = true;
          const anchor = mosaicAnchorEq();
          updatePanelsWorldCoords(anchor);
          syncSkyPanelUI();
          renderMosaicPanelList(anchor);
          render();
          return;
        }
      }
      state.mosaic.offRaDeg = Math.max(-5, Math.min(5, state.mosaic.offRaDeg + dx));
      state.mosaic.offDecDeg = Math.max(-5, Math.min(5, state.mosaic.offDecDeg + dy));
      recomputeMosaicPanels(false);
    });
  }
  $("btn-frame-reset-off")?.addEventListener("click", () => {
    if (state.mosaic.enabled && state.mosaic.panels.length > 1) {
      const sel = selectedSkyPanel();
      if (sel) {
        sel.dxDeg = 0;
        sel.dyDeg = 0;
        state.mosaic.customLayout = true;
        const anchor = mosaicAnchorEq();
        updatePanelsWorldCoords(anchor);
        syncSkyPanelUI();
        renderMosaicPanelList(anchor);
        updateFrameFitBar();
        render();
        showToast(`${sel.label} centered on target.`);
        return;
      }
    }
    state.mosaic.offRaDeg = 0; state.mosaic.offDecDeg = 0;
    recomputeMosaicPanels(false);
  });
  $("btn-sky-add-panel")?.addEventListener("click", () => {
    const m = state.mosaic;
    if (!m.enabled) {
      m.enabled = true;
      m.cols = 1; m.rows = 1;
      recomputeMosaicPanels(true);
    }
    const base = selectedSkyPanel() || { dxDeg: 0, dyDeg: 0, rotDeg: m.rotDeg };
    const stepX = 4.6 * (1 - (m.overlapPct || 0) / 100);
    const id = `p_${m.panelSeq}`;
    const label = `P${m.panelSeq++}`;
    if (m.panels.length === 1 && m.panels[0].label === "Single Frame") m.panels[0].label = "P1";
    const np = {
      id,
      label,
      dxDeg: Math.max(-15, Math.min(15, Number(((base.dxDeg || 0) + Math.max(0.8, stepX * 0.65)).toFixed(2)))),
      dyDeg: Math.max(-15, Math.min(15, Number(((base.dyDeg || 0) + 0.95).toFixed(2)))),
      rotDeg: typeof base.rotDeg === "number" ? base.rotDeg : m.rotDeg,
      ra: 0,
      dec: 0,
    };
    m.panels.push(np);
    m.selectedId = id;
    m.customLayout = true;
    const anchor = mosaicAnchorEq();
    updatePanelsWorldCoords(anchor);
    syncSkyPanelUI();
    renderMosaicPanelList(anchor);
    render();
  });
  $("btn-sky-del-panel")?.addEventListener("click", () => {
    const m = state.mosaic;
    if (m.panels.length <= 1) { showToast("Keep at least 1 panel."); return; }
    m.panels = m.panels.filter((p) => p.id !== m.selectedId);
    m.selectedId = m.panels[0]?.id || null;
    m.customLayout = true;
    const anchor = mosaicAnchorEq();
    updatePanelsWorldCoords(anchor);
    syncSkyPanelUI();
    renderMosaicPanelList(anchor);
    render();
  });
  $("btn-sky-reset-grid")?.addEventListener("click", () => {
    state.mosaic.customLayout = false;
    recomputeMosaicPanels(true);
  });
  $("panel-rot-sky")?.addEventListener("input", (e) => {
    const v = Number(e.target.value) || 0;
    $("out-panel-rot-sky").textContent = `${v}°`;
    const sel = selectedSkyPanel();
    if (sel) {
      sel.rotDeg = v;
      if (state.mosaic.panels.length > 1) state.mosaic.customLayout = true;
      else state.mosaic.rotDeg = v;
      const anchor = mosaicAnchorEq();
      syncSkyPanelUI();
      renderMosaicPanelList(anchor);
      updateFrameFitBar();
      render();
    }
  });
  $("btn-frame-zoom")?.addEventListener("click", () => {
    const anchor = mosaicAnchorEq();
    const lst = lstHours(effectiveDate(), state.lon);
    const hz = eqToAltAz(anchor.ra, anchor.dec, lst, state.lat);
    state.centerAlt = Math.max(-5, Math.min(89, hz.alt));
    state.centerAz = hz.az;
    state.hasCustomView = true;
    if (state.mosaic.enabled && state.mosaic.panels.length > 1) {
      let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
      for (const p of state.mosaic.panels) {
        minX = Math.min(minX, (p.dxDeg || 0) - 2.3);
        maxX = Math.max(maxX, (p.dxDeg || 0) + 2.3);
        minY = Math.min(minY, (p.dyDeg || 0) - 1.3);
        maxY = Math.max(maxY, (p.dyDeg || 0) + 1.3);
      }
      const span = Math.max(maxX - minX, maxY - minY, 4.6);
      state.fovDeg = Math.max(8, Math.min(60, span * 1.45));
    } else {
      state.fovDeg = 9;
    }
    $("mosaic-dialog").close();
    render();
  });
  $("btn-frame-goto")?.addEventListener("click", async () => {
    if (!state.connected) { $("mosaic-dialog").close(); $("connect-dialog").showModal(); return; }
    const anchor = mosaicAnchorEq();
    const res = await callNative("gotoTarget", anchor.ra, anchor.dec);
    if (res.error) showToast(res.error, true);
    else showToast(`Slewing to framed ${anchor.name}…`);
  });
  $("btn-frame-shoot")?.addEventListener("click", () => {
    const anchor = mosaicAnchorEq();
    window.SkyNative?.openCameraApp(anchor.ra, anchor.dec, anchor.name, true, isNight());
  });
  $("mos-overlap").addEventListener("input", (e) => {
    state.mosaic.overlapPct = Number(e.target.value);
    $("out-mos-overlap").textContent = `${state.mosaic.overlapPct}%`;
    if (state.mosaic.customLayout) {
      renderMosaicPanelList(mosaicAnchorEq());
      showToast("Custom panel layout kept — tap Reset Grid to apply overlap.");
    } else {
      recomputeMosaicPanels(true);
    }
  });
  $("mos-overlap-y")?.addEventListener("input", (e) => {
    state.mosaic.overlapYPct = Number(e.target.value);
    $("out-mos-overlap-y").textContent = `${state.mosaic.overlapYPct}%`;
    if (state.mosaic.customLayout) {
      renderMosaicPanelList(mosaicAnchorEq());
      showToast("Custom panel layout kept — tap Reset Grid to apply overlap.");
    } else {
      recomputeMosaicPanels(true);
    }
  });
  $("mos-rot").addEventListener("input", (e) => {
    state.mosaic.rotDeg = Number(e.target.value);
    $("out-mos-rot").textContent = `${state.mosaic.rotDeg}°`;
    if (!state.mosaic.customLayout) recomputeMosaicPanels(true);
  });

  // Time scrubber
  function syncTimeUI() {
    const off = state.timeOffsetHours;
    if (Math.abs(off) < 0.01) {
      $("time-label").textContent = "Now";
      $("time-readout").textContent = "Live";
    } else {
      const s = off > 0 ? `+${off.toFixed(1)}h` : `${off.toFixed(1)}h`;
      $("time-label").textContent = s;
      $("time-readout").textContent = `${s} · ${effectiveDate().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`;
    }
    $("time-slider").value = String(off);
    if (state.selected && !$("object-card").hidden) drawAltCurve(state.selected);
    render();
  }
  $("time-slider").addEventListener("input", (e) => { state.timeOffsetHours = Number(e.target.value); syncTimeUI(); });
  $("btn-time-now").addEventListener("click", () => { state.timeOffsetHours = 0; syncTimeUI(); });
  for (const b of document.querySelectorAll("[data-toff]")) {
    b.addEventListener("click", () => {
      state.timeOffsetHours = Math.max(-12, Math.min(12, state.timeOffsetHours + Number(b.dataset.toff)));
      syncTimeUI();
    });
  }

  // Search Sheet (with Angular Sizes, Moon Separation & Constellations)
  function renderSearch() {
    const q = $("search-input").value.trim().toLowerCase();
    const cat = state.searchCat;
    const lst = lstHours(effectiveDate(), state.lon);
    const moon = state.planets.find((p) => p.id === "Moon");
    let items = allSearchableObjects().map((obj) => ({
      obj,
      hz: eqToAltAz(obj.ra, obj.dec, lst, state.lat),
      moonSep: (moon && obj.id !== "Moon" && typeof angSepDeg === "function") ? angSepDeg(obj.ra, obj.dec, moon.ra, moon.dec) : null,
    }));
    if (cat === "up") items = items.filter((it) => it.hz.alt > 15 && it.obj.type !== "Constellation");
    else if (cat !== "all") items = items.filter((it) => it.obj.type === cat || (cat === "Planet" && (it.obj.type === "Moon" || it.obj.type === "Sun")));
    if (q) {
      items = items.filter(({ obj }) => `${obj.id} ${obj.name} ${obj.type} ${obj.size || ""}`.toLowerCase().includes(q));
    }
    items.sort((a, b) => cat === "up" ? b.hz.alt - a.hz.alt : (a.obj.mag ?? 99) - (b.obj.mag ?? 99));

    const wrap = $("search-results");
    wrap.innerHTML = "";
    if (!items.length) {
      wrap.innerHTML = '<p class="muted" style="margin:0">No matching objects.</p>';
      return;
    }
    for (const { obj, hz, moonSep } of items.slice(0, 60)) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "list-item";
      const label = obj.displayName || obj.name;
      const metaParts = [obj.type];
      if (typeof obj.mag === "number" && obj.type !== "Constellation") metaParts.push(`mag ${obj.mag.toFixed(1)}`);
      if (moonSep !== null && cat === "up") metaParts.push(`☾ ${Math.round(moonSep)}°`);
      const sizeBadge = obj.size && obj.size !== "Constellation"
        ? `<span class="search-size-pill">${escapeHtml(obj.size)}</span>`
        : "";
      btn.innerHTML = `<div><strong>${escapeHtml(label)}</strong><small>${escapeHtml(metaParts.join(" · "))}</small></div><div class="search-right-col"><span class="mono" style="color:${hz.alt > 0 ? "var(--ok)" : "var(--muted)"}">${hz.alt.toFixed(0)}°</span>${sizeBadge}</div>`;
      btn.addEventListener("click", () => {
        $("search-dialog").close();
        state.fovDeg = obj.type === "Nebula" || obj.type === "Galaxy" ? 32 : obj.type === "Constellation" ? 68 : 48;
        selectObject(obj, true);
      });
      wrap.appendChild(btn);
    }
  }
  $("btn-search").addEventListener("click", () => { $("search-dialog").showModal(); renderSearch(); });
  $("btn-tonight").addEventListener("click", () => {
    state.searchCat = "up";
    for (const c of document.querySelectorAll(".chip[data-cat]")) c.setAttribute("aria-pressed", String(c.dataset.cat === "up"));
    $("search-input").value = "";
    $("search-dialog").showModal();
    renderSearch();
  });
  $("search-input").addEventListener("input", renderSearch);
  for (const ch of document.querySelectorAll(".chip[data-cat]")) {
    ch.addEventListener("click", () => {
      state.searchCat = ch.dataset.cat;
      for (const c of document.querySelectorAll(".chip[data-cat]")) c.setAttribute("aria-pressed", String(c === ch));
      renderSearch();
    });
  }

  // Connection Sheet
  function updateConnUI() {
    $("btn-connect").classList.toggle("is-online", state.connected);
    $("conn-label").textContent = state.connected ? (state.host || "Linked") : "Connect";
    $("btn-disc").hidden = !state.connected;
    $("mount-quick").hidden = !state.connected;
    updateStopButton();
  }

  async function doConnect(host, port) {
    const res = await callNative("connect", host, Number(port || 32323));
    if (res.error) { showToast(res.error, true); return false; }
    state.connected = true;
    state.host = res.host || host;
    state.port = res.port || port;
    updateConnUI();
    $("connect-dialog").close();
    showToast(`Linked to ${state.host}`);
    pollLoop();
    return true;
  }

  $("btn-scan").addEventListener("click", async () => {
    const list = $("disc-list");
    list.innerHTML = '<p class="muted" style="margin:0;font-size:0.82rem">Scanning Wi-Fi…</p>';
    const res = await callNative("discover");
    const servers = res.servers || [];
    list.innerHTML = "";
    if (!servers.length) {
      list.innerHTML = '<p class="muted" style="margin:0;font-size:0.82rem">No Seestar found via broadcast. Make sure Seestar Alpaca is ON on the same Wi-Fi, or enter its IP below.</p>';
      return;
    }
    for (const s of servers) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "list-item disc-card";
      const label = s.displayName || s.serverName || "Seestar S30 Pro";
      const badge = s.modelBadge || "Alpaca";
      const tags = Array.isArray(s.deviceTags) ? s.deviceTags : [];
      const meta = [`${s.host}:${Number(s.port)}`, s.latencyMs ? `${s.latencyMs} ms` : ""].filter(Boolean).join(" · ");
      const tagsHtml = tags.map((t) => `<span class="disc-tag">${escapeHtml(t)}</span>`).join("");
      btn.innerHTML = `<div class="disc-left"><div class="disc-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="3"/></svg></div><div><div class="disc-title-row"><span class="disc-dot"></span><strong>${escapeHtml(label)}</strong><span class="disc-model-badge">${escapeHtml(badge)}</span></div><small class="mono muted">${escapeHtml(meta)}</small>${tagsHtml ? `<div class="disc-tags">${tagsHtml}</div>` : ""}</div></div><span class="badge is-up">Connect</span>`;
      btn.addEventListener("click", () => doConnect(s.host, s.port));
      list.appendChild(btn);
    }
  });

  $("btn-manual-conn").addEventListener("click", () => doConnect($("in-host").value.trim(), $("in-port").value));
  $("btn-disc").addEventListener("click", () => {
    window.SkyNative?.disconnect();
    state.connected = false;
    state.scope = null;
    updateConnUI();
    $("connect-dialog").close();
    render();
  });
  $("btn-save-loc").addEventListener("click", () => {
    const lat = Number($("in-lat").value);
    const lon = Number($("in-lon").value);
    if (Number.isFinite(lat) && Number.isFinite(lon)) {
      state.lat = lat; state.lon = lon;
      window.SkyNative?.savePrefs(lat, lon, isNight());
      if (!state.hasCustomView) autoAimRichestRegion();
      showToast("Sky location updated.");
      render();
    }
  });
  $("btn-track").addEventListener("click", async () => {
    const next = !state.scope?.tracking;
    const res = await callNative("setTracking", next);
    if (res.error) showToast(res.error, true);
  });
  $("btn-stop").addEventListener("click", async () => {
    const res = await callNative("abortSlew");
    if (res.error) showToast(res.error, true);
    else showToast("Slew stopped.");
  });

  // ---- Mount Polling ----
  async function pollLoop() {
    clearTimeout(state.pollTimer);
    if (state.connected) {
      const m = await callNative("pollMount");
      if (m && m.connected && m.mountConnected) {
        state.scope = m;
        if (typeof m.siteLat === "number" && Number.isFinite(m.siteLat)) state.lat = m.siteLat;
        if (typeof m.siteLon === "number" && Number.isFinite(m.siteLon)) state.lon = m.siteLon;
        $("btn-track").textContent = m.tracking ? "Tracking On" : "Track";
        updateStopButton();
        if (state.layers.lock && Number.isFinite(m.alt) && Number.isFinite(m.az)) {
          state.centerAlt = Math.max(-15, Math.min(89, m.alt));
          state.centerAz = m.az;
          state.hasCustomView = true;
        }
        render();
      }
    }
    state.pollTimer = setTimeout(pollLoop, state.scope?.slewing ? 450 : 1200);
  }

  // ---- Seamless Incoming Context From S30 Pro Alpaca ----
  window.onSkyContextUpdate = async (ctxData) => {
    if (!ctxData) return;
    if (typeof ctxData.lat === "number") { state.lat = ctxData.lat; $("in-lat").value = ctxData.lat.toFixed(2); }
    if (typeof ctxData.lon === "number") { state.lon = ctxData.lon; $("in-lon").value = ctxData.lon.toFixed(2); }
    if (typeof ctxData.night === "boolean") setNight(ctxData.night);
    if (ctxData.host) { $("in-host").value = ctxData.host; state.host = ctxData.host; }
    if (ctxData.port) { $("in-port").value = String(ctxData.port); state.port = ctxData.port; }
    if (ctxData.autoConnect && ctxData.host) {
      await doConnect(ctxData.host, ctxData.port || 32323);
    }
    if (typeof ctxData.ra === "number" && typeof ctxData.dec === "number") {
      selectObject({ name: ctxData.target || "Target", type: "Target", ra: ctxData.ra, dec: ctxData.dec }, true);
    } else if (!state.hasCustomView) {
      autoAimRichestRegion();
    }
    render();
  };

  // ---- In-App GitHub Updater ----
  function fmtBytes(n) {
    if (!n || n <= 0) return "";
    if (n >= 1048576) return `${(n / 1048576).toFixed(1)} MB`;
    if (n >= 1024) return `${Math.round(n / 1024)} KB`;
    return `${n} B`;
  }

  function skyAutoOtaEnabled() {
    try { return localStorage.getItem("s30pro-sky-auto-ota") !== "0"; } catch { return true; }
  }

  function applySkyUpdateResult(res, silent = false) {
    const badge = $("sky-update-badge");
    const status = $("sky-update-status");
    const notes = $("sky-update-notes");
    const btnCheck = $("btn-sky-update-check");
    const btnOta = $("btn-sky-update-ota");
    const btnInstall = $("btn-sky-update-install");
    const btnReset = $("btn-sky-reset-ota");
    if (btnCheck) btnCheck.disabled = false;
    if (!res) return;

    if (btnReset) btnReset.hidden = !res.otaActive;
    const shownVer = res.activeOtaVersion || res.currentVersion;
    if (shownVer && badge && !res.otaAvailable && !res.updateAvailable) {
      badge.textContent = res.otaActive ? `v${shownVer} (OTA)` : `v${shownVer}`;
    }

    let bannerAction = null;
    const showSkyBanner = (text, label, action) => {
      const b = $("sky-ota-ready-banner");
      const t = $("sky-ota-ready-text");
      const btn = $("btn-sky-ota-banner-apply");
      if (!b || !t || !btn) return;
      t.textContent = text;
      btn.textContent = label;
      btn.disabled = false;
      bannerAction = action;
      b.hidden = false;
    };

    if (res.otaAvailable) {
      if (badge) badge.textContent = `UI v${res.otaLatestVersion}`;
      const sizeStr = res.otaSizeBytes ? ` (${fmtBytes(res.otaSizeBytes)})` : "";
      if (status) status.textContent = `Live update v${res.otaLatestVersion} ready${sizeStr} — NO APK download needed.`;
      if (notes) {
        if (res.otaNotes) { notes.textContent = res.otaNotes.slice(0, 340); notes.hidden = false; }
        else notes.hidden = true;
      }
      if (btnOta) { btnOta.textContent = "Update Now"; btnOta.hidden = false; }
      if (btnInstall) btnInstall.hidden = true;
      showSkyBanner(
        `Sky live update v${res.otaLatestVersion} ready — no APK needed.`,
        "Update Now",
        async () => {
          const btn = $("btn-sky-ota-banner-apply");
          if (btn) btn.disabled = true;
          const r = await callNative("applyOtaUpdate");
          if (r?.ok) window.SkyNative?.reloadApp?.() || location.reload();
          else { if (btn) btn.disabled = false; showToast(r?.error || "Live update failed.", true); }
        }
      );
      if (silent && skyAutoOtaEnabled() && window.SkyNative?.applyOtaUpdate) {
        callNative("applyOtaUpdate").then((r) => {
          if (r?.ok) {
            const reloadNow = () => window.SkyNative?.reloadApp?.() || location.reload();
            if (btnOta) {
              btnOta.textContent = "Reload to Apply";
              btnOta.hidden = false;
              btnOta.onclick = reloadNow;
            }
            if (status) status.textContent = `Live update v${r.appliedVersion} ready! Tap Apply Now.`;
            showSkyBanner(
              `Sky live update v${r.appliedVersion} ready — tap Apply Now.`,
              "Apply Now",
              reloadNow
            );
            showToast(`Sky live update v${r.appliedVersion} ready — tap Apply Now at top.`, false);
          }
        }).catch(() => {});
      } else if (!silent) {
        showToast(`Sky live update v${res.otaLatestVersion} ready!`, false);
      }
    } else if (res.otaNeedsNative || (res.updateAvailable && !res.otaAvailable)) {
      if (badge) badge.textContent = `v${res.latestVersion} APK`;
      const sizeStr = res.sizeBytes ? ` (${fmtBytes(res.sizeBytes)})` : "";
      if (status) status.textContent = `Native APK update v${res.latestVersion} available${sizeStr}.`;
      if (notes) {
        const parts = [];
        if (res.notes) parts.push(res.notes.slice(0, 300));
        if (res.sha256) parts.push(`SHA-256: ${res.sha256.slice(0, 16)}…`);
        if (parts.length) { notes.textContent = parts.join("\n"); notes.hidden = false; }
        else notes.hidden = true;
      }
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) { btnInstall.textContent = "APK ↗"; btnInstall.hidden = false; }
      showSkyBanner(
        `Sky native v${res.latestVersion} available — APK or Obtainium.`,
        "Get APK ↗",
        () => callNative("installAppUpdate")
      );
      if (!silent) showToast(`Sky APK update v${res.latestVersion} available.`, false);
    } else if (res.ok || res.otaOk) {
      if (btnOta) btnOta.hidden = true;
      if (btnInstall) btnInstall.hidden = true;
      if (notes) notes.hidden = true;
      if ($("sky-ota-ready-banner")) $("sky-ota-ready-banner").hidden = true;
      if (status) status.textContent = res.otaActive
        ? `Up to date on live UI v${res.activeOtaVersion} (native v${res.currentVersion}).`
        : `Up to date (v${res.currentVersion}).`;
      if (!silent) showToast("Already on the latest Sky version.", false);
    } else if (!silent) {
      if (status) status.textContent = res.error || "Could not check GitHub Releases.";
      showToast(res.offline ? "Offline — connect to internet to check updates." : (res.error || "Update check failed."), true);
    }
    window.__skyOtaBannerAction = bannerAction;
  }

  function bindSkyUpdater() {
    $("btn-sky-ota-banner-apply")?.addEventListener("click", () => {
      if (typeof window.__skyOtaBannerAction === "function") window.__skyOtaBannerAction();
      else window.SkyNative?.reloadApp?.() || location.reload();
    });
    const autoBox = $("opt-sky-auto-ota");
    if (autoBox) {
      autoBox.checked = skyAutoOtaEnabled();
      autoBox.addEventListener("change", () => {
        try { localStorage.setItem("s30pro-sky-auto-ota", autoBox.checked ? "1" : "0"); } catch {}
        showToast(autoBox.checked ? "Auto live UI updates enabled." : "Auto live UI updates disabled.");
      });
    }

    let cur = null;
    try {
      const raw = window.SkyNative?.getAppVersion?.();
      if (raw) cur = JSON.parse(raw);
    } catch {}
    if (cur?.versionName) {
      const shown = cur.otaVersion || cur.versionName;
      $("sky-update-badge").textContent = cur.otaActive ? `v${shown} (OTA)` : `v${shown}`;
      if ($("btn-sky-reset-ota")) $("btn-sky-reset-ota").hidden = !cur.otaActive;
    }

    $("btn-sky-update-check")?.addEventListener("click", async () => {
      if (!window.SkyNative?.checkAppUpdate) {
        $("sky-update-status").textContent = "Live OTA updater runs inside the installed Android APK.";
        return;
      }
      $("btn-sky-update-check").disabled = true;
      $("sky-update-status").textContent = "Checking GitHub Releases…";
      const res = await callNative("checkAppUpdate");
      applySkyUpdateResult(res, false);
    });

    $("btn-sky-update-ota")?.addEventListener("click", async () => {
      if (!window.SkyNative?.applyOtaUpdate) return;
      $("btn-sky-update-ota").disabled = true;
      $("sky-update-status").textContent = "Downloading & verifying live Sky bundle…";
      const res = await callNative("applyOtaUpdate");
      $("btn-sky-update-ota").disabled = false;
      if (res?.ok) {
        showToast(`Updated Sky to v${res.appliedVersion}! Reloading…`, false);
        setTimeout(() => { window.SkyNative?.reloadApp?.() || location.reload(); }, 650);
      } else {
        $("sky-update-status").textContent = res?.error || "Live update failed.";
        showToast(res?.error || "Live update failed.", true);
      }
    });

    $("btn-sky-reset-ota")?.addEventListener("click", async () => {
      const res = await callNative("resetOtaUpdate");
      if (res?.ok) {
        showToast("Reset to built-in Sky UI. Reloading…", false);
        setTimeout(() => { window.SkyNative?.reloadApp?.() || location.reload(); }, 500);
      }
    });

    $("btn-sky-update-install")?.addEventListener("click", async () => {
      if (!window.SkyNative?.installAppUpdate) return;
      $("btn-sky-update-install").disabled = true;
      const res = await callNative("installAppUpdate");
      $("btn-sky-update-install").disabled = false;
      if (res?.ok) {
        $("sky-update-status").textContent = `Opened v${res.latestVersion} APK download in your browser.`;
        showToast("Download started in browser.", false);
      } else {
        $("sky-update-status").textContent = res?.error || "Could not open download link.";
        showToast(res?.error || "Could not open download link.", true);
      }
    });

    $("btn-sky-update-releases")?.addEventListener("click", () => {
      if (window.SkyNative?.openReleasesPage) window.SkyNative.openReleasesPage();
      else window.open("https://github.com/Fryedrocket/seestar-s30-apps/releases", "_blank", "noopener");
    });

    $("btn-sky-obtainium")?.addEventListener("click", () => {
      window.open("obtainium://add/https://github.com/Fryedrocket/seestar-s30-apps", "_blank", "noopener");
      showToast("Opening Obtainium for automatic native APK updates.", false);
    });

    if (window.SkyNative?.checkAppUpdate) {
      setTimeout(async () => {
        try { applySkyUpdateResult(await callNative("checkAppUpdate"), true); } catch {}
      }, 3500);
    }
  }

  // ---- Boot ----
  function init() {
    autoAimRichestRegion();
    resizeCanvas();
    bindSkyUpdater();
    let ctxData = null;
    try {
      const raw = window.SkyNative?.getInitialContext();
      if (raw) ctxData = JSON.parse(raw);
    } catch {}
    if (ctxData) {
      window.onSkyContextUpdate(ctxData);
    } else {
      render();
    }
    // Gentle 30s sky drift redraw when idle
    setInterval(() => { if (!state.connected) render(); }, 30000);
  }
  init();
})();
