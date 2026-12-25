package com.band7.installer.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

sealed class WatchfaceEvent {
    data class WatchfaceList(val idsHex: List<String>) : WatchfaceEvent()
    data class CurrentWatchface(val idHex: String) : WatchfaceEvent()
    data class SetAck(val status: Int) : WatchfaceEvent()
    data object Ignored : WatchfaceEvent()
}

/**
 * Pure-Kotlin implementation of Zepp OS Watchface Service (endpoint 0x0023, encrypted).
 * Used to accurately separate watchfaces from mini-apps when reading 0x00A0,
 * identify the currently active watchface, and recognize built-in Band 7 watchfaces.
 */
object WatchfaceProtocol {
    const val CMD_LIST_GET: Byte = 0x05
    const val CMD_LIST_RET: Byte = 0x06
    const val CMD_SET: Byte = 0x07
    const val CMD_SET_ACK: Byte = 0x08
    const val CMD_CURRENT_GET: Byte = 0x09
    const val CMD_CURRENT_RET: Byte = 0x0A

    private val BUILT_IN_WATCHFACES: Map<String, String> = mapOf(
        "00002CF1" to "大字简约（内置）",
        "00002CF2" to "轮廓线条（内置）",
        "00002CF3" to "斜体数字（内置）",
        "00002CF4" to "流光微闪（内置）",
        "00002CF5" to "多彩指针（内置）",
        "00002CF6" to "运动大字（内置）",
        "00002CF7" to "彩条律动（内置）",
        "00002CF8" to "石墨纹理（内置）"
    )

    fun buildGetWatchfaceList(): ByteArray = byteArrayOf(CMD_LIST_GET)

    fun buildGetCurrentWatchface(): ByteArray = byteArrayOf(CMD_CURRENT_GET)

    fun buildSetWatchface(watchfaceIdInt: Int): ByteArray {
        return ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
            .put(CMD_SET)
            .putInt(watchfaceIdInt)
            .array()
    }

    fun builtInNameFor(idHex: String): String? = BUILT_IN_WATCHFACES[idHex.uppercase()]

    fun isBuiltIn(idHex: String): Boolean = BUILT_IN_WATCHFACES.containsKey(idHex.uppercase())

    fun parsePayload(payload: ByteArray): WatchfaceEvent {
        if (payload.isEmpty()) return WatchfaceEvent.Ignored
        return when (payload[0]) {
            CMD_LIST_RET -> {
                if (payload.size < 3 || payload[1] != 0x01.toByte()) return WatchfaceEvent.Ignored
                val count = payload[2].toInt() and 0xFF
                if (payload.size < 3 + count * 4) return WatchfaceEvent.Ignored
                val buf = ByteBuffer.wrap(payload, 3, count * 4).order(ByteOrder.LITTLE_ENDIAN)
                val list = ArrayList<String>(count)
                repeat(count) {
                    val code = buf.int
                    list.add(String.format(Locale.US, "%08X", code))
                }
                WatchfaceEvent.WatchfaceList(list)
            }

            CMD_CURRENT_RET -> {
                if (payload.size < 5) return WatchfaceEvent.Ignored
                val code = ByteBuffer.wrap(payload, 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
                WatchfaceEvent.CurrentWatchface(String.format(Locale.US, "%08X", code))
            }

            CMD_SET_ACK -> {
                val status = if (payload.size >= 2) payload[1].toInt() and 0xFF else 0
                WatchfaceEvent.SetAck(status)
            }

            else -> WatchfaceEvent.Ignored
        }
    }
}
