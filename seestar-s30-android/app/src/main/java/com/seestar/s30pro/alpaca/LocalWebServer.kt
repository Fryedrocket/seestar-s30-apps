package com.seestar.s30pro.alpaca

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

class LocalWebServer(
    private val context: Context,
    private val ota: OtaAssetManager? = null
) {
    private val session = SeestarSession()
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val frameLock = Any()
    private val cachedFrames = HashMap<Int, DecodedImage>()
    private val cachedStats = HashMap<Int, ImageStats>()
    private val cachedMeta = HashMap<Int, JSONObject>()

    // Immediate post-exposure watcher state per camera
    private val frameSeqs = ConcurrentHashMap<Int, AtomicLong>()
    private val exposureGens = ConcurrentHashMap<Int, AtomicLong>()
    private val pullingFlags = ConcurrentHashMap<Int, AtomicBoolean>()
    private val watchingFlags = ConcurrentHashMap<Int, AtomicBoolean>()
    private val lastPullErrors = ConcurrentHashMap<Int, String>()
    private val lastExposureSec = ConcurrentHashMap<Int, Double>()
    private val lastFastGain = ConcurrentHashMap<Int, Int>()
    private val lastFastBin = ConcurrentHashMap<Int, Int>()
    private val lastFastRoi = ConcurrentHashMap<Int, Double>()
    private val fastReadoutApplied = ConcurrentHashMap<Int, Boolean>()
    private val fastReadoutFailed = ConcurrentHashMap<Int, Boolean>()
    private val lastFastFrameMs = ConcurrentHashMap<Int, Long>()
    private val lastFastSource = ConcurrentHashMap<Int, String>()
    private val lastRtspHint = ConcurrentHashMap<Int, String>()
    private val lastFastError = ConcurrentHashMap<Int, String>()
    private val fastFrameSeqs = ConcurrentHashMap<Int, AtomicLong>()
    private val activeFastStreams = ConcurrentHashMap<Int, AtomicBoolean>()
    private val activeRtspRunners = ConcurrentHashMap<Int, RtspStreamRunner>()
    @Volatile private var lastStatusSnapshot: JSONObject? = null
    private val clearSkyBaseline = ConcurrentHashMap<Int, Double>()
    private val cloudHistory = ConcurrentHashMap<Int, java.util.ArrayDeque<Double>>()
    private val cloudAlertFlags = ConcurrentHashMap<Int, Boolean>()
    private val liveStack = LiveStackManager()

    private val autoFocus = AutoFocusEngine(session) { cam ->
        fetchAndCache(cam, force = true, fast = false)
    }

    // Cached mount telemetry so SkySafari/Stellarium LX200 polling never floods the Seestar server
    @Volatile private var lxCachedAtMs: Long = 0L
    @Volatile private var lxRa: Double = 0.0
    @Volatile private var lxDec: Double = 0.0
    @Volatile private var lxAlt: Double = 0.0
    @Volatile private var lxAz: Double = 0.0
    @Volatile private var lxLat: Double = 37.7749
    @Volatile private var lxLon: Double = -122.4194
    @Volatile private var lxSlewing: Boolean = false
    @Volatile private var lxTracking: Boolean = true
    @Volatile private var lxParked: Boolean = false
    private val lxRefreshBusy = AtomicBoolean(false)

    private fun updateLxCacheFromSnapshot(snap: JSONObject) {
        val tel = snap.optJSONObject("telescope") ?: return
        if (!tel.optBoolean("connected", false)) return
        tel.optDouble("ra", Double.NaN).takeIf { it.isFinite() }?.let { lxRa = it }
        tel.optDouble("dec", Double.NaN).takeIf { it.isFinite() }?.let { lxDec = it }
        tel.optDouble("alt", Double.NaN).takeIf { it.isFinite() }?.let { lxAlt = it }
        tel.optDouble("az", Double.NaN).takeIf { it.isFinite() }?.let { lxAz = it }
        tel.optDouble("siteLatitude", Double.NaN).takeIf { it.isFinite() }?.let { lxLat = it }
        tel.optDouble("siteLongitude", Double.NaN).takeIf { it.isFinite() }?.let { lxLon = it }
        lxSlewing = tel.optBoolean("slewing", false)
        lxTracking = tel.optBoolean("tracking", false)
        lxParked = tel.optBoolean("atPark", false)
        lxCachedAtMs = System.currentTimeMillis()
    }

    private fun maybeRefreshLxCacheAsync() {
        val c = session.client ?: return
        if (System.currentTimeMillis() - lxCachedAtMs < 750L) return
        if (!lxRefreshBusy.compareAndSet(false, true)) return
        pool.execute {
            try {
                val t = session.activeTelescope
                (c.safeGet("telescope", t, "rightascension", null) as? Number)?.toDouble()?.let { lxRa = it }
                (c.safeGet("telescope", t, "declination", null) as? Number)?.toDouble()?.let { lxDec = it }
                (c.safeGet("telescope", t, "altitude", null) as? Number)?.toDouble()?.let { lxAlt = it }
                (c.safeGet("telescope", t, "azimuth", null) as? Number)?.toDouble()?.let { lxAz = it }
                lxSlewing = c.safeGet("telescope", t, "slewing", false) == true
                lxTracking = c.safeGet("telescope", t, "tracking", false) == true
                lxParked = c.safeGet("telescope", t, "atpark", false) == true
                lxCachedAtMs = System.currentTimeMillis()
            } catch (_: Throwable) {
            } finally {
                lxRefreshBusy.set(false)
            }
        }
    }

    private fun resolveWifiIpv4(): String? {
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val wifiNet = findWifiNetwork(context)
            if (cm != null && wifiNet != null) {
                val lp = cm.getLinkProperties(wifiNet)
                val v4 = lp?.linkAddresses?.mapNotNull { it.address }?.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
                if (v4?.hostAddress != null) return v4.hostAddress
            }
        } catch (_: Throwable) {}
        return Lx200Server.defaultLanIpv4()
    }

    private val lx200 = Lx200Server(
        mount = object : Lx200MountAdapter {
            override fun isConnected(): Boolean = session.client != null
            override fun getRaHours(): Double { maybeRefreshLxCacheAsync(); return lxRa }
            override fun getDecDeg(): Double { maybeRefreshLxCacheAsync(); return lxDec }
            override fun getAltDeg(): Double { maybeRefreshLxCacheAsync(); return lxAlt }
            override fun getAzDeg(): Double { maybeRefreshLxCacheAsync(); return lxAz }
            override fun getSiteLat(): Double = lxLat
            override fun getSiteLon(): Double = lxLon
            override fun isSlewing(): Boolean { maybeRefreshLxCacheAsync(); return lxSlewing }
            override fun isTracking(): Boolean = lxTracking
            override fun isParked(): Boolean = lxParked
            override fun slewTo(raHours: Double, decDeg: Double): Boolean {
                return try {
                    val c = session.client ?: return false
                    c.devicePut("telescope", session.activeTelescope, "slewtocoordinatesasync", mapOf("RightAscension" to raHours, "Declination" to decDeg))
                    lxSlewing = true
                    lxCachedAtMs = 0L
                    true
                } catch (_: Throwable) { false }
            }
            override fun syncTo(raHours: Double, decDeg: Double): Boolean {
                return try {
                    val c = session.client ?: return false
                    c.devicePut("telescope", session.activeTelescope, "synctocoordinates", mapOf("RightAscension" to raHours, "Declination" to decDeg))
                    lxRa = raHours
                    lxDec = decDeg
                    lxCachedAtMs = 0L
                    true
                } catch (_: Throwable) { false }
            }
            override fun abortSlew() {
                try {
                    session.client?.devicePut("telescope", session.activeTelescope, "abortslew")
                    lxSlewing = false
                } catch (_: Throwable) {}
            }
            override fun moveAxis(axis: Int, rateDegPerSec: Double) {
                try { session.client?.devicePut("telescope", session.activeTelescope, "moveaxis", mapOf("Axis" to axis, "Rate" to rateDegPerSec)) } catch (_: Throwable) {}
            }
            override fun park() {
                try { session.client?.devicePut("telescope", session.activeTelescope, "park"); lxParked = true } catch (_: Throwable) {}
            }
            override fun unpark() {
                try { session.client?.devicePut("telescope", session.activeTelescope, "unpark"); lxParked = false } catch (_: Throwable) {}
            }
            override fun setSite(lat: Double?, lon: Double?) {
                val c = session.client ?: return
                try {
                    if (lat != null) { lxLat = lat; c.devicePut("telescope", session.activeTelescope, "sitelatitude", mapOf("SiteLatitude" to lat)) }
                    if (lon != null) { lxLon = lon; c.devicePut("telescope", session.activeTelescope, "sitelongitude", mapOf("SiteLongitude" to lon)) }
                } catch (_: Throwable) {}
            }
        },
        ipProvider = { resolveWifiIpv4() }
    )

    @Volatile var running = false
        private set
    @Volatile var port = 0
        private set

    private fun seqFor(cam: Int): AtomicLong = frameSeqs.computeIfAbsent(cam) { AtomicLong(0L) }
    private fun genFor(cam: Int): AtomicLong = exposureGens.computeIfAbsent(cam) { AtomicLong(0L) }
    private fun pullingFor(cam: Int): AtomicBoolean = pullingFlags.computeIfAbsent(cam) { AtomicBoolean(false) }
    private fun watchingFor(cam: Int): AtomicBoolean = watchingFlags.computeIfAbsent(cam) { AtomicBoolean(false) }

    fun start(): Int {
        if (running) return port
        val ss = ServerSocket(0, 48, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        port = ss.localPort
        running = true
        pool.execute {
            while (running) {
                try {
                    val sock = ss.accept()
                    pool.execute { handle(sock) }
                } catch (_: Throwable) {
                    if (!running) break
                }
            }
        }
        return port
    }

    private fun stopFastStream(cam: Int) {
        activeFastStreams[cam]?.set(false)
        activeRtspRunners.remove(cam)?.stop()
    }

    private fun stopAllFastStreams() {
        for (cam in activeFastStreams.keys) {
            activeFastStreams[cam]?.set(false)
        }
        for (runner in activeRtspRunners.values) {
            runner.stop()
        }
        activeRtspRunners.clear()
    }

    private fun isAnyFastStreamActive(): Boolean =
        activeFastStreams.values.any { it.get() }

    private fun cancelAllWatchers() {
        stopAllFastStreams()
        for (k in listOf(0, 1)) {
            genFor(k).incrementAndGet()
            watchingFor(k).set(false)
            pullingFor(k).set(false)
        }
        for (k in exposureGens.keys) {
            genFor(k).incrementAndGet()
            watchingFor(k).set(false)
            pullingFor(k).set(false)
        }
    }

    fun stop() {
        running = false
        cancelAllWatchers()
        session.client?.closeFastChannels()
        autoFocus.shutdown()
        lx200.stop()
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null
        pool.shutdownNow()
    }

    private fun writeResp(
        out: BufferedOutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: String = ""
    ) {
        val hdr = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Cache-Control: no-store\r\n" +
            "Content-Length: ${body.size}\r\n" +
            extraHeaders +
            "Connection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun sendJson(out: BufferedOutputStream, obj: JSONObject, status: String = "200 OK") {
        writeResp(out, status, "application/json; charset=utf-8", obj.toString().toByteArray(Charsets.UTF_8))
    }

    private fun recordCloudSample(camNum: Int, median: Double) {
        if (!median.isFinite() || median <= 0.0) return
        val q = cloudHistory.computeIfAbsent(camNum) { java.util.ArrayDeque<Double>() }
        synchronized(q) {
            q.addLast(Math.round(median * 10.0) / 10.0)
            while (q.size > 28) q.removeFirst()
        }
        val base = clearSkyBaseline.putIfAbsent(camNum, median) ?: median
        val alert = base > 10.0 && (median - base) > max(200.0, base * 0.35)
        cloudAlertFlags[camNum] = alert
    }

    private fun cloudWatchStatusJson(): JSONObject {
        val out = JSONObject()
        for (cam in listOf(0, 1)) {
            val q = cloudHistory[cam]
            val histArr = JSONArray()
            var lastMed = Double.NaN
            if (q != null) {
                synchronized(q) {
                    for (v in q) { histArr.put(v); lastMed = v }
                }
            }
            out.put(cam.toString(), JSONObject().apply {
                put("baseline", clearSkyBaseline[cam]?.let { Math.round(it * 10.0) / 10.0 } ?: JSONObject.NULL)
                put("lastMedian", if (lastMed.isFinite()) lastMed else JSONObject.NULL)
                put("alert", cloudAlertFlags[cam] ?: false)
                put("lastFrameMs", lastFastFrameMs[cam] ?: JSONObject.NULL)
                put("lastSource", lastFastSource[cam] ?: JSONObject.NULL)
                put("rtspHint", lastRtspHint[cam] ?: JSONObject.NULL)
                put("streaming", activeFastStreams[cam]?.get() == true)
                put("history", histArr)
            })
        }
        return out
    }

    private fun fetchAndCache(camNum: Int, force: Boolean, fast: Boolean = false): Triple<DecodedImage, ImageStats, JSONObject> {
        synchronized(frameLock) {
            if (!force && cachedFrames.containsKey(camNum)) {
                return Triple(cachedFrames[camNum]!!, cachedStats[camNum]!!, cachedMeta[camNum]!!)
            }
        }
        val c = session.requireClient()
        pullingFor(camNum).set(true)
        try {
            val img = c.fetchCameraImage(camNum, defaultSeestarGrbg = session.isSeestar())
            val stats = if (fast) FitsUtils.computeStats(img, bins = 32, includeFocus = false) else FitsUtils.computeStats(img)
            recordCloudSample(camNum, stats.median.toDouble())
            val snap = session.snapshot()
            val tel = snap.optJSONObject("telescope")
            // Read the specific camera's metadata (bugfix for dual-view Camera 1 metadata!)
            val cam = snap.optJSONObject("cameras")?.optJSONObject(camNum.toString())
                ?: snap.optJSONObject("camera")
            val fw = snap.optJSONObject("filterwheel")
            val fwNames = fw?.optJSONArray("names")
            val fwPos = fw?.optInt("position", -1) ?: -1
            val filterName = if (fwNames != null && fwPos in 0 until fwNames.length()) fwNames.optString(fwPos) else ""

            val meta = JSONObject().apply {
                put("cameraNumber", camNum)
                put("cameraName", cam?.optString("name", "Camera $camNum") ?: "Camera $camNum")
                put("channel", cam?.optString("channel", if (camNum == 1) "wide" else "telephoto") ?: "telephoto")
                put("width", img.width)
                put("height", img.height)
                put("channels", img.channels)
                put("sourceFormat", img.sourceFormat)
                put("bayerPattern", img.bayerPattern ?: JSONObject.NULL)
                put("capturedAt", Instant.now().toString())
                put("ra", tel?.opt("ra") ?: JSONObject.NULL)
                put("dec", tel?.opt("dec") ?: JSONObject.NULL)
                put("alt", tel?.opt("alt") ?: JSONObject.NULL)
                put("az", tel?.opt("az") ?: JSONObject.NULL)
                put("filter", filterName)
                put("exposure", cam?.opt("lastExposureDuration") ?: JSONObject.NULL)
                put("gain", cam?.opt("gain") ?: JSONObject.NULL)
                put("temperature", cam?.opt("ccdTemperature") ?: JSONObject.NULL)
            }
            val newSeq = seqFor(camNum).incrementAndGet()
            meta.put("frameSeq", newSeq)
            synchronized(frameLock) {
                cachedFrames[camNum] = img
                cachedStats[camNum] = stats
                cachedMeta[camNum] = meta
            }
            if (force && !fast && liveStack.isActive(camNum) && autoFocus.activeCamera() != camNum) {
                val exp = lastExposureSec[camNum] ?: cam?.optDouble("lastExposureDuration", 0.0) ?: 0.0
                liveStack.forCam(camNum).addFrame(img, stats, if (exp.isFinite()) exp else 0.0)
            }
            lastPullErrors.remove(camNum)
            return Triple(img, stats, meta)
        } catch (e: Throwable) {
            lastPullErrors[camNum] = e.message ?: "Frame download failed"
            throw e
        } finally {
            pullingFor(camNum).set(false)
        }
    }

    /**
     * Watches an active manual exposure tightly (200ms polling) and immediately pulls the finished
     * frame the millisecond `imageready` turns true — zero missed short exposures!
     */
    private fun startExposureWatcher(camNum: Int, durationSec: Double) {
        val gen = genFor(camNum).incrementAndGet()
        watchingFor(camNum).set(true)
        lastPullErrors.remove(camNum)
        pool.execute {
            val c = session.client ?: run {
                watchingFor(camNum).set(false)
                return@execute
            }
            val deadline = System.currentTimeMillis() + (durationSec * 1000.0).toLong() + 30000L
            try {
                // Brief initial delay so fast servers flip imageready/camerastate cleanly
                val initialSleep = min(250L, max(80L, (durationSec * 200.0).toLong()))
                Thread.sleep(initialSleep)
                while (running && genFor(camNum).get() == gen && System.currentTimeMillis() < deadline) {
                    if (session.client !== c) return@execute
                    val ready = c.safeGet("camera", camNum, "imageready", false) == true
                    if (ready) {
                        if (genFor(camNum).get() == gen) {
                            try {
                                fetchAndCache(camNum, force = true)
                            } catch (e: Throwable) {
                                lastPullErrors[camNum] = e.message ?: "Auto-pull failed"
                            }
                        }
                        return@execute
                    }
                    val camState = (c.safeGet("camera", camNum, "camerastate", 0) as? Number)?.toInt() ?: 0
                    if (camState == 5) {
                        lastPullErrors[camNum] = "Camera $camNum entered error state."
                        return@execute
                    }
                    Thread.sleep(200)
                }
                if (genFor(camNum).get() == gen && System.currentTimeMillis() >= deadline) {
                    lastPullErrors[camNum] = "Timed out waiting for camera $camNum image."
                }
            } catch (_: InterruptedException) {
            } finally {
                if (genFor(camNum).get() == gen) {
                    watchingFor(camNum).set(false)
                }
            }
        }
    }

    private fun enrichStatusWithLiveFrameState(snap: JSONObject): JSONObject {
        val cams = snap.optJSONObject("cameras")
        if (cams != null) {
            for (key in cams.keys()) {
                val cNum = key.toIntOrNull() ?: continue
                val cd = cams.optJSONObject(key) ?: continue
                cd.put("frameSeq", seqFor(cNum).get())
                cd.put("pulling", pullingFor(cNum).get())
                cd.put("watching", watchingFor(cNum).get())
                val err = lastPullErrors[cNum]
                cd.put("lastPullError", if (err.isNullOrEmpty()) JSONObject.NULL else err)
                val cachedFocus = synchronized(frameLock) { cachedStats[cNum]?.focus }
                if (cachedFocus != null) cd.put("focus", cachedFocus.toJson())
            }
        }
        updateLxCacheFromSnapshot(snap)
        snap.put("autofocus", autoFocus.statusJson())
        snap.put("livestack", liveStack.statusJson())
        snap.put("cloudWatch", cloudWatchStatusJson())
        snap.put("lx200", lx200.statusJson())
        return snap
    }

    private fun parseQuery(qs: String): Map<String, String> {
        val m = HashMap<String, String>()
        if (qs.isEmpty()) return m
        for (pair in qs.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                m[URLDecoder.decode(pair.substring(0, eq), "UTF-8")] =
                    URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
            }
        }
        return m
    }

    private fun mimeFor(path: String): String = when {
        path.endsWith(".html") -> "text/html; charset=utf-8"
        path.endsWith(".css") -> "text/css; charset=utf-8"
        path.endsWith(".js") -> "application/javascript; charset=utf-8"
        path.endsWith(".json") -> "application/manifest+json; charset=utf-8"
        path.endsWith(".svg") -> "image/svg+xml"
        path.endsWith(".png") -> "image/png"
        else -> "application/octet-stream"
    }

    private fun serveStatic(out: BufferedOutputStream, rawPath: String) {
        val clean = if (rawPath == "/" || rawPath.isEmpty()) "index.html" else rawPath.trimStart('/')
        if (clean.contains("..")) return sendJson(out, JSONObject().put("error", "Forbidden"), "403 Forbidden")
        try {
            val otaBytes = ota?.readActiveAsset(clean)
            val bytes = otaBytes ?: context.assets.open("static/$clean").use { it.readBytes() }
            val otaTag = if (otaBytes != null) "ota-${ota?.activeVersion()?.first ?: "1"}" else "builtin"
            val hdr = "Cache-Control: no-store, no-cache, must-revalidate\r\nPragma: no-cache\r\nX-Asset-Source: $otaTag\r\n"
            writeResp(out, "200 OK", mimeFor(clean), bytes, hdr)
        } catch (_: Throwable) {
            sendJson(out, JSONObject().put("error", "Not found"), "404 Not Found")
        }
    }

    private fun handle(sock: Socket) {
        sock.use {
            try {
                it.tcpNoDelay = true
                it.soTimeout = 20000
                val inp = BufferedInputStream(it.getInputStream())
                val out = BufferedOutputStream(it.getOutputStream())
                val req = readHttpRequest(inp) ?: return

                val qIdx = req.target.indexOf('?')
                val path = if (qIdx >= 0) req.target.substring(0, qIdx) else req.target
                val qs = if (qIdx >= 0) parseQuery(req.target.substring(qIdx + 1)) else emptyMap()

                if (!path.startsWith("/api/")) {
                    return serveStatic(out, path)
                }

                try {
                    if (req.method == "GET") handleGet(out, path, qs)
                    else {
                        val bodyTxt = if (req.body.isEmpty()) "{}" else String(req.body, Charsets.UTF_8)
                        val body = if (bodyTxt.isBlank()) JSONObject() else JSONObject(bodyTxt)
                        handlePost(out, path, body)
                    }
                } catch (e: AlpacaException) {
                    sendJson(out, JSONObject().put("error", e.message ?: "Alpaca error").put("errorNumber", e.errorNumber), "502 Bad Gateway")
                } catch (e: IllegalStateException) {
                    sendJson(out, JSONObject().put("error", e.message ?: "Conflict"), "409 Conflict")
                } catch (e: Throwable) {
                    sendJson(out, JSONObject().put("error", e.message ?: "Internal error"), "500 Internal Server Error")
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun handleGet(out: BufferedOutputStream, path: String, qs: Map<String, String>) {
        when (path) {
            "/api/session" -> {
                val prefs = context.getSharedPreferences("s30pro_prefs", Context.MODE_PRIVATE)
                sendJson(
                    out,
                    JSONObject()
                        .put("session", session.describe())
                        .put("lastHost", prefs.getString("last_host", ""))
                        .put("lastPort", prefs.getInt("last_port", SEESTAR_ALPACA_PORT))
                )
            }
            "/api/status" -> {
                val fastActive = isAnyFastStreamActive()
                val lite = qs["lite"] == "1" || fastActive
                val base = if (lite) {
                    lastStatusSnapshot?.let { JSONObject(it.toString()) }
                        ?: if (fastActive) JSONObject().put("attached", session.client != null)
                        else session.snapshot().also { lastStatusSnapshot = JSONObject(it.toString()) }
                } else {
                    session.snapshot().also { lastStatusSnapshot = JSONObject(it.toString()) }
                }
                val enriched = enrichStatusWithLiveFrameState(base)
                enriched.put("fastStreamActive", fastActive)
                sendJson(out, enriched)
            }
            "/api/rtsp/probe" -> {
                val host = qs["host"]?.trim()?.takeIf { it.isNotEmpty() } ?: session.client?.host
                if (host.isNullOrEmpty()) {
                    return sendJson(out, JSONObject().put("ok", false).put("error", "Not connected"), "400 Bad Request")
                }
                val wifiNet = findWifiNetwork(context)
                val telePort = qs["telePort"]?.toIntOrNull() ?: SEESTAR_RTSP_TELE_PORT
                val widePort = qs["widePort"]?.toIntOrNull() ?: SEESTAR_RTSP_WIDE_PORT
                val teleProbe = diagnoseRtspServer(host, telePort, wifiNet, timeoutMs = 1200)
                val wideProbe = diagnoseRtspServer(host, widePort, wifiNet, timeoutMs = 1200)
                val hint = if (teleProbe.open || wideProbe.open) {
                    "RTSP 20 fps hardware H.264 stream ready."
                } else {
                    "RTSP ports $telePort/$widePort closed — ZWO enables 20 fps RTSP in Scenery/Landscape or Solar System mode (not Stargazing mode)."
                }
                sendJson(out, JSONObject().apply {
                    put("ok", true)
                    put("host", host)
                    put("tele", teleProbe.toJson())
                    put("wide", wideProbe.toJson())
                    put("hint", hint)
                })
            }
            "/api/fast/diagnose" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val runBench = qs["bench"] == "1"
                val reqBin = qs["bin"]?.toIntOrNull() ?: (lastFastBin[cam] ?: 4)
                val reqRoi = (qs["roi"]?.toDoubleOrNull() ?: 1.0).coerceIn(0.25, 1.0)
                val reqExp = (qs["exp"]?.toDoubleOrNull() ?: 0.05).coerceIn(0.02, 2.0)
                val c = session.client
                    ?: return sendJson(out, JSONObject().put("ok", false).put("error", "Not connected to a Seestar."), "409 Conflict")
                val wifiNet = findWifiNetwork(context)
                val teleProbe = diagnoseRtspServer(c.host, SEESTAR_RTSP_TELE_PORT, wifiNet, timeoutMs = 1500)
                val wideProbe = diagnoseRtspServer(c.host, SEESTAR_RTSP_WIDE_PORT, wifiNet, timeoutMs = 1500)
                val canFastRo = c.queryCanFastReadout(cam)
                val maxBin = c.queryMaxBin(cam)
                val sensor = c.querySensorSize(cam)
                val camActions = c.querySupportedActions("camera", cam)
                val telActions = c.querySupportedActions("telescope", session.activeTelescope)
                val ch = c.fastChannelFor(cam)
                val bayer = c.queryBayerPattern(cam, defaultSeestarGrbg = session.isSeestar())

                val benchObj = JSONObject()
                if (runBench) {
                    if (autoFocus.activeCamera() == cam) {
                        benchObj.put("ok", false).put("error", "Autofocus is currently using camera $cam.")
                    } else {
                        stopFastStream(cam)
                        var roiApplied = false
                        var fastRoUsed = fastReadoutApplied[cam] == true
                        try {
                            val appliedBin = applySafeBin(c, cam, reqBin)
                            if (reqRoi < 0.99 && c.applySubframeRoi(cam, reqRoi, appliedBin)) {
                                lastFastRoi[cam] = reqRoi
                                roiApplied = true
                            }
                            if (!fastRoUsed && fastReadoutFailed[cam] != true && canFastRo) {
                                try {
                                    c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to true))
                                    fastReadoutApplied[cam] = true
                                    fastRoUsed = true
                                } catch (_: Throwable) {
                                    fastReadoutFailed[cam] = true
                                }
                            }
                            val t0 = System.currentTimeMillis()
                            try {
                                c.devicePut("camera", cam, "startexposure", mapOf("Duration" to reqExp, "Light" to true))
                            } catch (_: Throwable) {
                                if (fastRoUsed) {
                                    runCatching { c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to false)) }
                                    fastReadoutApplied[cam] = false
                                    fastReadoutFailed[cam] = true
                                    fastRoUsed = false
                                }
                                c.devicePut("camera", cam, "startexposure", mapOf("Duration" to max(0.05, reqExp), "Light" to true))
                            }
                            val deadline = t0 + (max(0.1, reqExp) * 1000.0).toLong() + 12000L
                            Thread.sleep(max(10L, min(80L, (reqExp * 600.0).toLong())))
                            var ready = false
                            while (System.currentTimeMillis() < deadline) {
                                ready = ch.pollImageReady(cam)
                                    ?: (try { c.deviceGet("camera", cam, "imageready", quiet = true) == true } catch (_: Throwable) { false })
                                if (ready) break
                                Thread.sleep(if (ch.isKeepAliveActive()) 10L else 20L)
                            }
                            val expMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                            if (!ready) {
                                benchObj.put("ok", false).put("error", "Exposure timed out after ${expMs}ms")
                            } else {
                                val fastRes = c.fetchCameraImageFast(cam, 640, defaultSeestarGrbg = session.isSeestar())
                                val tEnc0 = System.currentTimeMillis()
                                val stf = FitsUtils.computeQuickAutoStf(fastRes.image)
                                val jpg = FitsUtils.encodeJpeg(fastRes.image, stf.autoBlack, stf.autoMid, stf.autoWhite, 640, 68)
                                val encMs = (System.currentTimeMillis() - tEnc0).coerceAtLeast(1L)
                                val totalMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                                benchObj.apply {
                                    put("ok", true)
                                    put("expSec", reqExp)
                                    put("expMs", expMs)
                                    put("dlMs", fastRes.downloadAndDecodeMs)
                                    put("encMs", encMs)
                                    put("totalMs", totalMs)
                                    put("estFps", Math.round((1000.0 / totalMs.coerceAtLeast(1L)) * 10.0) / 10.0)
                                    put("rawBytes", fastRes.rawBytes)
                                    put("jpegBytes", jpg.size)
                                    put("rawW", fastRes.rawWidth)
                                    put("rawH", fastRes.rawHeight)
                                    put("binApplied", appliedBin)
                                    put("fastReadoutUsed", fastRoUsed)
                                    put("bayerPattern", bayer ?: JSONObject.NULL)
                                }
                            }
                        } catch (e: Throwable) {
                            benchObj.put("ok", false).put("error", e.message ?: e.javaClass.simpleName)
                        } finally {
                            if (roiApplied) {
                                runCatching { c.resetSubframe(cam, bin = lastFastBin[cam] ?: 1) }
                                lastFastRoi.remove(cam)
                            }
                        }
                    }
                }

                val targetProbe = if (cam == 1) wideProbe else teleProbe
                val shortErr = compactSocketError(targetProbe.error)
                val alpacaLimitNote = if (!canFastRo && (maxBin ?: 1) <= 1) {
                    " Camera reports maxBin=1 and canFastReadout=false, so full-frame Alpaca transfers ~16 MB/frame (~0.4-0.5 fps); try 50%/25% ROI if supported."
                } else ""
                val recommendation = when {
                    targetProbe.open && targetProbe.codec == "H264" ->
                        "RTSP :${targetProbe.port} is OPEN (${targetProbe.codec}${if (targetProbe.width > 0) " ${targetProbe.width}×${targetProbe.height}" else ""}) — 20 fps streaming is ready."
                    targetProbe.open ->
                        "RTSP :${targetProbe.port} responded (${targetProbe.statusLine}) but reported: ${targetProbe.error.ifEmpty { "no H.264 video track" }}."
                    else ->
                        "RTSP :${targetProbe.port} is CLOSED ($shortErr). Open the ZWO Seestar app, enter Scenery/Landscape or Solar System mode to enable 20 fps RTSP, then return and tap Fast.$alpacaLimitNote"
                }

                sendJson(out, JSONObject().apply {
                    put("ok", true)
                    put("host", c.host)
                    put("alpacaPort", c.port)
                    put("cam", cam)
                    put("cameraLabel", if (cam == 1) "Wide-Angle (IMX586)" else "Telephoto (IMX585)")
                    put("rtsp", JSONObject().put("tele", teleProbe.toJson()).put("wide", wideProbe.toJson()))
                    put("alpaca", JSONObject().apply {
                        put("canFastReadout", canFastRo)
                        put("fastReadoutApplied", fastReadoutApplied[cam] == true)
                        put("fastReadoutFailed", fastReadoutFailed[cam] == true)
                        put("maxBin", maxBin ?: JSONObject.NULL)
                        put("appliedBin", lastFastBin[cam] ?: 1)
                        put("sensorWidth", sensor?.first ?: JSONObject.NULL)
                        put("sensorHeight", sensor?.second ?: JSONObject.NULL)
                        put("bayerPattern", bayer ?: JSONObject.NULL)
                        put("keepAliveActive", ch.isKeepAliveActive())
                        put("keepAliveReason", ch.keepAliveFailureReason() ?: JSONObject.NULL)
                        put("lastSource", lastFastSource[cam] ?: JSONObject.NULL)
                        put("lastRtspHint", lastRtspHint[cam] ?: JSONObject.NULL)
                        put("lastError", lastFastError[cam] ?: JSONObject.NULL)
                        put("cameraActions", JSONArray(camActions))
                        put("telescopeActions", JSONArray(telActions))
                    })
                    if (runBench) put("bench", benchObj)
                    put("recommendation", recommendation)
                })
            }
            "/api/autofocus/status" -> sendJson(out, autoFocus.statusJson())
            "/api/stack/status" -> sendJson(out, liveStack.statusJson())
            "/api/storage" -> sendJson(out, buildStorageReport())
            "/api/storage/file" -> {
                val rawName = qs["name"]?.trim() ?: ""
                if (rawName.isEmpty() || rawName.contains('/') || rawName.contains('\\') || rawName.contains("..")) {
                    return sendJson(out, JSONObject().put("error", "Invalid file name"), "400 Bad Request")
                }
                val res = readSavedCapture(rawName)
                    ?: return sendJson(out, JSONObject().put("error", "File not found"), "404 Not Found")
                val disp = if (qs["download"] == "1") "Content-Disposition: attachment; filename=\"$rawName\"\r\n" else ""
                writeResp(out, "200 OK", res.first, res.second, disp)
            }
            "/api/camera/stack.png" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val buf = liveStack.forCam(cam)
                val img = buf.buildStackedImage()
                    ?: return sendJson(out, JSONObject().put("error", "No stacked frames yet for camera $cam"), "404 Not Found")
                val stats = FitsUtils.computeStats(img)
                val black = qs["black"]?.toDoubleOrNull() ?: stats.autoBlack
                val mid = qs["mid"]?.toDoubleOrNull() ?: stats.autoMid
                val white = qs["white"]?.toDoubleOrNull() ?: stats.autoWhite
                val png = FitsUtils.encodePng(img, black, mid, white, 1280)
                writeResp(out, "200 OK", "image/png", png)
            }
            "/api/camera/stack.fits" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val buf = liveStack.forCam(cam)
                val img = buf.buildStackedImage()
                    ?: return sendJson(out, JSONObject().put("error", "No stacked frames yet for camera $cam"), "404 Not Found")
                val ch = if (cam == 1) "wide" else "telephoto"
                val st = buf.statusJson()
                val fits = FitsUtils.encodeFits(
                    img,
                    mapOf(
                        "instrument" to "ZWO Seestar S30 Pro",
                        "date_obs" to Instant.now().toString(),
                        "CAMERA" to "${ch}_stack",
                        "EXPTIME" to st.optDouble("totalExposureSec", 0.0).takeIf { it > 0.0 },
                        "STACKCNT" to st.optInt("frameCount", 1),
                        "FOCALLEN" to if (cam == 1) 6.0 else 160.0,
                        "APTDIA" to if (cam == 1) 3.4 else 30.0
                    )
                )
                val fname = "seestar_s30pro_${ch}_stack_${st.optInt("frameCount", 1)}x_${System.currentTimeMillis()}.fits"
                writeResp(out, "200 OK", "application/fits", fits, "Content-Disposition: attachment; filename=\"$fname\"\r\n")
            }
            "/api/logs" -> {
                val lim = qs["limit"]?.toIntOrNull() ?: 80
                val arr = session.client?.getLogs(lim) ?: JSONArray()
                sendJson(out, JSONObject().put("logs", arr))
            }
            "/api/camera/stats" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val force = qs["refresh"] == "1"
                val hasCached = synchronized(frameLock) { cachedFrames.containsKey(cam) }
                if (!force && !hasCached) {
                    val c = session.client
                    val ready = try { c?.safeGet("camera", cam, "imageready", false) == true } catch (_: Throwable) { false }
                    if (!ready) {
                        return sendJson(out, JSONObject().put("empty", true).put("cam", cam).put("message", "No image yet — tap Shutter to expose."))
                    }
                }
                val (_, stats, meta) = fetchAndCache(cam, force)
                sendJson(out, JSONObject().put("stats", stats.toJson()).put("meta", meta))
            }
            "/api/camera/image.png" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val force = qs["refresh"] == "1"
                val (img, stats, _) = fetchAndCache(cam, force)
                val black = qs["black"]?.toDoubleOrNull() ?: stats.autoBlack
                val mid = qs["mid"]?.toDoubleOrNull() ?: stats.autoMid
                val white = qs["white"]?.toDoubleOrNull() ?: stats.autoWhite
                val png = FitsUtils.encodePng(img, black, mid, white, 1024)
                writeResp(out, "200 OK", "image/png", png)
            }
            "/api/camera/stream.mjpeg" -> {
                handleFastMjpegStream(out, qs)
            }
            "/api/camera/fast.jpg" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val doExpose = qs["expose"] != "0"
                val maxDim = (qs["maxDim"]?.toIntOrNull() ?: 640).coerceIn(240, 1280)
                val quality = (qs["quality"]?.toIntOrNull() ?: 70).coerceIn(40, 92)
                val roi = (qs["roi"]?.toDoubleOrNull() ?: 1.0).coerceIn(0.25, 1.0)
                val t0 = System.currentTimeMillis()
                val c = session.requireClient()
                var expWaitMs = 0L
                var fastReadoutUsed = fastReadoutApplied[cam] == true
                if (doExpose) {
                    if (autoFocus.activeCamera() == cam) {
                        throw IllegalStateException("Autofocus is using camera $cam.")
                    }
                    qs["gain"]?.toIntOrNull()?.let { g ->
                        if (lastFastGain[cam] != g) {
                            try { c.devicePut("camera", cam, "gain", mapOf("Gain" to g)); lastFastGain[cam] = g } catch (_: Throwable) {}
                        }
                    }
                    val curBin = qs["bin"]?.toIntOrNull() ?: (lastFastBin[cam] ?: 1)
                    val appliedBin = if (qs["bin"] != null) applySafeBin(c, cam, curBin) else (lastFastBin[cam] ?: curBin)
                    val prevRoi = lastFastRoi[cam] ?: 1.0
                    if (kotlin.math.abs(prevRoi - roi) > 0.02) {
                        if (c.applySubframeRoi(cam, roi, appliedBin)) {
                            lastFastRoi[cam] = roi
                        }
                    }
                    if (!fastReadoutUsed && fastReadoutFailed[cam] != true && c.queryCanFastReadout(cam)) {
                        try {
                            c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to true))
                            fastReadoutApplied[cam] = true
                            fastReadoutUsed = true
                        } catch (_: Throwable) {
                            fastReadoutFailed[cam] = true
                        }
                    }
                    val exp = (qs["exp"]?.toDoubleOrNull() ?: 0.05).coerceIn(0.01, 15.0)
                    lastExposureSec[cam] = exp
                    genFor(cam).incrementAndGet()
                    watchingFor(cam).set(false)
                    val tExpStart = System.currentTimeMillis()
                    try {
                        c.devicePut("camera", cam, "startexposure", mapOf("Duration" to exp, "Light" to true))
                    } catch (_: Throwable) {
                        if (fastReadoutUsed) {
                            try { c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to false)) } catch (_: Throwable) {}
                            fastReadoutApplied[cam] = false
                            fastReadoutFailed[cam] = true
                            fastReadoutUsed = false
                        }
                        val safeExp = max(0.05, exp)
                        c.devicePut("camera", cam, "startexposure", mapOf("Duration" to safeExp, "Light" to true))
                    }
                    val deadline = tExpStart + (max(0.1, exp) * 1000.0).toLong() + 12000L
                    val initialSleep = max(10L, min(120L, (exp * 600.0).toLong()))
                    Thread.sleep(initialSleep)
                    val ch = c.fastChannelFor(cam)
                    var pollCount = 0
                    while (System.currentTimeMillis() < deadline) {
                        val ready = ch.pollImageReady(cam)
                            ?: (try { c.deviceGet("camera", cam, "imageready", quiet = true) == true } catch (_: Throwable) { false })
                        if (ready) break
                        pollCount++
                        if (pollCount % 12 == 0) {
                            val st = (c.safeGet("camera", cam, "camerastate", 2) as? Number)?.toInt() ?: 2
                            if (st == 5) throw IllegalStateException("Camera $cam entered error state.")
                        }
                        Thread.sleep(if (ch.isKeepAliveActive()) 10L else 20L)
                    }
                    expWaitMs = (System.currentTimeMillis() - tExpStart).coerceAtLeast(1L)
                }
                val fastRes = c.fetchCameraImageFast(cam, maxDim, defaultSeestarGrbg = session.isSeestar())
                val img = fastRes.image
                val dlMs = fastRes.downloadAndDecodeMs
                val tEnc0 = System.currentTimeMillis()
                val stf = FitsUtils.computeQuickAutoStf(img)
                recordCloudSample(cam, stf.median.toDouble())
                val black = qs["black"]?.toDoubleOrNull() ?: stf.autoBlack
                val mid = qs["mid"]?.toDoubleOrNull() ?: stf.autoMid
                val white = qs["white"]?.toDoubleOrNull() ?: stf.autoWhite
                val jpg = FitsUtils.encodeJpeg(img, black, mid, white, maxDim, quality)
                val encMs = (System.currentTimeMillis() - tEnc0).coerceAtLeast(1L)
                val dtMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                lastFastFrameMs[cam] = dtMs
                lastFastSource[cam] = if (doExpose) "alpaca" else "pull"
                val seq = fastFrameSeqs.computeIfAbsent(cam) { AtomicLong(0L) }.incrementAndGet()
                val alert = if (cloudAlertFlags[cam] == true) "1" else "0"
                val extraHdr =
                    "X-Source: ${if (doExpose) "alpaca" else "pull"}\r\n" +
                    "X-Frame-Ms: $dtMs\r\n" +
                    "X-Timing-Exp-Ms: $expWaitMs\r\n" +
                    "X-Timing-Dl-Ms: $dlMs\r\n" +
                    "X-Timing-Enc-Ms: $encMs\r\n" +
                    "X-Raw-Bytes: ${fastRes.rawBytes}\r\n" +
                    "X-Raw-W: ${fastRes.rawWidth}\r\n" +
                    "X-Raw-H: ${fastRes.rawHeight}\r\n" +
                    "X-Bin-Applied: ${lastFastBin[cam] ?: 1}\r\n" +
                    "X-Fast-Readout: ${if (fastReadoutUsed) "1" else "0"}\r\n" +
                    "X-Keep-Alive: ${if (c.fastChannelFor(cam).isKeepAliveActive()) "1" else "0"}\r\n" +
                    "X-Frame-Seq: $seq\r\n" +
                    "X-Sky-Median: ${stf.median}\r\n" +
                    "X-Cloud-Alert: $alert\r\n" +
                    "X-Width: ${img.width}\r\n" +
                    "X-Height: ${img.height}\r\n"
                writeResp(out, "200 OK", "image/jpeg", jpg, extraHdr)
            }
            "/api/camera/image.fits" -> {
                val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
                val (img, _, meta) = fetchAndCache(cam, false)
                val ch = meta.optString("channel", "telephoto")
                val fits = FitsUtils.encodeFits(
                    img,
                    mapOf(
                        "instrument" to "ZWO Seestar S30 Pro",
                        "date_obs" to meta.optString("capturedAt"),
                        "RA" to meta.opt("ra").takeUnless { it == JSONObject.NULL },
                        "DEC" to meta.opt("dec").takeUnless { it == JSONObject.NULL },
                        "ALT" to meta.opt("alt").takeUnless { it == JSONObject.NULL },
                        "AZ" to meta.opt("az").takeUnless { it == JSONObject.NULL },
                        "FILTER" to meta.optString("filter").ifEmpty { null },
                        "EXPTIME" to meta.opt("exposure").takeUnless { it == JSONObject.NULL },
                        "GAIN" to meta.opt("gain").takeUnless { it == JSONObject.NULL },
                        "CAMERA" to ch,
                        "FOCALLEN" to if (ch == "telephoto") 160.0 else 6.0,
                        "APTDIA" to if (ch == "telephoto") 30.0 else 3.4
                    )
                )
                val fname = "seestar_s30pro_${ch}_${System.currentTimeMillis()}.fits"
                writeResp(out, "200 OK", "application/fits", fits, "Content-Disposition: attachment; filename=\"$fname\"\r\n")
            }
            else -> sendJson(out, JSONObject().put("error", "Unknown GET: $path"), "404 Not Found")
        }
    }

    private fun writeMjpegPart(
        out: BufferedOutputStream,
        jpeg: ByteArray,
        headers: String
    ): Boolean {
        return try {
            val partHdr = "--s30frame\r\n" +
                "Content-Type: image/jpeg\r\n" +
                "Content-Length: ${jpeg.size}\r\n" +
                headers +
                "\r\n"
            out.write(partHdr.toByteArray(Charsets.US_ASCII))
            out.write(jpeg)
            out.write("\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun sanitizeHdr(s: String): String =
        s.replace('—', '-').replace('–', '-').replace('×', 'x')
            .replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("[^\\x20-\\x7E]"), "")
            .trim().take(220)

    private fun compactSocketError(raw: String): String {
        val s = sanitizeHdr(raw)
        return when {
            s.contains("ECONNREFUSED", ignoreCase = true) || s.contains("Connection refused", ignoreCase = true) -> "Connection refused"
            s.contains("ETIMEDOUT", ignoreCase = true) || s.contains("timed out", ignoreCase = true) -> "Timed out"
            s.contains("EHOSTUNREACH", ignoreCase = true) || s.contains("No route to host", ignoreCase = true) -> "Host unreachable"
            s.contains("ENETUNREACH", ignoreCase = true) -> "Network unreachable"
            else -> s.ifEmpty { "closed" }
        }
    }

    private fun applySafeBin(c: AlpacaClient, cam: Int, requestedBin: Int): Int {
        val maxBin = c.queryMaxBin(cam)
        val clamped = if (maxBin != null) requestedBin.coerceIn(1, maxBin) else requestedBin.coerceIn(1, 4)
        val current = lastFastBin[cam]
        if (current == clamped) return clamped
        val candidates = ArrayList<Int>()
        candidates.add(clamped)
        if (clamped > 2) candidates.add(2)
        if (!candidates.contains(1)) candidates.add(1)
        for (bin in candidates) {
            if (current == bin) return bin
            try {
                c.devicePut("camera", cam, "binx", mapOf("BinX" to bin))
                c.devicePut("camera", cam, "biny", mapOf("BinY" to bin))
                lastFastBin[cam] = bin
                lastFastRoi.remove(cam)
                return bin
            } catch (_: Throwable) {
                // Try smaller binning if hardware rejects requested bin factor
            }
        }
        return lastFastBin[cam] ?: 1
    }

    private fun handleFastMjpegStream(out: BufferedOutputStream, qs: Map<String, String>) {
        val cam = qs["cam"]?.toIntOrNull() ?: session.activeCamera
        val source = (qs["source"] ?: "auto").lowercase(Locale.ROOT)
        val maxDim = (qs["maxDim"]?.toIntOrNull() ?: 640).coerceIn(240, 1280)
        val quality = (qs["quality"]?.toIntOrNull() ?: 68).coerceIn(40, 92)
        val roi = (qs["roi"]?.toDoubleOrNull() ?: 1.0).coerceIn(0.25, 1.0)
        val exp = (qs["exp"]?.toDoubleOrNull() ?: 0.05).coerceIn(0.01, 15.0)
        val gainParam = qs["gain"]?.toIntOrNull()
        val binParam = qs["bin"]?.toIntOrNull()
        val rtspPort = qs["rtspPort"]?.toIntOrNull() ?: if (cam == 1) SEESTAR_RTSP_WIDE_PORT else SEESTAR_RTSP_TELE_PORT

        if (source != "pull" && autoFocus.activeCamera() == cam) {
            throw IllegalStateException("Autofocus is using camera $cam.")
        }

        val c = session.requireClient()
        // Stop any previous fast stream / watcher on this camera
        stopFastStream(cam)
        genFor(cam).incrementAndGet()
        watchingFor(cam).set(false)
        lastFastError.remove(cam)

        val streamFlag = AtomicBoolean(true)
        activeFastStreams[cam] = streamFlag
        var headersSent = false
        var roiApplied = false
        var rtspHint = ""
        var rtspOpenFlag = false

        fun ensureStreamHeaders(): Boolean {
            if (headersSent) return true
            return try {
                val hdr = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: multipart/x-mixed-replace; boundary=s30frame\r\n" +
                    "Cache-Control: no-store, no-cache, must-revalidate\r\n" +
                    "Pragma: no-cache\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(hdr.toByteArray(Charsets.US_ASCII))
                out.flush()
                headersSent = true
                true
            } catch (_: Throwable) {
                false
            }
        }

        try {
            // ---- Phase 1: RTSP H.264 20 fps path (auto or explicit rtsp) ----
            if (source == "auto" || source == "rtsp") {
                val wifiNet = findWifiNetwork(context)
                val probe = diagnoseRtspServer(c.host, rtspPort, wifiNet, timeoutMs = 1200)
                rtspOpenFlag = probe.open
                if (probe.open && (probe.codec.isEmpty() || probe.codec == "H264")) {
                    val runner = RtspStreamRunner(
                        host = c.host,
                        port = rtspPort,
                        path = "/stream",
                        wifiNetwork = wifiNet,
                        maxDim = maxDim,
                        quality = quality
                    )
                    activeRtspRunners[cam] = runner
                    var rtspFrames = 0
                    var prevFrameMs = System.currentTimeMillis()
                    lastFastSource[cam] = "rtsp"
                    lastRtspHint.remove(cam)
                    try {
                        runner.stream { frame ->
                            if (!running || !streamFlag.get()) return@stream false
                            if (!ensureStreamHeaders()) return@stream false
                            val now = System.currentTimeMillis()
                            val dtMs = (now - prevFrameMs).coerceAtLeast(1L)
                            prevFrameMs = now
                            rtspFrames++
                            lastFastFrameMs[cam] = dtMs
                            recordCloudSample(cam, frame.medianLumaU16.toDouble())
                            val seq = fastFrameSeqs.computeIfAbsent(cam) { AtomicLong(0L) }.incrementAndGet()
                            val alert = if (cloudAlertFlags[cam] == true) "1" else "0"
                            val hdrs =
                                "X-Source: rtsp\r\n" +
                                "X-Rtsp-Open: 1\r\n" +
                                "X-Rtsp-Transport: ${runner.activeTransport}\r\n" +
                                "X-Frame-Ms: $dtMs\r\n" +
                                "X-Timing-Exp-Ms: 0\r\n" +
                                "X-Timing-Dl-Ms: 0\r\n" +
                                "X-Timing-Enc-Ms: ${frame.decodeEncMs}\r\n" +
                                "X-Raw-Bytes: ${frame.jpeg.size}\r\n" +
                                "X-Raw-W: ${frame.width}\r\n" +
                                "X-Raw-H: ${frame.height}\r\n" +
                                "X-Fast-Readout: 0\r\n" +
                                "X-Frame-Seq: $seq\r\n" +
                                "X-Sky-Median: ${frame.medianLumaU16}\r\n" +
                                "X-Cloud-Alert: $alert\r\n" +
                                "X-Width: ${frame.width}\r\n" +
                                "X-Height: ${frame.height}\r\n"
                            writeMjpegPart(out, frame.jpeg, hdrs)
                        }
                    } catch (e: Throwable) {
                        rtspHint = sanitizeHdr("RTSP :$rtspPort stream error (${e.message ?: e.javaClass.simpleName}); fell back to Alpaca.")
                    } finally {
                        activeRtspRunners.remove(cam, runner)
                        runner.stop()
                    }
                    if (rtspFrames > 0 || !streamFlag.get() || !running) {
                        return
                    }
                    if (rtspHint.isEmpty()) {
                        rtspHint = "RTSP :$rtspPort opened but delivered no H.264 frames; fell back to Alpaca."
                    }
                    if (source == "rtsp") {
                        sendJson(out, JSONObject().put("error", rtspHint).put("rtspPort", rtspPort).put("probe", probe.toJson()), "503 Service Unavailable")
                        return
                    }
                } else {
                    val reason = compactSocketError(probe.error.ifEmpty { if (probe.statusLine.isNotEmpty()) probe.statusLine else "closed" })
                    rtspHint = if (probe.open) {
                        "RTSP :$rtspPort returned $reason - falling back to Alpaca."
                    } else {
                        "RTSP :$rtspPort closed ($reason) - switch Seestar to Scenery or Solar System mode for 20 fps."
                    }
                    if (source == "rtsp") {
                        sendJson(
                            out,
                            JSONObject()
                                .put("error", rtspHint)
                                .put("rtspPort", rtspPort)
                                .put("probe", probe.toJson()),
                            "503 Service Unavailable"
                        )
                        return
                    }
                }
            }
            if (rtspHint.isNotEmpty()) lastRtspHint[cam] = rtspHint else lastRtspHint.remove(cam)

            // ---- Phase 2: Turbo pipelined Alpaca / Pull Only loop ----
            val doExpose = source != "pull"
            val effectiveSource = if (doExpose) "alpaca" else "pull"
            lastFastSource[cam] = effectiveSource
            var fastReadoutUsed = fastReadoutApplied[cam] == true

            if (doExpose) {
                gainParam?.let { g ->
                    if (lastFastGain[cam] != g) {
                        try { c.devicePut("camera", cam, "gain", mapOf("Gain" to g)); lastFastGain[cam] = g } catch (_: Throwable) {}
                    }
                }
                val appliedBin = if (binParam != null) applySafeBin(c, cam, binParam) else (lastFastBin[cam] ?: 1)
                val prevRoi = lastFastRoi[cam] ?: 1.0
                if (kotlin.math.abs(prevRoi - roi) > 0.02 || (roi < 0.99 && prevRoi >= 0.99)) {
                    if (c.applySubframeRoi(cam, roi, appliedBin)) {
                        lastFastRoi[cam] = roi
                        roiApplied = roi < 0.99
                    }
                }
                if (!fastReadoutUsed && fastReadoutFailed[cam] != true && c.queryCanFastReadout(cam)) {
                    try {
                        c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to true))
                        fastReadoutApplied[cam] = true
                        fastReadoutUsed = true
                    } catch (_: Throwable) {
                        fastReadoutFailed[cam] = true
                    }
                }
            }

            fun startNextExposure(curExp: Double): Long {
                val tStart = System.currentTimeMillis()
                lastExposureSec[cam] = curExp
                try {
                    c.devicePut("camera", cam, "startexposure", mapOf("Duration" to curExp, "Light" to true))
                } catch (_: Throwable) {
                    if (fastReadoutUsed) {
                        try { c.devicePut("camera", cam, "fastreadout", mapOf("FastReadout" to false)) } catch (_: Throwable) {}
                        fastReadoutApplied[cam] = false
                        fastReadoutFailed[cam] = true
                        fastReadoutUsed = false
                    }
                    c.devicePut("camera", cam, "startexposure", mapOf("Duration" to max(0.05, curExp), "Light" to true))
                }
                return tStart
            }

            var pendingExpStart = if (doExpose) startNextExposure(exp) else 0L
            val ch = c.fastChannelFor(cam)
            var frameCycleStart = System.currentTimeMillis()

            while (running && streamFlag.get() && session.client === c) {
                var expWaitMs = 0L
                if (doExpose) {
                    val deadline = pendingExpStart + (max(0.1, exp) * 1000.0).toLong() + 12000L
                    val elapsedAlready = System.currentTimeMillis() - pendingExpStart
                    val targetInitSleep = max(8L, min(110L, (exp * 600.0).toLong()))
                    if (elapsedAlready < targetInitSleep) {
                        Thread.sleep(targetInitSleep - elapsedAlready)
                    }
                    var pollCount = 0
                    while (running && streamFlag.get() && System.currentTimeMillis() < deadline) {
                        val ready = ch.pollImageReady(cam)
                            ?: (try { c.deviceGet("camera", cam, "imageready", quiet = true) == true } catch (_: Throwable) { false })
                        if (ready) break
                        pollCount++
                        if (pollCount % 15 == 0) {
                            val st = (c.safeGet("camera", cam, "camerastate", 2) as? Number)?.toInt() ?: 2
                            if (st == 5) throw IllegalStateException("Camera $cam entered error state.")
                        }
                        Thread.sleep(if (ch.isKeepAliveActive()) 10L else 20L)
                    }
                    expWaitMs = (System.currentTimeMillis() - pendingExpStart).coerceAtLeast(1L)
                }
                if (!running || !streamFlag.get()) break

                val fastRes = c.fetchCameraImageFast(cam, maxDim, defaultSeestarGrbg = session.isSeestar())
                val img = fastRes.image
                val dlMs = fastRes.downloadAndDecodeMs

                // Pipeline: kick off frame N+1 exposure BEFORE encoding/sending frame N!
                var nextExpFailed: String? = null
                if (doExpose && running && streamFlag.get()) {
                    pendingExpStart = try {
                        startNextExposure(exp)
                    } catch (e1: Throwable) {
                        Thread.sleep(120L)
                        try {
                            startNextExposure(exp)
                        } catch (e2: Throwable) {
                            nextExpFailed = sanitizeHdr("startexposure failed: ${e2.message ?: e1.message ?: "error"}")
                            lastFastError[cam] = nextExpFailed
                            0L
                        }
                    }
                }

                val tEnc0 = System.currentTimeMillis()
                val stf = FitsUtils.computeQuickAutoStf(img)
                recordCloudSample(cam, stf.median.toDouble())
                val jpg = FitsUtils.encodeJpeg(img, stf.autoBlack, stf.autoMid, stf.autoWhite, maxDim, quality)
                val encMs = (System.currentTimeMillis() - tEnc0).coerceAtLeast(1L)

                if (!ensureStreamHeaders()) break
                val now = System.currentTimeMillis()
                val dtMs = (now - frameCycleStart).coerceAtLeast(1L)
                frameCycleStart = now
                lastFastFrameMs[cam] = dtMs
                val seq = fastFrameSeqs.computeIfAbsent(cam) { AtomicLong(0L) }.incrementAndGet()
                val alert = if (cloudAlertFlags[cam] == true) "1" else "0"
                val hintToSend = if (nextExpFailed != null) nextExpFailed else rtspHint
                val hintHdr = if (hintToSend.isNotEmpty()) "X-Rtsp-Hint: ${sanitizeHdr(hintToSend)}\r\n" else ""
                val partHdr =
                    "X-Source: $effectiveSource\r\n" +
                    "X-Rtsp-Open: ${if (rtspOpenFlag) "1" else "0"}\r\n" +
                    "X-Frame-Ms: $dtMs\r\n" +
                    "X-Timing-Exp-Ms: $expWaitMs\r\n" +
                    "X-Timing-Dl-Ms: $dlMs\r\n" +
                    "X-Timing-Enc-Ms: $encMs\r\n" +
                    "X-Raw-Bytes: ${fastRes.rawBytes}\r\n" +
                    "X-Raw-W: ${fastRes.rawWidth}\r\n" +
                    "X-Raw-H: ${fastRes.rawHeight}\r\n" +
                    "X-Bin-Applied: ${lastFastBin[cam] ?: 1}\r\n" +
                    "X-Fast-Readout: ${if (fastReadoutUsed) "1" else "0"}\r\n" +
                    "X-Keep-Alive: ${if (ch.isKeepAliveActive()) "1" else "0"}\r\n" +
                    "X-Frame-Seq: $seq\r\n" +
                    "X-Sky-Median: ${stf.median}\r\n" +
                    "X-Cloud-Alert: $alert\r\n" +
                    "X-Width: ${img.width}\r\n" +
                    "X-Height: ${img.height}\r\n" +
                    hintHdr
                if (!writeMjpegPart(out, jpg, partHdr)) break
                if (nextExpFailed != null) break
                if (!doExpose) {
                    Thread.sleep(30L)
                }
            }
        } catch (e: Throwable) {
            lastFastError[cam] = sanitizeHdr(e.message ?: e.javaClass.simpleName)
            if (!headersSent) {
                throw e
            }
        } finally {
            streamFlag.set(false)
            activeFastStreams.remove(cam, streamFlag)
            activeRtspRunners.remove(cam)?.stop()
            if (roiApplied && session.client === c) {
                runCatching { c.resetSubframe(cam, bin = lastFastBin[cam] ?: 1) }
                lastFastRoi.remove(cam)
            }
        }
    }

    private fun buildStorageReport(): JSONObject {
        val phoneObj = JSONObject()
        val filesArr = JSONArray()
        try {
            val dlDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            val stat = android.os.StatFs(dlDir.absolutePath)
            phoneObj.put("freeBytes", stat.availableBytes)
            phoneObj.put("totalBytes", stat.totalBytes)

            val entries = ArrayList<JSONObject>()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cr = context.contentResolver
                val proj = arrayOf(
                    android.provider.MediaStore.Downloads.DISPLAY_NAME,
                    android.provider.MediaStore.Downloads.MIME_TYPE,
                    android.provider.MediaStore.Downloads.SIZE,
                    android.provider.MediaStore.Downloads.DATE_MODIFIED,
                    android.provider.MediaStore.Downloads.RELATIVE_PATH
                )
                val sel = "${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%SeestarS30Pro%")
                cr.query(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    proj, sel, args,
                    "${android.provider.MediaStore.Downloads.DATE_MODIFIED} DESC"
                )?.use { cur ->
                    val nameIdx = cur.getColumnIndexOrThrow(android.provider.MediaStore.Downloads.DISPLAY_NAME)
                    val mimeIdx = cur.getColumnIndexOrThrow(android.provider.MediaStore.Downloads.MIME_TYPE)
                    val sizeIdx = cur.getColumnIndexOrThrow(android.provider.MediaStore.Downloads.SIZE)
                    val modIdx = cur.getColumnIndexOrThrow(android.provider.MediaStore.Downloads.DATE_MODIFIED)
                    while (cur.moveToNext() && entries.size < 120) {
                        val name = cur.getString(nameIdx) ?: continue
                        val mime = cur.getString(mimeIdx) ?: ""
                        val lower = name.lowercase(Locale.ROOT)
                        entries.add(JSONObject().apply {
                            put("name", name)
                            put("mime", mime)
                            put("sizeBytes", cur.getLong(sizeIdx))
                            put("modifiedMs", cur.getLong(modIdx) * 1000L)
                            put("isFits", lower.endsWith(".fits") || lower.endsWith(".fit"))
                            put("isPng", lower.endsWith(".png"))
                            put("isStack", lower.contains("stack"))
                            put("cam", if (lower.contains("wide")) "wide" else "tele")
                        })
                    }
                }
            } else {
                val dir = java.io.File(dlDir, "SeestarS30Pro")
                val list = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                for (f in list.take(120)) {
                    if (!f.isFile) continue
                    val lower = f.name.lowercase(Locale.ROOT)
                    entries.add(JSONObject().apply {
                        put("name", f.name)
                        put("mime", if (lower.endsWith(".fits")) "application/fits" else "image/png")
                        put("sizeBytes", f.length())
                        put("modifiedMs", f.lastModified())
                        put("isFits", lower.endsWith(".fits") || lower.endsWith(".fit"))
                        put("isPng", lower.endsWith(".png"))
                        put("isStack", lower.contains("stack"))
                        put("cam", if (lower.contains("wide")) "wide" else "tele")
                    })
                }
            }
            for (e in entries) filesArr.put(e)
            phoneObj.put("folder", "Downloads/SeestarS30Pro")
            phoneObj.put("fileCount", entries.size)
            phoneObj.put("totalFilesBytes", entries.sumOf { it.optLong("sizeBytes", 0L) })
        } catch (e: Throwable) {
            phoneObj.put("error", e.message ?: "Could not inspect storage")
        }

        val scopeObj = JSONObject().apply {
            put("supported", false)
            put("note", "Seestar Alpaca firmware does not expose onboard storage listing. Connect via ZWO Seestar app or USB-C to browse telescope internal storage.")
        }
        return JSONObject().put("phone", phoneObj).put("files", filesArr).put("telescope", scopeObj)
    }

    private fun readSavedCapture(fileName: String): Pair<String, ByteArray>? {
        val lower = fileName.lowercase(Locale.ROOT)
        val defaultMime = if (lower.endsWith(".fits") || lower.endsWith(".fit")) "application/fits" else "image/png"
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cr = context.contentResolver
                val proj = arrayOf(android.provider.MediaStore.Downloads._ID, android.provider.MediaStore.Downloads.MIME_TYPE)
                val sel = "${android.provider.MediaStore.Downloads.DISPLAY_NAME}=? AND ${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                cr.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, arrayOf(fileName, "%SeestarS30Pro%"), null)?.use { cur ->
                    if (!cur.moveToFirst()) return null
                    val id = cur.getLong(0)
                    val mime = cur.getString(1)?.ifEmpty { defaultMime } ?: defaultMime
                    val uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
                    return Pair(mime, bytes)
                }
                null
            } else {
                val f = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "SeestarS30Pro/$fileName")
                if (!f.isFile) return null
                Pair(defaultMime, f.readBytes())
            }
        } catch (_: Throwable) { null }
    }

    private fun deleteSavedCapture(fileName: String): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cr = context.contentResolver
                val sel = "${android.provider.MediaStore.Downloads.DISPLAY_NAME}=? AND ${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                cr.delete(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, sel, arrayOf(fileName, "%SeestarS30Pro%")) > 0
            } else {
                val f = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "SeestarS30Pro/$fileName")
                f.isFile && f.delete()
            }
        } catch (_: Throwable) { false }
    }

    private fun handlePost(out: BufferedOutputStream, path: String, b: JSONObject) {
        when (path) {
            "/api/discover" -> {
                val t = (b.optDouble("timeout", 2.0) * 1000.0).toInt()
                val prefs = context.getSharedPreferences("s30pro_prefs", Context.MODE_PRIVATE)
                val lastHost = prefs.getString("last_host", null)
                val lastPort = prefs.getInt("last_port", SEESTAR_ALPACA_PORT)
                val report = discoverAlpacaServers(
                    context = context,
                    timeoutMs = t,
                    lastHost = lastHost,
                    lastPort = lastPort
                )
                return sendJson(out, report.toJson())
            }
            "/api/connect" -> {
                val host = b.optString("host").trim()
                val port = b.optInt("port", SEESTAR_ALPACA_PORT)
                if (host.isEmpty()) throw IllegalArgumentException("Host / IP address is required")
                cancelAllWatchers()
                autoFocus.abort()
                liveStack.clearAll()
                val desc = session.attach(host, port, context = context)
                context.getSharedPreferences("s30pro_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_host", host)
                    .putInt("last_port", port)
                    .apply()
                synchronized(frameLock) { cachedFrames.clear(); cachedStats.clear(); cachedMeta.clear() }
                frameSeqs.clear()
                fastFrameSeqs.clear()
                lastStatusSnapshot = null
                lastFastGain.clear()
                lastFastBin.clear()
                lastFastRoi.clear()
                fastReadoutApplied.clear()
                fastReadoutFailed.clear()
                lastFastSource.clear()
                lastRtspHint.clear()
                lastFastError.clear()
                lastPullErrors.clear()
                val connRes = if (b.optBoolean("connectDevices", true)) session.connectAll(true) else JSONObject()
                return sendJson(out, JSONObject().put("session", desc).put("connected", connRes))
            }
            "/api/disconnect" -> {
                cancelAllWatchers()
                autoFocus.abort()
                liveStack.clearAll()
                session.detach()
                synchronized(frameLock) { cachedFrames.clear(); cachedStats.clear(); cachedMeta.clear() }
                fastFrameSeqs.clear()
                lastStatusSnapshot = null
                lastFastGain.clear()
                lastFastBin.clear()
                lastFastRoi.clear()
                fastReadoutApplied.clear()
                fastReadoutFailed.clear()
                lastFastSource.clear()
                lastRtspHint.clear()
                lastFastError.clear()
                lastPullErrors.clear()
                return sendJson(out, JSONObject().put("session", session.describe()))
            }
            "/api/fast/stop" -> {
                if (b.has("cam")) stopFastStream(b.getInt("cam")) else stopAllFastStreams()
                return sendJson(out, JSONObject().put("ok", true))
            }
            "/api/logs/clear" -> {
                session.client?.clearLogs()
                return sendJson(out, JSONObject().put("ok", true))
            }
            "/api/active" -> {
                if (b.has("telescope")) session.activeTelescope = b.getInt("telescope")
                if (b.has("camera")) session.activeCamera = b.getInt("camera")
                if (b.has("focuser")) session.activeFocuser = b.getInt("focuser")
                if (b.has("filterwheel")) session.activeFilterWheel = b.getInt("filterwheel")
                if (b.has("switch")) session.activeSwitch = b.getInt("switch")
                return sendJson(out, JSONObject().put("active", session.describe().getJSONObject("active")))
            }
            "/api/autofocus/abort" -> {
                return sendJson(out, autoFocus.abort())
            }
            "/api/lx200/toggle" -> {
                val enable = b.optBoolean("enabled", !lx200.running)
                if (enable) lx200.start() else lx200.stop()
                return sendJson(out, lx200.statusJson())
            }
            "/api/stack/start" -> {
                val cam = b.optInt("cam", session.activeCamera)
                val align = b.optBoolean("align", true)
                val maxHfd = b.optDouble("maxHfd", 0.0)
                val reset = b.optBoolean("reset", false)
                val buf = liveStack.forCam(cam)
                buf.start(align = align, maxHfd = maxHfd, reset = reset)
                // Seed immediately with cached frame if user wants instant start and buffer empty
                if (!buf.hasStack()) {
                    val cached = synchronized(frameLock) {
                        val img = cachedFrames[cam]
                        val st = cachedStats[cam]
                        if (img != null && st != null) Pair(img, st) else null
                    }
                    if (cached != null) buf.addFrame(cached.first, cached.second, lastExposureSec[cam] ?: 0.0)
                }
                return sendJson(out, buf.statusJson())
            }
            "/api/stack/stop" -> {
                val cam = b.optInt("cam", session.activeCamera)
                val buf = liveStack.forCam(cam)
                buf.stop()
                return sendJson(out, buf.statusJson())
            }
            "/api/stack/clear" -> {
                val cam = b.optInt("cam", session.activeCamera)
                val buf = liveStack.forCam(cam)
                buf.clear()
                return sendJson(out, buf.statusJson())
            }
            "/api/storage/delete" -> {
                val name = b.optString("name").trim()
                if (name.isEmpty() || name.contains('/') || name.contains('\\') || name.contains("..")) {
                    throw IllegalArgumentException("Invalid file name")
                }
                val deleted = deleteSavedCapture(name)
                return sendJson(out, JSONObject().put("ok", deleted))
            }
        }

        val c = session.requireClient()
        when (path) {
            "/api/autofocus/start" -> {
                val focNum = b.optInt("focuserNumber", session.activeFocuser)
                val camNum = b.optInt("cameraNumber", focNum)
                stopFastStream(camNum)
                if (watchingFor(camNum).get()) {
                    throw IllegalStateException("Camera $camNum is currently exposing. Abort or wait for exposure to finish before starting autofocus.")
                }
                if ((lastFastRoi[camNum] ?: 1.0) < 0.99) {
                    runCatching { c.resetSubframe(camNum, bin = lastFastBin[camNum] ?: 1) }
                    lastFastRoi.remove(camNum)
                }
                val cfg = AutoFocusConfig(
                    focuserNum = focNum,
                    cameraNum = camNum,
                    stepSize = max(1, min(500, b.optInt("stepSize", 20))),
                    points = max(5, min(15, b.optInt("points", 7))),
                    overshoot = max(0, min(500, b.optInt("overshoot", 45))),
                    exposureSec = max(0.1, min(15.0, b.optDouble("exposure", 2.0))),
                    gain = if (b.has("gain") && !b.isNull("gain")) b.optInt("gain", 80) else null,
                    framesPerStep = max(1, min(3, b.optInt("framesPerStep", 1))),
                    twoPass = b.optBoolean("twoPass", false)
                )
                sendJson(out, autoFocus.start(cfg))
            }
            "/api/telescope/goto" -> {
                c.devicePut("telescope", session.activeTelescope, "slewtocoordinatesasync", mapOf("RightAscension" to b.getDouble("ra"), "Declination" to b.getDouble("dec")))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/sync" -> {
                c.devicePut("telescope", session.activeTelescope, "synctocoordinates", mapOf("RightAscension" to b.getDouble("ra"), "Declination" to b.getDouble("dec")))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/tracking" -> {
                c.devicePut("telescope", session.activeTelescope, "tracking", mapOf("Tracking" to b.optBoolean("enabled", true)))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/park" -> {
                c.devicePut("telescope", session.activeTelescope, "park")
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/unpark" -> {
                c.devicePut("telescope", session.activeTelescope, "unpark")
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/abort" -> {
                c.devicePut("telescope", session.activeTelescope, "abortslew")
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/moveaxis" -> {
                c.devicePut("telescope", session.activeTelescope, "moveaxis", mapOf("Axis" to b.optInt("axis", 0), "Rate" to b.optDouble("rate", 0.0)))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/pulseguide" -> {
                c.devicePut("telescope", session.activeTelescope, "pulseguide", mapOf("Direction" to b.optInt("direction", 0), "Duration" to b.optInt("duration", 500)))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/site" -> {
                if (b.has("latitude") && !b.isNull("latitude")) {
                    c.devicePut("telescope", session.activeTelescope, "sitelatitude", mapOf("SiteLatitude" to b.getDouble("latitude")))
                }
                if (b.has("longitude") && !b.isNull("longitude")) {
                    c.devicePut("telescope", session.activeTelescope, "sitelongitude", mapOf("SiteLongitude" to b.getDouble("longitude")))
                }
                if (b.optBoolean("syncTime", false)) {
                    c.devicePut("telescope", session.activeTelescope, "utcdate", mapOf("UTCDate" to Instant.now().toString()))
                }
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/telescope/action" -> {
                val res = c.devicePut("telescope", session.activeTelescope, "action", mapOf("Action" to b.getString("action"), "Parameters" to b.optString("parameters", "")))
                sendJson(out, JSONObject().put("ok", true).put("result", res ?: ""))
            }
            "/api/camera/expose" -> {
                val cam = b.optInt("deviceNumber", session.activeCamera)
                if (autoFocus.activeCamera() == cam) {
                    throw IllegalStateException("Autofocus is currently using camera $cam. Stop autofocus first.")
                }
                stopFastStream(cam)
                val targetBin = if (b.has("bin") && !b.isNull("bin")) b.getInt("bin") else (lastFastBin[cam] ?: 1)
                if (b.has("gain") && !b.isNull("gain")) {
                    try { c.devicePut("camera", cam, "gain", mapOf("Gain" to b.getInt("gain"))) } catch (_: Throwable) {}
                }
                if (b.has("bin") && !b.isNull("bin")) {
                    val bin = b.getInt("bin")
                    try {
                        c.devicePut("camera", cam, "binx", mapOf("BinX" to bin))
                        c.devicePut("camera", cam, "biny", mapOf("BinY" to bin))
                        lastFastBin[cam] = bin
                    } catch (_: Throwable) {}
                }
                if ((lastFastRoi[cam] ?: 1.0) < 0.99) {
                    runCatching { c.resetSubframe(cam, bin = targetBin) }
                    lastFastRoi.remove(cam)
                }
                val duration = max(0.01, min(300.0, b.optDouble("duration", 2.0)))
                lastExposureSec[cam] = duration
                c.devicePut("camera", cam, "startexposure", mapOf("Duration" to duration, "Light" to b.optBoolean("light", true)))
                startExposureWatcher(cam, duration)
                sendJson(out, JSONObject().put("ok", true).put("cam", cam).put("duration", duration))
            }
            "/api/camera/abort" -> {
                val cam = b.optInt("deviceNumber", session.activeCamera)
                stopFastStream(cam)
                genFor(cam).incrementAndGet()
                watchingFor(cam).set(false)
                c.devicePut("camera", cam, "abortexposure")
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/focuser/move" -> {
                if (autoFocus.isRunning()) throw IllegalStateException("Autofocus is running. Stop AF before manual focuser move.")
                c.devicePut("focuser", b.optInt("deviceNumber", session.activeFocuser), "move", mapOf("Position" to b.getInt("position")))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/focuser/halt" -> {
                if (autoFocus.isRunning()) autoFocus.abort()
                c.devicePut("focuser", b.optInt("deviceNumber", session.activeFocuser), "halt")
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/filterwheel/position" -> {
                if (autoFocus.isRunning()) throw IllegalStateException("Autofocus is running. Stop AF before changing filters.")
                c.devicePut("filterwheel", session.activeFilterWheel, "position", mapOf("Position" to b.getInt("position")))
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/switch/set" -> {
                val id = b.optInt("id", 0)
                if (b.has("value")) {
                    c.devicePut("switch", session.activeSwitch, "setswitchvalue", mapOf("Id" to id, "Value" to b.getDouble("value")))
                } else {
                    c.devicePut("switch", session.activeSwitch, "setswitch", mapOf("Id" to id, "State" to b.optBoolean("state", false)))
                }
                sendJson(out, JSONObject().put("ok", true))
            }
            "/api/cloudwatch/baseline" -> {
                val cam = b.optInt("deviceNumber", 1)
                val reset = b.optBoolean("reset", false)
                if (reset) {
                    clearSkyBaseline.remove(cam)
                    cloudAlertFlags[cam] = false
                } else {
                    val cur = synchronized(frameLock) { cachedStats[cam]?.median?.toDouble() }
                    if (cur != null && cur > 0.0) {
                        clearSkyBaseline[cam] = cur
                        cloudAlertFlags[cam] = false
                    }
                }
                sendJson(out, JSONObject().put("ok", true).put("cloudWatch", cloudWatchStatusJson()))
            }
            else -> sendJson(out, JSONObject().put("error", "Unknown POST: $path"), "404 Not Found")
        }
    }
}

internal data class ParsedHttpRequest(
    val method: String,
    val target: String,
    val headers: Map<String, String>,
    val body: ByteArray
)

internal fun readHttpRequest(inp: BufferedInputStream): ParsedHttpRequest? {
    fun readLine(): String? {
        val sb = StringBuilder()
        while (true) {
            val c = inp.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }
    val reqLine = readLine() ?: return null
    val tokens = reqLine.split(' ')
    if (tokens.size < 2) return null
    val headers = HashMap<String, String>()
    while (true) {
        val line = readLine() ?: break
        if (line.isEmpty()) break
        val colon = line.indexOf(':')
        if (colon > 0) {
            headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
        }
    }
    val len = headers["content-length"]?.toIntOrNull() ?: 0
    if (len < 0 || len > 16 * 1024 * 1024) return null
    val body = ByteArray(len)
    var read = 0
    while (read < len) {
        val n = inp.read(body, read, len - read)
        if (n <= 0) break
        read += n
    }
    return ParsedHttpRequest(tokens[0].uppercase(Locale.ROOT), tokens[1], headers, body)
}
