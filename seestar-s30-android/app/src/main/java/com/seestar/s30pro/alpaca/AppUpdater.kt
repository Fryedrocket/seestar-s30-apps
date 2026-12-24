package com.seestar.s30pro.alpaca

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class UpdateInfo(
    val packageName: String,
    val tag: String,
    val versionName: String,
    val versionCode: Long,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String,
    val pageUrl: String
)

object AppUpdaterLogic {
    const val REPO_OWNER = "Fryedrocket"
    const val REPO_NAME = "seestar-s30-apps"
    const val MANIFEST_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest/download/updates.json"
    const val API_FALLBACK_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        return try {
            val u = URL(rawUrl)
            if (!u.protocol.equals("https", ignoreCase = true)) return false
            val host = u.host.lowercase(Locale.US)
            host == "github.com" || host == "raw.githubusercontent.com" || host.endsWith(".githubusercontent.com")
        } catch (_: Throwable) {
            false
        }
    }

    fun compareSemver(a: String, b: String): Int {
        val clean = { s: String -> s.trim().removePrefix("v").removePrefix("V").substringBefore("-") }
        val pa = clean(a).split(".").map { it.toIntOrNull() ?: 0 }
        val pb = clean(b).split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val va = if (i < pa.size) pa[i] else 0
            val vb = if (i < pb.size) pb[i] else 0
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun isUpdateAvailable(currentName: String, currentCode: Long, remote: UpdateInfo): Boolean {
        if (remote.versionCode > 0L && currentCode > 0L && remote.versionCode != currentCode) {
            return remote.versionCode > currentCode
        }
        return compareSemver(remote.versionName, currentName) > 0
    }

    fun parseManifest(jsonText: String, packageName: String): UpdateInfo? {
        val root = JSONObject(jsonText)
        val apps = root.optJSONObject("apps") ?: return null
        val app = apps.optJSONObject(packageName) ?: return null
        val url = app.optString("url", "").trim()
        val versionName = app.optString("versionName", "").trim()
        if (url.isEmpty() || versionName.isEmpty() || !isAllowedDownloadUrl(url)) return null
        val tag = root.optString("tag", "v$versionName").trim()
        val notes = app.optString("notes", "").ifBlank { root.optString("notes", "") }.trim()
        val pageUrl = root.optString("pageUrl", "$RELEASES_PAGE_URL/tag/$tag").ifBlank { RELEASES_PAGE_URL }
        return UpdateInfo(
            packageName = packageName,
            tag = tag,
            versionName = versionName,
            versionCode = app.optLong("versionCode", 0L),
            downloadUrl = url,
            sha256 = app.optString("sha256", "").trim().lowercase(Locale.US),
            sizeBytes = app.optLong("sizeBytes", 0L),
            notes = notes,
            pageUrl = pageUrl
        )
    }

    fun parseApiRelease(jsonText: String, packageName: String, assetPrefix: String): UpdateInfo? {
        val root = JSONObject(jsonText)
        val tag = root.optString("tag_name", "").trim()
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "")
            val url = a.optString("browser_download_url", "").trim()
            if (name.startsWith(assetPrefix) && name.endsWith(".apk") && isAllowedDownloadUrl(url)) {
                val verMatch = Regex("""(\d+\.\d+\.\d+)""").find(name)
                    ?: Regex("""(\d+\.\d+\.\d+)""").find(tag)
                val ver = verMatch?.groupValues?.get(1) ?: return null
                return UpdateInfo(
                    packageName = packageName,
                    tag = tag.ifBlank { "v$ver" },
                    versionName = ver,
                    versionCode = 0L,
                    downloadUrl = url,
                    sha256 = "",
                    sizeBytes = a.optLong("size", 0L),
                    notes = root.optString("body", "").trim(),
                    pageUrl = root.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
                )
            }
        }
        return null
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16384)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Play-Protect-safe GitHub Releases update checker.
 * Checks updates.json (with GitHub API fallback) and hands the verified HTTPS
 * download URL directly to the device browser — no REQUEST_INSTALL_PACKAGES or
 * self-installing APK code.
 */
class AppUpdater(private val activity: Activity) {
    private val pkgName = activity.packageName
    private val assetPrefix = "seestar-s30-alpaca"
    @Volatile private var lastRemote: UpdateInfo? = null

    fun currentVersion(): Pair<String, Long> {
        return try {
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.packageManager.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                activity.packageManager.getPackageInfo(pkgName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            Pair(pi.versionName ?: "0.0.0", code)
        } catch (_: Throwable) {
            Pair("0.0.0", 0L)
        }
    }

    private fun openWithRedirects(rawUrl: String, accept: String, connectMs: Int, readMs: Int): HttpURLConnection {
        var current = rawUrl
        var redirects = 0
        while (redirects < 6) {
            if (!AppUpdaterLogic.isAllowedDownloadUrl(current)) {
                throw SecurityException("Blocked non-GitHub URL: $current")
            }
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("User-Agent", "SeestarS30Pro-UpdateCheck/1.0")
                setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: throw IllegalStateException("Redirect missing Location")
                conn.disconnect()
                current = URL(URL(current), loc).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun fetchText(url: String, accept: String): String {
        val conn = openWithRedirects(url, accept, connectMs = 7000, readMs = 10000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun checkForUpdate(): JSONObject {
        val (curName, curCode) = currentVersion()
        val out = JSONObject()
            .put("currentVersion", curName)
            .put("currentCode", curCode)
            .put("releasesUrl", AppUpdaterLogic.RELEASES_PAGE_URL)
        return try {
            val info = try {
                val body = fetchText(AppUpdaterLogic.MANIFEST_URL, "application/json")
                AppUpdaterLogic.parseManifest(body, pkgName)
            } catch (_: Throwable) {
                null
            } ?: run {
                val apiBody = fetchText(AppUpdaterLogic.API_FALLBACK_URL, "application/vnd.github+json")
                AppUpdaterLogic.parseApiRelease(apiBody, pkgName, assetPrefix)
            } ?: return out.put("ok", false).put("error", "No matching release asset found on GitHub.")

            lastRemote = info
            val avail = AppUpdaterLogic.isUpdateAvailable(curName, curCode, info)
            out.put("ok", true)
                .put("updateAvailable", avail)
                .put("latestVersion", info.versionName)
                .put("latestCode", info.versionCode)
                .put("tag", info.tag)
                .put("sizeBytes", info.sizeBytes)
                .put("notes", info.notes)
                .put("sha256", info.sha256)
                .put("downloadUrl", info.downloadUrl)
                .put("pageUrl", info.pageUrl)
        } catch (e: Throwable) {
            out.put("ok", false)
                .put("offline", true)
                .put("error", "Cannot reach GitHub right now (normal while connected to Seestar Wi-Fi without internet).")
                .put("detail", e.message ?: "network error")
        }
    }

    fun openDownloadInBrowser(): JSONObject {
        val targetUrl = lastRemote?.downloadUrl?.takeIf { AppUpdaterLogic.isAllowedDownloadUrl(it) }
            ?: AppUpdaterLogic.RELEASES_PAGE_URL
        return try {
            activity.runOnUiThread {
                try {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                } catch (_: Throwable) {}
            }
            JSONObject()
                .put("ok", true)
                .put("openedBrowser", true)
                .put("latestVersion", lastRemote?.versionName ?: "")
                .put("downloadUrl", targetUrl)
        } catch (e: Throwable) {
            JSONObject().put("ok", false).put("error", "Could not open browser: ${e.message ?: "error"}")
        }
    }

    fun openReleasesPage() {
        activity.runOnUiThread {
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(lastRemote?.pageUrl ?: AppUpdaterLogic.RELEASES_PAGE_URL))
                        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                )
            } catch (_: Throwable) {}
        }
    }
}
