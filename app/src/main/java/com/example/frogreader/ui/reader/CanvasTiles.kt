package com.example.frogreader.ui.reader

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.lang.ref.WeakReference
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A repeated background and how much larger its picture is. */
internal class CanvasTile(val image: ImageBitmap, val scaleX: Float, val scaleY: Float)

/** Many groups of a board often repeat one picture: they share it, and it is no larger than a screen needs. */
internal object CanvasTiles {
    const val MAX_SIDE = 1_024
    private val tiles = HashMap<String, WeakReference<CanvasTile>>()
    private val loading = Mutex()

    suspend fun load(ref: String, read: () -> ByteArray?): CanvasTile? = loading.withLock {
        tiles[ref]?.get()?.let { return it }
        tiles.values.removeAll { it.get() == null }
        runCatching { read()?.let(::decode) }.getOrNull()?.also { tiles[ref] = WeakReference(it) }
    }

    fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > MAX_SIDE) sample *= 2
        return sample
    }

    private fun decode(bytes: ByteArray): CanvasTile? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(size.outWidth, size.outHeight) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return CanvasTile(bitmap.asImageBitmap(), size.outWidth.toFloat() / bitmap.width, size.outHeight.toFloat() / bitmap.height)
    }
}
