package com.example.frogreader.ui.stats

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

// A fine stipple in the illustration itself. One small, seamless tile at screen resolution.
// Applied before the book covers and type, so neither the titles nor the UI pick up noise.
private val paper by lazy {
    val random = Random(31)
    val side = 192
    val pixels = IntArray(side * side) {
        val grain = random.nextInt(-20, 21)
        if (grain < 0) (-grain shl 24) else (grain shl 24) or 0xffffff
    }
    val image = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

internal fun DrawScope.printGrain() = drawRect(paper)

/** Sparse, broken lines of light across the water, widening towards the shore. */
internal fun DrawScope.reflection(x: Float, y: Float, depth: Float, light: Color) {
    val random = Random(42)
    repeat(17) { index ->
        val t = index / 17f
        val length = (4 + random.nextFloat() * 14) * (1 + t)
        val center = x + (random.nextFloat() - .5f) * (12 + t * 36)
        drawRect(light, Offset(center - length / 2, y + t * depth), Size(length, .65f + t * .65f), .75f - t * .57f)
    }
}
