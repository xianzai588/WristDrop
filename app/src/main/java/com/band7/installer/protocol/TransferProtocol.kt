package com.band7.installer.protocol

/**
 * Pure-Kotlin helpers for the Xiaomi Smart Band 7 / Zepp OS file transfer protocol
 * over characteristic 1531 (control/notify) and 1532 (data write).
 */
object TransferProtocol {

    sealed class ControlEvent {
        data class ParametersReady(val chunkLength: Int) : ControlEvent()
        data object PreparedD1 : ControlEvent()
        data object InfoAccepted : ControlEvent()
        data object TransferStarted : ControlEvent()
        data class ProgressAck(val offsetBytes: Int) : ControlEvent()
        data object TransferCompleteAck : ControlEvent()
        data object Finalized : ControlEvent()
        data object RebootAck : ControlEvent()
        data object AuthRequired : ControlEvent()
        data class Error(val opcode: Int, val status: Int, val message: String) : ControlEvent()
        data class Unknown(val rawHex: String) : ControlEvent()
    }

    enum class TransferStage(val label: String) {
        TRANSFER("传输"),
        VERIFY_D5("校验 (0xD5)"),
        FINALIZE_D6("提交安装 (0xD6)")
    }

    /**
     * Computes the per-stage notification timeout (ms) on characteristic 1531.
     * Large packages need substantially more time during CRC verification (0xD5)
     * and flash unpack/install (0xD6) on the band.
     */
    fun responseTimeoutMs(stage: TransferStage, totalSizeBytes: Int): Long {
        val sizeMb = totalSizeBytes.coerceAtLeast(0).toDouble() / (1024.0 * 1024.0)
        return when (stage) {
            TransferStage.TRANSFER -> 20_000L
            TransferStage.VERIFY_D5 -> (30_000L + (sizeMb * 5_000.0).toLong()).coerceIn(30_000L, 90_000L)
            TransferStage.FINALIZE_D6 -> (60_000L + (sizeMb * 12_000.0).toLong()).coerceIn(60_000L, 180_000L)
        }
    }

    fun buildRequestParameters(): ByteArray = byteArrayOf(HuamiConstants.CMD_REQUEST_PARAMETERS)

    fun buildPrepareD1(): ByteArray = byteArrayOf(HuamiConstants.CMD_PREPARE_D1)

    /**
     * Builds the Suiteki-style 0xD2 session probe used to check whether the band already
     * has an active authenticated session (e.g. established by Zepp Life / Mi Fitness)
     * when connecting directly by Bluetooth MAC address without an AuthKey.
     */
    fun buildSessionProbe(): ByteArray = buildFileInfo(
        modeByte = HuamiConstants.MODE_WATCHFACE_OR_MB7_APP,
        fileSize = 0x00010000,
        crc32 = 0xE3119143.toInt(),
        chunkLength = HuamiConstants.DEFAULT_TRANSFER_CHUNK_LEN
    )

    fun buildFileInfo(
        modeByte: Byte,
        fileSize: Int,
        crc32: Int,
        chunkLength: Int,
        background: Boolean = false
    ): ByteArray {
        val sizeBytes = ByteUtils.uint32Le(fileSize)
        val crcBytes = ByteUtils.uint32Le(crc32)
        val chunkBytes = ByteUtils.uint16Le(chunkLength.coerceIn(256, 65535))
        return byteArrayOf(
            HuamiConstants.CMD_SEND_INFO,
            modeByte,
            sizeBytes[0], sizeBytes[1], sizeBytes[2], sizeBytes[3],
            crcBytes[0], crcBytes[1], crcBytes[2], crcBytes[3],
            chunkBytes[0], chunkBytes[1],
            if (background) 0x01 else 0x00,
            0xFF.toByte()
        )
    }

    fun buildStartTransfer(): ByteArray = byteArrayOf(HuamiConstants.CMD_START_TRANSFER, 0x01)

    fun buildCompleteTransfer(): ByteArray = byteArrayOf(HuamiConstants.CMD_COMPLETE_TRANSFER)

    fun buildFinalize(): ByteArray = byteArrayOf(HuamiConstants.CMD_FINALIZE_UPDATE)

    fun buildReboot(): ByteArray = byteArrayOf(HuamiConstants.CMD_REBOOT)

    /**
     * Parses a notification received on characteristic 1531.
     */
    fun parseControlNotification(value: ByteArray): ControlEvent {
        if (value.size < 2 || value[0] != HuamiConstants.RESPONSE_PREFIX) {
            return ControlEvent.Unknown(ByteUtils.bytesToHex(value, spaced = true))
        }

        val opcode = value[1]
        val opcodeInt = opcode.toInt() and 0xFF

        // 0x10 0xD4 <offset: uint32 LE>
        if (opcode == HuamiConstants.REPLY_UPDATE_PROGRESS && value.size >= 6) {
            val offset = ByteUtils.readUint32Le(value, 2)
            return ControlEvent.ProgressAck(offset)
        }

        if (value.size < 3) {
            return ControlEvent.Unknown(ByteUtils.bytesToHex(value, spaced = true))
        }

        val status = value[2]
        val statusInt = status.toInt() and 0xFF

        if (status == HuamiConstants.STATUS_SUCCESS) {
            return when (opcode) {
                HuamiConstants.CMD_REQUEST_PARAMETERS -> {
                    val chunkLen = if (value.size >= 6) {
                        val parsed = ByteUtils.readUint16Le(value, 4)
                        if (parsed > 0) parsed else HuamiConstants.DEFAULT_TRANSFER_CHUNK_LEN
                    } else {
                        HuamiConstants.DEFAULT_TRANSFER_CHUNK_LEN
                    }
                    ControlEvent.ParametersReady(chunkLen)
                }

                HuamiConstants.CMD_PREPARE_D1 -> ControlEvent.PreparedD1
                HuamiConstants.CMD_SEND_INFO -> ControlEvent.InfoAccepted
                HuamiConstants.CMD_START_TRANSFER -> ControlEvent.TransferStarted
                HuamiConstants.CMD_COMPLETE_TRANSFER -> ControlEvent.TransferCompleteAck
                HuamiConstants.CMD_FINALIZE_UPDATE -> ControlEvent.Finalized
                HuamiConstants.CMD_REBOOT -> ControlEvent.RebootAck
                else -> ControlEvent.Unknown(ByteUtils.bytesToHex(value, spaced = true))
            }
        }

        // Known failure status codes
        if (opcode == HuamiConstants.CMD_SEND_INFO && status == HuamiConstants.ERR_AUTH_REQUIRED) {
            return ControlEvent.AuthRequired
        }

        val message = when {
            opcode == HuamiConstants.CMD_START_TRANSFER && status == HuamiConstants.ERR_FREE_SPACE ->
                "手环存储空间不足，请先清理部分表盘或小程序后重试 (0x47)"
            opcode == HuamiConstants.CMD_SEND_INFO && status == HuamiConstants.ERR_LOW_BATTERY ->
                "手环电量过低，请充电后再安装 (0x22)"
            status == HuamiConstants.ERR_AUTH_REQUIRED ->
                "手环要求重新进行 AuthKey 身份认证 (0x03)"
            else ->
                "手环返回错误: 指令 0x${String.format(java.util.Locale.US, "%02X", opcodeInt)}, 状态 0x${String.format(java.util.Locale.US, "%02X", statusInt)}"
        }
        return ControlEvent.Error(opcodeInt, statusInt, message)
    }

    /**
     * Picks the BLE Data Length Extension (DLE, 251-byte LL PDU) aligned write payload size
     * for characteristic 1532 to maximize throughput and avoid wasteful partial radio packets.
     * - 244 bytes = 1 full 251-byte DLE PDU (251 - 4 L2CAP - 3 ATT)
     * - 495 bytes = 2 full 251-byte DLE PDUs (502 - 4 L2CAP - 3 ATT, within 512B GATT limit)
     */
    fun optimalDataWritePayload(mtu: Int): Int {
        val maxAtt = ByteUtils.maxAttWritePayload(mtu)
        return when {
            maxAtt >= 495 -> 495
            maxAtt >= 244 -> 244
            else -> maxAtt
        }
    }

    /**
     * Slices the next batch starting at [offset] for up to [chunkLength] bytes,
     * subdivided into GATT write packets fitting within [mtu].
     */
    fun sliceWindow(
        data: ByteArray,
        offset: Int,
        chunkLength: Int,
        mtu: Int
    ): List<ByteArray> {
        if (offset >= data.size) return emptyList()
        val safeOffset = offset.coerceAtLeast(0)
        val windowEnd = minOf(data.size, safeOffset + chunkLength.coerceAtLeast(20))
        val maxPacket = optimalDataWritePayload(mtu)

        val packets = ArrayList<ByteArray>()
        var cursor = safeOffset
        while (cursor < windowEnd) {
            val end = minOf(windowEnd, cursor + maxPacket)
            packets.add(data.copyOfRange(cursor, end))
            cursor = end
        }
        return packets
    }
}
