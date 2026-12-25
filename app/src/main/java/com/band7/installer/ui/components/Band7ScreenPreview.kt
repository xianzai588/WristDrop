package com.band7.installer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
    minNonTallWidth: Dp = 132.dp,
    cornerOverride: Dp? = null,
    borderWidth: Dp = 1.5.dp,
    innerPadding: Dp = 4.dp,
    onClick: (() -> Unit)? = null
) {
    val isTall = bitmap.height > bitmap.width * 1.35f
    val cornerRadius = cornerOverride ?: if (isTall) width * 0.42f else (if (width < 64.dp) 10.dp else 18.dp)
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = Color(0xFF0A0A0C),
        border = BorderStroke(borderWidth, Color(0xFF2E2E33)),
        modifier = modifier
            .then(
                if (isTall) {
                    Modifier.width(width).aspectRatio(192f / 490f)
                } else {
                    Modifier.width(width.coerceAtLeast(minNonTallWidth)).aspectRatio(
                        (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.65f, 1.8f)
                    )
                }
            )
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clip(RoundedCornerShape((cornerRadius - innerPadding).coerceAtLeast(4.dp)))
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

/**
 * Displays a Xiaomi Smart Band 7 mini-app icon inside a circular AMOLED frame,
 * matching the band's circular launcher icon mask.
 */
@Composable
fun Band7CircularIconPreview(
    bitmap: ImageBitmap,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    borderWidth: Dp = 1.5.dp,
    innerPadding: Dp = 6.dp,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = CircleShape,
        color = Color(0xFF0A0A0C),
        border = BorderStroke(borderWidth, Color(0xFF2E2E33)),
        modifier = modifier
            .size(size)
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clip(CircleShape)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        }
    }
}

/**
 * Returns true when almost every sampled pixel is fully transparent or pure black
 * (e.g., AOD mask, empty background layer, or blank overlay).
 */
fun isBitmapMostlyBlank(bmp: android.graphics.Bitmap): Boolean {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return true
    val stepX = (w / 16).coerceAtLeast(1)
    val stepY = (h / 24).coerceAtLeast(1)
    var sampled = 0
    var visible = 0
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val px = bmp.getPixel(x, y)
            val a = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sampled++
            if (a > 24 && (r > 12 || g > 12 || b > 12)) visible++
            x += stepX
        }
        y += stepY
    }
    return sampled > 0 && visible * 100 / sampled < 3
}

/**
 * Decodes raw image bytes into an [ImageBitmap], returning null if invalid or mostly blank.
 */
fun decodeNonBlankBitmapBytes(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return runCatching {
        val bmp = decodeLegacyBmp32WithAlpha(bytes)
            ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return@runCatching null
        if (isBitmapMostlyBlank(bmp)) null else bmp.asImageBitmap()
    }.getOrNull()
}

/**
 * Decodes a cached image file into an [ImageBitmap], optionally downsampling for small thumbnails,
 * and returns null if missing, invalid, or mostly blank.
 * Also fixes previously cached 40-byte BITMAPINFOHEADER+BI_BITFIELDS BMP32 files whose alpha
 * channel Android `BitmapFactory`/Skia would otherwise drop (turning transparent green into green blocks).
 */
fun decodeNonBlankBitmapFile(path: String?, maxTargetPx: Int = 0): ImageBitmap? {
    if (path.isNullOrBlank()) return null
    return runCatching {
        val f = File(path)
        if (!f.exists()) return@runCatching null
        val legacyBmp = if (f.length() in 70L..(4L * 1024L * 1024L)) {
            val header = ByteArray(70)
            val read = f.inputStream().use { it.read(header) }
            if (read == 70 && isLegacyBmp32Header(header)) {
                decodeLegacyBmp32WithAlpha(f.readBytes())
            } else {
                null
            }
        } else {
            null
        }
        val bmp = if (legacyBmp != null) {
            if (maxTargetPx > 0 && maxOf(legacyBmp.width, legacyBmp.height) > maxTargetPx * 2) {
                val scale = maxTargetPx.toFloat() / maxOf(legacyBmp.width, legacyBmp.height)
                val sw = (legacyBmp.width * scale).toInt().coerceAtLeast(1)
                val sh = (legacyBmp.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(legacyBmp, sw, sh, true).also {
                    if (it !== legacyBmp) legacyBmp.recycle()
                }
            } else {
                legacyBmp
            }
        } else {
            val opts = if (maxTargetPx > 0) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / (sample * 2) >= maxTargetPx) {
                    sample *= 2
                }
                BitmapFactory.Options().apply { inSampleSize = sample }
            } else {
                null
            }
            BitmapFactory.decodeFile(f.absolutePath, opts)
        } ?: return@runCatching null
        if (isBitmapMostlyBlank(bmp)) null else bmp.asImageBitmap()
    }.getOrNull()
}

private fun isLegacyBmp32Header(bytes: ByteArray): Boolean {
    if (bytes.size < 70 || bytes[0] != 'B'.code.toByte() || bytes[1] != 'M'.code.toByte()) {
        return false
    }
    val bb = ByteBuffer.wrap(bytes, 0, 70).order(ByteOrder.LITTLE_ENDIAN)
    val dataOffset = bb.getInt(10)
    val dibSize = bb.getInt(14)
    val w = bb.getInt(18)
    val h = bb.getInt(22)
    val bpp = bb.getShort(28).toInt() and 0xFFFF
    val compression = bb.getInt(30)
    val rMask = bb.getInt(54)
    val gMask = bb.getInt(58)
    val bMask = bb.getInt(62)
    val aMask = bb.getInt(66)
    return dataOffset == 70 &&
        dibSize == 40 &&
        w in 1..1024 &&
        (-h) in 1..1024 &&
        bpp == 32 &&
        compression == 3 &&
        rMask == 0x00FF0000 &&
        gMask == 0x0000FF00 &&
        bMask == 0x000000FF &&
        aMask == 0xFF000000.toInt()
}

private fun decodeLegacyBmp32WithAlpha(bytes: ByteArray): Bitmap? {
    if (!isLegacyBmp32Header(bytes)) return null
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val w = bb.getInt(18)
    val h = -bb.getInt(22)
    val expectedBytes = w.toLong() * h.toLong() * 4L
    if (expectedBytes <= 0L || expectedBytes > 4L * 1024L * 1024L || bytes.size < 70 + expectedBytes.toInt()) {
        return null
    }
    val pixels = IntArray(w * h)
    bb.position(70)
    for (i in pixels.indices) {
        val px = bb.int
        pixels[i] = if ((px ushr 24) == 0) 0 else px
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}
