package com.band7.installer.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.band7.installer.data.Band7ResourceCatalog
import com.band7.installer.model.ConnectionState
import com.band7.installer.model.InstallerUiState
import com.band7.installer.protocol.ByteUtils
import com.band7.installer.protocol.InstallMode
import com.band7.installer.protocol.PackageKind
import com.band7.installer.ui.components.Band7CircularIconPreview
import com.band7.installer.ui.components.Band7ScreenPreview
import com.band7.installer.ui.components.decodeNonBlankBitmapBytes
import com.band7.installer.ui.theme.MonoFontFamily
import com.band7.installer.ui.theme.SignalOrange
import com.band7.installer.ui.theme.SignalOrangeDark
import com.band7.installer.ui.theme.StatusGreen
import com.band7.installer.ui.theme.StatusGreenDark
import com.band7.installer.ui.theme.StatusGreenSoft
import com.band7.installer.ui.theme.StatusGreenSoftDark
import com.band7.installer.ui.theme.WarningAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstallScreen(
    state: InstallerUiState,
    onPickPackage: () -> Unit,
    onClearPackage: () -> Unit,
    onSelectMode: (InstallMode) -> Unit,
    onStartInstall: () -> Unit,
    onCancelInstall: () -> Unit,
    onGoToBindTab: () -> Unit,
    onGoToUninstallTab: () -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val accent = if (isDark) SignalOrangeDark else SignalOrange
    val okGreen = if (isDark) StatusGreenDark else StatusGreen

    var showDangerConfirm by remember { mutableStateOf(false) }
    var showReinstallConfirm by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showPreviewZoom by remember { mutableStateOf(false) }

    val isReady = state.connectionState == ConnectionState.READY
    val isInstalling = state.installProgress.isActive || state.connectionState == ConnectionState.INSTALLING
    val isCompleted = state.installProgress.isCompleted && !isInstalling
    val pkg = state.selectedPackage

    val iconBitmap = remember(pkg?.iconBytes) {
        decodeNonBlankBitmapBytes(pkg?.iconBytes)
    }
    val previewBitmap = remember(pkg?.previewBytes) {
        decodeNonBlankBitmapBytes(pkg?.previewBytes)
    }
    val isWatchface = pkg?.kind == PackageKind.WATCHFACE
    val isMiniApp = pkg?.kind == PackageKind.APP
    val topPreviewBitmap = if (isWatchface) (previewBitmap ?: iconBitmap) else previewBitmap
    val zoomBitmap = topPreviewBitmap ?: iconBitmap
    val showCircularZoom = isMiniApp && topPreviewBitmap == null
    val showHeaderThumb = !(isWatchface && topPreviewBitmap != null)

    if (showPreviewZoom && zoomBitmap != null && pkg != null) {
        AlertDialog(
            onDismissRequest = { showPreviewZoom = false },
            title = { Text(pkg.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (showCircularZoom) {
                        Band7CircularIconPreview(
                            bitmap = zoomBitmap,
                            contentDescription = pkg.displayTitle,
                            size = 128.dp
                        )
                    } else {
                        Band7ScreenPreview(
                            bitmap = zoomBitmap,
                            contentDescription = pkg.displayTitle,
                            width = 168.dp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreviewZoom = false }) { Text("关闭") }
            }
        )
    }

    if (showDangerConfirm) {
        AlertDialog(
            onDismissRequest = { showDangerConfirm = false },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("刷写固件确认") },
            text = { Text("该文件为手环固件包。请确认型号与手环 7 一致且电量充足。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDangerConfirm = false
                        onStartInstall()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("继续") }
            },
            dismissButton = {
                TextButton(onClick = { showDangerConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showReinstallConfirm && pkg != null) {
        AlertDialog(
            onDismissRequest = { showReinstallConfirm = false },
            title = { Text("重新安装？") },
            text = { Text("「${pkg.displayTitle}」刚刚已经安装完成，确定要再次写入手环吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReinstallConfirm = false
                        if (state.selectedMode.isDangerous) {
                            showDangerConfirm = true
                        } else {
                            onStartInstall()
                        }
                    }
                ) { Text("再次安装", color = accent) }
            },
            dismissButton = {
                TextButton(onClick = { showReinstallConfirm = false }) { Text("取消") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // File picker / preview surface
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = if (pkg == null) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (pkg == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickPackage() }
                        .padding(horizontal = 24.dp, vertical = 44.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.FileOpen,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "选择本地安装包",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = ".bin   .zip   .zab",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (topPreviewBitmap != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Band7ScreenPreview(
                                bitmap = topPreviewBitmap,
                                contentDescription = pkg.displayTitle,
                                width = if (topPreviewBitmap.height > topPreviewBitmap.width * 1.35f) 96.dp else 168.dp,
                                onClick = { showPreviewZoom = true }
                            )
                            Text(
                                text = "点击放大预览",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showHeaderThumb) {
                            val headerBmp = iconBitmap ?: previewBitmap
                            val thumbShape = if (isMiniApp) CircleShape else RoundedCornerShape(14.dp)
                            Surface(
                                shape = thumbShape,
                                color = if (headerBmp != null && isMiniApp) {
                                    androidx.compose.ui.graphics.Color.Transparent
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(thumbShape)
                                    .let { m -> if (zoomBitmap != null) m.clickable { showPreviewZoom = true } else m }
                            ) {
                                if (headerBmp != null) {
                                    Image(
                                        bitmap = headerBmp,
                                        contentDescription = pkg.displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(thumbShape)
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (pkg.kind == PackageKind.WATCHFACE) Icons.Outlined.Watch else Icons.Outlined.Apps,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = pkg.displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(pkg.kind.label)
                                    append(" · ")
                                    append(ByteUtils.formatSize(pkg.sizeBytes.toLong()))
                                    pkg.appVersion?.let { append(" · v$it") }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isInstalling) {
                            IconButton(onClick = onClearPackage) {
                                Icon(Icons.Outlined.Close, contentDescription = "清除", modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = pkg.appDescription ?: pkg.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        MetaRow("文件", pkg.fileName, mono = true)
                        if (iconBitmap == null && previewBitmap == null) {
                            MetaRow("预览", "此包未内嵌可解析预览图", mono = false)
                        }
                        pkg.appAuthor?.let { MetaRow("作者", it, mono = false) }
                        pkg.appId?.let { id ->
                            val hex = id.toLongOrNull()?.let { " (0x${String.format("%08X", it.toInt())})" }.orEmpty()
                            MetaRow("ID", "$id$hex", mono = true)
                        }
                        pkg.extractedInnerName?.let { MetaRow("内部包", it, mono = true) }
                    }

                    pkg.warnings.forEach { warning ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = WarningAmber, modifier = Modifier.size(15.dp).padding(top = 2.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(warning, style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                        }
                    }

                    if (!isInstalling && !isCompleted) {
                        TextButton(
                            onClick = onPickPackage,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("更换文件", color = accent)
                        }
                    }
                }
            }
        }

        // Progress / Result
        AnimatedVisibility(
            visible = isInstalling || state.installProgress.isCompleted || state.installProgress.errorText != null
        ) {
            val prog = state.installProgress
            val bg = when {
                prog.isCompleted -> if (isDark) StatusGreenSoftDark else StatusGreenSoft
                prog.errorText != null -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surface
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (prog.isCompleted) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = okGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                        } else if (prog.errorText != null) {
                            Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = prog.errorText ?: if (prog.isCompleted) "安装完成" else "正在写入",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (isInstalling) {
                            Text(
                                text = "${prog.percent}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = accent
                            )
                        }
                    }
                    if (isInstalling) {
                        LinearProgressIndicator(
                            progress = { prog.fraction },
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${ByteUtils.formatSize(prog.bytesSent.toLong())} / ${ByteUtils.formatSize(prog.totalBytes.toLong())}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (prog.speedBytesPerSec > 0f) {
                                Text(
                                    "${ByteUtils.formatSize(prog.speedBytesPerSec.toLong())}/s",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (prog.isCompleted) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = onGoToUninstallTab) {
                                Text("去管理页", color = okGreen, maxLines = 1, softWrap = false)
                            }
                            TextButton(onClick = onClearPackage) {
                                Text("清空", maxLines = 1, softWrap = false)
                            }
                            if (pkg != null && isReady) {
                                TextButton(onClick = { showReinstallConfirm = true }) {
                                    Text("重新安装", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    } else if (prog.errorText != null && pkg != null && isReady) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = onStartInstall) { Text("重试", color = accent) }
                            TextButton(onClick = onClearPackage) { Text("换文件") }
                        }
                    }
                }
            }
        }

        // Single decisive primary action
        if (isInstalling) {
            OutlinedButton(
                onClick = onCancelInstall,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("取消")
            }
        } else {
            Button(
                onClick = {
                    when {
                        !isReady -> onGoToBindTab()
                        pkg == null || isCompleted -> onPickPackage()
                        state.selectedMode.isDangerous -> showDangerConfirm = true
                        else -> onStartInstall()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = when {
                        !isReady -> "先连接手环 7"
                        pkg == null -> "选择文件"
                        isCompleted -> "选择下一个文件"
                        else -> "安装到小米手环 7"
                    },
                    maxLines = 1
                )
            }
        }

        // Discreet mode override when a package is loaded
        if (pkg != null && !isInstalling) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "传输模式：${state.selectedMode.shortLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InstallMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.selectedMode == mode,
                                    onClick = { onSelectMode(mode) },
                                    label = { Text(mode.shortLabel) }
                                )
                            }
                        }
                        Text(
                            state.selectedMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Clean monochrome resource list (zero repeated badges or teal tiles)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "常用资源",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Band7ResourceCatalog.items.forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                                    }.onFailure {
                                        Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                Icons.Outlined.NorthEast,
                                contentDescription = "打开",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun MetaRow(label: String, value: String, mono: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = if (mono) MonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
