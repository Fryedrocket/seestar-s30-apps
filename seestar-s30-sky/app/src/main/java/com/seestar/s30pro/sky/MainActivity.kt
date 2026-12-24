package com.seestar.s30pro.sky

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.asin
import kotlin.math.atan2

class MainActivity : Activity(), SensorEventListener {
    private lateinit var webView: WebView
    private lateinit var alpaca: SkyAlpacaClient
    private lateinit var updater: AppUpdater
    private lateinit var ota: OtaAssetManager
    private val ioPool = Executors.newCachedThreadPool()
    @Volatile private var pendingContext: JSONObject = JSONObject()

    // AR Compass / Gyro aiming
    private var sensorManager: SensorManager? = null
    private var rotationSensor: Sensor? = null
    @Volatile private var arEnabled = false
    private val rotMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private var lastSensorPushMs = 0L
    private var smoothAlt = 45.0
    private var smoothAz = 180.0
    private var hasSmoothSample = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#03060c")
        window.navigationBarColor = Color.parseColor("#080d18")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        alpaca = SkyAlpacaClient(this)
        updater = AppUpdater(this)
        ota = OtaAssetManager(this)
        parseIncomingIntent(intent)

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#03060c"))
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(false)
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?
                ): android.webkit.WebResourceResponse? {
                    val u = request?.url?.toString() ?: return null
                    val prefix = "file:///android_asset/sky/"
                    if (u.startsWith(prefix)) {
                        val name = u.substring(prefix.length).substringBefore('?').substringBefore('#')
                        val f = ota.openActiveAssetFile(name) ?: return null
                        val mime = when {
                            name.endsWith(".html") -> "text/html"
                            name.endsWith(".css") -> "text/css"
                            name.endsWith(".js") -> "application/javascript"
                            else -> "application/octet-stream"
                        }
                        return try {
                            android.webkit.WebResourceResponse(mime, "utf-8", java.io.FileInputStream(f))
                        } catch (_: Throwable) { null }
                    }
                    return null
                }
            }
            webChromeClient = WebChromeClient()
            addJavascriptInterface(SkyNativeBridge(), "SkyNative")
        }

        setContentView(webView)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                if (this::webView.isInitialized && webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        }
        webView.loadUrl("file:///android_asset/sky/index.html")
    }

    override fun onResume() {
        super.onResume()
        if (arEnabled) registerArSensor()
    }

    override fun onPause() {
        unregisterArSensor()
        super.onPause()
    }

    private fun registerArSensor(): Boolean {
        val sm = sensorManager ?: return false
        val s = rotationSensor ?: return false
        hasSmoothSample = false
        return sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    private fun unregisterArSensor() {
        try { sensorManager?.unregisterListener(this) } catch (_: Throwable) {}
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(event: SensorEvent?) {
        if (!arEnabled || event?.sensor?.type != Sensor.TYPE_ROTATION_VECTOR) return
        val now = System.currentTimeMillis()
        if (now - lastSensorPushMs < 48L) return
        lastSensorPushMs = now

        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
        // Device back-camera ray (0, 0, -1) transformed into world ENU frame (East, North, Up)
        val vx = -rotMatrix[2].toDouble()
        val vy = -rotMatrix[5].toDouble()
        val vz = -rotMatrix[8].toDouble()
        val rawAlt = Math.toDegrees(asin(vz.coerceIn(-1.0, 1.0))).coerceIn(-35.0, 89.5)
        var rawAz = Math.toDegrees(atan2(vx, vy))
        if (rawAz < 0.0) rawAz += 360.0

        if (!hasSmoothSample) {
            smoothAlt = rawAlt
            smoothAz = rawAz
            hasSmoothSample = true
        } else {
            val alpha = 0.22
            smoothAlt += (rawAlt - smoothAlt) * alpha
            var dAz = rawAz - smoothAz
            while (dAz > 180.0) dAz -= 360.0
            while (dAz < -180.0) dAz += 360.0
            smoothAz = (smoothAz + dAz * alpha + 360.0) % 360.0
        }

        if (this::webView.isInitialized) {
            val altOut = smoothAlt
            val azOut = smoothAz
            webView.post {
                webView.evaluateJavascript("window.onArPointing && window.onArPointing($altOut, $azOut);", null)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIncomingIntent(intent)
        val payload = pendingContext.toString()
        if (this::webView.isInitialized) {
            webView.post {
                webView.evaluateJavascript("window.onSkyContextUpdate && window.onSkyContextUpdate($payload);", null)
            }
        }
    }

    private fun parseIncomingIntent(intent: Intent?) {
        val prefs = getSharedPreferences("s30pro_sky_prefs", Context.MODE_PRIVATE)
        val ctx = JSONObject().apply {
            put("host", prefs.getString("last_host", "") ?: "")
            put("port", prefs.getInt("last_port", DEFAULT_SEESTAR_PORT))
            put("lat", prefs.getFloat("lat", 37.7749f).toDouble())
            put("lon", prefs.getFloat("lon", -122.4194f).toDouble())
            put("night", prefs.getBoolean("night", false))
            put("autoConnect", false)
        }
        val data: Uri? = intent?.data
        if (data != null && data.scheme == "s30prosky") {
            data.getQueryParameter("host")?.takeIf { it.isNotBlank() }?.let {
                ctx.put("host", it)
                ctx.put("autoConnect", true)
                prefs.edit().putString("last_host", it).apply()
            }
            data.getQueryParameter("port")?.toIntOrNull()?.takeIf { it in 1..65535 }?.let {
                ctx.put("port", it)
                prefs.edit().putInt("last_port", it).apply()
            }
            data.getQueryParameter("lat")?.toDoubleOrNull()?.let {
                ctx.put("lat", it)
                prefs.edit().putFloat("lat", it.toFloat()).apply()
            }
            data.getQueryParameter("lon")?.toDoubleOrNull()?.let {
                ctx.put("lon", it)
                prefs.edit().putFloat("lon", it.toFloat()).apply()
            }
            data.getQueryParameter("ra")?.toDoubleOrNull()?.let { ctx.put("ra", it) }
            data.getQueryParameter("dec")?.toDoubleOrNull()?.let { ctx.put("dec", it) }
            data.getQueryParameter("target")?.let { ctx.put("target", it) }
            data.getQueryParameter("night")?.let {
                val n = it == "1" || it.equals("true", ignoreCase = true)
                ctx.put("night", n)
                prefs.edit().putBoolean("night", n).apply()
            }
        }
        pendingContext = ctx
    }

    private fun dispatchCallback(cbId: String, jsonResult: String) {
        val safeCb = cbId.replace(Regex("[^a-zA-Z0-9_]"), "")
        if (safeCb.isEmpty()) return
        runOnUiThread {
            if (this::webView.isInitialized) {
                webView.evaluateJavascript("window.__skyCb && window.__skyCb('$safeCb', $jsonResult);", null)
            }
        }
    }

    private fun runAsync(cbId: String, block: () -> JSONObject) {
        ioPool.execute {
            val res = try {
                block()
            } catch (e: Throwable) {
                JSONObject().put("error", e.message ?: "Error")
            }
            dispatchCallback(cbId, res.toString())
        }
    }

    inner class SkyNativeBridge {
        @JavascriptInterface
        fun getInitialContext(): String = pendingContext.toString()

        @JavascriptInterface
        fun setArMode(enabled: Boolean, cbId: String) {
            runOnUiThread {
                if (enabled) {
                    if (rotationSensor == null) {
                        arEnabled = false
                        dispatchCallback(cbId, JSONObject().put("ok", false).put("error", "No compass/gyro sensor available on this device.").toString())
                    } else {
                        arEnabled = true
                        registerArSensor()
                        dispatchCallback(cbId, JSONObject().put("ok", true).put("enabled", true).toString())
                    }
                } else {
                    arEnabled = false
                    unregisterArSensor()
                    dispatchCallback(cbId, JSONObject().put("ok", true).put("enabled", false).toString())
                }
            }
        }

        @JavascriptInterface
        fun savePrefs(lat: Double, lon: Double, night: Boolean) {
            getSharedPreferences("s30pro_sky_prefs", Context.MODE_PRIVATE)
                .edit()
                .putFloat("lat", lat.toFloat())
                .putFloat("lon", lon.toFloat())
                .putBoolean("night", night)
                .apply()
        }

        @JavascriptInterface
        fun discover(cbId: String) = runAsync(cbId) {
            val prefs = getSharedPreferences("s30pro_sky_prefs", Context.MODE_PRIVATE)
            alpaca.discoverServers(
                prefs.getString("last_host", null),
                prefs.getInt("last_port", DEFAULT_SEESTAR_PORT)
            )
        }

        @JavascriptInterface
        fun connect(host: String, port: Int, cbId: String) = runAsync(cbId) {
            val res = alpaca.connect(host, port)
            getSharedPreferences("s30pro_sky_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("last_host", host.trim())
                .putInt("last_port", port)
                .apply()
            res
        }

        @JavascriptInterface
        fun disconnect() {
            alpaca.disconnect()
        }

        @JavascriptInterface
        fun pollMount(cbId: String) = runAsync(cbId) {
            alpaca.pollMount()
        }

        @JavascriptInterface
        fun gotoTarget(ra: Double, dec: Double, cbId: String) = runAsync(cbId) {
            alpaca.gotoCoords(ra, dec)
        }

        @JavascriptInterface
        fun syncTarget(ra: Double, dec: Double, cbId: String) = runAsync(cbId) {
            alpaca.syncCoords(ra, dec)
        }

        @JavascriptInterface
        fun abortSlew(cbId: String) = runAsync(cbId) {
            alpaca.abortSlew()
        }

        @JavascriptInterface
        fun setTracking(enabled: Boolean, cbId: String) = runAsync(cbId) {
            alpaca.setTracking(enabled)
        }

        @JavascriptInterface
        fun openCameraApp(ra: Double, dec: Double, targetName: String, gotoFirst: Boolean, night: Boolean) {
            runOnUiThread {
                try {
                    val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
                    val sb = StringBuilder("s30pro://open?switchTo=shoot&night=").append(if (night) "1" else "0")
                    if (alpaca.connected && alpaca.host.isNotBlank()) {
                        sb.append("&host=").append(enc(alpaca.host)).append("&port=").append(alpaca.port)
                    }
                    if (ra.isFinite() && dec.isFinite()) {
                        sb.append("&ra=").append(ra).append("&dec=").append(dec)
                    }
                    if (targetName.isNotBlank()) {
                        sb.append("&target=").append(enc(targetName))
                    }
                    if (gotoFirst) sb.append("&action=goto")
                    val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(sb.toString())).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(viewIntent)
                } catch (_: Throwable) {
                    val fallback = packageManager.getLaunchIntentForPackage("com.seestar.s30pro.alpaca")
                    if (fallback != null) {
                        startActivity(fallback)
                    } else {
                        Toast.makeText(this@MainActivity, "Install S30 Pro Alpaca to link the camera app.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        @JavascriptInterface
        fun getAppVersion(): String {
            val (name, code) = updater.currentVersion()
            val (otaVer, otaCode) = ota.activeVersion()
            return JSONObject()
                .put("versionName", name)
                .put("versionCode", code)
                .put("otaVersion", otaVer ?: JSONObject.NULL)
                .put("otaCode", otaCode)
                .put("otaActive", otaVer != null)
                .toString()
        }

        @JavascriptInterface
        fun checkAppUpdate(cbId: String) = runAsync(cbId) {
            val (curName, curCode) = updater.currentVersion()
            val res = updater.checkForUpdate()
            val otaRes = ota.checkOta(curName, curCode)
            for (k in otaRes.keys()) res.put(k, otaRes.opt(k))
            res
        }

        @JavascriptInterface
        fun applyOtaUpdate(cbId: String) = runAsync(cbId) {
            val (curName, curCode) = updater.currentVersion()
            ota.applyOtaUpdate(curName, curCode)
        }

        @JavascriptInterface
        fun resetOtaUpdate(cbId: String) = runAsync(cbId) {
            ota.resetToBuiltIn()
        }

        @JavascriptInterface
        fun reloadApp() {
            runOnUiThread {
                if (this@MainActivity::webView.isInitialized) {
                    webView.clearCache(true)
                    webView.reload()
                }
            }
        }

        @JavascriptInterface
        fun installAppUpdate(cbId: String) = runAsync(cbId) {
            updater.openDownloadInBrowser()
        }

        @JavascriptInterface
        fun openReleasesPage() {
            updater.openReleasesPage()
        }
    }

    override fun onDestroy() {
        arEnabled = false
        unregisterArSensor()
        if (this::webView.isInitialized) webView.destroy()
        ioPool.shutdownNow()
        super.onDestroy()
    }
}
