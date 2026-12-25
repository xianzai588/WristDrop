package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Huami2021CodecTest {
    @Test
    fun `plaintext multi-chunk roundtrip at MTU 23`() {
        val encoder = Huami2021ChunkedEncoder(initialMtu = 23)
        val decoder = Huami2021ChunkedDecoder(extendedFlags = true)

        val payload = ByteArray(52) { (it * 7 + 3).toByte() }
        val chunks = encoder.encode(HuamiConstants.ENDPOINT_AUTH, payload, extendedFlags = true, encrypt = false)
        assertTrue("52 bytes at MTU 23 must split into multiple chunks", chunks.size > 1)
        assertTrue("Every chunk must fit in ATT payload (20 bytes)", chunks.all { it.size <= 20 })

        var frame: ChunkedFrame? = null
        for ((idx, chunk) in chunks.withIndex()) {
            val res = decoder.decode(chunk)
            assertNotNull(res)
            assertEquals(HuamiConstants.ENDPOINT_AUTH, res!!.endpoint)
            if (idx < chunks.lastIndex) {
                assertEquals(false, res.needsAck)
            } else {
                assertEquals(true, res.needsAck)
                frame = res.frame
            }
        }
        assertNotNull(frame)
        assertEquals(HuamiConstants.ENDPOINT_AUTH, frame!!.endpoint)
        assertEquals(false, frame.encrypted)
        assertArrayEquals(payload, frame.payload)
    }

    @Test
    fun `encrypted chunk roundtrip at MTU 247`() {
        val sessionKey = ByteUtils.hexToBytes("00112233445566778899AABBCCDDEEFF")
        val encoder = Huami2021ChunkedEncoder(initialMtu = 247)
        val decoder = Huami2021ChunkedDecoder(extendedFlags = true)
        encoder.setEncryption(initialSeqNr = 12345, sharedSessionKey = sessionKey)
        decoder.setSessionKey(sessionKey)

        val payload = ByteArray(16) { it.toByte() }
        val chunks = encoder.encode(HuamiConstants.ENDPOINT_APPS, payload, extendedFlags = true, encrypt = true)
        assertEquals(1, chunks.size)

        val res = decoder.decode(chunks.first())
        assertNotNull(res?.frame)
        assertEquals(HuamiConstants.ENDPOINT_APPS, res!!.endpoint)
        assertEquals(HuamiConstants.ENDPOINT_APPS, res.frame!!.endpoint)
        assertEquals(true, res.frame!!.encrypted)
        assertArrayEquals(payload, res.frame!!.payload)
    }

    @Test
    fun `rejects malformed oversized or negative frame length without crashing`() {
        val decoder = Huami2021ChunkedDecoder(extendedFlags = true)
        val oversized = byteArrayOf(
            HuamiConstants.CHUNK_MAGIC,
            (HuamiConstants.FLAG_FIRST or HuamiConstants.FLAG_LAST).toByte(),
            0x00, 0x01, 0x00,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F, // 2 GB plainLen
            0x82.toByte(), 0x00
        )
        assertEquals(null, decoder.decode(oversized))

        val negative = byteArrayOf(
            HuamiConstants.CHUNK_MAGIC,
            (HuamiConstants.FLAG_FIRST or HuamiConstants.FLAG_LAST).toByte(),
            0x00, 0x02, 0x00,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), // -1 signed Int
            0x82.toByte(), 0x00
        )
        assertEquals(null, decoder.decode(negative))
    }
}
