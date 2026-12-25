package com.band7.installer.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.DeviceInfo
import com.band7.installer.model.LogLevel
import com.band7.installer.protocol.AppsEvent
import com.band7.installer.protocol.ByteUtils
import com.band7.installer.protocol.ChunkedFrame
import com.band7.installer.protocol.DisplayItemsProtocol
import com.band7.installer.protocol.Huami2021Auth
import com.band7.installer.protocol.Huami2021ChunkedDecoder
import com.band7.installer.protocol.Huami2021ChunkedEncoder
import com.band7.installer.protocol.HuamiConstants
import com.band7.installer.protocol.InstallMode
import com.band7.installer.protocol.InstalledApp
import com.band7.installer.protocol.ParsedPackage
import com.band7.installer.protocol.TransferProtocol
import com.band7.installer.protocol.WatchfaceEvent
import com.band7.installer.protocol.WatchfaceProtocol
import com.band7.installer.protocol.ZeppOsAppsProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Native Android BLE client for Xiaomi Smart Band 7 (Huami 2021 + Zepp OS transfer protocol).
 * Replaces Suiteki's unmaintained FastBLE wrapper with serialized coroutine-based GATT ops,
 * proper MTU negotiation, immutable master AuthKey re-auth, and offset-driven 0xD0..0xD6 streaming.
 */
@SuppressLint("MissingPermission")
class BleClient(
    private val context: Context,
    private val onStateChanged: (ConnectionState, String) -> Unit,
    private val onDeviceInfoChanged: (DeviceInfo) -> Unit,
    private val onLog: (LogLevel, String, String) -> Unit,
    private val onAuthModeChanged: (AuthMode) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gattMutex = Mutex()

    private val encoder = Huami2021ChunkedEncoder(HuamiConstants.DEFAULT_MTU)
    private val decoder = Huami2021ChunkedDecoder(extendedFlags = true)

    private var gatt: BluetoothGatt? = null
    private var auth: Huami2021Auth? = null
    private var currentMtu: Int = HuamiConstants.DEFAULT_MTU
    private var currentInfo = DeviceInfo()

    private var charAuthWrite: BluetoothGattCharacteristic? = null
    private var charAuthNotify: BluetoothGattCharacteristic? = null
    private var charFwControl: BluetoothGattCharacteristic? = null
    private var charFwData: BluetoothGattCharacteristic? = null

    private var connectDeferred: CompletableDeferred<Unit>? = null
    private var servicesDeferred: CompletableDeferred<Unit>? = null
    private var mtuDeferred: CompletableDeferred<Int>? = null
    private var writeDeferred: CompletableDeferred<Int>? = null
    private var descriptorDeferred: CompletableDeferred<Int>? = null
    private var readDeferred: CompletableDeferred<ByteArray?>? = null

    private var authResultDeferred: CompletableDeferred<Result<Unit>>? = null
    private var fwControlChannel: Channel<ByteArray>? = null
    private var appsListDeferred: CompletableDeferred<List<InstalledApp>>? = null
    private var displayItemsDeferred: CompletableDeferred<List<InstalledApp>>? = null
    private var watchfaceListDeferred: CompletableDeferred<List<String>>? = null
    private var currentWatchfaceDeferred: CompletableDeferred<String?>? = null
    private var deleteAckDeferred: CompletableDeferred<AppsEvent.DeleteAck>? = null

    @Volatile
    private var appsServiceEncrypted: Boolean = false

    @Volatile
    private var authNotifyEnabled: Boolean = false

    @Volatile
    private var watchfaceSetPending: Boolean = false

    @Volatile
    private var isAuthenticated: Boolean = false

    @Volatile
    private var currentAuthMode: AuthMode = AuthMode.NONE

    @Volatile
    private var currentAllowStandaloneAuth: Boolean = false

    private fun updateAuthMode(mode: AuthMode) {
        currentAuthMode = mode
        onAuthModeChanged(mode)
    }

    private fun is0017EndpointActive(endpoint: Short): Boolean = when (endpoint) {
        HuamiConstants.ENDPOINT_AUTH -> authResultDeferred != null
        HuamiConstants.ENDPOINT_APPS -> appsListDeferred != null || deleteAckDeferred != null
        HuamiConstants.ENDPOINT_WATCHFACES ->
            watchfaceListDeferred != null || currentWatchfaceDeferred != null || watchfaceSetPending
        HuamiConstants.ENDPOINT_DISPLAY_ITEMS -> displayItemsDeferred != null
        else -> false
    }

    @Volatile
    private var cancelInstallRequested: Boolean = false

    fun getCurrentAuthMode(): AuthMode = currentAuthMode

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    onLog(LogLevel.INFO, "GATT", "已建立连接 (status=$status)")
                    connectDeferred?.complete(Unit)
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    onLog(LogLevel.WARN, "GATT", "连接已断开 (status=$status)")
                    isAuthenticated = false
                    authNotifyEnabled = false
                    watchfaceSetPending = false
                    updateAuthMode(AuthMode.NONE)
                    encoder.reset()
                    decoder.reset()
                    val ex = IllegalStateException("手环连接已断开 (status=$status)")
                    connectDeferred?.completeExceptionally(ex)
                    servicesDeferred?.completeExceptionally(ex)
                    mtuDeferred?.complete(currentMtu)
                    writeDeferred?.completeExceptionally(ex)
                    descriptorDeferred?.completeExceptionally(ex)
                    readDeferred?.complete(null)
                    authResultDeferred?.complete(Result.failure(ex))
                    fwControlChannel?.close(ex)
                    appsListDeferred?.completeExceptionally(ex)
                    displayItemsDeferred?.completeExceptionally(ex)
                    watchfaceListDeferred?.completeExceptionally(ex)
                    currentWatchfaceDeferred?.completeExceptionally(ex)
                    deleteAckDeferred?.completeExceptionally(ex)
                    onStateChanged(ConnectionState.DISCONNECTED, "连接已断开 (status=$status)")
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                onLog(LogLevel.INFO, "GATT", "服务发现完成 (${g.services.size} 个服务)")
                servicesDeferred?.complete(Unit)
            } else {
                servicesDeferred?.completeExceptionally(IllegalStateException("服务发现失败 (status=$status)"))
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (g !== gatt) return
            onLog(LogLevel.INFO, "MTU", "MTU 协商结果: $mtu (status=$status)")
            val resolved = if (status == BluetoothGatt.GATT_SUCCESS) mtu else HuamiConstants.DEFAULT_MTU
            currentMtu = resolved
            encoder.updateMtu(resolved)
            mtuDeferred?.complete(resolved)
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (g !== gatt) return
            writeDeferred?.complete(status)
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (g !== gatt) return
            descriptorDeferred?.complete(status)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (g !== gatt) return
            @Suppress("DEPRECATION")
            val value = if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null
            readDeferred?.complete(value)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (g !== gatt) return
            readDeferred?.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (g !== gatt) return
            @Suppress("DEPRECATION")
            handleNotification(characteristic.uuid, characteristic.value ?: return)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (g !== gatt) return
            handleNotification(characteristic.uuid, value)
        }
    }

    private fun handleNotification(uuid: UUID, raw: ByteArray) {
        when (uuid) {
            HuamiConstants.UUID_CHAR_CHUNKED_2021_READ -> {
                val decoded = decoder.decode(raw) ?: return
                if (!is0017EndpointActive(decoded.endpoint)) {
                    decoder.reset()
                    return
                }
                onLog(LogLevel.RX, "0017", ByteUtils.bytesToHex(raw, spaced = true))
                if (decoded.needsAck) {
                    val ack = Huami2021ChunkedDecoder.buildAck(decoded.ackHandle, decoded.ackCount)
                    scope.launch {
                        runCatching { writeAuthRaw(ack) }
                    }
                }
                decoded.frame?.let { handleChunkedFrame(it) }
            }

            HuamiConstants.UUID_CHAR_FIRMWARE_CONTROL -> {
                onLog(LogLevel.RX, "1531", ByteUtils.bytesToHex(raw, spaced = true))
                fwControlChannel?.trySend(raw.copyOf())
            }
        }
    }

    private fun handleChunkedFrame(frame: ChunkedFrame) {
        when (frame.endpoint) {
            HuamiConstants.ENDPOINT_AUTH -> {
                val authMachine = auth ?: return
                when (val result = authMachine.handleAuthPayload(frame.payload)) {
                    is Huami2021Auth.StepResult.SendVerify -> {
                        onLog(LogLevel.INFO, "AUTH", "已计算会话密钥，发送验证响应...")
                        encoder.setEncryption(result.initialSeqNr, result.sessionKey)
                        decoder.setSessionKey(result.sessionKey)
                        scope.launch {
                            runCatching {
                                sendChunked(HuamiConstants.ENDPOINT_AUTH, result.payload, encrypt = false)
                            }.onFailure { err ->
                                authResultDeferred?.complete(Result.failure(err))
                            }
                        }
                    }

                    is Huami2021Auth.StepResult.Authenticated -> {
                        isAuthenticated = true
                        onLog(LogLevel.INFO, "AUTH", "AuthKey 身份认证成功！")
                        authResultDeferred?.complete(Result.success(Unit))
                    }

                    is Huami2021Auth.StepResult.Failed -> {
                        isAuthenticated = false
                        onLog(LogLevel.ERROR, "AUTH", result.reason)
                        authResultDeferred?.complete(Result.failure(IllegalStateException(result.reason)))
                    }

                    Huami2021Auth.StepResult.Ignored -> Unit
                }
            }

            HuamiConstants.ENDPOINT_APPS -> {
                appsServiceEncrypted = frame.encrypted
                when (val evt = ZeppOsAppsProtocol.parseAppsPayload(frame.payload)) {
                    is AppsEvent.AppList -> {
                        onLog(LogLevel.INFO, "APPS", "0x00A0 返回 ${evt.apps.size} 个应用 (enc=${frame.encrypted})")
                        appsListDeferred?.complete(evt.apps)
                    }
                    is AppsEvent.Deleting -> {
                        onLog(LogLevel.INFO, "APPS", "手环正在卸载: ${evt.rawHex}")
                    }
                    is AppsEvent.DeleteAck -> {
                        onLog(LogLevel.INFO, "APPS", "手环卸载回执 (status=${evt.status}): ${evt.rawHex}")
                        deleteAckDeferred?.complete(evt)
                    }
                    AppsEvent.Ignored -> Unit
                }
            }

            HuamiConstants.ENDPOINT_DISPLAY_ITEMS -> {
                val items = DisplayItemsProtocol.parseDisplayItemsPayload(frame.payload)
                if (items != null) {
                    val thirdParty = items.count { !it.isSystemApp }
                    onLog(LogLevel.INFO, "DISP", "0x0026 返回 ${items.size} 项（其中疑似第三方 $thirdParty 项）")
                    displayItemsDeferred?.complete(items)
                }
            }

            HuamiConstants.ENDPOINT_WATCHFACES -> {
                val rawHex = ByteUtils.bytesToHex(frame.payload, spaced = true)
                when (val evt = WatchfaceProtocol.parsePayload(frame.payload)) {
                    is WatchfaceEvent.WatchfaceList -> {
                        onLog(LogLevel.INFO, "WF", "0x0023 返回 ${evt.idsHex.size} 个已装表盘 (enc=${frame.encrypted})")
                        watchfaceListDeferred?.complete(evt.idsHex)
                    }
                    is WatchfaceEvent.CurrentWatchface -> {
                        onLog(LogLevel.INFO, "WF", "当前表盘: 0x${evt.idHex}")
                        currentWatchfaceDeferred?.complete(evt.idHex)
                    }
                    is WatchfaceEvent.SetAck -> {
                        watchfaceSetPending = false
                        onLog(LogLevel.INFO, "WF", "切换表盘回执: status=${evt.status}")
                    }
                    WatchfaceEvent.Ignored -> {
                        onLog(LogLevel.WARN, "WF", "0x0023 收到未识别响应 (enc=${frame.encrypted}): $rawHex")
                    }
                }
            }
        }
    }

    suspend fun connectAndAuth(
        mac: String,
        authKeyHex: String?,
        requestHighMtu: Boolean,
        allowStandaloneAuth: Boolean = false
    ): Result<Pair<DeviceInfo, AuthMode>> {
        disconnect()
        return runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: error("系统不支持蓝牙服务")
            val adapter = manager.adapter ?: error("无法获取蓝牙适配器")
            if (!adapter.isEnabled) error("请先打开手机蓝牙")

            val normalizedMac = ByteUtils.normalizeMac(mac) ?: error("MAC 地址格式无效: $mac")
            val device = adapter.getRemoteDevice(normalizedMac)
            val cleanKey = authKeyHex?.trim().orEmpty()

            auth = if (cleanKey.isNotEmpty()) Huami2021Auth(cleanKey) else null
            currentAllowStandaloneAuth = allowStandaloneAuth
            updateAuthMode(AuthMode.NONE)
            authNotifyEnabled = false
            watchfaceSetPending = false
            currentMtu = HuamiConstants.DEFAULT_MTU
            currentInfo = DeviceInfo(mtu = currentMtu)
            encoder.reset()
            encoder.updateMtu(currentMtu)
            decoder.reset()
            decoder.clearSessionKey()

            onStateChanged(ConnectionState.CONNECTING, "正在通过蓝牙地址直连 $normalizedMac ...")
            onLog(LogLevel.INFO, "BLE", "开始直连 $normalizedMac (AuthKey=${if (cleanKey.isNotEmpty()) "已提供" else "免密兼容模式"})")

            val connD = CompletableDeferred<Unit>()
            connectDeferred = connD
            gatt = device.connectGatt(context, false, gattCallback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
            withTimeout(15_000) { connD.await() }

            onStateChanged(ConnectionState.NEGOTIATING, "正在发现 GATT 服务...")
            val svcD = CompletableDeferred<Unit>()
            servicesDeferred = svcD
            val g = gatt ?: error("GATT 未初始化")
            if (!g.discoverServices()) error("启动服务发现失败")
            withTimeout(12_000) { svcD.await() }

            // Cache required characteristics
            val mibandSvc = g.getService(HuamiConstants.UUID_SERVICE_MIBAND)
            charAuthWrite = mibandSvc?.getCharacteristic(HuamiConstants.UUID_CHAR_CHUNKED_2021_WRITE)
            charAuthNotify = mibandSvc?.getCharacteristic(HuamiConstants.UUID_CHAR_CHUNKED_2021_READ)

            val fwSvc = g.getService(HuamiConstants.UUID_SERVICE_FIRMWARE)
                ?: error("未找到固件/表盘传输服务 (1530)，请确认目标为小米手环 7")
            charFwControl = fwSvc.getCharacteristic(HuamiConstants.UUID_CHAR_FIRMWARE_CONTROL)
                ?: error("未找到传输控制特征 (1531)")
            charFwData = fwSvc.getCharacteristic(HuamiConstants.UUID_CHAR_FIRMWARE_DATA)
                ?: error("未找到传输数据特征 (1532)")

            // Request high MTU first for fast authentication and file transfer
            if (requestHighMtu) {
                onStateChanged(ConnectionState.NEGOTIATING, "正在协商高 MTU (${HuamiConstants.TARGET_MTU})...")
                val mD = CompletableDeferred<Int>()
                mtuDeferred = mD
                if (g.requestMtu(HuamiConstants.TARGET_MTU)) {
                    currentMtu = withTimeoutOrNull(4_000) { mD.await() } ?: HuamiConstants.DEFAULT_MTU
                }
            }
            currentInfo = currentInfo.copy(mtu = currentMtu)
            onDeviceInfoChanged(currentInfo)

            // Subscribe to 1531 first. Avoid touching 0017 unless we actually need it,
            // so we don't interfere with an active Mi Fitness / Zepp Life session.
            setNotify(charFwControl!!, true)
            delay(120)

            // Coexistence-first: always probe whether the band already has an active
            // authenticated session (established by Mi Fitness / Zepp Life).
            // Never silently run 0x0082 ECDH on a shared BLE ACL link, because that
            // overwrites the official app's session key and breaks its settings & XiaoAI.
            onStateChanged(ConnectionState.AUTHENTICATING, "正在连接手环...")
            var probeOk = probeExistingSession()
            if (!probeOk) {
                delay(400)
                probeOk = probeExistingSession()
            }
            if (probeOk) {
                isAuthenticated = true
                updateAuthMode(AuthMode.DIRECT_MAC)
                onLog(LogLevel.INFO, "AUTH", "已复用官方 App 的已认证会话（共存模式），不影响官方设置与小爱同学")
            } else if (allowStandaloneAuth && auth != null) {
                if (charAuthWrite == null || charAuthNotify == null) {
                    error("未找到 2021 认证特征 (0016/0017)")
                }
                onLog(LogLevel.WARN, "AUTH", "已开启独立模式，正在执行 AuthKey 认证（若官方 App 后台仍在连接，断开后需开关一次蓝牙）")
                performAuthInternal()
            } else {
                error("未检测到官方 App 连接手环。请先打开「小米运动健康」或「Zepp Life」确认手环已连接，再回来点「连接」")
            }

            // Read basic device metadata (non-fatal if any field fails)
            readDeviceInfo()

            val readyMsg = if (currentAuthMode == AuthMode.AUTH_KEY) {
                "已连接（独立模式）"
            } else {
                "已连接 · 不影响官方设置和小爱"
            }
            onStateChanged(ConnectionState.READY, readyMsg)
            currentInfo to currentAuthMode
        }.onFailure { err ->
            onLog(LogLevel.ERROR, "CONN", err.message ?: "连接失败")
            onStateChanged(ConnectionState.ERROR, err.message ?: "连接失败")
            disconnectInternal()
        }
    }

    private suspend fun probeExistingSession(): Boolean {
        val control = charFwControl ?: return false
        val ch = Channel<ByteArray>(Channel.BUFFERED)
        fwControlChannel = ch
        return try {
            val probe = TransferProtocol.buildSessionProbe()
            onLog(LogLevel.TX, "1531", "D2 探测会话: ${ByteUtils.bytesToHex(probe, spaced = true)}")
            writeCharacteristic(control, probe, withResponse = true)
            val resp = withTimeoutOrNull(4_500) { ch.receive() } ?: return false
            when (val evt = TransferProtocol.parseControlNotification(resp)) {
                TransferProtocol.ControlEvent.InfoAccepted -> true
                TransferProtocol.ControlEvent.AuthRequired -> false
                is TransferProtocol.ControlEvent.Error -> false
                else -> false
            }
        } catch (_: Exception) {
            false
        } finally {
            fwControlChannel = null
        }
    }

    private suspend fun ensureAuthNotifyEnabled() {
        val ch = charAuthNotify ?: return
        if (authNotifyEnabled) return
        setNotify(ch, true)
        authNotifyEnabled = true
        delay(80)
    }

    private suspend fun performAuthInternal() {
        val authMachine = auth ?: error("未配置 AuthKey")
        ensureAuthNotifyEnabled()
        onStateChanged(ConnectionState.AUTHENTICATING, "正在执行 ECDH-B163 + AuthKey 认证...")
        encoder.clearEncryption()
        decoder.reset()
        decoder.clearSessionKey()

        val resultD = CompletableDeferred<Result<Unit>>()
        authResultDeferred = resultD
        try {
            val step1 = authMachine.startHandshake()
            onLog(LogLevel.INFO, "AUTH", "发送临时公钥 (52 字节, 端点 0x0082)")
            sendChunked(HuamiConstants.ENDPOINT_AUTH, step1, encrypt = false)

            val result = withTimeoutOrNull(12_000) { resultD.await() }
                ?: Result.failure(IllegalStateException("AuthKey 认证超时，请确认手环未被官方 App 抢占连接"))
            result.getOrThrow()
            updateAuthMode(AuthMode.AUTH_KEY)
        } finally {
            authResultDeferred = null
        }
    }

    private suspend fun readDeviceInfo() {
        val g = gatt ?: return
        val name = readCharacteristic(
            g.getService(HuamiConstants.UUID_SERVICE_GENERIC_ACCESS)
                ?.getCharacteristic(HuamiConstants.UUID_CHAR_DEVICE_NAME)
        )?.toString(Charsets.UTF_8)?.trim('\u0000', ' ')

        val version = readCharacteristic(
            g.getService(HuamiConstants.UUID_SERVICE_DEVICE_INFO)
                ?.getCharacteristic(HuamiConstants.UUID_CHAR_SOFTWARE_REV)
        )?.toString(Charsets.UTF_8)?.trim('\u0000', ' ')

        val sn = readCharacteristic(
            g.getService(HuamiConstants.UUID_SERVICE_DEVICE_INFO)
                ?.getCharacteristic(HuamiConstants.UUID_CHAR_SERIAL_NUMBER)
        )?.toString(Charsets.UTF_8)?.trim('\u0000', ' ')

        val battery = readCharacteristic(
            g.getService(HuamiConstants.UUID_SERVICE_BATTERY)
                ?.getCharacteristic(HuamiConstants.UUID_CHAR_BATTERY_LEVEL)
        )?.firstOrNull()?.let { it.toInt() and 0xFF }

        currentInfo = currentInfo.copy(
            name = name ?: currentInfo.name,
            zeppOsVersion = version ?: currentInfo.zeppOsVersion,
            serialNumber = sn ?: currentInfo.serialNumber,
            batteryLevel = battery ?: currentInfo.batteryLevel,
            mtu = currentMtu
        )
        onDeviceInfoChanged(currentInfo)
        onLog(
            LogLevel.INFO,
            "INFO",
            "设备信息: name=${currentInfo.name ?: "-"}, os=${currentInfo.zeppOsVersion ?: "-"}, bat=${currentInfo.batteryLevel ?: "-"}%, sn=${currentInfo.serialNumber ?: "-"}"
        )
    }

    /**
     * Installs a parsed package onto the connected Xiaomi Smart Band 7 using the
     * Zepp OS 0xD0..0xD6 offset-driven transfer protocol.
     */
    suspend fun installPackage(
        pkg: ParsedPackage,
        mode: InstallMode,
        onProgress: (sentBytes: Int, totalBytes: Int, speedBps: Float, stage: String) -> Unit
    ): Result<Unit> {
        cancelInstallRequested = false
        if (gatt == null || charFwControl == null || charFwData == null) {
            return Result.failure(IllegalStateException("手环未连接"))
        }
        if (!isAuthenticated) {
            return Result.failure(IllegalStateException("尚未完成 AuthKey 认证"))
        }

        val data = pkg.payload
        val totalSize = data.size
        val crc32 = pkg.crc32
        var reAuthAttempts = 0

        val channel = Channel<ByteArray>(Channel.BUFFERED)
        fwControlChannel = channel

        return runCatching {
            onStateChanged(ConnectionState.INSTALLING, "正在准备传输 (${mode.shortLabel})...")
            onProgress(0, totalSize, 0f, "正在读取手环传输参数 (0xD0)...")

            // Some Band 7 firmwares stall if 0017 notifications flood during 1532 transfer.
            // Request parameters first while 1531 notify is active.
            setNotify(charFwControl!!, true)

            var chunkLength = HuamiConstants.DEFAULT_TRANSFER_CHUNK_LEN
            var transferStartMs = 0L
            var lastProgressMs = 0L
            var sentBytes = 0
            var transferStage = TransferProtocol.TransferStage.TRANSFER

            // Step 1: Request parameters (0xD0)
            onLog(LogLevel.TX, "1531", "D0 (请求传输参数)")
            writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)

            loop@ while (true) {
                if (cancelInstallRequested) {
                    error("用户已取消安装")
                }

                val timeoutMs = TransferProtocol.responseTimeoutMs(transferStage, totalSize)
                val rawResp = withTimeoutOrNull(timeoutMs) { channel.receive() }
                    ?: if (transferStage == TransferProtocol.TransferStage.TRANSFER) {
                        error("等待手环响应超时，请确保手环靠近手机且未息屏断开")
                    } else {
                        error("等待手环${transferStage.label}超时（已等待 ${timeoutMs / 1000} 秒），请先查看手环是否已完成安装")
                    }

                when (val evt = TransferProtocol.parseControlNotification(rawResp)) {
                    is TransferProtocol.ControlEvent.ParametersReady -> {
                        chunkLength = evt.chunkLength
                        onLog(LogLevel.INFO, "INST", "手环协商分块大小: $chunkLength 字节")
                        onProgress(0, totalSize, 0f, "正在发送准备指令 (0xD1)...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildPrepareD1(), withResponse = true)
                    }

                    TransferProtocol.ControlEvent.PreparedD1 -> {
                        val infoCmd = TransferProtocol.buildFileInfo(
                            modeByte = mode.modeByte,
                            fileSize = totalSize,
                            crc32 = crc32,
                            chunkLength = chunkLength
                        )
                        onLog(
                            LogLevel.TX,
                            "1531",
                            "D2 ${ByteUtils.bytesToHex(infoCmd, spaced = true)} (size=$totalSize, crc=${pkg.crc32Hex})"
                        )
                        onProgress(0, totalSize, 0f, "正在发送文件元数据 (0xD2)...")
                        writeCharacteristic(charFwControl!!, infoCmd, withResponse = true)
                    }

                    TransferProtocol.ControlEvent.InfoAccepted -> {
                        onLog(LogLevel.TX, "1531", "D3 01 (请求开始写入)")
                        onProgress(0, totalSize, 0f, "正在申请手环存储空间 (0xD3)...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildStartTransfer(), withResponse = true)
                    }

                    TransferProtocol.ControlEvent.TransferStarted -> {
                        onLog(LogLevel.INFO, "INST", "开始写入数据，共 $totalSize 字节 (MTU=$currentMtu)")
                        transferStartMs = System.currentTimeMillis()
                        lastProgressMs = transferStartMs
                        sendDataWindow(data, 0, chunkLength)
                        sentBytes = minOf(totalSize, chunkLength)
                        onProgress(sentBytes, totalSize, 0f, "正在写入数据...")
                    }

                    is TransferProtocol.ControlEvent.ProgressAck -> {
                        val offset = evt.offsetBytes.coerceIn(0, totalSize)
                        val now = System.currentTimeMillis()
                        val elapsedSec = ((now - transferStartMs).coerceAtLeast(1L)) / 1000f
                        val speed = offset / elapsedSec

                        if (offset >= totalSize) {
                            transferStage = TransferProtocol.TransferStage.VERIFY_D5
                            onProgress(totalSize, totalSize, speed, "数据传输完成，正在校验 (0xD5)...")
                            onLog(LogLevel.TX, "1531", "D5 (传输完成)")
                            writeCharacteristic(charFwControl!!, TransferProtocol.buildCompleteTransfer(), withResponse = true)
                        } else {
                            if (now - lastProgressMs >= 120 || offset == totalSize) {
                                lastProgressMs = now
                                onProgress(offset, totalSize, speed, "正在写入数据...")
                            }
                            sendDataWindow(data, offset, chunkLength)
                        }
                    }

                    TransferProtocol.ControlEvent.TransferCompleteAck -> {
                        transferStage = TransferProtocol.TransferStage.FINALIZE_D6
                        val finalizeWaitSec =
                            TransferProtocol.responseTimeoutMs(transferStage, totalSize) / 1000
                        val finalizeStageText = if (totalSize >= 1024 * 1024) {
                            "正在提交安装 (0xD6)，大包解压写入可能需要 1 分钟左右..."
                        } else {
                            "正在提交安装 (0xD6)..."
                        }
                        onProgress(totalSize, totalSize, 0f, finalizeStageText)
                        onLog(LogLevel.TX, "1531", "D6 (确认安装，超时上限 ${finalizeWaitSec}s)")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildFinalize(), withResponse = true)
                    }

                    TransferProtocol.ControlEvent.Finalized -> {
                        if (mode == InstallMode.FIRMWARE_UIHH) {
                            onLog(LogLevel.TX, "1531", "05 (固件升级重启手环)")
                            runCatching {
                                writeCharacteristic(charFwControl!!, TransferProtocol.buildReboot(), withResponse = true)
                            }
                        }
                        onLog(LogLevel.INFO, "INST", "安装完成！(${pkg.fileName})")
                        onProgress(totalSize, totalSize, 0f, "安装完成")
                        break@loop
                    }

                    TransferProtocol.ControlEvent.RebootAck -> {
                        onLog(LogLevel.INFO, "INST", "手环正在重启应用新固件")
                        break@loop
                    }

                    TransferProtocol.ControlEvent.AuthRequired -> {
                        if (!currentAllowStandaloneAuth || auth == null) {
                            error("手环连接已断开，请确认「小米运动健康」或「Zepp Life」在后台已连上手环后重试")
                        }
                        if (reAuthAttempts >= 1) {
                            error("手环多次要求重新认证，请检查密钥是否匹配")
                        }
                        reAuthAttempts++
                        onLog(LogLevel.WARN, "INST", "收到 10 D2 03，独立模式下自动重新认证...")
                        onProgress(0, totalSize, 0f, "连接已断开，正在自动恢复...")
                        performAuthInternal()
                        transferStage = TransferProtocol.TransferStage.TRANSFER
                        onStateChanged(ConnectionState.INSTALLING, "已恢复连接，继续安装...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)
                    }

                    is TransferProtocol.ControlEvent.Error -> {
                        error(evt.message)
                    }

                    is TransferProtocol.ControlEvent.Unknown -> {
                        onLog(LogLevel.WARN, "1531", "忽略未知响应: ${evt.rawHex}")
                    }
                }
            }

            onStateChanged(ConnectionState.READY, "安装成功，已就绪")
        }.onFailure { err ->
            onLog(LogLevel.ERROR, "INST", err.message ?: "安装失败")
            if (isAuthenticated && gatt != null) {
                onStateChanged(ConnectionState.READY, "安装失败: ${err.message}")
            }
        }.also {
            fwControlChannel = null
            cancelInstallRequested = false
        }
    }

    fun cancelInstall() {
        cancelInstallRequested = true
        fwControlChannel?.trySend(byteArrayOf()) // wake up receiver immediately
    }

    suspend fun reAuthenticate(): Result<Unit> {
        if (gatt == null || auth == null) {
            return Result.failure(IllegalStateException("手环未连接"))
        }
        return runCatching {
            performAuthInternal()
            onStateChanged(ConnectionState.READY, "重新认证成功，已就绪")
        }.onFailure { err ->
            onLog(LogLevel.ERROR, "AUTH", err.message ?: "重新认证失败")
            onStateChanged(ConnectionState.ERROR, err.message ?: "重新认证失败")
        }
    }

    data class BandInventory(
        val appsFromA0: List<InstalledApp>,
        val itemsFrom26: List<InstalledApp>,
        val watchfaceIds: Set<String>,
        val currentWatchfaceId: String?,
        val watchfaceQuerySucceeded: Boolean,
        val displayItemsQuerySucceeded: Boolean
    )

    suspend fun queryCurrentWatchface(): String? {
        if (!isAuthenticated || gatt == null || currentAuthMode != AuthMode.AUTH_KEY) return null
        return runCatching {
            ensureAuthNotifyEnabled()
            val curWfD = CompletableDeferred<String?>()
            currentWatchfaceDeferred = curWfD
            onLog(LogLevel.TX, "WF", "查询当前使用表盘 (0x0023)")
            sendChunked(
                HuamiConstants.ENDPOINT_WATCHFACES,
                WatchfaceProtocol.buildGetCurrentWatchface(),
                encrypt = true
            )
            withTimeoutOrNull(3_000) { curWfD.await() }
        }.getOrNull().also {
            currentWatchfaceDeferred = null
        }
    }

    suspend fun requestInstalledApps(): Result<BandInventory> {
        if (!isAuthenticated || gatt == null) {
            return Result.failure(IllegalStateException("请先在「绑定」页连接并认证手环"))
        }
        return runCatching {
            ensureAuthNotifyEnabled()
            // 1. Query 0x00A0 (all apps + watchfaces mixed, plaintext by default)
            val appsD = CompletableDeferred<List<InstalledApp>>()
            appsListDeferred = appsD
            onLog(LogLevel.TX, "APPS", "请求应用与表盘列表 (0x00A0, enc=$appsServiceEncrypted)")
            runCatching {
                sendChunked(
                    HuamiConstants.ENDPOINT_APPS,
                    ZeppOsAppsProtocol.buildRequestAppsList(),
                    encrypt = appsServiceEncrypted
                )
            }
            val appsFromA0 = withTimeoutOrNull(4_500) { appsD.await() } ?: emptyList()

            // 2. Query 0x0023 watchface list + active watchface (encrypted)
            var wfIds: Set<String> = emptySet()
            var currentWfId: String? = null
            var wfSucceeded = false
            if (currentAuthMode == AuthMode.AUTH_KEY) {
                val wfListD = CompletableDeferred<List<String>>()
                watchfaceListDeferred = wfListD
                onLog(LogLevel.TX, "WF", "请求表盘列表 (0x0023, enc=true)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_WATCHFACES,
                        WatchfaceProtocol.buildGetWatchfaceList(),
                        encrypt = true
                    )
                }
                var wfList = withTimeoutOrNull(3_000) { wfListD.await() }
                if (wfList == null) {
                    // Fallback: try plaintext in case Band 7 OS 2.2.x expects unencrypted 0x0023
                    val wfPlainD = CompletableDeferred<List<String>>()
                    watchfaceListDeferred = wfPlainD
                    onLog(LogLevel.TX, "WF", "0x0023 加密查询无响应，尝试明文重试...")
                    runCatching {
                        sendChunked(
                            HuamiConstants.ENDPOINT_WATCHFACES,
                            WatchfaceProtocol.buildGetWatchfaceList(),
                            encrypt = false
                        )
                    }
                    wfList = withTimeoutOrNull(2_500) { wfPlainD.await() }
                }
                if (wfList != null) {
                    wfIds = wfList.toSet()
                    wfSucceeded = true
                } else {
                    onLog(LogLevel.WARN, "WF", "0x0023 未响应，将改用 0x0026 应用菜单差集区分表盘与小程序")
                }

                val curWfD = CompletableDeferred<String?>()
                currentWatchfaceDeferred = curWfD
                onLog(LogLevel.TX, "WF", "查询当前使用表盘 (0x0023)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_WATCHFACES,
                        WatchfaceProtocol.buildGetCurrentWatchface(),
                        encrypt = true
                    )
                }
                currentWfId = withTimeoutOrNull(3_000) { curWfD.await() }
            } else {
                onLog(LogLevel.INFO, "WF", "共存/免密模式跳过加密端点 0x0023 / 0x0026，避免覆盖官方 App 会话")
            }

            // 3. Query 0x0026 display items (encrypted, apps drawer only)
            var displaySucceeded = false
            val itemsFrom26 = if (currentAuthMode == AuthMode.AUTH_KEY) {
                val dispD = CompletableDeferred<List<InstalledApp>>()
                displayItemsDeferred = dispD
                onLog(LogLevel.TX, "DISP", "请求显示列表 (0x0026, enc=true)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_DISPLAY_ITEMS,
                        DisplayItemsProtocol.buildRequestDisplayItems(),
                        encrypt = true
                    )
                }
                val res = withTimeoutOrNull(4_500) { dispD.await() }
                if (res != null) {
                    displaySucceeded = true
                    res
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            BandInventory(
                appsFromA0 = appsFromA0,
                itemsFrom26 = itemsFrom26,
                watchfaceIds = wfIds,
                currentWatchfaceId = currentWfId,
                watchfaceQuerySucceeded = wfSucceeded,
                displayItemsQuerySucceeded = displaySucceeded
            )
        }.also {
            appsListDeferred = null
            displayItemsDeferred = null
            watchfaceListDeferred = null
            currentWatchfaceDeferred = null
        }
    }

    suspend fun setActiveWatchface(watchfaceIdInt: Int): Result<Unit> {
        if (!isAuthenticated || gatt == null) {
            return Result.failure(IllegalStateException("手环未连接"))
        }
        if (currentAuthMode != AuthMode.AUTH_KEY) {
            return Result.failure(IllegalStateException("切换表盘需要完整 AuthKey 认证"))
        }
        return runCatching {
            ensureAuthNotifyEnabled()
            watchfaceSetPending = true
            onLog(LogLevel.TX, "WF", "切换当前表盘: 0x${"%08X".format(watchfaceIdInt)}")
            sendChunked(
                HuamiConstants.ENDPOINT_WATCHFACES,
                WatchfaceProtocol.buildSetWatchface(watchfaceIdInt),
                encrypt = true
            )
            // Keep ACK window open briefly for SetAck, then close it
            scope.launch {
                delay(2_500)
                watchfaceSetPending = false
            }
        }
    }

    /**
     * Sends uninstall command for [appIdInt] on endpoint 0x00A0.
     * Returns true if the band replied with a delete ACK, false if sent without explicit ACK.
     */
    suspend fun deleteInstalledApp(appIdInt: Int): Result<Boolean> {
        if (!isAuthenticated || gatt == null) {
            return Result.failure(IllegalStateException("请先在「绑定」页连接并认证手环"))
        }
        val hex = String.format("%08X", appIdInt)
        return runCatching {
            ensureAuthNotifyEnabled()
            val ackD = CompletableDeferred<AppsEvent.DeleteAck>()
            deleteAckDeferred = ackD
            onLog(LogLevel.TX, "APPS", "发送卸载命令 (0x00A0, enc=$appsServiceEncrypted): 0x$hex")
            sendChunked(
                HuamiConstants.ENDPOINT_APPS,
                ZeppOsAppsProtocol.buildDeleteApp(appIdInt),
                encrypt = appsServiceEncrypted
            )
            val ack = withTimeoutOrNull(4_000) { ackD.await() }
            if (ack != null) {
                if (ack.status != 0 && ack.status != 1) {
                    error("手环返回卸载失败状态 (0x${"%02X".format(ack.status)})")
                }
                true
            } else {
                onLog(LogLevel.WARN, "APPS", "未收到显式卸载回执，部分手环 7 固件会静默执行卸载")
                false
            }
        }.also {
            deleteAckDeferred = null
        }
    }

    private suspend fun sendDataWindow(data: ByteArray, offset: Int, chunkLength: Int) {
        val target = charFwData ?: error("数据特征 1532 不可用")
        val canWriteNoResponse =
            (target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        val packets = TransferProtocol.sliceWindow(data, offset, chunkLength, currentMtu)
        for (pkt in packets) {
            if (cancelInstallRequested) error("用户已取消安装")
            writeCharacteristic(target, pkt, withResponse = !canWriteNoResponse)
        }
    }

    private suspend fun sendChunked(endpoint: Short, payload: ByteArray, encrypt: Boolean) {
        val chunks = encoder.encode(endpoint, payload, extendedFlags = true, encrypt = encrypt)
        for (chunk in chunks) {
            onLog(LogLevel.TX, "0016", ByteUtils.bytesToHex(chunk, spaced = true))
            writeAuthRaw(chunk)
        }
    }

    private suspend fun writeAuthRaw(bytes: ByteArray) {
        val target = charAuthWrite ?: error("特征 0016 不可用")
        val withResponse = (target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
        writeCharacteristic(target, bytes, withResponse = withResponse)
    }

    private suspend fun writeCharacteristic(
        char: BluetoothGattCharacteristic,
        value: ByteArray,
        withResponse: Boolean
    ) {
        gattMutex.withLock {
            val g = gatt ?: error("GATT 已断开")
            val writeType = if (withResponse) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }
            val d = CompletableDeferred<Int>()
            writeDeferred = d

            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(char, value, writeType) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                char.writeType = writeType
                @Suppress("DEPRECATION")
                char.value = value
                @Suppress("DEPRECATION")
                g.writeCharacteristic(char)
            }
            if (!started) {
                writeDeferred = null
                error("BLE 写入请求被系统拒绝 (${char.uuid.toString().substring(4, 8)})")
            }
            val status = withTimeout(5_000) { d.await() }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                error("BLE 写入失败 (status=$status)")
            }
        }
    }

    private suspend fun setNotify(char: BluetoothGattCharacteristic, enable: Boolean) {
        gattMutex.withLock {
            val g = gatt ?: error("GATT 已断开")
            if (!g.setCharacteristicNotification(char, enable)) {
                error("无法启用特征通知 ${char.uuid}")
            }
            val cccd = char.getDescriptor(HuamiConstants.UUID_CCCD) ?: return
            val value = if (enable) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            }
            val d = CompletableDeferred<Int>()
            descriptorDeferred = d
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
            if (!started) {
                descriptorDeferred = null
                error("写入 CCCD 失败")
            }
            val status = withTimeout(5_000) { d.await() }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                error("CCCD 确认失败 (status=$status)")
            }
        }
    }

    private suspend fun readCharacteristic(char: BluetoothGattCharacteristic?): ByteArray? {
        if (char == null) return null
        return runCatching {
            gattMutex.withLock {
                val g = gatt ?: return null
                val d = CompletableDeferred<ByteArray?>()
                readDeferred = d
                if (!g.readCharacteristic(char)) return null
                withTimeoutOrNull(3_000) { d.await() }
            }
        }.getOrNull()
    }

    fun disconnect() {
        cancelInstallRequested = true
        disconnectInternal()
        onStateChanged(ConnectionState.DISCONNECTED, "已断开连接")
    }

    private fun disconnectInternal() {
        isAuthenticated = false
        authNotifyEnabled = false
        watchfaceSetPending = false
        updateAuthMode(AuthMode.NONE)
        val g = gatt
        gatt = null
        charAuthWrite = null
        charAuthNotify = null
        charFwControl = null
        charFwData = null
        if (g != null) {
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
    }
}
