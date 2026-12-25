package com.band7.installer.protocol

import java.nio.ByteBuffer

data class ChunkedFrame(
    val endpoint: Short,
    val payload: ByteArray,
    val encrypted: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChunkedFrame) return false
        return endpoint == other.endpoint &&
            encrypted == other.encrypted &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = endpoint.toInt()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + encrypted.hashCode()
        return result
    }
}

/**
 * Encoder for Huami 2021 chunked BLE transport (characteristic 0016).
 */
class Huami2021ChunkedEncoder(
    initialMtu: Int = HuamiConstants.DEFAULT_MTU
) {
    @Volatile
    var mtu: Int = initialMtu
        private set

    private var writeHandle: Byte = 0
    private var encryptedSeqNr: Int = 0
    private var sessionKey: ByteArray? = null

    @Synchronized
    fun updateMtu(newMtu: Int) {
        mtu = newMtu.coerceAtLeast(HuamiConstants.DEFAULT_MTU)
    }

    @Synchronized
    fun setEncryption(initialSeqNr: Int, sharedSessionKey: ByteArray) {
        require(sharedSessionKey.size == 16) { "Session key must be 16 bytes" }
        encryptedSeqNr = initialSeqNr
        sessionKey = sharedSessionKey.copyOf()
    }

    @Synchronized
    fun clearEncryption() {
        encryptedSeqNr = 0
        sessionKey = null
    }

    @Synchronized
    fun reset() {
        writeHandle = 0
        clearEncryption()
    }

    @Synchronized
    fun encode(
        endpoint: Short,
        data: ByteArray,
        extendedFlags: Boolean = true,
        encrypt: Boolean = false
    ): List<ByteArray> {
        val currentSessionKey = sessionKey
        if (encrypt && currentSessionKey == null) {
            throw IllegalStateException("未完成认证，无法加密发送数据包")
        }

        writeHandle = (writeHandle + 1).toByte()
        val handle = writeHandle
        val plainLength = data.size

        val dataToSend: ByteArray = if (extendedFlags && encrypt) {
            val messageKey = ByteArray(16) { i ->
                (currentSessionKey!![i].toInt() xor handle.toInt()).toByte()
            }
            var paddedLength = plainLength + 8
            val overflow = paddedLength % 16
            if (overflow > 0) {
                paddedLength += 16 - overflow
            }
            val block = ByteArray(paddedLength)
            System.arraycopy(data, 0, block, 0, plainLength)
            val seqBytes = ByteUtils.uint32Le(encryptedSeqNr)
            System.arraycopy(seqBytes, 0, block, plainLength, 4)
            encryptedSeqNr++
            val checksum = ByteUtils.crc32(block, 0, plainLength + 4)
            val crcBytes = ByteUtils.uint32Le(checksum)
            System.arraycopy(crcBytes, 0, block, plainLength + 4, 4)
            AesCrypto.encryptEcbNoPadding(block, messageKey)
        } else {
            data
        }

        val maxPacket = ByteUtils.maxAttWritePayload(mtu)
        val chunks = ArrayList<ByteArray>()
        var remaining = dataToSend.size
        var offset = 0
        var count = 0
        var headerSize = if (extendedFlags) 11 else 10

        while (remaining > 0) {
            val maxPayload = (maxPacket - headerSize).coerceAtLeast(1)
            val copyBytes = minOf(remaining, maxPayload)
            val chunk = ByteArray(headerSize + copyBytes)

            var flags = 0
            if (encrypt) flags = flags or HuamiConstants.FLAG_ENCRYPTED
            if (count == 0) {
                flags = flags or HuamiConstants.FLAG_FIRST
                var idx = if (extendedFlags) 5 else 4
                val lenBytes = ByteUtils.uint32Le(plainLength)
                System.arraycopy(lenBytes, 0, chunk, idx, 4)
                idx += 4
                chunk[idx++] = (endpoint.toInt() and 0xFF).toByte()
                chunk[idx] = ((endpoint.toInt() ushr 8) and 0xFF).toByte()
            }
            if (remaining <= maxPayload) {
                flags = flags or HuamiConstants.FLAG_LAST or HuamiConstants.FLAG_NEEDS_ACK
            }

            chunk[0] = HuamiConstants.CHUNK_MAGIC
            chunk[1] = flags.toByte()
            if (extendedFlags) {
                chunk[2] = 0x00
                chunk[3] = handle
                chunk[4] = count.toByte()
            } else {
                chunk[2] = handle
                chunk[3] = count.toByte()
            }

            System.arraycopy(dataToSend, offset, chunk, headerSize, copyBytes)
            chunks.add(chunk)

            offset += copyBytes
            remaining -= copyBytes
            headerSize = if (extendedFlags) 5 else 4
            count++
        }

        return chunks
    }
}

/**
 * Decoder for Huami 2021 chunked BLE transport (characteristic 0017).
 */
class Huami2021ChunkedDecoder(
    private val extendedFlags: Boolean = true
) {
    private var currentHandle: Byte? = null
    private var currentEndpoint: Short = 0
    private var currentPlainLength: Int = 0
    private var buffer: ByteBuffer? = null
    private var sessionKey: ByteArray? = null

    var lastHandle: Byte = 0
        private set
    var lastCount: Byte = 0
        private set

    @Synchronized
    fun setSessionKey(sharedSessionKey: ByteArray) {
        require(sharedSessionKey.size == 16) { "Session key must be 16 bytes" }
        sessionKey = sharedSessionKey.copyOf()
    }

    @Synchronized
    fun clearSessionKey() {
        sessionKey = null
    }

    @Synchronized
    fun reset() {
        currentHandle = null
        currentEndpoint = 0
        currentPlainLength = 0
        buffer = null
    }

    data class DecodeResult(
        val frame: ChunkedFrame?,
        val needsAck: Boolean,
        val ackHandle: Byte,
        val ackCount: Byte,
        val endpoint: Short = 0
    )

    @Synchronized
    fun decode(data: ByteArray): DecodeResult? {
        if (data.size < 4 || data[0] != HuamiConstants.CHUNK_MAGIC) return null

        var i = 1
        val flags = data[i++].toInt() and 0xFF
        val encrypted = (flags and HuamiConstants.FLAG_ENCRYPTED) != 0
        val firstChunk = (flags and HuamiConstants.FLAG_FIRST) != 0
        val lastChunk = (flags and HuamiConstants.FLAG_LAST) != 0
        val needsAck = (flags and HuamiConstants.FLAG_NEEDS_ACK) != 0

        if (extendedFlags) {
            if (i >= data.size) return null
            i++ // extended header byte
        }
        if (i + 1 >= data.size) return null

        val handle = data[i++]
        val count = data[i++]

        if (currentHandle != null && currentHandle != handle && !firstChunk) {
            return null
        }

        lastHandle = handle
        lastCount = count

        if (firstChunk) {
            if (i + 6 > data.size) return null
            val plainLen = ByteUtils.readUint32Le(data, i)
            i += 4
            if (plainLen < 0 || plainLen > MAX_FRAME_BYTES) {
                reset()
                return null
            }
            var expectedLen = plainLen
            if (encrypted) {
                var encLen = plainLen + 8
                val overflow = encLen % 16
                if (overflow > 0) encLen += 16 - overflow
                if (encLen < 0 || encLen > MAX_FRAME_BYTES + 32) {
                    reset()
                    return null
                }
                expectedLen = encLen
            }
            currentPlainLength = plainLen
            currentEndpoint = ByteUtils.readUint16Le(data, i).toShort()
            i += 2
            buffer = ByteBuffer.allocate(expectedLen)
            currentHandle = handle
        }

        val target = buffer ?: return null
        val payloadLen = (data.size - i).coerceAtLeast(0)
        if (payloadLen > target.remaining()) {
            reset()
            return null
        }
        target.put(data, i, payloadLen)

        if (!lastChunk) {
            return DecodeResult(null, needsAck, handle, count, currentEndpoint)
        }

        var raw = target.array()
        if (encrypted) {
            val key = sessionKey
            if (key == null) {
                reset()
                return null
            }
            val messageKey = ByteArray(16) { idx ->
                (key[idx].toInt() xor handle.toInt()).toByte()
            }
            raw = try {
                val decrypted = AesCrypto.decryptEcbNoPadding(raw, messageKey)
                decrypted.copyOfRange(0, currentPlainLength.coerceAtMost(decrypted.size))
            } catch (_: Exception) {
                reset()
                return null
            }
        }

        val endpoint = currentEndpoint
        reset()
        return DecodeResult(
            frame = ChunkedFrame(endpoint, raw, encrypted),
            needsAck = needsAck,
            ackHandle = handle,
            ackCount = count,
            endpoint = endpoint
        )
    }

    companion object {
        private const val MAX_FRAME_BYTES = 1024 * 1024

        fun buildAck(handle: Byte, count: Byte): ByteArray {
            return byteArrayOf(0x03, 0x00, 0x00, handle, count)
        }
    }
}
