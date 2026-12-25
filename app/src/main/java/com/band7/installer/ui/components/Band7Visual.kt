package com.band7.installer.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.band7.installer.R

/**
 * Clean studio render of Xiaomi Smart Band 7 on transparent background.
 */
@Composable
fun Band7CapsuleIcon(
    connected: Boolean,
    batteryPercent: Int? = null,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp
) {
    Image(
        painter = painterResource(id = R.drawable.band7_hero),
        contentDescription = "小米手环 7",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .alpha(if (connected) 1f else 0.92f)
    )
}
