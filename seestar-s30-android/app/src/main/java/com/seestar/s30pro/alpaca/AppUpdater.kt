package com.seestar.s30pro.alpaca

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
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

class AppUpdater(private val activity: Activity) {
    private val pkgName = activity.packageName
    private val authority = "$pkgName.updateprovider"
    private val assetPrefix = "seestar-s30-alpaca"

    @Volatile private var lastRemote: UpdateInfo? = null
    @Volatile private var cachedApkReady = false
    @Volatile private var cachedVersionName = ""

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
                setRequestProperty("User-Agent", "SeestarS30Pro-Updater/1.0")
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
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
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
            val cacheFile = File(File(activity.cacheDir, UpdateFileProvider.UPDATE_DIR_NAME), UpdateFileProvider.UPDATE_APK_NAME)
            val ready = avail && cachedApkReady && cachedVersionName == info.versionName && cacheFile.exists()
            out.put("ok", true)
                .put("updateAvailable", avail)
                .put("latestVersion", info.versionName)
                .put("latestCode", info.versionCode)
                .put("tag", info.tag)
                .put("sizeBytes", info.sizeBytes)
                .put("notes", info.notes)
                .put("sha256", info.sha256)
                .put("pageUrl", info.pageUrl)
                .put("downloaded", ready)
        } catch (e: Throwable) {
            out.put("ok", false)
                .put("offline", true)
                .put("error", "Cannot reach GitHub right now (normal while connected to Seestar Wi-Fi without internet).")
                .put("detail", e.message ?: "network error")
        }
    }

    fun downloadAndInstall(onProgress: (JSONObject) -> Unit): JSONObject {
        val remote = lastRemote ?: run {
            val chk = checkForUpdate()
            if (!chk.optBoolean("ok")) return chk
            if (!chk.optBoolean("updateAvailable")) return chk
            lastRemote ?: return JSONObject().put("ok", false).put("error", "No update metadata.")
        }

        val dir = File(activity.cacheDir, UpdateFileProvider.UPDATE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, UpdateFileProvider.UPDATE_APK_NAME)
        val tmp = File(dir, "update.apk.part")

        if (cachedApkReady && cachedVersionName == remote.versionName && dest.exists() &&
            (remote.sha256.isEmpty() || AppUpdaterLogic.sha256Hex(dest) == remote.sha256)
        ) {
            return triggerInstall(dest, remote)
        }

        var conn: HttpURLConnection? = null
        try {
            if (tmp.exists()) tmp.delete()
            onProgress(JSONObject().put("phase", "downloading").put("pct", 0).put("received", 0).put("total", remote.sizeBytes))
            conn = openWithRedirects(remote.downloadUrl, "application/vnd.android.package-archive,*/*", connectMs = 10000, readMs = 30000)
            val code = conn.responseCode
            if (code !in 200..299) {
                return JSONObject().put("ok", false).put("error", "Download failed (HTTP $code).")
            }
            val total = conn.contentLengthLong.let { if (it > 0) it else remote.sizeBytes }
            var received = 0L
            var lastReportMs = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        received += n
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 180L || (total > 0 && received >= total)) {
                            lastReportMs = now
                            val pct = if (total > 0) ((received * 100L) / total).toInt().coerceIn(0, 100) else 0
                            onProgress(JSONObject().put("phase", "downloading").put("pct", pct).put("received", received).put("total", total))
                        }
                    }
                }
            }
            if (received < 10_000L) {
                tmp.delete()
                return JSONObject().put("ok", false).put("error", "Downloaded file is unexpectedly small ($received bytes).")
            }
            if (remote.sha256.isNotEmpty()) {
                onProgress(JSONObject().put("phase", "verifying").put("pct", 100).put("received", received).put("total", total))
                val actual = AppUpdaterLogic.sha256Hex(tmp)
                if (!actual.equals(remote.sha256, ignoreCase = true)) {
                    tmp.delete()
                    cachedApkReady = false
                    return JSONObject().put("ok", false).put("error", "SHA-256 verification failed. Update discarded.")
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            cachedApkReady = true
            cachedVersionName = remote.versionName
            onProgress(JSONObject().put("phase", "installing").put("pct", 100).put("received", received).put("total", total))
            return triggerInstall(dest, remote)
        } catch (e: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
            return JSONObject().put("ok", false).put("error", "Update failed: ${e.message ?: "error"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun triggerInstall(apkFile: File, remote: UpdateInfo): JSONObject {
        if (!apkFile.exists()) {
            return JSONObject().put("ok", false).put("error", "Update APK missing from cache.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            activity.runOnUiThread {
                try {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$pkgName")
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    activity.startActivity(permIntent)
                } catch (_: Throwable) {}
            }
            return JSONObject()
                .put("ok", false)
                .put("needsPermission", true)
                .put("downloaded", true)
                .put("error", "Enable 'Install unknown apps' for this app, then tap Install again.")
        }
        val uri = UpdateFileProvider.apkUri(authority)
        activity.runOnUiThread {
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, UpdateFileProvider.APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }
            activity.startActivity(installIntent)
        }
        return JSONObject()
            .put("ok", true)
            .put("installedPrompt", true)
            .put("downloaded", true)
            .put("latestVersion", remote.versionName)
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
