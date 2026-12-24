package com.band7.installer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Clean HyperOS-style drawn Xiaomi Smart Band 7 capsule illustration.
 */
@Composable
fun Band7CapsuleIcon(
    connected: Boolean,
    batteryPercent: Int? = null,
    modifier: Modifier = Modifier,
    size: Dp = 74.dp
) {
    val accentStart = if (connected) Color(0xFF22D3EE) else Color(0xFF94A3B8)
    val accentEnd = if (connected) Color(0xFF2563EB) else Color(0xFF64748B)
    val ringSweep = ((batteryPercent ?: 75).coerceIn(5, 100) / 100f) * 300f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strapW = w * 0.34f
        val strapX = (w - strapW) / 2f

        // Upper and lower straps
        drawRoundRect(
            color = Color(0xFF334155),
            topLeft = Offset(strapX, h * 0.02f),
            size = Size(strapW, h * 0.24f),
            cornerRadius = CornerRadius(strapW * 0.2f, strapW * 0.2f)
        )
        drawRoundRect(
            color = Color(0xFF1E293B),
            topLeft = Offset(strapX, h * 0.74f),
            size = Size(strapW, h * 0.24f),
            cornerRadius = CornerRadius(strapW * 0.2f, strapW * 0.2f)
        )

        // Metallic pill bezel
        val bodyW = w * 0.50f
        val bodyH = h * 0.74f
        val bodyX = (w - bodyW) / 2f
        val bodyY = (h - bodyH) / 2f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF94A3B8), Color(0xFF334155), Color(0xFF475569)),
                start = Offset(bodyX, bodyY),
                end = Offset(bodyX + bodyW, bodyY + bodyH)
            ),
            topLeft = Offset(bodyX, bodyY),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(bodyW * 0.46f, bodyW * 0.46f)
        )

        // Obsidian OLED glass
        val pad = w * 0.04f
        val scrX = bodyX + pad
        val scrY = bodyY + pad
        val scrW = bodyW - pad * 2
        val scrH = bodyH - pad * 2
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF111C2D), Color(0xFF050A14))
            ),
            topLeft = Offset(scrX, scrY),
            size = Size(scrW, scrH),
            cornerRadius = CornerRadius(scrW * 0.44f, scrW * 0.44f)
        )

        // Ring track
        val ringDiameter = scrW * 0.62f
        val ringTopLeft = Offset(
            scrX + (scrW - ringDiameter) / 2f,
            scrY + scrH * 0.20f
        )
        val stroke = Stroke(width = w * 0.045f, cap = StrokeCap.Round)
        drawArc(
            color = Color(0x2838BDF8),
            startAngle = -240f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = ringTopLeft,
            size = Size(ringDiameter, ringDiameter),
            style = stroke
        )
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(accentStart, accentEnd),
                start = ringTopLeft,
                end = Offset(ringTopLeft.x + ringDiameter, ringTopLeft.y + ringDiameter)
            ),
            startAngle = -240f,
            sweepAngle = ringSweep,
            useCenter = false,
            topLeft = ringTopLeft,
            size = Size(ringDiameter, ringDiameter),
            style = stroke
        )

        // Minimal digital clock bars
        drawRoundRect(
            color = Color(0xFFF1F5F9),
            topLeft = Offset(scrX + scrW * 0.24f, scrY + scrH * 0.64f),
            size = Size(scrW * 0.52f, scrH * 0.07f),
            cornerRadius = CornerRadius(8f, 8f)
        )
        drawRoundRect(
            color = if (connected) Color(0xFF38BDF8) else Color(0xFF64748B),
            topLeft = Offset(scrX + scrW * 0.32f, scrY + scrH * 0.76f),
            size = Size(scrW * 0.36f, scrH * 0.055f),
            cornerRadius = CornerRadius(8f, 8f)
        )
    }
}
