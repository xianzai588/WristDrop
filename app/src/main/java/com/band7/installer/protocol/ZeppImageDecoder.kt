package com.band7.installer.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure-Kotlin decoder for Zepp OS / Xiaomi Smart Band 7 image assets.
 *
 * Compiled Band 7 `.bin` watchfaces and mini-apps frequently store `.png`/`.tga` assets in
 * Zepp's proprietary TGA container (optional `SOMH` ID header + Dialog BGRA/RGB565 pixels):
 * - Type 1: uncompressed 8-bit palette (`TGA-P`)
 * - Type 9: RLE-compressed 8-bit palette (`TGA-RLP`)
 * - Type 2: uncompressed 16-bit RGB565 (`TGA-16`) or 32-bit BGRA (`TGA-32`)
 *
 * Standard PNG / JPG / WebP / GIF bytes are returned untouched.
 * Note: `isMostlyBlank` is computed here for decoded Zepp TGAs (pure Kotlin); Android UI
 * layers also run `isBitmapMostlyBlank()` after `BitmapFactory` decodes standard images.
 * Decoded Zepp TGAs are encoded as standard 32-bit RGBA PNG (zero Android dependencies,
 * preserves full alpha transparency across all Android `BitmapFactory`/Skia versions and
 * avoids alpha loss from 40-byte `BITMAPINFOHEADER` + `BI_BITFIELDS` BMP32).
 */
object ZeppImageDecoder {
    private const val MAX_DIM = 1024
    private const val MAX_PIXELS = 512 * 1024

    data class ImageInfo(
        val width: Int,
        val height: Int,
        val displayBytes: ByteArray,
        val isMostlyBlank: Boolean = false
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
            displayBytes = encodeRgbaPng(effectiveWidth, height, cropped),
            isMostlyBlank = isPixelsMostlyBlank(cropped)
        )
    }

    /**
     * Returns true when almost every sampled pixel is fully transparent or pure black
     * (typical of AOD masks, blank overlay layers, or empty app backgrounds).
     */
    private fun isPixelsMostlyBlank(argbPixels: IntArray): Boolean {
        if (argbPixels.isEmpty()) return true
        val step = (argbPixels.size / 400).coerceAtLeast(1)
        var sampled = 0
        var visible = 0
        var i = 0
        while (i < argbPixels.size) {
            val px = argbPixels[i]
            val a = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sampled++
            if (a > 24 && (r > 12 || g > 12 || b > 12)) {
                visible++
            }
            i += step
        }
        return sampled > 0 && visible * 100 / sampled < 3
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
     * Encodes ARGB pixels into a standard lossless 32-bit RGBA PNG (color type 6, 8-bit/channel).
     * RGB channels of fully transparent pixels (`alpha == 0`) are zeroed so hidden matte colors
     * (e.g. chroma-key green) never bleed during filtering and compression stays compact.
     */
    internal fun encodeRgbaPng(width: Int, height: Int, argbPixels: IntArray): ByteArray {
        val raw = ByteArray(height * (1 + width * 4))
        var dst = 0
        var src = 0
        for (y in 0 until height) {
            raw[dst++] = 0 // filter type: None
            for (x in 0 until width) {
                val px = argbPixels[src++]
                val a = (px ushr 24) and 0xFF
                if (a == 0) {
                    dst += 4 // leave R,G,B,A as 0
                } else {
                    raw[dst++] = ((px ushr 16) and 0xFF).toByte() // R
                    raw[dst++] = ((px ushr 8) and 0xFF).toByte()  // G
                    raw[dst++] = (px and 0xFF).toByte()           // B
                    raw[dst++] = a.toByte()                       // A
                }
            }
        }

        val idat = zlibCompress(raw)
        val ihdr = ByteBuffer.allocate(13).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(width)
            putInt(height)
            put(8) // bit depth
            put(6) // color type: RGBA
            put(0) // compression method: deflate
            put(0) // filter method
            put(0) // interlace: none
        }.array()

        val out = ByteArrayOutputStream(8 + (12 + ihdr.size) + (12 + idat.size) + 12)
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        writePngChunk(out, byteArrayOf('I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte()), ihdr)
        writePngChunk(out, byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), 'A'.code.toByte(), 'T'.code.toByte()), idat)
        writePngChunk(out, byteArrayOf('I'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'D'.code.toByte()), ByteArray(0))
        return out.toByteArray()
    }

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(minOf(input.size, 64 * 1024).coerceAtLeast(64))
            val buf = ByteArray(8192)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                if (count > 0) out.write(buf, 0, count)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: ByteArray, data: ByteArray) {
        val len = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(data.size).array()
        val crc = CRC32().apply {
            update(type)
            if (data.isNotEmpty()) update(data)
        }.value.toInt()
        val crcBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(crc).array()
        out.write(len)
        out.write(type)
        if (data.isNotEmpty()) out.write(data)
        out.write(crcBytes)
    }

    private fun readStandardDimensions(raw: ByteArray): Pair<Int, Int> {
        return try {
            // PNG IHDR starts at byte 16 (big-endian width, height)
            if (raw.size >= 24 && raw[0] == 0x89.toByte() && raw[1] == 0x50.toByte()) {
                val bb = ByteBuffer.wrap(raw, 16, 8).order(ByteOrder.BIG_ENDIAN)
                return bb.int to bb.int
            }
            // GIF logical screen descriptor (little-endian width, height at bytes 6..9)
            if (raw.size >= 10 &&
                raw[0] == 'G'.code.toByte() && raw[1] == 'I'.code.toByte() &&
                raw[2] == 'F'.code.toByte() && raw[3] == '8'.code.toByte()
            ) {
                return readU16Le(raw, 6) to readU16Le(raw, 8)
            }
            // WebP (VP8X / VP8L / VP8 )
            if (raw.size >= 20 &&
                raw[0] == 'R'.code.toByte() && raw[1] == 'I'.code.toByte() &&
                raw[2] == 'F'.code.toByte() && raw[3] == 'F'.code.toByte() &&
                raw[8] == 'W'.code.toByte() && raw[9] == 'E'.code.toByte() &&
                raw[10] == 'B'.code.toByte() && raw[11] == 'P'.code.toByte()
            ) {
                val chunk = String(raw, 12, 4, Charsets.US_ASCII)
                when (chunk) {
                    "VP8X" -> if (raw.size >= 30) {
                        val w = 1 + ((raw[24].toInt() and 0xFF) or
                            ((raw[25].toInt() and 0xFF) shl 8) or
                            ((raw[26].toInt() and 0xFF) shl 16))
                        val h = 1 + ((raw[27].toInt() and 0xFF) or
                            ((raw[28].toInt() and 0xFF) shl 8) or
                            ((raw[29].toInt() and 0xFF) shl 16))
                        return w to h
                    }
                    "VP8L" -> if (raw.size >= 25 && raw[20] == 0x2F.toByte()) {
                        val b1 = raw[21].toInt() and 0xFF
                        val b2 = raw[22].toInt() and 0xFF
                        val b3 = raw[23].toInt() and 0xFF
                        val b4 = raw[24].toInt() and 0xFF
                        val w = 1 + (b1 or ((b2 and 0x3F) shl 8))
                        val h = 1 + (((b2 and 0xC0) ushr 6) or (b3 shl 2) or ((b4 and 0x0F) shl 10))
                        return w to h
                    }
                    "VP8 " -> if (raw.size >= 30 &&
                        raw[23] == 0x9D.toByte() && raw[24] == 0x01.toByte() && raw[25] == 0x2A.toByte()
                    ) {
                        val w = readU16Le(raw, 26) and 0x3FFF
                        val h = readU16Le(raw, 28) and 0x3FFF
                        return w to h
                    }
                }
            }
            // JPEG SOF0/SOF1/SOF2 marker scan (skipping 0xFF fill bytes & standalone markers)
            if (raw.size >= 4 && raw[0] == 0xFF.toByte() && raw[1] == 0xD8.toByte()) {
                var i = 2
                while (i + 1 < raw.size) {
                    if (raw[i] != 0xFF.toByte()) break
                    while (i < raw.size && raw[i] == 0xFF.toByte()) i++
                    if (i >= raw.size) break
                    val marker = raw[i].toInt() and 0xFF
                    if (marker == 0xD9 || marker == 0xDA) break
                    if (marker == 0x01 || marker in 0xD0..0xD8) {
                        i++
                        continue
                    }
                    if (i + 2 >= raw.size) break
                    val len = ((raw[i + 1].toInt() and 0xFF) shl 8) or (raw[i + 2].toInt() and 0xFF)
                    if (len < 2 || i + 1 + len > raw.size) break
                    if (marker == 0xC0 || marker == 0xC1 || marker == 0xC2) {
                        if (i + 7 >= raw.size) break
                        val h = ((raw[i + 4].toInt() and 0xFF) shl 8) or (raw[i + 5].toInt() and 0xFF)
                        val w = ((raw[i + 6].toInt() and 0xFF) shl 8) or (raw[i + 7].toInt() and 0xFF)
                        return w to h
                    }
                    i += 1 + len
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
