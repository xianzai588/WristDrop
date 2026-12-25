package com.band7.installer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.ui.screens.BindScreen
import com.band7.installer.ui.screens.InstallScreen
import com.band7.installer.ui.screens.LogScreen
import com.band7.installer.ui.screens.UninstallScreen
import com.band7.installer.ui.theme.SuccessGreen
import com.band7.installer.ui.theme.SuccessGreenSoft
import com.band7.installer.ui.theme.SuccessGreenSoftDark
import com.band7.installer.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallerApp(
    viewModel: InstallerViewModel,
    onPickPackage: () -> Unit,
    onPickLogFile: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenXiaomiLogin: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val importedEntries by viewModel.importedEntries.collectAsStateWithLifecycle()
    val toast by viewModel.toastMessage.collectAsStateWithLifecycle()

    // 0 = 绑定, 1 = 安装, 2 = 卸载
    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var showLogSheet by remember { mutableStateOf(false) }
    var showZeppEmailDialog by remember { mutableStateOf(false) }
    var zeppEmail by remember { mutableStateOf("") }
    var zeppPassword by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        if (toast != null) {
            snackbarHostState.showSnackbar(toast!!)
            viewModel.consumeToast()
        }
    }

    LaunchedEffect(currentTab, state.connectionState) {
        if (currentTab == 2) {
            viewModel.onUninstallTabOpened()
        }
    }

    // Cloud loading dialog
    if (state.isCloudLoading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在查询已绑定手环") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("正在从 Zepp Life / 华米云端同步设备与密钥...")
                }
            },
            confirmButton = {}
        )
    }

    // Cloud error dialog
    state.cloudError?.let { err ->
        AlertDialog(
            onDismissRequest = viewModel::clearCloudDialog,
            title = { Text("未获取到设备") },
            text = { Text(err) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearCloudDialog()
                        onPickLogFile()
                    }
                ) { Text("导入小米运动健康日志") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::clearCloudDialog) { Text("知道了") }
            }
        )
    }

    // Cloud device picker (when account has multiple devices)
    if (state.cloudDevices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::clearCloudDialog,
            title = { Text("选择要绑定的手环") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.cloudDevices.forEach { dev ->
                        Surface(
                            onClick = { viewModel.onCloudDeviceBound(dev) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (dev.isBand7) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(dev.name, fontWeight = FontWeight.SemiBold)
                                Text(dev.mac, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::clearCloudDialog) { Text("取消") }
            }
        )
    }

    // Zepp Life Email Login Dialog
    if (showZeppEmailDialog) {
        AlertDialog(
            onDismissRequest = { showZeppEmailDialog = false },
            title = { Text("Zepp Life 邮箱登录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "适用于在 Zepp Life 中使用邮箱 + 密码绑定的用户，本应用不会保存你的密码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = zeppEmail,
                        onValueChange = { zeppEmail = it },
                        label = { Text("Zepp 邮箱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = zeppPassword,
                        onValueChange = { zeppPassword = it },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val e = zeppEmail
                        val p = zeppPassword
                        zeppPassword = ""
                        showZeppEmailDialog = false
                        viewModel.loginWithZeppEmail(e, p)
                    }
                ) { Text("登录获取") }
            },
            dismissButton = {
                TextButton(onClick = { showZeppEmailDialog = false }) { Text("取消") }
            }
        )
    }

    if (showLogSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLogSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
            ) {
                Text(
                    text = "诊断日志",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                LogScreen(
                    logs = state.logs,
                    onClearLogs = viewModel::clearLogs
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = when (currentTab) {
                            0 -> "小米手环 7"
                            1 -> "安装软件"
                            else -> "管理与卸载"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDotPill(
                            state = state.connectionState,
                            authMode = state.authMode,
                            onClick = { currentTab = 0 }
                        )
                        IconButton(onClick = { showLogSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.BugReport,
                                contentDescription = "诊断日志",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = {
                        Icon(
                            if (currentTab == 0) Icons.Rounded.Watch else Icons.Outlined.Watch,
                            contentDescription = "手环"
                        )
                    },
                    label = { Text("手环", fontWeight = FontWeight.Medium) },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = {
                        Icon(
                            if (currentTab == 1) Icons.Rounded.AddCircle else Icons.Outlined.AddCircleOutline,
                            contentDescription = "安装"
                        )
                    },
                    label = { Text("安装", fontWeight = FontWeight.Medium) },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = {
                        Icon(
                            if (currentTab == 2) Icons.Rounded.Apps else Icons.Outlined.Apps,
                            contentDescription = "管理"
                        )
                    },
                    label = { Text("管理", fontWeight = FontWeight.Medium) },
                    colors = itemColors
                )
            }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentTab) {
                0 -> BindScreen(
                    state = state,
                    importedEntries = importedEntries,
                    onRequestPermissions = onRequestPermissions,
                    onOpenXiaomiLogin = onOpenXiaomiLogin,
                    onOpenZeppEmailLogin = { showZeppEmailDialog = true },
                    onStartScan = viewModel::startScan,
                    onStopScan = viewModel::stopScan,
                    onSaveAndBind = viewModel::saveAndBindDevice,
                    onUnbindLocal = viewModel::unbindLocalDevice,
                    onConnectDevice = viewModel::connectDevice,
                    onReAuth = viewModel::reAuthenticate,
                    onDisconnect = viewModel::disconnect,
                    onHighMtuChange = viewModel::setHighMtuEnabled,
                    onStandaloneAuthChange = viewModel::setStandaloneAuthEnabled,
                    onPickLogFile = onPickLogFile,
                    onParsePastedText = viewModel::parsePastedAuthText,
                    onClearImported = viewModel::clearImportedEntries,
                    onGoToInstall = { currentTab = 1 },
                    onGoToUninstall = { currentTab = 2 }
                )

                1 -> InstallScreen(
                    state = state,
                    onPickPackage = onPickPackage,
                    onClearPackage = viewModel::clearPackage,
                    onSelectMode = viewModel::selectMode,
                    onStartInstall = viewModel::startInstall,
                    onCancelInstall = viewModel::cancelInstall,
                    onGoToBindTab = { currentTab = 0 },
                    onGoToUninstallTab = { currentTab = 2 }
                )

                2 -> UninstallScreen(
                    state = state,
                    onGoToBindTab = { currentTab = 0 },
                    onRefreshApps = viewModel::loadInstalledApps,
                    onUninstallApp = viewModel::uninstallApp,
                    onActivateWatchface = viewModel::activateWatchface,
                    onSaveNote = viewModel::saveAppNote,
                    onDeleteLocalRecord = viewModel::deleteLocalRecord
                )
            }
        }
    }
}

@Composable
private fun StatusDotPill(
    state: ConnectionState,
    authMode: AuthMode,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val (bg, fg, label) = when (state) {
        ConnectionState.READY -> Triple(
            if (dark) SuccessGreenSoftDark else SuccessGreenSoft,
            SuccessGreen,
            if (authMode == AuthMode.AUTH_KEY) "独立连接" else "已连接"
        )
        ConnectionState.INSTALLING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            "安装中"
        )
        ConnectionState.AUTHENTICATING,
        ConnectionState.CONNECTING,
        ConnectionState.NEGOTIATING -> Triple(
            WarningAmber.copy(alpha = 0.14f),
            WarningAmber,
            "连接中"
        )
        ConnectionState.ERROR -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
            "未连上"
        )
        ConnectionState.DISCONNECTED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "未连接"
        )
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(99.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(fg, CircleShape)
            )
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
