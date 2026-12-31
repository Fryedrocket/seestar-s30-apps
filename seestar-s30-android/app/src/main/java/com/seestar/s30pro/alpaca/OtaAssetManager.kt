package com.seestar.s30pro.alpaca

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class OtaFileEntry(
    val path: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long
)

data class OtaBundle(
    val tag: String,
    val bundleVersion: String,
    val bundleCode: Long,
    val minNativeVersionCode: Long,
    val notes: String,
    val files: List<OtaFileEntry>
)

object OtaLogic {
    const val OTA_MANIFEST_URL =
        "https://github.com/Fryedrocket/seestar-s30-apps/releases/latest/download/ota.json"
    val ALLOWED_FILES = setOf("index.html", "styles.css", "app.js", "sw.js", "icon.svg", "manifest.json")

    fun isSafeAssetPath(path: String, allowed: Set<String> = ALLOWED_FILES): Boolean {
        if (path.isBlank() || path.contains('/') || path.contains('\\') || path.contains("..")) return false
        return path in allowed
    }

    fun isAllowedUrl(rawUrl: String): Boolean = AppUpdaterLogic.isAllowedDownloadUrl(rawUrl)

    fun parseOtaManifest(
        jsonText: String,
        packageName: String,
        allowedFiles: Set<String> = ALLOWED_FILES
    ): OtaBundle? {
        val root = JSONObject(jsonText)
        val apps = root.optJSONObject("apps") ?: return null
        val app = apps.optJSONObject(packageName) ?: return null
        val ver = app.optString("bundleVersion", "").trim()
        val code = app.optLong("bundleCode", 0L)
        val minNative = app.optLong("minNativeVersionCode", 0L)
        val arr = app.optJSONArray("files") ?: return null
        if (ver.isEmpty() || arr.length() == 0) return null
        val files = ArrayList<OtaFileEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: return null
            val path = f.optString("path", "").trim()
            val url = f.optString("url", "").trim()
            val sha = f.optString("sha256", "").trim().lowercase(Locale.US)
            if (!isSafeAssetPath(path, allowedFiles) || !isAllowedUrl(url) || sha.length != 64) {
                return null
            }
            files.add(OtaFileEntry(path, url, sha, f.optLong("sizeBytes", 0L)))
        }
        return OtaBundle(
            tag = root.optString("tag", "v$ver").trim(),
            bundleVersion = ver,
            bundleCode = code,
            minNativeVersionCode = minNative,
            notes = app.optString("notes", "").ifBlank { root.optString("notes", "") }.trim(),
            files = files
        )
    }

    fun isOtaNewer(
        installedNativeVersion: String,
        installedNativeCode: Long,
        activeOtaVersion: String?,
        activeOtaCode: Long,
        bundle: OtaBundle
    ): Boolean {
        val currentCode = maxOf(installedNativeCode, activeOtaCode)
        val currentVer = if (activeOtaCode > installedNativeCode && !activeOtaVersion.isNullOrBlank()) {
            activeOtaVersion
        } else {
            installedNativeVersion
        }
        if (bundle.bundleCode > 0L && currentCode > 0L && bundle.bundleCode != currentCode) {
            return bundle.bundleCode > currentCode
        }
        return AppUpdaterLogic.compareSemver(bundle.bundleVersion, currentVer) > 0
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Play-Protect-safe Over-The-Air (OTA) updater for static web assets (HTML/CSS/JS).
 * Downloads only SHA-256-verified plain web assets from GitHub Releases into filesDir/ota_active/.
 * Never requests REQUEST_INSTALL_PACKAGES, never downloads APKs, never loads native/DEX code.
 */
class OtaAssetManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("s30pro_ota_prefs", Context.MODE_PRIVATE)
    private val activeDir = File(context.filesDir, "ota_active")
    private val stagingDir = File(context.filesDir, "ota_staging")
    private val pkgName = context.packageName

    @Volatile private var lastBundle: OtaBundle? = null

    fun activeVersion(): Pair<String?, Long> {
        val v = prefs.getString("ota_ver", null)
        val c = prefs.getLong("ota_code", 0L)
        val indexOk = File(activeDir, "index.html").isFile
        return if (indexOk && !v.isNullOrBlank()) Pair(v, c) else Pair(null, 0L)
    }

    fun isActive(): Boolean = activeVersion().first != null

    /**
     * Reads an allowed static file from the active verified OTA bundle, or null to fall back to APK assets.
     */
    fun readActiveAsset(fileName: String): ByteArray? {
        if (!OtaLogic.isSafeAssetPath(fileName)) return null
        if (!isActive()) return null
        val f = File(activeDir, fileName)
        return try {
            if (f.canonicalFile.parentFile == activeDir.canonicalFile && f.isFile) f.readBytes() else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun openWithRedirects(rawUrl: String, connectMs: Int, readMs: Int): HttpURLConnection {
        var current = rawUrl
        var redirects = 0
        while (redirects < 6) {
            if (!OtaLogic.isAllowedUrl(current)) throw SecurityException("Blocked URL: $current")
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("User-Agent", "SeestarS30Pro-OTA/1.0")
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

    private fun fetchBytes(url: String): ByteArray {
        val conn = openWithRedirects(url, connectMs = 7000, readMs = 15000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    fun checkOta(installedName: String, installedCode: Long): JSONObject {
        val (actVer, actCode) = activeVersion()
        val out = JSONObject()
            .put("activeOtaVersion", actVer ?: JSONObject.NULL)
            .put("activeOtaCode", actCode)
            .put("otaActive", actVer != null)
        return try {
            val raw = fetchBytes(OtaLogic.OTA_MANIFEST_URL)
            val bundle = OtaLogic.parseOtaManifest(String(raw, Charsets.UTF_8), pkgName)
                ?: return out.put("otaAvailable", false).put("otaOk", false)
                    .put("otaError", "Manifest missing valid bundle for $pkgName")
            lastBundle = bundle
            val newer = OtaLogic.isOtaNewer(installedName, installedCode, actVer, actCode, bundle)
            val compatible = installedCode >= bundle.minNativeVersionCode
            val totalBytes = bundle.files.sumOf { it.sizeBytes }
            val needsNative = newer && !compatible
            out.put("otaOk", true)
                .put("otaAvailable", newer && compatible)
                .put("otaNeedsNative", needsNative)
                .put("otaNeedsNativeReason", if (needsNative) "Requires native APK code ${bundle.minNativeVersionCode}+ (installed: $installedCode)" else JSONObject.NULL)
                .put("otaLatestVersion", bundle.bundleVersion)
                .put("otaLatestCode", bundle.bundleCode)
                .put("otaMinNativeCode", bundle.minNativeVersionCode)
                .put("otaSizeBytes", totalBytes)
                .put("otaNotes", bundle.notes)
                .put("otaFileCount", bundle.files.size)
        } catch (e: Throwable) {
            val detail = (e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName).take(140)
            out.put("otaOk", false)
                .put("otaAvailable", false)
                .put("otaError", detail)
        }
    }

    fun applyOtaUpdate(installedName: String, installedCode: Long): JSONObject {
        val bundle = lastBundle ?: run {
            val chk = checkOta(installedName, installedCode)
            if (!chk.optBoolean("otaOk")) return JSONObject().put("ok", false).put("error", "Could not fetch OTA manifest.")
            lastBundle ?: return JSONObject().put("ok", false).put("error", "No OTA bundle found.")
        }
        if (installedCode < bundle.minNativeVersionCode) {
            return JSONObject()
                .put("ok", false)
                .put("needsNativeApk", true)
                .put("error", "This update includes native changes — install the APK update instead.")
        }
        try {
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            for (entry in bundle.files) {
                val bytes = fetchBytes(entry.url)
                val actualSha = OtaLogic.sha256Hex(bytes)
                if (!actualSha.equals(entry.sha256, ignoreCase = true)) {
                    stagingDir.deleteRecursively()
                    return JSONObject().put("ok", false).put("error", "Integrity check failed for ${entry.path}.")
                }
                val dest = File(stagingDir, entry.path)
                FileOutputStream(dest).use { it.write(bytes) }
            }
            if (!File(stagingDir, "index.html").isFile) {
                stagingDir.deleteRecursively()
                return JSONObject().put("ok", false).put("error", "OTA bundle missing index.html.")
            }

            // Atomic swap via backup directory
            val backup = File(context.filesDir, "ota_backup")
            if (backup.exists()) backup.deleteRecursively()
            if (activeDir.exists()) activeDir.renameTo(backup)
            if (!stagingDir.renameTo(activeDir)) {
                stagingDir.copyRecursively(activeDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            if (backup.exists()) backup.deleteRecursively()

            prefs.edit()
                .putString("ota_ver", bundle.bundleVersion)
                .putLong("ota_code", bundle.bundleCode)
                .apply()

            return JSONObject()
                .put("ok", true)
                .put("appliedVersion", bundle.bundleVersion)
                .put("fileCount", bundle.files.size)
        } catch (e: Throwable) {
            try { stagingDir.deleteRecursively() } catch (_: Throwable) {}
            return JSONObject().put("ok", false).put("error", "OTA update failed: ${e.message ?: "error"}")
        }
    }

    fun resetToBuiltIn(): JSONObject {
        try {
            if (activeDir.exists()) activeDir.deleteRecursively()
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            prefs.edit().remove("ota_ver").remove("ota_code").apply()
            return JSONObject().put("ok", true).put("otaActive", false)
        } catch (e: Throwable) {
            return JSONObject().put("ok", false).put("error", e.message ?: "Could not reset OTA assets")
        }
    }
}
