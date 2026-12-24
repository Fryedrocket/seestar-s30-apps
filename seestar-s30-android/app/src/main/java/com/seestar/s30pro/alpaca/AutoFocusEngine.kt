package com.seestar.s30pro.alpaca

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class AfSample(
    val position: Int,
    val hfd: Double,
    val starCount: Int,
    val sharpness: Double,
    val score: Double
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("position", position)
        put("hfd", if (hfd.isFinite()) Math.round(hfd * 100.0) / 100.0 else JSONObject.NULL)
        put("starCount", starCount)
        put("sharpness", Math.round(sharpness * 10.0) / 10.0)
        put("score", if (score.isFinite()) Math.round(score * 1000.0) / 1000.0 else JSONObject.NULL)
    }
}

data class AfFitResult(
    val a: Double,
    val b: Double,
    val c: Double,
    val vertexPos: Double,
    val clampedPos: Int,
    val predictedMin: Double,
    val r2: Double,
    val model: String = "parabolic" // "parabolic" | "hyperbolic"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("a", a)
        put("b", b)
        put("c", c)
        put("model", model)
        put("vertexPos", Math.round(vertexPos * 10.0) / 10.0)
        put("clampedPos", clampedPos)
        put("predictedMin", Math.round(predictedMin * 1000.0) / 1000.0)
        put("r2", Math.round(r2 * 1000.0) / 1000.0)
    }
}

data class AfSelection(
    val bestPosition: Int,
    val bestScore: Double,
    val method: String, // "hyperbolic" | "parabolic" | "best_sample"
    val fit: AfFitResult?
)

/**
 * Pure-JVM V-curve quadratic & hyperbolic fitting math for autofocus so it can be unit-tested standalone.
 */
object AutoFocusMath {

    fun buildSweepPositions(center: Int, stepSize: Int, count: Int, maxStep: Int): List<Int> {
        val safeCount = max(5, min(15, if (count % 2 == 0) count + 1 else count))
        val safeStep = max(1, stepSize)
        val half = safeCount / 2
        val raw = LinkedHashSet<Int>()
        val minWanted = center - half * safeStep
        val maxWanted = center + half * safeStep
        val shiftedCenter = when {
            minWanted < 0 -> min(maxStep, center - minWanted)
            maxWanted > maxStep -> max(0, center - (maxWanted - maxStep))
            else -> center
        }
        for (i in -half..half) {
            raw.add(max(0, min(maxStep, shiftedCenter + i * safeStep)))
        }
        return raw.sorted()
    }

    /**
     * Fits y = a*x^2 + b*x + c using centered/scaled coordinates for numerical stability.
     * Requires upward-opening parabola (a > 0) for a valid V-curve focus minimum.
     */
    fun fitQuadraticMinimum(points: List<AfSample>): AfFitResult? {
        val valid = points.filter { it.score.isFinite() }
        if (valid.size < 3) return null

        val minPos = valid.minOf { it.position }
        val maxPos = valid.maxOf { it.position }
        val span = (maxPos - minPos).toDouble()
        if (span < 1.0) return null

        val x0 = (minPos + maxPos) / 2.0
        val sx = span / 2.0

        var s0 = 0.0; var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0
        var sy = 0.0; var suy = 0.0; var su2y = 0.0
        for (p in valid) {
            val u = (p.position - x0) / sx
            val u2 = u * u
            val y = p.score
            s0 += 1.0; s1 += u; s2 += u2; s3 += u2 * u; s4 += u2 * u2
            sy += y; suy += u * y; su2y += u2 * y
        }

        val mat = arrayOf(
            doubleArrayOf(s4, s3, s2, su2y),
            doubleArrayOf(s3, s2, s1, suy),
            doubleArrayOf(s2, s1, s0, sy)
        )
        val sol = solve3x3(mat) ?: return null
        val aNorm = sol[0]; val bNorm = sol[1]; val cNorm = sol[2]
        if (!aNorm.isFinite() || !bNorm.isFinite() || !cNorm.isFinite() || aNorm <= 1e-6) return null

        val uVertex = -bNorm / (2.0 * aNorm)
        val vertexPos = x0 + uVertex * sx
        val clampedPos = max(minPos, min(maxPos, vertexPos.roundToInt()))
        val uClamped = (clampedPos - x0) / sx
        val predictedMin = aNorm * uClamped * uClamped + bNorm * uClamped + cNorm

        val meanY = sy / s0
        var ssRes = 0.0; var ssTot = 0.0
        for (p in valid) {
            val u = (p.position - x0) / sx
            val pred = aNorm * u * u + bNorm * u + cNorm
            val err = p.score - pred
            ssRes += err * err
            val d = p.score - meanY
            ssTot += d * d
        }
        val r2 = if (ssTot > 1e-12) max(0.0, min(1.0, 1.0 - ssRes / ssTot)) else 0.0

        val a = aNorm / (sx * sx)
        val b = bNorm / sx - 2.0 * a * x0
        val c = cNorm - bNorm * x0 / sx + a * x0 * x0

        return AfFitResult(a, b, c, vertexPos, clampedPos, predictedMin, r2, "parabolic")
    }

    /**
     * Exact hyperbolic V-curve fit: y^2 = a*x^2 + b*x + c (a > 0, vertex y^2 > 0),
     * modeling real defocus wings linearly far better than a parabola.
     */
    fun fitHyperbolicMinimum(points: List<AfSample>): AfFitResult? {
        val valid = points.filter { it.score.isFinite() && it.score > 0.0 }
        if (valid.size < 4) return null

        val minPos = valid.minOf { it.position }
        val maxPos = valid.maxOf { it.position }
        val span = (maxPos - minPos).toDouble()
        if (span < 1.0) return null

        val x0 = (minPos + maxPos) / 2.0
        val sx = span / 2.0

        var s0 = 0.0; var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0
        var sy2 = 0.0; var suy2 = 0.0; var su2y2 = 0.0
        var sumY = 0.0
        for (p in valid) {
            val u = (p.position - x0) / sx
            val u2 = u * u
            val y2 = p.score * p.score
            s0 += 1.0; s1 += u; s2 += u2; s3 += u2 * u; s4 += u2 * u2
            sy2 += y2; suy2 += u * y2; su2y2 += u2 * y2
            sumY += p.score
        }

        val mat = arrayOf(
            doubleArrayOf(s4, s3, s2, su2y2),
            doubleArrayOf(s3, s2, s1, suy2),
            doubleArrayOf(s2, s1, s0, sy2)
        )
        val sol = solve3x3(mat) ?: return null
        val aNorm = sol[0]; val bNorm = sol[1]; val cNorm = sol[2]
        if (!aNorm.isFinite() || !bNorm.isFinite() || !cNorm.isFinite() || aNorm <= 1e-6) return null

        val uVertex = -bNorm / (2.0 * aNorm)
        val vertexPos = x0 + uVertex * sx
        val minY2 = aNorm * uVertex * uVertex + bNorm * uVertex + cNorm
        if (!minY2.isFinite() || minY2 <= 0.01) return null

        val clampedPos = max(minPos, min(maxPos, vertexPos.roundToInt()))
        val uClamped = (clampedPos - x0) / sx
        val y2Clamped = max(0.01, aNorm * uClamped * uClamped + bNorm * uClamped + cNorm)
        val predictedMin = kotlin.math.sqrt(y2Clamped)

        // Evaluate R^2 in original y space (so comparison with parabolic R^2 is apples-to-apples!)
        val meanY = sumY / s0
        var ssRes = 0.0; var ssTot = 0.0
        for (p in valid) {
            val u = (p.position - x0) / sx
            val val2 = aNorm * u * u + bNorm * u + cNorm
            if (val2 < 0.0) return null
            val pred = kotlin.math.sqrt(val2)
            val err = p.score - pred
            ssRes += err * err
            val d = p.score - meanY
            ssTot += d * d
        }
        val r2 = if (ssTot > 1e-12) max(0.0, min(1.0, 1.0 - ssRes / ssTot)) else 0.0

        val a = aNorm / (sx * sx)
        val b = bNorm / sx - 2.0 * a * x0
        val c = cNorm - bNorm * x0 / sx + a * x0 * x0

        return AfFitResult(a, b, c, vertexPos, clampedPos, predictedMin, r2, "hyperbolic")
    }

    fun fitBestCurve(points: List<AfSample>): AfFitResult? {
        val quad = fitQuadraticMinimum(points)
        val hyp = fitHyperbolicMinimum(points)
        return when {
            hyp != null && quad != null -> if (hyp.r2 >= quad.r2 - 0.01) hyp else quad
            hyp != null -> hyp
            else -> quad
        }
    }

    fun selectBestPosition(points: List<AfSample>, fit: AfFitResult?): AfSelection? {
        val valid = points.filter { it.score.isFinite() }
        if (valid.isEmpty()) return null
        val bestSample = valid.minByOrNull { it.score }!!
        if (fit != null && fit.r2 >= 0.45 && fit.vertexPos.isFinite()) {
            return AfSelection(
                bestPosition = fit.clampedPos,
                bestScore = fit.predictedMin,
                method = fit.model,
                fit = fit
            )
        }
        return AfSelection(
            bestPosition = bestSample.position,
            bestScore = bestSample.score,
            method = "best_sample",
            fit = fit
        )
    }

    private fun solve3x3(m: Array<DoubleArray>): DoubleArray? {
        val n = 3
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) {
                if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            }
            if (abs(m[pivot][col]) < 1e-12) return null
            if (pivot != col) {
                val tmp = m[col]
                m[col] = m[pivot]
                m[pivot] = tmp
            }
            val div = m[col][col]
            for (c in col..n) m[col][c] /= div
            for (r in 0 until n) {
                if (r == col) continue
                val factor = m[r][col]
                for (c in col..n) m[r][c] -= factor * m[col][c]
            }
        }
        return doubleArrayOf(m[0][3], m[1][3], m[2][3])
    }
}

data class AutoFocusConfig(
    val focuserNum: Int,
    val cameraNum: Int,
    val stepSize: Int = 20,
    val points: Int = 7,
    val overshoot: Int = 45,
    val exposureSec: Double = 2.0,
    val gain: Int? = 80,
    val framesPerStep: Int = 1,
    val twoPass: Boolean = false
)

class AutoFocusEngine(
    private val session: SeestarSession,
    private val fetchFrame: (Int) -> Triple<DecodedImage, ImageStats, JSONObject>
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelFlag = AtomicBoolean(false)
    private val lock = Any()

    private var state: String = "idle" // idle | running | done | aborted | error
    private var message: String = ""
    private var focuserNum: Int = 0
    private var cameraNum: Int = 0
    private var startPos: Int? = null
    private var currentPos: Int? = null
    private var stepIndex: Int = 0
    private var totalSteps: Int = 0
    private var bestPosition: Int? = null
    private var bestHfd: Double = Double.NaN
    private var finalHfd: Double = Double.NaN
    private var finalStars: Int = 0
    private var method: String = ""
    private var metricMode: String = "hfd" // hfd | sharpness
    private var fit: AfFitResult? = null
    private val samples = ArrayList<AfSample>()
    private val history = java.util.ArrayDeque<JSONObject>()
    private var passLabel: String = ""
    private var startedAtMs: Long = 0L
    private var finishedAtMs: Long = 0L

    fun isRunning(): Boolean = synchronized(lock) { state == "running" }

    fun activeCamera(): Int? = synchronized(lock) { if (state == "running") cameraNum else null }

    fun start(cfg: AutoFocusConfig): JSONObject {
        val c = session.requireClient()
        if (c.safeGet("focuser", cfg.focuserNum, "connected", false) != true) {
            throw AlpacaException("Focuser ${cfg.focuserNum} is not connected.")
        }
        if (c.safeGet("camera", cfg.cameraNum, "connected", false) != true) {
            throw AlpacaException("Camera ${cfg.cameraNum} is not connected.")
        }
        if (session.devicesSnapshot("filterwheel").isNotEmpty()) {
            val fwNum = session.activeFilterWheel
            val fwPos = (c.safeGet("filterwheel", fwNum, "position", -1) as? Number)?.toInt() ?: -1
            val names = c.safeGet("filterwheel", fwNum, "names", null) as? JSONArray
            if (names != null && fwPos in 0 until names.length()) {
                val curName = names.optString(fwPos, "")
                if (curName.lowercase(java.util.Locale.ROOT).contains("dark")) {
                    throw IllegalStateException("Cannot run autofocus while filter wheel is on '$curName'. Switch to UV/IR-Cut or Duo-Band first.")
                }
            }
        }

        synchronized(lock) {
            if (state == "running") {
                throw IllegalStateException("Autofocus is already running.")
            }
            cancelFlag.set(false)
            state = "running"
            message = "Preparing sweep…"
            focuserNum = cfg.focuserNum
            cameraNum = cfg.cameraNum
            startPos = null
            currentPos = null
            stepIndex = 0
            totalSteps = max(5, min(15, if (cfg.points % 2 == 0) cfg.points + 1 else cfg.points))
            bestPosition = null
            bestHfd = Double.NaN
            finalHfd = Double.NaN
            finalStars = 0
            method = ""
            metricMode = "hfd"
            fit = null
            passLabel = if (cfg.twoPass) "Coarse" else ""
            samples.clear()
            startedAtMs = System.currentTimeMillis()
            finishedAtMs = 0L
        }

        executor.execute { runSweep(c, cfg) }
        return statusJson()
    }

    fun abort(): JSONObject {
        val c = session.client
        val activeCam: Int
        val activeFoc: Int
        val wasRunning: Boolean
        synchronized(lock) {
            wasRunning = state == "running"
            activeCam = cameraNum
            activeFoc = focuserNum
            if (wasRunning) {
                cancelFlag.set(true)
                message = "Aborting autofocus…"
            }
        }
        if (wasRunning && c != null) {
            try { c.devicePut("camera", activeCam, "abortexposure") } catch (_: Throwable) {}
            try { c.devicePut("focuser", activeFoc, "halt") } catch (_: Throwable) {}
        }
        return statusJson()
    }

    fun shutdown() {
        abort()
        executor.shutdownNow()
    }

    fun statusJson(): JSONObject = synchronized(lock) {
        val pts = JSONArray()
        for (s in samples) pts.put(s.toJson())
        val histArr = JSONArray()
        for (h in history) histArr.put(h)
        JSONObject().apply {
            put("state", state)
            put("message", message)
            put("focuserNumber", focuserNum)
            put("cameraNumber", cameraNum)
            put("startPosition", startPos ?: JSONObject.NULL)
            put("currentPosition", currentPos ?: JSONObject.NULL)
            put("stepIndex", stepIndex)
            put("totalSteps", totalSteps)
            put("bestPosition", bestPosition ?: JSONObject.NULL)
            put("bestHfd", if (bestHfd.isFinite()) Math.round(bestHfd * 100.0) / 100.0 else JSONObject.NULL)
            put("finalHfd", if (finalHfd.isFinite()) Math.round(finalHfd * 100.0) / 100.0 else JSONObject.NULL)
            put("finalStars", finalStars)
            put("method", method)
            put("metricMode", metricMode)
            put("pass", passLabel)
            put("fit", fit?.toJson() ?: JSONObject.NULL)
            put("points", pts)
            put("history", histArr)
            put("startedAtMs", startedAtMs)
            put("finishedAtMs", finishedAtMs)
        }
    }

    private fun runSinglePass(
        c: AlpacaClient,
        cfg: AutoFocusConfig,
        center: Int,
        stepSize: Int,
        points: Int,
        maxStep: Int,
        label: String
    ): Pair<List<AfSample>, AfSelection> {
        val positions = AutoFocusMath.buildSweepPositions(center, stepSize, points, maxStep)
        synchronized(lock) {
            passLabel = label
            samples.clear()
            stepIndex = 0
            totalSteps = positions.size
            message = "${if (label.isNotEmpty()) "$label: " else ""}sweeping ${positions.size} points (${positions.first()}–${positions.last()})"
        }
        val framesN = max(1, min(3, cfg.framesPerStep))
        val collected = ArrayList<AfSample>(positions.size)
        for ((idx, pos) in positions.withIndex()) {
            checkCanceled()
            synchronized(lock) {
                stepIndex = idx + 1
                currentPos = pos
                message = "${if (label.isNotEmpty()) "$label " else ""}step ${idx + 1}/${positions.size}: moving to $pos…"
            }
            moveFocuserWithOvershoot(c, cfg.focuserNum, pos, maxStep, cfg.overshoot)
            checkCanceled()

            synchronized(lock) {
                message = "${if (label.isNotEmpty()) "$label " else ""}step ${idx + 1}/${positions.size}: ${framesN}×${String.format(java.util.Locale.US, "%.1f", cfg.exposureSec)}s at $pos…"
            }
            val hfds = ArrayList<Double>(framesN)
            val sharps = ArrayList<Double>(framesN)
            val starsList = ArrayList<Int>(framesN)
            val scores = ArrayList<Double>(framesN)
            repeat(framesN) {
                checkCanceled()
                val st = captureAndMeasure(c, cfg.cameraNum, cfg.exposureSec)
                val fm = st.focus ?: FocusMetric(Double.NaN, 0, 0.0, Double.NaN)
                if (fm.hfd.isFinite()) hfds.add(fm.hfd)
                sharps.add(fm.sharpness)
                starsList.add(fm.starCount)
                if (fm.score.isFinite()) scores.add(fm.score)
            }
            val avgHfd = if (hfds.isNotEmpty()) hfds.average() else Double.NaN
            val avgSharp = if (sharps.isNotEmpty()) sharps.average() else 0.0
            val avgStars = if (starsList.isNotEmpty()) starsList.average().roundToInt() else 0
            val avgScore = if (scores.isNotEmpty()) scores.average() else Double.NaN
            val sample = AfSample(pos, avgHfd, avgStars, avgSharp, avgScore)
            collected.add(sample)
            synchronized(lock) {
                samples.add(sample)
                if (collected.count { it.hfd.isFinite() } >= 2) metricMode = "hfd"
                else if (collected.all { !it.hfd.isFinite() && it.sharpness > 1.0 }) metricMode = "sharpness"
                fit = AutoFocusMath.fitBestCurve(normalizedMetricSamples(collected))
            }
        }

        checkCanceled()
        val normalized = normalizedMetricSamples(collected)
        if (normalized.count { it.score.isFinite() } < 3) {
            throw IllegalStateException("Not enough stars or contrast detected during sweep (${collected.count { it.starCount > 0 }} frames had stars).")
        }
        val finalFit = AutoFocusMath.fitBestCurve(normalized)
        val sel = AutoFocusMath.selectBestPosition(normalized, finalFit)
            ?: throw IllegalStateException("Could not determine optimal focus position.")
        return Pair(collected, sel)
    }

    private fun runSweep(c: AlpacaClient, cfg: AutoFocusConfig) {
        var origPos: Int? = null
        var maxStep = 4000
        try {
            val cur = (c.safeGet("focuser", cfg.focuserNum, "position", null) as? Number)?.toInt()
                ?: throw AlpacaException("Could not read focuser ${cfg.focuserNum} position.")
            maxStep = (c.safeGet("focuser", cfg.focuserNum, "maxstep", 4000) as? Number)?.toInt() ?: 4000
            origPos = max(0, min(maxStep, cur))
            val focTemp = (c.safeGet("focuser", cfg.focuserNum, "temperature", null) as? Number)?.toDouble()
            var filterName = ""
            try {
                if (session.devicesSnapshot("filterwheel").isNotEmpty()) {
                    val fwNum = session.activeFilterWheel
                    val fwPos = (c.safeGet("filterwheel", fwNum, "position", -1) as? Number)?.toInt() ?: -1
                    val names = c.safeGet("filterwheel", fwNum, "names", null) as? JSONArray
                    if (names != null && fwPos in 0 until names.length()) filterName = names.optString(fwPos, "")
                }
            } catch (_: Throwable) {}

            synchronized(lock) {
                startPos = origPos
                currentPos = origPos
            }
            if (cfg.gain != null) {
                try { c.devicePut("camera", cfg.cameraNum, "gain", mapOf("Gain" to cfg.gain)) } catch (_: Throwable) {}
            }

            val firstLabel = if (cfg.twoPass) "Coarse" else ""
            var (collected, sel) = runSinglePass(c, cfg, origPos, cfg.stepSize, cfg.points, maxStep, firstLabel)

            if (cfg.twoPass) {
                val fineStep = max(2, cfg.stepSize / 2)
                val finePoints = 5
                val (fineCollected, fineSel) = runSinglePass(c, cfg, sel.bestPosition, fineStep, finePoints, maxStep, "Fine")
                collected = fineCollected
                sel = fineSel
            }

            val useHfd = normalizedMetricSamples(collected).any { it.hfd.isFinite() }
            synchronized(lock) {
                fit = sel.fit
                bestPosition = sel.bestPosition
                bestHfd = if (useHfd) sel.bestScore else Double.NaN
                method = sel.method
                metricMode = if (useHfd) "hfd" else "sharpness"
                message = "Moving to best focus ${sel.bestPosition} (${sel.method})…"
            }

            moveFocuserWithOvershoot(c, cfg.focuserNum, sel.bestPosition, maxStep, cfg.overshoot)
            checkCanceled()

            synchronized(lock) {
                currentPos = sel.bestPosition
                message = "Capturing verification frame at ${sel.bestPosition}…"
            }
            val verifyStats = captureAndMeasure(c, cfg.cameraNum, cfg.exposureSec)
            val vfm = verifyStats.focus

            synchronized(lock) {
                state = "done"
                passLabel = ""
                finalHfd = vfm?.hfd ?: Double.NaN
                finalStars = vfm?.starCount ?: 0
                finishedAtMs = System.currentTimeMillis()
                val hfdText = if (finalHfd.isFinite()) "HFD ${String.format(java.util.Locale.US, "%.2f", finalHfd)} px (${finalStars}★)" else "Sharpness ${Math.round(vfm?.sharpness ?: 0.0)}"
                val fitRef = sel.fit
                val fitText = if (fitRef != null && sel.method != "best_sample") "${sel.method} R²=${String.format(java.util.Locale.US, "%.2f", fitRef.r2)}" else "best sample"
                message = "Focused at ${sel.bestPosition} · $hfdText · $fitText"
                val entry = JSONObject().apply {
                    put("ts", java.time.LocalTime.now().let { String.format(java.util.Locale.US, "%02d:%02d", it.hour, it.minute) })
                    put("focuserNumber", cfg.focuserNum)
                    put("cameraNumber", cfg.cameraNum)
                    put("position", sel.bestPosition)
                    put("hfd", if (finalHfd.isFinite()) Math.round(finalHfd * 100.0) / 100.0 else JSONObject.NULL)
                    put("stars", finalStars)
                    put("method", sel.method)
                    put("r2", fitRef?.let { Math.round(it.r2 * 100.0) / 100.0 } ?: JSONObject.NULL)
                    put("tempC", focTemp?.let { Math.round(it * 10.0) / 10.0 } ?: JSONObject.NULL)
                    put("filter", filterName)
                }
                history.addFirst(entry)
                while (history.size > 10) history.removeLast()
            }
        } catch (_: InterruptedException) {
            restorePositionSafely(c, cfg.focuserNum, origPos, maxStep, cfg.overshoot)
            synchronized(lock) {
                state = "aborted"
                passLabel = ""
                finishedAtMs = System.currentTimeMillis()
                message = if (origPos != null) "Autofocus aborted; restored position $origPos." else "Autofocus aborted."
            }
        } catch (e: Throwable) {
            val wasCancel = cancelFlag.get()
            restorePositionSafely(c, cfg.focuserNum, origPos, maxStep, cfg.overshoot)
            synchronized(lock) {
                state = if (wasCancel) "aborted" else "error"
                passLabel = ""
                finishedAtMs = System.currentTimeMillis()
                message = if (wasCancel) {
                    if (origPos != null) "Autofocus aborted; restored position $origPos." else "Autofocus aborted."
                } else {
                    "${e.message ?: "Autofocus failed"}${if (origPos != null) " (restored $origPos)" else ""}"
                }
            }
        }
    }

    /**
     * When at least 3 samples have valid star HFD measurements, restrict fitting strictly to
     * HFD points so sharpness fallback scores never mix scales with pixel HFD values!
     */
    private fun normalizedMetricSamples(collected: List<AfSample>): List<AfSample> {
        val hfdPoints = collected.filter { it.hfd.isFinite() }
        return if (hfdPoints.size >= 3) {
            hfdPoints.map { it.copy(score = it.hfd) }
        } else {
            collected.filter { it.score.isFinite() }
        }
    }

    private fun checkCanceled() {
        if (cancelFlag.get() || Thread.currentThread().isInterrupted) {
            throw InterruptedException("Autofocus canceled")
        }
    }

    private fun moveFocuserWithOvershoot(c: AlpacaClient, focNum: Int, target: Int, maxStep: Int, overshoot: Int) {
        val clamped = max(0, min(maxStep, target))
        if (overshoot > 0) {
            val approach = max(0, min(maxStep, clamped - overshoot))
            if (approach != clamped) {
                c.devicePut("focuser", focNum, "move", mapOf("Position" to approach))
                waitFocuserSettled(c, focNum, approach)
            }
        }
        c.devicePut("focuser", focNum, "move", mapOf("Position" to clamped))
        waitFocuserSettled(c, focNum, clamped)
        // Brief mechanical settle
        sleepCancelable(250)
    }

    private fun waitFocuserSettled(c: AlpacaClient, focNum: Int, target: Int) {
        val deadline = System.currentTimeMillis() + 20000L
        while (System.currentTimeMillis() < deadline) {
            checkCanceled()
            val moving = c.safeGet("focuser", focNum, "ismoving", false) == true
            val pos = (c.safeGet("focuser", focNum, "position", target) as? Number)?.toInt() ?: target
            if (!moving && abs(pos - target) <= 2) return
            if (!moving && System.currentTimeMillis() > deadline - 18500L) return
            sleepCancelable(200)
        }
    }

    private fun captureAndMeasure(c: AlpacaClient, camNum: Int, durationSec: Double): ImageStats {
        c.devicePut("camera", camNum, "startexposure", mapOf("Duration" to durationSec, "Light" to true))
        val deadline = System.currentTimeMillis() + (durationSec * 1000.0).toLong() + 30000L
        // Wait at least a moment for exposure to register
        sleepCancelable(min(300L, max(100L, (durationSec * 250.0).toLong())))
        while (System.currentTimeMillis() < deadline) {
            checkCanceled()
            val ready = c.safeGet("camera", camNum, "imageready", false) == true
            if (ready) {
                val (_, stats, _) = fetchFrame(camNum)
                return stats
            }
            val camState = (c.safeGet("camera", camNum, "camerastate", 0) as? Number)?.toInt() ?: 0
            if (camState == 5) {
                throw AlpacaException("Camera $camNum entered error state during autofocus exposure.")
            }
            sleepCancelable(200)
        }
        throw AlpacaException("Timed out waiting for camera $camNum image during autofocus.")
    }

    private fun restorePositionSafely(c: AlpacaClient, focNum: Int, origPos: Int?, maxStep: Int, overshoot: Int) {
        if (origPos == null) return
        val wasInterrupted = Thread.interrupted()
        try {
            val clamped = max(0, min(maxStep, origPos))
            val prevCancel = cancelFlag.getAndSet(false)
            try {
                if (overshoot > 0) {
                    val approach = max(0, clamped - overshoot)
                    if (approach != clamped) {
                        c.devicePut("focuser", focNum, "move", mapOf("Position" to approach))
                        Thread.sleep(600)
                    }
                }
                c.devicePut("focuser", focNum, "move", mapOf("Position" to clamped))
            } finally {
                cancelFlag.set(prevCancel)
            }
        } catch (_: Throwable) {
        } finally {
            if (wasInterrupted) Thread.currentThread().interrupt()
        }
    }

    private fun sleepCancelable(ms: Long) {
        val step = 50L
        var rem = ms
        while (rem > 0) {
            checkCanceled()
            val chunk = min(step, rem)
            Thread.sleep(chunk)
            rem -= chunk
        }
    }
}
