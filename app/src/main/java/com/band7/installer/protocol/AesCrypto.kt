package com.band7.installer.protocol

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * AES-128-ECB/NoPadding used by Huami 2021 session handshake and chunk encryption.
 */
object AesCrypto {
    fun encryptEcbNoPadding(data: ByteArray, key: ByteArray): ByteArray {
        require(key.size == 16) { "AES key must be 16 bytes, got ${key.size}" }
        require(data.size % 16 == 0) { "AES NoPadding input must be multiple of 16 bytes, got ${data.size}" }
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun decryptEcbNoPadding(data: ByteArray, key: ByteArray): ByteArray {
        require(key.size == 16) { "AES key must be 16 bytes, got ${key.size}" }
        require(data.size % 16 == 0) { "AES NoPadding input must be multiple of 16 bytes, got ${data.size}" }
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }
}
