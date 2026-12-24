package com.seestar.s30pro.sky

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

const val DEFAULT_SEESTAR_PORT = 32323
private const val ALPACA_DISCOVERY_PORT = 32227
private const val ALPACA_DISCOVERY_MSG = "alpacadiscovery1"

@Suppress("DEPRECATION")
private fun findWifiNetwork(context: Context?): Network? {
    val cm = context?.applicationContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return null
    return try {
        cm.allNetworks.firstOrNull { net ->
            val caps = cm.getNetworkCapabilities(net)
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    } catch (_: Throwable) {
        null
    }
}

private fun isLoopback(host: String): Boolean =
    host == "127.0.0.1" || host.equals("localhost", ignoreCase = true)

private fun openConn(url: URL, wifiNet: Network?): HttpURLConnection {
    val host = url.host ?: ""
    return if (wifiNet != null && !isLoopback(host)) {
        try { wifiNet.openConnection(url) as HttpURLConnection }
        catch (_: Throwable) { url.openConnection() as HttpURLConnection }
    } else {
        url.openConnection() as HttpURLConnection
    }
}

private fun isPortOpen(host: String, port: Int, timeoutMs: Int, wifiNet: Network?): Boolean {
    val sock = if (wifiNet != null && !isLoopback(host)) {
        try { wifiNet.socketFactory.createSocket() } catch (_: Throwable) { Socket() }
    } else {
        Socket()
    }
    return try {
        sock.connect(InetSocketAddress(host, port), timeoutMs)
        true
    } catch (_: Throwable) {
        false
    } finally {
        try { sock.close() } catch (_: Throwable) {}
    }
}

private fun isIpLiteral(s: String): Boolean = s.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$"))

private fun resolveIpv4(host: String, wifiNet: Network?): String? {
    val t = host.trim()
    if (isIpLiteral(t)) return t
    return try {
        val addrs = if (wifiNet != null) wifiNet.getAllByName(t) else InetAddress.getAllByName(t)
        addrs.firstOrNull { it is Inet4Address }?.hostAddress
    } catch (_: Throwable) {
        null
    }
}

class SkyAlpacaClient(private val context: Context) {
    private val clientId = 5000 + Random().nextInt(55000)
    private val txSeq = AtomicInteger(0)

    @Volatile var host: String = ""
        private set
    @Volatile var port: Int = DEFAULT_SEESTAR_PORT
        private set
    @Volatile var telescopeNum: Int = 0
        private set
    @Volatile var connected: Boolean = false
        private set

    fun disconnect() {
        connected = false
    }

    private fun baseUrl(): String = "http://$host:$port"

    private fun rawGet(h: String, p: Int, path: String, wifiNet: Network?, timeoutMs: Int = 2500): JSONObject {
        val tx = txSeq.incrementAndGet()
        val url = URL("http://$h:$p$path?ClientID=$clientId&ClientTransactionID=$tx")
        val conn = openConn(url, wifiNet)
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("Accept", "application/json")
        try {
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status !in 200..299) throw RuntimeException("HTTP $status")
            val json = JSONObject(body)
            val err = json.optInt("ErrorNumber", 0)
            if (err != 0) throw RuntimeException("Error $err: ${json.optString("ErrorMessage")}")
            return json
        } finally {
            conn.disconnect()
        }
    }

    private fun rawPut(path: String, params: Map<String, Any>, wifiNet: Network?): JSONObject {
        val tx = txSeq.incrementAndGet()
        val sb = StringBuilder("ClientID=$clientId&ClientTransactionID=$tx")
        for ((k, v) in params) {
            sb.append('&').append(URLEncoder.encode(k, "UTF-8")).append('=').append(URLEncoder.encode(v.toString(), "UTF-8"))
        }
        val payload = sb.toString().toByteArray(Charsets.UTF_8)
        val url = URL("${baseUrl()}$path")
        val conn = openConn(url, wifiNet)
        conn.requestMethod = "PUT"
        conn.doOutput = true
        conn.connectTimeout = 3500
        conn.readTimeout = 3500
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.setRequestProperty("Accept", "application/json")
        conn.setFixedLengthStreamingMode(payload.size)
        try {
            BufferedOutputStream(conn.outputStream).use { it.write(payload) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status !in 200..299) throw RuntimeException("HTTP $status")
            val json = JSONObject(body)
            val err = json.optInt("ErrorNumber", 0)
            if (err != 0) throw RuntimeException("Error $err: ${json.optString("ErrorMessage")}")
            return json
        } finally {
            conn.disconnect()
        }
    }

    private fun safeGet(member: String, wifiNet: Network?, default: Any? = null): Any? = try {
        rawGet(host, port, "/api/v1/telescope/$telescopeNum/$member", wifiNet, 2000).opt("Value") ?: default
    } catch (_: Throwable) {
        default
    }

    fun discoverServers(lastHost: String?, lastPort: Int): JSONObject {
        val wifiNet = findWifiNetwork(context)
        val found = Collections.newSetFromMap(ConcurrentHashMap<Pair<String, Int>, Boolean>())
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = try {
            wifi?.createMulticastLock("s30pro-sky-discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Throwable) { null }

        val targets = LinkedHashSet<InetAddress>()
        try {
            targets.add(InetAddress.getByName("255.255.255.255"))
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) ia.broadcast?.let { targets.add(it) }
            }
        } catch (_: Throwable) {}

        val sock = DatagramSocket()
        try {
            try { wifiNet?.bindSocket(sock) } catch (_: Throwable) {}
            sock.broadcast = true
            sock.soTimeout = 180
            val msg = ALPACA_DISCOVERY_MSG.toByteArray(Charsets.US_ASCII)
            val buf = ByteArray(2048)
            for (round in 0 until 2) {
                for (t in targets) {
                    try { sock.send(DatagramPacket(msg, msg.size, t, ALPACA_DISCOVERY_PORT)) } catch (_: Throwable) {}
                }
                val end = System.currentTimeMillis() + 550
                while (System.currentTimeMillis() < end) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                        val obj = JSONObject(String(pkt.data, 0, pkt.length, Charsets.UTF_8))
                        val p = obj.optInt("AlpacaPort", -1)
                        val ip = pkt.address?.hostAddress
                        if (ip != null && p in 1..65535) found.add(ip to p)
                    } catch (_: SocketTimeoutException) {
                    } catch (_: Throwable) {}
                }
                if (found.isNotEmpty()) break
            }
        } catch (_: Throwable) {
        } finally {
            sock.close()
            try { if (lock?.isHeld == true) lock.release() } catch (_: Throwable) {}
        }

        if (found.isEmpty()) {
            val candidates = LinkedHashSet<Pair<String, Int>>()
            if (!lastHost.isNullOrBlank()) candidates.add(lastHost.trim() to lastPort)
            candidates.add("10.0.0.1" to DEFAULT_SEESTAR_PORT)
            candidates.add("seestar.local" to DEFAULT_SEESTAR_PORT)
            for ((ch, cp) in candidates) {
                val net = if (isLoopback(ch)) null else wifiNet
                val rip = resolveIpv4(ch, net) ?: ch
                if (isPortOpen(rip, cp, 450, net)) found.add(rip to cp)
            }
        }

        val list = JSONArray()
        val seenIds = HashSet<String>()
        val sorted = found.sortedWith(compareBy({ if (isIpLiteral(it.first)) 0 else 1 }, { it.first }, { it.second }))
        for ((h, p) in sorted) {
            try {
                val net = if (isLoopback(h)) null else wifiNet
                val t0 = System.currentTimeMillis()
                rawGet(h, p, "/management/apiversions", net, 1800)
                val latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                val desc = try { rawGet(h, p, "/management/v1/description", net, 1800).optJSONObject("Value") } catch (_: Throwable) { null }
                val devs = try { rawGet(h, p, "/management/v1/configureddevices", net, 1800).optJSONArray("Value") } catch (_: Throwable) { null }
                val hay = StringBuilder()
                val mfg = desc?.optString("Manufacturer", "") ?: ""
                val fwVer = desc?.optString("ManufacturerVersion", "") ?: ""
                val rawName = desc?.optString("ServerName", "Alpaca Telescope") ?: "Alpaca Telescope"
                hay.append(rawName).append(' ').append(mfg).append(' ')
                var camCount = 0; var telCount = 0; var focCount = 0; var fwCount = 0
                val fp = buildString {
                    if (devs != null) {
                        val ids = ArrayList<String>()
                        for (i in 0 until devs.length()) {
                            val d = devs.getJSONObject(i)
                            hay.append(d.optString("DeviceName")).append(' ')
                            when (d.optString("DeviceType").lowercase()) {
                                "camera" -> camCount++
                                "telescope" -> telCount++
                                "focuser" -> focCount++
                                "filterwheel" -> fwCount++
                            }
                            ids.add(d.optString("UniqueID", "${d.optString("DeviceType")}:${d.optInt("DeviceNumber")}"))
                        }
                        ids.sort()
                        append(ids.joinToString("|"))
                    }
                }
                if (fp.isNotEmpty() && !seenIds.add(fp)) continue
                val low = hay.toString().lowercase()
                val (displayName, modelBadge) = when {
                    low.contains("s30") && low.contains("pro") -> "Seestar S30 Pro" to "S30 Pro"
                    low.contains("s30") && low.contains("plus") -> "Seestar S30 Plus" to "S30 Plus"
                    low.contains("s30") && camCount >= 2 -> "Seestar S30 Pro" to "S30 Pro"
                    low.contains("s30") -> "Seestar S30" to "S30"
                    low.contains("s50") -> "Seestar S50" to "S50"
                    low.contains("seestar") -> "ZWO Seestar" to "Seestar"
                    else -> rawName.replace('_', ' ').trim().ifEmpty { "Alpaca Telescope" } to "Alpaca"
                }
                val tags = JSONArray()
                if (camCount >= 2) tags.put("$camCount Cams") else if (camCount == 1) tags.put("Camera")
                if (telCount > 0) tags.put("Mount")
                if (focCount > 0) tags.put("Focus")
                if (fwCount > 0) tags.put("Filter")
                list.put(JSONObject().apply {
                    put("host", h)
                    put("port", p)
                    put("serverName", displayName)
                    put("displayName", displayName)
                    put("modelBadge", modelBadge)
                    put("deviceTags", tags)
                    put("firmware", fwVer)
                    put("latencyMs", latencyMs)
                    put("rawServerName", rawName)
                })
            } catch (_: Throwable) {}
        }
        return JSONObject().put("servers", list)
    }

    fun connect(targetHost: String, targetPort: Int): JSONObject {
        val h = targetHost.trim()
        if (h.isEmpty()) throw IllegalArgumentException("Host is empty")
        val wifiNet = if (isLoopback(h)) null else findWifiNetwork(context)
        rawGet(h, targetPort, "/management/apiversions", wifiNet, 2800)
        var tNum = 0
        try {
            val devs = rawGet(h, targetPort, "/management/v1/configureddevices", wifiNet, 2800).optJSONArray("Value")
            if (devs != null) {
                for (i in 0 until devs.length()) {
                    val d = devs.getJSONObject(i)
                    if (d.optString("DeviceType").equals("telescope", ignoreCase = true)) {
                        tNum = d.optInt("DeviceNumber", 0)
                        break
                    }
                }
            }
        } catch (_: Throwable) {}
        host = h
        port = targetPort
        telescopeNum = tNum
        try { rawPut("/api/v1/telescope/$tNum/connected", mapOf("Connected" to true), wifiNet) } catch (_: Throwable) {}
        connected = true
        return JSONObject().put("ok", true).put("host", h).put("port", targetPort).put("telescopeNum", tNum)
    }

    fun pollMount(): JSONObject {
        if (!connected || host.isEmpty()) return JSONObject().put("connected", false)
        val wifiNet = if (isLoopback(host)) null else findWifiNetwork(context)
        val isConn = safeGet("connected", wifiNet, false) == true
        if (!isConn) return JSONObject().put("connected", true).put("mountConnected", false).put("host", host).put("port", port)
        return JSONObject().apply {
            put("connected", true)
            put("mountConnected", true)
            put("host", host)
            put("port", port)
            put("ra", safeGet("rightascension", wifiNet, Double.NaN))
            put("dec", safeGet("declination", wifiNet, Double.NaN))
            put("alt", safeGet("altitude", wifiNet, Double.NaN))
            put("az", safeGet("azimuth", wifiNet, Double.NaN))
            put("tracking", safeGet("tracking", wifiNet, false) == true)
            put("slewing", safeGet("slewing", wifiNet, false) == true)
            put("atPark", safeGet("atpark", wifiNet, false) == true)
            put("siteLat", safeGet("sitelatitude", wifiNet, JSONObject.NULL))
            put("siteLon", safeGet("sitelongitude", wifiNet, JSONObject.NULL))
        }
    }

    fun gotoCoords(ra: Double, dec: Double): JSONObject {
        val wifiNet = if (isLoopback(host)) null else findWifiNetwork(context)
        rawPut("/api/v1/telescope/$telescopeNum/slewtocoordinatesasync", mapOf("RightAscension" to ra, "Declination" to dec), wifiNet)
        return JSONObject().put("ok", true)
    }

    fun syncCoords(ra: Double, dec: Double): JSONObject {
        val wifiNet = if (isLoopback(host)) null else findWifiNetwork(context)
        rawPut("/api/v1/telescope/$telescopeNum/synctocoordinates", mapOf("RightAscension" to ra, "Declination" to dec), wifiNet)
        return JSONObject().put("ok", true)
    }

    fun abortSlew(): JSONObject {
        val wifiNet = if (isLoopback(host)) null else findWifiNetwork(context)
        rawPut("/api/v1/telescope/$telescopeNum/abortslew", emptyMap(), wifiNet)
        return JSONObject().put("ok", true)
    }

    fun setTracking(enabled: Boolean): JSONObject {
        val wifiNet = if (isLoopback(host)) null else findWifiNetwork(context)
        rawPut("/api/v1/telescope/$telescopeNum/tracking", mapOf("Tracking" to enabled), wifiNet)
        return JSONObject().put("ok", true)
    }
}
