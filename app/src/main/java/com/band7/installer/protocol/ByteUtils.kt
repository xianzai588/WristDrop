package com.band7.installer.protocol

import java.util.Locale
import java.util.zip.CRC32

object ByteUtils {
    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    fun bytesToHex(bytes: ByteArray, spaced: Boolean = false): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(bytes.size * if (spaced) 3 else 2)
        for (i in bytes.indices) {
            if (spaced && i > 0) sb.append(' ')
            val v = bytes[i].toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray {
        val cleaned = hex.trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace(" ", "")
            .replace(":", "")
            .replace("-", "")
        require(cleaned.isNotEmpty() && cleaned.length % 2 == 0) {
            "十六进制字符串长度必须为偶数"
        }
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(cleaned[i * 2], 16)
            val lo = Character.digit(cleaned[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "包含非法的十六进制字符" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    /**
     * Normalizes an AuthKey string into exactly 32 lowercase/uppercase hex chars (no 0x prefix),
     * or returns null if invalid.
     */
    fun normalizeAuthKey(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace(" ", "")
            .replace("-", "")
            .uppercase()
        if (cleaned.length != 32) return null
        if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return cleaned
    }

    /**
     * Parses a 16-byte AuthKey from hex input (with or without 0x prefix).
     */
    fun parseAuthKeyBytes(raw: String): ByteArray {
        val normalized = normalizeAuthKey(raw)
            ?: throw IllegalArgumentException("AuthKey 必须是 32 位十六进制字符（可选 0x 前缀）")
        return hexToBytes(normalized)
    }

    /**
     * Normalizes a BLE MAC address to AA:BB:CC:DD:EE:FF, or returns null if invalid.
     */
    fun normalizeMac(raw: String): String? {
        val cleaned = raw.trim()
            .replace(":", "")
            .replace("-", "")
            .replace(" ", "")
            .uppercase()
        if (cleaned.length != 12) return null
        if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return cleaned.chunked(2).joinToString(":")
    }

    fun uint16Le(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte()
    )

    fun uint32Le(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte()
    )

    fun readUint16Le(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun readUint32Le(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    fun crc32(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        val crc = CRC32()
        crc.update(data, offset, length)
        return crc.value.toInt()
    }

    fun maxAttWritePayload(mtu: Int): Int {
        return (mtu - 3).coerceAtLeast(20)
    }

    fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
