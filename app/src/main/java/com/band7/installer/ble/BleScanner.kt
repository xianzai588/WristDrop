package com.band7.installer.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.band7.installer.model.ScannedDevice
import com.band7.installer.protocol.HuamiConstants
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class BleScanner(private val context: Context) {
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val uuidHuami = ParcelUuid(HuamiConstants.UUID_SERVICE_MIBAND)

    fun isBluetoothEnabled(): Boolean = bluetoothManager?.adapter?.isEnabled == true

    /**
     * Collects ONLY likely Xiaomi Smart Band 7 / Huami band devices exposed by Android
     * Bluetooth settings (bonded + GATT-connected visible to this process).
     * Non-band Bluetooth devices (earbuds, scales, TVs, phones, etc.) are hidden.
     */
    @SuppressLint("MissingPermission")
    fun getBondedDevices(): List<ScannedDevice> {
        val manager = bluetoothManager ?: return emptyList()
        val adapter = manager.adapter ?: return emptyList()
        val map = LinkedHashMap<String, ScannedDevice>()

        fun add(device: android.bluetooth.BluetoothDevice) {
            val mac = device.address ?: return
            val name = runCatching { (device.name ?: "").trim() }.getOrDefault("")
            if (!isBand7Candidate(name = name, hasHuamiUuid = false, hasHuamiMfg = false)) return
            val existing = map[mac]
            if (existing == null || (existing.name == "小米手环 7" && name.isNotBlank())) {
                map[mac] = ScannedDevice(
                    name = name.ifBlank { "小米手环 7" },
                    mac = mac,
                    rssi = 0,
                    isLikelyBand = true
                )
            }
        }

        try {
            manager.getConnectedDevices(BluetoothProfile.GATT).forEach { add(it) }
            manager.getConnectedDevices(BluetoothProfile.GATT_SERVER).forEach { add(it) }
            adapter.bondedDevices.orEmpty().forEach { add(it) }
        } catch (_: SecurityException) {
            return emptyList()
        }

        return map.values.sortedBy { it.name }
    }

    @SuppressLint("MissingPermission")
    fun scanDevices(): Flow<List<ScannedDevice>> = callbackFlow {
        val adapter = bluetoothManager?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            close(IllegalStateException("请先开启手机蓝牙"))
            return@callbackFlow
        }

        val discovered = LinkedHashMap<String, ScannedDevice>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val mac = device.address ?: return
                val record = result.scanRecord
                val name = runCatching { (record?.deviceName ?: device.name ?: "").trim() }.getOrDefault("")
                val serviceUuids = record?.serviceUuids ?: emptyList()

                // Strictly match Huami/Band 7 identifiers only (exclude generic Xiaomi 0xFE95 / 0x038F
                // so earbuds, scales, lamps, speakers, and phones never pollute the list).
                val hasHuamiUuid = serviceUuids.contains(uuidHuami)
                val hasHuamiMfg = record?.getManufacturerSpecificData(0x0157) != null

                if (!isBand7Candidate(name = name, hasHuamiUuid = hasHuamiUuid, hasHuamiMfg = hasHuamiMfg)) {
                    return
                }

                val displayName = name.ifBlank { "小米手环 7" }
                val existing = discovered[mac]
                if (existing == null ||
                    (existing.name == "小米手环 7" && name.isNotBlank()) ||
                    kotlin.math.abs(existing.rssi - result.rssi) >= 4
                ) {
                    discovered[mac] = ScannedDevice(
                        name = if (name.isBlank() && existing != null) existing.name else displayName,
                        mac = mac,
                        rssi = result.rssi,
                        isLikelyBand = true
                    )
                    val sorted = discovered.values.sortedByDescending { it.rssi }
                    trySend(sorted)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("蓝牙扫描启动失败 (错误码: $errorCode)"))
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, callback)
        } catch (e: SecurityException) {
            close(IllegalStateException("缺少蓝牙扫描权限", e))
            return@callbackFlow
        }

        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: Exception) {
            }
        }
    }

    internal fun isBand7Candidate(
        name: String,
        hasHuamiUuid: Boolean,
        hasHuamiMfg: Boolean
    ): Boolean = Companion.isBand7Candidate(name, hasHuamiUuid, hasHuamiMfg)

    companion object {
        internal fun isBand7Candidate(
            name: String,
            hasHuamiUuid: Boolean,
            hasHuamiMfg: Boolean
        ): Boolean {
            val lower = name.trim().lowercase()
            val isRejected = EXCLUDED_KEYWORDS.any { lower.contains(it) }
            if (isRejected) return false

            val isExactBand7Name = BAND7_EXACT_KEYWORDS.any { lower.contains(it) }
            if (isExactBand7Name) return true

            val isGenericBandName = GENERIC_BAND_KEYWORDS.any { lower.contains(it) }
            return hasHuamiUuid || hasHuamiMfg || isGenericBandName
        }

        private val BAND7_EXACT_KEYWORDS = listOf(
            "band 7",
            "band7",
            "手环 7",
            "手环7",
            "m2129",
            "m2130",
            "l66"
        )
        private val GENERIC_BAND_KEYWORDS = listOf(
            "smart band",
            "mi band",
            "miband",
            "xiaomi band",
            "小米手环"
        )
        private val EXCLUDED_KEYWORDS = listOf(
            "7 pro",
            "band 8", "band 9", "band 10", "band 11", "band 12",
            "band 6", "band 5", "band 4", "band 3", "band 2",
            "handband 8", "handband 9", "handband 10",
            "手环 8", "手环8", "手环 9", "手环9", "手环 10", "手环10",
            "手环 11", "手环11", "手环 12", "手环12",
            "手环 6", "手环6", "手环 5", "手环5", "手环 4", "手环4", "手环 3", "手环3",
            "buds", "airdots", "earphone", "headphone", "speaker", "scale", "lamp",
            "watch", "phone", "pad", "tv", "router", "toothbrush", "band pro"
        )
    }
}
