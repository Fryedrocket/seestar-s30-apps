package com.seestar.s30pro.alpaca

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Network
import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

const val SEESTAR_RTSP_TELE_PORT = 4554
const val SEESTAR_RTSP_WIDE_PORT = 4555

/**
 * Pure JVM-testable RTSP / SDP / RFC 6184 H.264 RTP depacketizer.
 * Zero Android framework imports so it runs directly inside fast host JVM tests.
 */
object RtspProtocol {

    data class RtspResponse(
        val statusCode: Int,
        val statusLine: String,
        val headers: Map<String, String>,
        val body: String
    )

    data class SdpVideoInfo(
        val payloadType: Int,
        val codec: String, // e.g. "H264", "H265"
        val controlUrl: String?,
        val spsBytes: ByteArray?,
        val ppsBytes: ByteArray?,
        val width: Int = 0,
        val height: Int = 0
    )

    private fun readAsciiLine(inp: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = inp.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    /**
     * Reads one RTSP response while skipping any stray interleaved '$' RTP packets that arrive
     * before the response headers on the same TCP stream.
     */
    fun readResponse(inp: BufferedInputStream): RtspResponse {
        var firstLine: String
        while (true) {
            inp.mark(4)
            val b = inp.read()
            if (b == -1) throw EOFException("RTSP connection closed")
            if (b == '$'.code) {
                val ch = inp.read()
                val hi = inp.read()
                val lo = inp.read()
                if (ch < 0 || hi < 0 || lo < 0) throw EOFException("Truncated interleaved packet")
                val skipLen = (hi shl 8) or lo
                skipFully(inp, skipLen)
                continue
            }
            inp.reset()
            firstLine = readAsciiLine(inp) ?: throw EOFException("Empty RTSP response")
            if (firstLine.startsWith("RTSP/")) break
        }
        val parts = firstLine.split(' ')
        val statusCode = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val headers = HashMap<String, String>()
        while (true) {
            val line = readAsciiLine(inp) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
            }
        }
        val contentLen = headers["content-length"]?.toIntOrNull() ?: 0
        val body = if (contentLen > 0 && contentLen <= 256 * 1024) {
            val buf = ByteArray(contentLen)
            readFully(inp, buf, 0, contentLen)
            String(buf, Charsets.UTF_8)
        } else {
            ""
        }
        return RtspResponse(statusCode, firstLine, headers, body)
    }

    fun readFully(inp: BufferedInputStream, dst: ByteArray, offset: Int, len: Int) {
        var pos = 0
        while (pos < len) {
            val n = inp.read(dst, offset + pos, len - pos)
            if (n < 0) throw EOFException("Unexpected EOF after $pos/$len bytes")
            pos += n
        }
    }

    fun skipFully(inp: BufferedInputStream, len: Int) {
        var rem = len
        while (rem > 0) {
            val skipped = inp.skip(rem.toLong()).toInt()
            if (skipped > 0) {
                rem -= skipped
            } else {
                if (inp.read() == -1) throw EOFException("Unexpected EOF skipping $rem bytes")
                rem--
            }
        }
    }

    fun decodeBase64Flexible(raw: String): ByteArray {
        val clean = raw.trim()
        // Pure JVM fallback if android.util.Base64 isn't mocked in host tests
        return try {
            java.util.Base64.getDecoder().decode(clean)
        } catch (_: Throwable) {
            Base64.decode(clean, Base64.DEFAULT)
        }
    }

    fun parseSdp(sdp: String, baseUrl: String): SdpVideoInfo? {
        var inVideo = false
        var payloadType = -1
        var codec = ""
        var control: String? = null
        var sps: ByteArray? = null
        var pps: ByteArray? = null
        var width = 0
        var height = 0

        for (rawLine in sdp.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("m=")) {
                if (line.startsWith("m=video ")) {
                    inVideo = true
                    val toks = line.split(Regex("\\s+"))
                    if (toks.size >= 4) payloadType = toks[3].toIntOrNull() ?: 96
                } else {
                    inVideo = false
                }
                continue
            }
            if (!inVideo) continue
            if (line.startsWith("a=rtpmap:")) {
                val rest = line.substringAfter("a=rtpmap:")
                val ptStr = rest.substringBefore(' ').trim()
                val pt = ptStr.toIntOrNull() ?: continue
                if (payloadType < 0 || pt == payloadType) {
                    payloadType = pt
                    codec = rest.substringAfter(' ').substringBefore('/').trim().uppercase(Locale.ROOT)
                }
            } else if (line.startsWith("a=control:")) {
                val c = line.substringAfter("a=control:").trim()
                if (c.isNotEmpty() && c != "*") {
                    control = when {
                        c.startsWith("rtsp://", ignoreCase = true) -> c
                        baseUrl.endsWith("/") -> baseUrl + c.trimStart('/')
                        else -> "$baseUrl/${c.trimStart('/')}"
                    }
                }
            } else if (line.startsWith("a=fmtp:")) {
                val spropMatch = Regex("sprop-parameter-sets=([^;\\s]+)", RegexOption.IGNORE_CASE).find(line)
                if (spropMatch != null) {
                    val sets = spropMatch.groupValues[1].split(',')
                    if (sets.isNotEmpty() && sets[0].isNotBlank()) {
                        sps = runCatching { decodeBase64Flexible(sets[0]) }.getOrNull()
                    }
                    if (sets.size >= 2 && sets[1].isNotBlank()) {
                        pps = runCatching { decodeBase64Flexible(sets[1]) }.getOrNull()
                    }
                }
            } else if (line.startsWith("a=framesize:") || line.startsWith("a=x-dimensions:")) {
                val m = Regex("(\\d{3,4})\\s*[xX,]\\s*(\\d{3,4})").find(line)
                if (m != null) {
                    width = m.groupValues[1].toIntOrNull() ?: 0
                    height = m.groupValues[2].toIntOrNull() ?: 0
                }
            }
        }
        if (payloadType < 0 && codec.isEmpty()) return null
        return SdpVideoInfo(
            payloadType = if (payloadType >= 0) payloadType else 96,
            codec = codec.ifEmpty { "H264" },
            controlUrl = control ?: baseUrl,
            spsBytes = sps,
            ppsBytes = pps,
            width = width,
            height = height
        )
    }

    fun extractSessionId(sessionHeader: String?): String? {
        val raw = sessionHeader?.trim() ?: return null
        return raw.substringBefore(';').trim().takeIf { it.isNotEmpty() }
    }

    fun extractSessionTimeoutSec(sessionHeader: String?): Int {
        val raw = sessionHeader ?: return 60
        val m = Regex("timeout\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE).find(raw)
        return m?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(10, 300) ?: 60
    }

    private val ANNEX_B = byteArrayOf(0, 0, 0, 1)

    fun withAnnexB(nal: ByteArray, offset: Int = 0, len: Int = nal.size - offset): ByteArray {
        val out = ByteArray(4 + len)
        out[0] = 0; out[1] = 0; out[2] = 0; out[3] = 1
        System.arraycopy(nal, offset, out, 4, len)
        return out
    }

    /**
     * Stateful RFC 6184 H.264 RTP depacketizer (supports Single NAL, STAP-A, and FU-A fragmentation).
     */
    class RtpH264Depacketizer(
        private val onNal: (nalAnnexB: ByteArray, nalType: Int, ptsUs: Long) -> Unit
    ) {
        private var fuBuf = ByteArrayOutputStream(65536)
        private var inFu = false
        private var fuNalType = 0
        private var lastSeq = -1
        private var baseRtpTs = -1L

        fun feedRtpPacket(packet: ByteArray, len: Int = packet.size) {
            if (len < 13) return
            val b0 = packet[0].toInt() and 0xFF
            val version = (b0 ushr 6) and 0x03
            if (version != 2) return
            val hasPadding = (b0 and 0x20) != 0
            val hasExt = (b0 and 0x10) != 0
            val csrcCount = b0 and 0x0F

            val seq = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
            val rtpTs = ((packet[4].toLong() and 0xFF) shl 24) or
                ((packet[5].toLong() and 0xFF) shl 16) or
                ((packet[6].toLong() and 0xFF) shl 8) or
                (packet[7].toLong() and 0xFF)

            if (baseRtpTs < 0L) baseRtpTs = rtpTs
            val ptsUs = ((rtpTs - baseRtpTs) and 0xFFFFFFFFL) * 1_000_000L / 90_000L

            if (lastSeq >= 0 && ((lastSeq + 1) and 0xFFFF) != seq && inFu) {
                // Sequence gap during FU-A: discard partial frame cleanly
                fuBuf.reset()
                inFu = false
            }
            lastSeq = seq

            var off = 12 + csrcCount * 4
            if (hasExt) {
                if (off + 4 > len) return
                val extWords = ((packet[off + 2].toInt() and 0xFF) shl 8) or (packet[off + 3].toInt() and 0xFF)
                off += 4 + extWords * 4
            }
            var end = len
            if (hasPadding && end > off) {
                val padLen = packet[end - 1].toInt() and 0xFF
                if (padLen in 1..(end - off)) end -= padLen
            }
            if (off >= end) return

            val nalHeader = packet[off].toInt() and 0xFF
            val nalType = nalHeader and 0x1F

            when {
                nalType in 1..23 -> {
                    inFu = false
                    fuBuf.reset()
                    onNal(withAnnexB(packet, off, end - off), nalType, ptsUs)
                }
                nalType == 24 -> { // STAP-A
                    inFu = false
                    fuBuf.reset()
                    var p = off + 1
                    while (p + 2 <= end) {
                        val nalLen = ((packet[p].toInt() and 0xFF) shl 8) or (packet[p + 1].toInt() and 0xFF)
                        p += 2
                        if (nalLen <= 0 || p + nalLen > end) break
                        val subType = packet[p].toInt() and 0x1F
                        onNal(withAnnexB(packet, p, nalLen), subType, ptsUs)
                        p += nalLen
                    }
                }
                nalType == 28 -> { // FU-A
                    if (off + 2 > end) return
                    val fuHeader = packet[off + 1].toInt() and 0xFF
                    val isStart = (fuHeader and 0x80) != 0
                    val isEnd = (fuHeader and 0x40) != 0
                    val fragType = fuHeader and 0x1F
                    if (isStart) {
                        fuBuf.reset()
                        fuBuf.write(ANNEX_B)
                        val reconstructedHeader = (nalHeader and 0xE0) or fragType
                        fuBuf.write(reconstructedHeader)
                        fuBuf.write(packet, off + 2, end - (off + 2))
                        inFu = true
                        fuNalType = fragType
                        if (isEnd) {
                            onNal(fuBuf.toByteArray(), fuNalType, ptsUs)
                            fuBuf.reset()
                            inFu = false
                        }
                    } else if (inFu) {
                        fuBuf.write(packet, off + 2, end - (off + 2))
                        if (isEnd) {
                            onNal(fuBuf.toByteArray(), fuNalType, ptsUs)
                            fuBuf.reset()
                            inFu = false
                        }
                    }
                }
            }
        }
    }
}

/**
 * Probes whether a Seestar RTSP live video port (4554 Tele / 4555 Wide) is currently serving.
 * Note: ZWO firmware enables RTSP in Scenery/Landscape and Solar System modes (not Stargazing mode).
 */
fun probeRtspServer(host: String, port: Int, wifiNetwork: Network? = null, timeoutMs: Int = 450): Boolean {
    val sock = if (wifiNetwork != null && host != "127.0.0.1" && !host.equals("localhost", true)) {
        runCatching { wifiNetwork.socketFactory.createSocket() }.getOrElse { Socket() }
    } else {
        Socket()
    }
    return try {
        sock.soTimeout = timeoutMs
        sock.connect(InetSocketAddress(host, port), timeoutMs)
        val out = sock.getOutputStream()
        val inp = BufferedInputStream(sock.getInputStream())
        val req = "OPTIONS rtsp://$host:$port/stream RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: SeestarS30Pro\r\n\r\n"
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()
        val resp = RtspProtocol.readResponse(inp)
        resp.statusCode in 200..299 || resp.statusCode == 401
    } catch (_: Throwable) {
        false
    } finally {
        runCatching { sock.close() }
    }
}

data class RtspFrame(
    val jpeg: ByteArray,
    val width: Int,
    val height: Int,
    val medianLumaU16: Int,
    val decodeEncMs: Long
)

/**
 * Pure Android-SDK RTSP (TCP interleaved RTP) -> MediaCodec hardware H.264 decoder -> JPEG stream.
 * Zero external Gradle dependencies (keeps android.useAndroidX=false and tiny APK size).
 */
class RtspStreamRunner(
    private val host: String,
    private val port: Int,
    private val path: String = "/stream",
    private val wifiNetwork: Network? = null,
    private val maxDim: Int = 960,
    private val quality: Int = 72
) {
    private val stopFlag = AtomicBoolean(false)
    @Volatile private var activeSocket: Socket? = null

    fun stop() {
        stopFlag.set(true)
        runCatching { activeSocket?.close() }
    }

    fun stream(onFrame: (RtspFrame) -> Boolean) {
        val url = "rtsp://$host:$port$path"
        val net = wifiNetwork
        val sock = if (net != null && host != "127.0.0.1" && !host.equals("localhost", true)) {
            runCatching { net.socketFactory.createSocket() }.getOrElse { Socket() }
        } else {
            Socket()
        }
        activeSocket = sock
        var codec: MediaCodec? = null
        var sessionId: String? = null
        var out: OutputStream? = null
        var cseq = 1

        try {
            sock.tcpNoDelay = true
            sock.soTimeout = 3500
            sock.receiveBufferSize = 256 * 1024
            sock.connect(InetSocketAddress(host, port), 2000)
            val inp = BufferedInputStream(sock.getInputStream(), 65536)
            out = sock.getOutputStream()

            fun sendReq(method: String, target: String, extraHeaders: String = ""): RtspProtocol.RtspResponse {
                val sb = StringBuilder()
                sb.append("$method $target RTSP/1.0\r\n")
                sb.append("CSeq: ${cseq++}\r\n")
                sb.append("User-Agent: SeestarS30Pro/3.6\r\n")
                if (sessionId != null) sb.append("Session: $sessionId\r\n")
                if (extraHeaders.isNotEmpty()) sb.append(extraHeaders)
                sb.append("\r\n")
                out!!.write(sb.toString().toByteArray(Charsets.US_ASCII))
                out!!.flush()
                return RtspProtocol.readResponse(inp)
            }

            // 1. OPTIONS
            sendReq("OPTIONS", url)

            // 2. DESCRIBE
            val desc = sendReq("DESCRIBE", url, "Accept: application/sdp\r\n")
            if (desc.statusCode !in 200..299) {
                throw IllegalStateException("RTSP DESCRIBE failed: ${desc.statusLine}")
            }
            val sdp = RtspProtocol.parseSdp(desc.body, url)
                ?: throw IllegalStateException("RTSP SDP has no video track")
            if (sdp.codec != "H264") {
                throw IllegalStateException("Unsupported RTSP codec: ${sdp.codec} (expected H264)")
            }

            // 3. SETUP (TCP interleaved on channels 0/1 for reliable Wi-Fi delivery)
            val setupTarget = sdp.controlUrl ?: url
            val setup = sendReq("SETUP", setupTarget, "Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n")
            if (setup.statusCode !in 200..299) {
                throw IllegalStateException("RTSP SETUP failed: ${setup.statusLine}")
            }
            sessionId = RtspProtocol.extractSessionId(setup.headers["session"])
            val keepAliveMs = (RtspProtocol.extractSessionTimeoutSec(setup.headers["session"]) * 500L).coerceIn(10_000L, 45_000L)

            // 4. Configure hardware H.264 MediaCodec decoder
            val initW = if (sdp.width > 0) sdp.width else 1080
            val initH = if (sdp.height > 0) sdp.height else 1920
            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, initW, initH)
            if (sdp.spsBytes != null) fmt.setByteBuffer("csd-0", ByteBuffer.wrap(RtspProtocol.withAnnexB(sdp.spsBytes)))
            if (sdp.ppsBytes != null) fmt.setByteBuffer("csd-1", ByteBuffer.wrap(RtspProtocol.withAnnexB(sdp.ppsBytes)))
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(fmt, null, null, 0)
                start()
            }

            // 5. PLAY
            val play = sendReq("PLAY", url, "Range: npt=0.000-\r\n")
            if (play.statusCode !in 200..299) {
                throw IllegalStateException("RTSP PLAY failed: ${play.statusLine}")
            }

            val info = MediaCodec.BufferInfo()
            var nv21Scratch = ByteArray(0)
            val jpgOut = ByteArrayOutputStream(128 * 1024)
            var spsCache: ByteArray? = sdp.spsBytes
            var ppsCache: ByteArray? = sdp.ppsBytes
            var seenConfigOrKey = sdp.spsBytes != null && sdp.ppsBytes != null
            var lastKeepAliveMs = System.currentTimeMillis()
            val rtpScratch = ByteArray(65536)

            fun drainOutput(): Boolean {
                while (!stopFlag.get()) {
                    val outIdx = codec!!.dequeueOutputBuffer(info, 0L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || outIdx == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                        if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                        continue
                    }
                    if (outIdx < 0) break
                    val tEnc0 = System.currentTimeMillis()
                    var keepGoing = true
                    try {
                        val img = codec!!.getOutputImage(outIdx)
                        if (img != null) {
                            try {
                                val (nv21, outW, outH, medU16) = yuv420ImageToNv21(img, maxDim, nv21Scratch)
                                nv21Scratch = nv21
                                jpgOut.reset()
                                YuvImage(nv21, ImageFormat.NV21, outW, outH, null)
                                    .compressToJpeg(Rect(0, 0, outW, outH), quality.coerceIn(45, 92), jpgOut)
                                val encMs = (System.currentTimeMillis() - tEnc0).coerceAtLeast(1L)
                                keepGoing = onFrame(RtspFrame(jpgOut.toByteArray(), outW, outH, medU16, encMs))
                            } finally {
                                img.close()
                            }
                        }
                    } finally {
                        codec!!.releaseOutputBuffer(outIdx, false)
                    }
                    if (!keepGoing) {
                        stopFlag.set(true)
                        return false
                    }
                }
                return true
            }

            fun feedNal(nalAnnexB: ByteArray, nalType: Int, ptsUs: Long) {
                if (nalType == 7) { spsCache = nalAnnexB; return }
                if (nalType == 8) { ppsCache = nalAnnexB; return }
                if (nalType == 5 && !seenConfigOrKey && spsCache != null && ppsCache != null) {
                    val s = spsCache!!
                    val p = ppsCache!!
                    queueInput(codec!!, if (s.size >= 4 && s[0] == 0.toByte() && s[1] == 0.toByte()) s else RtspProtocol.withAnnexB(s), ptsUs, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
                    queueInput(codec!!, if (p.size >= 4 && p[0] == 0.toByte() && p[1] == 0.toByte()) p else RtspProtocol.withAnnexB(p), ptsUs, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
                    seenConfigOrKey = true
                }
                if (!seenConfigOrKey && nalType != 5) return
                if (nalType == 5) seenConfigOrKey = true
                val flags = if (nalType == 5) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                queueInput(codec!!, nalAnnexB, ptsUs, flags)
            }

            val depack = RtspProtocol.RtpH264Depacketizer { nalAnnexB, nalType, ptsUs ->
                if (!stopFlag.get()) {
                    feedNal(nalAnnexB, nalType, ptsUs)
                    drainOutput()
                }
            }

            // 6. Interleaved RTP receive loop
            sock.soTimeout = 4000
            while (!stopFlag.get()) {
                val now = System.currentTimeMillis()
                if (now - lastKeepAliveMs > keepAliveMs) {
                    lastKeepAliveMs = now
                    runCatching {
                        val ka = "GET_PARAMETER $url RTSP/1.0\r\nCSeq: ${cseq++}\r\nSession: ${sessionId ?: ""}\r\n\r\n"
                        out.write(ka.toByteArray(Charsets.US_ASCII))
                        out.flush()
                    }
                }
                val b = inp.read()
                if (b == -1) break
                if (b != '$'.code) {
                    // Drain any asynchronous RTSP keep-alive reply line cleanly
                    while (true) {
                        val c = inp.read()
                        if (c == -1 || c == '\n'.code) break
                    }
                    continue
                }
                val ch = inp.read()
                val hi = inp.read()
                val lo = inp.read()
                if (ch < 0 || hi < 0 || lo < 0) break
                val pktLen = (hi shl 8) or lo
                if (pktLen <= 0 || pktLen > rtpScratch.size) {
                    RtspProtocol.skipFully(inp, pktLen.coerceAtLeast(0))
                    continue
                }
                RtspProtocol.readFully(inp, rtpScratch, 0, pktLen)
                if (ch == 0) {
                    depack.feedRtpPacket(rtpScratch, pktLen)
                }
            }
        } finally {
            if (sessionId != null && out != null) {
                runCatching {
                    val td = "TEARDOWN $url RTSP/1.0\r\nCSeq: ${cseq++}\r\nSession: $sessionId\r\n\r\n"
                    out.write(td.toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { sock.close() }
            activeSocket = null
        }
    }

    private fun queueInput(codec: MediaCodec, data: ByteArray, ptsUs: Long, flags: Int) {
        val inIdx = codec.dequeueInputBuffer(8000L)
        if (inIdx < 0) return
        val buf = codec.getInputBuffer(inIdx) ?: return
        buf.clear()
        val copyLen = minOf(buf.remaining(), data.size)
        buf.put(data, 0, copyLen)
        codec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, flags)
    }

    private data class Nv21Result(val nv21: ByteArray, val w: Int, val h: Int, val medU16: Int)

    private fun yuv420ImageToNv21(image: Image, maxDim: Int, reuse: ByteArray): Nv21Result {
        val crop = runCatching { image.cropRect }.getOrNull()
        val cropL = (crop?.left ?: 0).coerceIn(0, maxOf(0, image.width - 2)) and -2
        val cropT = (crop?.top ?: 0).coerceIn(0, maxOf(0, image.height - 2)) and -2
        val rawW = if (crop != null && crop.width() >= 2) minOf(image.width - cropL, crop.width()) else image.width
        val rawH = if (crop != null && crop.height() >= 2) minOf(image.height - cropT, crop.height()) else image.height
        val srcW = maxOf(2, rawW and -2)
        val srcH = maxOf(2, rawH and -2)

        val scale = if (maxDim > 0 && maxOf(srcW, srcH) > maxDim) {
            maxOf(1, (maxOf(srcW, srcH) + maxDim / 2) / maxDim)
        } else 1
        // Keep output dimensions even for valid NV21 chroma alignment
        val dstW = maxOf(2, (srcW / scale) and -2)
        val dstH = maxOf(2, (srcH / scale) and -2)
        val ySize = dstW * dstH
        val totalSize = ySize + ySize / 2
        val nv21 = if (reuse.size == totalSize) reuse else ByteArray(totalSize)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val yLim = yBuf.limit()
        val uLim = uBuf.limit()
        val vLim = vBuf.limit()
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uvRowStride = uPlane.rowStride
        val uvPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride

        // Fast sample of Y luma for Cloud Watch median alert
        val sampleCount = 64
        val lumaSamples = IntArray(sampleCount)
        var sIdx = 0
        val sStep = maxOf(1, ySize / sampleCount)

        if (scale == 1 && cropL == 0 && cropT == 0 && yPixStride == 1 && yRowStride == srcW && yBuf.capacity() >= ySize && yLim >= ySize) {
            yBuf.position(0)
            yBuf.get(nv21, 0, ySize)
            var p = 0
            while (p < ySize && sIdx < sampleCount) {
                lumaSamples[sIdx++] = (nv21[p].toInt() and 0xFF) * 257
                p += sStep
            }
        } else {
            var outOff = 0
            for (y in 0 until dstH) {
                val sy = minOf(image.height - 1, cropT + y * scale)
                val rowBase = sy * yRowStride
                for (x in 0 until dstW) {
                    val sx = minOf(image.width - 1, cropL + x * scale)
                    val idx = rowBase + sx * yPixStride
                    val v = if (idx in 0 until yLim) yBuf.get(idx) else 0
                    nv21[outOff] = v
                    if (sIdx < sampleCount && outOff % sStep == 0) {
                        lumaSamples[sIdx++] = (v.toInt() and 0xFF) * 257
                    }
                    outOff++
                }
            }
        }

        val halfW = dstW / 2
        val halfH = dstH / 2
        val cropHalfL = cropL / 2
        val cropHalfT = cropT / 2
        val imgHalfW = maxOf(1, image.width / 2)
        val imgHalfH = maxOf(1, image.height / 2)
        var uvOff = ySize
        for (y in 0 until halfH) {
            val sy = minOf(imgHalfH - 1, cropHalfT + y * scale)
            val uRow = sy * uvRowStride
            val vRow = sy * vRowStride
            for (x in 0 until halfW) {
                val sx = minOf(imgHalfW - 1, cropHalfL + x * scale)
                val vIdx = vRow + sx * vPixStride
                val uIdx = uRow + sx * uvPixStride
                nv21[uvOff++] = if (vIdx in 0 until vLim) vBuf.get(vIdx) else 128.toByte()
                nv21[uvOff++] = if (uIdx in 0 until uLim) uBuf.get(uIdx) else 128.toByte()
            }
        }
        lumaSamples.sort(0, sIdx)
        val med = if (sIdx > 0) lumaSamples[sIdx / 2] else 0
        return Nv21Result(nv21, dstW, dstH, med)
    }
}
