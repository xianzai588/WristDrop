package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferProtocolTest {
    @Test
    fun `buildFileInfo matches exact D2 layout`() {
        val cmd = TransferProtocol.buildFileInfo(
            modeByte = HuamiConstants.MODE_WATCHFACE_OR_MB7_APP,
            fileSize = 0x00010203,
            crc32 = 0x11223344,
            chunkLength = 8192
        )
        assertArrayEquals(
            byteArrayOf(
                0xD2.toByte(),
                0x08,
                0x03, 0x02, 0x01, 0x00,
                0x44, 0x33, 0x22, 0x11,
                0x00, 0x20,
                0x00,
                0xFF.toByte()
            ),
            cmd
        )
    }

    @Test
    fun `parseControlNotification handles progress and known errors`() {
        val pEvt = TransferProtocol.parseControlNotification(
            byteArrayOf(0x10, 0xD0.toByte(), 0x01, 0x00, 0x00, 0x20)
        )
        assertEquals(TransferProtocol.ControlEvent.ParametersReady(8192), pEvt)

        val progEvt = TransferProtocol.parseControlNotification(
            byteArrayOf(0x10, 0xD4.toByte(), 0x00, 0x40, 0x00, 0x00)
        )
        assertEquals(TransferProtocol.ControlEvent.ProgressAck(16384), progEvt)

        val authEvt = TransferProtocol.parseControlNotification(
            byteArrayOf(0x10, 0xD2.toByte(), 0x03)
        )
        assertEquals(TransferProtocol.ControlEvent.AuthRequired, authEvt)

        val spaceErr = TransferProtocol.parseControlNotification(
            byteArrayOf(0x10, 0xD3.toByte(), 0x47)
        )
        assertTrue(spaceErr is TransferProtocol.ControlEvent.Error)
        assertTrue((spaceErr as TransferProtocol.ControlEvent.Error).message.contains("空间不足"))
    }

    @Test
    fun `sliceWindow respects dynamic MTU and remaining bytes`() {
        val data = ByteArray(1000) { (it and 0xFF).toByte() }
        val packets = TransferProtocol.sliceWindow(data, offset = 200, chunkLength = 500, mtu = 247)
        assertEquals(3, packets.size)
        assertEquals(244, packets[0].size)
        assertEquals(244, packets[1].size)
        assertEquals(12, packets[2].size)
        assertEquals(200.toByte(), packets[0][0])
    }

    @Test
    fun `buildSessionProbe matches Suiteki checkAuthed packet`() {
        val probe = TransferProtocol.buildSessionProbe()
        assertArrayEquals(
            byteArrayOf(-46, 8, 0, 0, 1, 0, 67, -111, 17, -29, 0, 32, 0, -1),
            probe
        )
    }

    @Test
    fun `responseTimeoutMs scales for verify and finalize stages`() {
        val smallSize = 256 * 1024
        val bigSize = 0x0055F700 // 5,633,792 bytes (~5.37 MB)
        val hugeSize = 32 * 1024 * 1024

        assertEquals(20_000L, TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.TRANSFER, bigSize))
        assertTrue(TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.VERIFY_D5, smallSize) >= 30_000L)
        assertTrue(TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.FINALIZE_D6, smallSize) >= 60_000L)
        assertTrue(TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.FINALIZE_D6, bigSize) >= 120_000L)
        assertEquals(90_000L, TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.VERIFY_D5, hugeSize))
        assertEquals(180_000L, TransferProtocol.responseTimeoutMs(TransferProtocol.TransferStage.FINALIZE_D6, hugeSize))
    }

    @Test
    fun `optimalDataWritePayload aligns to BLE DLE boundaries and GATT 512B cap`() {
        assertEquals(20, TransferProtocol.optimalDataWritePayload(23))
        assertEquals(182, TransferProtocol.optimalDataWritePayload(185))
        assertEquals(244, TransferProtocol.optimalDataWritePayload(247))
        assertEquals(244, TransferProtocol.optimalDataWritePayload(256))
        assertEquals(495, TransferProtocol.optimalDataWritePayload(512))
        assertEquals(495, TransferProtocol.optimalDataWritePayload(517))
        assertEquals(512, ByteUtils.maxAttWritePayload(517))

        val data = ByteArray(1000) { (it and 0xFF).toByte() }
        val packets517 = TransferProtocol.sliceWindow(data, offset = 0, chunkLength = 1000, mtu = 517)
        assertEquals(3, packets517.size)
        assertEquals(495, packets517[0].size)
        assertEquals(495, packets517[1].size)
        assertEquals(10, packets517[2].size)
    }
}
