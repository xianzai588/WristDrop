package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class EcdhB163Test {
    @Test
    fun `public keys and shared secrets match between phone and band`() {
        val rng = SecureRandom("band7-test-seed".toByteArray())
        val phonePriv = ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { rng.nextBytes(it) }
        val bandPriv = ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { rng.nextBytes(it) }

        val phonePub = EcdhB163.generatePublicKey(phonePriv)
        val bandPub = EcdhB163.generatePublicKey(bandPriv)

        val phoneShared = EcdhB163.generateSharedSecret(phonePriv, bandPub)
        val bandShared = EcdhB163.generateSharedSecret(bandPriv, phonePub)

        assertArrayEquals("ECDH shared secrets must match symmetrically", phoneShared, bandShared)
        assertFalse("Shared secret should not be all zeros", phoneShared.all { it == 0.toByte() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects invalid point not on curve`() {
        val rng = SecureRandom("invalid-point".toByteArray())
        val priv = ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { rng.nextBytes(it) }
        val badPub = ByteArray(EcdhB163.PUBLIC_KEY_SIZE) { 0x42 }
        EcdhB163.generateSharedSecret(priv, badPub)
    }

    @Test
    fun `repeated random keypairs all yield matching shared secrets`() {
        val rng = SecureRandom()
        repeat(10) {
            val a = ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { rng.nextBytes(it) }
            val b = ByteArray(EcdhB163.PRIVATE_KEY_SIZE).also { rng.nextBytes(it) }
            val pubA = EcdhB163.generatePublicKey(a)
            val pubB = EcdhB163.generatePublicKey(b)
            assertArrayEquals(
                EcdhB163.generateSharedSecret(a, pubB),
                EcdhB163.generateSharedSecret(b, pubA)
            )
            assertTrue(pubA.size == 48 && pubB.size == 48)
        }
    }
}
