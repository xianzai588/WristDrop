package com.band7.installer.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

enum class InstalledType {
    APP,
    WATCHFACE,
    SYSTEM,
    UNKNOWN
}

data class InstalledApp(
    val appIdHex: String,
    val appIdInt: Int,
    val version: String? = null,
    val type: InstalledType = InstalledType.UNKNOWN,
    val fromAppsService: Boolean = false,
    val fromDisplayItems: Boolean = false,
    val fromWatchfaces: Boolean = false,
    val isCurrentWatchface: Boolean = false,
    val isBuiltInWatchface: Boolean = false,
    val displayName: String? = null,
    val customNote: String? = null,
    val description: String? = null,
    val author: String? = null,
    val kindLabel: String? = null,
    val fileName: String? = null,
    val sizeBytes: Int = 0,
    val iconPath: String? = null,
    val previewPath: String? = null,
    val installedAt: Long? = null,
    val isSystemApp: Boolean = false
)

sealed class AppsEvent {
    data class AppList(val apps: List<InstalledApp>) : AppsEvent()
    data class Deleting(val rawHex: String) : AppsEvent()
    data class DeleteAck(val status: Int, val rawHex: String) : AppsEvent()
    data object Ignored : AppsEvent()
}

/**
 * Pure-Kotlin helper for Zepp OS Apps management service (endpoint 0x00A0).
 * Verified against both Suiteki (BytesUtils.getAppBytes) and Gadgetbridge (ZeppOsAppsService):
 * endpoint 0x00A0 uses unencrypted (plaintext) chunked 2021 frames by default.
 */
object ZeppOsAppsProtocol {
    private const val CMD_APPS: Byte = 0x02
    private const val CMD_INCOMING: Byte = 0x00
    private const val CMD_OUTGOING: Byte = 0x01
    private const val CMD_APPS_LIST: Byte = 0x01
    private const val CMD_APPS_DELETE: Byte = 0x03
    private const val CMD_APPS_DELETING: Byte = 0x04

    fun buildRequestAppsList(): ByteArray {
        val buf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(CMD_APPS)
        buf.put(CMD_OUTGOING)
        buf.put(CMD_APPS_LIST)
        buf.put(0x00)
        return buf.array()
    }

    fun buildDeleteApp(appId: Int): ByteArray {
        val buf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(CMD_APPS)
        buf.put(CMD_OUTGOING)
        buf.put(CMD_APPS_DELETE)
        buf.put(0x00)
        buf.putInt(0)
        buf.putInt(0)
        buf.putInt(0)
        buf.putInt(appId)
        return buf.array()
    }

    /**
     * Parses a user-entered App ID in either hex (`0x0000672B`, `0000672B`, `672B`)
     * or decimal (`26411`). Returns null if invalid.
     */
    fun parseAppIdInput(raw: String, forceHex: Boolean = false): Int? {
        val trimmed = raw.trim().replace(" ", "")
        if (trimmed.isEmpty() || trimmed.startsWith("-")) return null
        return try {
            val parsedLong = when {
                trimmed.startsWith("0x", ignoreCase = true) -> {
                    val body = trimmed.substring(2)
                    if (body.isEmpty()) return null
                    body.toLong(16)
                }
                forceHex || trimmed.any { it in 'a'..'f' || it in 'A'..'F' } -> {
                    trimmed.toLong(16)
                }
                else -> {
                    trimmed.toLong(10)
                }
            }
            if (parsedLong !in 0L..0xFFFFFFFFL) null else parsedLong.toInt()
        } catch (_: Exception) {
            null
        }
    }

    fun parseAppsPayload(payload: ByteArray): AppsEvent {
        if (payload.size < 3 || payload[0] != CMD_APPS || payload[1] != CMD_INCOMING) {
            return AppsEvent.Ignored
        }
        return when (payload[2]) {
            CMD_APPS_LIST -> {
                val parsed = parseAppsListPayload(payload) ?: return AppsEvent.Ignored
                AppsEvent.AppList(parsed)
            }
            CMD_APPS_DELETING -> AppsEvent.Deleting(ByteUtils.bytesToHex(payload, spaced = true))
            CMD_APPS_DELETE -> {
                val status = if (payload.size > 16) payload[16].toInt() and 0xFF else 0
                AppsEvent.DeleteAck(status, ByteUtils.bytesToHex(payload, spaced = true))
            }
            else -> AppsEvent.Ignored
        }
    }

    fun parseAppsListPayload(payload: ByteArray): List<InstalledApp>? {
        if (payload.size < 16) return null
        if (payload[0] != CMD_APPS || payload[1] != CMD_INCOMING || payload[2] != CMD_APPS_LIST) {
            return null
        }
        if (payload.size == 16) return emptyList()

        var end = 16
        while (end < payload.size && payload[end] != 0.toByte()) {
            end++
        }
        val listString = String(payload, 16, end - 16, Charsets.UTF_8)
        if (listString.isBlank()) return emptyList()

        val result = ArrayList<InstalledApp>()
        for (entry in listString.split(';')) {
            if (entry.isBlank()) continue
            val parts = entry.split('-', limit = 2)
            if (parts.size != 2) continue
            val idLong = parts[0].trim().toLongOrNull(16) ?: continue
            val id = idLong.toInt()
            val idHex = String.format(Locale.US, "%08X", id)
            result.add(
                InstalledApp(
                    appIdHex = idHex,
                    appIdInt = id,
                    version = parts[1].trim(),
                    fromAppsService = true,
                    displayName = Band7SystemApps.nameFor(idHex),
                    isSystemApp = Band7SystemApps.isSystemApp(idHex)
                )
            )
        }
        return result
    }
}
