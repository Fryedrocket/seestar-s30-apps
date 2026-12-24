# Seestar S30 Pro Apps

Standalone Android apps for controlling and navigating the **ZWO Seestar S30 Pro** directly from your phone — no Termux, no PC, and zero external runtime Gradle dependencies (`android.useAndroidX=false`).

## Apps Included

| App | Package | Version | Purpose |
| --- | --- | --- | --- |
| **S30 Pro Alpaca** | `com.seestar.s30pro.alpaca` | `3.3.0` (`versionCode 15`) | **Live OTA UI updates (zero APK download!)**, rich discovery cards, Fast JPEG Cloud-Watch + Cloud Alert, independent dual cameras, live stacking, hyperbolic autofocus, Framing Assistant, storage browser, LX200 bridge (`port 4030`) |
| **S30 Pro Sky** | `com.seestar.s30pro.sky` | `2.3.0` (`versionCode 7`) | **Live OTA UI & catalog updates (zero APK download!)**, rich discovery cards, offline planetarium (`M1–M110` + NGC/IC), AR compass aiming, mosaic framing planner, 24h altitude curve, Telrad circles, direct Alpaca GoTo/Sync |

## One-Time Install

1. Open [Releases](https://github.com/Fryedrocket/seestar-s30-apps/releases/latest) on your Android phone.
2. Install once:
   - `seestar-s30-alpaca-3.3.0.apk`
   - `seestar-s30-sky-2.3.0.apk`

## Updating Without Downloading Files Every Time

Both apps use **two Play-Protect-safe update channels** (no `REQUEST_INSTALL_PACKAGES` permission, no self-installing APK code):

1. **Live OTA Updates (Built-In — Zero Downloads!):**
   - Every UI, framing assistant, sky catalog, Cloud-Watch JS, and stylesheet update is published as SHA-256-verified web assets (`ota.json`).
   - Both apps check automatically on launch and can **auto-apply live updates right inside the app** (toggle *Auto-apply live UI updates* in **More → App Updates** / **Link → App Updates**), or tap **Update Now**.
   - Includes a `minNativeVersionCode` safety gate and a 1-tap **Reset Built-In UI** rollback button.
2. **Optional Obtainium (Automatic Native APK Updates):**
   - On rare releases that change native Kotlin code, tap **Auto APK (Obtainium) ↗** to track `https://github.com/Fryedrocket/seestar-s30-apps` in the free open-source **Obtainium** app so even native APK upgrades happen without manually downloading files from a browser.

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
