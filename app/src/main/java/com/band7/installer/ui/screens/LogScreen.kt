package com.band7.installer.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.band7.installer.model.LogEntry
import com.band7.installer.model.LogLevel
import com.band7.installer.ui.theme.MonoFontFamily
import com.band7.installer.ui.theme.SignalOrange
import com.band7.installer.ui.theme.SignalOrangeDark
import com.band7.installer.ui.theme.StatusGreen
import com.band7.installer.ui.theme.StatusGreenDark
import com.band7.installer.ui.theme.WarningAmber

@Composable
fun LogScreen(
    logs: List<LogEntry>,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    var showRawHex by remember { mutableStateOf(true) }
    val filtered = remember(logs, showRawHex) {
        if (showRawHex) logs else logs.filter { it.level != LogLevel.TX && it.level != LogLevel.RX }
    }
    val listState = rememberLazyListState()

    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showRawHex,
                onClick = { showRawHex = !showRawHex },
                label = { Text("显示 BLE 帧 (TX/RX)") }
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    val text = filtered.joinToString("\n") {
                        "[${it.timestamp}] ${it.level.name}/${it.tag}: ${it.message}"
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("WristDropLogs", text))
                        Toast.makeText(context, "已复制 ${filtered.size} 条日志", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "无法访问剪贴板", Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "复制日志")
            }
            IconButton(onClick = onClearLogs) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = "清空日志")
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize()
        ) {
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "暂无日志记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val isDark = isSystemInDarkTheme()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered) { entry ->
                        val tagColor = when (entry.level) {
                            LogLevel.ERROR -> MaterialTheme.colorScheme.error
                            LogLevel.WARN -> WarningAmber
                            LogLevel.TX -> if (isDark) SignalOrangeDark else SignalOrange
                            LogLevel.RX -> if (isDark) StatusGreenDark else StatusGreen
                            LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = entry.timestamp.substringBeforeLast('.'),
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = entry.tag,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = tagColor
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = entry.message,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
