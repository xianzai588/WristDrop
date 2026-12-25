package com.band7.installer.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin decoder for Zepp OS / Xiaomi Smart Band 7 image assets.
 *
 * Compiled Band 7 `.bin` watchfaces and mini-apps frequently store `.png`/`.tga` assets in
 * Zepp's proprietary TGA container (optional `SOMH` ID header + Dialog BGRA/RGB565 pixels):
 * - Type 1: uncompressed 8-bit palette (`TGA-P`)
 * - Type 9: RLE-compressed 8-bit palette (`TGA-RLP`)
 * - Type 2: uncompressed 16-bit RGB565 (`TGA-16`) or 32-bit BGRA (`TGA-32`)
 *
 * Standard PNG / JPG / WebP bytes are returned untouched.
 * Decoded Zepp TGAs are encoded as standard top-down 32-bit BMP (zero Android dependencies,
 * directly decodable by `BitmapFactory.decodeByteArray` and testable in JVM unit tests).
 */
object ZeppImageDecoder {
    private const val MAX_DIM = 1024
    private const val MAX_PIXELS = 512 * 1024

    data class ImageInfo(
        val width: Int,
        val height: Int,
        val displayBytes: ByteArray
    )

    fun isStandardImage(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        // PNG: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) return true
        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) return true
        // WebP: RIFF....WEBP
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return true
        // GIF: GIF8
        if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte()
        ) return true
        return false
    }

    /**
     * Converts standard image bytes or Zepp OS TGA bytes into displayable bytes with dimensions.
     * Returns null if unrecognized, corrupted, or exceeding safety bounds.
     */
    fun decodeToDisplayable(raw: ByteArray): ImageInfo? {
        if (raw.isEmpty()) return null
        if (isStandardImage(raw)) {
            val (w, h) = readStandardDimensions(raw)
            return ImageInfo(width = w, height = h, displayBytes = raw)
        }
        return decodeZeppTga(raw)
    }

    fun decodeZeppTga(raw: ByteArray): ImageInfo? {
        if (raw.size < 18) return null
        val idLength = raw[0].toInt() and 0xFF
        val colorMapType = raw[1].toInt() and 0xFF
        val imageType = raw[2].toInt() and 0xFF
        val paletteLength = readU16Le(raw, 5)
        val paletteEntryBits = raw[7].toInt() and 0xFF
        val rawWidth = readU16Le(raw, 12)
        val height = readU16Le(raw, 14)
        val pixelDepth = raw[16].toInt() and 0xFF

        if (rawWidth <= 0 || height <= 0 || rawWidth > MAX_DIM || height > MAX_DIM) return null
        val totalPixels = rawWidth * height
        if (totalPixels > MAX_PIXELS) return null

        val idStart = 18
        val idEnd = idStart + idLength
        if (idEnd > raw.size) return null

        // Zepp OS SOMH ID header may specify the unpadded display width
        val effectiveWidth = if (idLength >= 46 &&
            raw[idStart] == 'S'.code.toByte() &&
            raw[idStart + 1] == 'O'.code.toByte() &&
            raw[idStart + 2] == 'M'.code.toByte() &&
            raw[idStart + 3] == 'H'.code.toByte()
        ) {
            val zw = readU16Le(raw, idStart + 4)
            if (zw in 1..rawWidth) zw else rawWidth
        } else {
            rawWidth
        }

        val argbPixels = when {
            colorMapType == 1 && paletteEntryBits == 32 && imageType == 1 -> {
                decodePaletteTga(raw, idEnd, paletteLength, totalPixels, rle = false)
            }
            colorMapType == 1 && paletteEntryBits == 32 && imageType == 9 -> {
                decodePaletteTga(raw, idEnd, paletteLength, totalPixels, rle = true)
            }
            colorMapType == 0 && imageType == 2 && (pixelDepth == 16 || pixelDepth == 32) -> {
                decodeTruecolorTga(raw, idEnd, totalPixels, pixelDepth)
            }
            else -> null
        } ?: return null

        val cropped = if (effectiveWidth == rawWidth) {
            argbPixels
        } else {
            IntArray(effectiveWidth * height).also { dst ->
                for (y in 0 until height) {
                    System.arraycopy(argbPixels, y * rawWidth, dst, y * effectiveWidth, effectiveWidth)
                }
            }
        }

        return ImageInfo(
            width = effectiveWidth,
            height = height,
            displayBytes = encodeTopDownBmp32(effectiveWidth, height, cropped)
        )
    }

    private fun decodePaletteTga(
        raw: ByteArray,
        paletteOffset: Int,
        paletteLength: Int,
        totalPixels: Int,
        rle: Boolean
    ): IntArray? {
        if (paletteLength <= 0 || paletteLength > 256) return null
        val dataOffset = paletteOffset + paletteLength * 4
        if (dataOffset >= raw.size) return null

        // Dialog mode (Band 7): palette entries are BGRA
        val palette = IntArray(paletteLength) { i ->
            val p = paletteOffset + i * 4
            val b = raw[p].toInt() and 0xFF
            val g = raw[p + 1].toInt() and 0xFF
            val r = raw[p + 2].toInt() and 0xFF
            val a = raw[p + 3].toInt() and 0xFF
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        val pixels = IntArray(totalPixels)
        var out = 0
        var cursor = dataOffset

        if (!rle) {
            if (cursor + totalPixels > raw.size) return null
            while (out < totalPixels) {
                val idx = raw[cursor++].toInt() and 0xFF
                pixels[out++] = if (idx < paletteLength) palette[idx] else 0
            }
        } else {
            while (out < totalPixels && cursor < raw.size) {
                val head = raw[cursor++].toInt() and 0xFF
                val count = (head and 0x7F) + 1
                if ((head and 0x80) != 0) {
                    if (cursor >= raw.size) return null
                    val idx = raw[cursor++].toInt() and 0xFF
                    val color = if (idx < paletteLength) palette[idx] else 0
                    val end = minOf(totalPixels, out + count)
                    while (out < end) pixels[out++] = color
                } else {
                    val end = minOf(totalPixels, out + count)
                    while (out < end) {
                        if (cursor >= raw.size) return null
                        val idx = raw[cursor++].toInt() and 0xFF
                        pixels[out++] = if (idx < paletteLength) palette[idx] else 0
                    }
                }
            }
            if (out < totalPixels) return null
        }
        return pixels
    }

    private fun decodeTruecolorTga(
        raw: ByteArray,
        dataOffset: Int,
        totalPixels: Int,
        pixelDepth: Int
    ): IntArray? {
        val pixels = IntArray(totalPixels)
        var cursor = dataOffset
        if (pixelDepth == 16) {
            if (cursor + totalPixels * 2 > raw.size) return null
            for (i in 0 until totalPixels) {
                val lo = raw[cursor].toInt() and 0xFF
                val hi = raw[cursor + 1].toInt() and 0xFF
                cursor += 2
                val v = (hi shl 8) or lo
                val r = ((v and 0xF800) ushr 11) * 255 / 31
                val g = ((v and 0x07E0) ushr 5) * 255 / 63
                val b = (v and 0x001F) * 255 / 31
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        } else {
            if (cursor + totalPixels * 4 > raw.size) return null
            for (i in 0 until totalPixels) {
                val b = raw[cursor].toInt() and 0xFF
                val g = raw[cursor + 1].toInt() and 0xFF
                val r = raw[cursor + 2].toInt() and 0xFF
                val a = raw[cursor + 3].toInt() and 0xFF
                cursor += 4
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return pixels
    }

    /**
     * Encodes ARGB pixels into a top-down uncompressed 32-bit BGRA BMP (BI_BITFIELDS with alpha mask),
     * supported natively by Android `BitmapFactory`.
     */
    internal fun encodeTopDownBmp32(width: Int, height: Int, argbPixels: IntArray): ByteArray {
        val pixelBytes = width * height * 4
        val headerSize = 14 + 40 + 16 // BITMAPFILEHEADER + BITMAPINFOHEADER + RGBA bitmasks (BI_BITFIELDS)
        val buf = ByteBuffer.allocate(headerSize + pixelBytes).order(ByteOrder.LITTLE_ENDIAN)

        // BITMAPFILEHEADER
        buf.put('B'.code.toByte())
        buf.put('M'.code.toByte())
        buf.putInt(headerSize + pixelBytes)
        buf.putInt(0)
        buf.putInt(headerSize)

        // BITMAPINFOHEADER
        buf.putInt(40)
        buf.putInt(width)
        buf.putInt(-height) // negative height => top-down rows
        buf.putShort(1) // planes
        buf.putShort(32) // bpp
        buf.putInt(3) // BI_BITFIELDS
        buf.putInt(pixelBytes)
        buf.putInt(2835)
        buf.putInt(2835)
        buf.putInt(0)
        buf.putInt(0)

        // Channel masks: R, G, B, A (little-endian BGRA byte order)
        buf.putInt(0x00FF0000)
        buf.putInt(0x0000FF00)
        buf.putInt(0x000000FF)
        buf.putInt(0xFF000000.toInt())

        for (px in argbPixels) {
            buf.putInt(px) // little-endian writes B, G, R, A matching masks above
        }
        return buf.array()
    }

    private fun readStandardDimensions(raw: ByteArray): Pair<Int, Int> {
        return try {
            // PNG IHDR starts at byte 16 (big-endian width, height)
            if (raw.size >= 24 && raw[0] == 0x89.toByte() && raw[1] == 0x50.toByte()) {
                val bb = ByteBuffer.wrap(raw, 16, 8).order(ByteOrder.BIG_ENDIAN)
                return bb.int to bb.int
            }
            // JPEG SOF0/SOF2 marker scan
            if (raw.size >= 4 && raw[0] == 0xFF.toByte() && raw[1] == 0xD8.toByte()) {
                var i = 2
                while (i + 9 < raw.size) {
                    if (raw[i] != 0xFF.toByte()) break
                    val marker = raw[i + 1].toInt() and 0xFF
                    if (marker == 0xD9 || marker == 0xDA) break
                    if (marker in listOf(0xC0, 0xC1, 0xC2)) {
                        val h = ((raw[i + 5].toInt() and 0xFF) shl 8) or (raw[i + 6].toInt() and 0xFF)
                        val w = ((raw[i + 7].toInt() and 0xFF) shl 8) or (raw[i + 8].toInt() and 0xFF)
                        return w to h
                    }
                    val len = ((raw[i + 2].toInt() and 0xFF) shl 8) or (raw[i + 3].toInt() and 0xFF)
                    if (len < 2) break
                    i += 2 + len
                }
            }
            0 to 0
        } catch (_: Exception) {
            0 to 0
        }
    }

    private fun readU16Le(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }
}
