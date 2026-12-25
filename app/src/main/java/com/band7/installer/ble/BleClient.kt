package com.band7.installer.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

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
    private var currentTxPhy: Int = BluetoothDevice.PHY_LE_1M
    private var currentRxPhy: Int = BluetoothDevice.PHY_LE_1M
    private var currentInfo = DeviceInfo()

    private var charAuthWrite: BluetoothGattCharacteristic? = null
    private var charAuthNotify: BluetoothGattCharacteristic? = null
    private var charFwControl: BluetoothGattCharacteristic? = null
    private var charFwData: BluetoothGattCharacteristic? = null

    @Volatile
    private var connectDeferred: CompletableDeferred<Unit>? = null
    @Volatile
    private var servicesDeferred: CompletableDeferred<Unit>? = null
    @Volatile
    private var mtuDeferred: CompletableDeferred<Int>? = null
    @Volatile
    private var phyDeferred: CompletableDeferred<Pair<Int, Int>>? = null
    @Volatile
    private var writeDeferred: CompletableDeferred<Int>? = null
    @Volatile
    private var descriptorDeferred: CompletableDeferred<Int>? = null
    @Volatile
    private var readDeferred: CompletableDeferred<ByteArray?>? = null

    @Volatile
    private var authResultDeferred: CompletableDeferred<Result<Unit>>? = null
    @Volatile
    private var fwControlChannel: Channel<ByteArray>? = null
    @Volatile
    private var appsListDeferred: CompletableDeferred<List<InstalledApp>>? = null
    @Volatile
    private var displayItemsDeferred: CompletableDeferred<List<InstalledApp>>? = null
    @Volatile
    private var watchfaceListDeferred: CompletableDeferred<List<String>>? = null
    @Volatile
    private var currentWatchfaceDeferred: CompletableDeferred<String?>? = null
    @Volatile
    private var deleteAckDeferred: CompletableDeferred<AppsEvent.DeleteAck>? = null

    private var watchfaceSetTimeoutJob: Job? = null
    private val connectionGeneration = AtomicInteger(0)

    @Volatile
    private var appsServiceEncrypted: Boolean = false

    @Volatile
    private var authNotifyEnabled: Boolean = false

    @Volatile
    private var fwControlNotifyEnabled: Boolean = false

    @Volatile
    private var watchfaceSetPending: Boolean = false

    @Volatile
    private var isAuthenticated: Boolean = false

    @Volatile
    private var isStabilized: Boolean = false

    @Volatile
    private var highSpeedEnabled: Boolean = true

    @Volatile
    private var currentAuthMode: AuthMode = AuthMode.NONE

    @Volatile
    private var currentAllowStandaloneAuth: Boolean = false

    data class ConnectResult(
        val deviceInfo: DeviceInfo,
        val authMode: AuthMode,
        val currentWatchfaceId: String? = null
    )

    private enum class HandshakeStep {
        WAIT_D0_PARAMS,
        WAIT_D1_PREPARE,
        WAIT_D2_INFO,
        WAIT_D3_START,
        STREAMING_D4,
        WAIT_D5_VERIFY,
        WAIT_D6_FINALIZE,
        WAIT_REBOOT
    }

    private fun phyLabel(phy: Int): String = when (phy) {
        BluetoothDevice.PHY_LE_2M -> "2M"
        BluetoothDevice.PHY_LE_CODED -> "Coded"
        else -> "1M"
    }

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
                    isStabilized = false
                    authNotifyEnabled = false
                    fwControlNotifyEnabled = false
                    watchfaceSetPending = false
                    currentTxPhy = BluetoothDevice.PHY_LE_1M
                    currentRxPhy = BluetoothDevice.PHY_LE_1M
                    updateAuthMode(AuthMode.NONE)
                    encoder.reset()
                    decoder.reset()
                    appsServiceEncrypted = false
                    failPendingOperations(IllegalStateException("手环连接已断开 (status=$status)"))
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

        override fun onPhyUpdate(g: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            if (g !== gatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                currentTxPhy = txPhy
                currentRxPhy = rxPhy
                onLog(LogLevel.INFO, "PHY", "PHY 已切换: TX=${phyLabel(txPhy)}, RX=${phyLabel(rxPhy)}")
                currentInfo = currentInfo.copy(phy2M = txPhy == BluetoothDevice.PHY_LE_2M)
                onDeviceInfoChanged(currentInfo)
            } else {
                onLog(LogLevel.WARN, "PHY", "PHY 协商保持原速率 (status=$status, TX=${phyLabel(txPhy)})")
            }
            phyDeferred?.complete(currentTxPhy to currentRxPhy)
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
    ): Result<ConnectResult> {
        disconnect()
        val myGen = connectionGeneration.incrementAndGet()
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: error("系统不支持蓝牙服务")
            val adapter = manager.adapter ?: error("无法获取蓝牙适配器")
            if (!adapter.isEnabled) error("请先打开手机蓝牙")

            val normalizedMac = ByteUtils.normalizeMac(mac) ?: error("MAC 地址格式无效: $mac")
            val device = adapter.getRemoteDevice(normalizedMac)
            val cleanKey = authKeyHex?.trim().orEmpty()

            auth = if (cleanKey.isNotEmpty()) Huami2021Auth(cleanKey) else null
            currentAllowStandaloneAuth = allowStandaloneAuth
            highSpeedEnabled = requestHighMtu
            appsServiceEncrypted = false
            updateAuthMode(AuthMode.NONE)
            authNotifyEnabled = false
            fwControlNotifyEnabled = false
            isStabilized = false
            watchfaceSetPending = false
            currentMtu = HuamiConstants.DEFAULT_MTU
            currentTxPhy = BluetoothDevice.PHY_LE_1M
            currentRxPhy = BluetoothDevice.PHY_LE_1M
            currentInfo = DeviceInfo(mtu = currentMtu, phy2M = false)
            encoder.reset()
            encoder.updateMtu(currentMtu)
            decoder.reset()
            decoder.clearSessionKey()

            onStateChanged(ConnectionState.CONNECTING, "正在通过蓝牙地址直连 $normalizedMac ...")
            onLog(LogLevel.INFO, "BLE", "开始直连 $normalizedMac (AuthKey=${if (cleanKey.isNotEmpty()) "已提供" else "免密兼容模式"}, 高速=$requestHighMtu)")

            val connD = CompletableDeferred<Unit>()
            connectDeferred = connD
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            try {
                withTimeout(15_000) { connD.await() }
            } finally {
                if (connectDeferred === connD) connectDeferred = null
            }

            // Short settle after ACL/GATT connect before service discovery to avoid stack races
            delay(150)

            onStateChanged(ConnectionState.NEGOTIATING, "正在发现 GATT 服务...")
            val svcD = CompletableDeferred<Unit>()
            servicesDeferred = svcD
            val g = gatt ?: error("GATT 未初始化")
            if (!g.discoverServices()) error("启动服务发现失败")
            try {
                withTimeout(12_000) { svcD.await() }
            } finally {
                if (servicesDeferred === svcD) servicesDeferred = null
            }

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

            // Request high MTU & LE 2M PHY for faster transfer
            if (requestHighMtu) {
                delay(100)
                onStateChanged(ConnectionState.NEGOTIATING, "正在协商高速传输参数...")
                currentMtu = negotiateHighMtu(g)
                if (adapter.isLe2MPhySupported) {
                    requestLe2MPhy(g)
                }
            }
            currentInfo = currentInfo.copy(
                mtu = currentMtu,
                phy2M = currentTxPhy == BluetoothDevice.PHY_LE_2M
            )
            onDeviceInfoChanged(currentInfo)

            // Subscribe to 1531 first. Avoid touching 0017 unless we actually need it,
            // so we don't interfere with an active Mi Fitness / Zepp Life session.
            setNotify(charFwControl!!, true)
            fwControlNotifyEnabled = true
            delay(150)

            // Coexistence-first: always probe whether the band already has an active
            // authenticated session (established by Mi Fitness / Zepp Life).
            // Never silently run 0x0082 ECDH on a shared BLE ACL link, because that
            // overwrites the official app's session key and breaks its settings & XiaoAI.
            onStateChanged(ConnectionState.AUTHENTICATING, "正在验证手环会话...")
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

            // Stabilization phase: finish all post-connect reads & verify the 1531 transfer
            // channel is settled and responsive before allowing the user to start an install.
            onStateChanged(ConnectionState.STABILIZING, "正在稳定连接与传输通道...")
            readDeviceInfo()

            val currentWfId = if (currentAuthMode == AuthMode.AUTH_KEY) {
                queryCurrentWatchface()
            } else {
                null
            }

            stabilizeTransferChannel()
            isStabilized = true

            if (connectionGeneration.get() != myGen) {
                throw CancellationException("连接已被新操作取代")
            }
            val readyMsg = if (currentAuthMode == AuthMode.AUTH_KEY) {
                "已连接（独立模式）"
            } else {
                "已连接 · 不影响官方设置和小爱"
            }
            onStateChanged(ConnectionState.READY, readyMsg)
            Result.success(ConnectResult(currentInfo, currentAuthMode, currentWfId))
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            if (connectionGeneration.get() == myGen) {
                onLog(LogLevel.ERROR, "CONN", err.message ?: "连接失败")
                onStateChanged(ConnectionState.ERROR, err.message ?: "连接失败")
                disconnectInternal()
            }
            Result.failure(err)
        }
    }

    private suspend fun negotiateHighMtu(g: BluetoothGatt): Int {
        var resolved = HuamiConstants.DEFAULT_MTU
        for (attempt in 1..2) {
            val mD = CompletableDeferred<Int>()
            mtuDeferred = mD
            val requested = try {
                if (g.requestMtu(HuamiConstants.TARGET_MTU)) {
                    withTimeoutOrNull(4_000) { mD.await() }
                } else {
                    onLog(LogLevel.WARN, "MTU", "第 $attempt 次请求高 MTU 被系统拒绝")
                    null
                }
            } finally {
                if (mtuDeferred === mD) mtuDeferred = null
            }
            if (requested != null && requested > HuamiConstants.DEFAULT_MTU) {
                resolved = requested
                break
            }
            if (attempt < 2) delay(200)
        }
        return resolved
    }

    private suspend fun requestLe2MPhy(g: BluetoothGatt) {
        val pD = CompletableDeferred<Pair<Int, Int>>()
        phyDeferred = pD
        try {
            onLog(LogLevel.INFO, "PHY", "正在请求 LE 2M PHY 高速链路...")
            g.setPreferredPhy(
                BluetoothDevice.PHY_LE_2M_MASK,
                BluetoothDevice.PHY_LE_2M_MASK,
                BluetoothDevice.PHY_OPTION_NO_PREFERRED
            )
            withTimeoutOrNull(1_500) { pD.await() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            onLog(LogLevel.WARN, "PHY", "请求 2M PHY 跳过: ${err.message}")
        } finally {
            if (phyDeferred === pD) phyDeferred = null
        }
    }

    /**
     * Waits for BLE link-layer updates and the band's 1531 state machine (which just handled
     * the 0xD2 session probe) to settle, then verifies 0xD0 responds cleanly before READY.
     */
    private suspend fun stabilizeTransferChannel() {
        val control = charFwControl ?: return
        // Give the Bluetooth stack & Band 7 time to settle after MTU/PHY/0xD2 probe
        delay(750)

        val ch = Channel<ByteArray>(Channel.BUFFERED)
        fwControlChannel = ch
        try {
            var verifiedChunkLen: Int? = null
            for (attempt in 1..3) {
                while (ch.tryReceive().isSuccess) {
                    // Discard any late notifications from the earlier 0xD2 probe
                }
                onLog(LogLevel.TX, "1531", "D0 (链路稳定校验 #$attempt)")
                val wrote = runCatching {
                    writeCharacteristic(control, TransferProtocol.buildRequestParameters(), withResponse = true)
                }
                if (wrote.isFailure) {
                    onLog(LogLevel.WARN, "STAB", "校验写入失败 (#$attempt): ${wrote.exceptionOrNull()?.message}")
                    if (attempt < 3) delay(600)
                    continue
                }

                val deadline = System.currentTimeMillis() + 3_000L
                while (System.currentTimeMillis() < deadline) {
                    val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                    val resp = withTimeoutOrNull(remaining) { ch.receive() } ?: break
                    when (val evt = TransferProtocol.parseControlNotification(resp)) {
                        is TransferProtocol.ControlEvent.ParametersReady -> {
                            verifiedChunkLen = evt.chunkLength
                            break
                        }
                        TransferProtocol.ControlEvent.InfoAccepted -> {
                            // Stale reply from earlier 0xD2 session probe — ignore and keep waiting
                            onLog(LogLevel.WARN, "STAB", "忽略探测残留回执 (10 D2 01)")
                        }
                        is TransferProtocol.ControlEvent.Error -> {
                            onLog(LogLevel.WARN, "STAB", "稳定校验收到临时状态 (#$attempt): ${evt.message}")
                            break
                        }
                        else -> Unit
                    }
                }
                if (verifiedChunkLen != null) {
                    val packetSize = TransferProtocol.optimalDataWritePayload(currentMtu)
                    onLog(
                        LogLevel.INFO,
                        "STAB",
                        "连接已稳定 (MTU=$currentMtu, 包长=${packetSize}B, 分块=${verifiedChunkLen}B, PHY=${phyLabel(currentTxPhy)})"
                    )
                    delay(250)
                    return
                }
                if (attempt < 3) {
                    delay(600)
                }
            }
            onLog(LogLevel.WARN, "STAB", "0xD0 预检未返回，已额外等待链路静默后放行")
            delay(500)
        } finally {
            if (fwControlChannel === ch) fwControlChannel = null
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        } finally {
            if (fwControlChannel === ch) fwControlChannel = null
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
            if (authResultDeferred === resultD) authResultDeferred = null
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
        val g = gatt
        if (g == null || charFwControl == null || charFwData == null) {
            return Result.failure(IllegalStateException("手环未连接"))
        }
        if (!isAuthenticated) {
            return Result.failure(IllegalStateException("尚未完成身份认证"))
        }
        if (!isStabilized) {
            return Result.failure(IllegalStateException("连接正在稳定中，请稍候再试"))
        }

        val data = pkg.payload
        val totalSize = data.size
        val crc32 = pkg.crc32
        var reAuthAttempts = 0
        var boostedPriority = false

        val channel = Channel<ByteArray>(Channel.BUFFERED)
        fwControlChannel = channel

        return try {
            onStateChanged(ConnectionState.INSTALLING, "正在准备传输 (${mode.shortLabel})...")
            onProgress(0, totalSize, 0f, "正在准备高速传输通道...")

            // Only write CCCD if 1531 notify is not already active; avoids redundant GATT traffic
            if (!fwControlNotifyEnabled) {
                setNotify(charFwControl!!, true)
                fwControlNotifyEnabled = true
                delay(120)
            }

            // Switch BLE connection interval to HIGH priority (11.25–15ms vs 30–100ms+ idle)
            // before starting handshake so the link update settles during D0..D3.
            if (highSpeedEnabled) {
                boostedPriority = runCatching {
                    g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                }.getOrDefault(false)
                onLog(
                    LogLevel.INFO,
                    "SPEED",
                    "高速传输链路: priority=${if (boostedPriority) "HIGH" else "DEFAULT"}, MTU=$currentMtu, 包长=${TransferProtocol.optimalDataWritePayload(currentMtu)}B, PHY=${phyLabel(currentTxPhy)}"
                )
                if (boostedPriority) {
                    delay(150)
                }
            }

            while (channel.tryReceive().isSuccess) {
                // Drain any stray notifications before starting handshake
            }

            var chunkLength = HuamiConstants.DEFAULT_TRANSFER_CHUNK_LEN
            var transferStartMs = 0L
            var lastProgressMs = 0L
            var sentBytes = 0
            var transferStage = TransferProtocol.TransferStage.TRANSFER
            var step = HandshakeStep.WAIT_D0_PARAMS
            var d0Retries = 0

            // Step 1: Request parameters (0xD0)
            onProgress(0, totalSize, 0f, "正在读取手环传输参数 (0xD0)...")
            onLog(LogLevel.TX, "1531", "D0 (请求传输参数)")
            writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)

            loop@ while (true) {
                if (cancelInstallRequested) {
                    error("用户已取消安装")
                }

                val timeoutMs = if (step == HandshakeStep.WAIT_D0_PARAMS) {
                    4_500L
                } else {
                    TransferProtocol.responseTimeoutMs(transferStage, totalSize)
                }
                val rawResp = withTimeoutOrNull(timeoutMs) { channel.receive() }
                if (rawResp == null) {
                    if (step == HandshakeStep.WAIT_D0_PARAMS && d0Retries < 2) {
                        d0Retries++
                        onLog(LogLevel.WARN, "INST", "0xD0 暂未响应，500ms 后自动重试 ($d0Retries/2)...")
                        onProgress(0, totalSize, 0f, "正在重试握手 (0xD0 #$d0Retries)...")
                        delay(500)
                        while (channel.tryReceive().isSuccess) { /* drain */ }
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)
                        continue@loop
                    }
                    if (transferStage == TransferProtocol.TransferStage.TRANSFER) {
                        error("等待手环响应超时，请确保手环靠近手机且未息屏断开")
                    } else {
                        error("等待手环${transferStage.label}超时（已等待 ${timeoutMs / 1000} 秒），请先查看手环是否已完成安装")
                    }
                }
                if (cancelInstallRequested) {
                    error("用户已取消安装")
                }

                when (val evt = TransferProtocol.parseControlNotification(rawResp)) {
                    is TransferProtocol.ControlEvent.ParametersReady -> {
                        if (step != HandshakeStep.WAIT_D0_PARAMS) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D0 回执 (step=$step)")
                            continue@loop
                        }
                        chunkLength = evt.chunkLength
                        step = HandshakeStep.WAIT_D1_PREPARE
                        onLog(LogLevel.INFO, "INST", "手环协商分块大小: $chunkLength 字节")
                        onProgress(0, totalSize, 0f, "正在发送准备指令 (0xD1)...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildPrepareD1(), withResponse = true)
                    }

                    TransferProtocol.ControlEvent.PreparedD1 -> {
                        if (step != HandshakeStep.WAIT_D1_PREPARE) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D1 回执 (step=$step)")
                            continue@loop
                        }
                        step = HandshakeStep.WAIT_D2_INFO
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
                        if (step != HandshakeStep.WAIT_D2_INFO) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D2 回执 (step=$step)")
                            continue@loop
                        }
                        step = HandshakeStep.WAIT_D3_START
                        onLog(LogLevel.TX, "1531", "D3 01 (请求开始写入)")
                        onProgress(0, totalSize, 0f, "正在申请手环存储空间 (0xD3)...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildStartTransfer(), withResponse = true)
                    }

                    TransferProtocol.ControlEvent.TransferStarted -> {
                        if (step != HandshakeStep.WAIT_D3_START) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D3 回执 (step=$step)")
                            continue@loop
                        }
                        step = HandshakeStep.STREAMING_D4
                        val packetBytes = TransferProtocol.optimalDataWritePayload(currentMtu)
                        onLog(
                            LogLevel.INFO,
                            "INST",
                            "开始写入数据，共 $totalSize 字节 (MTU=$currentMtu, 包长=${packetBytes}B, 分块=${chunkLength}B, PHY=${phyLabel(currentTxPhy)})"
                        )
                        transferStartMs = System.currentTimeMillis()
                        lastProgressMs = transferStartMs
                        sendDataWindow(data, 0, chunkLength)
                        sentBytes = minOf(totalSize, chunkLength)
                        onProgress(sentBytes, totalSize, 0f, "正在写入数据...")
                    }

                    is TransferProtocol.ControlEvent.ProgressAck -> {
                        if (step != HandshakeStep.STREAMING_D4) {
                            continue@loop
                        }
                        val offset = evt.offsetBytes.coerceIn(0, totalSize)
                        val now = System.currentTimeMillis()
                        val elapsedSec = ((now - transferStartMs).coerceAtLeast(1L)) / 1000f
                        val speed = offset / elapsedSec

                        if (offset >= totalSize) {
                            if (transferStage == TransferProtocol.TransferStage.TRANSFER) {
                                transferStage = TransferProtocol.TransferStage.VERIFY_D5
                                step = HandshakeStep.WAIT_D5_VERIFY
                                onProgress(totalSize, totalSize, speed, "数据传输完成，正在校验 (0xD5)...")
                                onLog(LogLevel.TX, "1531", "D5 (传输完成，平均速度 ${ByteUtils.formatSize(speed.toLong())}/s)")
                                writeCharacteristic(charFwControl!!, TransferProtocol.buildCompleteTransfer(), withResponse = true)
                            }
                        } else if (transferStage == TransferProtocol.TransferStage.TRANSFER) {
                            if (now - lastProgressMs >= 120) {
                                lastProgressMs = now
                                onProgress(offset, totalSize, speed, "正在写入数据...")
                            }
                            sendDataWindow(data, offset, chunkLength)
                        }
                    }

                    TransferProtocol.ControlEvent.TransferCompleteAck -> {
                        if (step != HandshakeStep.WAIT_D5_VERIFY) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D5 回执 (step=$step)")
                            continue@loop
                        }
                        transferStage = TransferProtocol.TransferStage.FINALIZE_D6
                        step = HandshakeStep.WAIT_D6_FINALIZE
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
                        if (step != HandshakeStep.WAIT_D6_FINALIZE) {
                            onLog(LogLevel.WARN, "1531", "忽略非预期阶段的 D6 回执 (step=$step)")
                            continue@loop
                        }
                        if (mode == InstallMode.FIRMWARE_UIHH) {
                            step = HandshakeStep.WAIT_REBOOT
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
                        step = HandshakeStep.WAIT_D0_PARAMS
                        d0Retries = 0
                        onStateChanged(ConnectionState.INSTALLING, "已恢复连接，继续安装...")
                        writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)
                    }

                    is TransferProtocol.ControlEvent.Error -> {
                        if (step == HandshakeStep.WAIT_D0_PARAMS && d0Retries < 2) {
                            d0Retries++
                            onLog(LogLevel.WARN, "INST", "0xD0 返回临时状态 (${evt.message})，500ms 后重试 ($d0Retries/2)...")
                            delay(500)
                            while (channel.tryReceive().isSuccess) { /* drain */ }
                            writeCharacteristic(charFwControl!!, TransferProtocol.buildRequestParameters(), withResponse = true)
                            continue@loop
                        }
                        error(evt.message)
                    }

                    is TransferProtocol.ControlEvent.Unknown -> {
                        onLog(LogLevel.WARN, "1531", "忽略未知响应: ${evt.rawHex}")
                    }
                }
            }

            onStateChanged(ConnectionState.READY, "安装成功，已就绪")
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            onLog(LogLevel.ERROR, "INST", err.message ?: "安装失败")
            if (isAuthenticated && gatt != null) {
                onStateChanged(ConnectionState.READY, "安装失败: ${err.message}")
            }
            Result.failure(err)
        } finally {
            if (boostedPriority) {
                runCatching {
                    gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                }
            }
            if (fwControlChannel === channel) fwControlChannel = null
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
            isStabilized = false
            performAuthInternal()
            onStateChanged(ConnectionState.STABILIZING, "正在稳定连接与传输通道...")
            stabilizeTransferChannel()
            isStabilized = true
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
        val curWfD = CompletableDeferred<String?>()
        return try {
            ensureAuthNotifyEnabled()
            currentWatchfaceDeferred = curWfD
            onLog(LogLevel.TX, "WF", "查询当前使用表盘 (0x0023)")
            sendChunked(
                HuamiConstants.ENDPOINT_WATCHFACES,
                WatchfaceProtocol.buildGetCurrentWatchface(),
                encrypt = true
            )
            withTimeoutOrNull(3_000) { curWfD.await() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            if (currentWatchfaceDeferred === curWfD) currentWatchfaceDeferred = null
        }
    }

    suspend fun requestInstalledApps(): Result<BandInventory> {
        if (!isAuthenticated || gatt == null) {
            return Result.failure(IllegalStateException("请先在「手环」页连接并认证手环"))
        }
        val appsD = CompletableDeferred<List<InstalledApp>>()
        var wfListD: CompletableDeferred<List<String>>? = null
        var wfPlainD: CompletableDeferred<List<String>>? = null
        var curWfD: CompletableDeferred<String?>? = null
        var dispD: CompletableDeferred<List<InstalledApp>>? = null
        return try {
            ensureAuthNotifyEnabled()
            // 1. Query 0x00A0 (all apps + watchfaces mixed, plaintext by default)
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
                val listD = CompletableDeferred<List<String>>()
                wfListD = listD
                watchfaceListDeferred = listD
                onLog(LogLevel.TX, "WF", "请求表盘列表 (0x0023, enc=true)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_WATCHFACES,
                        WatchfaceProtocol.buildGetWatchfaceList(),
                        encrypt = true
                    )
                }
                var wfList = withTimeoutOrNull(3_000) { listD.await() }
                if (wfList == null) {
                    // Fallback: try plaintext in case Band 7 OS 2.2.x expects unencrypted 0x0023
                    val plainD = CompletableDeferred<List<String>>()
                    wfPlainD = plainD
                    watchfaceListDeferred = plainD
                    onLog(LogLevel.TX, "WF", "0x0023 加密查询无响应，尝试明文重试...")
                    runCatching {
                        sendChunked(
                            HuamiConstants.ENDPOINT_WATCHFACES,
                            WatchfaceProtocol.buildGetWatchfaceList(),
                            encrypt = false
                        )
                    }
                    wfList = withTimeoutOrNull(2_500) { plainD.await() }
                }
                if (wfList != null) {
                    wfIds = wfList.toSet()
                    wfSucceeded = true
                } else {
                    onLog(LogLevel.WARN, "WF", "0x0023 未响应，将改用 0x0026 应用菜单差集区分表盘与小程序")
                }

                val curD = CompletableDeferred<String?>()
                curWfD = curD
                currentWatchfaceDeferred = curD
                onLog(LogLevel.TX, "WF", "查询当前使用表盘 (0x0023)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_WATCHFACES,
                        WatchfaceProtocol.buildGetCurrentWatchface(),
                        encrypt = true
                    )
                }
                currentWfId = withTimeoutOrNull(3_000) { curD.await() }
            } else {
                onLog(LogLevel.INFO, "WF", "共存/免密模式跳过加密端点 0x0023 / 0x0026，避免覆盖官方 App 会话")
            }

            // 3. Query 0x0026 display items (encrypted, apps drawer only)
            var displaySucceeded = false
            val itemsFrom26 = if (currentAuthMode == AuthMode.AUTH_KEY) {
                val d = CompletableDeferred<List<InstalledApp>>()
                dispD = d
                displayItemsDeferred = d
                onLog(LogLevel.TX, "DISP", "请求显示列表 (0x0026, enc=true)")
                runCatching {
                    sendChunked(
                        HuamiConstants.ENDPOINT_DISPLAY_ITEMS,
                        DisplayItemsProtocol.buildRequestDisplayItems(),
                        encrypt = true
                    )
                }
                val res = withTimeoutOrNull(4_500) { d.await() }
                if (res != null) {
                    displaySucceeded = true
                    res
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            Result.success(
                BandInventory(
                    appsFromA0 = appsFromA0,
                    itemsFrom26 = itemsFrom26,
                    watchfaceIds = wfIds,
                    currentWatchfaceId = currentWfId,
                    watchfaceQuerySucceeded = wfSucceeded,
                    displayItemsQuerySucceeded = displaySucceeded
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            Result.failure(err)
        } finally {
            if (appsListDeferred === appsD) appsListDeferred = null
            if (displayItemsDeferred === dispD) displayItemsDeferred = null
            if (watchfaceListDeferred === wfListD || watchfaceListDeferred === wfPlainD) {
                watchfaceListDeferred = null
            }
            if (currentWatchfaceDeferred === curWfD) currentWatchfaceDeferred = null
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
            onLog(LogLevel.TX, "WF", "切换当前表盘: 0x${String.format(Locale.US, "%08X", watchfaceIdInt)}")
            sendChunked(
                HuamiConstants.ENDPOINT_WATCHFACES,
                WatchfaceProtocol.buildSetWatchface(watchfaceIdInt),
                encrypt = true
            )
            // Keep ACK window open briefly for SetAck, then close it
            watchfaceSetTimeoutJob?.cancel()
            watchfaceSetTimeoutJob = scope.launch {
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
            return Result.failure(IllegalStateException("请先在「手环」页连接并认证手环"))
        }
        val hex = String.format(Locale.US, "%08X", appIdInt)
        val ackD = CompletableDeferred<AppsEvent.DeleteAck>()
        return try {
            ensureAuthNotifyEnabled()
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
                    error("手环返回卸载失败状态 (0x${String.format(Locale.US, "%02X", ack.status)})")
                }
                Result.success(true)
            } else {
                onLog(LogLevel.WARN, "APPS", "未收到显式卸载回执，部分手环 7 固件会静默执行卸载")
                Result.success(false)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            Result.failure(err)
        } finally {
            if (deleteAckDeferred === ackD) deleteAckDeferred = null
        }
    }

    private suspend fun sendDataWindow(data: ByteArray, offset: Int, chunkLength: Int) {
        val target = charFwData ?: error("数据特征 1532 不可用")
        val canWriteNoResponse =
            (target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        val writeType = if (canWriteNoResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        val packets = TransferProtocol.sliceWindow(data, offset, chunkLength, currentMtu)
        gattMutex.withLock {
            val g = gatt ?: error("GATT 已断开")
            for (pkt in packets) {
                if (cancelInstallRequested) error("用户已取消安装")
                writeCharacteristicLocked(g, target, pkt, writeType)
            }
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
        val writeType = if (withResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        gattMutex.withLock {
            val g = gatt ?: error("GATT 已断开")
            writeCharacteristicLocked(g, char, value, writeType)
        }
    }

    private suspend fun writeCharacteristicLocked(
        g: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int
    ) {
        val backoffsMs = longArrayOf(20L, 40L, 80L, 120L, 160L, 200L)
        var lastErrorCode = -1
        for (attempt in 0..backoffsMs.size) {
            if (gatt !== g) error("GATT 已断开")
            val d = CompletableDeferred<Int>()
            writeDeferred = d

            val started: Boolean
            val retryableBusy: Boolean
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val code = g.writeCharacteristic(char, value, writeType)
                lastErrorCode = code
                started = code == BluetoothStatusCodes.SUCCESS
                retryableBusy = code == BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY
            } else {
                @Suppress("DEPRECATION")
                char.writeType = writeType
                @Suppress("DEPRECATION")
                char.value = value
                @Suppress("DEPRECATION")
                started = g.writeCharacteristic(char)
                retryableBusy = !started
            }

            if (started) {
                val status = try {
                    withTimeout(5_000) { d.await() }
                } finally {
                    if (writeDeferred === d) writeDeferred = null
                }
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    error("BLE 写入失败 (status=$status)")
                }
                return
            }

            if (writeDeferred === d) writeDeferred = null
            if (!retryableBusy || attempt == backoffsMs.size) {
                val suffix = if (lastErrorCode >= 0) ", code=$lastErrorCode" else ""
                error("BLE 写入请求被系统拒绝 (${char.uuid.toString().substring(4, 8)}$suffix)")
            }
            delay(backoffsMs[attempt])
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
            val backoffsMs = longArrayOf(40L, 80L, 120L, 160L)
            for (attempt in 0..backoffsMs.size) {
                if (gatt !== g) error("GATT 已断开")
                val d = CompletableDeferred<Int>()
                descriptorDeferred = d
                val started: Boolean
                val retryableBusy: Boolean
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val code = g.writeDescriptor(cccd, value)
                    started = code == BluetoothStatusCodes.SUCCESS
                    retryableBusy = code == BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = value
                    @Suppress("DEPRECATION")
                    started = g.writeDescriptor(cccd)
                    retryableBusy = !started
                }
                if (started) {
                    val status = try {
                        withTimeout(5_000) { d.await() }
                    } finally {
                        if (descriptorDeferred === d) descriptorDeferred = null
                    }
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        error("CCCD 确认失败 (status=$status)")
                    }
                    return
                }
                if (descriptorDeferred === d) descriptorDeferred = null
                if (!retryableBusy || attempt == backoffsMs.size) {
                    error("写入 CCCD 失败")
                }
                delay(backoffsMs[attempt])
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
                if (!g.readCharacteristic(char)) {
                    if (readDeferred === d) readDeferred = null
                    return null
                }
                try {
                    withTimeoutOrNull(3_000) { d.await() }
                } finally {
                    if (readDeferred === d) readDeferred = null
                }
            }
        }.getOrNull()
    }

    fun disconnect() {
        cancelInstallRequested = true
        disconnectInternal()
        onStateChanged(ConnectionState.DISCONNECTED, "已断开连接")
    }

    private fun failPendingOperations(ex: Throwable) {
        connectDeferred?.completeExceptionally(ex); connectDeferred = null
        servicesDeferred?.completeExceptionally(ex); servicesDeferred = null
        mtuDeferred?.complete(currentMtu); mtuDeferred = null
        phyDeferred?.complete(currentTxPhy to currentRxPhy); phyDeferred = null
        writeDeferred?.completeExceptionally(ex); writeDeferred = null
        descriptorDeferred?.completeExceptionally(ex); descriptorDeferred = null
        readDeferred?.complete(null); readDeferred = null
        authResultDeferred?.complete(Result.failure(ex)); authResultDeferred = null
        fwControlChannel?.close(ex); fwControlChannel = null
        appsListDeferred?.completeExceptionally(ex); appsListDeferred = null
        displayItemsDeferred?.completeExceptionally(ex); displayItemsDeferred = null
        watchfaceListDeferred?.completeExceptionally(ex); watchfaceListDeferred = null
        currentWatchfaceDeferred?.completeExceptionally(ex); currentWatchfaceDeferred = null
        deleteAckDeferred?.completeExceptionally(ex); deleteAckDeferred = null
    }

    private fun disconnectInternal() {
        connectionGeneration.incrementAndGet()
        watchfaceSetTimeoutJob?.cancel()
        watchfaceSetTimeoutJob = null
        isAuthenticated = false
        isStabilized = false
        authNotifyEnabled = false
        fwControlNotifyEnabled = false
        watchfaceSetPending = false
        appsServiceEncrypted = false
        currentTxPhy = BluetoothDevice.PHY_LE_1M
        currentRxPhy = BluetoothDevice.PHY_LE_1M
        encoder.reset()
        decoder.reset()
        updateAuthMode(AuthMode.NONE)
        failPendingOperations(IllegalStateException("手环连接已断开"))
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
