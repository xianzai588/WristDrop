package com.band7.installer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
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
 * Minimalist geometric Xiaomi Smart Band 7 illustration matching the app's flat-clean visual system.
 */
@Composable
fun Band7CapsuleIcon(
    connected: Boolean,
    batteryPercent: Int? = null,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp
) {
    val isDark = isSystemInDarkTheme()
    // Keep the signature cobalt + Xiaomi orange brand mark alive even before connecting;
    // when connected, brighten the halo and animate full contrast.
    val haloColor = when {
        connected && isDark -> Color(0xFF172E54)
        connected -> Color(0xFFE6F0FF)
        isDark -> Color(0xFF19243A)
        else -> Color(0xFFEDF3FF)
    }
    val strapColor = when {
        connected && isDark -> Color(0xFF233A63)
        connected -> Color(0xFFCBD9F8)
        isDark -> Color(0xFF22304A)
        else -> Color(0xFFD9E4FA)
    }
    val bodyTop = if (connected) Color(0xFF2E74FF) else Color(0xFF4B84F5)
    val bodyBottom = if (connected) Color(0xFF1D4ED8) else Color(0xFF2B62DB)
    val ringColor = if (connected) Color.White else Color.White.copy(alpha = 0.88f)
    val accentDot = Color(0xFFFF6900)
    val ringSweep = ((batteryPercent ?: 75).coerceIn(8, 100) / 100f) * 280f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Soft circular backdrop halo for crisp visual grounding
        drawCircle(
            color = haloColor,
            radius = w * 0.48f,
            center = Offset(w / 2f, h / 2f)
        )

        // Clean integrated strap tabs (minimal flat geometry)
        val strapW = w * 0.30f
        val strapX = (w - strapW) / 2f
        drawRoundRect(
            color = strapColor,
            topLeft = Offset(strapX, h * 0.09f),
            size = Size(strapW, h * 0.22f),
            cornerRadius = CornerRadius(strapW * 0.34f, strapW * 0.34f)
        )
        drawRoundRect(
            color = strapColor,
            topLeft = Offset(strapX, h * 0.69f),
            size = Size(strapW, h * 0.22f),
            cornerRadius = CornerRadius(strapW * 0.34f, strapW * 0.34f)
        )

        // Iconic wide-pill Band 7 body (crisp upright cobalt / cool slate)
        val bodyW = w * 0.44f
        val bodyH = h * 0.64f
        val bodyX = (w - bodyW) / 2f
        val bodyY = (h - bodyH) / 2f
        drawRoundRect(
            brush = Brush.verticalGradient(colors = listOf(bodyTop, bodyBottom)),
            topLeft = Offset(bodyX, bodyY),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(bodyW * 0.48f, bodyW * 0.48f)
        )

        // Clean minimal screen ring (battery / connection indicator)
        val ringDiameter = bodyW * 0.56f
        val ringTopLeft = Offset(
            bodyX + (bodyW - ringDiameter) / 2f,
            bodyY + bodyH * 0.18f
        )
        val stroke = Stroke(width = w * 0.042f, cap = StrokeCap.Round)
        drawArc(
            color = ringColor.copy(alpha = if (connected) 0.26f else 0.35f),
            startAngle = -230f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = ringTopLeft,
            size = Size(ringDiameter, ringDiameter),
            style = stroke
        )
        drawArc(
            color = ringColor,
            startAngle = -230f,
            sweepAngle = ringSweep,
            useCenter = false,
            topLeft = ringTopLeft,
            size = Size(ringDiameter, ringDiameter),
            style = stroke
        )

        // Single crisp Xiaomi orange status dot + clean white pill bars
        drawCircle(
            color = accentDot,
            radius = w * 0.032f,
            center = Offset(ringTopLeft.x + ringDiameter / 2f, ringTopLeft.y + ringDiameter / 2f)
        )
        drawRoundRect(
            color = if (connected) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.82f),
            topLeft = Offset(bodyX + bodyW * 0.27f, bodyY + bodyH * 0.63f),
            size = Size(bodyW * 0.46f, bodyH * 0.068f),
            cornerRadius = CornerRadius(20f, 20f)
        )
        drawRoundRect(
            color = if (connected) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.48f),
            topLeft = Offset(bodyX + bodyW * 0.35f, bodyY + bodyH * 0.74f),
            size = Size(bodyW * 0.30f, bodyH * 0.048f),
            cornerRadius = CornerRadius(20f, 20f)
        )
    }
}
