package com.band7.installer.model

import com.band7.installer.data.CloudBandDevice
import com.band7.installer.data.LocalAppRecord
import com.band7.installer.protocol.InstallMode
import com.band7.installer.protocol.InstalledApp
import com.band7.installer.protocol.ParsedPackage

enum class ConnectionState(val label: String) {
    DISCONNECTED("未绑定连接"),
    CONNECTING("连接中..."),
    NEGOTIATING("协商参数中..."),
    AUTHENTICATING("正在验证会话..."),
    STABILIZING("正在稳定连接..."),
    READY("已连接 · 就绪"),
    INSTALLING("正在安装..."),
    ERROR("连接异常");

    val isBusyConnecting: Boolean
        get() = this == CONNECTING ||
            this == NEGOTIATING ||
            this == AUTHENTICATING ||
            this == STABILIZING
}

enum class AuthMode(val label: String) {
    NONE("未连接"),
    DIRECT_MAC("蓝牙地址直连（免密兼容）"),
    AUTH_KEY("AuthKey 完整认证")
}

data class SavedDevice(
    val name: String,
    val mac: String,
    val authKey: String = "",
    val lastUsedAt: Long = System.currentTimeMillis()
) {
    val hasAuthKey: Boolean get() = authKey.isNotBlank()
}

data class ScannedDevice(
    val name: String,
    val mac: String,
    val rssi: Int,
    val isLikelyBand: Boolean
)

data class DeviceInfo(
    val name: String? = null,
    val batteryLevel: Int? = null,
    val serialNumber: String? = null,
    val zeppOsVersion: String? = null,
    val mtu: Int = 23,
    val phy2M: Boolean = false
)

enum class BatchItemStatus {
    PENDING,
    INSTALLING,
    SUCCEEDED,
    FAILED,
    SKIPPED
}

data class InstallQueueItem(
    val id: String,
    val pkg: ParsedPackage,
    val mode: InstallMode = pkg.detectedMode,
    val status: BatchItemStatus = BatchItemStatus.PENDING,
    val errorText: String? = null
)

data class BatchUninstallTarget(
    val appIdInt: Int,
    val appIdHex: String,
    val label: String,
    val isUnknownType: Boolean = false
)

data class BatchUninstallProgress(
    val isActive: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val currentLabel: String = "",
    val summaryText: String? = null
) {
    val fraction: Float
        get() = if (totalCount > 0) (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
}

data class InstallProgress(
    val isActive: Boolean = false,
    val bytesSent: Int = 0,
    val totalBytes: Int = 0,
    val speedBytesPerSec: Float = 0f,
    val stageText: String = "",
    val isCompleted: Boolean = false,
    val errorText: String? = null,
    val batchCurrentIndex: Int = 0,
    val batchTotalCount: Int = 0,
    val batchSucceededCount: Int = 0,
    val batchFailedCount: Int = 0,
    val batchCurrentName: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0) (bytesSent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)

    val isBatch: Boolean
        get() = batchTotalCount > 1
}

enum class LogLevel { INFO, TX, RX, WARN, ERROR }

data class LogEntry(
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

data class InstallerUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val authMode: AuthMode = AuthMode.NONE,
    val activeDevice: SavedDevice? = null,
    val deviceInfo: DeviceInfo = DeviceInfo(),
    val statusMessage: String = "请先在「手环」页通过蓝牙地址或扫描连接小米手环 7",
    val savedDevices: List<SavedDevice> = emptyList(),
    val bondedDevices: List<ScannedDevice> = emptyList(),
    val scannedDevices: List<ScannedDevice> = emptyList(),
    val isScanning: Boolean = false,
    val selectedPackage: ParsedPackage? = null,
    val selectedMode: InstallMode = InstallMode.WATCHFACE_OR_MB7_BIN,
    val installQueue: List<InstallQueueItem> = emptyList(),
    val installProgress: InstallProgress = InstallProgress(),
    val installedApps: List<InstalledApp> = emptyList(),
    val localAppRecords: List<LocalAppRecord> = emptyList(),
    val currentWatchfaceIdHex: String? = null,
    val isLoadingApps: Boolean = false,
    val isUninstalling: Boolean = false,
    val batchUninstallProgress: BatchUninstallProgress = BatchUninstallProgress(),
    val appsStatusHint: String? = null,
    val requestHighMtu: Boolean = true,
    val allowStandaloneAuth: Boolean = false,
    val logs: List<LogEntry> = emptyList(),
    val missingPermissions: Boolean = false,
    val isCloudLoading: Boolean = false,
    val cloudDevices: List<CloudBandDevice> = emptyList(),
    val cloudError: String? = null
)
