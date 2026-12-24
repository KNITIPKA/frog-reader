package com.example.frogreader.ui.motion

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

/**
 * A page that comes up from the bottom edge to make or edit something, and goes back down the same way.
 * It is opaque the whole time. The page underneath takes [underRisingPage] with the same [progress].
 */
internal fun Modifier.risingPage(progress: () -> Float): Modifier = graphicsLayer {
    translationY = size.height * (1f - progress().coerceIn(0f, 1f))
}

internal fun Modifier.underRisingPage(progress: () -> Float): Modifier = drawWithContent {
    val amount = progress().coerceIn(0f, 1f)
    // Fully covered: nothing here can be seen, so nothing is drawn.
    if (amount < 1f) {
        drawContent()
        if (amount > 0f) drawRect(Color.Black, alpha = amount * UnderPageVeil)
    }
}

/** How dark a page gets while another one covers it. */
internal const val UnderPageVeil = .25f
