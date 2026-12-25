package com.seestar.s30pro.alpaca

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
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.ArrayDeque
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

const val ALPACA_DISCOVERY_PORT = 32227
const val ALPACA_DISCOVERY_MSG = "alpacadiscovery1"

class AlpacaException(
    message: String,
    val errorNumber: Int = -1,
    val statusCode: Int = 0
) : RuntimeException(message)

fun classifyOpticalChannel(name: String, index: Int): String {
    val hay = name.lowercase(Locale.ROOT)
    if (listOf("wide", "imx586", "6mm", "63", "广角").any { hay.contains(it) }) return "wide"
    if (listOf("tele", "imx585", "160mm", "main", "长焦").any { hay.contains(it) }) return "telephoto"
    return if (index == 1) "wide" else "telephoto"
}

private fun urlEncode(s: String): String = URLEncoder.encode(s, "UTF-8")

const val SEESTAR_ALPACA_PORT = 32323
const val SEESTAR_ALP_BRIDGE_PORT = 5555
const val STANDARD_ALPACA_PORT = 11111
const val SEESTAR_NATIVE_RPC_PORT = 4700

private val ALPACA_SWEEP_PORTS = intArrayOf(SEESTAR_ALPACA_PORT, SEESTAR_ALP_BRIDGE_PORT, STANDARD_ALPACA_PORT)

/** Returns the active Wi-Fi Network if present so traffic stays on Wi-Fi even without internet (e.g. Seestar AP mode). */
@Suppress("DEPRECATION")
fun findWifiNetwork(context: Context?): Network? {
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

private fun isLoopbackHost(host: String): Boolean =
    host == "127.0.0.1" || host.equals("localhost", ignoreCase = true)

private fun openHttpConnection(url: URL, wifiNetwork: Network?): HttpURLConnection {
    val host = url.host ?: ""
    return if (wifiNetwork != null && !isLoopbackHost(host)) {
        try {
            wifiNetwork.openConnection(url) as HttpURLConnection
        } catch (_: Throwable) {
            url.openConnection() as HttpURLConnection
        }
    } else {
        url.openConnection() as HttpURLConnection
    }
}

private fun isTcpPortOpen(host: String, port: Int, timeoutMs: Int, wifiNetwork: Network?): Boolean {
    val sock = if (wifiNetwork != null && !isLoopbackHost(host)) {
        try {
            wifiNetwork.socketFactory.createSocket()
        } catch (_: Throwable) {
            Socket()
        }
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

private fun detectLocalIpv4Addresses(): List<Inet4Address> {
    val list = ArrayList<Inet4Address>()
    try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces != null && ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            for (ia in iface.interfaceAddresses) {
                val addr = ia.address
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    list.add(addr)
                }
            }
        }
    } catch (_: Throwable) {
    }
    return list
}

data class DiscoveryReport(
    val servers: List<JSONObject>,
    val seestarWithoutAlpaca: List<String>,
    val diagnostics: JSONObject
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("servers", JSONArray(servers))
        put("seestarWithoutAlpaca", JSONArray(seestarWithoutAlpaca))
        put("diagnostics", diagnostics)
    }
}

private fun resolveIpv4(host: String, wifiNetwork: Network?): String? {
    val trimmed = host.trim()
    if (trimmed.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$"))) return trimmed
    return try {
        val addrs = if (wifiNetwork != null) wifiNetwork.getAllByName(trimmed) else InetAddress.getAllByName(trimmed)
        addrs.firstOrNull { it is Inet4Address }?.hostAddress
    } catch (_: Throwable) {
        null
    }
}

private fun serverFingerprint(info: JSONObject): String {
    val devs = info.optJSONArray("devices") ?: return ""
    val ids = ArrayList<String>()
    for (i in 0 until devs.length()) {
        val d = devs.getJSONObject(i)
        val uid = d.optString("UniqueID", "").trim()
        val key = if (uid.isNotEmpty()) uid else "${d.optString("DeviceType")}:${d.optInt("DeviceNumber")}:${d.optString("DeviceName")}"
        ids.add(key)
    }
    ids.sort()
    return ids.joinToString("|")
}

private fun isIpLiteral(host: String): Boolean =
    host.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$"))

fun discoverAlpacaServers(
    context: Context?,
    timeoutMs: Int = 1400,
    lastHost: String? = null,
    lastPort: Int = SEESTAR_ALPACA_PORT
): DiscoveryReport {
    val tStart = System.currentTimeMillis()
    val foundEndpoints = Collections.newSetFromMap(ConcurrentHashMap<Pair<String, Int>, Boolean>())
    val seestarRpcOnly = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    val steps = JSONArray()

    val wifiNet = findWifiNetwork(context)
    val localIps = detectLocalIpv4Addresses()
    val localIpStrings = localIps.mapNotNull { it.hostAddress }
    val subnets = LinkedHashSet<String>()
    for (ip in localIpStrings) {
        val parts = ip.split('.')
        if (parts.size == 4) subnets.add("${parts[0]}.${parts[1]}.${parts[2]}")
    }

    val wifi = context?.applicationContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val lock = try {
        wifi?.createMulticastLock("s30pro-alpaca-discovery")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    } catch (_: Throwable) {
        null
    }

    // ---- Stage 1: Standard UDP 32227 Alpaca discovery broadcast ----
    var udpHits = 0
    val udpTargets = LinkedHashSet<InetAddress>()
    try {
        udpTargets.add(InetAddress.getByName("255.255.255.255"))
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces != null && ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            for (ia in iface.interfaceAddresses) {
                ia.broadcast?.let { udpTargets.add(it) }
            }
        }
    } catch (_: Throwable) {
    }

    val udpSock = DatagramSocket()
    try {
        try { wifiNet?.bindSocket(udpSock) } catch (_: Throwable) {}
        udpSock.broadcast = true
        udpSock.soTimeout = 180
        val msgBytes = ALPACA_DISCOVERY_MSG.toByteArray(Charsets.US_ASCII)
        val buf = ByteArray(4096)

        val rounds = 2
        val perRoundMs = maxOf(450, timeoutMs / rounds)
        for (round in 0 until rounds) {
            for (addr in udpTargets) {
                try {
                    udpSock.send(DatagramPacket(msgBytes, msgBytes.size, addr, ALPACA_DISCOVERY_PORT))
                } catch (_: Throwable) {
                }
            }
            val deadline = System.currentTimeMillis() + perRoundMs
            while (System.currentTimeMillis() < deadline) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    udpSock.receive(pkt)
                    val txt = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val obj = JSONObject(txt)
                    val port = obj.optInt("AlpacaPort", -1)
                    val ip = pkt.address?.hostAddress
                    if (ip != null && port in 1..65535) {
                        if (foundEndpoints.add(ip to port)) udpHits++
                    }
                } catch (_: SocketTimeoutException) {
                    // Keep listening until round deadline
                } catch (_: Throwable) {
                }
            }
            if (udpHits > 0) break // Fast path: stop as soon as UDP locates the scope
        }
    } catch (_: Throwable) {
    } finally {
        udpSock.close()
        try {
            if (lock?.isHeld == true) lock.release()
        } catch (_: Throwable) {
        }
    }
    steps.put("UDP 32227: $udpHits found")

    // ---- Stage 2: Direct probes only if UDP found nothing ----
    if (foundEndpoints.isEmpty()) {
        val directTargets = LinkedHashSet<Pair<String, Int>>()
        if (!lastHost.isNullOrBlank()) {
            directTargets.add(lastHost.trim() to lastPort)
        }
        directTargets.add("10.0.0.1" to SEESTAR_ALPACA_PORT)
        directTargets.add("seestar.local" to SEESTAR_ALPACA_PORT)

        var directHits = 0
        val directPool = Executors.newFixedThreadPool(minOf(6, maxOf(1, directTargets.size)))
        try {
            for ((rawHost, port) in directTargets) {
                directPool.execute {
                    val targetNet = if (isLoopbackHost(rawHost)) null else wifiNet
                    val resolvedIp = resolveIpv4(rawHost, targetNet) ?: rawHost
                    if (isTcpPortOpen(resolvedIp, port, 450, targetNet)) {
                        if (foundEndpoints.add(resolvedIp to port)) directHits++
                    }
                }
            }
            for (rawHost in listOf("10.0.0.1", "seestar.local")) {
                directPool.execute {
                    val resolvedIp = resolveIpv4(rawHost, wifiNet) ?: rawHost
                    if (isTcpPortOpen(resolvedIp, SEESTAR_NATIVE_RPC_PORT, 450, wifiNet)) {
                        seestarRpcOnly.add(resolvedIp)
                    }
                }
            }
        } finally {
            directPool.shutdown()
            directPool.awaitTermination(2500, TimeUnit.MILLISECONDS)
        }
        steps.put("Direct probes (10.0.0.1, seestar.local): $directHits found")
    } else {
        steps.put("Direct probes: skipped (already found via UDP)")
    }

    // ---- Stage 3: /24 subnet sweep only if still nothing found ----
    if (foundEndpoints.isEmpty()) {
        var sweepHits = 0
        if (subnets.isNotEmpty()) {
            val sweepPool = Executors.newFixedThreadPool(48)
            try {
                for (prefix in subnets.take(2)) {
                    for (octet in 1..254) {
                        val ip = "$prefix.$octet"
                        if (ip in localIpStrings) continue
                        sweepPool.execute {
                            for (port in ALPACA_SWEEP_PORTS) {
                                if (isTcpPortOpen(ip, port, 200, wifiNet)) {
                                    if (foundEndpoints.add(ip to port)) sweepHits++
                                }
                            }
                            if (isTcpPortOpen(ip, SEESTAR_NATIVE_RPC_PORT, 160, wifiNet)) {
                                seestarRpcOnly.add(ip)
                            }
                        }
                    }
                }
            } finally {
                sweepPool.shutdown()
                sweepPool.awaitTermination(5000, TimeUnit.MILLISECONDS)
            }
            steps.put("Subnet sweep (${subnets.joinToString(", ")}.x): $sweepHits found")
        } else {
            steps.put("Subnet sweep: skipped (no Wi-Fi IPv4)")
        }
    } else {
        steps.put("Subnet sweep: skipped (fast scan)")
    }

    // Verify candidates and deduplicate by resolved IP:port and device UniqueID fingerprint
    val verified = ArrayList<JSONObject>()
    val verifiedHosts = HashSet<String>()
    val seenByFingerprint = LinkedHashMap<String, JSONObject>()

    val sortedCandidates = foundEndpoints.sortedWith(
        compareBy<Pair<String, Int>>({ if (isIpLiteral(it.first)) 0 else 1 }, { it.first }, { it.second })
    )
    for ((ip, port) in sortedCandidates) {
        val info = probeAlpacaServer(ip, port, timeoutMs = 2000, wifiNetwork = if (isLoopbackHost(ip)) null else wifiNet)
        if (!info.optBoolean("reachable")) continue
        val fp = serverFingerprint(info)
        if (fp.isNotEmpty()) {
            val existing = seenByFingerprint[fp]
            if (existing != null) {
                // Prefer literal IP over hostname
                if (!isIpLiteral(existing.optString("host")) && isIpLiteral(ip)) {
                    seenByFingerprint[fp] = info
                }
                continue
            }
            seenByFingerprint[fp] = info
        } else {
            verified.add(info)
        }
        verifiedHosts.add(ip)
    }
    verified.addAll(seenByFingerprint.values)

    val rpcWithoutAlpaca = seestarRpcOnly
        .filter { it !in verifiedHosts }
        .sorted()

    val elapsed = System.currentTimeMillis() - tStart
    val diag = JSONObject().apply {
        put("wifiConnected", wifiNet != null)
        put("localIps", JSONArray(localIpStrings))
        put("subnets", JSONArray(subnets.toList()))
        put("steps", steps)
        put("elapsedMs", elapsed)
        put("seestarRpcDetected", rpcWithoutAlpaca.isNotEmpty())
    }
    return DiscoveryReport(verified, rpcWithoutAlpaca, diag)
}

fun probeAlpacaServer(
    host: String,
    port: Int,
    timeoutMs: Int = 2500,
    wifiNetwork: Network? = null
): JSONObject {
    val client = AlpacaClient(host, port, timeoutMs = timeoutMs, wifiNetwork = wifiNetwork)
    val info = JSONObject().apply {
        put("host", host)
        put("port", port)
        put("baseUrl", "http://$host:$port")
        put("reachable", false)
        put("apiVersions", JSONArray())
        put("serverName", "Unknown Alpaca Server")
        put("manufacturer", "")
        put("manufacturerVersion", "")
        put("location", "")
        put("isSeestar", false)
        put("devices", JSONArray())
        put("error", JSONObject.NULL)
    }
    val t0 = System.currentTimeMillis()
    try {
        val vers = client.rawGet("/management/apiversions")
        info.put("apiVersions", vers.optJSONArray("Value") ?: JSONArray())
        info.put("reachable", true)
        info.put("latencyMs", (System.currentTimeMillis() - t0).coerceAtLeast(1L))
    } catch (e: Throwable) {
        info.put("error", e.message ?: "Unreachable")
        return info
    }

    try {
        val desc = client.rawGet("/management/v1/description").optJSONObject("Value")
        if (desc != null) {
            info.put("serverName", desc.optString("ServerName", "Unknown Alpaca Server"))
            info.put("manufacturer", desc.optString("Manufacturer", ""))
            info.put("manufacturerVersion", desc.optString("ManufacturerVersion", ""))
            info.put("location", desc.optString("Location", ""))
        }
    } catch (_: Throwable) {
    }

    try {
        val devs = client.rawGet("/management/v1/configureddevices").optJSONArray("Value") ?: JSONArray()
        info.put("devices", devs)
        val hay = StringBuilder()
            .append(info.optString("serverName")).append(' ')
            .append(info.optString("manufacturer")).append(' ')
        var camCount = 0
        var telCount = 0
        var focCount = 0
        var fwCount = 0
        var swCount = 0
        for (i in 0 until devs.length()) {
            val d = devs.getJSONObject(i)
            hay.append(d.optString("DeviceName")).append(' ')
            when (d.optString("DeviceType").lowercase(Locale.ROOT)) {
                "camera" -> camCount++
                "telescope" -> telCount++
                "focuser" -> focCount++
                "filterwheel" -> fwCount++
                "switch" -> swCount++
            }
        }
        val low = hay.toString().lowercase(Locale.ROOT)
        val isSeestar = listOf("seestar", "s30", "s50", "zwo").any { low.contains(it) }
        info.put("isSeestar", isSeestar)

        val (displayName, modelBadge) = when {
            low.contains("s30") && low.contains("pro") -> "Seestar S30 Pro" to "S30 Pro"
            low.contains("s30") && low.contains("plus") -> "Seestar S30 Plus" to "S30 Plus"
            low.contains("s30") && camCount >= 2 -> "Seestar S30 Pro" to "S30 Pro"
            low.contains("s30") -> "Seestar S30" to "S30"
            low.contains("s50") -> "Seestar S50" to "S50"
            low.contains("seestar") -> "ZWO Seestar" to "Seestar"
            else -> {
                val raw = info.optString("serverName", "Alpaca Telescope")
                    .replace('_', ' ')
                    .trim()
                    .ifEmpty { "Alpaca Telescope" }
                raw to if (raw.contains("zwo", ignoreCase = true)) "ZWO" else "Alpaca"
            }
        }
        val tags = JSONArray()
        if (camCount >= 2) tags.put("$camCount Cams") else if (camCount == 1) tags.put("Camera")
        if (telCount > 0) tags.put("Mount")
        if (focCount > 0) tags.put(if (focCount >= 2) "Dual Focus" else "Focus")
        if (fwCount > 0) tags.put("Filter")
        if (swCount > 0) tags.put("Dew")

        val summaryParts = ArrayList<String>()
        for (i in 0 until tags.length()) summaryParts.add(tags.getString(i))
        info.put("displayName", displayName)
        info.put("modelBadge", modelBadge)
        info.put("deviceTags", tags)
        info.put("deviceSummary", summaryParts.joinToString(" · "))
        info.put("firmware", info.optString("manufacturerVersion", ""))
    } catch (_: Throwable) {
    }
    return info
}

class AlpacaClient(
    val host: String,
    val port: Int,
    private val clientId: Int = 1000 + Random().nextInt(60000),
    private val timeoutMs: Int = 5000,
    private val maxLogs: Int = 150,
    private val wifiNetwork: Network? = null
) {
    private val txSeq = AtomicInteger(0)
    private val logLock = Any()
    private val logs = ArrayDeque<JSONObject>()
    private val tsFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    val baseUrl: String get() = "http://$host:$port"

    fun getLogs(limit: Int = 80): JSONArray {
        val arr = JSONArray()
        synchronized(logLock) {
            val list = logs.toList().asReversed()
            for (i in 0 until minOf(limit, list.size)) {
                arr.put(list[i])
            }
        }
        return arr
    }

    fun clearLogs() = synchronized(logLock) { logs.clear() }

    private fun recordLog(
        method: String,
        path: String,
        status: Int,
        latencyMs: Double,
        clientTx: Int,
        serverTx: Int?,
        errNum: Int,
        errMsg: String,
        summary: String
    ) {
        val obj = JSONObject().apply {
            put("ts", tsFmt.format(Date()))
            put("method", method)
            put("path", path)
            put("status", status)
            put("latencyMs", Math.round(latencyMs * 10.0) / 10.0)
            put("clientTx", clientTx)
            put("serverTx", serverTx ?: JSONObject.NULL)
            put("errorNumber", errNum)
            put("errorMessage", errMsg)
            put("summary", summary)
        }
        synchronized(logLock) {
            logs.addLast(obj)
            while (logs.size > maxLogs) logs.removeFirst()
        }
    }

    private fun summarize(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is Double -> String.format(Locale.US, "%.4f", v)
        is JSONArray -> "[${v.length()} items]"
        is JSONObject -> "{${v.length()} keys}"
        else -> v.toString().take(48)
    }

    private fun rawGetOnce(path: String, params: Map<String, Any>?, quiet: Boolean): JSONObject {
        val tx = txSeq.incrementAndGet()
        val qs = StringBuilder("ClientID=$clientId&ClientTransactionID=$tx")
        params?.forEach { (k, v) ->
            qs.append('&').append(urlEncode(k)).append('=').append(urlEncode(v.toString()))
        }
        val url = URL("$baseUrl$path?$qs")
        val conn = openHttpConnection(url, wifiNetwork)
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Connection", "close")
        val t0 = System.nanoTime()
        try {
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            if (status !in 200..299) {
                if (!quiet) recordLog("GET", path, status, dtMs, tx, null, -1, body.take(180), "")
                throw AlpacaException("HTTP $status on GET $path", statusCode = status)
            }
            val data = JSONObject(body)
            val errNum = data.optInt("ErrorNumber", 0)
            val errMsg = data.optString("ErrorMessage", "")
            val srvTx = if (data.has("ServerTransactionID")) data.optInt("ServerTransactionID") else null
            if (!quiet) recordLog("GET", path, status, dtMs, tx, srvTx, errNum, errMsg, summarize(data.opt("Value")))
            if (errNum != 0) throw AlpacaException("Alpaca Error $errNum: $errMsg", errNum, status)
            return data
        } catch (e: AlpacaException) {
            throw e
        } catch (e: Throwable) {
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            if (!quiet) recordLog("GET", path, 0, dtMs, tx, null, -1, e.message ?: "Error", "")
            throw AlpacaException("Connection error on GET $path: ${e.message}")
        } finally {
            conn.disconnect()
        }
    }

    fun rawGet(path: String, params: Map<String, Any>? = null, quiet: Boolean = false): JSONObject {
        return try {
            rawGetOnce(path, params, quiet)
        } catch (e: AlpacaException) {
            if (e.statusCode == 0) rawGetOnce(path, params, quiet) else throw e
        }
    }

    fun rawPut(path: String, formParams: Map<String, Any>? = null): JSONObject {
        val tx = txSeq.incrementAndGet()
        val form = StringBuilder("ClientID=$clientId&ClientTransactionID=$tx")
        formParams?.forEach { (k, v) ->
            form.append('&').append(urlEncode(k)).append('=').append(urlEncode(v.toString()))
        }
        val payload = form.toString().toByteArray(Charsets.UTF_8)
        val url = URL("$baseUrl$path")
        val conn = openHttpConnection(url, wifiNetwork)
        conn.requestMethod = "PUT"
        conn.doOutput = true
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Connection", "close")
        conn.setFixedLengthStreamingMode(payload.size)
        val t0 = System.nanoTime()
        try {
            BufferedOutputStream(conn.outputStream).use { it.write(payload) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            if (status !in 200..299) {
                recordLog("PUT", path, status, dtMs, tx, null, -1, body.take(180), "")
                throw AlpacaException("HTTP $status on PUT $path", statusCode = status)
            }
            val data = JSONObject(body)
            val errNum = data.optInt("ErrorNumber", 0)
            val errMsg = data.optString("ErrorMessage", "")
            val srvTx = if (data.has("ServerTransactionID")) data.optInt("ServerTransactionID") else null
            val argSummary = formParams?.entries?.joinToString(", ") { "${it.key}=${it.value}" } ?: ""
            recordLog("PUT", path, status, dtMs, tx, srvTx, errNum, errMsg, argSummary)
            if (errNum != 0) throw AlpacaException("Alpaca Error $errNum: $errMsg", errNum, status)
            return data
        } catch (e: AlpacaException) {
            throw e
        } catch (e: Throwable) {
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            recordLog("PUT", path, 0, dtMs, tx, null, -1, e.message ?: "Error", "")
            throw AlpacaException("Connection error on PUT $path: ${e.message}")
        } finally {
            conn.disconnect()
        }
    }

    fun deviceGet(type: String, num: Int, member: String, params: Map<String, Any>? = null, quiet: Boolean = false): Any? {
        return rawGet("/api/v1/${type.lowercase(Locale.ROOT)}/$num/${member.lowercase(Locale.ROOT)}", params, quiet).opt("Value")
    }

    fun devicePut(type: String, num: Int, member: String, formParams: Map<String, Any>? = null): Any? {
        return rawPut("/api/v1/${type.lowercase(Locale.ROOT)}/$num/${member.lowercase(Locale.ROOT)}", formParams).opt("Value")
    }

    fun safeGet(type: String, num: Int, member: String, default: Any? = null): Any? = try {
        deviceGet(type, num, member, quiet = true) ?: default
    } catch (_: Throwable) {
        default
    }

    private val bayerCache = ConcurrentHashMap<Int, String>()
    private val bayerChecked = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    private val fastReadoutCache = ConcurrentHashMap<Int, Boolean>()
    private val maxBinCache = ConcurrentHashMap<Int, Int>()
    private val maxBinChecked = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    private val supportedActionsCache = ConcurrentHashMap<String, List<String>>()

    fun queryCanFastReadout(deviceNum: Int): Boolean {
        fastReadoutCache[deviceNum]?.let { return it }
        val ok = safeGet("camera", deviceNum, "canfastreadout", false) == true
        fastReadoutCache[deviceNum] = ok
        return ok
    }

    fun queryMaxBin(deviceNum: Int): Int? {
        if (maxBinChecked.contains(deviceNum)) return maxBinCache[deviceNum]
        val bx = (safeGet("camera", deviceNum, "maxbinx", null) as? Number)?.toInt()?.takeIf { it >= 1 }
        val by = (safeGet("camera", deviceNum, "maxbiny", null) as? Number)?.toInt()?.takeIf { it >= 1 }
        val maxBin = when {
            bx != null && by != null -> minOf(bx, by)
            bx != null -> bx
            by != null -> by
            else -> null
        }
        maxBinChecked.add(deviceNum)
        if (maxBin != null) maxBinCache[deviceNum] = maxBin
        return maxBin
    }

    fun querySupportedActions(type: String, deviceNum: Int): List<String> {
        val key = "${type.lowercase(Locale.ROOT)}:$deviceNum"
        supportedActionsCache[key]?.let { return it }
        val raw = safeGet(type, deviceNum, "supportedactions", null)
        val list = ArrayList<String>()
        if (raw is JSONArray) {
            for (i in 0 until raw.length()) {
                val item = raw.optString(i).trim()
                if (item.isNotEmpty()) list.add(item)
            }
        }
        supportedActionsCache[key] = list
        return list
    }

    fun queryBayerPattern(deviceNum: Int, defaultSeestarGrbg: Boolean = false): String? {
        if (bayerChecked.contains(deviceNum)) return bayerCache[deviceNum]
        val sensorType = (safeGet("camera", deviceNum, "sensortype", null) as? Number)?.toInt()
        val offX = (safeGet("camera", deviceNum, "bayeroffsetx", null) as? Number)?.toInt()
        val offY = (safeGet("camera", deviceNum, "bayeroffsety", null) as? Number)?.toInt()
        val detected = ImageMath.bayerPatternFromOffsets(offX, offY, sensorType)
            ?: when {
                sensorType == 0 -> null // Explicitly mono
                sensorType == 2 -> "RGGB"
                defaultSeestarGrbg -> "GRBG" // Real Seestar S30 Pro cameras output GRBG raw Bayer
                else -> null
            }
        bayerChecked.add(deviceNum)
        if (detected != null) bayerCache[deviceNum] = detected
        return detected
    }

    private fun readStreamPreSized(stream: java.io.InputStream, contentLength: Int): ByteArray {
        if (contentLength > 0 && contentLength <= 64 * 1024 * 1024) {
            val out = ByteArray(contentLength)
            var off = 0
            while (off < contentLength) {
                val n = stream.read(out, off, contentLength - off)
                if (n < 0) break
                off += n
            }
            return if (off == contentLength) out else out.copyOf(off)
        }
        val baos = java.io.ByteArrayOutputStream(maxOf(65536, contentLength))
        val buf = ByteArray(65536)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    private fun fetchCameraImageOnce(
        deviceNum: Int,
        acceptHeader: String,
        bayerHint: String?,
        fastMaxDim: Int = 0
    ): Triple<DecodedImage, Int, Pair<Int, Int>> {
        val tx = txSeq.incrementAndGet()
        val path = "/api/v1/camera/$deviceNum/imagearray"
        val url = URL("$baseUrl$path?ClientID=$clientId&ClientTransactionID=$tx")
        val conn = openHttpConnection(url, wifiNetwork)
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000
        conn.readTimeout = 45000
        conn.setRequestProperty("Accept", acceptHeader)
        conn.setRequestProperty("Connection", "close")
        val t0 = System.nanoTime()
        try {
            val status = conn.responseCode
            val ctype = (conn.contentType ?: "").lowercase(Locale.ROOT)
            val contentLen = conn.contentLength
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.use { readStreamPreSized(it, contentLen) } ?: ByteArray(0)
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            if (status !in 200..299) {
                val errBody = String(raw, Charsets.UTF_8).take(180)
                recordLog("GET", path, status, dtMs, tx, null, -1, errBody, "")
                throw AlpacaException("HTTP $status on GET $path: $errBody", statusCode = status)
            }
            val wantsBinary = acceptHeader.contains("imagebytes") &&
                (ctype.contains("imagebytes") || (raw.size >= 44 && raw[0] != '{'.code.toByte()))
            if (wantsBinary) {
                val rawW = if (raw.size >= 44) java.nio.ByteBuffer.wrap(raw, 32, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).int else 0
                val rawH = if (raw.size >= 44) java.nio.ByteBuffer.wrap(raw, 36, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int else 0
                val img = if (fastMaxDim > 0) {
                    try {
                        FitsUtils.decodeImageBytesFast(raw, fastMaxDim, bayerHint)
                    } catch (_: Throwable) {
                        FitsUtils.decodeImageBytes(raw, bayerHint)
                    }
                } else {
                    FitsUtils.decodeImageBytes(raw, bayerHint)
                }
                if (fastMaxDim <= 0) {
                    recordLog("GET", path, status, dtMs, tx, null, 0, "", "imagebytes ${img.width}x${img.height}x${img.channels}${if (img.bayerPattern != null) " ${img.bayerPattern}" else ""}")
                }
                return Triple(img, raw.size, (rawW.coerceAtLeast(img.width) to rawH.coerceAtLeast(img.height)))
            }
            val data = JSONObject(String(raw, Charsets.UTF_8))
            val errNum = data.optInt("ErrorNumber", 0)
            val errMsg = data.optString("ErrorMessage", "")
            if (errNum != 0) {
                recordLog("GET", path, status, dtMs, tx, null, errNum, errMsg, "")
                throw AlpacaException("Alpaca Error $errNum: $errMsg", errNum, status)
            }
            val img = FitsUtils.decodeImageArrayJson(data, bayerHint)
            if (fastMaxDim <= 0) {
                recordLog("GET", path, status, dtMs, tx, null, 0, "", "imagearray ${img.width}x${img.height}x${img.channels}${if (img.bayerPattern != null) " ${img.bayerPattern}" else ""}")
            }
            return Triple(img, raw.size, (img.width to img.height))
        } finally {
            conn.disconnect()
        }
    }

    fun fetchCameraImage(deviceNum: Int, defaultSeestarGrbg: Boolean = false): DecodedImage {
        val bayerHint = queryBayerPattern(deviceNum, defaultSeestarGrbg)
        return try {
            fetchCameraImageOnce(deviceNum, "application/imagebytes, application/json", bayerHint, 0).first
        } catch (e: AlpacaException) {
            if (e.statusCode == 406 || e.statusCode == 415) {
                fetchCameraImageOnce(deviceNum, "application/json", bayerHint, 0).first
            } else {
                throw e
            }
        } catch (_: Throwable) {
            // ImageBytes decode/header quirk — retry once using standard JSON imagearray
            fetchCameraImageOnce(deviceNum, "application/json", bayerHint, 0).first
        }
    }

    private val sensorSizeCache = ConcurrentHashMap<Int, Pair<Int, Int>>()
    private val fastChannels = ConcurrentHashMap<Int, FastAlpacaChannel>()

    fun querySensorSize(deviceNum: Int): Pair<Int, Int>? {
        sensorSizeCache[deviceNum]?.let { return it }
        val w = (safeGet("camera", deviceNum, "cameraxsize", null) as? Number)?.toInt() ?: return null
        val h = (safeGet("camera", deviceNum, "cameraysize", null) as? Number)?.toInt() ?: return null
        if (w <= 0 || h <= 0) return null
        val pair = w to h
        sensorSizeCache[deviceNum] = pair
        return pair
    }

    fun applySubframeRoi(deviceNum: Int, roiFraction: Double, bin: Int): Boolean {
        val sz = querySensorSize(deviceNum) ?: return false
        val effBin = maxOf(1, bin)
        val fullBinW = maxOf(2, sz.first / effBin)
        val fullBinH = maxOf(2, sz.second / effBin)
        if (roiFraction >= 0.99) {
            return resetSubframe(deviceNum, bin = effBin)
        }
        val frac = roiFraction.coerceIn(0.2, 0.95)
        // Align ROI to even pixels (Bayer-safe)
        val numX = maxOf(64, (fullBinW * frac).toInt() and -2).coerceAtMost(fullBinW)
        val numY = maxOf(64, (fullBinH * frac).toInt() and -2).coerceAtMost(fullBinH)
        val startX = ((fullBinW - numX) / 2) and -2
        val startY = ((fullBinH - numY) / 2) and -2
        return try {
            devicePut("camera", deviceNum, "startx", mapOf("StartX" to startX))
            devicePut("camera", deviceNum, "starty", mapOf("StartY" to startY))
            devicePut("camera", deviceNum, "numx", mapOf("NumX" to numX))
            devicePut("camera", deviceNum, "numy", mapOf("NumY" to numY))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun resetSubframe(deviceNum: Int, bin: Int = 1): Boolean {
        val sz = querySensorSize(deviceNum) ?: return false
        val effBin = maxOf(1, bin)
        val fullBinW = maxOf(2, sz.first / effBin)
        val fullBinH = maxOf(2, sz.second / effBin)
        return try {
            devicePut("camera", deviceNum, "startx", mapOf("StartX" to 0))
            devicePut("camera", deviceNum, "starty", mapOf("StartY" to 0))
            devicePut("camera", deviceNum, "numx", mapOf("NumX" to fullBinW))
            devicePut("camera", deviceNum, "numy", mapOf("NumY" to fullBinH))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun fastChannelFor(deviceNum: Int): FastAlpacaChannel =
        fastChannels.computeIfAbsent(deviceNum) { FastAlpacaChannel(host, port, clientId, txSeq, wifiNetwork) }

    fun closeFastChannels() {
        for (ch in fastChannels.values) {
            ch.close()
        }
        fastChannels.clear()
    }

    /**
     * Scoped persistent HTTP/1.1 keep-alive socket used ONLY inside one camera's fast live-preview
     * loop. Eliminates per-poll TCP handshakes and reuses the raw ImageBytes ByteArray scratch buffer
     * to avoid 4–16 MB GC churn on every frame. Control requests stay on Connection: close.
     */
    class FastAlpacaChannel(
        private val host: String,
        private val port: Int,
        private val clientId: Int,
        private val txSeq: AtomicInteger,
        private val wifiNetwork: Network?
    ) {
        private var socket: Socket? = null
        private var inp: java.io.BufferedInputStream? = null
        private var out: BufferedOutputStream? = null
        private var scratchBuf = ByteArray(0)
        @Volatile private var keepAliveDead = false
        @Volatile private var pollCloseOnly = false
        @Volatile private var keepAliveDeadReason: String? = null
        private var consecutiveFailures = 0
        private var serverCloseCount = 0
        private var servedOnSocket = 0

        fun isKeepAliveActive(): Boolean = !keepAliveDead && !pollCloseOnly
        fun keepAliveFailureReason(): String? = keepAliveDeadReason

        @Synchronized
        fun resetKeepAlive() {
            keepAliveDead = false
            pollCloseOnly = false
            keepAliveDeadReason = null
            consecutiveFailures = 0
            serverCloseCount = 0
            servedOnSocket = 0
        }

        @Synchronized
        fun close() {
            runCatching { socket?.close() }
            socket = null
            inp = null
            out = null
            servedOnSocket = 0
        }

        private fun ensureConnected(timeoutMs: Int = 5000): Triple<java.io.BufferedInputStream, BufferedOutputStream, Boolean> {
            val s = socket
            val i = inp
            val o = out
            if (s != null && i != null && o != null && !s.isClosed && s.isConnected) {
                s.soTimeout = timeoutMs
                return Triple(i, o, true)
            }
            close()
            val net = wifiNetwork
            val ns = if (net != null && !isLoopbackHost(host)) {
                runCatching { net.socketFactory.createSocket() }.getOrElse { Socket() }
            } else {
                Socket()
            }
            ns.tcpNoDelay = true
            ns.soTimeout = timeoutMs
            ns.receiveBufferSize = 512 * 1024
            ns.connect(InetSocketAddress(host, port), 3000)
            val ni = java.io.BufferedInputStream(ns.getInputStream(), 65536)
            val no = BufferedOutputStream(ns.getOutputStream(), 4096)
            socket = ns; inp = ni; out = no
            servedOnSocket = 0
            return Triple(ni, no, false)
        }

        private fun readAsciiLine(stream: java.io.BufferedInputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val c = stream.read()
                if (c == -1) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) break
                if (c != '\r'.code) sb.append(c.toChar())
            }
            return sb.toString()
        }

        private data class RawHttpResp(
            val status: Int,
            val contentType: String,
            val body: ByteArray,
            val bodyLen: Int,
            val closeRequested: Boolean,
            val reusedSocket: Boolean
        )

        private fun doKeepAliveGet(path: String, accept: String, timeoutMs: Int, useScratch: Boolean): RawHttpResp {
            val tx = txSeq.incrementAndGet()
            val req = "GET $path?ClientID=$clientId&ClientTransactionID=$tx HTTP/1.1\r\n" +
                "Host: $host:$port\r\n" +
                "Accept: $accept\r\n" +
                "Connection: keep-alive\r\n\r\n"
            val (ni, no, reused) = ensureConnected(timeoutMs)
            no.write(req.toByteArray(Charsets.US_ASCII))
            no.flush()

            val statusLine = readAsciiLine(ni) ?: throw java.io.EOFException(
                if (reused) "Keep-alive EOF on reused socket" else "Keep-alive EOF"
            )
            val parts = statusLine.split(' ')
            val status = parts.getOrNull(1)?.toIntOrNull() ?: 0
            var contentLen = -1
            var contentType = ""
            var isChunked = false
            var shouldClose = statusLine.startsWith("HTTP/1.0")
            while (true) {
                val line = readAsciiLine(ni) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                val valStr = line.substring(colon + 1).trim()
                when (key) {
                    "content-length" -> contentLen = valStr.toIntOrNull() ?: -1
                    "content-type" -> contentType = valStr.lowercase(Locale.ROOT)
                    "transfer-encoding" -> if (valStr.contains("chunked", ignoreCase = true)) isChunked = true
                    "connection" -> if (valStr.equals("close", ignoreCase = true)) shouldClose = true
                }
            }

            if (isChunked) {
                // Chunked bodies: read into BAOS and close socket if malformed
                val baos = java.io.ByteArrayOutputStream(65536)
                val tmp = ByteArray(16384)
                while (true) {
                    val szLine = readAsciiLine(ni)?.trim() ?: break
                    val chunkSz = szLine.substringBefore(';').trim().toIntOrNull(16) ?: break
                    if (chunkSz == 0) {
                        readAsciiLine(ni) // trailing CRLF
                        break
                    }
                    var rem = chunkSz
                    while (rem > 0) {
                        val n = ni.read(tmp, 0, minOf(tmp.size, rem))
                        if (n <= 0) throw java.io.EOFException("Chunked EOF")
                        baos.write(tmp, 0, n)
                        rem -= n
                    }
                    readAsciiLine(ni) // chunk CRLF
                }
                val bytes = baos.toByteArray()
                if (shouldClose) close() else servedOnSocket++
                return RawHttpResp(status, contentType, bytes, bytes.size, shouldClose, reused)
            }

            if (contentLen in 0..(64 * 1024 * 1024)) {
                val dst = if (useScratch && contentLen >= 4096) {
                    if (scratchBuf.size < contentLen) scratchBuf = ByteArray(contentLen)
                    scratchBuf
                } else {
                    ByteArray(contentLen)
                }
                var off = 0
                while (off < contentLen) {
                    val n = ni.read(dst, off, contentLen - off)
                    if (n < 0) throw java.io.EOFException("Short body $off/$contentLen")
                    off += n
                }
                if (shouldClose) close() else servedOnSocket++
                return RawHttpResp(status, contentType, dst, contentLen, shouldClose, reused)
            }

            // Unknown content length: read to EOF and close socket
            val baos = java.io.ByteArrayOutputStream(65536)
            val tmp = ByteArray(16384)
            while (true) {
                val n = ni.read(tmp)
                if (n < 0) break
                baos.write(tmp, 0, n)
            }
            close()
            val bytes = baos.toByteArray()
            return RawHttpResp(status, contentType, bytes, bytes.size, true, reused)
        }

        private fun recordPollFailure(reason: String, immediateDisable: Boolean = false) {
            consecutiveFailures++
            if (immediateDisable || consecutiveFailures >= 2) {
                keepAliveDead = true
                keepAliveDeadReason = reason
            }
        }

        /** Fast `imageready` poll; returns null if caller should fall back to Connection: close. */
        @Synchronized
        fun pollImageReady(deviceNum: Int): Boolean? {
            if (keepAliveDead || pollCloseOnly) return null
            val path = "/api/v1/camera/$deviceNum/imageready"
            val hadServed = servedOnSocket > 0
            return try {
                val resp = doKeepAliveGet(path, "application/json", 2500, useScratch = false)
                if (resp.status !in 200..299) {
                    close()
                    recordPollFailure("HTTP ${resp.status} on keep-alive poll")
                    return null
                }
                if (resp.closeRequested) {
                    serverCloseCount++
                    if (serverCloseCount >= 2) {
                        pollCloseOnly = true
                        keepAliveDeadReason = "Server responds with Connection: close"
                    }
                } else {
                    serverCloseCount = 0
                    consecutiveFailures = 0
                }
                val data = JSONObject(String(resp.body, 0, resp.bodyLen, Charsets.UTF_8))
                if (data.optInt("ErrorNumber", 0) != 0) return false
                data.optBoolean("Value", false)
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                val eofAfterOne = hadServed && e is java.io.EOFException
                close()
                recordPollFailure(
                    if (eofAfterOne) "Server closed keep-alive socket after 1 request" else msg,
                    immediateDisable = eofAfterOne
                )
                null
            }
        }

        /** Fast ImageBytes pull into reusable scratchBuf; returns null to fall back cleanly. */
        @Synchronized
        fun fetchImageFast(deviceNum: Int, maxDim: Int, bayerHint: String?): FastFrameResult? {
            if (keepAliveDead) return null
            val path = "/api/v1/camera/$deviceNum/imagearray"
            val t0 = System.currentTimeMillis()
            val hadServed = servedOnSocket > 0
            return try {
                val resp = doKeepAliveGet(path, "application/imagebytes, application/json", 20000, useScratch = true)
                if (resp.status !in 200..299) {
                    close()
                    recordPollFailure("HTTP ${resp.status} on imagearray")
                    return null
                }
                consecutiveFailures = 0
                val raw = resp.body
                val len = resp.bodyLen
                val wantsBinary = resp.contentType.contains("imagebytes") || (len >= 44 && raw[0] != '{'.code.toByte())
                if (!wantsBinary) {
                    val data = JSONObject(String(raw, 0, len, Charsets.UTF_8))
                    if (data.optInt("ErrorNumber", 0) != 0) return null
                    val img = FitsUtils.decodeImageArrayJson(data, bayerHint)
                    val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    return FastFrameResult(img, len, img.width, img.height, dt)
                }
                val rawW = if (len >= 44) java.nio.ByteBuffer.wrap(raw, 32, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).int else 0
                val rawH = if (len >= 44) java.nio.ByteBuffer.wrap(raw, 36, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int else 0
                val img = FitsUtils.decodeImageBytesFast(raw, len, maxDim, bayerHint)
                val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                FastFrameResult(img, len, rawW.coerceAtLeast(img.width), rawH.coerceAtLeast(img.height), dt)
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                val eofAfterOne = hadServed && e is java.io.EOFException
                close()
                recordPollFailure(
                    if (eofAfterOne) "Server closed keep-alive socket after 1 request" else msg,
                    immediateDisable = eofAfterOne
                )
                null
            }
        }
    }

    data class FastFrameResult(
        val image: DecodedImage,
        val rawBytes: Int,
        val rawWidth: Int,
        val rawHeight: Int,
        val downloadAndDecodeMs: Long
    )

    fun fetchCameraImageFast(
        deviceNum: Int,
        maxDim: Int = 720,
        defaultSeestarGrbg: Boolean = false
    ): FastFrameResult {
        val bayerHint = queryBayerPattern(deviceNum, defaultSeestarGrbg)
        fastChannelFor(deviceNum).fetchImageFast(deviceNum, maxDim, bayerHint)?.let { return it }
        val t0 = System.currentTimeMillis()
        val (img, rawLen, rawDims) = try {
            fetchCameraImageOnce(deviceNum, "application/imagebytes, application/json", bayerHint, maxDim)
        } catch (e: AlpacaException) {
            if (e.statusCode == 406 || e.statusCode == 415) {
                fetchCameraImageOnce(deviceNum, "application/json", bayerHint, maxDim)
            } else {
                throw e
            }
        } catch (_: Throwable) {
            fetchCameraImageOnce(deviceNum, "application/json", bayerHint, maxDim)
        }
        val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        return FastFrameResult(img, rawLen, rawDims.first, rawDims.second, dt)
    }
}

class SeestarSession {
    @Volatile var client: AlpacaClient? = null
    @Volatile var serverInfo: JSONObject = JSONObject()
    @Volatile var connectedAt: String? = null
    @Volatile var activeTelescope = 0
    @Volatile var activeCamera = 0
    @Volatile var activeFocuser = 0
    @Volatile var activeFilterWheel = 0
    @Volatile var activeSwitch = 0
    val devicesByType = HashMap<String, MutableList<JSONObject>>()

    init { resetDevices() }

    private fun resetDevices() {
        devicesByType.clear()
        for (k in listOf("telescope", "camera", "focuser", "filterwheel", "switch")) {
            devicesByType[k] = mutableListOf()
        }
    }

    @Synchronized
    fun attach(host: String, port: Int, context: Context? = null): JSONObject {
        val wifiNet = if (isLoopbackHost(host)) null else findWifiNetwork(context)
        val info = probeAlpacaServer(host, port, 3000, wifiNet)
        if (!info.optBoolean("reachable")) {
            throw AlpacaException("Could not reach ASCOM Alpaca server at $host:$port — ${info.optString("error")}")
        }
        resetDevices()
        val rawDevs = info.optJSONArray("devices") ?: JSONArray()
        for (i in 0 until rawDevs.length()) {
            val d = rawDevs.getJSONObject(i)
            val dtype = d.optString("DeviceType").lowercase(Locale.ROOT)
            val dnum = d.optInt("DeviceNumber", 0)
            val dname = d.optString("DeviceName", "$dtype $dnum")
            val enriched = JSONObject().apply {
                put("deviceType", dtype)
                put("deviceNumber", dnum)
                put("deviceName", dname)
                put("uniqueId", d.optString("UniqueID", ""))
                if (dtype == "camera" || dtype == "focuser") {
                    put("channel", classifyOpticalChannel(dname, dnum))
                } else {
                    put("channel", JSONObject.NULL)
                }
            }
            devicesByType.getOrPut(dtype) { mutableListOf() }.add(enriched)
        }
        devicesByType.values.forEach { list -> list.sortBy { it.optInt("deviceNumber") } }

        client = AlpacaClient(host, port, wifiNetwork = wifiNet)
        serverInfo = info
        connectedAt = Instant.now().toString()
        activeTelescope = devicesByType["telescope"]?.firstOrNull()?.optInt("deviceNumber") ?: 0
        activeCamera = devicesByType["camera"]?.firstOrNull()?.optInt("deviceNumber") ?: 0
        activeFocuser = devicesByType["focuser"]?.firstOrNull()?.optInt("deviceNumber") ?: 0
        activeFilterWheel = devicesByType["filterwheel"]?.firstOrNull()?.optInt("deviceNumber") ?: 0
        activeSwitch = devicesByType["switch"]?.firstOrNull()?.optInt("deviceNumber") ?: 0
        return describe()
    }

    @Synchronized
    fun detach() {
        client?.closeFastChannels()
        client = null
        serverInfo = JSONObject()
        connectedAt = null
        resetDevices()
        clearStaticCaches()
    }

    private val staticTelName = ConcurrentHashMap<Int, String>()
    private val staticSiteElevSupported = ConcurrentHashMap<Int, Boolean>()
    private val staticCamInfo = ConcurrentHashMap<Int, JSONObject>()
    private val staticFocInfo = ConcurrentHashMap<Int, JSONObject>()
    private val staticFwInfo = ConcurrentHashMap<Int, JSONObject>()
    private val staticSwMeta = ConcurrentHashMap<Int, JSONArray>()

    private fun clearStaticCaches() {
        staticTelName.clear()
        staticSiteElevSupported.clear()
        staticCamInfo.clear()
        staticFocInfo.clear()
        staticFwInfo.clear()
        staticSwMeta.clear()
    }

    fun requireClient(): AlpacaClient = client ?: throw AlpacaException("Not connected to an ASCOM Alpaca server.")

    fun connectAll(connected: Boolean): JSONObject {
        val c = requireClient()
        val res = JSONObject()
        for ((dtype, list) in devicesByType) {
            for (d in list) {
                val num = d.optInt("deviceNumber")
                try {
                    c.devicePut(dtype, num, "connected", mapOf("Connected" to connected))
                    res.put("$dtype:$num", JSONObject().put("ok", true))
                } catch (e: Throwable) {
                    res.put("$dtype:$num", JSONObject().put("ok", false).put("error", e.message))
                }
            }
        }
        return res
    }

    fun describe(): JSONObject {
        val devsJson = JSONObject()
        for ((k, v) in devicesByType) devsJson.put(k, JSONArray(v))
        return JSONObject().apply {
            put("attached", client != null)
            put("connectedAt", connectedAt ?: JSONObject.NULL)
            put("server", serverInfo)
            put("devices", devsJson)
            put("active", JSONObject().apply {
                put("telescope", activeTelescope)
                put("camera", activeCamera)
                put("focuser", activeFocuser)
                put("filterwheel", activeFilterWheel)
                put("switch", activeSwitch)
            })
        }
    }

    fun isSeestar(): Boolean = serverInfo.optBoolean("isSeestar", false)

    fun devicesSnapshot(type: String): List<JSONObject> = synchronized(this) {
        devicesByType[type]?.toList() ?: emptyList()
    }

    fun snapshot(): JSONObject {
        val c: AlpacaClient
        val telList: List<JSONObject>
        val camList: List<JSONObject>
        val focList: List<JSONObject>
        val fwList: List<JSONObject>
        val swList: List<JSONObject>
        val tNum: Int
        val aCam: Int
        val fNum: Int
        val fwNum: Int
        val swNum: Int
        synchronized(this) {
            c = client ?: return JSONObject().put("attached", false)
            telList = devicesByType["telescope"]?.toList() ?: emptyList()
            camList = devicesByType["camera"]?.toList() ?: emptyList()
            focList = devicesByType["focuser"]?.toList() ?: emptyList()
            fwList = devicesByType["filterwheel"]?.toList() ?: emptyList()
            swList = devicesByType["switch"]?.toList() ?: emptyList()
            tNum = activeTelescope
            aCam = activeCamera
            fNum = activeFocuser
            fwNum = activeFilterWheel
            swNum = activeSwitch
        }

        val snap = JSONObject().apply {
            put("attached", true)
            put("timestamp", Instant.now().toString())
            put("siteElevationSupported", staticSiteElevSupported[tNum] ?: true)
            put("active", JSONObject().apply {
                put("telescope", tNum)
                put("camera", aCam)
                put("focuser", fNum)
                put("filterwheel", fwNum)
                put("switch", swNum)
            })
        }

        if (telList.isNotEmpty()) {
            val tConn = c.safeGet("telescope", tNum, "connected", false) == true
            val tName = staticTelName.computeIfAbsent(tNum) {
                c.safeGet("telescope", tNum, "name", "Telescope $tNum").toString()
            }
            val td = JSONObject().apply {
                put("deviceNumber", tNum)
                put("name", tName)
                put("connected", tConn)
            }
            if (tConn) {
                td.put("ra", c.safeGet("telescope", tNum, "rightascension", 0.0))
                td.put("dec", c.safeGet("telescope", tNum, "declination", 0.0))
                td.put("alt", c.safeGet("telescope", tNum, "altitude", 0.0))
                td.put("az", c.safeGet("telescope", tNum, "azimuth", 0.0))
                td.put("tracking", c.safeGet("telescope", tNum, "tracking", false) == true)
                td.put("slewing", c.safeGet("telescope", tNum, "slewing", false) == true)
                td.put("atPark", c.safeGet("telescope", tNum, "atpark", false) == true)
                td.put("siteLatitude", c.safeGet("telescope", tNum, "sitelatitude", JSONObject.NULL))
                td.put("siteLongitude", c.safeGet("telescope", tNum, "sitelongitude", JSONObject.NULL))
                if (staticSiteElevSupported[tNum] != false) {
                    try {
                        td.put("siteElevation", c.deviceGet("telescope", tNum, "siteelevation", quiet = true))
                        staticSiteElevSupported[tNum] = true
                    } catch (_: AlpacaException) {
                        td.put("siteElevation", JSONObject.NULL)
                        staticSiteElevSupported[tNum] = false
                        snap.put("siteElevationSupported", false)
                    }
                } else {
                    td.put("siteElevation", JSONObject.NULL)
                }
            }
            snap.put("telescope", td)
        }

        if (camList.isNotEmpty()) {
            val camsMap = JSONObject()
            for (camDev in camList) {
                val cNum = camDev.optInt("deviceNumber", 0)
                val cConnFirst = c.safeGet("camera", cNum, "connected", false) == true
                val cConn = if (cConnFirst) true else (c.safeGet("camera", cNum, "connected", false) == true)
                val cached = staticCamInfo[cNum]
                val cName = cached?.optString("name")?.takeIf { it.isNotEmpty() }
                    ?: c.safeGet("camera", cNum, "name", camDev.optString("deviceName", "Camera $cNum")).toString()
                val cd = JSONObject().apply {
                    put("deviceNumber", cNum)
                    put("name", cName)
                    put("channel", classifyOpticalChannel(cName, cNum))
                    put("connected", cConn)
                }
                if (cConn) {
                    val info = cached ?: JSONObject().apply {
                        put("name", cName)
                        put("cameraXSize", c.safeGet("camera", cNum, "cameraxsize", 3840))
                        put("cameraYSize", c.safeGet("camera", cNum, "cameraysize", 2160))
                        put("pixelSizeX", c.safeGet("camera", cNum, "pixelsizex", 2.9))
                        put("pixelSizeY", c.safeGet("camera", cNum, "pixelsizey", 2.9))
                        put("sensorName", c.safeGet("camera", cNum, "sensorname", ""))
                        put("canFastReadout", c.queryCanFastReadout(cNum))
                    }.also { staticCamInfo[cNum] = it }
                    cd.put("cameraState", c.safeGet("camera", cNum, "camerastate", 0))
                    cd.put("imageReady", c.safeGet("camera", cNum, "imageready", false) == true)
                    cd.put("percentCompleted", c.safeGet("camera", cNum, "percentcompleted", 0))
                    cd.put("cameraXSize", info.opt("cameraXSize"))
                    cd.put("cameraYSize", info.opt("cameraYSize"))
                    cd.put("pixelSizeX", info.opt("pixelSizeX"))
                    cd.put("pixelSizeY", info.opt("pixelSizeY"))
                    cd.put("sensorName", info.opt("sensorName"))
                    cd.put("canFastReadout", info.optBoolean("canFastReadout", false))
                    cd.put("gain", c.safeGet("camera", cNum, "gain", JSONObject.NULL))
                    cd.put("ccdTemperature", c.safeGet("camera", cNum, "ccdtemperature", JSONObject.NULL))
                    cd.put("lastExposureDuration", c.safeGet("camera", cNum, "lastexposureduration", JSONObject.NULL))
                }
                camsMap.put(cNum.toString(), cd)
                if (cNum == aCam) {
                    snap.put("camera", cd)
                }
            }
            if (!snap.has("camera")) {
                val firstKey = camsMap.keys().asSequence().firstOrNull()
                if (firstKey != null) snap.put("camera", camsMap.getJSONObject(firstKey))
            }
            snap.put("cameras", camsMap)
        }

        if (focList.isNotEmpty()) {
            val fConn = c.safeGet("focuser", fNum, "connected", false) == true
            val cachedFoc = staticFocInfo[fNum]
            val fName = cachedFoc?.optString("name")?.takeIf { it.isNotEmpty() }
                ?: c.safeGet("focuser", fNum, "name", "Focuser $fNum").toString()
            val fd = JSONObject().apply {
                put("deviceNumber", fNum)
                put("name", fName)
                put("channel", classifyOpticalChannel(fName, fNum))
                put("connected", fConn)
            }
            if (fConn) {
                val fInfo = cachedFoc ?: JSONObject().apply {
                    put("name", fName)
                    put("maxStep", c.safeGet("focuser", fNum, "maxstep", 4000))
                }.also { staticFocInfo[fNum] = it }
                fd.put("position", c.safeGet("focuser", fNum, "position", 0))
                fd.put("isMoving", c.safeGet("focuser", fNum, "ismoving", false) == true)
                fd.put("maxStep", fInfo.opt("maxStep"))
                fd.put("temperature", c.safeGet("focuser", fNum, "temperature", JSONObject.NULL))
            }
            snap.put("focuser", fd)
        }

        if (fwList.isNotEmpty()) {
            val fwConn = c.safeGet("filterwheel", fwNum, "connected", false) == true
            val cachedFw = staticFwInfo[fwNum]
            val fwName = cachedFw?.optString("name")?.takeIf { it.isNotEmpty() }
                ?: c.safeGet("filterwheel", fwNum, "name", "Filter Wheel").toString()
            val fwd = JSONObject().apply {
                put("deviceNumber", fwNum)
                put("name", fwName)
                put("connected", fwConn)
            }
            if (fwConn) {
                val fwInfo = cachedFw ?: JSONObject().apply {
                    put("name", fwName)
                    put("names", c.safeGet("filterwheel", fwNum, "names", JSONArray()))
                }.also { staticFwInfo[fwNum] = it }
                fwd.put("position", c.safeGet("filterwheel", fwNum, "position", -1))
                fwd.put("names", fwInfo.optJSONArray("names") ?: JSONArray())
            }
            snap.put("filterwheel", fwd)
        }

        val switchesArr = JSONArray()
        if (swList.isNotEmpty()) {
            val swConn = c.safeGet("switch", swNum, "connected", false) == true
            if (swConn) {
                val metaArr = staticSwMeta[swNum] ?: JSONArray().apply {
                    val maxSw = (c.safeGet("switch", swNum, "maxswitch", 0) as? Number)?.toInt() ?: 0
                    for (idx in 0 until minOf(maxSw, 8)) {
                        put(JSONObject().apply {
                            put("id", idx)
                            put("name", safeIdGet(c, swNum, "getswitchname", idx, "Switch $idx"))
                            put("description", safeIdGet(c, swNum, "getswitchdescription", idx, ""))
                            put("min", safeIdGet(c, swNum, "minswitchvalue", idx, 0.0))
                            put("max", safeIdGet(c, swNum, "maxswitchvalue", idx, 1.0))
                            put("step", safeIdGet(c, swNum, "switchstep", idx, 1.0))
                            put("canWrite", safeIdGet(c, swNum, "canwrite", idx, true) == true)
                        })
                    }
                }.also { staticSwMeta[swNum] = it }
                for (i in 0 until metaArr.length()) {
                    val m = metaArr.getJSONObject(i)
                    val idx = m.getInt("id")
                    val sw = JSONObject(m.toString())
                    sw.put("value", safeIdGet(c, swNum, "getswitchvalue", idx, 0.0))
                    sw.put("state", safeIdGet(c, swNum, "getswitch", idx, false) == true)
                    switchesArr.put(sw)
                }
            }
        }
        snap.put("switches", switchesArr)
        return snap
    }

    private fun safeIdGet(c: AlpacaClient, num: Int, member: String, id: Int, default: Any): Any = try {
        c.deviceGet("switch", num, member, mapOf("Id" to id), quiet = true) ?: default
    } catch (_: Throwable) {
        default
    }
}
