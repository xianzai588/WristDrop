package com.band7.installer.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ZeppImageDecoderTest {
    @Test
    fun `decodes TGA-P palette image (type 1) into top-down 32-bit BMP`() {
        val header = ByteArray(18)
        header[1] = 1 // color map present
        header[2] = 1 // uncompressed palette
        header[5] = 2; header[6] = 0 // 2 colors
        header[7] = 32 // 32-bit BGRA palette entries
        header[12] = 2; header[13] = 0 // width 2
        header[14] = 2; header[15] = 0 // height 2
        header[16] = 8 // 8-bit indices

        val palette = byteArrayOf(
            0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), // index 0: opaque red (BGRA)
            0xFF.toByte(), 0x00, 0x00, 0xFF.toByte()  // index 1: opaque blue (BGRA)
        )
        val pixels = byteArrayOf(0, 1, 1, 0)

        val info = ZeppImageDecoder.decodeToDisplayable(header + palette + pixels)
        assertNotNull(info)
        assertEquals(2, info!!.width)
        assertEquals(2, info.height)
        assertEquals('B'.code.toByte(), info.displayBytes[0])
        assertEquals('M'.code.toByte(), info.displayBytes[1])

        // Check first decoded pixel in BMP (offset 70): ARGB red 0xFFFF0000
        val firstPx = ByteBuffer.wrap(info.displayBytes, 70, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(0xFFFF0000.toInt(), firstPx)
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
        val bb = ByteBuffer.wrap(info.displayBytes, 70, 16).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xFF00FF00.toInt(), bb.int)
        assertEquals(0xFF00FF00.toInt(), bb.int)
        assertEquals(0xFFFFFFFF.toInt(), bb.int)
        assertEquals(0xFF00FF00.toInt(), bb.int)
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
        val firstPx = ByteBuffer.wrap(info.displayBytes, 70, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(0xFFFF0000.toInt(), firstPx)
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
}
