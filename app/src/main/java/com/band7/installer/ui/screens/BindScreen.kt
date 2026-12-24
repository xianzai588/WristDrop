package com.band7.installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.model.SavedDevice
import com.band7.installer.protocol.ExtractedAuthEntry
import com.band7.installer.ui.components.Band7CapsuleIcon
import com.band7.installer.ui.theme.SuccessGreen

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
    onPickLogFile: () -> Unit,
    onParsePastedText: (String) -> Unit,
    onClearImported: () -> Unit,
    onGoToInstall: () -> Unit,
    onGoToUninstall: () -> Unit
) {
    var showManualSheet by remember { mutableStateOf(false) }
    var showScanSheet by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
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

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("粘贴文本识别密钥") },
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
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(entry.model ?: "小米手环", fontWeight = FontWeight.SemiBold)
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
                Text("手动添加 / 导入密钥", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPickLogFile,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("选择日志")
                    }
                    OutlinedButton(
                        onClick = { showPasteDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("粘贴识别")
                    }
                }
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("手环名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = macInput,
                    onValueChange = { macInput = it; formError = null },
                    label = { Text("蓝牙地址 (MAC)") },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authKeyInput,
                    onValueChange = { authKeyInput = it; formError = null },
                    label = { Text("密钥 AuthKey（可留空尝试免密直连）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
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
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("保存并连接", fontWeight = FontWeight.SemiBold)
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "搜索附近手环",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onStopScan) { Text("停止") }
                    } else {
                        TextButton(onClick = onStartScan) { Text("重新搜索") }
                    }
                }
                Text(
                    "如果手环正在连接小米运动健康，可能不会发出蓝牙广播；建议直接用「小米账号一键绑定」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.scannedDevices.isEmpty()) {
                    Text(
                        if (state.isScanning) "正在搜索附近设备..." else "暂未发现可连接的蓝牙设备",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    state.scannedDevices.take(10).forEach { item ->
                        Surface(
                            onClick = {
                                macInput = item.mac
                                if (item.name != "附近蓝牙设备") nameInput = item.name
                                onStopScan()
                                showScanSheet = false
                                showManualSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (item.isLikelyBand) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(item.name, fontWeight = FontWeight.SemiBold)
                                        if (item.isLikelyBand) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    "手环",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        item.mac,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text("${item.rssi} dBm", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.missingPermissions) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "需要蓝牙权限才能连接小米手环 7",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onRequestPermissions, shape = RoundedCornerShape(12.dp)) {
                        Text("去授权")
                    }
                }
            }
        }

        // Hero Device Card (HyperOS / Mi Fitness style)
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Band7CapsuleIcon(
                        connected = isReady,
                        batteryPercent = state.deviceInfo.batteryLevel,
                        size = 86.dp
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = when {
                                isReady -> state.activeDevice?.name ?: "小米手环 7"
                                isConnecting -> "正在连接手环..."
                                state.savedDevices.isNotEmpty() -> state.savedDevices.first().name
                                else -> "未绑定手环"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                isReady -> if (state.authMode == AuthMode.DIRECT_MAC) "已通过蓝牙地址直连" else "已连接并准备就绪"
                                isConnecting -> state.statusMessage
                                state.connectionState == ConnectionState.ERROR -> state.statusMessage
                                else -> "绑定一次即可一键安装与卸载"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.connectionState == ConnectionState.ERROR) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (isReady) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                state.deviceInfo.batteryLevel?.let { bat ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.BatteryChargingFull, null, Modifier.size(15.dp), tint = SuccessGreen)
                                        Text("$bat%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = SuccessGreen)
                                    }
                                }
                                state.deviceInfo.zeppOsVersion?.let { ver ->
                                    Text("系统 $ver", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                if (isReady) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onGoToInstall,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("安装软件", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onGoToUninstall,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("管理卸载", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        if (state.authMode == AuthMode.AUTH_KEY) {
                            TextButton(onClick = onReAuth) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("刷新连接")
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = onDisconnect) {
                            Icon(Icons.Rounded.LinkOff, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("断开", color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    // Clear options covering BOTH Zepp Life and Mi Fitness (小米运动健康)
                    Button(
                        onClick = onOpenXiaomiLogin,
                        enabled = !isConnecting,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("正在连接...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.AccountCircle, null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("小米账号授权（Zepp Life）", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenZeppEmailLogin,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Text("Zepp 邮箱")
                        }
                        OutlinedButton(
                            onClick = onPickLogFile,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("运动健康日志")
                        }
                    }
                    Text(
                        text = "小米运动健康用户：打开「我的 → 关于 → 连点版本号/Logo 导出日志」，点上方「运动健康日志」选择 .zip 或 .log 即可自动提取密钥。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                showScanSheet = true
                                onStartScan()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("搜索附近手环")
                        }
                        TextButton(
                            onClick = { showManualSheet = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Bluetooth, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("手动输入地址")
                        }
                    }
                }
            }
        }

        // Saved bands list
        if (state.savedDevices.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("我的手环", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    state.savedDevices.forEachIndexed { idx, device ->
                        val active = state.activeDevice?.mac.equals(device.mac, ignoreCase = true) && (isReady || isConnecting)
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (device.hasAuthKey) "已保存完整密钥" else "免密直连模式",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (active) {
                                Text("当前", style = MaterialTheme.typography.labelMedium, color = SuccessGreen, fontWeight = FontWeight.SemiBold)
                            } else {
                                Button(
                                    onClick = { onConnectDevice(device) },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("连接")
                                }
                            }
                            IconButton(onClick = { onUnbindLocal(device.mac) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Only show paired band devices that aren't already in "我的手环" (hide earbuds etc.)
        val extraBondedBands = remember(state.bondedDevices, state.savedDevices) {
            val savedMacs = state.savedDevices.map { it.mac.uppercase() }.toSet()
            state.bondedDevices.filter { it.isLikelyBand && !savedMacs.contains(it.mac.uppercase()) }
        }
        if (extraBondedBands.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("发现手机已配对的手环", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    extraBondedBands.take(5).forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, fontWeight = FontWeight.Medium)
                                Text(
                                    item.mac,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    onConnectDevice(SavedDevice(name = item.name, mac = item.mac, authKey = ""))
                                }
                            ) {
                                Text("尝试直连")
                            }
                        }
                    }
                }
            }
        }

        // Collapsed advanced settings
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("连接设置", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Icon(if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("高速传输模式", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "默认开启以加快安装速度；连接异常时可尝试关闭",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = state.requestHighMtu, onCheckedChange = onHighMtuChange)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "当前版本：v${com.band7.installer.BuildConfig.VERSION_NAME} (Build ${com.band7.installer.BuildConfig.VERSION_CODE})",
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
