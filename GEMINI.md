# Seestar S30 Pro Android Apps

Applies to `/home/antigravity/seestar-s30-android/` (`com.seestar.s30pro.alpaca`) and `/home/antigravity/seestar-s30-sky/` (`com.seestar.s30pro.sky`).

## Hard Constraints
- **Standalone APKs only**: Run directly from Android launcher icons with zero Termux/PC requirement.
- **Zero external runtime Gradle dependencies**: Keep `android.useAndroidX=false` (pure Android SDK + Kotlin stdlib) so APKs stay compact and fast to build.
- **No simulator**: Never add or re-introduce mock/simulator modes or simulated devices in either Android app.
- **Dual-camera & deduplication**: Keep Alpaca device discovery deduplicated and maintain simultaneous live viewing for both cameras (`cam=0` Telephoto IMX585 and `cam=1` Wide-Angle IMX586).
- **Seamless companion linking**: Preserve bidirectional deep-links (`s30prosky://open` ↔ `s30pro://open`) and keep the LX200 TCP bridge (`port 4030`) compatible with SkySafari Plus/Pro and Stellarium Mobile Plus.

## Key Engineering Invariants
- **LX200 telemetry & sessions**: Serve `:GR#`, `:GD#`, `:GA#`, `:GZ#`, `:D#` from an asynchronously refreshed cache (never synchronous HTTP per poll), keep `soTimeout = 0`, set `reuseAddress = true`, close active client sockets on `stop()`, and resolve Wi-Fi IPv4 via `ConnectivityManager` before falling back to `NetworkInterface` (avoiding cellular `rmnet*` IPs).
- **AR compass ray**: With `Sensor.TYPE_ROTATION_VECTOR`, read the back-camera direction directly as `(-R[2], -R[5], -R[8])` from `SensorManager.getRotationMatrixFromVector`; do not apply `remapCoordinateSystem(AXIS_X, AXIS_Z)`.
- **Theme redraws**: Every custom `<canvas>` (preview, histogram, AF V-curve, sky dome, star map, altitude curve) must redraw when toggling red night-vision mode.
- **Version sync**: When bumping Alpaca `versionName`, also update `:GVN#` in `Lx200Server.kt`, `CACHE_NAME` in `sw.js`, and the matching assertion in `Lx200Test.java`.

## Honest Verification
- Distinguish VM checks (JVM/TCP tests, Node catalog tests, Playwright screenshots, `apksigner`/`aapt2`) from physical phone + Seestar S30 Pro + third-party app field testing.
