package com.band7.installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.model.SavedDevice
import com.band7.installer.protocol.ExtractedAuthEntry
import com.band7.installer.protocol.WatchfaceProtocol
import com.band7.installer.ui.components.Band7CapsuleIcon
import com.band7.installer.ui.components.Band7ScreenPreview
import com.band7.installer.ui.components.decodeNonBlankBitmapFile
import com.band7.installer.ui.theme.MonoFontFamily
import com.band7.installer.ui.theme.SignalOrange
import com.band7.installer.ui.theme.SignalOrangeDark
import com.band7.installer.ui.theme.StatusGreen
import com.band7.installer.ui.theme.StatusGreenDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BindScreen(
    state: InstallerUiState,
    importedEntries: List<ExtractedAuthEntry>,
    onRequestPermissions: () -> Unit,
    onOpenXiaomiLogin: () -> Unit,
    onOpenZeppEmailLogin: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSaveAndBind: (name: String, mac: String, authKey: String, connectNow: Boolean) -> String?,
    onUnbindLocal: (String) -> Unit,
    onConnectDevice: (SavedDevice) -> Unit,
    onReAuth: () -> Unit,
    onDisconnect: () -> Unit,
    onHighMtuChange: (Boolean) -> Unit,
    onStandaloneAuthChange: (Boolean) -> Unit,
    onPickLogFile: () -> Unit,
    onParsePastedText: (String) -> Unit,
    onClearImported: () -> Unit,
    onGoToInstall: () -> Unit,
    onGoToUninstall: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val accent = if (isDark) SignalOrangeDark else SignalOrange
    val okGreen = if (isDark) StatusGreenDark else StatusGreen

    var showManualSheet by remember { mutableStateOf(false) }
    var showScanSheet by remember { mutableStateOf(false) }
    var pendingOpenScanSheet by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var showKeyHelpers by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    LaunchedEffect(state.isScanning) {
        if (state.isScanning && pendingOpenScanSheet) {
            pendingOpenScanSheet = false
            showScanSheet = true
        }
    }

    var nameInput by remember { mutableStateOf("小米手环 7") }
    var macInput by remember { mutableStateOf("") }
    var authKeyInput by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var pasteBuffer by remember { mutableStateOf("") }

    LaunchedEffect(importedEntries) {
        if (importedEntries.size == 1) {
            val e = importedEntries.first()
            authKeyInput = e.authKey
            if (!e.mac.isNullOrBlank()) macInput = e.mac
            if (!e.model.isNullOrBlank()) nameInput = e.model
            formError = null
            showManualSheet = true
            onClearImported()
        }
    }

    val isReady = state.connectionState == ConnectionState.READY ||
        state.connectionState == ConnectionState.INSTALLING
    val isConnecting = state.connectionState.isBusyConnecting

    val extraBondedBands = remember(state.bondedDevices, state.savedDevices) {
        val savedMacs = state.savedDevices.map { it.mac.uppercase() }.toSet()
        state.bondedDevices.filter { it.isLikelyBand && !savedMacs.contains(it.mac.uppercase()) }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("粘贴识别密钥") },
            text = {
                OutlinedTextField(
                    value = pasteBuffer,
                    onValueChange = { pasteBuffer = it },
                    placeholder = { Text("authKey 或 32 位 Hex") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onParsePastedText(pasteBuffer)
                        pasteBuffer = ""
                        showPasteDialog = false
                    }
                ) { Text("识别") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text("取消") }
            }
        )
    }

    if (importedEntries.size > 1) {
        AlertDialog(
            onDismissRequest = onClearImported,
            title = { Text("选择设备") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    importedEntries.forEach { entry ->
                        Surface(
                            onClick = {
                                authKeyInput = entry.authKey
                                if (!entry.mac.isNullOrBlank()) macInput = entry.mac
                                if (!entry.model.isNullOrBlank()) nameInput = entry.model
                                formError = null
                                showManualSheet = true
                                onClearImported()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(entry.model ?: "小米手环 7", fontWeight = FontWeight.Medium)
                                entry.mac?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onClearImported) { Text("关闭") } }
        )
    }

    if (showManualSheet) {
        ModalBottomSheet(
            onDismissRequest = { showManualSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("添加手环", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = macInput,
                    onValueChange = { macInput = it; formError = null },
                    label = { Text("蓝牙地址 (MAC)") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authKeyInput,
                    onValueChange = { authKeyInput = it; formError = null },
                    label = { Text("AuthKey（留空即可）") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onPickLogFile) {
                        Text("从日志导入", maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = { showPasteDialog = true }) {
                        Text("粘贴识别", maxLines = 1, softWrap = false)
                    }
                }
                formError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        val err = onSaveAndBind(nameInput, macInput, authKeyInput, true)
                        formError = err
                        if (err == null) showManualSheet = false
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("保存并连接", maxLines = 1)
                }
            }
        }
    }

    if (showScanSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                onStopScan()
                showScanSheet = false
            },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "扫描小米手环 7",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                        Spacer(modifier = Modifier.width(6.dp))
                        TextButton(onClick = onStopScan) { Text("停止") }
                    } else {
                        TextButton(onClick = onStartScan) { Text("重扫") }
                    }
                }
                if (state.scannedDevices.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (state.isScanning) "正在扫描附近的小米手环 7..." else "未发现正在广播的手环",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "手环已连着官方 App 时通常不会广播，可直接用已配对列表或手填 MAC。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    state.scannedDevices.take(10).forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onStopScan()
                                    showScanSheet = false
                                    onConnectDevice(SavedDevice(name = item.name, mac = item.mac, authKey = ""))
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Watch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${item.mac}  ${item.rssi} dBm",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("连接", style = MaterialTheme.typography.labelMedium, color = accent)
                            IconButton(
                                onClick = {
                                    macInput = item.mac
                                    nameInput = item.name
                                    onStopScan()
                                    showScanSheet = false
                                    showManualSheet = true
                                }
                            ) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = "编辑",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Open editorial hardware hero — real Xiaomi Smart Band 7 studio render
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Band7CapsuleIcon(
                connected = isReady,
                size = 188.dp
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = when {
                        isReady -> state.activeDevice?.name ?: "小米手环 7"
                        state.connectionState == ConnectionState.STABILIZING -> "正在稳定连接..."
                        isConnecting -> "正在连接..."
                        state.savedDevices.isNotEmpty() -> state.savedDevices.first().name
                        else -> "小米手环 7"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = when {
                        isReady -> if (state.authMode == AuthMode.DIRECT_MAC) {
                            "已连接 · 不影响官方设置与小爱"
                        } else {
                            "已连接 · 独立模式"
                        }
                        isConnecting -> state.statusMessage
                        state.connectionState == ConnectionState.ERROR -> state.statusMessage
                        else -> "后台开着小米运动健康或 Zepp Life 即可"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.connectionState == ConnectionState.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else if (isReady) {
                        okGreen
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center
                )
            }

            if (isReady) {
                val activeWfHex = state.currentWatchfaceIdHex?.uppercase()
                val activeWfRecord = remember(activeWfHex, state.localAppRecords) {
                    if (activeWfHex == null) null
                    else state.localAppRecords.firstOrNull { it.appIdHex.equals(activeWfHex, ignoreCase = true) }
                }
                val activeWfBmp by produceState<ImageBitmap?>(
                    initialValue = null,
                    activeWfRecord?.previewPath,
                    activeWfRecord?.iconPath,
                    activeWfRecord?.installedAt
                ) {
                    value = withContext(Dispatchers.IO) {
                        decodeNonBlankBitmapFile(activeWfRecord?.previewPath, maxTargetPx = 220)
                            ?: decodeNonBlankBitmapFile(activeWfRecord?.iconPath, maxTargetPx = 220)
                    }
                }
                if (activeWfHex != null) {
                    val wfTitle = activeWfRecord?.name?.takeIf { it.isNotBlank() }
                        ?: WatchfaceProtocol.builtInNameFor(activeWfHex)
                        ?: "表盘 0x$activeWfHex"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            activeWfBmp?.let { bmp ->
                                Band7ScreenPreview(
                                    bitmap = bmp,
                                    contentDescription = wfTitle,
                                    width = 28.dp,
                                    minNonTallWidth = 36.dp,
                                    borderWidth = 1.dp,
                                    innerPadding = 2.dp
                                )
                            } ?: run {
                                Icon(
                                    Icons.Outlined.Watch,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("当前表盘", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(wfTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // Clean hairline stat strip (no rainbow boxes!)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatCell(
                            label = "电量",
                            value = state.deviceInfo.batteryLevel?.let { "$it%" } ?: "--",
                            mono = true,
                            modifier = Modifier.weight(1f)
                        )
                        StatDivider()
                        StatCell(
                            label = "系统",
                            value = state.deviceInfo.zeppOsVersion ?: "--",
                            mono = true,
                            modifier = Modifier.weight(1f)
                        )
                        StatDivider()
                        StatCell(
                            label = "模式",
                            value = if (state.authMode == AuthMode.DIRECT_MAC) "共存" else "独立",
                            mono = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onGoToInstall,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("安装软件", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onGoToUninstall,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("管理内容", maxLines = 1, softWrap = false)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.authMode == AuthMode.AUTH_KEY) {
                        TextButton(onClick = onReAuth) { Text("重新握手") }
                    }
                    TextButton(onClick = onDisconnect) {
                        Text("断开", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                val primarySaved = state.savedDevices.firstOrNull()
                val primaryBonded = extraBondedBands.firstOrNull()
                Button(
                    onClick = {
                        when {
                            primarySaved != null -> onConnectDevice(primarySaved)
                            primaryBonded != null -> onConnectDevice(
                                SavedDevice(name = primaryBonded.name, mac = primaryBonded.mac, authKey = "")
                            )
                            state.missingPermissions -> {
                                pendingOpenScanSheet = true
                                onStartScan()
                            }
                            else -> {
                                showScanSheet = true
                                onStartScan()
                            }
                        }
                    },
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.connectionState == ConnectionState.STABILIZING) "正在稳定连接..." else "连接中...",
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = when {
                                primarySaved != null -> "连接 ${primarySaved.name}"
                                primaryBonded != null -> "连接手环 7"
                                else -> "搜索并连接"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Saved devices
        if (state.savedDevices.isNotEmpty()) {
            SectionGroup(title = "已保存") {
                state.savedDevices.forEachIndexed { idx, device ->
                    val active = state.activeDevice?.mac.equals(device.mac, ignoreCase = true) && (isReady || isConnecting)
                    if (idx > 0) ListInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Watch,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                device.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                device.mac,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (active) {
                            Text(
                                when {
                                    state.connectionState == ConnectionState.STABILIZING -> "稳定中"
                                    isConnecting -> "连接中"
                                    else -> "已连接"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isReady) okGreen else accent,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        } else {
                            TextButton(onClick = { onConnectDevice(device) }) {
                                Text("连接", color = accent, maxLines = 1)
                            }
                        }
                        IconButton(onClick = { onUnbindLocal(device.mac) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "移除",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // System-paired Xiaomi Band 7 devices
        if (extraBondedBands.isNotEmpty()) {
            SectionGroup(title = "系统已配对") {
                extraBondedBands.take(5).forEachIndexed { idx, item ->
                    if (idx > 0) ListInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onConnectDevice(SavedDevice(name = item.name, mac = item.mac, authKey = ""))
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Watch,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                item.mac,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("连接", style = MaterialTheme.typography.labelMedium, color = accent)
                    }
                }
            }
        }

        // Quiet monochrome grouped list (iOS Settings / Things / Linear aesthetic)
        SectionGroup {
            MinimalListRow(
                icon = Icons.AutoMirrored.Outlined.BluetoothSearching,
                title = "扫描附近设备",
                subtitle = "仅显示小米手环 7",
                onClick = {
                    if (!state.missingPermissions) {
                        showScanSheet = true
                    } else {
                        pendingOpenScanSheet = true
                    }
                    onStartScan()
                }
            )
            ListInsetDivider()
            MinimalListRow(
                icon = Icons.Outlined.Bluetooth,
                title = "输入蓝牙地址",
                subtitle = "手填 MAC 直连，密钥可选",
                onClick = { showManualSheet = true }
            )
            ListInsetDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showKeyHelpers = !showKeyHelpers }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    "其他绑定方式",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    if (showKeyHelpers) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(visible = showKeyHelpers) {
                Column {
                    ListInsetDivider()
                    MinimalListRow(
                        icon = Icons.Outlined.PersonOutline,
                        title = "Zepp Life 小米账号",
                        subtitle = "仅适用于 Zepp Life",
                        onClick = onOpenXiaomiLogin
                    )
                    ListInsetDivider()
                    MinimalListRow(
                        icon = Icons.Outlined.MailOutline,
                        title = "Zepp Life 邮箱",
                        subtitle = "邮箱密码登录提取密钥",
                        onClick = onOpenZeppEmailLogin
                    )
                    ListInsetDivider()
                    MinimalListRow(
                        icon = Icons.Outlined.Description,
                        title = "小米运动健康日志",
                        subtitle = "导入导出的 .zip / .log 提取密钥",
                        onClick = onPickLogFile
                    )
                }
            }
            ListInsetDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    "连接设置",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(visible = showAdvanced) {
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    ListInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("高速传输", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "高 MTU + 2M PHY + 高优先级链路加速，异常时可关",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.requestHighMtu, onCheckedChange = onHighMtuChange)
                    }
                    ListInsetDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("无官方 App 时独立连接", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "会覆盖官方会话，用完需开关蓝牙",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.allowStandaloneAuth, onCheckedChange = onStandaloneAuthChange)
                    }
                    ListInsetDivider()
                    Text(
                        text = "v${com.band7.installer.BuildConfig.VERSION_NAME} (${com.band7.installer.BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SectionGroup(
    title: String? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun ListInsetDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = 50.dp, end = 16.dp)
    )
}

@Composable
private fun StatDivider() {
    Surface(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.width(0.5.dp).height(26.dp)
    ) {}
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    mono: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = if (mono) MonoFontFamily else MaterialTheme.typography.titleMedium.fontFamily,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MinimalListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp)
        )
    }
}
