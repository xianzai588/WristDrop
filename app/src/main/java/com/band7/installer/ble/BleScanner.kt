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
import java.util.UUID

class BleScanner(private val context: Context) {
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val uuidXiaomiMi = ParcelUuid(UUID.fromString("0000fe95-0000-1000-8000-00805f9b34fb"))
    private val uuidHuami = ParcelUuid(HuamiConstants.UUID_SERVICE_MIBAND)

    fun isBluetoothEnabled(): Boolean = bluetoothManager?.adapter?.isEnabled == true

    /**
     * Collects devices exposed by Android Bluetooth settings:
     * bonded devices + any GATT-connected devices visible to this process.
     * Note: Android isolates active GATT connections owned by Mi Fitness / Zepp Life,
     * so we also support one-tap Xiaomi Account OAuth to fetch MAC + AuthKey directly.
     */
    @SuppressLint("MissingPermission")
    fun getBondedDevices(): List<ScannedDevice> {
        val manager = bluetoothManager ?: return emptyList()
        val adapter = manager.adapter ?: return emptyList()
        val map = LinkedHashMap<String, ScannedDevice>()

        fun add(device: android.bluetooth.BluetoothDevice, fallbackLabel: String) {
            val mac = device.address ?: return
            val name = runCatching { (device.name ?: "").trim() }.getOrDefault("")
            val isBand = isLikelyBandName(name)
            val existing = map[mac]
            if (existing == null || (existing.name == fallbackLabel && name.isNotBlank())) {
                map[mac] = ScannedDevice(
                    name = name.ifBlank { fallbackLabel },
                    mac = mac,
                    rssi = 0,
                    isLikelyBand = isBand || (existing?.isLikelyBand == true)
                )
            }
        }

        try {
            manager.getConnectedDevices(BluetoothProfile.GATT).forEach { add(it, "已连接蓝牙设备") }
            manager.getConnectedDevices(BluetoothProfile.GATT_SERVER).forEach { add(it, "已连接蓝牙设备") }
            adapter.bondedDevices.orEmpty().forEach { add(it, "已配对设备") }
        } catch (_: SecurityException) {
            return emptyList()
        }

        return map.values.sortedWith(
            compareByDescending<ScannedDevice> { it.isLikelyBand }.thenBy { it.name }
        )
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

                val hasHuamiUuid = serviceUuids.contains(uuidHuami) || serviceUuids.contains(uuidXiaomiMi)
                val hasHuamiMfg = record?.getManufacturerSpecificData(0x0157) != null ||
                    record?.getManufacturerSpecificData(0x038F) != null

                val isLikelyBand = hasHuamiUuid || hasHuamiMfg || isLikelyBandName(name)
                val displayName = name.ifBlank {
                    if (hasHuamiUuid || hasHuamiMfg) "小米/华米穿戴设备" else "附近蓝牙设备"
                }

                val existing = discovered[mac]
                if (existing == null ||
                    (existing.name == "附近蓝牙设备" && displayName != "附近蓝牙设备") ||
                    kotlin.math.abs(existing.rssi - result.rssi) >= 4
                ) {
                    discovered[mac] = ScannedDevice(
                        name = if (displayName == "附近蓝牙设备" && existing != null) existing.name else displayName,
                        mac = mac,
                        rssi = result.rssi,
                        isLikelyBand = isLikelyBand || (existing?.isLikelyBand == true)
                    )
                    val sorted = discovered.values.sortedWith(
                        compareByDescending<ScannedDevice> { it.isLikelyBand }
                            .thenByDescending { it.rssi }
                    )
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

    private fun isLikelyBandName(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("band 7") ||
            lower.contains("smart band") ||
            lower.contains("mi band") ||
            lower.contains("miband") ||
            lower.contains("xiaomi") ||
            lower.contains("amazfit") ||
            lower.contains("zepp") ||
            lower.contains("手环")
    }
}
