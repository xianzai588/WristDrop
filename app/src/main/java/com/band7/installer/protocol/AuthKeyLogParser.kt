package com.band7.installer.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

data class ExtractedAuthEntry(
    val authKey: String,
    val mac: String?,
    val model: String?
)

/**
 * Extracts AuthKey / encryptKey / MAC / Model entries from BOTH:
 * - Zepp Life logs
 * - Mi Fitness (小米运动健康) plain `.log` files AND exported `.zip` log archives
 */
object AuthKeyLogParser {
    private val AUTH_KEY_PATTERNS = listOf(
        Regex("""authKey['"]?\s*[:=]\s*['"]?(?:0x)?([0-9a-fA-F]{32})['"]?""", RegexOption.IGNORE_CASE),
        Regex("""auth_key['"]?\s*[:=]\s*['"]?(?:0x)?([0-9a-fA-F]{32})['"]?""", RegexOption.IGNORE_CASE),
        Regex("""encryptKey['"]?\s*[:=]\s*['"]?(?:0x)?([0-9a-fA-F]{32})['"]?""", RegexOption.IGNORE_CASE),
        Regex("""encrypt_key['"]?\s*[:=]\s*['"]?(?:0x)?([0-9a-fA-F]{32})['"]?""", RegexOption.IGNORE_CASE),
        Regex("""secretKey['"]?\s*[:=]\s*['"]?(?:0x)?([0-9a-fA-F]{32})['"]?""", RegexOption.IGNORE_CASE)
    )

    private val MAC_PATTERN = Regex(
        """(?:macAddress|mac_address|mac)['"]?\s*[:=]\s*['"]?([0-9a-fA-F]{2}(?:[:-]?[0-9a-fA-F]{2}){5})['"]?""",
        RegexOption.IGNORE_CASE
    )

    private val MODEL_PATTERN = Regex(
        """(?:model|productName)['"]?\s*[:=]\s*['"]([^'"]+)['"]""",
        RegexOption.IGNORE_CASE
    )

    fun parse(logContent: String): List<ExtractedAuthEntry> {
        val seen = LinkedHashMap<String, ExtractedAuthEntry>()
        scanTextInto(logContent, seen)
        return seen.values.toList()
    }

    /**
     * Automatically detects whether [rawBytes] is a ZIP archive (e.g., Mi Fitness exported
     * diagnostic log zip) or plain text `.log`/`.txt`, and extracts all unique AuthKeys.
     */
    fun parseBytes(rawBytes: ByteArray): List<ExtractedAuthEntry> {
        val isZip = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() &&
            rawBytes[3] == 0x04.toByte()

        if (!isZip) {
            return parse(rawBytes.toString(Charsets.UTF_8))
        }

        val seen = LinkedHashMap<String, ExtractedAuthEntry>()
        ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.lowercase()
                    if (name.endsWith(".log") || name.endsWith(".txt") || name.endsWith(".json") || !name.contains('.')) {
                        val content = readLimited(zis, 12 * 1024 * 1024).toString(Charsets.UTF_8)
                        scanTextInto(content, seen)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return seen.values.toList()
    }

    private fun scanTextInto(logContent: String, seen: LinkedHashMap<String, ExtractedAuthEntry>) {
        for (line in logContent.lineSequence()) {
            var foundKey: String? = null
            for (pattern in AUTH_KEY_PATTERNS) {
                val m = pattern.find(line)
                if (m != null) {
                    foundKey = m.groupValues[1].uppercase()
                    break
                }
            }
            if (foundKey == null) continue

            val foundMac = MAC_PATTERN.find(line)?.groupValues?.get(1)?.let {
                ByteUtils.normalizeMac(it)
            }
            val foundModel = MODEL_PATTERN.find(line)?.groupValues?.get(1)?.trim()

            val existing = seen[foundKey]
            if (existing == null) {
                seen[foundKey] = ExtractedAuthEntry(
                    authKey = foundKey,
                    mac = foundMac,
                    model = foundModel
                )
            } else {
                val updatedMac = existing.mac ?: foundMac
                val updatedModel = existing.model ?: foundModel
                seen[foundKey] = existing.copy(mac = updatedMac, model = updatedModel)
            }
        }
    }

    private fun readLimited(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = zis.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }
}
