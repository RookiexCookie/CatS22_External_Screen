package com.android.s22present.mochi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Decoded QBIT / Dasai Mochi .qgif animation.
 *
 * Verified binary layout (SeanChangX/QBIT spec, checked against bundled gifs):
 * - [0]                uint8       frameCount
 * - [1..2]             uint16 LE   width  (e.g. 128)
 * - [3..4]             uint16 LE   height (e.g. 64)
 * - [5..5+2*N-1]       uint16 LE[] per-frame delays in milliseconds
 * - [5+2*N..EOF]       uint8[]     1-bit row-major MSB-first monochrome frames
 *                                  (bit 0 = lit foreground pixel, bit 1 = dark background)
 */
data class QgifAnimation(
    val width: Int,
    val height: Int,
    val frameDelaysMs: IntArray,
    val frames: List<ByteArray>,
    val invertPolarity: Boolean = false
) {
    val frameCount: Int get() = frames.size
    val rowBytes: Int get() = (width + 7) / 8

    /**
     * Renders a frame into the provided reusable ARGB_8888 bitmap + pixel buffer.
     */
    fun renderFrame(
        frameIndex: Int,
        bitmap: Bitmap,
        pixelBuffer: IntArray,
        litColor: Int = Color.WHITE,
        bgColor: Int = Color.BLACK
    ) {
        if (frames.isEmpty()) return
        val safeIndex = ((frameIndex % frames.size) + frames.size) % frames.size
        val data = frames[safeIndex]
        val w = width
        val h = height
        val stride = rowBytes
        val litWhenZero = !invertPolarity

        var outIdx = 0
        for (y in 0 until h) {
            val rowOffset = y * stride
            for (bx in 0 until stride) {
                val byteVal = data[rowOffset + bx].toInt() and 0xFF
                val pxBase = outIdx
                val remaining = (w - (bx shl 3)).coerceAtMost(8)
                // Fast-path uniform bytes (most Mochi frames are ~85% pure background)
                if (byteVal == 0xFF) {
                    val fillColor = if (litWhenZero) bgColor else litColor
                    for (k in 0 until remaining) pixelBuffer[pxBase + k] = fillColor
                } else if (byteVal == 0x00) {
                    val fillColor = if (litWhenZero) litColor else bgColor
                    for (k in 0 until remaining) pixelBuffer[pxBase + k] = fillColor
                } else {
                    for (k in 0 until remaining) {
                        val bit = (byteVal ushr (7 - k)) and 1
                        val isLit = if (litWhenZero) (bit == 0) else (bit == 1)
                        pixelBuffer[pxBase + k] = if (isLit) litColor else bgColor
                    }
                }
                outIdx += remaining
            }
        }
        bitmap.setPixels(pixelBuffer, 0, w, 0, 0, w, h)
    }

    fun getDelayMs(frameIndex: Int): Long {
        if (frameDelaysMs.isEmpty()) return 40L
        val safeIndex = ((frameIndex % frameDelaysMs.size) + frameDelaysMs.size) % frameDelaysMs.size
        return frameDelaysMs[safeIndex].coerceIn(16, 2000).toLong()
    }
}

object QgifDecoder {

    const val ASSETS_DIR = "mochi"
    private val cache = ConcurrentHashMap<String, QgifAnimation>()
    @Volatile private var cachedAssetList: List<String>? = null

    fun decode(bytes: ByteArray): QgifAnimation? {
        if (bytes.size < 5) return null
        val frameCount = bytes[0].toInt() and 0xFF
        val width = readUInt16LE(bytes, 1)
        val height = readUInt16LE(bytes, 3)

        if (frameCount <= 0 || width <= 0 || height <= 0 || width > 512 || height > 512) {
            return null
        }

        val headerSize = 5 + frameCount * 2
        if (bytes.size < headerSize) return null

        val delays = IntArray(frameCount)
        for (i in 0 until frameCount) {
            delays[i] = readUInt16LE(bytes, 5 + i * 2)
        }

        val rowBytes = (width + 7) / 8
        val frameSize = rowBytes * height
        val expectedSize = headerSize + frameCount * frameSize
        if (bytes.size < expectedSize) return null

        val frames = ArrayList<ByteArray>(frameCount)
        var offset = headerSize
        for (i in 0 until frameCount) {
            frames.add(bytes.copyOfRange(offset, offset + frameSize))
            offset += frameSize
        }

        // Auto-detect polarity from frame 0: standard QBIT files have mostly 1s (background)
        // and sparse 0s (lit eyes/shapes). If a file has mostly 0s, invert it automatically.
        var oneBits = 0
        val sample = frames[0]
        for (b in sample) {
            oneBits += Integer.bitCount(b.toInt() and 0xFF)
        }
        val totalBits = sample.size * 8
        val invertPolarity = oneBits < totalBits / 2

        return QgifAnimation(
            width = width,
            height = height,
            frameDelaysMs = delays,
            frames = frames,
            invertPolarity = invertPolarity
        )
    }

    fun decode(stream: InputStream): QgifAnimation? {
        return try {
            decode(stream.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    fun loadFromAsset(context: Context, fileName: String): QgifAnimation? {
        cache[fileName]?.let { return it }
        // First check persistently imported/downloaded .qgif files
        val importedFile = java.io.File(context.filesDir, "mochi_imported/$fileName")
        if (importedFile.exists()) {
            return try {
                decode(importedFile.readBytes())?.also { cache[fileName] = it }
            } catch (_: Exception) {
                null
            }
        }
        // Fallback to bundled starter .qgif assets
        return try {
            context.assets.open("$ASSETS_DIR/$fileName").use { input ->
                decode(input)?.also { cache[fileName] = it }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun removeFromCache(fileName: String) {
        cache.remove(fileName)
    }

    fun listBundledQgifs(context: Context): List<String> {
        cachedAssetList?.let { return it }
        return try {
            (context.assets.list(ASSETS_DIR)
                ?.filter { it.endsWith(".qgif", ignoreCase = true) }
                ?.sortedBy { it.lowercase() }
                ?: emptyList())
                .also { cachedAssetList = it }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun displayNameFor(fileName: String): String {
        return fileName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .split(' ')
            .joinToString(" ") { word ->
                if (word.isEmpty()) word else word.replaceFirstChar { it.uppercase() }
            }
    }

    fun clearCache() {
        cache.clear()
    }

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }
}
