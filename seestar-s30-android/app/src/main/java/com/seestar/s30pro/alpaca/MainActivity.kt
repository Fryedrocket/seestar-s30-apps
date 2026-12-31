package com.seestar.s30pro.alpaca

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var localServer: LocalWebServer
    private lateinit var updater: AppUpdater
    private lateinit var ota: OtaAssetManager
    private val ioPool = Executors.newSingleThreadExecutor()
    @Volatile private var pendingDeepLink: org.json.JSONObject? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#080c12")
        window.navigationBarColor = Color.parseColor("#111827")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ota = OtaAssetManager(this)
        localServer = LocalWebServer(this, ota)
        updater = AppUpdater(this)
        val port = localServer.start()
        pendingDeepLink = parseDeepLink(intent)

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#080c12"))
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(false)

            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(AndroidBridge(), "AndroidBridge")

            setDownloadListener(DownloadListener { url, _, _, mimeType, _ ->
                if (url.startsWith("http://127.0.0.1")) {
                    downloadToGallery(url, mimeType ?: "application/octet-stream")
                }
            })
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
        webView.loadUrl("http://127.0.0.1:$port/")
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = parseDeepLink(intent) ?: return
        pendingDeepLink = link
        if (this::webView.isInitialized) {
            val payload = link.toString()
            webView.post {
                webView.evaluateJavascript("window.onCameraDeepLink && window.onCameraDeepLink($payload);", null)
            }
        }
    }

    private fun parseDeepLink(intent: android.content.Intent?): org.json.JSONObject? {
        val data = intent?.data ?: return null
        if (data.scheme != "s30pro") return null
        return org.json.JSONObject().apply {
            data.getQueryParameter("host")?.takeIf { it.isNotBlank() }?.let { put("host", it) }
            data.getQueryParameter("port")?.toIntOrNull()?.let { put("port", it) }
            data.getQueryParameter("ra")?.toDoubleOrNull()?.let { put("ra", it) }
            data.getQueryParameter("dec")?.toDoubleOrNull()?.let { put("dec", it) }
            data.getQueryParameter("target")?.let { put("target", it) }
            data.getQueryParameter("action")?.let { put("action", it) }
            data.getQueryParameter("switchTo")?.let { put("switchTo", it) }
            data.getQueryParameter("night")?.let { put("night", it == "1" || it.equals("true", ignoreCase = true)) }
        }
    }

    private fun downloadToGallery(url: String, mime: String) {
        ioPool.execute {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 30000
                val status = conn.responseCode
                if (status !in 200..299) {
                    val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "HTTP $status"
                    throw IllegalStateException("Download failed ($status): ${errText.take(120)}")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                val disp = conn.getHeaderField("Content-Disposition") ?: ""
                val match = Regex("filename=\"([^\"]+)\"").find(disp)
                val ext = if (mime.contains("fits")) "fits" else if (mime.contains("png")) "png" else "bin"
                val fileName = match?.groupValues?.get(1) ?: "seestar_s30pro_${System.currentTimeMillis()}.$ext"
                saveBytesToDownloads(fileName, mime, bytes)
            } catch (e: Throwable) {
                runOnUiThread {
                    Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun saveBytesToDownloads(fileName: String, mimeType: String, bytes: ByteArray) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SeestarS30Pro")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore returned null URI")
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("Could not open output stream")
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, doneValues, null, null)
                } catch (e: Throwable) {
                    try { contentResolver.delete(uri, null, null) } catch (_: Throwable) {}
                    throw e
                }
            } else {
                val dir = java.io.File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SeestarS30Pro"
                )
                if (!dir.exists()) dir.mkdirs()
                java.io.File(dir, fileName).writeBytes(bytes)
            }
            runOnUiThread {
                Toast.makeText(this, "Saved $fileName to Downloads/SeestarS30Pro", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            runOnUiThread {
                Toast.makeText(this, "Could not save file: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun consumePendingDeepLink(): String {
            val link = pendingDeepLink
            pendingDeepLink = null
            return link?.toString() ?: ""
        }

        @JavascriptInterface
        fun openSkyApp(host: String, port: Int, lat: Double, lon: Double, ra: Double, dec: Double, night: Boolean) {
            runOnUiThread {
                try {
                    val enc = { s: String -> java.net.URLEncoder.encode(s, "UTF-8") }
                    val sb = StringBuilder("s30prosky://open?night=").append(if (night) "1" else "0")
                    if (host.isNotBlank()) {
                        sb.append("&host=").append(enc(host)).append("&port=").append(if (port in 1..65535) port else 32323)
                    }
                    if (lat.isFinite() && lon.isFinite()) {
                        sb.append("&lat=").append(lat).append("&lon=").append(lon)
                    }
                    if (ra.isFinite() && dec.isFinite()) {
                        sb.append("&ra=").append(ra).append("&dec=").append(dec)
                    }
                    val viewIntent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(sb.toString())
                    ).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(viewIntent)
                } catch (_: Throwable) {
                    Toast.makeText(
                        this@MainActivity,
                        "Install S30 Pro Sky APK for the companion planetarium map.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun setLx200KeepAlive(enabled: Boolean, endpoint: String) {
            runOnUiThread {
                if (enabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
                    }
                    Lx200Service.start(this@MainActivity, endpoint)
                } else {
                    Lx200Service.stop(this@MainActivity)
                }
            }
        }

        @JavascriptInterface
        fun saveDataUrl(dataUrl: String, fileName: String) {
            ioPool.execute {
                try {
                    val comma = dataUrl.indexOf(',')
                    val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val mime = if (fileName.endsWith(".fits")) "application/fits" else "image/png"
                    saveBytesToDownloads(fileName, mime, bytes)
                } catch (e: Throwable) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        @JavascriptInterface
        fun getAppVersion(): String {
            val (name, code) = updater.currentVersion()
            val (otaVer, otaCode) = ota.activeVersion()
            return org.json.JSONObject()
                .put("versionName", name)
                .put("versionCode", code)
                .put("otaVersion", otaVer ?: org.json.JSONObject.NULL)
                .put("otaCode", otaCode)
                .put("otaActive", otaVer != null)
                .toString()
        }

        @JavascriptInterface
        fun checkAppUpdate(cbName: String) {
            val safe = cbName.replace(Regex("[^a-zA-Z0-9_]"), "")
            ioPool.execute {
                val (curName, curCode) = updater.currentVersion()
                val res = updater.checkForUpdate()
                val otaRes = ota.checkOta(curName, curCode)
                for (k in otaRes.keys()) res.put(k, otaRes.opt(k))
                val out = res.toString()
                if (safe.isNotEmpty()) {
                    runOnUiThread {
                        if (this@MainActivity::webView.isInitialized) {
                            webView.evaluateJavascript("window.$safe && window.$safe($out);", null)
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun applyOtaUpdate(cbName: String) {
            val safe = cbName.replace(Regex("[^a-zA-Z0-9_]"), "")
            ioPool.execute {
                val (curName, curCode) = updater.currentVersion()
                val out = ota.applyOtaUpdate(curName, curCode).toString()
                if (safe.isNotEmpty()) {
                    runOnUiThread {
                        if (this@MainActivity::webView.isInitialized) {
                            webView.evaluateJavascript("window.$safe && window.$safe($out);", null)
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun resetOtaUpdate(cbName: String) {
            val safe = cbName.replace(Regex("[^a-zA-Z0-9_]"), "")
            ioPool.execute {
                val out = ota.resetToBuiltIn().toString()
                if (safe.isNotEmpty()) {
                    runOnUiThread {
                        if (this@MainActivity::webView.isInitialized) {
                            webView.evaluateJavascript("window.$safe && window.$safe($out);", null)
                        }
                    }
                }
            }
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
        fun installAppUpdate(cbName: String, _progressName: String) {
            val safeCb = cbName.replace(Regex("[^a-zA-Z0-9_]"), "")
            ioPool.execute {
                val res = updater.openDownloadInBrowser().toString()
                if (safeCb.isNotEmpty()) {
                    runOnUiThread {
                        if (this@MainActivity::webView.isInitialized) {
                            webView.evaluateJavascript("window.$safeCb && window.$safeCb($res);", null)
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun openReleasesPage() {
            updater.openReleasesPage()
        }

        @JavascriptInterface
        fun openObtainium(deepLinkUrl: String) {
            runOnUiThread {
                val safe = deepLinkUrl.trim()
                val allowed = safe.startsWith("obtainium://add/https://github.com/Fryedrocket/seestar-s30-apps")
                if (!allowed) {
                    Toast.makeText(this@MainActivity, "Blocked unexpected Obtainium URL.", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                try {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(safe)
                    ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
                    startActivity(intent)
                } catch (_: Throwable) {
                    Toast.makeText(
                        this@MainActivity,
                        "Obtainium isn't installed — opening GitHub Releases for Obtainium/APK.",
                        Toast.LENGTH_LONG
                    ).show()
                    try {
                        startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://github.com/ImranR98/Obtainium/releases/latest")
                            ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
                        )
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    override fun onDestroy() {
        Lx200Service.stop(this)
        if (this::localServer.isInitialized) localServer.stop()
        if (this::webView.isInitialized) webView.destroy()
        ioPool.shutdownNow()
        super.onDestroy()
    }
}
