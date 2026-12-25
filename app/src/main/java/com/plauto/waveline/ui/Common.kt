package com.plauto.waveline.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}

private data class CachedCover(val modifiedAt: Long, val bitmap: ImageBitmap)

/** Byte-budgeted in-memory cache for decoded local cover art (avoids re-decoding on scroll). */
private val localCovers: LruCache<String, CachedCover> = object : LruCache<String, CachedCover>(
    (Runtime.getRuntime().maxMemory() / 16L).coerceIn(8L * 1024 * 1024, 32L * 1024 * 1024).toInt(),
) {
    override fun sizeOf(key: String, value: CachedCover): Int =
        (value.bitmap.width * value.bitmap.height * 4).coerceAtLeast(1)
}

private fun decodeSampled(path: String, targetPx: Int): ImageBitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val modifiedAt = file.lastModified()
    val key = "$path:$targetPx"
    localCovers.get(key)?.let { cached ->
        if (cached.modifiedAt == modifiedAt) return cached.bitmap
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()?.also {
        localCovers.put(key, CachedCover(modifiedAt, it))
    }
}

/** Thumbnails of online songs, kept in memory so scrolling doesn't fetch them again. */
private val thumbnails = LruCache<String, ImageBitmap>(80)

private fun loadThumbnail(url: String): ImageBitmap? {
    thumbnails.get(url)?.let { return it }
    val connection = URL(url).openConnection() as HttpURLConnection
    return try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
        val bytes = connection.inputStream.use { it.readBytes() }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.also { thumbnails.put(url, it) }
    } finally {
        connection.disconnect()
    }
}

/** [path] is a local image file, or an https URL for songs that haven't been downloaded. */
@Composable
fun CoverArt(path: String?, modifier: Modifier = Modifier, cornerDp: Int = 12, targetPx: Int = 600) {
    val cachedInitial = if (path == null) null
    else if (path.startsWith("https://")) thumbnails.get(path)
    else localCovers.get("$path:$targetPx")?.bitmap

    val bitmap by produceState<ImageBitmap?>(initialValue = cachedInitial, path, targetPx) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            runCatching {
                if (path.startsWith("https://")) loadThumbnail(path) else decodeSampled(path, targetPx)
            }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(cornerDp.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A2A3F), Color(0xFF1B1B22)))),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
        }
    }
}

private val coverTints = LruCache<String, Int>(64)

private fun extractAmbientColor(path: String): Color? {
    coverTints.get(path)?.let { return Color(it) }
    val bmp = if (path.startsWith("https://")) {
        loadThumbnail(path)?.let {
            // Sample directly from the cached thumbnail via Android bitmap decoding fallback if needed
            null
        }
    } else {
        val file = File(path)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 24 && bounds.outHeight / (sample * 2) >= 24) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null

    try {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var weightSum = 0.0
        for (px in pixels) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val sat = if (maxC == 0) 0.0 else (maxC - minC).toDouble() / maxC
            // Favor saturated mid-tones so dark/white borders don't wash out the tint.
            val weight = 0.25 + sat * 2.0
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            weightSum += weight
        }
        if (weightSum <= 0.0) return null
        val r = (rSum / weightSum).toInt().coerceIn(0, 255)
        val g = (gSum / weightSum).toInt().coerceIn(0, 255)
        val b = (bSum / weightSum).toInt().coerceIn(0, 255)
        val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        coverTints.put(path, argb)
        return Color(argb)
    } finally {
        bmp.recycle()
    }
}

/** Extracts a subtle dominant color from [path] for the Now Playing ambient background wash. */
@Composable
fun rememberCoverTint(path: String?, enabled: Boolean): Color? {
    val tint by produceState<Color?>(initialValue = null, path, enabled) {
        value = if (!enabled || path.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching { extractAmbientColor(path) }.getOrNull()
        }
    }
    return tint
}
