package com.band7.installer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.ui.screens.BindScreen
import com.band7.installer.ui.screens.InstallScreen
import com.band7.installer.ui.screens.LogScreen
import com.band7.installer.ui.screens.UninstallScreen
import com.band7.installer.ui.theme.MonoFontFamily
import com.band7.installer.ui.theme.SignalOrange
import com.band7.installer.ui.theme.SignalOrangeDark
import com.band7.installer.ui.theme.StatusGreen
import com.band7.installer.ui.theme.StatusGreenDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallerApp(
    viewModel: InstallerViewModel,
    openInstallTrigger: StateFlow<Int>,
    onPickPackage: () -> Unit,
    onAddPackages: () -> Unit,
    onPickLogFile: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenXiaomiLogin: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val importedEntries by viewModel.importedEntries.collectAsStateWithLifecycle()
    val toast by viewModel.toastMessage.collectAsStateWithLifecycle()
    val incomingFileCount by openInstallTrigger.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingReturnToInstall by rememberSaveable { mutableStateOf(false) }
    var lastHandledIncoming by rememberSaveable { mutableIntStateOf(0) }
    var prevConnectionState by remember { mutableStateOf(state.connectionState) }
    var prevCompleted by remember { mutableStateOf(false) }
    var prevError by remember { mutableStateOf<String?>(null) }
    var showLogSheet by remember { mutableStateOf(false) }
    var showZeppEmailDialog by remember { mutableStateOf(false) }
    var zeppEmail by remember { mutableStateOf("") }
    var zeppPassword by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    // Jump straight to Install preview when opened via external "Open with" / Share intent
    LaunchedEffect(incomingFileCount) {
        if (incomingFileCount > lastHandledIncoming) {
            lastHandledIncoming = incomingFileCount
            currentTab = 1
        }
    }

    // Subtle haptics + auto-return to Install tab when user came from a loaded package
    LaunchedEffect(state.connectionState) {
        if (prevConnectionState != ConnectionState.READY && state.connectionState == ConnectionState.READY) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (pendingReturnToInstall && (state.selectedPackage != null || state.installQueue.isNotEmpty())) {
                pendingReturnToInstall = false
                currentTab = 1
            }
        }
        prevConnectionState = state.connectionState
    }

    LaunchedEffect(state.installProgress.isCompleted, state.installProgress.errorText) {
        val nowDone = state.installProgress.isCompleted
        val nowErr = state.installProgress.errorText
        if (nowDone && !prevCompleted) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (nowErr != null && nowErr != prevError) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        prevCompleted = nowDone
        prevError = nowErr
    }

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

    if (state.isCloudLoading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在查询设备") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("正在从云端同步设备与密钥...")
                }
            },
            confirmButton = {}
        )
    }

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
                ) { Text("导入运动健康日志") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::clearCloudDialog) { Text("关闭") }
            }
        )
    }

    if (state.cloudDevices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = viewModel::clearCloudDialog,
            title = { Text("选择设备") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.cloudDevices.forEach { dev ->
                        Surface(
                            onClick = { viewModel.onCloudDeviceBound(dev) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(dev.name, fontWeight = FontWeight.Medium)
                                Text(
                                    dev.mac,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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

    if (showZeppEmailDialog) {
        AlertDialog(
            onDismissRequest = { showZeppEmailDialog = false },
            title = { Text("Zepp Life 邮箱登录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "仅适用于使用邮箱登录的 Zepp Life 账号，密码不会被保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = zeppEmail,
                        onValueChange = { zeppEmail = it },
                        label = { Text("邮箱") },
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
                ) { Text("登录") }
            },
            dismissButton = {
                TextButton(onClick = { showZeppEmailDialog = false }) { Text("取消") }
            }
        )
    }

    if (showLogSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLogSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
            ) {
                Text(
                    text = "BLE 日志",
                    style = MaterialTheme.typography.titleMedium,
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
                            0 -> "腕落"
                            1 -> "安装"
                            else -> "管理"
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        ConnectionStatusLabel(
                            state = state.connectionState,
                            authMode = state.authMode,
                            onClick = { currentTab = 0 }
                        )
                        IconButton(onClick = { showLogSheet = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = "日志",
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
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSurface,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = Color.Transparent
                    )
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        icon = {
                            Icon(
                                if (currentTab == 0) Icons.Rounded.Watch else Icons.Outlined.Watch,
                                contentDescription = "手环",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "手环",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (currentTab == 0) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = itemColors
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = { currentTab = 1 },
                        icon = {
                            Icon(
                                if (currentTab == 1) Icons.Rounded.AddBox else Icons.Outlined.AddBox,
                                contentDescription = "安装",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "安装",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (currentTab == 1) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = itemColors
                    )
                    NavigationBarItem(
                        selected = currentTab == 2,
                        onClick = { currentTab = 2 },
                        icon = {
                            Icon(
                                if (currentTab == 2) Icons.Rounded.GridView else Icons.Outlined.GridView,
                                contentDescription = "管理",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "管理",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (currentTab == 2) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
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
                    onStartScan = {
                        if (state.missingPermissions) {
                            viewModel.requestScanOrRemember()
                            onRequestPermissions()
                        } else {
                            viewModel.startScan()
                        }
                    },
                    onStopScan = viewModel::stopScan,
                    onSaveAndBind = viewModel::saveAndBindDevice,
                    onUnbindLocal = viewModel::unbindLocalDevice,
                    onConnectDevice = { dev ->
                        if (!viewModel.requestConnectOrRemember(dev)) {
                            onRequestPermissions()
                        }
                    },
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
                    onAddPackages = onAddPackages,
                    onRemoveQueueItem = viewModel::removeQueueItem,
                    onClearPackage = viewModel::clearPackage,
                    onSelectMode = viewModel::selectMode,
                    onStartInstall = { viewModel.startInstall(retryFailedOnly = false) },
                    onRetryFailed = { viewModel.startInstall(retryFailedOnly = true) },
                    onCancelInstall = viewModel::cancelInstall,
                    onGoToBindTab = {
                        if (state.selectedPackage != null || state.installQueue.isNotEmpty()) {
                            pendingReturnToInstall = true
                        }
                        currentTab = 0
                    },
                    onGoToUninstallTab = { currentTab = 2 }
                )

                2 -> UninstallScreen(
                    state = state,
                    onGoToBindTab = { currentTab = 0 },
                    onRefreshApps = viewModel::loadInstalledApps,
                    onUninstallApp = viewModel::uninstallApp,
                    onUninstallBatch = viewModel::uninstallAppsBatch,
                    onCancelBatchUninstall = viewModel::cancelBatchUninstall,
                    onActivateWatchface = viewModel::activateWatchface,
                    onSaveNote = viewModel::saveAppNote,
                    onDeleteLocalRecord = viewModel::deleteLocalRecord
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusLabel(
    state: ConnectionState,
    authMode: AuthMode,
    onClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val (dotColor, label) = when (state) {
        ConnectionState.READY -> (if (isDark) StatusGreenDark else StatusGreen) to
            if (authMode == AuthMode.AUTH_KEY) "独立" else "已连接"
        ConnectionState.INSTALLING -> (if (isDark) SignalOrangeDark else SignalOrange) to "写入中"
        ConnectionState.STABILIZING -> (if (isDark) SignalOrangeDark else SignalOrange) to "稳定中"
        ConnectionState.AUTHENTICATING,
        ConnectionState.CONNECTING,
        ConnectionState.NEGOTIATING -> (if (isDark) SignalOrangeDark else SignalOrange) to "连接中"
        ConnectionState.ERROR -> MaterialTheme.colorScheme.error to "失败"
        ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) to "未连接"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(99.dp),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
