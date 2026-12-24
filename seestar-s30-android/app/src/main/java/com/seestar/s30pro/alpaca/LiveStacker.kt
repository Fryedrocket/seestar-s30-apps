package com.seestar.s30pro.alpaca

import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class StarSpot(val x: Int, val y: Int, val peak: Int)

/**
 * Pure-JVM per-camera live stacker using compact downsampled FloatArray accumulation
 * so both Telephoto (cam=0) and Wide-Angle (cam=1) can live-stack simultaneously on mobile RAM.
 */
class CameraStackBuffer(val camNum: Int, private val maxWorkWidth: Int = 1280) {
    private val lock = Any()
    @Volatile var active: Boolean = false
        private set
    private var alignEnabled: Boolean = true
    private var maxHfdGate: Double = 0.0 // 0 = disabled

    private var workW: Int = 0
    private var workH: Int = 0
    private var workChannels: Int = 1
    private var bayerPattern: String? = null
    private var accum: FloatArray? = null
    private var refSpots: List<StarSpot> = emptyList()

    private var frameCount: Int = 0
    private var rejectedCount: Int = 0
    private var totalExpSec: Double = 0.0
    private var lastShiftX: Int = 0
    private var lastShiftY: Int = 0
    private var lastHfd: Double = Double.NaN
    private var lastStars: Int = 0
    private var lastRejectReason: String = ""
    private var startedAtMs: Long = 0L
    private var lastFrameAtMs: Long = 0L

    fun start(align: Boolean = true, maxHfd: Double = 0.0, reset: Boolean = false) = synchronized(lock) {
        alignEnabled = align
        maxHfdGate = max(0.0, maxHfd)
        if (reset) clearLocked()
        active = true
        if (startedAtMs == 0L) startedAtMs = System.currentTimeMillis()
        lastRejectReason = ""
    }

    fun stop() = synchronized(lock) {
        active = false
    }

    fun clear() = synchronized(lock) {
        clearLocked()
    }

    private fun clearLocked() {
        accum = null
        workW = 0
        workH = 0
        refSpots = emptyList()
        frameCount = 0
        rejectedCount = 0
        totalExpSec = 0.0
        lastShiftX = 0
        lastShiftY = 0
        lastHfd = Double.NaN
        lastStars = 0
        lastRejectReason = ""
        startedAtMs = if (active) System.currentTimeMillis() else 0L
        lastFrameAtMs = 0L
    }

    fun hasStack(): Boolean = synchronized(lock) { accum != null && frameCount > 0 }

    fun addFrame(img: DecodedImage, stats: ImageStats, exposureSec: Double = 0.0): Boolean = synchronized(lock) {
        if (!active) return false
        val hfd = stats.focus?.hfd ?: Double.NaN
        val stars = stats.focus?.starCount ?: 0
        lastHfd = hfd
        lastStars = stars

        // Optional HFD quality gate (only rejects when HFD is measured and exceeds threshold)
        if (maxHfdGate > 0.0 && hfd.isFinite() && hfd > maxHfdGate) {
            rejectedCount++
            lastRejectReason = "HFD ${String.format(java.util.Locale.US, "%.1f", hfd)} > ${String.format(java.util.Locale.US, "%.1f", maxHfdGate)}"
            return false
        }

        val scale = if (img.width > maxWorkWidth) img.width.toDouble() / maxWorkWidth else 1.0
        val tw = max(1, (img.width / scale).roundToInt())
        val th = max(1, (img.height / scale).roundToInt())
        val ch = if (img.channels >= 3) 3 else 1
        // Keep even dimensions when preserving Bayer pattern alignment
        val dstW = if (ch == 1 && img.bayerPattern != null) (tw and 1.inv()).coerceAtLeast(2) else tw
        val dstH = if (ch == 1 && img.bayerPattern != null) (th and 1.inv()).coerceAtLeast(2) else th

        val sample = downsampleToU16(img, dstW, dstH, ch)

        if (accum == null || workW != dstW || workH != dstH || workChannels != ch) {
            workW = dstW
            workH = dstH
            workChannels = ch
            bayerPattern = if (ch == 1) img.bayerPattern else null
            accum = FloatArray(dstW * dstH * ch)
            refSpots = if (alignEnabled) detectTopSpots(sample, dstW, dstH, ch, 24) else emptyList()
            frameCount = 0
            rejectedCount = 0
            totalExpSec = 0.0
            lastShiftX = 0
            lastShiftY = 0
        }

        var dx = 0
        var dy = 0
        if (alignEnabled && frameCount > 0 && refSpots.size >= 3) {
            val curSpots = detectTopSpots(sample, dstW, dstH, ch, 24)
            val est = estimateShift(refSpots, curSpots, maxShift = 60)
            if (est == null) {
                rejectedCount++
                lastRejectReason = "Could not align frame"
                return false
            }
            dx = est.first
            dy = est.second
            // Snap to even pixel shifts for raw Bayer frames so color filter alignment stays intact!
            if (ch == 1 && bayerPattern != null) {
                dx = (dx / 2) * 2
                dy = (dy / 2) * 2
            }
        }

        val acc = accum!!
        for (y in 0 until dstH) {
            val sy = y - dy
            if (sy < 0 || sy >= dstH) continue
            for (x in 0 until dstW) {
                val sx = x - dx
                if (sx < 0 || sx >= dstW) continue
                val dBase = (y * dstW + x) * ch
                val sBase = (sy * dstW + sx) * ch
                for (c in 0 until ch) {
                    acc[dBase + c] += (sample[sBase + c].toInt() and 0xFFFF).toFloat()
                }
            }
        }
        frameCount++
        totalExpSec += if (exposureSec > 0.0) exposureSec else 0.0
        lastShiftX = dx
        lastShiftY = dy
        lastRejectReason = ""
        lastFrameAtMs = System.currentTimeMillis()
        return true
    }

    fun buildStackedImage(): DecodedImage? = synchronized(lock) {
        val acc = accum ?: return null
        if (frameCount <= 0) return null
        val out = ShortArray(acc.size)
        val inv = 1.0f / frameCount.toFloat()
        for (i in acc.indices) {
            val v = (acc[i] * inv).roundToInt().coerceIn(0, 65535)
            out[i] = v.toShort()
        }
        DecodedImage(
            width = workW,
            height = workH,
            channels = workChannels,
            pixelsU16 = out,
            sourceFormat = "livestack_${frameCount}x",
            bayerPattern = bayerPattern
        )
    }

    fun statusJson(): JSONObject = synchronized(lock) {
        JSONObject().apply {
            put("cam", camNum)
            put("active", active)
            put("align", alignEnabled)
            put("maxHfd", maxHfdGate)
            put("frameCount", frameCount)
            put("rejectedCount", rejectedCount)
            put("totalExposureSec", Math.round(totalExpSec * 10.0) / 10.0)
            put("width", workW)
            put("height", workH)
            put("lastShiftX", lastShiftX)
            put("lastShiftY", lastShiftY)
            put("lastHfd", if (lastHfd.isFinite()) Math.round(lastHfd * 100.0) / 100.0 else JSONObject.NULL)
            put("lastStars", lastStars)
            put("lastRejectReason", if (lastRejectReason.isEmpty()) JSONObject.NULL else lastRejectReason)
            put("hasStack", accum != null && frameCount > 0)
            put("startedAtMs", startedAtMs)
            put("lastFrameAtMs", lastFrameAtMs)
        }
    }

    private fun downsampleToU16(src: DecodedImage, dstW: Int, dstH: Int, ch: Int): ShortArray {
        if (src.width == dstW && src.height == dstH && src.channels == ch) return src.pixelsU16
        val out = ShortArray(dstW * dstH * ch)
        val srcCh = src.channels
        val rawBayer = ch == 1 && src.bayerPattern != null
        for (y in 0 until dstH) {
            var sy = (y.toLong() * src.height / dstH).toInt().coerceIn(0, src.height - 1)
            if (rawBayer) sy = (sy and 1.inv()) or (y and 1)
            sy = sy.coerceIn(0, src.height - 1)
            for (x in 0 until dstW) {
                var sx = (x.toLong() * src.width / dstW).toInt().coerceIn(0, src.width - 1)
                if (rawBayer) sx = (sx and 1.inv()) or (x and 1)
                sx = sx.coerceIn(0, src.width - 1)
                val sBase = (sy * src.width + sx) * srcCh
                val dBase = (y * dstW + x) * ch
                for (c in 0 until ch) {
                    out[dBase + c] = src.pixelsU16[sBase + min(c, srcCh - 1)]
                }
            }
        }
        return out
    }

    private fun detectTopSpots(px: ShortArray, w: Int, h: Int, ch: Int, maxCount: Int): List<StarSpot> {
        val margin = 8
        if (w <= margin * 2 + 4 || h <= margin * 2 + 4) return emptyList()
        // Estimate background median using a coarse grid
        val bgSamples = ArrayList<Int>(400)
        val gStepY = max(1, h / 20)
        val gStepX = max(1, w / 20)
        for (y in 0 until h step gStepY) {
            for (x in 0 until w step gStepX) {
                bgSamples.add(lumAt(px, w, ch, x, y))
            }
        }
        bgSamples.sort()
        val bg = bgSamples[bgSamples.size / 2]
        val thresh = bg + max(600, ((bgSamples[min(bgSamples.size - 1, (bgSamples.size * 95) / 100)] - bg) * 3))

        val candidates = ArrayList<StarSpot>()
        val step = 2
        for (y in margin until h - margin step step) {
            for (x in margin until w - margin step step) {
                val v = lumAt(px, w, ch, x, y)
                if (v < thresh || v >= 65500) continue
                if (v >= lumAt(px, w, ch, x - step, y) &&
                    v >= lumAt(px, w, ch, x + step, y) &&
                    v >= lumAt(px, w, ch, x, y - step) &&
                    v >= lumAt(px, w, ch, x, y + step)
                ) {
                    candidates.add(StarSpot(x, y, v))
                }
            }
        }
        candidates.sortByDescending { it.peak }
        val picked = ArrayList<StarSpot>(maxCount)
        for (c in candidates) {
            if (picked.size >= maxCount) break
            if (picked.none { abs(it.x - c.x) < 12 && abs(it.y - c.y) < 12 }) picked.add(c)
        }
        return picked
    }

    private fun lumAt(px: ShortArray, w: Int, ch: Int, x: Int, y: Int): Int {
        val base = (y * w + x) * ch
        return if (ch == 1) px[base].toInt() and 0xFFFF
        else ((px[base].toInt() and 0xFFFF) + (px[base + 1].toInt() and 0xFFFF) + (px[base + 2].toInt() and 0xFFFF)) / 3
    }

    private fun estimateShift(ref: List<StarSpot>, cur: List<StarSpot>, maxShift: Int): Pair<Int, Int>? {
        val votes = HashMap<Long, Int>()
        for (r in ref) {
            for (c in cur) {
                val dx = r.x - c.x
                val dy = r.y - c.y
                if (abs(dx) > maxShift || abs(dy) > maxShift) continue
                // Bin into 2px buckets to absorb sub-pixel centroid jitter
                val bx = (dx / 2)
                val by = (dy / 2)
                val key = (bx.toLong() shl 32) or (by.toLong() and 0xFFFFFFFFL)
                votes[key] = (votes[key] ?: 0) + 1
            }
        }
        val best = votes.maxByOrNull { it.value } ?: return null
        val minVotes = min(3, max(2, min(ref.size, cur.size) / 3))
        if (best.value < minVotes) return null
        val bx = (best.key shr 32).toInt()
        val by = best.key.toInt()
        return Pair(bx * 2, by * 2)
    }
}

class LiveStackManager {
    private val buffers = ConcurrentHashMap<Int, CameraStackBuffer>()

    fun forCam(camNum: Int): CameraStackBuffer =
        buffers.computeIfAbsent(camNum) { CameraStackBuffer(it) }

    fun isActive(camNum: Int): Boolean = buffers[camNum]?.active == true

    fun statusJson(): JSONObject = JSONObject().apply {
        put("0", forCam(0).statusJson())
        put("1", forCam(1).statusJson())
    }

    fun clearAll() {
        for (b in buffers.values) b.clear()
    }
}
