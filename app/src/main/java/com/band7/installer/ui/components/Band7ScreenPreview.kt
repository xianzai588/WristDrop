package com.band7.installer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Displays a real extracted Xiaomi Smart Band 7 watchface/app preview image inside
 * a restrained matte-black 192:490 capsule bezel frame.
 */
@Composable
fun Band7ScreenPreview(
    bitmap: ImageBitmap,
    contentDescription: String,
    modifier: Modifier = Modifier,
    width: Dp = 104.dp,
    onClick: (() -> Unit)? = null
) {
    val isTall = bitmap.height > bitmap.width * 1.35f
    val cornerRadius = if (isTall) width * 0.42f else 18.dp
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = Color(0xFF0A0A0C),
        border = BorderStroke(1.5.dp, Color(0xFF2E2E33)),
        modifier = modifier
            .then(
                if (isTall) {
                    Modifier.width(width).aspectRatio(192f / 490f)
                } else {
                    Modifier.width(width.coerceAtLeast(132.dp)).aspectRatio(
                        (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.65f, 1.8f)
                    )
                }
            )
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape((cornerRadius - 4.dp).coerceAtLeast(8.dp)))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = if (isTall) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
