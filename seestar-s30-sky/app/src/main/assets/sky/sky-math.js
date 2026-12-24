/* S30 Pro Sky — Pure Astronomical Math & Ephemeris Engine (Testable in Node.js) */
(function (root) {
  "use strict";

  const DEG = Math.PI / 180;
  const RAD = 180 / Math.PI;

  function normDeg(d) {
    let x = d % 360;
    if (x < 0) x += 360;
    return x;
  }

  function normHours(h) {
    let x = h % 24;
    if (x < 0) x += 24;
    return x;
  }

  /** Julian Date from JS Date (UTC) */
  function dateToJD(date) {
    return date.getTime() / 86400000 + 2440587.5;
  }

  /** Greenwich Mean Sidereal Time in hours (0..24) */
  function gmstHours(jd) {
    const T = (jd - 2451545.0) / 36525.0;
    const gmstDeg =
      280.46061837 +
      360.98564736629 * (jd - 2451545.0) +
      0.000387933 * T * T -
      (T * T * T) / 38710000.0;
    return normDeg(gmstDeg) / 15.0;
  }

  /** Local Sidereal Time in hours (0..24) */
  function lstHours(date, lonDeg) {
    return normHours(gmstHours(dateToJD(date)) + lonDeg / 15.0);
  }

  /** Equatorial (RA hours, Dec deg) -> Horizontal (Alt deg, Az deg N=0 E=90) */
  function eqToAltAz(raHours, decDeg, lstHr, latDeg) {
    const ha = normDeg((lstHr - raHours) * 15.0) * DEG;
    const dec = decDeg * DEG;
    const lat = latDeg * DEG;
    const sinAlt = Math.sin(dec) * Math.sin(lat) + Math.cos(dec) * Math.cos(lat) * Math.cos(ha);
    const alt = Math.asin(Math.max(-1, Math.min(1, sinAlt)));
    const cosAlt = Math.cos(alt);
    let az = 0;
    if (Math.abs(cosAlt) > 1e-6) {
      const cosAz = (Math.sin(dec) - Math.sin(alt) * Math.sin(lat)) / (cosAlt * Math.cos(lat));
      const azRaw = Math.acos(Math.max(-1, Math.min(1, cosAz))) * RAD;
      az = Math.sin(ha) > 0 ? 360 - azRaw : azRaw;
    }
    return { alt: alt * RAD, az: normDeg(az) };
  }

  /** Horizontal (Alt deg, Az deg) -> Equatorial (RA hours, Dec deg) */
  function altAzToEq(altDeg, azDeg, lstHr, latDeg) {
    const alt = altDeg * DEG;
    const az = azDeg * DEG;
    const lat = latDeg * DEG;
    const sinDec = Math.sin(alt) * Math.sin(lat) + Math.cos(alt) * Math.cos(lat) * Math.cos(az);
    const dec = Math.asin(Math.max(-1, Math.min(1, sinDec)));
    const cosDec = Math.cos(dec);
    let haDeg = 0;
    if (Math.abs(cosDec) > 1e-6) {
      const cosH = (Math.sin(alt) - Math.sin(dec) * Math.sin(lat)) / (cosDec * Math.cos(lat));
      const hRaw = Math.acos(Math.max(-1, Math.min(1, cosH))) * RAD;
      haDeg = Math.sin(az) > 0 ? 360 - hRaw : hRaw;
    }
    const ra = normHours(lstHr - haDeg / 15.0);
    return { ra, dec: dec * RAD };
  }

  /** Ecliptic longitude/latitude (deg) -> Equatorial (RA hours, Dec deg) */
  function eclToEq(lonDeg, latDeg, dDays) {
    const eps = (23.4393 - 3.563e-7 * dDays) * DEG;
    const l = lonDeg * DEG;
    const b = latDeg * DEG;
    const sinDec = Math.sin(b) * Math.cos(eps) + Math.cos(b) * Math.sin(eps) * Math.sin(l);
    const dec = Math.asin(Math.max(-1, Math.min(1, sinDec))) * RAD;
    const y = Math.sin(l) * Math.cos(eps) - Math.tan(b) * Math.sin(eps);
    const x = Math.cos(l);
    const ra = normHours((Math.atan2(y, x) * RAD) / 15.0);
    return { ra, dec };
  }

  /** Approximate Sun, Moon (+phase 0..1), and 5 bright planets via Schlyter/Keplerian elements */
  function solveEccentricAnomaly(Mrad, e) {
    let E = Mrad + e * Math.sin(Mrad) * (1.0 + e * Math.cos(Mrad));
    for (let i = 0; i < 4; i++) {
      E -= (E - e * Math.sin(E) - Mrad) / (1 - e * Math.cos(E));
    }
    return E;
  }

  function heliocentricXY(el, d) {
    const N = normDeg(el.N0 + el.N1 * d) * DEG;
    const inc = normDeg(el.i0 + el.i1 * d) * DEG;
    const w = normDeg(el.w0 + el.w1 * d) * DEG;
    const a = el.a;
    const e = el.e0 + el.e1 * d;
    const M = normDeg(el.M0 + el.M1 * d) * DEG;
    const E = solveEccentricAnomaly(M, e);
    const xv = a * (Math.cos(E) - e);
    const yv = a * Math.sqrt(1 - e * e) * Math.sin(E);
    const v = Math.atan2(yv, xv);
    const r = Math.sqrt(xv * xv + yv * yv);
    const xh = r * (Math.cos(N) * Math.cos(v + w) - Math.sin(N) * Math.sin(v + w) * Math.cos(inc));
    const yh = r * (Math.sin(N) * Math.cos(v + w) + Math.cos(N) * Math.sin(v + w) * Math.cos(inc));
    const zh = r * Math.sin(v + w) * Math.sin(inc);
    return { x: xh, y: yh, z: zh, r };
  }

  const PLANETS = [
    { name: "Mercury", color: "#cbd5e1", mag: 0.2, N0: 48.3313, N1: 3.24587e-5, i0: 7.0047, i1: 5e-8, w0: 29.1241, w1: 1.01444e-5, a: 0.387098, e0: 0.205635, e1: 5.59e-10, M0: 168.6562, M1: 4.0923344368 },
    { name: "Venus", color: "#fef3c7", mag: -4.1, N0: 76.6799, N1: 2.4659e-5, i0: 3.3946, i1: 2.75e-8, w0: 54.891, w1: 1.38374e-5, a: 0.72333, e0: 0.006773, e1: -1.302e-9, M0: 48.0052, M1: 1.6021302244 },
    { name: "Mars", color: "#fca5a5", mag: 0.8, N0: 49.5574, N1: 2.11081e-5, i0: 1.8497, i1: -1.78e-8, w0: 286.5016, w1: 2.92961e-5, a: 1.523688, e0: 0.093405, e1: 2.516e-9, M0: 18.6021, M1: 0.5240207766 },
    { name: "Jupiter", color: "#fde68a", mag: -2.4, N0: 100.4542, N1: 2.76854e-5, i0: 1.303, i1: -1.557e-7, w0: 273.8777, w1: 1.64505e-5, a: 5.20256, e0: 0.048498, e1: 4.469e-9, M0: 19.895, M1: 0.0830853001 },
    { name: "Saturn", color: "#fcd34d", mag: 0.5, N0: 113.6634, N1: 2.3898e-5, i0: 2.4886, i1: -1.081e-7, w0: 339.3939, w1: 2.97661e-5, a: 9.55475, e0: 0.055546, e1: -9.499e-9, M0: 316.967, M1: 0.0334442282 },
  ];

  function computeSolarSystem(date) {
    const jd = dateToJD(date);
    const d = jd - 2451543.5; // Schlyter epoch (2000 Jan 0.0)

    // Sun
    const ws = normDeg(282.9404 + 4.70935e-5 * d);
    const es = 0.016709 - 1.151e-9 * d;
    const Ms = normDeg(356.047 + 0.9856002585 * d);
    const Es = solveEccentricAnomaly(Ms * DEG, es);
    const xv = Math.cos(Es) - es;
    const yv = Math.sqrt(1 - es * es) * Math.sin(Es);
    const vs = Math.atan2(yv, xv) * RAD;
    const rs = Math.sqrt(xv * xv + yv * yv);
    const sunLon = normDeg(vs + ws);
    const xs = rs * Math.cos(sunLon * DEG);
    const ys = rs * Math.sin(sunLon * DEG);
    const sunEq = eclToEq(sunLon, 0, d);

    // Moon (with approximate illumination fraction)
    const Nm = normDeg(125.1228 - 0.0529538083 * d) * DEG;
    const im = 5.1454 * DEG;
    const wm = normDeg(318.0634 + 0.1643573223 * d) * DEG;
    const am = 60.2666;
    const em = 0.0549;
    const Mm = normDeg(115.3654 + 13.0649929509 * d) * DEG;
    const Em = solveEccentricAnomaly(Mm, em);
    const xm = am * (Math.cos(Em) - em);
    const ym = am * Math.sqrt(1 - em * em) * Math.sin(Em);
    const vm = Math.atan2(ym, xm);
    const rm = Math.sqrt(xm * xm + ym * ym);
    const xhm = rm * (Math.cos(Nm) * Math.cos(vm + wm) - Math.sin(Nm) * Math.sin(vm + wm) * Math.cos(im));
    const yhm = rm * (Math.sin(Nm) * Math.cos(vm + wm) + Math.cos(Nm) * Math.sin(vm + wm) * Math.cos(im));
    const zhm = rm * Math.sin(vm + wm) * Math.sin(im);
    const moonLon = normDeg(Math.atan2(yhm, xhm) * RAD);
    const moonLat = Math.atan2(zhm, Math.sqrt(xhm * xhm + yhm * yhm)) * RAD;
    const moonEq = eclToEq(moonLon, moonLat, d);
    const elong = normDeg(moonLon - sunLon);
    const phase = (1 - Math.cos(elong * DEG)) / 2;
    const waxing = elong < 180;

    const results = [
      { id: "Sun", name: "Sun", type: "Sun", mag: -26.7, color: "#fde047", ra: sunEq.ra, dec: sunEq.dec, size: "32′" },
      { id: "Moon", name: "Moon", type: "Moon", mag: -12.0, color: "#e2e8f0", ra: moonEq.ra, dec: moonEq.dec, phase, elongDeg: elong, waxing, size: "31′", note: `${Math.round(phase * 100)}% lit ${waxing ? "wax" : "wan"}` },
    ];

    const PLANET_DIAM_1AU = { Mercury: 6.74, Venus: 16.92, Mars: 9.36, Jupiter: 196.94, Saturn: 165.6 };
    for (const pl of PLANETS) {
      const p = heliocentricXY(pl, d);
      const xg = p.x + xs;
      const yg = p.y + ys;
      const zg = p.z;
      const distAU = Math.max(0.05, Math.sqrt(xg * xg + yg * yg + zg * zg));
      const lon = normDeg(Math.atan2(yg, xg) * RAD);
      const lat = Math.atan2(zg, Math.sqrt(xg * xg + yg * yg)) * RAD;
      const eq = eclToEq(lon, lat, d);
      const diamSec = (PLANET_DIAM_1AU[pl.name] || 10) / distAU;
      const sizeStr = pl.name === "Saturn"
        ? `${Math.round(diamSec)}″ (rings ${Math.round(diamSec * 2.26)}″)`
        : `${diamSec.toFixed(diamSec >= 10 ? 0 : 1)}″`;
      results.push({ id: pl.name, name: pl.name, type: "Planet", mag: pl.mag, color: pl.color, ra: eq.ra, dec: eq.dec, size: sizeStr, distAU });
    }
    return results;
  }

  /** Parse angular size string like "178′×63′", "28′", "32′", "42″", or "18″ (rings 41″)" into arcminutes */
  function parseSizeArcmin(sizeStr) {
    if (!sizeStr || typeof sizeStr !== "string") return { maj: 0, min: 0 };
    const clean = sizeStr.replace(/\([^)]*\)/g, "").trim();
    const mPair = clean.match(/([\d.]+)\s*([°′'″"])\s*[×x]\s*([\d.]+)\s*([°′'″"])?/);
    const toMin = (v, u) => {
      const n = parseFloat(v);
      if (!Number.isFinite(n) || n <= 0) return 0;
      if (u === "°") return n * 60;
      if (u === "″" || u === '"') return n / 60;
      return n;
    };
    if (mPair) {
      const maj = toMin(mPair[1], mPair[2]);
      const min = toMin(mPair[3], mPair[4] || mPair[2]);
      return { maj: Math.max(maj, min), min: Math.min(maj, min) };
    }
    const mSingle = clean.match(/([\d.]+)\s*([°′'″"])/);
    if (mSingle) {
      const d = toMin(mSingle[1], mSingle[2]);
      return { maj: d, min: d };
    }
    return { maj: 0, min: 0 };
  }

  /** Stereographic projection centered at (cAlt, cAz) -> canvas (x, y) */
  function projectAltAz(altDeg, azDeg, cAltDeg, cAzDeg, scalePxPerRad) {
    const a = altDeg * DEG;
    const A = azDeg * DEG;
    const a0 = cAltDeg * DEG;
    const A0 = cAzDeg * DEG;
    const dA = A - A0;
    const cosc = Math.sin(a0) * Math.sin(a) + Math.cos(a0) * Math.cos(a) * Math.cos(dA);
    if (cosc <= -0.92) return null; // Behind projection pole
    const k = 2.0 / (1.0 + cosc);
    // East to the left (sky chart convention when looking up)
    const x = -k * Math.cos(a) * Math.sin(dA) * scalePxPerRad;
    const y = -k * (Math.cos(a0) * Math.sin(a) - Math.sin(a0) * Math.cos(a) * Math.cos(dA)) * scalePxPerRad;
    return { x, y, cosc };
  }

  /** Angular separation in degrees between two equatorial points */
  function angSepDeg(ra1Hr, dec1Deg, ra2Hr, dec2Deg) {
    const d1 = dec1Deg * DEG, d2 = dec2Deg * DEG;
    const dRa = (ra1Hr - ra2Hr) * 15 * DEG;
    const cosD = Math.sin(d1) * Math.sin(d2) + Math.cos(d1) * Math.cos(d2) * Math.cos(dRa);
    return Math.acos(Math.max(-1, Math.min(1, cosD))) * RAD;
  }

  function bvToColor(bv) {
    if (bv < 0.0) return "#bfdbfe"; // Blue-white O/B
    if (bv < 0.35) return "#f1f5f9"; // White A/F
    if (bv < 0.7) return "#fef9c3"; // Yellow-white G
    if (bv < 1.2) return "#fed7aa"; // Orange K
    return "#fca5a5"; // Red M
  }

  function fmtRA(hours) {
    const h = normHours(hours);
    const hh = Math.floor(h);
    const mm = Math.floor((h - hh) * 60);
    const ss = Math.round(((h - hh) * 60 - mm) * 60);
    return `${String(hh).padStart(2, "0")}h ${String(mm).padStart(2, "0")}m ${String(ss % 60).padStart(2, "0")}s`;
  }

  function fmtDec(deg) {
    const sign = deg < 0 ? "−" : "+";
    const a = Math.abs(deg);
    const dd = Math.floor(a);
    const mm = Math.floor((a - dd) * 60);
    return `${sign}${String(dd).padStart(2, "0")}° ${String(mm).padStart(2, "0")}′`;
  }

  const api = {
    DEG, RAD, normDeg, normHours, dateToJD, gmstHours, lstHours,
    eqToAltAz, altAzToEq, eclToEq, computeSolarSystem, parseSizeArcmin, projectAltAz,
    angSepDeg, bvToColor, fmtRA, fmtDec
  };

  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.SkyMath = api;
})(typeof window !== "undefined" ? window : globalThis);
