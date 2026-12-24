package com.band7.installer.protocol

import java.util.UUID

/**
 * Huami / Zepp OS (Xiaomi Smart Band 7) BLE GATT UUIDs, endpoints, and opcodes.
 */
object HuamiConstants {
    // Primary firmware / watchface / app transfer service
    val UUID_SERVICE_FIRMWARE: UUID =
        UUID.fromString("00001530-0000-3512-2118-0009af100700")
    val UUID_CHAR_FIRMWARE_CONTROL: UUID =
        UUID.fromString("00001531-0000-3512-2118-0009af100700")
    val UUID_CHAR_FIRMWARE_DATA: UUID =
        UUID.fromString("00001532-0000-3512-2118-0009af100700")

    // Mi Band service containing Huami 2021 chunked transfer characteristics
    val UUID_SERVICE_MIBAND: UUID =
        UUID.fromString("0000fee0-0000-1000-8000-00805f9b34fb")
    val UUID_CHAR_CHUNKED_2021_WRITE: UUID =
        UUID.fromString("00000016-0000-3512-2118-0009af100700")
    val UUID_CHAR_CHUNKED_2021_READ: UUID =
        UUID.fromString("00000017-0000-3512-2118-0009af100700")

    // Standard BLE info services
    val UUID_SERVICE_GENERIC_ACCESS: UUID =
        UUID.fromString("00001800-0000-1000-8000-00805f9b34fb")
    val UUID_CHAR_DEVICE_NAME: UUID =
        UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb")

    val UUID_SERVICE_DEVICE_INFO: UUID =
        UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    val UUID_CHAR_SERIAL_NUMBER: UUID =
        UUID.fromString("00002a25-0000-1000-8000-00805f9b34fb")
    val UUID_CHAR_SOFTWARE_REV: UUID =
        UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb")

    val UUID_SERVICE_BATTERY: UUID =
        UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val UUID_CHAR_BATTERY_LEVEL: UUID =
        UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    val UUID_CCCD: UUID =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Huami 2021 Chunked Transfer endpoints
    const val ENDPOINT_AUTH: Short = 0x0082
    const val ENDPOINT_APPS: Short = 0x00A0
    const val ENDPOINT_WATCHFACES: Short = 0x0023
    const val ENDPOINT_DISPLAY_ITEMS: Short = 0x0026

    // Zepp OS / Huami 2020+ Firmware & Package Transfer opcodes (characteristic 1531)
    const val RESPONSE_PREFIX: Byte = 0x10
    const val STATUS_SUCCESS: Byte = 0x01

    const val CMD_REQUEST_PARAMETERS: Byte = 0xD0.toByte()
    const val CMD_PREPARE_D1: Byte = 0xD1.toByte()
    const val CMD_SEND_INFO: Byte = 0xD2.toByte()
    const val CMD_START_TRANSFER: Byte = 0xD3.toByte()
    const val REPLY_UPDATE_PROGRESS: Byte = 0xD4.toByte()
    const val CMD_COMPLETE_TRANSFER: Byte = 0xD5.toByte()
    const val CMD_FINALIZE_UPDATE: Byte = 0xD6.toByte()
    const val CMD_REBOOT: Byte = 0x05

    // Transfer error codes
    const val ERR_AUTH_REQUIRED: Byte = 0x03
    const val ERR_LOW_BATTERY: Byte = 0x22
    const val ERR_FREE_SPACE: Byte = 0x47

    // Transfer mode bytes (sent as byte[1] in 0xD2)
    const val MODE_WATCHFACE_OR_MB7_APP: Byte = 0x08
    const val MODE_ZEPPOS_APP: Byte = 0xA0.toByte()
    const val MODE_FIRMWARE_UIHH: Byte = 0xFD.toByte()

    // Chunked framing constants
    const val CHUNK_MAGIC: Byte = 0x03
    const val FLAG_FIRST: Int = 0x01
    const val FLAG_LAST: Int = 0x02
    const val FLAG_NEEDS_ACK: Int = 0x04
    const val FLAG_ENCRYPTED: Int = 0x08

    const val DEFAULT_MTU = 23
    const val TARGET_MTU = 247
    const val DEFAULT_TRANSFER_CHUNK_LEN = 8192
    const val AUTH_KEY_LENGTH = 16
}
