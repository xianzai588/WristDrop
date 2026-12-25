package com.band7.installer.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.band7.installer.ble.BleClient
import com.band7.installer.ble.BlePermissions
import com.band7.installer.ble.BleScanner
import com.band7.installer.data.AppRegistryStore
import com.band7.installer.data.CloudBandDevice
import com.band7.installer.data.DeviceStore
import com.band7.installer.data.HuamiCloudClient
import com.band7.installer.data.LocalAppRecord
import com.band7.installer.model.AuthMode
import com.band7.installer.model.BatchItemStatus
import com.band7.installer.model.BatchQueueUtils
import com.band7.installer.model.BatchUninstallProgress
import com.band7.installer.model.BatchUninstallTarget
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallProgress
import com.band7.installer.model.InstallQueueItem
import com.band7.installer.model.InstallerUiState
import com.band7.installer.model.LogEntry
import com.band7.installer.model.LogLevel
import com.band7.installer.model.SavedDevice
import com.band7.installer.protocol.AuthKeyLogParser
import com.band7.installer.protocol.Band7SystemApps
import com.band7.installer.protocol.ByteUtils
import com.band7.installer.protocol.ExtractedAuthEntry
import com.band7.installer.protocol.InstallMode
import com.band7.installer.protocol.InstalledApp
import com.band7.installer.protocol.InstalledType
import com.band7.installer.protocol.PackageParser
import com.band7.installer.protocol.ParsedPackage
import com.band7.installer.protocol.ZeppOsAppsProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

class InstallerViewModel(application: Application) : AndroidViewModel(application) {
    private val deviceStore = DeviceStore(application)
    private val appRegistry = AppRegistryStore(application)
    private val scanner = BleScanner(application)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)

    private val _uiState = MutableStateFlow(
        InstallerUiState(
            savedDevices = deviceStore.loadDevices().map { normalizeSavedDeviceName(it) },
            localAppRecords = appRegistry.loadRecords(),
            requestHighMtu = deviceStore.getHighMtuEnabled(),
            allowStandaloneAuth = deviceStore.getStandaloneAuthEnabled(),
            missingPermissions = !BlePermissions.hasAllPermissions(application)
        )
    )
    val uiState: StateFlow<InstallerUiState> = _uiState.asStateFlow()

    private val _importedEntries = MutableStateFlow<List<ExtractedAuthEntry>>(emptyList())
    val importedEntries: StateFlow<List<ExtractedAuthEntry>> = _importedEntries.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val bleClient = BleClient(
        context = application,
        onStateChanged = { state, msg ->
            _uiState.update { it.copy(connectionState = state, statusMessage = msg) }
        },
        onDeviceInfoChanged = { info ->
            _uiState.update { it.copy(deviceInfo = info) }
        },
        onLog = { level, tag, msg -> addLog(level, tag, msg) },
        onAuthModeChanged = { mode ->
            _uiState.update { it.copy(authMode = mode) }
        }
    )

    private var scanJob: Job? = null
    private var connectJob: Job? = null
    private var installJob: Job? = null
    private var uninstallJob: Job? = null
    @Volatile
    private var batchInstallCancelled: Boolean = false
    @Volatile
    private var batchUninstallCancelled: Boolean = false
    private var pendingDeviceConnectAfterPermission: SavedDevice? = null
    private var pendingScanAfterPermission: Boolean = false
    private var lastRawAppsA0: List<InstalledApp> = emptyList()
    private var lastRawItems26: List<InstalledApp> = emptyList()
    private var lastWatchfaceIds: Set<String> = emptySet()
    private var lastCurrentWatchfaceId: String? = null
    private var lastWatchfaceQuerySucceeded: Boolean = false
    private var lastDisplayItemsQuerySucceeded: Boolean = false

    private fun normalizeSavedDeviceName(device: SavedDevice): SavedDevice {
        val fixed = HuamiCloudClient.humanDeviceName(device.name, device.name)
        return if (fixed != device.name && device.name.all { it.isDigit() }) {
            val updated = device.copy(name = fixed)
            deviceStore.saveDevice(updated)
            updated
        } else {
            device
        }
    }

    init {
        if (BlePermissions.hasAllPermissions(application)) {
            refreshBondedDevices()
        }
        addLog(LogLevel.INFO, "SYS", "腕落已启动（手环 / 安装 / 管理）")
    }

    fun onPermissionsUpdated() {
        val granted = BlePermissions.hasAllPermissions(getApplication())
        _uiState.update { it.copy(missingPermissions = !granted) }
        if (granted) {
            refreshBondedDevices()
            addLog(LogLevel.INFO, "PERM", "蓝牙权限已授予")
            val pendingDevice = pendingDeviceConnectAfterPermission
            val pendingScan = pendingScanAfterPermission
            pendingDeviceConnectAfterPermission = null
            pendingScanAfterPermission = false
            when {
                pendingDevice != null -> connectDevice(pendingDevice)
                pendingScan -> startScan()
            }
        } else {
            pendingDeviceConnectAfterPermission = null
            pendingScanAfterPermission = false
        }
    }

    fun requestScanOrRemember() {
        if (!BlePermissions.hasAllPermissions(getApplication())) {
            pendingScanAfterPermission = true
            pendingDeviceConnectAfterPermission = null
            return
        }
        startScan()
    }

    fun requestConnectOrRemember(device: SavedDevice): Boolean {
        if (!BlePermissions.hasAllPermissions(getApplication())) {
            pendingDeviceConnectAfterPermission = device
            pendingScanAfterPermission = false
            return false
        }
        connectDevice(device)
        return true
    }

    fun refreshBondedDevices() {
        if (!BlePermissions.hasAllPermissions(getApplication())) return
        val bonded = scanner.getBondedDevices()
        _uiState.update { it.copy(bondedDevices = bonded) }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    private fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun addLog(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(
            timestamp = LocalTime.now().format(timeFormatter),
            level = level,
            tag = tag,
            message = message
        )
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(MAX_LOGS))
        }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
    }

    fun setHighMtuEnabled(enabled: Boolean) {
        deviceStore.setHighMtuEnabled(enabled)
        _uiState.update { it.copy(requestHighMtu = enabled) }
        addLog(
            LogLevel.INFO,
            "CFG",
            "高速传输模式已${if (enabled) "开启 (高 MTU / 2M PHY / 高优先级)" else "关闭 (标准兼容)"}"
        )
    }

    fun setStandaloneAuthEnabled(enabled: Boolean) {
        deviceStore.setStandaloneAuthEnabled(enabled)
        _uiState.update { it.copy(allowStandaloneAuth = enabled) }
        addLog(LogLevel.INFO, "CFG", "无官方 App 独立连接模式已${if (enabled) "开启" else "关闭"}")
    }

    fun startScan() {
        if (!BlePermissions.hasAllPermissions(getApplication())) {
            _uiState.update { it.copy(missingPermissions = true) }
            showToast("请先授予蓝牙扫描与连接权限")
            return
        }
        if (!scanner.isBluetoothEnabled()) {
            showToast("请先开启手机蓝牙")
            return
        }
        stopScan()
        _uiState.update { it.copy(isScanning = true, scannedDevices = emptyList()) }
        addLog(LogLevel.INFO, "SCAN", "开始扫描附近的小米手环 7...")
        scanJob = viewModelScope.launch {
            scanner.scanDevices()
                .catch { err ->
                    addLog(LogLevel.ERROR, "SCAN", err.message ?: "扫描出错")
                    showToast(err.message ?: "扫描失败")
                    _uiState.update { it.copy(isScanning = false) }
                }
                .collect { list ->
                    _uiState.update { it.copy(scannedDevices = list) }
                }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (_uiState.value.isScanning) {
            _uiState.update { it.copy(isScanning = false) }
            addLog(LogLevel.INFO, "SCAN", "已停止扫描")
        }
    }

    fun handleXiaomiOAuthCode(code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudLoading = true, cloudError = null, cloudDevices = emptyList()) }
            addLog(LogLevel.INFO, "OAUTH", "正在用小米授权码获取手环列表...")
            HuamiCloudClient.fetchDevicesWithOAuthCode(code)
                .onSuccess { list ->
                    _uiState.update { it.copy(isCloudLoading = false, cloudDevices = list, cloudError = null) }
                    addLog(LogLevel.INFO, "OAUTH", "查询到 ${list.size} 台设备")
                    if (list.size == 1) {
                        onCloudDeviceBound(list.first())
                        _uiState.update { it.copy(cloudDevices = emptyList()) }
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "获取设备失败"
                    _uiState.update { it.copy(isCloudLoading = false, cloudError = msg) }
                    addLog(LogLevel.ERROR, "OAUTH", msg)
                    showToast("未在云端找到设备，请查看提示")
                }
        }
    }

    fun loginWithZeppEmail(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudLoading = true, cloudError = null, cloudDevices = emptyList()) }
            addLog(LogLevel.INFO, "OAUTH", "正在使用 Zepp 邮箱登录...")
            HuamiCloudClient.fetchDevicesWithZeppEmail(email, password)
                .onSuccess { list ->
                    _uiState.update { it.copy(isCloudLoading = false, cloudDevices = list, cloudError = null) }
                    if (list.size == 1) {
                        onCloudDeviceBound(list.first())
                        _uiState.update { it.copy(cloudDevices = emptyList()) }
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Zepp 邮箱登录失败"
                    _uiState.update { it.copy(isCloudLoading = false, cloudError = msg) }
                    addLog(LogLevel.ERROR, "OAUTH", msg)
                    showToast(msg)
                }
        }
    }

    fun clearCloudDialog() {
        _uiState.update { it.copy(isCloudLoading = false, cloudDevices = emptyList(), cloudError = null) }
    }

    fun onCloudDeviceBound(cloud: CloudBandDevice) {
        val device = SavedDevice(
            name = cloud.name,
            mac = cloud.mac,
            authKey = cloud.authKey,
            lastUsedAt = System.currentTimeMillis()
        )
        val updated = deviceStore.saveDevice(device)
        _uiState.update { it.copy(savedDevices = updated, cloudDevices = emptyList(), cloudError = null) }
        addLog(LogLevel.INFO, "OAUTH", "已通过账号获取并绑定: ${cloud.name} (${cloud.mac})")
        connectDevice(device)
    }

    fun onUninstallTabOpened() {
        val state = _uiState.value
        if (state.connectionState == ConnectionState.READY && state.installedApps.isEmpty() && !state.isLoadingApps) {
            loadInstalledApps()
        }
    }

    fun saveAndBindDevice(
        name: String,
        macInput: String,
        authKeyInput: String,
        connectNow: Boolean
    ): String? {
        val mac = ByteUtils.normalizeMac(macInput)
            ?: return "MAC 地址格式无效，示例: AA:BB:CC:DD:EE:FF"
        val trimmedKey = authKeyInput.trim()
        val authKey = if (trimmedKey.isEmpty()) {
            ""
        } else {
            ByteUtils.normalizeAuthKey(trimmedKey)
                ?: return "AuthKey 格式无效（需 32 位 Hex，也可留空走蓝牙地址免密直连）"
        }
        val finalName = name.trim().ifBlank { "小米手环 7" }

        val device = SavedDevice(
            name = finalName,
            mac = mac,
            authKey = authKey,
            lastUsedAt = System.currentTimeMillis()
        )
        val updated = deviceStore.saveDevice(device)
        _uiState.update { it.copy(savedDevices = updated) }
        addLog(
            LogLevel.INFO,
            "BIND",
            "已保存设备: $finalName ($mac, ${if (authKey.isNotEmpty()) "AuthKey 模式" else "蓝牙地址免密直连"})"
        )

        if (connectNow) {
            connectDevice(device)
        } else {
            showToast("已保存手环 $finalName")
        }
        return null
    }

    fun unbindLocalDevice(mac: String) {
        val updated = deviceStore.removeDevice(mac)
        _uiState.update { it.copy(savedDevices = updated) }
        if (_uiState.value.activeDevice?.mac.equals(mac, ignoreCase = true)) {
            disconnect()
        }
        showToast("已移除本地绑定记录（不影响官方 App 绑定）")
    }

    fun connectDevice(device: SavedDevice) {
        if (!BlePermissions.hasAllPermissions(getApplication())) {
            _uiState.update { it.copy(missingPermissions = true) }
            showToast("请先授予蓝牙连接权限")
            return
        }
        stopScan()
        connectJob?.cancel()
        installJob?.cancel()
        installJob = null
        lastRawAppsA0 = emptyList()
        lastRawItems26 = emptyList()
        lastWatchfaceIds = emptySet()
        lastCurrentWatchfaceId = null
        lastWatchfaceQuerySucceeded = false
        lastDisplayItemsQuerySucceeded = false
        val updatedList = deviceStore.saveDevice(device.copy(lastUsedAt = System.currentTimeMillis()))
        _uiState.update {
            it.copy(
                activeDevice = device,
                savedDevices = updatedList,
                installedApps = emptyList(),
                currentWatchfaceIdHex = null,
                appsStatusHint = null,
                installProgress = InstallProgress()
            )
        }
        connectJob = viewModelScope.launch {
            bleClient.connectAndAuth(
                mac = device.mac,
                authKeyHex = device.authKey.takeIf { it.isNotBlank() },
                requestHighMtu = _uiState.value.requestHighMtu,
                allowStandaloneAuth = _uiState.value.allowStandaloneAuth
            ).onSuccess { res ->
                if (res.currentWatchfaceId != null) {
                    lastCurrentWatchfaceId = res.currentWatchfaceId
                }
                _uiState.update {
                    it.copy(
                        authMode = res.authMode,
                        currentWatchfaceIdHex = res.currentWatchfaceId
                    )
                }
                val tip = if (res.authMode == AuthMode.AUTH_KEY) {
                    "已连接并稳定（独立模式）"
                } else {
                    "已连接并稳定，可开始安装"
                }
                showToast(tip)
            }.onFailure { err ->
                _uiState.update { it.copy(authMode = AuthMode.NONE) }
                showToast(err.message ?: "连接失败")
            }
        }
    }

    fun reAuthenticate() {
        viewModelScope.launch {
            bleClient.reAuthenticate()
                .onSuccess { showToast("重新认证成功") }
                .onFailure { err -> showToast(err.message ?: "重新认证失败") }
        }
    }

    fun disconnect() {
        val wasFullAuth = _uiState.value.authMode == AuthMode.AUTH_KEY
        batchInstallCancelled = true
        batchUninstallCancelled = true
        connectJob?.cancel()
        connectJob = null
        installJob?.cancel()
        installJob = null
        uninstallJob?.cancel()
        uninstallJob = null
        lastRawAppsA0 = emptyList()
        lastRawItems26 = emptyList()
        lastWatchfaceIds = emptySet()
        lastCurrentWatchfaceId = null
        lastWatchfaceQuerySucceeded = false
        lastDisplayItemsQuerySucceeded = false
        bleClient.disconnect()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                authMode = AuthMode.NONE,
                installProgress = InstallProgress(),
                installedApps = emptyList(),
                currentWatchfaceIdHex = null,
                isUninstalling = false,
                batchUninstallProgress = BatchUninstallProgress(),
                appsStatusHint = null
            )
        }
        if (wasFullAuth) {
            addLog(LogLevel.WARN, "CONN", "此前使用了独立 AuthKey 认证；若官方 App 设置或小爱同学异常，请开关一次手机蓝牙")
            showToast("已断开；若官方 App 设置或小爱异常，请开关一次蓝牙")
        }
    }

    fun parsePastedAuthText(text: String) {
        val found = AuthKeyLogParser.parse(text)
        if (found.isEmpty()) {
            val direct = ByteUtils.normalizeAuthKey(text)
            if (direct != null) {
                _importedEntries.value = listOf(ExtractedAuthEntry(authKey = direct, mac = null, model = null))
                return
            }
            showToast("未识别到有效的 AuthKey，请粘贴包含 authKey= 或 32 位 Hex 的文本")
            return
        }
        _importedEntries.value = found
        addLog(LogLevel.INFO, "LOGKEY", "从粘贴文本中提取到 ${found.size} 条 AuthKey")
    }

    fun onLogFilePicked(uri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val entries = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = resolver.openInputStream(uri)?.use {
                        readBytesLimited(it, MAX_LOG_FILE_BYTES, "日志文件超过 32 MB，请选择导出的手环诊断日志")
                    } ?: error("无法读取日志文件")
                    AuthKeyLogParser.parseBytes(bytes)
                }
            }
            entries.onSuccess { found ->
                if (found.isEmpty()) {
                    showToast("未在日志中找到密钥（支持小米运动健康导出的 .zip 或 .log）")
                    addLog(LogLevel.WARN, "LOGKEY", "所选日志未匹配到 authKey / encryptKey")
                } else {
                    _importedEntries.value = found
                    addLog(LogLevel.INFO, "LOGKEY", "从日志中提取到 ${found.size} 条密钥")
                }
            }.onFailure { err ->
                showToast(err.message ?: "读取日志失败")
            }
        }
    }

    fun clearImportedEntries() {
        _importedEntries.value = emptyList()
    }

    fun onPackageFilePicked(uri: Uri) {
        onPackageFilesPicked(listOf(uri), append = false)
    }

    fun onPackageFilesPicked(uris: List<Uri>, append: Boolean = false) {
        if (uris.isEmpty()) return
        if (_uiState.value.installProgress.isActive) {
            showToast("正在安装中，请等待完成或取消后再修改队列")
            return
        }
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val parsedList = ArrayList<ParsedPackage>(uris.size)
            val failedErrors = ArrayList<String>()

            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val fileName = queryDisplayName(uri) ?: "package.bin"
                    val res = runCatching {
                        val bytes = resolver.openInputStream(uri)?.use {
                            readBytesLimited(it, MAX_PACKAGE_FILE_BYTES, "文件超过 32 MB，可能不是小米手环 7 的安装包")
                        } ?: error("无法读取所选文件")
                        PackageParser.parse(fileName, bytes).getOrThrow()
                    }
                    res.onSuccess { parsedList.add(it) }
                        .onFailure { err ->
                            failedErrors.add("$fileName: ${err.message ?: "解析失败"}")
                        }
                }
            }

            if (parsedList.isEmpty()) {
                val firstErr = failedErrors.firstOrNull() ?: "文件解析失败"
                addLog(LogLevel.ERROR, "PKG", firstErr)
                showToast(firstErr)
                return@launch
            }

            val existing = _uiState.value.installQueue
            val merged = BatchQueueUtils.mergeInstallQueue(
                existing = existing,
                incoming = parsedList,
                append = append
            )

            _uiState.update {
                val first = merged.queue.firstOrNull()
                it.copy(
                    installQueue = merged.queue,
                    selectedPackage = first?.pkg,
                    selectedMode = first?.mode ?: InstallMode.WATCHFACE_OR_MB7_BIN,
                    installProgress = InstallProgress()
                )
            }

            if (parsedList.size == 1 && !append && failedErrors.isEmpty()) {
                val pkg = parsedList.first()
                addLog(
                    LogLevel.INFO,
                    "PKG",
                    "已加载: ${pkg.fileName} (${ByteUtils.formatSize(pkg.sizeBytes.toLong())}, CRC32=${pkg.crc32Hex}, 模式=${pkg.detectedMode.shortLabel})"
                )
            } else {
                addLog(
                    LogLevel.INFO,
                    "PKG",
                    "队列已更新：新增 ${merged.addedCount} 个，共 ${merged.queue.size} 个" +
                        (if (merged.duplicateCount > 0) "，忽略重复 ${merged.duplicateCount} 个" else "") +
                        (if (failedErrors.isNotEmpty()) "，解析失败 ${failedErrors.size} 个" else "")
                )
                val toast = buildString {
                    append("已加入 ${merged.addedCount} 个安装包（队列共 ${merged.queue.size} 个）")
                    if (merged.duplicateCount > 0) append("，跳过 ${merged.duplicateCount} 个重复")
                    if (failedErrors.isNotEmpty()) append("，${failedErrors.size} 个解析失败")
                }
                showToast(toast)
            }
            failedErrors.forEach { addLog(LogLevel.ERROR, "PKG", it) }
        }
    }

    fun selectMode(mode: InstallMode) {
        _uiState.update { state ->
            val updatedQueue = if (state.installQueue.size == 1) {
                listOf(state.installQueue.first().copy(mode = mode))
            } else {
                state.installQueue
            }
            state.copy(selectedMode = mode, installQueue = updatedQueue)
        }
    }

    fun selectQueueItemMode(itemId: String, mode: InstallMode) {
        _uiState.update { state ->
            val updated = state.installQueue.map { item ->
                if (item.id == itemId) item.copy(mode = mode) else item
            }
            val first = updated.firstOrNull()
            state.copy(
                installQueue = updated,
                selectedPackage = first?.pkg,
                selectedMode = first?.mode ?: state.selectedMode
            )
        }
    }

    fun removeQueueItem(itemId: String) {
        if (_uiState.value.installProgress.isActive) return
        _uiState.update { state ->
            val updated = state.installQueue.filterNot { it.id == itemId }
            val first = updated.firstOrNull()
            state.copy(
                installQueue = updated,
                selectedPackage = first?.pkg,
                selectedMode = first?.mode ?: InstallMode.WATCHFACE_OR_MB7_BIN,
                installProgress = InstallProgress()
            )
        }
    }

    fun clearPackage() {
        if (_uiState.value.installProgress.isActive) return
        _uiState.update {
            it.copy(
                selectedPackage = null,
                installQueue = emptyList(),
                installProgress = InstallProgress()
            )
        }
    }

    private fun updateQueueItemStatus(itemId: String, status: BatchItemStatus, errorText: String? = null) {
        _uiState.update { state ->
            state.copy(
                installQueue = state.installQueue.map { item ->
                    if (item.id == itemId) item.copy(status = status, errorText = errorText) else item
                }
            )
        }
    }

    private fun recordInstalledPackage(pkg: ParsedPackage, mode: InstallMode): String? {
        if (mode == InstallMode.FIRMWARE_UIHH) return null
        val normalizedAppId = pkg.appId?.let { raw ->
            ZeppOsAppsProtocol.parseAppIdInput(raw)?.let { String.format("%08X", it) }
        }
        val recordId = UUID.randomUUID().toString()
        val iconPath = pkg.iconBytes?.let {
            appRegistry.saveIcon(normalizedAppId ?: recordId, it)
        }
        val previewPath = pkg.previewBytes?.let {
            appRegistry.saveIcon("${normalizedAppId ?: recordId}_preview", it)
        }
        val record = LocalAppRecord(
            id = recordId,
            name = pkg.displayTitle,
            fileName = pkg.fileName,
            description = pkg.appDescription ?: pkg.summary,
            author = pkg.appAuthor,
            kindLabel = pkg.kind.label,
            appIdHex = normalizedAppId,
            version = pkg.appVersion,
            sizeBytes = pkg.sizeBytes,
            modeByte = mode.modeByte.toInt() and 0xFF,
            iconPath = iconPath,
            previewPath = previewPath,
            installedAt = System.currentTimeMillis()
        )
        val records = appRegistry.addRecord(record)
        _uiState.update { it.copy(localAppRecords = records) }
        return recordId
    }

    fun startInstall(retryFailedOnly: Boolean = false) {
        val state = _uiState.value
        val rawQueue = state.installQueue.ifEmpty {
            state.selectedPackage?.let {
                listOf(InstallQueueItem(id = UUID.randomUUID().toString(), pkg = it, mode = state.selectedMode))
            }.orEmpty()
        }
        if (rawQueue.isEmpty()) {
            showToast("请先选择要安装的 .bin / .zip / .zab 文件")
            return
        }
        if (state.connectionState.isBusyConnecting) {
            showToast("正在稳定连接，请稍候...")
            return
        }
        if (state.connectionState != ConnectionState.READY) {
            showToast("请先在「手环」页连接并认证小米手环 7")
            return
        }

        val preparedQueue = if (retryFailedOnly) {
            rawQueue.map { item ->
                if (item.status == BatchItemStatus.FAILED || item.status == BatchItemStatus.PENDING) {
                    item.copy(status = BatchItemStatus.PENDING, errorText = null)
                } else {
                    item
                }
            }
        } else {
            rawQueue.map { it.copy(status = BatchItemStatus.PENDING, errorText = null) }
        }

        val itemsToRun = preparedQueue.filter { it.status == BatchItemStatus.PENDING }
        if (itemsToRun.isEmpty()) {
            showToast("队列中没有需要安装的项目")
            return
        }

        val isMultiBatch = preparedQueue.size > 1
        val beforeThirdPartyIds = lastRawAppsA0.plus(lastRawItems26)
            .filterNot { Band7SystemApps.isSystemApp(it.appIdHex) }
            .map { it.appIdHex }
            .toSet()

        batchInstallCancelled = false
        installJob?.cancel()
        installJob = viewModelScope.launch {
            _uiState.update {
                val first = preparedQueue.firstOrNull()
                it.copy(
                    installQueue = preparedQueue,
                    selectedPackage = first?.pkg,
                    selectedMode = first?.mode ?: it.selectedMode
                )
            }

            val totalToRun = itemsToRun.size
            var succeeded = 0
            var failed = 0
            var skipped = 0
            var lastErrorMsg: String? = null
            var singleSavedRecordId: String? = null
            var singlePkgHadNoId = false
            var connectionLostMidBatch = false

            for ((idx, item) in itemsToRun.withIndex()) {
                if (batchInstallCancelled) break

                val pkg = item.pkg
                val mode = item.mode
                val displayIndex = idx + 1

                // Never auto-flash a firmware package inside a multi-file batch because it reboots the band
                if (isMultiBatch && mode.isDangerous) {
                    skipped++
                    val reason = "固件包会重启手环，已跳过（请单独安装）"
                    updateQueueItemStatus(item.id, BatchItemStatus.SKIPPED, reason)
                    addLog(LogLevel.WARN, "BATCH", "跳过固件包: ${pkg.fileName}")
                    continue
                }

                updateQueueItemStatus(item.id, BatchItemStatus.INSTALLING, null)
                _uiState.update {
                    it.copy(
                        installProgress = InstallProgress(
                            isActive = true,
                            bytesSent = 0,
                            totalBytes = pkg.sizeBytes,
                            stageText = if (isMultiBatch) {
                                "[$displayIndex/$totalToRun] 正在准备 ${pkg.displayTitle}..."
                            } else {
                                "准备开始..."
                            },
                            batchCurrentIndex = displayIndex,
                            batchTotalCount = totalToRun,
                            batchSucceededCount = succeeded,
                            batchFailedCount = failed,
                            batchCurrentName = pkg.displayTitle
                        )
                    )
                }

                val result = try {
                    bleClient.installPackage(
                        pkg = pkg,
                        mode = mode,
                        onProgress = { sent, total, speed, stage ->
                            _uiState.update {
                                it.copy(
                                    installProgress = InstallProgress(
                                        isActive = true,
                                        bytesSent = sent,
                                        totalBytes = total,
                                        speedBytesPerSec = speed,
                                        stageText = stage,
                                        batchCurrentIndex = displayIndex,
                                        batchTotalCount = totalToRun,
                                        batchSucceededCount = succeeded,
                                        batchFailedCount = failed,
                                        batchCurrentName = pkg.displayTitle
                                    )
                                )
                            }
                        }
                    )
                } catch (ce: CancellationException) {
                    throw ce
                }

                if (result.isSuccess) {
                    succeeded++
                    val recId = recordInstalledPackage(pkg, mode)
                    if (!isMultiBatch) {
                        singleSavedRecordId = recId
                        singlePkgHadNoId = pkg.appId == null && mode != InstallMode.FIRMWARE_UIHH
                    }
                    updateQueueItemStatus(item.id, BatchItemStatus.SUCCEEDED, null)

                    // Cooldown between consecutive packages so Band 7 flash commit settles before next 0xD0
                    if (displayIndex < totalToRun && !batchInstallCancelled) {
                        _uiState.update {
                            it.copy(
                                installProgress = it.installProgress.copy(
                                    isActive = true,
                                    bytesSent = pkg.sizeBytes,
                                    totalBytes = pkg.sizeBytes,
                                    speedBytesPerSec = 0f,
                                    stageText = "已完成 $displayIndex/$totalToRun，正在缓冲准备下一个...",
                                    batchSucceededCount = succeeded,
                                    batchFailedCount = failed
                                )
                            )
                        }
                        delay(BATCH_INSTALL_COOLDOWN_MS)
                    }
                } else {
                    val errText = result.exceptionOrNull()?.message ?: "安装失败"
                    if (batchInstallCancelled) {
                        updateQueueItemStatus(item.id, BatchItemStatus.PENDING, null)
                        lastErrorMsg = "用户已取消安装"
                        break
                    }
                    failed++
                    lastErrorMsg = errText
                    updateQueueItemStatus(item.id, BatchItemStatus.FAILED, errText)

                    val connState = _uiState.value.connectionState
                    if (connState == ConnectionState.DISCONNECTED || connState == ConnectionState.ERROR) {
                        connectionLostMidBatch = true
                        break
                    }
                    if (displayIndex < totalToRun) {
                        delay(800)
                    }
                }
            }

            if (!isMultiBatch) {
                val singlePkg = itemsToRun.first().pkg
                if (succeeded == 1) {
                    _uiState.update {
                        it.copy(
                            installProgress = InstallProgress(
                                isActive = false,
                                bytesSent = singlePkg.sizeBytes,
                                totalBytes = singlePkg.sizeBytes,
                                stageText = "安装成功！已记录到「管理」页",
                                isCompleted = true,
                                batchCurrentIndex = 1,
                                batchTotalCount = 1,
                                batchSucceededCount = 1
                            )
                        )
                    }
                    showToast("安装完成！")
                    if (singleSavedRecordId != null && singlePkgHadNoId && beforeThirdPartyIds.isNotEmpty()) {
                        refreshAndAutoLinkSingle(singleSavedRecordId, beforeThirdPartyIds)
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            installProgress = InstallProgress(
                                isActive = false,
                                bytesSent = it.installProgress.bytesSent,
                                totalBytes = singlePkg.sizeBytes,
                                stageText = "安装中断",
                                errorText = lastErrorMsg ?: "安装失败",
                                batchCurrentIndex = 1,
                                batchTotalCount = 1,
                                batchFailedCount = failed
                            )
                        )
                    }
                    showToast(lastErrorMsg ?: "安装失败")
                }
            } else {
                val allFinished = failed == 0 && !batchInstallCancelled && !connectionLostMidBatch
                val summary = when {
                    batchInstallCancelled -> "批量安装已取消（已成功 $succeeded 个，失败 $failed 个）"
                    connectionLostMidBatch -> "连接已断开，剩余项目已暂停（已成功 $succeeded 个，失败 $failed 个）"
                    failed == 0 && skipped == 0 -> "批量安装全部完成，共成功 $succeeded 个"
                    failed == 0 && skipped > 0 -> "批量安装完成：成功 $succeeded 个，跳过固件包 $skipped 个"
                    else -> "批量安装结束：成功 $succeeded 个，失败 $failed 个" +
                        if (skipped > 0) "，跳过 $skipped 个" else ""
                }
                _uiState.update {
                    it.copy(
                        installProgress = InstallProgress(
                            isActive = false,
                            bytesSent = if (allFinished) 1 else 0,
                            totalBytes = 1,
                            stageText = summary,
                            isCompleted = allFinished,
                            errorText = if (allFinished) null else summary,
                            batchCurrentIndex = totalToRun,
                            batchTotalCount = totalToRun,
                            batchSucceededCount = succeeded,
                            batchFailedCount = failed
                        )
                    )
                }
                addLog(if (allFinished) LogLevel.INFO else LogLevel.WARN, "BATCH", summary)
                showToast(summary)
            }
        }
    }

    private suspend fun refreshAndAutoLinkSingle(savedRecordId: String, beforeThirdPartyIds: Set<String>) {
        bleClient.requestInstalledApps().onSuccess { inv ->
            val afterThirdParty = inv.appsFromA0.plus(inv.itemsFrom26)
                .filterNot { Band7SystemApps.isSystemApp(it.appIdHex) }
                .map { it.appIdHex }
                .toSet()
            val newIds = afterThirdParty - beforeThirdPartyIds
            if (newIds.size == 1) {
                val newId = newIds.first()
                val updated = appRegistry.linkRecordToAppId(savedRecordId, newId)
                _uiState.update { it.copy(localAppRecords = updated) }
                addLog(LogLevel.INFO, "REG", "已自动关联新装 ID: $newId")
            }
            lastRawAppsA0 = inv.appsFromA0
            lastRawItems26 = inv.itemsFrom26
            lastWatchfaceIds = inv.watchfaceIds
            lastCurrentWatchfaceId = inv.currentWatchfaceId
            lastWatchfaceQuerySucceeded = inv.watchfaceQuerySucceeded
            lastDisplayItemsQuerySucceeded = inv.displayItemsQuerySucceeded
            rebuildMergedApps()
        }
    }

    fun cancelInstall() {
        batchInstallCancelled = true
        bleClient.cancelInstall()
        addLog(LogLevel.WARN, "INST", "正在取消安装...")
    }

    fun loadInstalledApps() {
        if (_uiState.value.connectionState != ConnectionState.READY) {
            showToast("请先在「手环」页连接小米手环 7")
            return
        }
        if (_uiState.value.isLoadingApps) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true, appsStatusHint = "正在读取并区分小程序与表盘...") }
            bleClient.requestInstalledApps()
                .onSuccess { inv ->
                    lastRawAppsA0 = inv.appsFromA0
                    lastRawItems26 = inv.itemsFrom26
                    lastWatchfaceIds = inv.watchfaceIds
                    lastCurrentWatchfaceId = inv.currentWatchfaceId
                    lastWatchfaceQuerySucceeded = inv.watchfaceQuerySucceeded
                    lastDisplayItemsQuerySucceeded = inv.displayItemsQuerySucceeded
                    if (inv.currentWatchfaceId != null) {
                        _uiState.update { it.copy(currentWatchfaceIdHex = inv.currentWatchfaceId) }
                    }
                    rebuildMergedApps()
                    val merged = _uiState.value.installedApps
                    val appCount = merged.count { it.type == InstalledType.APP }
                    val wfCount = merged.count { it.type == InstalledType.WATCHFACE }
                    val unkCount = merged.count { it.type == InstalledType.UNKNOWN }
                    val hint = when {
                        merged.isEmpty() -> "未读取到手环列表，可查看本地安装记录或手动输入 ID 卸载"
                        inv.watchfaceQuerySucceeded -> "已读取：$appCount 个小程序 · $wfCount 个表盘"
                        inv.displayItemsQuerySucceeded -> "已按手环应用菜单区分：$appCount 个小程序 · $wfCount 个表盘"
                        unkCount > 0 -> "共读取 ${merged.size - merged.count { it.type == InstalledType.SYSTEM }} 项，其中 $unkCount 项未标注类型，点右侧编辑即可归类"
                        else -> "已读取：$appCount 个小程序 · $wfCount 个表盘"
                    }
                    _uiState.update { it.copy(isLoadingApps = false, appsStatusHint = hint) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingApps = false,
                            appsStatusHint = "读取失败: ${err.message}"
                        )
                    }
                    showToast(err.message ?: "读取失败")
                }
        }
    }

    fun activateWatchface(watchfaceIdInt: Int, watchfaceIdHex: String, label: String) {
        viewModelScope.launch {
            bleClient.setActiveWatchface(watchfaceIdInt)
                .onSuccess {
                    lastCurrentWatchfaceId = watchfaceIdHex
                    _uiState.update { it.copy(currentWatchfaceIdHex = watchfaceIdHex) }
                    rebuildMergedApps()
                    showToast("已切换表盘为「$label」")
                }
                .onFailure { err ->
                    showToast(err.message ?: "切换表盘失败")
                }
        }
    }

    private fun rebuildMergedApps() {
        val localMeta = _uiState.value.localAppRecords
            .filter { !it.appIdHex.isNullOrBlank() }
            .associate {
                it.appIdHex!!.uppercase() to Band7SystemApps.LocalAppMeta(
                    name = it.name,
                    installedAt = it.installedAt,
                    description = it.description,
                    author = it.author,
                    kindLabel = it.kindLabel,
                    fileName = it.fileName,
                    sizeBytes = it.sizeBytes,
                    iconPath = it.iconPath,
                    previewPath = it.previewPath
                )
            }
        val merged = Band7SystemApps.mergeAppLists(
            fromAppsService = lastRawAppsA0,
            fromDisplayItems = lastRawItems26,
            localMeta = localMeta,
            watchfaceIds = lastWatchfaceIds,
            currentWatchfaceId = lastCurrentWatchfaceId,
            watchfaceQuerySucceeded = lastWatchfaceQuerySucceeded,
            displayItemsQuerySucceeded = lastDisplayItemsQuerySucceeded
        )
        _uiState.update { it.copy(installedApps = merged) }
    }

    fun saveAppNote(
        appIdHex: String,
        note: String,
        description: String? = null,
        kindLabel: String? = null
    ) {
        val updated = appRegistry.setAppNote(appIdHex, note, description, kindLabel)
        _uiState.update { it.copy(localAppRecords = updated) }
        rebuildMergedApps()
        showToast("已保存备注与分类")
    }

    fun deleteLocalRecord(recordId: String) {
        val updated = appRegistry.removeRecordById(recordId)
        _uiState.update { it.copy(localAppRecords = updated) }
        rebuildMergedApps()
    }

    fun uninstallByAppIdInput(rawInput: String): String? {
        val idInt = ZeppOsAppsProtocol.parseAppIdInput(rawInput)
            ?: return "请输入有效的 App ID（支持十六进制如 0x0000672B 或十进制如 26411）"
        val idHex = String.format("%08X", idInt)
        uninstallApp(idInt, idHex)
        return null
    }

    fun uninstallApp(appIdInt: Int, appIdHex: String) {
        if (_uiState.value.connectionState != ConnectionState.READY) {
            showToast("请先在「手环」页连接小米手环 7")
            return
        }
        if (_uiState.value.isUninstalling) return
        uninstallJob = viewModelScope.launch {
            _uiState.update { it.copy(isUninstalling = true) }
            bleClient.deleteInstalledApp(appIdInt)
                .onSuccess { gotAck ->
                    removeUninstalledLocally(appIdHex)
                    _uiState.update { it.copy(isUninstalling = false) }
                    val msg = if (gotAck) "手环已确认卸载 $appIdHex" else "已发送卸载指令 $appIdHex（请查看手环确认是否已移除）"
                    showToast(msg)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isUninstalling = false) }
                    showToast(err.message ?: "卸载失败")
                }
        }
    }

    private fun removeUninstalledLocally(appIdHex: String) {
        lastRawAppsA0 = lastRawAppsA0.filterNot { it.appIdHex.equals(appIdHex, ignoreCase = true) }
        lastRawItems26 = lastRawItems26.filterNot { it.appIdHex.equals(appIdHex, ignoreCase = true) }
        lastWatchfaceIds = lastWatchfaceIds.filterNot { it.equals(appIdHex, ignoreCase = true) }.toSet()
        val updatedRecords = appRegistry.removeRecordByAppId(appIdHex)
        _uiState.update { it.copy(localAppRecords = updatedRecords) }
        rebuildMergedApps()
    }

    fun uninstallAppsBatch(targets: List<BatchUninstallTarget>) {
        if (_uiState.value.connectionState != ConnectionState.READY) {
            showToast("请先在「手环」页连接小米手环 7")
            return
        }
        if (_uiState.value.isUninstalling) return
        val uniqueTargets = BatchQueueUtils.deduplicateUninstallTargets(targets)
        if (uniqueTargets.isEmpty()) return

        batchUninstallCancelled = false
        uninstallJob?.cancel()
        uninstallJob = viewModelScope.launch {
            val total = uniqueTargets.size
            var completed = 0
            var succeeded = 0
            var failed = 0
            var disconnectedMidBatch = false

            _uiState.update {
                it.copy(
                    isUninstalling = true,
                    batchUninstallProgress = BatchUninstallProgress(
                        isActive = true,
                        completedCount = 0,
                        totalCount = total,
                        currentLabel = uniqueTargets.first().label
                    )
                )
            }
            addLog(LogLevel.INFO, "BATCH", "开始批量卸载，共 $total 项")

            for ((idx, target) in uniqueTargets.withIndex()) {
                if (batchUninstallCancelled) break
                if (_uiState.value.connectionState != ConnectionState.READY) {
                    disconnectedMidBatch = true
                    break
                }

                _uiState.update {
                    it.copy(
                        batchUninstallProgress = it.batchUninstallProgress.copy(
                            isActive = true,
                            completedCount = completed,
                            totalCount = total,
                            succeededCount = succeeded,
                            failedCount = failed,
                            currentLabel = target.label
                        )
                    )
                }

                val res = try {
                    bleClient.deleteInstalledApp(target.appIdInt)
                } catch (ce: CancellationException) {
                    throw ce
                }

                completed++
                if (res.isSuccess) {
                    succeeded++
                    removeUninstalledLocally(target.appIdHex)
                } else {
                    failed++
                    addLog(
                        LogLevel.ERROR,
                        "BATCH",
                        "卸载 ${target.label} (0x${target.appIdHex}) 失败: ${res.exceptionOrNull()?.message}"
                    )
                }

                _uiState.update {
                    it.copy(
                        batchUninstallProgress = it.batchUninstallProgress.copy(
                            completedCount = completed,
                            succeededCount = succeeded,
                            failedCount = failed
                        )
                    )
                }

                if (idx < uniqueTargets.lastIndex && !batchUninstallCancelled) {
                    delay(BATCH_UNINSTALL_COOLDOWN_MS)
                }
            }

            val summary = when {
                batchUninstallCancelled -> "批量卸载已停止：已卸载 $succeeded 项" + if (failed > 0) "，失败 $failed 项" else ""
                disconnectedMidBatch -> "手环连接断开，批量卸载已中断：已卸载 $succeeded 项"
                failed == 0 -> "批量卸载完成：共卸载 $succeeded 项"
                else -> "批量卸载结束：成功 $succeeded 项，失败 $failed 项"
            }
            _uiState.update {
                it.copy(
                    isUninstalling = false,
                    batchUninstallProgress = BatchUninstallProgress(
                        isActive = false,
                        completedCount = completed,
                        totalCount = total,
                        succeededCount = succeeded,
                        failedCount = failed,
                        summaryText = summary
                    )
                )
            }
            addLog(if (failed == 0 && !disconnectedMidBatch) LogLevel.INFO else LogLevel.WARN, "BATCH", summary)
            showToast(summary)
        }
    }

    fun cancelBatchUninstall() {
        batchUninstallCancelled = true
        addLog(LogLevel.WARN, "BATCH", "正在停止批量卸载...")
    }

    fun clearBatchUninstallSummary() {
        _uiState.update { it.copy(batchUninstallProgress = BatchUninstallProgress()) }
    }

    private fun readBytesLimited(stream: InputStream, maxBytes: Int, tooLargeMessage: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException(tooLargeMessage)
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun queryDisplayName(uri: Uri): String? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        stopScan()
        bleClient.disconnect()
        super.onCleared()
    }

    companion object {
        private const val MAX_LOGS = 400
        private const val MAX_PACKAGE_FILE_BYTES = 32 * 1024 * 1024
        private const val MAX_LOG_FILE_BYTES = 32 * 1024 * 1024
        private const val BATCH_INSTALL_COOLDOWN_MS = 1_200L
        private const val BATCH_UNINSTALL_COOLDOWN_MS = 500L
    }
}
