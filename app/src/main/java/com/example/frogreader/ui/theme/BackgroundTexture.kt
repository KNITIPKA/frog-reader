package com.example.frogreader.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.example.frogreader.data.AppTheme
import com.example.frogreader.engine.RustBridge
import com.example.frogreader.engine.RustGrainNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Grain for the current theme. [strength] is how far it strays from the surface, in levels of 255. */
internal class BackgroundTexture(val tile: Bitmap, val strength: Float)

internal val LocalTexture = compositionLocalOf<BackgroundTexture?> { null }

/** Grain under the text of a book. It has a switch of its own in the reader, so it is null more often. */
internal val LocalPageTexture = compositionLocalOf<BackgroundTexture?> { null }

/** Black stays clean, so the pixels of an OLED screen stay off. A see-through color has no grain either. */
internal val Color.takesTexture: Boolean get() = alpha >= 1f && maxOf(red, green, blue) >= .02f

@Composable
internal fun rememberTexture(theme: AppTheme, enabled: Boolean): BackgroundTexture? {
    if (!enabled) return null
    val density = LocalDensity.current.density
    var tile by remember(density) { mutableStateOf(GrainTile.ready(density)) }
    // The first frame does not wait for it. The color is the same with and without grain, so it does not flash.
    LaunchedEffect(density) { if (tile == null) tile = GrainTile.load(density) }
    val grain = tile ?: return null
    return remember(theme, grain) {
        BackgroundTexture(grain, when (theme) {
            AppTheme.WHITE -> 1.6f
            AppTheme.SEPIA -> 2.3f
            AppTheme.DUSK -> 1.6f
            AppTheme.OLED -> 1.4f
        })
    }
}

/**
 * A page, a header or a panel filled with [color] and the grain of the theme. It replaces `background`.
 * The average color stays exactly [color], so a plain neighbour does not show an edge.
 */
@Composable
internal fun Modifier.texturedBackground(color: Color, texture: BackgroundTexture? = LocalTexture.current): Modifier {
    if (texture == null || !color.takesTexture) return background(color)
    return drawWithCache {
        // Nearly white has no room for the lighter half of the grain, so it gets less of it.
        val bright = maxOf(color.red, color.green, color.blue) > .985f
        val gain = texture.strength * (if (bright) .78f else 1f) / GrainTile.DEVIATION
        fun row(channel: Float) = floatArrayOf(gain, 0f, 0f, 0f, channel * 255f - gain * GrainTile.MIDDLE)
        val paint = Paint().apply {
            // One pixel of the tile is one pixel of the screen: no smoothing.
            shader = BitmapShader(texture.tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            colorFilter = ColorMatrixColorFilter(row(color.red) + row(color.green) + row(color.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
        }
        onDrawBehind {
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        }
    }
}

/** The same grain inside something already filled with [color], such as a Surface with its shape and shadow. */
@Composable
internal fun Modifier.textureOver(color: Color, texture: BackgroundTexture? = LocalTexture.current): Modifier =
    if (texture == null || !color.takesTexture) this else texturedBackground(color, texture)

/** The one tile of the app, made by Rust for the pixels of this screen. */
private object GrainTile {
    const val MIDDLE = 128f
    const val DEVIATION = 32f
    private const val SIZE = 384

    // Detail between these two is kept, in dp. Finer cannot be seen, coarser turns into blotches.
    private const val FINE = .28f
    private const val COARSE = .75f

    private class Made(val density: Float, val bitmap: Bitmap?)

    @Volatile
    private var made: Made? = null
    private val making = Mutex()

    fun ready(density: Float): Bitmap? = made?.takeIf { it.density == density }?.bitmap

    suspend fun load(density: Float): Bitmap? = withContext(Dispatchers.Default) {
        making.withLock { (made?.takeIf { it.density == density } ?: Made(density, make(density)).also { made = it }).bitmap }
    }

    private fun make(density: Float): Bitmap? {
        // Kept wide enough on a screen of low density, where a dot would be smaller than a pixel.
        val fine = (FINE * density).coerceAtLeast(.4f)
        val grey = RustBridge.shared.withFallback(enabled = true, kotlin = { null }) {
            RustGrainNative.tile(SIZE, fine, fine * COARSE / FINE)
        } ?: return null
        val pixels = IntArray(grey.size) { 0xFF000000.toInt() or (grey[it].toInt() and 0xFF) * 0x010101 }
        return Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }
}
