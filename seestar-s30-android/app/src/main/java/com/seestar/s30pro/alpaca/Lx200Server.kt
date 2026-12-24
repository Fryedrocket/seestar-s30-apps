package com.seestar.s30pro.alpaca

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

const val DEFAULT_LX200_PORT = 4030

interface Lx200MountAdapter {
    fun isConnected(): Boolean = true
    fun getRaHours(): Double
    fun getDecDeg(): Double
    fun getAltDeg(): Double
    fun getAzDeg(): Double
    fun getSiteLat(): Double
    fun getSiteLon(): Double
    fun isSlewing(): Boolean = false
    fun isTracking(): Boolean = true
    fun isParked(): Boolean = false
    fun slewTo(raHours: Double, decDeg: Double): Boolean
    fun syncTo(raHours: Double, decDeg: Double): Boolean
    fun abortSlew()
    fun moveAxis(axis: Int, rateDegPerSec: Double) {}
    fun park() {}
    fun unpark() {}
    fun setSite(lat: Double?, lon: Double?) {}
}

class Lx200SessionState {
    var targetRaHours: Double? = null
    var targetDecDeg: Double? = null
    var siteLatDraft: Double? = null
    var siteLonDraft: Double? = null
    var highPrecision: Boolean = true
    var slewRateDegPerSec: Double = 1.5
}

/**
 * Pure-JVM Meade LX200 Classic protocol handler hardened for SkySafari Plus/Pro and Stellarium Mobile Plus.
 */
object Lx200Protocol {

    fun formatRa(hours: Double, highPrecision: Boolean = true): String {
        val norm = if (hours.isFinite()) ((hours % 24.0) + 24.0) % 24.0 else 0.0
        return if (highPrecision) {
            val totalSec = Math.round(norm * 3600.0).toInt() % (24 * 3600)
            val hh = totalSec / 3600
            val mm = (totalSec % 3600) / 60
            val ss = totalSec % 60
            String.format(Locale.US, "%02d:%02d:%02d#", hh, mm, ss)
        } else {
            // Avoid rollover mismatch between hh:mm and tenths of a minute
            val totalTenths = Math.round(norm * 600.0).toInt() % (24 * 600)
            val hh = totalTenths / 600
            val mm = (totalTenths % 600) / 10
            val tenths = totalTenths % 10
            String.format(Locale.US, "%02d:%02d.%d#", hh, mm, tenths)
        }
    }

    fun formatDec(deg: Double, highPrecision: Boolean = true): String {
        val safe = if (deg.isFinite()) deg.coerceIn(-90.0, 90.0) else 0.0
        val sign = if (safe < 0) '-' else '+'
        val a = abs(safe)
        return if (highPrecision) {
            val totalSec = Math.round(a * 3600.0).toInt()
            val dd = totalSec / 3600
            val mm = (totalSec % 3600) / 60
            val ss = totalSec % 60
            String.format(Locale.US, "%c%02d*%02d:%02d#", sign, dd, mm, ss)
        } else {
            val totalMin = Math.round(a * 60.0).toInt()
            val dd = totalMin / 60
            val mm = totalMin % 60
            String.format(Locale.US, "%c%02d*%02d#", sign, dd, mm)
        }
    }

    fun formatAz(deg: Double): String {
        val norm = if (deg.isFinite()) ((deg % 360.0) + 360.0) % 360.0 else 0.0
        val totalSec = Math.round(norm * 3600.0).toInt() % (360 * 3600)
        val dd = totalSec / 3600
        val mm = (totalSec % 3600) / 60
        val ss = totalSec % 60
        return String.format(Locale.US, "%03d*%02d:%02d#", dd, mm, ss)
    }

    fun formatSiteLon(eastPositiveDeg: Double): String {
        // LX200 uses West positive (0..360 or signed +/-DDD*MM#)
        val westDeg = if (eastPositiveDeg.isFinite()) ((-eastPositiveDeg % 360.0) + 360.0) % 360.0 else 0.0
        val totalMin = Math.round(westDeg * 60.0).toInt() % (360 * 60)
        val dd = totalMin / 60
        val mm = totalMin % 60
        return String.format(Locale.US, "%03d*%02d#", dd, mm)
    }

    fun formatUtcOffset(): String {
        // Meade :GG# returns hours to ADD to local time to get UTC (so PST UTC-8 returns "+08#")
        val offsetSec = ZoneId.systemDefault().rules.getOffset(Instant.now()).totalSeconds
        val meadeHours = -offsetSec / 3600.0
        val sign = if (meadeHours < 0) '-' else '+'
        val absH = abs(Math.round(meadeHours)).toInt()
        return String.format(Locale.US, "%c%02d#", sign, absH)
    }

    fun computeLocalSiderealHours(eastLonDeg: Double): Double {
        val jd = Instant.now().toEpochMilli() / 86400000.0 + 2440587.5
        val t = (jd - 2451545.0) / 36525.0
        var gmstDeg = 280.46061837 + 360.98564736629 * (jd - 2451545.0) + 0.000387933 * t * t - (t * t * t) / 38710000.0
        gmstDeg = ((gmstDeg % 360.0) + 360.0) % 360.0
        return ((gmstDeg / 15.0 + eastLonDeg / 15.0) % 24.0 + 24.0) % 24.0
    }

    /** Accepts HH:MM:SS, HH:MM:SS.s, HH:MM.t, HH:MM, with optional leading spaces */
    fun parseRa(raw: String): Double? {
        val s = raw.trim()
        val m = Regex("^(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}(?:\\.\\d+)?)|\\.(\\d+))?$").matchEntire(s) ?: return null
        val hh = m.groupValues[1].toDoubleOrNull() ?: return null
        val mm = m.groupValues[2].toDoubleOrNull() ?: return null
        val ss = m.groupValues[3].toDoubleOrNull() ?: 0.0
        val fracMin = m.groupValues[4].takeIf { it.isNotEmpty() }?.let { "0.$it".toDoubleOrNull() } ?: 0.0
        if (mm >= 60.0 || ss >= 60.0) return null
        val hrs = hh + (mm + fracMin) / 60.0 + ss / 3600.0
        return if (hrs in 0.0..24.0) hrs % 24.0 else null
    }

    /** Accepts +/-DD*MM:SS, +/-DD°MM:SS, +/-DD\xDFMM:SS (Meade), +/-DD:MM:SS, +/-DD*MM.t, +/-DDD*MM, with optional spaces */
    fun parseDec(raw: String): Double? {
        val s = raw.replace("\u00C2", "").trim()
        val m = Regex("^([+-]?)\\s*(\\d{1,3})\\s*[*°:\\u00DF\\u00B0']\\s*(\\d{1,2})(?:\\s*[:'’]\\s*(\\d{1,2}(?:\\.\\d+)?)|\\.(\\d+))?$").matchEntire(s)
            ?: return null
        val sign = if (m.groupValues[1] == "-") -1.0 else 1.0
        val dd = m.groupValues[2].toDoubleOrNull() ?: return null
        val mm = m.groupValues[3].toDoubleOrNull() ?: return null
        val ss = m.groupValues[4].toDoubleOrNull() ?: 0.0
        val fracMin = m.groupValues[5].takeIf { it.isNotEmpty() }?.let { "0.$it".toDoubleOrNull() } ?: 0.0
        if (mm >= 60.0 || ss >= 60.0) return null
        val valDeg = sign * (dd + (mm + fracMin) / 60.0 + ss / 3600.0)
        return if (valDeg in -360.0..360.0) valDeg else null
    }

    fun handleCommand(rawCmd: String, state: Lx200SessionState, mount: Lx200MountAdapter): String? {
        val cmd = rawCmd.trim()
        if (cmd.isEmpty()) return null
        // Alignment query ACK (sent by Stellarium Mobile Plus & SkySafari to detect LX200)
        if (cmd == "\u0006") return "A"
        val body = cmd.removePrefix(":").removeSuffix("#").trim()
        if (body.isEmpty()) return null

        return when {
            body == "GR" -> formatRa(mount.getRaHours(), state.highPrecision)
            body == "GD" -> formatDec(mount.getDecDeg(), state.highPrecision)
            body == "GA" -> formatDec(mount.getAltDeg(), state.highPrecision)
            body == "GZ" -> formatAz(mount.getAzDeg())
            body == "GS" -> formatRa(computeLocalSiderealHours(mount.getSiteLon()), true)
            body == "Gt" -> formatDec(mount.getSiteLat(), false)
            body == "Gg" -> formatSiteLon(mount.getSiteLon())
            body == "GVP" -> "LX200#"
            body == "GVN" -> "3.1.0#"
            body == "GVD" -> "Dec 22 2026#"
            body == "GVT" -> "00:00:00#"
            body == "GVF" -> "Seestar S30 Pro#"
            body == "GM" -> "Seestar S30#"
            body == "GN" -> "Site 2#"
            body == "GO" -> "Site 3#"
            body == "GP" -> "Site 4#"
            body == "GT" -> "60.0#"
            body == "GW" -> when {
                mount.isParked() -> "AN0#"
                mount.isTracking() -> "AT2#"
                else -> "AN1#"
            }
            body == "GU" -> buildString {
                if (!mount.isTracking()) append('n')
                if (!mount.isSlewing()) append('N')
                if (mount.isParked()) append('P')
                append("A#")
            }
            body == "Gstat" -> when {
                !mount.isConnected() -> "5#"
                mount.isParked() -> "5#"
                mount.isSlewing() -> "6#"
                mount.isTracking() -> "0#"
                else -> "1#"
            }
            body == "GL" -> {
                val now = LocalTime.now()
                String.format(Locale.US, "%02d:%02d:%02d#", now.hour, now.minute, now.second)
            }
            body == "GC" -> {
                val d = LocalDate.now()
                String.format(Locale.US, "%02d/%02d/%02d#", d.monthValue, d.dayOfMonth, d.year % 100)
            }
            body == "GG" -> formatUtcOffset()
            body == "D" -> if (mount.isSlewing()) "\u007F#" else " #"
            body == "U" -> { state.highPrecision = !state.highPrecision; null }
            body == "P" -> { state.highPrecision = !state.highPrecision; if (state.highPrecision) "HIGH PRECISION" else "LOW PRECISION" }
            body == "PO" -> null
            body.startsWith("Sr") -> {
                val parsed = parseRa(body.substring(2))
                if (parsed != null) { state.targetRaHours = parsed; "1" } else "0"
            }
            body.startsWith("Sd") -> {
                val parsed = parseDec(body.substring(2))
                if (parsed != null && parsed in -90.0..90.0) { state.targetDecDeg = parsed; "1" } else "0"
            }
            body.startsWith("St") -> {
                val parsed = parseDec(body.substring(2))
                if (parsed != null && parsed in -90.0..90.0) {
                    state.siteLatDraft = parsed
                    mount.setSite(parsed, null)
                    "1"
                } else "0"
            }
            body.startsWith("Sg") -> {
                val parsed = parseDec(body.substring(2))
                if (parsed != null && parsed in -360.0..360.0) {
                    // Convert LX200 West-positive (0..360) to standard East-positive (-180..180)
                    var eastLon = -parsed
                    while (eastLon > 180.0) eastLon -= 360.0
                    while (eastLon < -180.0) eastLon += 360.0
                    state.siteLonDraft = eastLon
                    mount.setSite(null, eastLon)
                    "1"
                } else "0"
            }
            body.startsWith("SL") || body.startsWith("SG") || body.startsWith("Sw") -> "1"
            body.startsWith("SC") -> "1Updating planetary data# #"
            body == "MS" -> {
                if (!mount.isConnected()) return "1Seestar not connected#"
                val ra = state.targetRaHours
                val dec = state.targetDecDeg
                if (ra != null && dec != null && mount.slewTo(ra, dec)) "0" else "1Object not reachable#"
            }
            body == "CM" -> {
                if (!mount.isConnected()) return "Not connected#"
                val ra = state.targetRaHours
                val dec = state.targetDecDeg
                if (ra != null && dec != null && mount.syncTo(ra, dec)) "Synced#" else "Error#"
            }
            body == "RS" -> { state.slewRateDegPerSec = 4.0; null }
            body == "RM" -> { state.slewRateDegPerSec = 1.5; null }
            body == "RC" -> { state.slewRateDegPerSec = 0.5; null }
            body == "RG" -> { state.slewRateDegPerSec = 0.15; null }
            body == "Mn" -> { mount.moveAxis(1, state.slewRateDegPerSec); null }
            body == "Ms" -> { mount.moveAxis(1, -state.slewRateDegPerSec); null }
            body == "Me" -> { mount.moveAxis(0, state.slewRateDegPerSec); null }
            body == "Mw" -> { mount.moveAxis(0, -state.slewRateDegPerSec); null }
            body == "Q" || body == "Qn" || body == "Qs" || body == "Qe" || body == "Qw" -> {
                mount.abortSlew()
                null
            }
            body == "hP" -> { mount.park(); null }
            body == "hW" -> { mount.unpark(); null }
            body == "F+" || body == "F-" || body == "FQ" -> null
            else -> null
        }
    }
}

class Lx200Server(
    private val mount: Lx200MountAdapter,
    val port: Int = DEFAULT_LX200_PORT,
    private val ipProvider: () -> String? = { defaultLanIpv4() }
) {
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val clientCount = AtomicInteger(0)
    private val logLock = Any()
    private val recentLogs = ArrayDeque<String>()

    @Volatile var running = false
        private set
    @Volatile var lastError: String = ""
        private set

    private fun recordLog(msg: String) {
        synchronized(logLock) {
            val ts = LocalTime.now().let { String.format(Locale.US, "%02d:%02d:%02d", it.hour, it.minute, it.second) }
            recentLogs.addLast("$ts $msg")
            while (recentLogs.size > 12) recentLogs.removeFirst()
        }
    }

    fun start(): Boolean {
        if (running) return true
        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(port), 8)
            serverSocket = ss
            running = true
            lastError = ""
            recordLog("Listening on port $port")
            pool.execute {
                while (running) {
                    try {
                        val sock = ss.accept()
                        pool.execute { handleClient(sock) }
                    } catch (_: Throwable) {
                        if (!running) break
                    }
                }
            }
            true
        } catch (e: Throwable) {
            running = false
            lastError = e.message ?: "Could not bind TCP port $port"
            recordLog("Error: $lastError")
            false
        }
    }

    fun stop() {
        running = false
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null
        for (s in activeSockets) {
            try { s.close() } catch (_: Throwable) {}
        }
        activeSockets.clear()
        recordLog("Stopped")
    }

    fun statusJson(): JSONObject = JSONObject().apply {
        put("running", running)
        put("port", port)
        put("clients", clientCount.get())
        put("ip", ipProvider() ?: defaultLanIpv4() ?: "127.0.0.1")
        put("error", if (lastError.isEmpty()) JSONObject.NULL else lastError)
        val arr = JSONArray()
        synchronized(logLock) {
            for (line in recentLogs.toList().asReversed()) arr.put(line)
        }
        put("logs", arr)
    }

    private fun handleClient(sock: Socket) {
        activeSockets.add(sock)
        clientCount.incrementAndGet()
        val peer = sock.inetAddress?.hostAddress ?: "client"
        recordLog("Connected: $peer")
        sock.use {
            try {
                it.tcpNoDelay = true
                // Keep idle SkySafari / Stellarium sessions alive indefinitely!
                it.soTimeout = 0
                val inp = BufferedInputStream(it.getInputStream())
                val out = BufferedOutputStream(it.getOutputStream())
                val state = Lx200SessionState()
                val buf = StringBuilder()
                while (running) {
                    val b = inp.read()
                    if (b == -1) break
                    if (b == 0x06) {
                        buf.setLength(0)
                        out.write("A".toByteArray(Charsets.US_ASCII))
                        out.flush()
                        recordLog("ACK -> A")
                        continue
                    }
                    val c = (b and 0xFF).toChar()
                    if (c == '#') {
                        val cmd = buf.toString()
                        buf.setLength(0)
                        if (cmd.isNotBlank()) {
                            val resp = Lx200Protocol.handleCommand(cmd, state, mount)
                            if (resp != null) {
                                out.write(resp.toByteArray(Charsets.US_ASCII))
                                out.flush()
                            }
                            // Avoid spamming log with high-frequency polls unless interesting
                            val core = cmd.trim().removePrefix(":")
                            if (core !in setOf("GR", "GD", "GA", "GZ", "D", "GS")) {
                                recordLog("$core -> ${resp ?: "(ok)"}")
                            }
                        }
                    } else if (c != '\r' && c != '\n') {
                        if (buf.length < 128) buf.append(c)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                activeSockets.remove(sock)
                clientCount.decrementAndGet()
                recordLog("Disconnected: $peer")
            }
        }
    }

    companion object {
        fun defaultLanIpv4(): String? {
            var fallback: String? = null
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces != null && ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name.lowercase(Locale.ROOT)
                    val isWifiLike = name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("eth") || name.startsWith("swlan")
                    for (ia in iface.interfaceAddresses) {
                        val addr = ia.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (isWifiLike) return ip
                            if (addr.isSiteLocalAddress && fallback == null && !name.startsWith("rmnet") && !name.startsWith("ccmni")) {
                                fallback = ip
                            }
                        }
                    }
                }
            } catch (_: Throwable) {}
            return fallback
        }
    }
}
