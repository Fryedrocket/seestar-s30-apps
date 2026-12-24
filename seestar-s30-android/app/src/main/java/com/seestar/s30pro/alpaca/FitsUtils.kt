package com.seestar.s30pro.alpaca

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val IMAGEBYTES_INT16 = 1
const val IMAGEBYTES_INT32 = 2
const val IMAGEBYTES_DOUBLE = 3
const val IMAGEBYTES_SINGLE = 4
const val IMAGEBYTES_UINT64 = 5
const val IMAGEBYTES_BYTE = 6
const val IMAGEBYTES_INT64 = 7
const val IMAGEBYTES_UINT16 = 8
const val IMAGEBYTES_UINT32 = 9

/**
 * Memory-safe 16-bit astronomical frame.
 * Stores raw unsigned 0..65535 values packed into a compact ShortArray (2 bytes/sample)
 * so full 4K Seestar S30 Pro frames (3840x2160) never trigger Android OutOfMemoryError.
 */
data class DecodedImage(
    val width: Int,
    val height: Int,
    val channels: Int, // 1 = mono or raw Bayer mosaic, 3 = RGB
    val pixelsU16: ShortArray, // row-major unsigned 16-bit (mask with 0xFFFF)
    val sourceFormat: String,
    val bayerPattern: String? = null // e.g. "GRBG" for Seestar S30 Pro raw frames
)

data class FocusMetric(
    val hfd: Double,       // Median Half-Flux Diameter in pixels (lower = sharper)
    val starCount: Int,    // Number of stars used for HFD measurement
    val sharpness: Double, // Tenengrad gradient score (higher = sharper, useful as fallback)
    val score: Double      // Unified focus metric (lower = sharper)
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("hfd", if (hfd.isFinite()) Math.round(hfd * 100.0) / 100.0 else JSONObject.NULL)
        put("starCount", starCount)
        put("sharpness", Math.round(sharpness * 10.0) / 10.0)
        put("score", if (score.isFinite()) Math.round(score * 1000.0) / 1000.0 else JSONObject.NULL)
    }
}

data class ImageStats(
    val min: Int,
    val max: Int,
    val mean: Double,
    val median: Int,
    val p02: Int,
    val p995: Int,
    val histogram: IntArray,
    val autoBlack: Double,
    val autoMid: Double,
    val autoWhite: Double,
    val focus: FocusMetric? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("min", min)
        put("max", max)
        put("mean", (mean * 10.0).roundToInt() / 10.0)
        put("median", median)
        put("p02", p02)
        put("p995", p995)
        put("histogram", JSONArray(histogram.toList()))
        put("autoBlack", (autoBlack * 10000.0).roundToInt() / 10000.0)
        put("autoMid", (autoMid * 10000.0).roundToInt() / 10000.0)
        put("autoWhite", (autoWhite * 10000.0).roundToInt() / 10000.0)
        if (focus != null) put("focus", focus.toJson())
    }
}

object ImageMath {

    fun bayerPatternFromOffsets(offsetX: Int?, offsetY: Int?, sensorType: Int?): String? {
        // ASCOM SensorType: 0=Mono, 1=Color, 2=RGGB, 3=CMYG, 4=CMYG2, 5=LRGB
        if (sensorType == 0 || sensorType == 1) return null
        if (offsetX == null || offsetY == null) return null
        val x = offsetX and 1
        val y = offsetY and 1
        return when {
            x == 0 && y == 0 -> "RGGB"
            x == 1 && y == 0 -> "GRBG"
            x == 0 && y == 1 -> "GBRG"
            else -> "BGGR"
        }
    }

    private fun bayerColorAt(pattern: String, x: Int, y: Int): Int {
        // Returns 0=R, 1=G, 2=B
        val evenX = (x and 1) == 0
        val evenY = (y and 1) == 0
        return when (pattern) {
            "GRBG" -> if (evenY) (if (evenX) 1 else 0) else (if (evenX) 2 else 1)
            "GBRG" -> if (evenY) (if (evenX) 1 else 2) else (if (evenX) 0 else 1)
            "BGGR" -> if (evenY) (if (evenX) 2 else 1) else (if (evenX) 1 else 0)
            else -> /* RGGB */ if (evenY) (if (evenX) 0 else 1) else (if (evenX) 1 else 2)
        }
    }

    private fun elemByteSize(type: Int): Int = when (type) {
        IMAGEBYTES_BYTE -> 1
        IMAGEBYTES_INT16, IMAGEBYTES_UINT16 -> 2
        IMAGEBYTES_INT32, IMAGEBYTES_UINT32, IMAGEBYTES_SINGLE -> 4
        IMAGEBYTES_INT64, IMAGEBYTES_UINT64, IMAGEBYTES_DOUBLE -> 8
        else -> throw IllegalArgumentException("Unsupported element type: $type")
    }

    fun decodeImageBytes(raw: ByteArray, bayerHint: String? = null): DecodedImage {
        if (raw.size < 44) throw IllegalArgumentException("ImageBytes too short (${raw.size} B)")
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val metaVer = buf.int
        val errNum = buf.int
        buf.int // clientTx
        buf.int // serverTx
        val dataStart = buf.int
        val imageElemType = buf.int
        val transElemType = buf.int
        val rank = buf.int
        val width = max(0, buf.int)
        val height = max(0, buf.int)
        val dim3 = max(0, buf.int)

        if (metaVer != 1) throw IllegalArgumentException("Unsupported MetadataVersion: $metaVer")
        if (errNum != 0) {
            val msg = if (dataStart in 0 until raw.size) {
                String(raw, dataStart, raw.size - dataStart, Charsets.UTF_8)
            } else ""
            throw RuntimeException("Alpaca ImageBytes error $errNum: $msg")
        }
        if (width <= 0 || height <= 0) throw IllegalArgumentException("Invalid image dimensions: ${width}x$height")
        if (dataStart < 44 || dataStart > raw.size) {
            throw IllegalArgumentException("Invalid ImageBytes DataStart: $dataStart")
        }

        val planes = if (rank == 3) max(1, dim3) else 1
        val channels = if (rank == 3 && dim3 >= 3) 3 else 1
        val es = elemByteSize(transElemType)
        val expectedBytes = width.toLong() * height.toLong() * planes.toLong() * es.toLong()
        if (raw.size - dataStart < expectedBytes) {
            throw IllegalArgumentException("ImageBytes truncated: got ${raw.size - dataStart} B, expected $expectedBytes B")
        }

        val out = ShortArray(width * height * channels)
        val payload = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val isByte = transElemType == IMAGEBYTES_BYTE || imageElemType == IMAGEBYTES_BYTE
        val isInt16 = transElemType == IMAGEBYTES_INT16 || imageElemType == IMAGEBYTES_INT16
        val isFloat = transElemType == IMAGEBYTES_SINGLE || transElemType == IMAGEBYTES_DOUBLE

        fun readSampleU16(byteOffset: Int): Int {
            val v: Double = when (transElemType) {
                IMAGEBYTES_BYTE -> (raw[byteOffset].toInt() and 0xFF) * 257.0
                IMAGEBYTES_INT16 -> {
                    val s = payload.getShort(byteOffset).toInt()
                    if (s < 0) (s + 32768).toDouble() else s.toDouble()
                }
                IMAGEBYTES_UINT16 -> (payload.getShort(byteOffset).toInt() and 0xFFFF).toDouble()
                IMAGEBYTES_INT32 -> payload.getInt(byteOffset).toDouble()
                IMAGEBYTES_UINT32 -> (payload.getInt(byteOffset).toLong() and 0xFFFFFFFFL).toDouble()
                IMAGEBYTES_SINGLE -> {
                    val f = payload.getFloat(byteOffset).toDouble()
                    if (!f.isFinite()) 0.0 else if (isFloat && f in 0.0..1.0) f * 65535.0 else f
                }
                IMAGEBYTES_DOUBLE -> {
                    val d = payload.getDouble(byteOffset)
                    if (!d.isFinite()) 0.0 else if (isFloat && d in 0.0..1.0) d * 65535.0 else d
                }
                IMAGEBYTES_INT64 -> payload.getLong(byteOffset).toDouble()
                IMAGEBYTES_UINT64 -> payload.getLong(byteOffset).toDouble()
                else -> 0.0
            }
            val scaled = if (isByte && transElemType != IMAGEBYTES_BYTE) v * 257.0
            else if (isInt16 && transElemType != IMAGEBYTES_INT16 && v < 0) v + 32768.0
            else v
            return if (!scaled.isFinite()) 0 else max(0, min(65535, scaled.roundToInt()))
        }

        // Fast direct loop without allocating any intermediate DoubleArray!
        if (transElemType == IMAGEBYTES_UINT16 && channels == 1 && planes == 1) {
            for (x in 0 until width) {
                val srcCol = x * height
                for (y in 0 until height) {
                    val idx = dataStart + (srcCol + y) * 2
                    val lo = raw[idx].toInt() and 0xFF
                    val hi = raw[idx + 1].toInt() and 0xFF
                    out[y * width + x] = (lo or (hi shl 8)).toShort()
                }
            }
        } else if (transElemType == IMAGEBYTES_UINT16 && channels == 3 && planes == 3) {
            for (x in 0 until width) {
                val srcCol = x * height * 3
                for (y in 0 until height) {
                    val srcOff = dataStart + (srcCol + y * 3) * 2
                    val dst = (y * width + x) * 3
                    for (c in 0 until 3) {
                        val bIdx = srcOff + c * 2
                        val lo = raw[bIdx].toInt() and 0xFF
                        val hi = raw[bIdx + 1].toInt() and 0xFF
                        out[dst + c] = (lo or (hi shl 8)).toShort()
                    }
                }
            }
        } else if (planes > 1) {
            for (x in 0 until width) {
                for (y in 0 until height) {
                    val srcBase = dataStart + (x * height + y) * planes * es
                    val dstBase = (y * width + x) * channels
                    for (c in 0 until channels) {
                        out[dstBase + c] = readSampleU16(srcBase + c * es).toShort()
                    }
                }
            }
        } else {
            for (x in 0 until width) {
                val srcCol = x * height
                for (y in 0 until height) {
                    out[y * width + x] = readSampleU16(dataStart + (srcCol + y) * es).toShort()
                }
            }
        }

        val bayer = if (channels == 1) bayerHint else null
        return DecodedImage(width, height, channels, out, "imagebytes", bayer)
    }

    /**
     * Direct strided ImageBytes decoder for Fast Live Preview.
     * Samples only the target preview grid directly from the column-major raw buffer,
     * skipping 94%-98% of pixels and avoiding a 16.6 MB full-frame ShortArray allocation.
     */
    fun decodeImageBytesFast(raw: ByteArray, maxDim: Int = 720, bayerHint: String? = null): DecodedImage =
        decodeImageBytesFast(raw, raw.size, maxDim, bayerHint)

    fun decodeImageBytesFast(raw: ByteArray, rawLen: Int, maxDim: Int = 720, bayerHint: String? = null): DecodedImage {
        val safeLen = min(raw.size, max(0, rawLen))
        if (safeLen < 44) throw IllegalArgumentException("ImageBytes too short ($safeLen B)")
        val buf = ByteBuffer.wrap(raw, 0, safeLen).order(ByteOrder.LITTLE_ENDIAN)
        val metaVer = buf.int
        val errNum = buf.int
        buf.int // clientTx
        buf.int // serverTx
        val dataStart = buf.int
        val imageElemType = buf.int
        val transElemType = buf.int
        val rank = buf.int
        val width = max(0, buf.int)
        val height = max(0, buf.int)
        val dim3 = max(0, buf.int)

        if (metaVer != 1) throw IllegalArgumentException("Unsupported MetadataVersion: $metaVer")
        if (errNum != 0) {
            val msg = if (dataStart in 0 until safeLen) {
                String(raw, dataStart, safeLen - dataStart, Charsets.UTF_8)
            } else ""
            throw RuntimeException("Alpaca ImageBytes error $errNum: $msg")
        }
        if (width <= 0 || height <= 0) throw IllegalArgumentException("Invalid image dimensions: ${width}x$height")
        if (dataStart < 44 || dataStart > safeLen) {
            throw IllegalArgumentException("Invalid ImageBytes DataStart: $dataStart")
        }

        val planes = if (rank == 3) max(1, dim3) else 1
        val srcChannels = if (rank == 3 && dim3 >= 3) 3 else 1
        val es = elemByteSize(transElemType)
        val expectedBytes = width.toLong() * height.toLong() * planes.toLong() * es.toLong()
        if (safeLen - dataStart < expectedBytes) {
            throw IllegalArgumentException("ImageBytes truncated: got ${safeLen - dataStart} B, expected $expectedBytes B")
        }

        val targetMax = max(160, maxDim)
        val scale = max(1, ceil(max(width, height).toDouble() / targetMax.toDouble()).toInt())
        val isBayer = srcChannels == 1 && bayerHint != null && width >= 2 && height >= 2
        val step = if (isBayer && scale >= 2) (scale and -2) else scale
        val dstW = max(1, if (isBayer) min(width / 2, width / max(1, step)) else width / max(1, step))
        val dstH = max(1, if (isBayer) min(height / 2, height / max(1, step)) else height / max(1, step))

        val isByte = transElemType == IMAGEBYTES_BYTE || imageElemType == IMAGEBYTES_BYTE
        val isInt16 = transElemType == IMAGEBYTES_INT16 || imageElemType == IMAGEBYTES_INT16
        val isFloat = transElemType == IMAGEBYTES_SINGLE || transElemType == IMAGEBYTES_DOUBLE

        fun readSampleU16(byteOffset: Int): Int {
            val v: Double = when (transElemType) {
                IMAGEBYTES_BYTE -> return (raw[byteOffset].toInt() and 0xFF) * 257
                IMAGEBYTES_INT16 -> {
                    val s = buf.getShort(byteOffset).toInt()
                    return if (s < 0) min(65535, s + 32768) else min(65535, s)
                }
                IMAGEBYTES_UINT16 -> {
                    val u = (raw[byteOffset].toInt() and 0xFF) or ((raw[byteOffset + 1].toInt() and 0xFF) shl 8)
                    return if (isByte) min(65535, u * 257) else u
                }
                IMAGEBYTES_INT32 -> buf.getInt(byteOffset).toDouble()
                IMAGEBYTES_UINT32 -> (buf.getInt(byteOffset).toLong() and 0xFFFFFFFFL).toDouble()
                IMAGEBYTES_SINGLE -> {
                    val f = buf.getFloat(byteOffset).toDouble()
                    if (!f.isFinite()) 0.0 else if (isFloat && f in 0.0..1.0) f * 65535.0 else f
                }
                IMAGEBYTES_DOUBLE -> {
                    val d = buf.getDouble(byteOffset)
                    if (!d.isFinite()) 0.0 else if (isFloat && d in 0.0..1.0) d * 65535.0 else d
                }
                IMAGEBYTES_INT64 -> buf.getLong(byteOffset).toDouble()
                IMAGEBYTES_UINT64 -> buf.getLong(byteOffset).toDouble()
                else -> 0.0
            }
            val scaled = if (isByte) v * 257.0 else if (isInt16 && v < 0) v + 32768.0 else v
            return if (!scaled.isFinite()) 0 else max(0, min(65535, scaled.roundToInt()))
        }

        if (isBayer) {
            val pat = bayerHint!!
            val out = ShortArray(dstW * dstH * 3)
            val bayerStep = if (step >= 2) step else 2
            val effW = max(1, min(dstW, (width - 2) / bayerStep + 1))
            val effH = max(1, min(dstH, (height - 2) / bayerStep + 1))
            // Map the 2x2 Bayer offsets directly from pattern
            val rDx: Int; val rDy: Int; val bDx: Int; val bDy: Int
            val g1Dx: Int; val g1Dy: Int; val g2Dx: Int; val g2Dy: Int
            when (pat) {
                "GRBG" -> { g1Dx = 0; g1Dy = 0; rDx = 1; rDy = 0; bDx = 0; bDy = 1; g2Dx = 1; g2Dy = 1 }
                "GBRG" -> { g1Dx = 0; g1Dy = 0; bDx = 1; bDy = 0; rDx = 0; rDy = 1; g2Dx = 1; g2Dy = 1 }
                "BGGR" -> { bDx = 0; bDy = 0; g1Dx = 1; g1Dy = 0; g2Dx = 0; g2Dy = 1; rDx = 1; rDy = 1 }
                else -> { rDx = 0; rDy = 0; g1Dx = 1; g1Dy = 0; g2Dx = 0; g2Dy = 1; bDx = 1; bDy = 1 }
            }
            val fastU16 = transElemType == IMAGEBYTES_UINT16 && !isByte
            for (y in 0 until effH) {
                val sy = min(height - 2, (y * bayerStep) and -2)
                val dstRow = y * effW * 3
                for (x in 0 until effW) {
                    val sx = min(width - 2, (x * bayerStep) and -2)
                    val dst = dstRow + x * 3
                    if (fastU16) {
                        val oR = dataStart + ((sx + rDx) * height + (sy + rDy)) * 2
                        val oG1 = dataStart + ((sx + g1Dx) * height + (sy + g1Dy)) * 2
                        val oG2 = dataStart + ((sx + g2Dx) * height + (sy + g2Dy)) * 2
                        val oB = dataStart + ((sx + bDx) * height + (sy + bDy)) * 2
                        val r = (raw[oR].toInt() and 0xFF) or ((raw[oR + 1].toInt() and 0xFF) shl 8)
                        val g1 = (raw[oG1].toInt() and 0xFF) or ((raw[oG1 + 1].toInt() and 0xFF) shl 8)
                        val g2 = (raw[oG2].toInt() and 0xFF) or ((raw[oG2 + 1].toInt() and 0xFF) shl 8)
                        val b = (raw[oB].toInt() and 0xFF) or ((raw[oB + 1].toInt() and 0xFF) shl 8)
                        out[dst] = r.toShort()
                        out[dst + 1] = ((g1 + g2) shr 1).toShort()
                        out[dst + 2] = b.toShort()
                    } else {
                        val r = readSampleU16(dataStart + ((sx + rDx) * height + (sy + rDy)) * es)
                        val g1 = readSampleU16(dataStart + ((sx + g1Dx) * height + (sy + g1Dy)) * es)
                        val g2 = readSampleU16(dataStart + ((sx + g2Dx) * height + (sy + g2Dy)) * es)
                        val b = readSampleU16(dataStart + ((sx + bDx) * height + (sy + bDy)) * es)
                        out[dst] = r.toShort()
                        out[dst + 1] = ((g1 + g2) shr 1).toShort()
                        out[dst + 2] = b.toShort()
                    }
                }
            }
            return DecodedImage(effW, effH, 3, out, "imagebytes_fast", null)
        }

        val out = ShortArray(dstW * dstH * srcChannels)
        if (transElemType == IMAGEBYTES_UINT16 && srcChannels == 1 && planes == 1 && !isByte) {
            for (y in 0 until dstH) {
                val sy = y * step
                val dstRow = y * dstW
                for (x in 0 until dstW) {
                    val idx = dataStart + ((x * step) * height + sy) * 2
                    out[dstRow + x] = ((raw[idx].toInt() and 0xFF) or ((raw[idx + 1].toInt() and 0xFF) shl 8)).toShort()
                }
            }
        } else if (transElemType == IMAGEBYTES_UINT16 && srcChannels == 3 && planes == 3 && !isByte) {
            for (y in 0 until dstH) {
                val sy = y * step
                val dstRow = y * dstW * 3
                for (x in 0 until dstW) {
                    val srcOff = dataStart + ((x * step) * height + sy) * 6
                    val dst = dstRow + x * 3
                    out[dst] = ((raw[srcOff].toInt() and 0xFF) or ((raw[srcOff + 1].toInt() and 0xFF) shl 8)).toShort()
                    out[dst + 1] = ((raw[srcOff + 2].toInt() and 0xFF) or ((raw[srcOff + 3].toInt() and 0xFF) shl 8)).toShort()
                    out[dst + 2] = ((raw[srcOff + 4].toInt() and 0xFF) or ((raw[srcOff + 5].toInt() and 0xFF) shl 8)).toShort()
                }
            }
        } else if (planes > 1) {
            for (y in 0 until dstH) {
                val sy = y * step
                for (x in 0 until dstW) {
                    val srcBase = dataStart + ((x * step) * height + sy) * planes * es
                    val dstBase = (y * dstW + x) * srcChannels
                    for (c in 0 until srcChannels) {
                        out[dstBase + c] = readSampleU16(srcBase + c * es).toShort()
                    }
                }
            }
        } else {
            for (y in 0 until dstH) {
                val sy = y * step
                val dstRow = y * dstW
                for (x in 0 until dstW) {
                    out[dstRow + x] = readSampleU16(dataStart + ((x * step) * height + sy) * es).toShort()
                }
            }
        }
        return DecodedImage(dstW, dstH, srcChannels, out, "imagebytes_fast", null)
    }

    fun decodeImageArrayJson(payload: JSONObject, bayerHint: String? = null): DecodedImage {
        val arr = payload.optJSONArray("Value") ?: throw IllegalArgumentException("Empty imagearray")
        val width = arr.length()
        if (width == 0) throw IllegalArgumentException("Zero-width imagearray")
        val firstCol = arr.getJSONArray(0)
        val height = firstCol.length()
        if (height == 0) throw IllegalArgumentException("Zero-height imagearray")
        val firstPx = firstCol.opt(0)

        if (firstPx is JSONArray) {
            val channels = if (firstPx.length() >= 3) 3 else 1
            val out = ShortArray(width * height * channels)
            var maxSeen = 0
            for (x in 0 until width) {
                val col = arr.getJSONArray(x)
                for (y in 0 until height) {
                    val px = col.getJSONArray(y)
                    val dst = (y * width + x) * channels
                    for (c in 0 until channels) {
                        val v = max(0, min(65535, px.optDouble(c, 0.0).roundToInt()))
                        if (v > maxSeen) maxSeen = v
                        out[dst + c] = v.toShort()
                    }
                }
            }
            if (maxSeen in 1..255) {
                for (i in out.indices) out[i] = min(65535, (out[i].toInt() and 0xFFFF) * 257).toShort()
            }
            return DecodedImage(width, height, channels, out, "imagearray_json", null)
        }

        val out = ShortArray(width * height)
        var maxSeen = 0
        for (x in 0 until width) {
            val col = arr.getJSONArray(x)
            for (y in 0 until height) {
                val v = max(0, min(65535, col.optDouble(y, 0.0).roundToInt()))
                if (v > maxSeen) maxSeen = v
                out[y * width + x] = v.toShort()
            }
        }
        if (maxSeen in 1..255) {
            for (i in out.indices) out[i] = min(65535, (out[i].toInt() and 0xFFFF) * 257).toShort()
        }
        return DecodedImage(width, height, 1, out, "imagearray_json", bayerHint)
    }

    fun computeStats(img: DecodedImage, bins: Int = 64, includeFocus: Boolean = true): ImageStats {
        val hist = IntArray(bins)
        val totalPx = img.width * img.height
        if (totalPx == 0) {
            return ImageStats(0, 0, 0.0, 0, 0, 65535, hist, 0.0, 0.25, 1.0, FocusMetric(Double.NaN, 0, 0.0, Double.NaN))
        }
        val step = max(1, totalPx / 18000)
        val samples = ArrayList<Int>(totalPx / step + 4)
        var minV = 65535
        var maxV = 0
        var sum = 0L
        val px = img.pixelsU16
        val ch = img.channels

        var i = 0
        while (i < totalPx) {
            val idx = i * ch
            val lum = if (ch == 3) {
                ((px[idx].toInt() and 0xFFFF) * 3 +
                    (px[idx + 1].toInt() and 0xFFFF) * 6 +
                    (px[idx + 2].toInt() and 0xFFFF)) / 10
            } else {
                px[idx].toInt() and 0xFFFF
            }
            samples.add(lum)
            if (lum < minV) minV = lum
            if (lum > maxV) maxV = lum
            sum += lum
            hist[min(bins - 1, (lum * bins) / 65536)]++
            i += step
        }

        samples.sort()
        val n = samples.size
        val median = samples[n / 2]
        val p02 = samples[max(0, (n * 0.02).toInt())]
        val p995 = samples[min(n - 1, (n * 0.995).toInt())]
        val mean = sum.toDouble() / n.toDouble()

        val blackPt = max(0.0, min(0.85, (p02 * 0.9) / 65535.0))
        val whitePt = max(blackPt + 0.05, min(1.0, max(p995 * 1.08, median * 2.5 + 4096.0) / 65535.0))
        val normMed = (median / 65535.0 - blackPt) / max(1e-4, whitePt - blackPt)
        val targetBg = 0.18
        val autoMid = if (normMed in 0.005..0.95) {
            max(0.05, min(0.85, (normMed * (1.0 - targetBg)) / max(1e-4, normMed + targetBg - 2.0 * normMed * targetBg)))
        } else 0.25

        val focus = if (includeFocus) measureFocusMetric(img) else null
        return ImageStats(minV, maxV, mean, median, p02, p995, hist, blackPt, autoMid, whitePt, focus)
    }

    data class QuickAutoStf(val median: Int, val autoBlack: Double, val autoMid: Double, val autoWhite: Double)

    private val quickSampleScratch = ThreadLocal.withInitial { IntArray(1024) }

    /**
     * Lightweight ~1,024-sample STF estimator with zero boxed ArrayList allocations
     * for high-FPS Alpaca live preview loops.
     */
    fun computeQuickAutoStf(img: DecodedImage): QuickAutoStf {
        val totalPx = img.width * img.height
        if (totalPx == 0) return QuickAutoStf(0, 0.0, 0.25, 1.0)
        val scratch = quickSampleScratch.get()!!
        val targetSamples = min(scratch.size, totalPx)
        val step = max(1, totalPx / targetSamples)
        val px = img.pixelsU16
        val ch = img.channels
        var n = 0
        var i = 0
        while (i < totalPx && n < scratch.size) {
            val idx = i * ch
            scratch[n++] = if (ch == 3) {
                ((px[idx].toInt() and 0xFFFF) * 3 +
                    (px[idx + 1].toInt() and 0xFFFF) * 6 +
                    (px[idx + 2].toInt() and 0xFFFF)) / 10
            } else {
                px[idx].toInt() and 0xFFFF
            }
            i += step
        }
        java.util.Arrays.sort(scratch, 0, n)
        val median = scratch[n / 2]
        val p02 = scratch[max(0, (n * 0.02).toInt())]
        val p995 = scratch[min(n - 1, (n * 0.995).toInt())]
        val blackPt = max(0.0, min(0.85, (p02 * 0.9) / 65535.0))
        val whitePt = max(blackPt + 0.05, min(1.0, max(p995 * 1.08, median * 2.5 + 4096.0) / 65535.0))
        val normMed = (median / 65535.0 - blackPt) / max(1e-4, whitePt - blackPt)
        val targetBg = 0.18
        val autoMid = if (normMed in 0.005..0.95) {
            max(0.05, min(0.85, (normMed * (1.0 - targetBg)) / max(1e-4, normMed + targetBg - 2.0 * normMed * targetBg)))
        } else 0.25
        return QuickAutoStf(median, blackPt, autoMid, whitePt)
    }

    /**
     * Measures star sharpness via median Half-Flux Diameter (HFD) over detected star centroids,
     * plus a Tenengrad gradient score fallback for extended scenes / severe defocus.
     */
    fun measureFocusMetric(img: DecodedImage): FocusMetric {
        val w = img.width
        val h = img.height
        val px = img.pixelsU16
        val ch = img.channels
        if (w < 24 || h < 24) return FocusMetric(Double.NaN, 0, 0.0, Double.NaN)

        // Work on a lightweight downsampled luminance plane (max ~640px wide) for speed & Bayer smoothing.
        val ds = max(1, ceil(w.toDouble() / 640.0).toInt())
        val dw = w / ds
        val dh = h / ds
        if (dw < 16 || dh < 16) return FocusMetric(Double.NaN, 0, 0.0, Double.NaN)

        val lum = IntArray(dw * dh)
        val isBayer = ch == 1 && img.bayerPattern != null
        for (y in 0 until dh) {
            val sy = y * ds
            val rowOff = y * dw
            for (x in 0 until dw) {
                val sx = x * ds
                lum[rowOff + x] = when {
                    ch == 3 -> {
                        val idx = (sy * w + sx) * 3
                        ((px[idx].toInt() and 0xFFFF) * 3 +
                            (px[idx + 1].toInt() and 0xFFFF) * 6 +
                            (px[idx + 2].toInt() and 0xFFFF)) / 10
                    }
                    isBayer && sx + 1 < w && sy + 1 < h -> {
                        // Drop the single hottest pixel in the 2x2 block so isolated hot pixels never smear into fake stars
                        val a = px[sy * w + sx].toInt() and 0xFFFF
                        val b = px[sy * w + sx + 1].toInt() and 0xFFFF
                        val c = px[(sy + 1) * w + sx].toInt() and 0xFFFF
                        val d = px[(sy + 1) * w + sx + 1].toInt() and 0xFFFF
                        val mx = max(max(a, b), max(c, d))
                        (a + b + c + d - mx) / 3
                    }
                    else -> px[sy * w + sx].toInt() and 0xFFFF
                }
            }
        }

        // Estimate sky background median & robust MAD noise sigma
        val bgSamples = ArrayList<Int>(2048)
        val bgStep = max(1, lum.size / 2000)
        var k = 0
        while (k < lum.size) {
            bgSamples.add(lum[k])
            k += bgStep
        }
        bgSamples.sort()
        val medBg = bgSamples[bgSamples.size / 2]
        val absDevs = IntArray(bgSamples.size) { abs(bgSamples[it] - medBg) }
        absDevs.sort()
        val mad = max(12.0, absDevs[absDevs.size / 2] * 1.4826)
        val thresh = medBg + max(mad * 5.5, 450.0)

        // Tenengrad gradient energy (fallback sharpness indicator)
        var gradSum = 0.0
        var gradCount = 0
        val gStep = max(1, dw / 160)
        var gy = 1
        while (gy < dh - 1) {
            val r = gy * dw
            var gx = 1
            while (gx < dw - 1) {
                val idx = r + gx
                val dx = (lum[idx + 1] - lum[idx - 1]).toDouble()
                val dy = (lum[idx + dw] - lum[idx - dw]).toDouble()
                gradSum += sqrt(dx * dx + dy * dy)
                gradCount++
                gx += gStep
            }
            gy += gStep
        }
        val sharpness = if (gradCount > 0) gradSum / gradCount else 0.0

        // Detect isolated bright local maxima (stars) away from image borders
        val margin = 10
        val box = 8
        data class StarPeak(val x: Int, val y: Int, val valAbove: Double)
        val peaks = ArrayList<StarPeak>(64)

        for (y in margin until dh - margin) {
            val r = y * dw
            for (x in margin until dw - margin) {
                val v = lum[r + x]
                if (v < thresh || v >= 65400) continue
                // Require local peak in 5x5 neighborhood
                var isPeak = true
                for (ny in -2..2) {
                    val nr = (y + ny) * dw
                    for (nx in -2..2) {
                        if (nx == 0 && ny == 0) continue
                        val nv = lum[nr + x + nx]
                        if (nv > v || (nv == v && (ny < 0 || (ny == 0 && nx < 0)))) {
                            isPeak = false
                            break
                        }
                    }
                    if (!isPeak) break
                }
                if (!isPeak) continue
                // Reject isolated 1-pixel hot pixels (require at least 1 elevated neighbor)
                val maxNbr = max(
                    max(lum[r + x - 1], lum[r + x + 1]),
                    max(lum[r - dw + x], lum[r + dw + x])
                )
                if (maxNbr < medBg + mad * 1.5) continue
                peaks.add(StarPeak(x, y, v - medBg.toDouble()))
            }
        }

        peaks.sortByDescending { it.valAbove }
        val hfds = ArrayList<Double>(24)
        for (p in peaks.take(30)) {
            // Flux-weighted centroid inside aperture
            var wSum = 0.0
            var wx = 0.0
            var wy = 0.0
            for (dy in -box..box) {
                val nr = (p.y + dy) * dw
                for (dx in -box..box) {
                    val f = (lum[nr + p.x + dx] - medBg).toDouble()
                    if (f > 0) {
                        wSum += f
                        wx += (p.x + dx) * f
                        wy += (p.y + dy) * f
                    }
                }
            }
            if (wSum <= 0.0) continue
            val cx = wx / wSum
            val cy = wy / wSum

            // Compute weighted radial distance (classic HFD = 2 * sum(f * r) / sum(f))
            var rFlux = 0.0
            var tFlux = 0.0
            val rLimit2 = (box * box).toDouble()
            for (dy in -box..box) {
                val nr = (p.y + dy) * dw
                for (dx in -box..box) {
                    val f = (lum[nr + p.x + dx] - medBg).toDouble()
                    if (f <= 0) continue
                    val ddx = (p.x + dx) - cx
                    val ddy = (p.y + dy) - cy
                    val d2 = ddx * ddx + ddy * ddy
                    if (d2 <= rLimit2) {
                        rFlux += f * sqrt(d2)
                        tFlux += f
                    }
                }
            }
            if (tFlux > 0) {
                val hfdPx = (2.0 * rFlux / tFlux) * ds
                if (hfdPx in 0.8..35.0) hfds.add(hfdPx)
            }
        }

        return if (hfds.isNotEmpty()) {
            hfds.sort()
            val medHfd = hfds[hfds.size / 2]
            FocusMetric(medHfd, hfds.size, sharpness, medHfd)
        } else {
            // No stars detected: lower score = sharper, so invert sharpness cleanly
            val fallbackScore = if (sharpness > 1.0) 10000.0 / sharpness else Double.NaN
            FocusMetric(Double.NaN, 0, sharpness, fallbackScore)
        }
    }

    fun mtf(x: Double, m: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        if (abs(m - 0.5) < 1e-4) return x
        return ((m - 1.0) * x) / (((2.0 * m - 1.0) * x) - m)
    }

    private val lutCache = ThreadLocal.withInitial { IntArray(65536) }
    private val lutKeyCache = ThreadLocal.withInitial { intArrayOf(-1, -1, -1) }

    fun renderArgb(
        img: DecodedImage,
        black: Double,
        mid: Double,
        white: Double,
        maxDim: Int = 1280
    ): Triple<Int, Int, IntArray> {
        val scale = max(1, ceil(max(img.width, img.height).toDouble() / maxDim.toDouble()).toInt())
        val dstW = max(1, img.width / scale)
        val dstH = max(1, img.height / scale)
        val span = max(1e-4, white - black)

        val lut = lutCache.get()!!
        val key = lutKeyCache.get()!!
        val bk = (black * 1000.0).roundToInt()
        val mk = (mid * 1000.0).roundToInt()
        val wk = (white * 1000.0).roundToInt()
        if (key[0] != bk || key[1] != mk || key[2] != wk) {
            val blackU = black * 65535.0
            val invSpanU = 1.0 / (span * 65535.0)
            val isLinear = abs(mid - 0.5) < 1e-4
            val mSub1 = mid - 1.0
            val m2Sub1 = 2.0 * mid - 1.0
            for (i in 0 until 65536) {
                val norm = (i - blackU) * invSpanU
                lut[i] = when {
                    norm <= 0.0 -> 0
                    norm >= 1.0 -> 255
                    isLinear -> max(0, min(255, (norm * 255.0 + 0.5).toInt()))
                    else -> {
                        val v = (mSub1 * norm) / (m2Sub1 * norm - mid)
                        max(0, min(255, (v * 255.0 + 0.5).toInt()))
                    }
                }
            }
            key[0] = bk; key[1] = mk; key[2] = wk
        }

        val argb = IntArray(dstW * dstH)
        val px = img.pixelsU16
        val ch = img.channels
        val w = img.width
        val h = img.height
        val pat = img.bayerPattern

        if (ch == 3) {
            for (y in 0 until dstH) {
                val sy = y * scale
                val rowOff = sy * w
                val dstRow = y * dstW
                for (x in 0 until dstW) {
                    val idx = (rowOff + x * scale) * 3
                    val r = lut[px[idx].toInt() and 0xFFFF]
                    val g = lut[px[idx + 1].toInt() and 0xFFFF]
                    val b = lut[px[idx + 2].toInt() and 0xFFFF]
                    argb[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        } else if (pat != null && w >= 2 && h >= 2) {
            // Fast 2x2 superpixel Bayer debayer for vivid color preview on real S30 Pro GRBG frames!
            for (y in 0 until dstH) {
                val sy = min(h - 2, (y * scale) and -2)
                val dstRow = y * dstW
                for (x in 0 until dstW) {
                    val sx = min(w - 2, (x * scale) and -2)
                    var rSum = 0; var rCnt = 0
                    var gSum = 0; var gCnt = 0
                    var bSum = 0; var bCnt = 0
                    for (dy in 0..1) {
                        for (dx in 0..1) {
                            val v = px[(sy + dy) * w + (sx + dx)].toInt() and 0xFFFF
                            when (bayerColorAt(pat, sx + dx, sy + dy)) {
                                0 -> { rSum += v; rCnt++ }
                                1 -> { gSum += v; gCnt++ }
                                else -> { bSum += v; bCnt++ }
                            }
                        }
                    }
                    val r = lut[if (rCnt > 0) rSum / rCnt else 0]
                    val g = lut[if (gCnt > 0) gSum / gCnt else 0]
                    val b = lut[if (bCnt > 0) bSum / bCnt else 0]
                    argb[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        } else {
            for (y in 0 until dstH) {
                val sy = y * scale
                val rowOff = sy * w
                val dstRow = y * dstW
                for (x in 0 until dstW) {
                    val v = lut[px[rowOff + x * scale].toInt() and 0xFFFF]
                    argb[dstRow + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
        }
        return Triple(dstW, dstH, argb)
    }

    private fun fitsCard(keyword: String, value: Any?, comment: String = ""): ByteArray {
        val up = keyword.uppercase()
        if (up == "END") return "END".padEnd(80, ' ').toByteArray(Charsets.US_ASCII)
        val kw = up.padEnd(8, ' ').substring(0, 8)
        val valStr = when (value) {
            is Boolean -> (if (value) "T" else "F").padStart(20, ' ')
            is Int, is Long -> value.toString().padStart(20, ' ')
            is Double, is Float -> String.format(java.util.Locale.US, "%20.8g", (value as Number).toDouble())
            else -> "'${value.toString().replace("'", "''")}'".padEnd(20, ' ')
        }
        val line = if (comment.isNotEmpty()) "$kw= $valStr / $comment" else "$kw= $valStr"
        return line.padEnd(80, ' ').substring(0, 80).toByteArray(Charsets.US_ASCII)
    }

    fun encodeFits(img: DecodedImage, headers: Map<String, Any?>): ByteArray {
        val out = ByteArrayOutputStream()
        val cards = ArrayList<ByteArray>()
        cards.add(fitsCard("SIMPLE", true, "Standard FITS format"))
        cards.add(fitsCard("BITPIX", 16, "16-bit integer with BZERO=32768"))
        if (img.channels == 3) {
            cards.add(fitsCard("NAXIS", 3, "RGB color cube"))
            cards.add(fitsCard("NAXIS1", img.width))
            cards.add(fitsCard("NAXIS2", img.height))
            cards.add(fitsCard("NAXIS3", 3))
        } else {
            cards.add(fitsCard("NAXIS", 2, if (img.bayerPattern != null) "Raw Bayer mosaic" else "2D monochrome"))
            cards.add(fitsCard("NAXIS1", img.width))
            cards.add(fitsCard("NAXIS2", img.height))
        }
        cards.add(fitsCard("BSCALE", 1))
        cards.add(fitsCard("BZERO", 32768))
        if (img.bayerPattern != null) {
            cards.add(fitsCard("BAYERPAT", img.bayerPattern, "Bayer color filter pattern"))
        }
        cards.add(fitsCard("INSTRUME", headers["instrument"] ?: "ZWO Seestar S30 Pro"))
        cards.add(fitsCard("DATE-OBS", headers["date_obs"] ?: Instant.now().toString()))
        val reserved = setOf("INSTRUMENT", "DATE_OBS", "SIMPLE", "BITPIX", "NAXIS", "NAXIS1", "NAXIS2", "NAXIS3", "BSCALE", "BZERO", "BAYERPAT", "END")
        for ((k, v) in headers) {
            val up = k.uppercase()
            if (v != null && up !in reserved) {
                cards.add(fitsCard(up.take(8), v))
            }
        }
        cards.add(fitsCard("END", null))
        var hLen = 0
        for (c in cards) {
            out.write(c)
            hLen += c.size
        }
        val hPad = (2880 - (hLen % 2880)) % 2880
        repeat(hPad) { out.write(' '.code) }

        val w = img.width
        val h = img.height
        val px = img.pixelsU16
        val rowBuf = ByteArray(w * 2)
        if (img.channels == 3) {
            for (c in 0 until 3) {
                for (y in h - 1 downTo 0) {
                    val row = y * w * 3
                    for (x in 0 until w) {
                        val s = (px[row + x * 3 + c].toInt() and 0xFFFF) - 32768
                        rowBuf[x * 2] = ((s shr 8) and 0xFF).toByte()
                        rowBuf[x * 2 + 1] = (s and 0xFF).toByte()
                    }
                    out.write(rowBuf)
                }
            }
        } else {
            for (y in h - 1 downTo 0) {
                val row = y * w
                for (x in 0 until w) {
                    val s = (px[row + x].toInt() and 0xFFFF) - 32768
                    rowBuf[x * 2] = ((s shr 8) and 0xFF).toByte()
                    rowBuf[x * 2 + 1] = (s and 0xFF).toByte()
                }
                out.write(rowBuf)
            }
        }
        val dataLen = w.toLong() * h.toLong() * img.channels.toLong() * 2L
        val dPad = ((2880L - (dataLen % 2880L)) % 2880L).toInt()
        repeat(dPad) { out.write(0) }
        return out.toByteArray()
    }
}

object FitsUtils {
    fun decodeImageBytes(raw: ByteArray, bayerHint: String? = null): DecodedImage =
        ImageMath.decodeImageBytes(raw, bayerHint)

    fun decodeImageBytesFast(raw: ByteArray, maxDim: Int = 720, bayerHint: String? = null): DecodedImage =
        ImageMath.decodeImageBytesFast(raw, maxDim, bayerHint)

    fun decodeImageBytesFast(raw: ByteArray, rawLen: Int, maxDim: Int = 720, bayerHint: String? = null): DecodedImage =
        ImageMath.decodeImageBytesFast(raw, rawLen, maxDim, bayerHint)

    fun decodeImageArrayJson(payload: JSONObject, bayerHint: String? = null): DecodedImage =
        ImageMath.decodeImageArrayJson(payload, bayerHint)

    fun computeStats(img: DecodedImage, bins: Int = 64, includeFocus: Boolean = true): ImageStats =
        ImageMath.computeStats(img, bins, includeFocus)

    fun computeQuickAutoStf(img: DecodedImage): ImageMath.QuickAutoStf =
        ImageMath.computeQuickAutoStf(img)

    fun measureFocusMetric(img: DecodedImage): FocusMetric =
        ImageMath.measureFocusMetric(img)

    fun encodePng(img: DecodedImage, black: Double, mid: Double, white: Double, maxDim: Int = 1280): ByteArray {
        val (dstW, dstH, argb) = ImageMath.renderArgb(img, black, mid, white, maxDim)
        val bmp = Bitmap.createBitmap(argb, dstW, dstH, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    fun encodeJpeg(
        img: DecodedImage,
        black: Double,
        mid: Double,
        white: Double,
        maxDim: Int = 960,
        quality: Int = 78
    ): ByteArray {
        val (dstW, dstH, argb) = ImageMath.renderArgb(img, black, mid, white, maxDim)
        val bmp = Bitmap.createBitmap(argb, dstW, dstH, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(45, 95), baos)
        bmp.recycle()
        return baos.toByteArray()
    }

    fun encodeFits(img: DecodedImage, headers: Map<String, Any?>): ByteArray =
        ImageMath.encodeFits(img, headers)
}
