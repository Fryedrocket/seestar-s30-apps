# Seestar S30 Pro Apps

Standalone Android apps for controlling and navigating the **ZWO Seestar S30 Pro** directly from your phone — no Termux, no PC, and zero external runtime Gradle dependencies (`android.useAndroidX=false`).

## Apps Included

| App | Package | Version | Purpose |
| --- | --- | --- | --- |
| **S30 Pro Alpaca** | `com.seestar.s30pro.alpaca` | `3.2.0` (`versionCode 14`) | Rich device discovery, **Fast JPEG Cloud-Watch** (`⚡ Fast` + FPS/ms pill + Cloud Alert), independent dual cameras, live stacking, hyperbolic autofocus, upgraded **Framing Assistant** (Mosaic + PA + Target reticle + Tap-to-Frame), storage browser, LX200 bridge (`port 4030`), and Play-Protect-safe GitHub update checker |
| **S30 Pro Sky** | `com.seestar.s30pro.sky` | `2.2.0` (`versionCode 6`) | Rich device discovery, offline planetarium (`M1–M110` + NGC/IC), AR compass aiming, mosaic framing planner, 24h altitude curve, Telrad circles, direct Alpaca GoTo/Sync, and Play-Protect-safe GitHub update checker |

## First-Time Install

1. Open [Releases](https://github.com/Fryedrocket/seestar-s30-apps/releases/latest) on your Android phone.
2. Download and install:
   - `seestar-s30-alpaca-3.2.0.apk`
   - `seestar-s30-sky-2.2.0.apk`

## Update Checking (Play-Protect-Safe)

Both apps check **GitHub Releases** automatically and alert you when a newer version is available — without requesting `REQUEST_INSTALL_PACKAGES` or bundling self-installing APK code (which avoids Google Play Protect dropper warnings):

- **S30 Pro Alpaca:** **More → App Updates → Check → Download Update ↗** (shows a blue dot on the `More` tab when an update is found while online).
- **S30 Pro Sky:** **Link icon (top-right) → App Updates → Check → Download ↗**.

How it works:
1. Reads `https://github.com/Fryedrocket/seestar-s30-apps/releases/latest/download/updates.json` (with automatic fallback to the GitHub Releases API).
2. Enforces HTTPS URLs strictly on `github.com` / `*.githubusercontent.com` and displays the release notes + SHA-256 digest prefix.
3. Hands the direct APK download link to your device's browser — tap the downloaded APK to upgrade in place.
4. Fails quietly when connected only to the Seestar AP Wi-Fi without internet access.

> **Signing note:** Both apps ship as **non-debuggable release APKs** signed with the same persistent keystore stored in `ANDROID_KEYSTORE_BASE64` so every GitHub Actions release upgrades seamlessly in place.

## Key Features

- **Independent Dual Cameras:** Loop Wide-Angle (`1s · G120` Cloud-Watch preset) while Telephoto captures long imaging exposures or sequences — or vice versa.
- **Per-Camera Live Stacking:** Pure-JVM Float32 running-mean stacker with Bayer-safe even-shift star alignment, `maxHfd` quality gating, pause/clear/live view, and PNG/FITS export.
- **Upgraded Autofocus:** Hyperbolic + parabolic V-curve auto-selection by `R²`, `2-Pass Coarse→Fine` sweep, `1×–3×` frames/step averaging, and 10-run history with temperature/filter tracking.
- **Framing Assistant:** `Off`, `Cross`, `Thirds`, `Golden`, `Target`, and `Tele Box` (`4.6°×2.6°` box drawn on the `63°×35°` Wide-Angle preview), plus live Nudge D-pad.
- **Storage Browser:** `Files` tab with `StatFs` capacity meter, PNG/FITS/Tele/Wide/Stacked filters, lightbox preview, download, and delete. *(Note: Seestar Alpaca firmware does not expose onboard telescope storage listing.)*
- **Companion Linking & LX200:** Bidirectional deep links (`s30prosky://open` ↔ `s30pro://open`) and foreground-service LX200 TCP bridge (`port 4030`) compatible with SkySafari Plus/Pro and Stellarium Mobile Plus.

## Building Locally

Requires JDK 17, Gradle 8.x, and Android SDK 34:

```bash
cd seestar-s30-android && gradle assembleDebug
cd ../seestar-s30-sky && gradle assembleDebug
```

## Cutting a New Release

Push a version tag matching `v*`:

```bash
git tag v3.2.0
git push origin v3.2.0
```

GitHub Actions (`.github/workflows/release.yml`) automatically builds both APKs, computes SHA-256 digests, generates `updates.json`, and publishes the GitHub Release that both apps check.

## Engineering Notes

See [`GEMINI.md`](GEMINI.md) for hard constraints (standalone APKs, zero external runtime deps, no simulator, version sync invariants, and LX200/AR/theme rules).
