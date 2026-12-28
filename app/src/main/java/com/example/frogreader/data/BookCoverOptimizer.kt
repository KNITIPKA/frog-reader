package com.example.frogreader.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Normalizes imported book cover bytes into a compact display image for `filesDir/covers/`.
 *
 * Raw covers embedded in EPUB/FB2/MOBI files can be multi-megabyte print scans while library tiles
 * render at a few hundred pixels wide. Downscaling to a bounded 900×1350 frame and encoding to WebP
 * cuts cover storage by 10–50× and speeds up library scrolling without touching the original book
 * file. SVG, animated GIF, already-small images, and undecodable inputs pass through untouched.
 */
internal object BookCoverOptimizer {

    const val MAX_WIDTH_PX = 900
    const val MAX_HEIGHT_PX = 1350
    const val SKIP_REENCODE_BELOW_BYTES = 64 * 1024
    private const val WEBP_QUALITY = 84
    private const val MAX_DECODED_PIXELS = 16_000_000L

    internal data class EncodedImage(
        val bytes: ByteArray,
        val resized: Boolean,
    )

    fun optimize(bytes: ByteArray): ByteArray = optimizeWith(bytes, ::transcodeAndroid)

    internal fun optimizeWith(
        bytes: ByteArray,
        transcode: (ByteArray) -> EncodedImage?,
    ): ByteArray {
        if (bytes.isEmpty() || isAnimatedGif(bytes) || looksLikeSvg(bytes)) return bytes
        val encoded = runCatching { transcode(bytes) }.getOrNull() ?: return bytes
        if (encoded.bytes.isEmpty()) return bytes
        if (!encoded.resized && encoded.bytes.size >= bytes.size) return bytes
        return encoded.bytes
    }

    internal fun targetDimensions(
        width: Int,
        height: Int,
        maxWidth: Int = MAX_WIDTH_PX,
        maxHeight: Int = MAX_HEIGHT_PX,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return width to height
        if (width <= maxWidth && height <= maxHeight) return width to height
        val scale = minOf(maxWidth.toFloat() / width, maxHeight.toFloat() / height)
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    internal fun isAnimatedGif(bytes: ByteArray): Boolean =
        bytes.size >= 6 &&
            bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()

    internal fun looksLikeSvg(bytes: ByteArray): Boolean {
        val sampleLen = minOf(bytes.size, 512)
        val prefix = String(bytes, 0, sampleLen, Charsets.ISO_8859_1)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return prefix.startsWith("<svg", ignoreCase = true) ||
            (prefix.startsWith("<?xml", ignoreCase = true) && prefix.contains("<svg", ignoreCase = true))
    }

    /**
     * Returns `true` when [bytes] starts with a WebP container whose encoded frame already fits
     * within [MAX_WIDTH_PX] × [MAX_HEIGHT_PX].
     */
    internal fun isAlreadyBoundedWebp(bytes: ByteArray): Boolean {
        if (bytes.size < 30) return false
        if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
            bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte() ||
            bytes[8] != 'W'.code.toByte() || bytes[9] != 'E'.code.toByte() ||
            bytes[10] != 'B'.code.toByte() || bytes[11] != 'P'.code.toByte()
        ) return false
        val chunk = String(bytes, 12, 4, Charsets.ISO_8859_1)
        val dims: Pair<Int, Int>? = when (chunk) {
            "VP8 " -> {
                if (bytes[23] == 0x9d.toByte() && bytes[24] == 0x01.toByte() && bytes[25] == 0x2a.toByte()) {
                    val w = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)) and 0x3FFF
                    val h = ((bytes[28].toInt() and 0xFF) or ((bytes[29].toInt() and 0xFF) shl 8)) and 0x3FFF
                    w to h
                } else null
            }
            "VP8L" -> {
                if (bytes[20] == 0x2f.toByte()) {
                    val bits = (bytes[21].toInt() and 0xFF) or
                        ((bytes[22].toInt() and 0xFF) shl 8) or
                        ((bytes[23].toInt() and 0xFF) shl 16) or
                        ((bytes[24].toInt() and 0xFF) shl 24)
                    val w = (bits and 0x3FFF) + 1
                    val h = ((bits ushr 14) and 0x3FFF) + 1
                    w to h
                } else null
            }
            "VP8X" -> {
                val w = 1 + ((bytes[24].toInt() and 0xFF) or
                    ((bytes[25].toInt() and 0xFF) shl 8) or
                    ((bytes[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((bytes[27].toInt() and 0xFF) or
                    ((bytes[28].toInt() and 0xFF) shl 8) or
                    ((bytes[29].toInt() and 0xFF) shl 16))
                w to h
            }
            else -> null
        }
        return dims != null && dims.first in 1..MAX_WIDTH_PX && dims.second in 1..MAX_HEIGHT_PX
    }

    private fun transcodeAndroid(bytes: ByteArray): EncodedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        val needsResize = srcW > MAX_WIDTH_PX || srcH > MAX_HEIGHT_PX
        if (!needsResize && bytes.size <= SKIP_REENCODE_BELOW_BYTES) return null

        var sampleSize = 1
        while (srcW / (sampleSize * 2) >= MAX_WIDTH_PX && srcH / (sampleSize * 2) >= MAX_HEIGHT_PX) {
            sampleSize *= 2
        }
        // A picture a few hundred points wide and a hundred thousand tall passes the test above.
        while (srcW.toLong() / sampleSize * (srcH / sampleSize) > MAX_DECODED_PIXELS) sampleSize *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions) ?: return null
        var scaled: Bitmap? = null
        return try {
            val (targetW, targetH) = targetDimensions(decoded.width, decoded.height)
            val outputBitmap = if (targetW < decoded.width || targetH < decoded.height) {
                decoded.scale(targetW, targetH, filter = true).also { scaled = it }
            } else {
                decoded
            }
            val output = ByteArrayOutputStream(minOf(bytes.size, 64 * 1024))
            val ok = outputBitmap.compress(webpCompressFormat(), WEBP_QUALITY, output)
            if (!ok || output.size() == 0) null else EncodedImage(output.toByteArray(), resized = needsResize)
        } finally {
            scaled?.takeIf { it !== decoded }?.recycle()
            decoded.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun webpCompressFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
}
