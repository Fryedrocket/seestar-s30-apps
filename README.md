# Seestar S30 Pro Apps

Standalone Android apps for controlling and navigating the **ZWO Seestar S30 Pro** directly from your phone — no Termux, no PC, and zero external runtime Gradle dependencies (`android.useAndroidX=false`).

## Apps Included

| App | Package | Version | Purpose |
| --- | --- | --- | --- |
| **S30 Pro Alpaca** | `com.seestar.s30pro.alpaca` | `3.1.0` (`versionCode 12`) | Independent dual-camera control (`IMX585` tele + `IMX586` wide), live stacking, hyperbolic/parabolic autofocus, framing assistant (`Tele Box`), internal storage browser, LX200 TCP bridge (`port 4030`), and in-app GitHub updater |
| **S30 Pro Sky** | `com.seestar.s30pro.sky` | `2.1.0` (`versionCode 4`) | Companion offline planetarium (`M1–M110` + NGC/IC), AR compass aiming, mosaic framing planner, 24h altitude curve, Telrad circles, direct Alpaca GoTo/Sync, and in-app GitHub updater |

## First-Time Install

1. Open [Releases](https://github.com/Fryedrocket/seestar-s30-apps/releases/latest) on your Android phone.
2. Download and install:
   - `seestar-s30-alpaca-3.1.0.apk`
   - `seestar-s30-sky-2.1.0.apk`
3. Allow **Install unknown apps** when Android prompts (one-time per app).

## Automatic In-App Updates

Once installed, both apps can pull future updates directly from **GitHub Releases** — no manual browser downloads needed:

- **S30 Pro Alpaca:** **More → App Updates → Check for Updates → Download & Install** (shows a glowing dot on the `More` tab when an update is found while online).
- **S30 Pro Sky:** **Link icon (top-right) → App Updates → Check → Download & Install**.

How it works:
1. Reads `https://github.com/Fryedrocket/seestar-s30-apps/releases/latest/download/updates.json` (with automatic fallback to the GitHub Releases API).
2. Verifies the downloaded APK comes strictly from HTTPS `github.com` / `*.githubusercontent.com`.
3. Verifies the **SHA-256 checksum** before launching Android's native Package Installer for an in-place upgrade.
4. Fails quietly when connected only to the Seestar AP Wi-Fi without internet access.

> **Important signing note:** Android only permits in-place upgrades when the new APK is signed with the **same keystore** as the installed APK. For GitHub Actions releases, configure the repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` so CI signs with the same certificate.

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
