package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

class ZeppImageDecoderTest {
    private fun decodePngPixels(png: ByteArray): Triple<Int, Int, IntArray> {
        assertEquals(0x89.toByte(), png[0])
        assertEquals('P'.code.toByte(), png[1])
        assertEquals('N'.code.toByte(), png[2])
        assertEquals('G'.code.toByte(), png[3])
        var pos = 8
        var w = 0
        var h = 0
        val idat = ByteArrayOutputStream()
        while (pos + 8 <= png.size) {
            val len = ByteBuffer.wrap(png, pos, 4).order(ByteOrder.BIG_ENDIAN).int
            val type = String(png, pos + 4, 4, Charsets.US_ASCII)
            val dataStart = pos + 8
            when (type) {
                "IHDR" -> {
                    w = ByteBuffer.wrap(png, dataStart, 4).order(ByteOrder.BIG_ENDIAN).int
                    h = ByteBuffer.wrap(png, dataStart + 4, 4).order(ByteOrder.BIG_ENDIAN).int
                    assertEquals(8, png[dataStart + 8].toInt() and 0xFF)
                    assertEquals(6, png[dataStart + 9].toInt() and 0xFF) // RGBA
                }
                "IDAT" -> idat.write(png, dataStart, len)
                "IEND" -> break
            }
            pos = dataStart + len + 4
        }
        val inflater = Inflater()
        val raw = try {
            inflater.setInput(idat.toByteArray())
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
        val pixels = IntArray(w * h)
        var src = 0
        var dst = 0
        for (y in 0 until h) {
            assertEquals(0, raw[src++].toInt()) // filter None
            for (x in 0 until w) {
                val r = raw[src++].toInt() and 0xFF
                val g = raw[src++].toInt() and 0xFF
                val b = raw[src++].toInt() and 0xFF
                val a = raw[src++].toInt() and 0xFF
                pixels[dst++] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Triple(w, h, pixels)
    }

    @Test
    fun `decodes TGA-P palette image (type 1) into RGBA PNG and zeroes transparent RGB`() {
        val header = ByteArray(18)
        header[1] = 1 // color map present
        header[2] = 1 // uncompressed palette
        header[5] = 3; header[6] = 0 // 3 colors
        header[7] = 32 // 32-bit BGRA palette entries
        header[12] = 2; header[13] = 0 // width 2
        header[14] = 2; header[15] = 0 // height 2
        header[16] = 8 // 8-bit indices

        val palette = byteArrayOf(
            0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), // index 0: opaque red (BGRA)
            0xFF.toByte(), 0x00, 0x00, 0xFF.toByte(), // index 1: opaque blue (BGRA)
            0x00, 0xFF.toByte(), 0x00, 0x00           // index 2: transparent green matte (BGRA)
        )
        val pixels = byteArrayOf(0, 1, 2, 0)

        val info = ZeppImageDecoder.decodeToDisplayable(header + palette + pixels)
        assertNotNull(info)
        assertEquals(2, info!!.width)
        assertEquals(2, info.height)

        val (w, h, decoded) = decodePngPixels(info.displayBytes)
        assertEquals(2, w)
        assertEquals(2, h)
        assertArrayEquals(
            intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt(), 0x00000000, 0xFFFF0000.toInt()),
            decoded
        )
    }

    @Test
    fun `decodes TGA-RLP image (type 9) with RLE run and raw packet`() {
        val header = ByteArray(18)
        header[1] = 1
        header[2] = 9 // RLE palette
        header[5] = 2; header[6] = 0
        header[7] = 32
        header[12] = 4; header[13] = 0 // width 4
        header[14] = 1; header[15] = 0 // height 1
        header[16] = 8

        val palette = byteArrayOf(
            0x00, 0xFF.toByte(), 0x00, 0xFF.toByte(), // green
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte() // white
        )
        // RLE packet: 0x81 => count 2 of index 0; RAW packet: 0x01 => 2 raw indices [1, 0]
        val rle = byteArrayOf(0x81.toByte(), 0x00, 0x01, 0x01, 0x00)

        val info = ZeppImageDecoder.decodeToDisplayable(header + palette + rle)
        assertNotNull(info)
        assertEquals(4, info!!.width)
        assertEquals(1, info.height)
        val (_, _, decoded) = decodePngPixels(info.displayBytes)
        assertArrayEquals(
            intArrayOf(0xFF00FF00.toInt(), 0xFF00FF00.toInt(), 0xFFFFFFFF.toInt(), 0xFF00FF00.toInt()),
            decoded
        )
    }

    @Test
    fun `decodes TGA-16 RGB565 and respects SOMH width crop`() {
        val id = ByteArray(46).apply {
            this[0] = 'S'.code.toByte()
            this[1] = 'O'.code.toByte()
            this[2] = 'M'.code.toByte()
            this[3] = 'H'.code.toByte()
            this[4] = 2; this[5] = 0 // crop width 4 -> 2
        }
        val header = ByteArray(18).apply {
            this[0] = id.size.toByte()
            this[1] = 0
            this[2] = 2 // truecolor
            this[12] = 4; this[13] = 0 // padded width 4
            this[14] = 1; this[15] = 0 // height 1
            this[16] = 16 // RGB565
        }
        // Pure red in RGB565 is 0xF800 -> LE [0x00, 0xF8]
        val data = byteArrayOf(0x00, 0xF8.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val info = ZeppImageDecoder.decodeToDisplayable(header + id + data)
        assertNotNull(info)
        assertEquals(2, info!!.width)
        assertEquals(1, info.height)
        val (_, _, decoded) = decodePngPixels(info.displayBytes)
        assertEquals(0xFFFF0000.toInt(), decoded[0])
    }

    @Test
    fun `passes standard PNG through untouched and rejects garbage`() {
        val png = ByteArray(24).apply {
            this[0] = 0x89.toByte(); this[1] = 0x50; this[2] = 0x4E; this[3] = 0x47
            ByteBuffer.wrap(this, 16, 8).order(ByteOrder.BIG_ENDIAN).putInt(192).putInt(490)
        }
        val info = ZeppImageDecoder.decodeToDisplayable(png)
        assertNotNull(info)
        assertEquals(192, info!!.width)
        assertEquals(490, info.height)
        assertNull(ZeppImageDecoder.decodeToDisplayable(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun `reads GIF, WebP, and JPEG with FF fill bytes dimensions`() {
        val gif = byteArrayOf(
            'G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), '8'.code.toByte(),
            '9'.code.toByte(), 'a'.code.toByte(),
            0xC0.toByte(), 0x00, // width 192 LE
            0xEA.toByte(), 0x01  // height 490 LE
        )
        val gifInfo = ZeppImageDecoder.decodeToDisplayable(gif)
        assertEquals(192, gifInfo?.width)
        assertEquals(490, gifInfo?.height)

        val vp8l = ByteArray(25).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
            "VP8L".toByteArray().copyInto(this, 12)
            this[20] = 0x2F
            // w-1 = 191 (0x00BF), h-1 = 489 (0x01E9)
            this[21] = 0xBF.toByte()
            this[22] = 0x40
            this[23] = 0x7A
            this[24] = 0x00
        }
        val webpInfo = ZeppImageDecoder.decodeToDisplayable(vp8l)
        assertEquals(192, webpInfo?.width)
        assertEquals(490, webpInfo?.height)

        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00,
            0xFF.toByte(), 0xC0.toByte(), 0x00, 0x0B, 0x08,
            0x01, 0xEA.toByte(), // height 490 BE
            0x00, 0xC0.toByte(), // width 192 BE
            0x01, 0x01, 0x11, 0x00
        )
        val jpgInfo = ZeppImageDecoder.decodeToDisplayable(jpeg)
        assertEquals(192, jpgInfo?.width)
        assertEquals(490, jpgInfo?.height)
    }
}
