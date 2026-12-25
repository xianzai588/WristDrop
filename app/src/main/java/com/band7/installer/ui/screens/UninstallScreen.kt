package com.band7.installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.band7.installer.data.LocalAppRecord
import com.band7.installer.model.AuthMode
import com.band7.installer.model.BatchUninstallTarget
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.protocol.ByteUtils
import com.band7.installer.protocol.InstalledApp
import com.band7.installer.protocol.InstalledType
import com.band7.installer.protocol.ZeppOsAppsProtocol
import com.band7.installer.ui.components.Band7CircularIconPreview
import com.band7.installer.ui.components.Band7ScreenPreview
import com.band7.installer.ui.components.decodeNonBlankBitmapFile
import com.band7.installer.ui.theme.MonoFontFamily
import com.band7.installer.ui.theme.SignalOrange
import com.band7.installer.ui.theme.SignalOrangeDark
import com.band7.installer.ui.theme.StatusGreen
import com.band7.installer.ui.theme.StatusGreenDark
import com.band7.installer.ui.theme.StatusGreenSoft
import com.band7.installer.ui.theme.StatusGreenSoftDark
import com.band7.installer.ui.theme.WarningAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UninstallScreen(
    state: InstallerUiState,
    onGoToBindTab: () -> Unit,
    onRefreshApps: () -> Unit,
    onUninstallApp: (appIdInt: Int, appIdHex: String) -> Unit,
    onUninstallBatch: (List<BatchUninstallTarget>) -> Unit,
    onCancelBatchUninstall: () -> Unit,
    onActivateWatchface: (idInt: Int, idHex: String, label: String) -> Unit,
    onSaveNote: (appIdHex: String, note: String, description: String?, kindLabel: String?) -> Unit,
    onDeleteLocalRecord: (String) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val accent = if (isDark) SignalOrangeDark else SignalOrange
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    var sectionTab by remember { mutableIntStateOf(0) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBatchTargets by remember { mutableStateOf<List<BatchUninstallTarget>?>(null) }
    var showSystemApps by remember { mutableStateOf(false) }
    var showManualUninstall by remember { mutableStateOf(false) }
    var manualIdInput by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    var confirmUninstall by remember { mutableStateOf<InstalledApp?>(null) }
    var confirmManual by remember { mutableStateOf<Triple<Int, String, String>?>(null) }
    var detailApp by remember { mutableStateOf<InstalledApp?>(null) }
    var noteEditingApp by remember { mutableStateOf<InstalledApp?>(null) }
    var noteBuffer by remember { mutableStateOf("") }
    var descBuffer by remember { mutableStateOf("") }
    var kindBuffer by remember { mutableStateOf<String?>(null) }

    val isReady = state.connectionState == ConnectionState.READY
    val batchProg = state.batchUninstallProgress

    val appItems = remember(state.installedApps) {
        state.installedApps.filter { it.type == InstalledType.APP || it.type == InstalledType.UNKNOWN }
    }
    val watchfaceItems = remember(state.installedApps) {
        state.installedApps.filter { it.type == InstalledType.WATCHFACE }
    }
    val systemItems = remember(state.installedApps) {
        state.installedApps.filter { it.type == InstalledType.SYSTEM }
    }
    val liveIds = remember(state.installedApps) {
        state.installedApps.map { it.appIdHex }.toSet()
    }
    val extraLocalRecords = remember(state.localAppRecords, liveIds, sectionTab) {
        state.localAppRecords.filter { rec ->
            val notLive = rec.appIdHex.isNullOrBlank() || !liveIds.contains(rec.appIdHex.uppercase())
            val matchesTab = if (sectionTab == 1) rec.kindLabel == "表盘" else rec.kindLabel != "表盘"
            notLive && matchesTab
        }
    }

    // Build lookup of all uninstallable targets across live list + extra local records
    val allEligibleTargetsByHex = remember(state.installedApps, state.localAppRecords, liveIds) {
        val map = LinkedHashMap<String, BatchUninstallTarget>()
        state.installedApps.forEach { item ->
            val protected = item.type == InstalledType.SYSTEM ||
                item.isCurrentWatchface ||
                item.isBuiltInWatchface
            if (!protected) {
                val hex = item.appIdHex.uppercase()
                val label = item.customNote ?: item.displayName ?: "0x$hex"
                map[hex] = BatchUninstallTarget(
                    appIdInt = item.appIdInt,
                    appIdHex = hex,
                    label = label,
                    isUnknownType = item.type == InstalledType.UNKNOWN
                )
            }
        }
        state.localAppRecords.forEach { rec ->
            val hex = rec.appIdHex?.uppercase()
            if (!hex.isNullOrBlank() && !liveIds.contains(hex) && !map.containsKey(hex)) {
                val idInt = ZeppOsAppsProtocol.parseAppIdInput(hex, forceHex = true)
                if (idInt != null) {
                    map[hex] = BatchUninstallTarget(
                        appIdInt = idInt,
                        appIdHex = hex,
                        label = rec.name.ifBlank { "0x$hex" },
                        isUnknownType = false
                    )
                }
            }
        }
        map
    }

    val currentTabEligibleHexIds = remember(sectionTab, appItems, watchfaceItems, extraLocalRecords, allEligibleTargetsByHex) {
        val list = if (sectionTab == 0) appItems else watchfaceItems
        val ids = LinkedHashSet<String>()
        list.forEach { item ->
            val hex = item.appIdHex.uppercase()
            if (allEligibleTargetsByHex.containsKey(hex)) ids.add(hex)
        }
        extraLocalRecords.forEach { rec ->
            val hex = rec.appIdHex?.uppercase()
            if (!hex.isNullOrBlank() && allEligibleTargetsByHex.containsKey(hex)) ids.add(hex)
        }
        ids
    }

    LaunchedEffect(isReady) {
        if (!isReady) {
            isSelectionMode = false
            selectedIds = emptySet()
        }
    }

    LaunchedEffect(allEligibleTargetsByHex) {
        val pruned = selectedIds.filter { allEligibleTargetsByHex.containsKey(it) }.toSet()
        if (pruned.size != selectedIds.size) {
            selectedIds = pruned
        }
    }

    detailApp?.let { app ->
        val title = app.customNote ?: app.displayName ?: if (app.type == InstalledType.WATCHFACE) "第三方表盘" else "第三方应用"
        val detailPreviewBmp by produceState<ImageBitmap?>(
            initialValue = null,
            app.previewPath,
            app.iconPath,
            app.installedAt,
            app.type
        ) {
            value = withContext(Dispatchers.IO) {
                if (app.type == InstalledType.APP) {
                    decodeNonBlankBitmapFile(app.iconPath)
                        ?: decodeNonBlankBitmapFile(app.previewPath)
                } else {
                    decodeNonBlankBitmapFile(app.previewPath)
                        ?: decodeNonBlankBitmapFile(app.iconPath)
                }
            }
        }
        AlertDialog(
            onDismissRequest = { detailApp = null },
            title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    detailPreviewBmp?.let { bmp ->
                        val isTall = bmp.height > bmp.width * 1.35f
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (app.type == InstalledType.APP && !isTall) {
                                Band7CircularIconPreview(
                                    bitmap = bmp,
                                    contentDescription = title,
                                    size = 112.dp
                                )
                            } else {
                                Band7ScreenPreview(
                                    bitmap = bmp,
                                    contentDescription = title,
                                    width = if (isTall) 92.dp else 132.dp
                                )
                            }
                        }
                    }
                    Text(
                        text = when {
                            app.isCurrentWatchface -> "使用中表盘"
                            app.isBuiltInWatchface -> "内置表盘（不可卸载）"
                            app.type == InstalledType.WATCHFACE -> "表盘"
                            app.type == InstalledType.APP -> "小程序"
                            else -> "未标注类型"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                    Text(
                        text = app.description ?: "手环不返回旧软件原名，可点击「标注」自行备注。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider(thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))
                    Text("ID 0x${app.appIdHex}（${app.appIdInt.toUInt()}）", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                    app.version?.let { Text("版本 v$it", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily) }
                    app.author?.let { Text("作者 $it", style = MaterialTheme.typography.labelSmall) }
                    if (app.sizeBytes > 0) Text("大小 ${ByteUtils.formatSize(app.sizeBytes.toLong())}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                    app.fileName?.takeIf { it.isNotBlank() }?.let { Text("文件 $it", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily) }
                    app.installedAt?.takeIf { it > 0L }?.let { Text("安装时间 ${dateFmt.format(Date(it))}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        noteBuffer = app.customNote ?: ""
                        descBuffer = app.description ?: ""
                        kindBuffer = when (app.type) {
                            InstalledType.WATCHFACE -> "表盘"
                            InstalledType.APP -> "小程序"
                            else -> app.kindLabel?.takeIf { it == "表盘" || it == "小程序" }
                        }
                        detailApp = null
                        noteEditingApp = app
                    }
                ) { Text("标注") }
            },
            dismissButton = { TextButton(onClick = { detailApp = null }) { Text("关闭") } }
        )
    }

    confirmUninstall?.let { app ->
        val label = app.customNote ?: app.displayName ?: "0x${app.appIdHex}"
        AlertDialog(
            onDismissRequest = { confirmUninstall = null },
            icon = if (app.type == InstalledType.UNKNOWN || app.type == InstalledType.WATCHFACE) {
                { Icon(Icons.Outlined.WarningAmber, null, tint = WarningAmber) }
            } else null,
            title = { Text("卸载「$label」？") },
            text = {
                Text(
                    buildString {
                        append("ID 0x${app.appIdHex}\n\n")
                        if (app.type == InstalledType.UNKNOWN) {
                            append("尚未确认类型，请先确认不是正在使用的表盘。")
                        } else {
                            append("卸载后将从手环移除。")
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUninstallApp(app.appIdInt, app.appIdHex)
                        confirmUninstall = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("卸载") }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = null }) { Text("取消") } }
        )
    }

    confirmBatchTargets?.let { targets ->
        val hasUnknown = targets.any { it.isUnknownType }
        AlertDialog(
            onDismissRequest = { confirmBatchTargets = null },
            icon = if (hasUnknown) {
                { Icon(Icons.Outlined.WarningAmber, null, tint = WarningAmber) }
            } else null,
            title = { Text("批量卸载 ${targets.size} 项？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val previewNames = targets.take(6).joinToString("\n") { "• ${it.label} (0x${it.appIdHex})" }
                    Text(
                        text = if (targets.size > 6) "$previewNames\n…等共 ${targets.size} 项" else previewNames,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (hasUnknown) {
                        Text(
                            text = "包含未标注类型的项目，请确认其中不含当前正在使用的表盘。",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber
                        )
                    } else {
                        Text(
                            text = "将按顺序逐个从手环移除。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toRun = targets
                        confirmBatchTargets = null
                        isSelectionMode = false
                        selectedIds = emptySet()
                        onUninstallBatch(toRun)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("开始卸载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchTargets = null }) { Text("取消") }
            }
        )
    }

    confirmManual?.let { (idInt, idHex, label) ->
        AlertDialog(
            onDismissRequest = { confirmManual = null },
            title = { Text("卸载 $label？") },
            text = { Text("目标 ID 0x$idHex，请确认不是正在使用的表盘。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUninstallApp(idInt, idHex)
                        confirmManual = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("卸载") }
            },
            dismissButton = { TextButton(onClick = { confirmManual = null }) { Text("取消") } }
        )
    }

    noteEditingApp?.let { app ->
        AlertDialog(
            onDismissRequest = { noteEditingApp = null },
            title = { Text("标注") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "ID 0x${app.appIdHex}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = kindBuffer == "小程序",
                            onClick = { kindBuffer = "小程序" },
                            label = { Text("小程序") }
                        )
                        FilterChip(
                            selected = kindBuffer == "表盘",
                            onClick = { kindBuffer = "表盘" },
                            label = { Text("表盘") }
                        )
                    }
                    OutlinedTextField(
                        value = noteBuffer,
                        onValueChange = { noteBuffer = it },
                        label = { Text("名称") },
                        placeholder = { Text("如：第三方小爱、某款表盘") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descBuffer,
                        onValueChange = { descBuffer = it },
                        label = { Text("备注（可选）") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveNote(app.appIdHex, noteBuffer, descBuffer, kindBuffer)
                        noteEditingApp = null
                    }
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { noteEditingApp = null }) { Text("取消") } }
        )
    }

    PullToRefreshBox(
        isRefreshing = state.isLoadingApps,
        onRefresh = { if (isReady) onRefreshApps() },
        modifier = Modifier.fillMaxSize()
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Segmented toggle + batch toggle + refresh
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f)
            ) {
                Row(modifier = Modifier.padding(3.dp)) {
                    listOf(
                        0 to if (appItems.isNotEmpty()) "小程序 ${appItems.size}" else "小程序",
                        1 to if (watchfaceItems.isNotEmpty()) "表盘 ${watchfaceItems.size}" else "表盘"
                    ).forEach { (idx, label) ->
                        val selected = sectionTab == idx
                        Surface(
                            onClick = { sectionTab = idx },
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
            if (isReady && allEligibleTargetsByHex.isNotEmpty() && !batchProg.isActive) {
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = {
                        isSelectionMode = !isSelectionMode
                        if (!isSelectionMode) selectedIds = emptySet()
                    },
                    enabled = !state.isUninstalling && !state.isLoadingApps
                ) {
                    Text(
                        text = if (isSelectionMode) "完成" else "批量",
                        color = if (isSelectionMode) accent else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            IconButton(onClick = onRefreshApps, enabled = isReady && !state.isLoadingApps && !state.isUninstalling) {
                if (state.isLoadingApps) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                } else {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新", modifier = Modifier.size(20.dp))
                }
            }
        }

        // Batch uninstall progress card
        AnimatedVisibility(visible = batchProg.isActive) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "正在批量卸载 (${batchProg.completedCount}/${batchProg.totalCount})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (batchProg.currentLabel.isNotBlank()) {
                                Text(
                                    text = "当前：${batchProg.currentLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        TextButton(onClick = onCancelBatchUninstall) {
                            Text("停止", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { batchProg.fraction },
                        color = MaterialTheme.colorScheme.error,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        // Multi-select action bar
        AnimatedVisibility(visible = isSelectionMode && !batchProg.isActive) {
            val allCurrentSelected = currentTabEligibleHexIds.isNotEmpty() &&
                currentTabEligibleHexIds.all { selectedIds.contains(it) }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selectedIds = if (allCurrentSelected) {
                                selectedIds - currentTabEligibleHexIds
                            } else {
                                selectedIds + currentTabEligibleHexIds
                            }
                        },
                        enabled = currentTabEligibleHexIds.isNotEmpty()
                    ) {
                        Text(
                            if (allCurrentSelected) "取消全选" else "全选本页",
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = "已选 ${selectedIds.size} 项",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val targets = selectedIds.mapNotNull { allEligibleTargetsByHex[it] }
                            if (targets.isNotEmpty()) confirmBatchTargets = targets
                        },
                        enabled = selectedIds.isNotEmpty() && !state.isUninstalling,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("卸载 (${selectedIds.size})", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                state.appsStatusHint?.let { hint ->
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                val currentList = if (sectionTab == 0) appItems else watchfaceItems
                if (currentList.isEmpty() && extraLocalRecords.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (sectionTab == 1) Icons.Outlined.Watch else Icons.Outlined.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = when {
                                state.isLoadingApps -> "正在读取..."
                                !isReady -> "未连接手环"
                                sectionTab == 1 -> "暂无已标注的表盘"
                                else -> "暂无第三方小程序"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = when {
                                state.isLoadingApps -> "保持手环靠近手机"
                                !isReady -> "连接后可查看、标注和卸载内容"
                                sectionTab == 1 -> "旧表盘会先列在「小程序」，点编辑即可归类"
                                else -> "安装过的应用会自动显示在这里"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (!isReady && !state.isLoadingApps) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(onClick = onGoToBindTab, shape = RoundedCornerShape(10.dp)) {
                                Text("去连接", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    currentList.forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        val isWf = item.type == InstalledType.WATCHFACE
                        val title = item.customNote ?: item.displayName ?: if (isWf) "表盘" else if (item.type == InstalledType.UNKNOWN) "未标注项目" else "小程序"
                        val badge = when {
                            item.isCurrentWatchface -> "使用中"
                            item.isBuiltInWatchface -> "内置"
                            item.type == InstalledType.UNKNOWN -> "未标注"
                            isWf -> "表盘"
                            else -> "小程序"
                        }
                        val protectDelete = item.isCurrentWatchface || item.isBuiltInWatchface
                        val descLine = item.description ?: "0x${item.appIdHex}${item.version?.let { " · v$it" } ?: ""}"

                        val hexUpper = item.appIdHex.uppercase()
                        val selectable = allEligibleTargetsByHex.containsKey(hexUpper)
                        val checked = selectedIds.contains(hexUpper)

                        InventoryRowItem(
                            title = title,
                            badge = badge,
                            badgeIsWarning = item.type == InstalledType.UNKNOWN,
                            badgeIsActive = item.isCurrentWatchface,
                            description = descLine,
                            isWatchface = isWf,
                            isMiniApp = item.type == InstalledType.APP,
                            iconPath = item.iconPath,
                            previewPath = item.previewPath,
                            imageVersion = item.installedAt ?: 0L,
                            selectionMode = isSelectionMode,
                            selectable = selectable,
                            selected = checked,
                            onToggleSelect = {
                                if (selectable) {
                                    selectedIds = if (checked) selectedIds - hexUpper else selectedIds + hexUpper
                                }
                            },
                            canUninstall = isReady && !state.isUninstalling && !protectDelete && !isSelectionMode,
                            canActivate = isReady && isWf && !item.isCurrentWatchface && state.authMode == AuthMode.AUTH_KEY && !isSelectionMode,
                            onClick = {
                                if (isSelectionMode) {
                                    if (selectable) {
                                        selectedIds = if (checked) selectedIds - hexUpper else selectedIds + hexUpper
                                    }
                                } else {
                                    detailApp = item
                                }
                            },
                            onEdit = {
                                noteBuffer = item.customNote ?: ""
                                descBuffer = item.description ?: ""
                                kindBuffer = when (item.type) {
                                    InstalledType.WATCHFACE -> "表盘"
                                    InstalledType.APP -> "小程序"
                                    else -> item.kindLabel?.takeIf { it == "表盘" || it == "小程序" }
                                }
                                noteEditingApp = item
                            },
                            onActivate = { onActivateWatchface(item.appIdInt, item.appIdHex, title) },
                            onUninstall = { confirmUninstall = item }
                        )
                    }

                    if (extraLocalRecords.isNotEmpty()) {
                        if (currentList.isNotEmpty()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        Text(
                            "本地记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        extraLocalRecords.forEachIndexed { idx, rec ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            val recHex = rec.appIdHex?.uppercase()
                            val recSelectable = !recHex.isNullOrBlank() && allEligibleTargetsByHex.containsKey(recHex)
                            val recChecked = !recHex.isNullOrBlank() && selectedIds.contains(recHex)
                            LocalRecordRow(
                                rec = rec,
                                dateFmt = dateFmt,
                                selectionMode = isSelectionMode,
                                selectable = recSelectable,
                                selected = recChecked,
                                onToggleSelect = {
                                    if (recSelectable && recHex != null) {
                                        selectedIds = if (recChecked) selectedIds - recHex else selectedIds + recHex
                                    }
                                },
                                canUninstall = isReady && !state.isUninstalling && !rec.appIdHex.isNullOrBlank() && !isSelectionMode,
                                onUninstall = {
                                    val hex = rec.appIdHex ?: return@LocalRecordRow
                                    val idInt = ZeppOsAppsProtocol.parseAppIdInput(hex, forceHex = true) ?: return@LocalRecordRow
                                    confirmManual = Triple(idInt, hex, rec.name)
                                },
                                onRemoveRecord = { onDeleteLocalRecord(rec.id) }
                            )
                        }
                    }
                }
            }
        }

        if (systemItems.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showSystemApps = !showSystemApps }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("自带功能 (${systemItems.size})", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Icon(if (showSystemApps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, modifier = Modifier.size(18.dp))
                    }
                    AnimatedVisibility(visible = showSystemApps) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            systemItems.forEach { sys ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(sys.displayName ?: sys.appIdHex, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Text("系统", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showManualUninstall = !showManualUninstall }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "按 ID 卸载",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showManualUninstall) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AnimatedVisibility(visible = showManualUninstall) {
                    Column(modifier = Modifier.padding(top = 6.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualIdInput,
                            onValueChange = { manualIdInput = it; manualError = null },
                            label = { Text("App ID（如 26411 或 0x0000672B）") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        manualError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        Button(
                            onClick = {
                                val parsed = ZeppOsAppsProtocol.parseAppIdInput(manualIdInput)
                                if (parsed == null) manualError = "ID 格式无效"
                                else confirmManual = Triple(parsed, String.format("%08X", parsed), manualIdInput)
                            },
                            enabled = isReady && !state.isUninstalling && manualIdInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("卸载") }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
    }
}

@Composable
private fun AppIconBox(
    iconPath: String?,
    previewPath: String? = null,
    imageVersion: Long = 0L,
    label: String,
    isWatchface: Boolean = false,
    isMiniApp: Boolean = false
) {
    val bmp by produceState<ImageBitmap?>(
        initialValue = null,
        iconPath,
        previewPath,
        imageVersion,
        isWatchface
    ) {
        value = withContext(Dispatchers.IO) {
            if (isWatchface) {
                decodeNonBlankBitmapFile(previewPath, maxTargetPx = 220)
                    ?: decodeNonBlankBitmapFile(iconPath, maxTargetPx = 220)
            } else {
                decodeNonBlankBitmapFile(iconPath, maxTargetPx = 160)
                    ?: decodeNonBlankBitmapFile(previewPath, maxTargetPx = 160)
            }
        }
    }
    val loadedBmp = bmp
    val isTallWatchface = isWatchface && loadedBmp != null && loadedBmp.height > loadedBmp.width * 1.35f
    if (isTallWatchface) {
        // Render tall Band 7 watchface previews inside a miniature 192:490 capsule bezel
        Box(
            modifier = Modifier.width(42.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0A0A0C),
                border = BorderStroke(1.dp, Color(0xFF2E2E33)),
                modifier = Modifier.width(28.dp).aspectRatio(192f / 490f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black)
                ) {
                    Image(
                        bitmap = loadedBmp,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    } else {
        val iconShape = if (isMiniApp) CircleShape else RoundedCornerShape(10.dp)
        Surface(
            shape = iconShape,
            color = if (loadedBmp != null && isMiniApp) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(42.dp).clip(iconShape)
        ) {
            if (loadedBmp != null) {
                Image(
                    bitmap = loadedBmp,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(iconShape)
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isWatchface) Icons.Outlined.Watch else Icons.Outlined.Apps,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InventoryRowItem(
    title: String,
    badge: String,
    badgeIsWarning: Boolean,
    badgeIsActive: Boolean,
    description: String,
    isWatchface: Boolean,
    isMiniApp: Boolean = false,
    iconPath: String?,
    previewPath: String?,
    imageVersion: Long = 0L,
    selectionMode: Boolean = false,
    selectable: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    canUninstall: Boolean,
    canActivate: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onActivate: () -> Unit,
    onUninstall: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val okGreen = if (isDark) StatusGreenDark else StatusGreen
    val accent = if (isDark) SignalOrangeDark else SignalOrange
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                    enabled = selectable,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            AppIconBox(
                iconPath = iconPath,
                previewPath = previewPath,
                imageVersion = imageVersion,
                label = title,
                isWatchface = isWatchface,
                isMiniApp = isMiniApp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = when {
                            badgeIsActive -> if (isDark) StatusGreenSoftDark else StatusGreenSoft
                            badgeIsWarning -> accent.copy(alpha = 0.14f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    badgeIsActive -> okGreen
                                    badgeIsWarning -> accent
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Text(
                    description,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (!selectionMode) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "标注",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (canActivate || canUninstall) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 54.dp)) {
                if (badgeIsWarning) {
                    OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(8.dp)) {
                        Text("标注类型", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (canActivate) {
                    OutlinedButton(onClick = onActivate, shape = RoundedCornerShape(8.dp)) {
                        Text("设为表盘", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (canUninstall) {
                    OutlinedButton(
                        onClick = onUninstall,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Text("卸载", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalRecordRow(
    rec: LocalAppRecord,
    dateFmt: SimpleDateFormat,
    selectionMode: Boolean = false,
    selectable: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    canUninstall: Boolean,
    onUninstall: () -> Unit,
    onRemoveRecord: () -> Unit
) {
    val isWf = rec.kindLabel == "表盘"
    val isMiniApp = !isWf && rec.kindLabel != "固件包"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { m -> if (selectionMode && selectable) m.clickable { onToggleSelect() } else m }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelect() },
                enabled = selectable,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        AppIconBox(
            iconPath = rec.iconPath,
            previewPath = rec.previewPath,
            imageVersion = rec.installedAt,
            label = rec.name,
            isWatchface = isWf,
            isMiniApp = isMiniApp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = rec.name.ifBlank { rec.fileName.ifBlank { rec.appIdHex ?: "未命名" } },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val info = buildString {
                rec.kindLabel?.let { append("$it · ") }
                if (rec.installedAt > 0L) append(dateFmt.format(Date(rec.installedAt)))
                if (rec.sizeBytes > 0) append(" · ${ByteUtils.formatSize(rec.sizeBytes.toLong())}")
            }
            if (info.isNotEmpty()) {
                Text(info, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!selectionMode) {
            if (canUninstall) {
                OutlinedButton(
                    onClick = onUninstall,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) { Text("卸载", style = MaterialTheme.typography.labelSmall) }
            } else {
                TextButton(onClick = onRemoveRecord) { Text("移除", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
