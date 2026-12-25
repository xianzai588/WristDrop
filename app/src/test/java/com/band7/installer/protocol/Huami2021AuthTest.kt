package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class Huami2021AuthTest {
    @Test
    fun `full simulated handshake succeeds and preserves masterAuthKey across re-auth`() {
        val authKeyHex = "0xA1B2C3D4E5F60718293A4B5C6D7E8F90"
        val authKeyBytes = ByteUtils.parseAuthKeyBytes(authKeyHex)
        val auth = Huami2021Auth(authKeyHex, SecureRandom("phone".toByteArray()))

        // Run handshake twice to verify the old Suiteki reAuth mutation bug is fixed
        repeat(2) { round ->
            val step1 = auth.startHandshake()
            assertEquals(52, step1.size)
            assertEquals(0x04.toByte(), step1[0])
            assertEquals(0x02.toByte(), step1[1])
            assertEquals(0x00.toByte(), step1[2])
            assertEquals(0x02.toByte(), step1[3])

            val phonePub = step1.copyOfRange(4, 52)
            val bandRng = SecureRandom("band-$round".toByteArray())
            val bandPriv = ByteArray(24).also { bandRng.nextBytes(it) }
            val bandPub = EcdhB163.generatePublicKey(bandPriv)
            val bandRandom = ByteArray(16).also { bandRng.nextBytes(it) }

            val bandShared = EcdhB163.generateSharedSecret(bandPriv, phonePub)
            val expectedSeqNr = ByteUtils.readUint32Le(bandShared, 0)
            val expectedSessionKey = ByteArray(16) { i ->
                (bandShared[i + 8].toInt() xor authKeyBytes[i].toInt()).toByte()
            }

            val bandResp1 = ByteArray(3 + 16 + 48).apply {
                this[0] = 0x10
                this[1] = 0x04
                this[2] = 0x01
                System.arraycopy(bandRandom, 0, this, 3, 16)
                System.arraycopy(bandPub, 0, this, 19, 48)
            }

            val step2Result = auth.handleAuthPayload(bandResp1)
            assertTrue(step2Result is Huami2021Auth.StepResult.SendVerify)
            val sendVerify = step2Result as Huami2021Auth.StepResult.SendVerify
            assertEquals(expectedSeqNr, sendVerify.initialSeqNr)
            assertArrayEquals(expectedSessionKey, sendVerify.sessionKey)
            assertEquals(33, sendVerify.payload.size)

            // Verify enc1 and enc2 match band's computation
            val enc1 = sendVerify.payload.copyOfRange(1, 17)
            val enc2 = sendVerify.payload.copyOfRange(17, 33)
            assertArrayEquals(AesCrypto.encryptEcbNoPadding(bandRandom, authKeyBytes), enc1)
            assertArrayEquals(AesCrypto.encryptEcbNoPadding(bandRandom, expectedSessionKey), enc2)

            val done = auth.handleAuthPayload(byteArrayOf(0x10, 0x05, 0x01))
            assertTrue(done is Huami2021Auth.StepResult.Authenticated)
        }
    }

    @Test
    fun `returns Failed instead of throwing when peer public key is not on curve`() {
        val auth = Huami2021Auth("0xA1B2C3D4E5F60718293A4B5C6D7E8F90", SecureRandom("peer".toByteArray()))
        auth.startHandshake()
        val badResp = ByteArray(3 + 16 + 48).apply {
            this[0] = 0x10
            this[1] = 0x04
            this[2] = 0x01
            for (i in 19 until size) this[i] = 0x42
        }
        val result = auth.handleAuthPayload(badResp)
        assertTrue(result is Huami2021Auth.StepResult.Failed)
    }
}
