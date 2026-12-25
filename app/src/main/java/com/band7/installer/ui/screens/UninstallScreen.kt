package com.band7.installer.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.band7.installer.data.LocalAppRecord
import com.band7.installer.model.AuthMode
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.protocol.ByteUtils
import com.band7.installer.protocol.InstalledApp
import com.band7.installer.protocol.InstalledType
import com.band7.installer.protocol.ZeppOsAppsProtocol
import com.band7.installer.ui.theme.SuccessGreen
import com.band7.installer.ui.theme.SuccessGreenSoft
import com.band7.installer.ui.theme.SuccessGreenSoftDark
import com.band7.installer.ui.theme.WarningAmber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UninstallScreen(
    state: InstallerUiState,
    onGoToBindTab: () -> Unit,
    onRefreshApps: () -> Unit,
    onUninstallApp: (appIdInt: Int, appIdHex: String) -> Unit,
    onActivateWatchface: (idInt: Int, idHex: String, label: String) -> Unit,
    onSaveNote: (appIdHex: String, note: String, description: String?, kindLabel: String?) -> Unit,
    onDeleteLocalRecord: (String) -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    // 0 = 小程序, 1 = 表盘
    var sectionTab by remember { mutableIntStateOf(0) }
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

    // Detail dialog
    detailApp?.let { app ->
        val title = app.customNote ?: app.displayName ?: if (app.type == InstalledType.WATCHFACE) "第三方表盘" else "第三方应用"
        AlertDialog(
            onDismissRequest = { detailApp = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = when {
                                app.isCurrentWatchface -> "当前使用中的表盘"
                                app.isBuiltInWatchface -> "官方内置表盘（不可卸载）"
                                app.type == InstalledType.WATCHFACE -> "第三方表盘"
                                app.type == InstalledType.APP -> "第三方小程序"
                                else -> "未标注类型 · 点「编辑标注」归类"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = app.description
                            ?: "手环蓝牙协议不返回名称和描述。若是本软件安装的会自动保存；否则可点击「编辑备注」自行标注。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("ID：0x${app.appIdHex}（十进制 ${app.appIdInt.toUInt()}）", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    app.version?.let { Text("版本：v$it", style = MaterialTheme.typography.labelSmall) }
                    app.author?.let { Text("开发者：$it", style = MaterialTheme.typography.labelSmall) }
                    if (app.sizeBytes > 0) Text("大小：${ByteUtils.formatSize(app.sizeBytes.toLong())}", style = MaterialTheme.typography.labelSmall)
                    app.fileName?.takeIf { it.isNotBlank() }?.let { Text("源文件：$it", style = MaterialTheme.typography.labelSmall) }
                    app.installedAt?.takeIf { it > 0L }?.let { Text("安装时间：${dateFmt.format(Date(it))}", style = MaterialTheme.typography.labelSmall) }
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
                ) { Text("编辑标注") }
            },
            dismissButton = {
                TextButton(onClick = { detailApp = null }) { Text("关闭") }
            }
        )
    }

    confirmUninstall?.let { app ->
        val label = app.customNote ?: app.displayName ?: "ID 0x${app.appIdHex}"
        val typeText = when (app.type) {
            InstalledType.WATCHFACE -> "表盘"
            InstalledType.APP -> "小程序"
            else -> "未确认类型项目（可能是表盘或小程序）"
        }
        AlertDialog(
            onDismissRequest = { confirmUninstall = null },
            icon = if (app.type == InstalledType.UNKNOWN || app.type == InstalledType.WATCHFACE) {
                { Icon(Icons.Rounded.WarningAmber, null, tint = WarningAmber) }
            } else null,
            title = { Text("确认卸载「$label」？") },
            text = {
                Text(
                    buildString {
                        append("类型：$typeText\n")
                        append("ID：0x${app.appIdHex}\n\n")
                        if (app.type == InstalledType.UNKNOWN) {
                            append("⚠️ 当前未完成表盘列表区分，建议确认它不是你正在使用的表盘后再卸载。")
                        } else if (app.type == InstalledType.WATCHFACE) {
                            append("卸载后该表盘将从手环中移除。")
                        } else {
                            append("卸载后该小程序将从手环中移除。")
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
                ) { Text("确认卸载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = null }) { Text("取消") }
            }
        )
    }

    confirmManual?.let { (idInt, idHex, label) ->
        AlertDialog(
            onDismissRequest = { confirmManual = null },
            title = { Text("确认卸载 $label？") },
            text = { Text("将发送卸载指令，目标 ID: 0x$idHex。\n请确认它不是当前使用中的表盘或内置模块。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUninstallApp(idInt, idHex)
                        confirmManual = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("确认卸载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmManual = null }) { Text("取消") }
            }
        )
    }

    noteEditingApp?.let { app ->
        AlertDialog(
            onDismissRequest = { noteEditingApp = null },
            title = { Text("标注类型与备注") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "这是你手环里已安装的项目（ID 0x${app.appIdHex}），选择类型后会自动归类到对应标签页：",
                        style = MaterialTheme.typography.bodySmall,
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
                        label = { Text("名称（如：第三方小爱、某款表盘）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descBuffer,
                        onValueChange = { descBuffer = it },
                        label = { Text("型号或备注（可选）") },
                        minLines = 2,
                        maxLines = 4,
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
            dismissButton = {
                TextButton(onClick = { noteEditingApp = null }) { Text("取消") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!isReady) {
            Surface(
                onClick = onGoToBindTab,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "连接小米手环 7 后可查看并管理已安装的小程序与表盘",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Text("去绑定", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    // Clean iOS / HyperOS segmented pill control
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            listOf(
                                0 to "小程序${if (appItems.isNotEmpty()) " ${appItems.size}" else ""}",
                                1 to "表盘${if (watchfaceItems.isNotEmpty()) " ${watchfaceItems.size}" else ""}"
                            ).forEach { (idx, label) ->
                                val selected = sectionTab == idx
                                Surface(
                                    onClick = { sectionTab = idx },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(onClick = onRefreshApps, enabled = isReady && !state.isLoadingApps) {
                        if (state.isLoadingApps) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                        }
                    }
                }

                state.appsStatusHint?.let { hint ->
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                val hasUnnamed = state.installedApps.any {
                    it.type != InstalledType.SYSTEM && it.customNote.isNullOrBlank() && it.displayName.isNullOrBlank()
                }
                if (hasUnnamed) {
                    Text(
                        text = "提示：通过本软件安装的会自动记录名称、类型和图标；更早装的旧软件手环只返回 ID，点右侧编辑图标即可自己标注是「小程序」还是「表盘」并备注名称。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val currentList = if (sectionTab == 0) appItems else watchfaceItems
                if (currentList.isEmpty() && extraLocalRecords.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(
                                imageVector = if (sectionTab == 1) Icons.Rounded.Watch else Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                        Text(
                            text = when {
                                state.isLoadingApps -> "正在读取手环内容..."
                                !isReady -> "尚未连接小米手环 7"
                                sectionTab == 1 -> "暂无已标注的表盘"
                                else -> "暂无第三方小程序"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                state.isLoadingApps -> "请保持手机靠近手环，稍等片刻"
                                !isReady -> "连接后可查看、标注并一键卸载已安装的内容"
                                sectionTab == 1 -> "旧表盘会先出现在「小程序」列表，点右侧编辑图标即可归类"
                                else -> "通过「安装」页安装的小程序会自动显示在这里"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        if (!isReady && !state.isLoadingApps) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = onGoToBindTab,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("去连接手环", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else {
                    currentList.forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val isWf = item.type == InstalledType.WATCHFACE
                        val title = item.customNote ?: item.displayName ?: if (isWf) "第三方表盘" else if (item.type == InstalledType.UNKNOWN) "待确认项目" else "第三方小程序"
                        val badge = when {
                            item.isCurrentWatchface -> "使用中"
                            item.isBuiltInWatchface -> "内置"
                            item.type == InstalledType.UNKNOWN -> "待确认"
                            isWf -> "表盘"
                            else -> "小程序"
                        }
                        val protectDelete = item.isCurrentWatchface || item.isBuiltInWatchface
                        val descLine = item.description ?: if (item.type == InstalledType.UNKNOWN) {
                            "旧安装项 · ID 0x${item.appIdHex}${item.version?.let { " · v$it" } ?: ""} · 点编辑可标注类型和名称"
                        } else {
                            "ID 0x${item.appIdHex}${item.version?.let { " · v$it" } ?: ""} · 点此查看详情或修改备注"
                        }

                        InventoryRowItem(
                            title = title,
                            badge = badge,
                            badgeIsWarning = item.type == InstalledType.UNKNOWN,
                            badgeIsActive = item.isCurrentWatchface,
                            description = descLine,
                            isWatchface = isWf,
                            iconPath = item.iconPath,
                            canUninstall = isReady && !state.isUninstalling && !protectDelete,
                            canActivate = isReady && isWf && !item.isCurrentWatchface && state.authMode == AuthMode.AUTH_KEY,
                            onClick = { detailApp = item },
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
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("本地安装记录", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        }
                        extraLocalRecords.forEachIndexed { idx, rec ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            LocalRecordRow(
                                rec = rec,
                                dateFmt = dateFmt,
                                canUninstall = isReady && !state.isUninstalling && !rec.appIdHex.isNullOrBlank(),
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
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showSystemApps = !showSystemApps }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("查看手环自带功能 (${systemItems.size})", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Icon(if (showSystemApps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                    }
                    AnimatedVisibility(visible = showSystemApps) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            systemItems.forEach { sys ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(sys.displayName ?: sys.appIdHex, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text("系统", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { showManualUninstall = !showManualUninstall }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "找不到项目？手动输入 ID 卸载",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(if (showManualUninstall) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(visible = showManualUninstall) {
                    Column(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualIdInput,
                            onValueChange = { manualIdInput = it; manualError = null },
                            label = { Text("应用或表盘 ID（如 26411 或 0x0000672B）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        manualError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        Button(
                            onClick = {
                                val parsed = ZeppOsAppsProtocol.parseAppIdInput(manualIdInput)
                                if (parsed == null) manualError = "请输入有效的数字或十六进制 ID"
                                else confirmManual = Triple(parsed, String.format("%08X", parsed), manualIdInput)
                            },
                            enabled = isReady && !state.isUninstalling && manualIdInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("发送卸载") }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun AppIconBox(iconPath: String?, label: String, isWatchface: Boolean = false) {
    val bmp = remember(iconPath) {
        if (iconPath.isNullOrBlank()) null
        else runCatching {
            val f = File(iconPath)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
        }.getOrNull()
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(46.dp)
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isWatchface) Icons.Rounded.Watch else Icons.Rounded.Apps,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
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
    iconPath: String?,
    canUninstall: Boolean,
    canActivate: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onActivate: () -> Unit,
    onUninstall: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconBox(iconPath = iconPath, label = title, isWatchface = isWatchface)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = when {
                            badgeIsActive -> if (isDark) SuccessGreenSoftDark else SuccessGreenSoft
                            badgeIsWarning -> WarningAmber.copy(alpha = 0.16f)
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                badgeIsActive -> SuccessGreen
                                badgeIsWarning -> WarningAmber
                                else -> MaterialTheme.colorScheme.primary
                            },
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "备注", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (canActivate || canUninstall) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 58.dp)) {
                if (badgeIsWarning) {
                    OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(10.dp)) {
                        Text("标注类型", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (canActivate) {
                    OutlinedButton(onClick = onActivate, shape = RoundedCornerShape(10.dp)) {
                        Text("设为当前表盘", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (canUninstall) {
                    OutlinedButton(
                        onClick = onUninstall,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                    ) {
                        Text("卸载", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
    canUninstall: Boolean,
    onUninstall: () -> Unit,
    onRemoveRecord: () -> Unit
) {
    val isWf = rec.kindLabel == "表盘"
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIconBox(iconPath = rec.iconPath, label = rec.name, isWatchface = isWf)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rec.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                rec.description ?: rec.fileName.ifBlank { "已通过本软件安装" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            val info = buildString {
                rec.kindLabel?.let { append("$it · ") }
                if (rec.installedAt > 0L) append(dateFmt.format(Date(rec.installedAt)))
                if (rec.sizeBytes > 0) append(" · ${ByteUtils.formatSize(rec.sizeBytes.toLong())}")
                if (!rec.version.isNullOrBlank()) append(" · v${rec.version}")
            }
            if (info.isNotEmpty()) Text(info, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (canUninstall) {
            OutlinedButton(
                onClick = onUninstall,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
            ) { Text("卸载", style = MaterialTheme.typography.labelMedium) }
        } else {
            TextButton(onClick = onRemoveRecord) { Text("移除", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
