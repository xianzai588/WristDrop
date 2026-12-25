package com.band7.installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.model.SavedDevice
import com.band7.installer.protocol.ExtractedAuthEntry
import com.band7.installer.ui.components.Band7CapsuleIcon
import com.band7.installer.ui.theme.BrandBlueSoft
import com.band7.installer.ui.theme.BrandBlueSoftDark
import com.band7.installer.ui.theme.MiOrange
import com.band7.installer.ui.theme.MiOrangeSoft
import com.band7.installer.ui.theme.MiOrangeSoftDark
import com.band7.installer.ui.theme.SuccessGreen
import com.band7.installer.ui.theme.SuccessGreenSoft
import com.band7.installer.ui.theme.SuccessGreenSoftDark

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
    var showManualSheet by remember { mutableStateOf(false) }
    var showScanSheet by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var showKeyHelpers by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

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
    val isConnecting = state.connectionState == ConnectionState.CONNECTING ||
        state.connectionState == ConnectionState.NEGOTIATING ||
        state.connectionState == ConnectionState.AUTHENTICATING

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
                    placeholder = { Text("粘贴包含 authKey 或 32 位密钥的文本") },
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
            title = { Text("找到 ${importedEntries.size} 个手环") },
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
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(entry.model ?: "小米手环 7", fontWeight = FontWeight.SemiBold)
                                entry.mac?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onClearImported) { Text("关闭") }
            }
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
                Text("手动添加手环 7", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "日常使用只需填写蓝牙地址 (MAC)，保持官方 App 在后台连接即可直接使用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("备注名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = macInput,
                    onValueChange = { macInput = it; formError = null },
                    label = { Text("蓝牙地址 (MAC)") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authKeyInput,
                    onValueChange = { authKeyInput = it; formError = null },
                    label = { Text("密钥 AuthKey（可留空）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onPickLogFile) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("从日志导入", maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = { showPasteDialog = true }) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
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
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("保存并连接", fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                        "搜索小米手环 7",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        TextButton(onClick = onStopScan) { Text("停止") }
                    } else {
                        TextButton(onClick = onStartScan) { Text("重扫") }
                    }
                }
                Text(
                    "已自动过滤耳机、手表等其他蓝牙设备，只显示小米手环 7。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.scannedDevices.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Watch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                        Text(
                            if (state.isScanning) "正在寻找附近的小米手环 7..." else "未发现正在广播的小米手环 7",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "如果手环已连着官方 App，通常不会对外广播；\n可直接返回首页点「已配对设备」或「手动输入地址」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    state.scannedDevices.take(10).forEach { item ->
                        Surface(
                            onClick = {
                                onStopScan()
                                showScanSheet = false
                                onConnectDevice(SavedDevice(name = item.name, mac = item.mac, authKey = ""))
                            },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Watch,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(9.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.mac} · ${item.rssi} dBm",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "连接",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        macInput = item.mac
                                        nameInput = item.name
                                        onStopScan()
                                        showScanSheet = false
                                        showManualSheet = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.missingPermissions) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "需要开启蓝牙权限才能连接手环",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onRequestPermissions,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("授权", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Centered, calm, HyperOS-grade Hero Card
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Band7CapsuleIcon(
                    connected = isReady,
                    batteryPercent = state.deviceInfo.batteryLevel,
                    size = 112.dp
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = when {
                            isReady -> state.activeDevice?.name ?: "小米手环 7"
                            isConnecting -> "正在连接..."
                            state.savedDevices.isNotEmpty() -> state.savedDevices.first().name
                            else -> "小米手环 7"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = when {
                            isReady -> if (state.authMode == AuthMode.DIRECT_MAC) {
                                "已连接 · 与官方 App 共存，不影响小爱和设置"
                            } else {
                                "已连接 · 独立模式"
                            }
                            isConnecting -> state.statusMessage
                            state.connectionState == ConnectionState.ERROR -> state.statusMessage
                            else -> "保持官方 App 在后台连接即可直接使用"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.connectionState == ConnectionState.ERROR) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center
                    )
                }

                if (isReady) {
                    // 3 spacious metric tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricTile(
                            label = "电量",
                            value = state.deviceInfo.batteryLevel?.let { "$it%" } ?: "--",
                            icon = Icons.Rounded.BatteryChargingFull,
                            tint = SuccessGreen,
                            bg = if (isDark) SuccessGreenSoftDark else SuccessGreenSoft,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "系统版本",
                            value = state.deviceInfo.zeppOsVersion ?: "--",
                            icon = Icons.Rounded.Watch,
                            tint = MaterialTheme.colorScheme.primary,
                            bg = if (isDark) BrandBlueSoftDark else BrandBlueSoft,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "连接保护",
                            value = if (state.authMode == AuthMode.DIRECT_MAC) "共存" else "独立",
                            icon = Icons.Rounded.Shield,
                            tint = MiOrange,
                            bg = if (isDark) MiOrangeSoftDark else MiOrangeSoft,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onGoToInstall,
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("安装软件", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                        Surface(
                            onClick = onGoToUninstall,
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("管理内容", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.authMode == AuthMode.AUTH_KEY) {
                            TextButton(onClick = onReAuth) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("刷新连接")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        TextButton(onClick = onDisconnect) {
                            Icon(Icons.Rounded.LinkOff, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("断开连接", color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    // Single unmistakable primary action — NO scary login jargon!
                    val primarySaved = state.savedDevices.firstOrNull()
                    val primaryBonded = extraBondedBands.firstOrNull()
                    Button(
                        onClick = {
                            when {
                                primarySaved != null -> onConnectDevice(primarySaved)
                                primaryBonded != null -> onConnectDevice(
                                    SavedDevice(name = primaryBonded.name, mac = primaryBonded.mac, authKey = "")
                                )
                                else -> {
                                    showScanSheet = true
                                    onStartScan()
                                }
                            }
                        },
                        enabled = !isConnecting,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("正在连接...", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        } else {
                            Icon(Icons.Rounded.Bluetooth, null, modifier = Modifier.size(19.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    primarySaved != null -> "连接 ${primarySaved.name}"
                                    primaryBonded != null -> "一键连接手环 7"
                                    else -> "搜索并连接手环 7"
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Gentle 1-line coexistence guide (covers BOTH Mi Fitness and Zepp Life)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) BrandBlueSoftDark else BrandBlueSoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "兼容「小米运动健康」与「Zepp Life」：无需登录账号，只要官方 App 后台连着手环，点一下即可使用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Saved devices list
        if (state.savedDevices.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        "我的手环",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    state.savedDevices.forEachIndexed { idx, device ->
                        val active = state.activeDevice?.mac.equals(device.mac, ignoreCase = true) && (isReady || isConnecting)
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.Watch, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(9.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    device.mac,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (active) {
                                Surface(
                                    shape = RoundedCornerShape(99.dp),
                                    color = if (isDark) SuccessGreenSoftDark else SuccessGreenSoft
                                ) {
                                    Text(
                                        "当前",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SuccessGreen,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { onConnectDevice(device) },
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("连接", maxLines = 1, softWrap = false) }
                            }
                            IconButton(onClick = { onUnbindLocal(device.mac) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "移除", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // System-paired Xiaomi Band 7 devices (strictly Band 7 only)
        if (extraBondedBands.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        "手机已配对的小米手环 7",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    extraBondedBands.take(5).forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) MiOrangeSoftDark else MiOrangeSoft,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.Watch, null, tint = MiOrange, modifier = Modifier.padding(9.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    item.mac,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    onConnectDevice(SavedDevice(name = item.name, mac = item.mac, authKey = ""))
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) { Text("连接", maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }

        // Clean HyperOS grouped action rows (NO cramped 2-line buttons!)
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                ActionListRow(
                    icon = Icons.AutoMirrored.Rounded.BluetoothSearching,
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconBg = if (isDark) BrandBlueSoftDark else BrandBlueSoft,
                    title = "搜索附近的小米手环 7",
                    subtitle = "自动过滤其他蓝牙设备",
                    onClick = {
                        showScanSheet = true
                        onStartScan()
                    }
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                )
                ActionListRow(
                    icon = Icons.Rounded.Bluetooth,
                    iconTint = MiOrange,
                    iconBg = if (isDark) MiOrangeSoftDark else MiOrangeSoft,
                    title = "手动输入蓝牙地址",
                    subtitle = "填 MAC 地址即可直连，密钥可选",
                    onClick = { showManualSheet = true }
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showKeyHelpers = !showKeyHelpers }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(9.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("无法直连？其他绑定方式（可选）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("普通用户保持官方 App 连接即可，一般用不到", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(
                        if (showKeyHelpers) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(visible = showKeyHelpers) {
                    Column(modifier = Modifier.padding(bottom = 6.dp)) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                        )
                        ActionListRow(
                            icon = Icons.Rounded.AccountCircle,
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconBg = if (isDark) BrandBlueSoftDark else BrandBlueSoft,
                            title = "小米账号获取密钥（仅 Zepp Life）",
                            subtitle = "仅适用于用 Zepp Life 绑定的手环 7",
                            onClick = onOpenXiaomiLogin
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                        )
                        ActionListRow(
                            icon = Icons.Rounded.MailOutline,
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconBg = if (isDark) BrandBlueSoftDark else BrandBlueSoft,
                            title = "Zepp Life 邮箱登录",
                            subtitle = "适用于邮箱密码登录的 Zepp Life 账号",
                            onClick = onOpenZeppEmailLogin
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                        )
                        ActionListRow(
                            icon = Icons.Rounded.FileUpload,
                            iconTint = MiOrange,
                            iconBg = if (isDark) MiOrangeSoftDark else MiOrangeSoft,
                            title = "导入小米运动健康日志",
                            subtitle = "小米运动健康 → 我的 → 关于 → 连点版本号导出 .zip",
                            onClick = onPickLogFile
                        )
                    }
                }
            }
        }

        // Collapsed advanced settings
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(9.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("连接设置", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("高速传输模式", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "默认开启以加快安装速度；连接异常时可关闭",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = state.requestHighMtu, onCheckedChange = onHighMtuChange)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("无官方 App 时独立连接", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "仅在手机未安装官方 App 时开启；若官方 App 在后台，断开后需开关一次蓝牙",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = state.allowStandaloneAuth, onCheckedChange = onStandaloneAuthChange)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        Text(
                            text = "版本：v${com.band7.installer.BuildConfig.VERSION_NAME} (Build ${com.band7.installer.BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ActionListRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconBg,
            modifier = Modifier.size(38.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.padding(9.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(20.dp)
        )
    }
}
