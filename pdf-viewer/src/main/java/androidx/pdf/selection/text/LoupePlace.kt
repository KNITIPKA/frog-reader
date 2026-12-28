package androidx.pdf.selection.text

/**
 * The size and place of the loupe over the line a finger is on. Books and PDF draw it with their own
 * means and share this, so it looks and stands the same in both. All lengths are in pixels.
 */
class LoupePlace private constructor(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f

    companion object {
        const val ZOOM: Float = 1.3f
        const val RIM_DP: Float = 1f
        const val SHADOW_DP: Float = 6f

        /** Letters higher than this need no help, and would not fit. */
        const val MAX_LINE_DP: Float = 56f

        private const val WIDTH_DP = 156f
        private const val ROOM_DP = 14f
        private const val MIN_HEIGHT_DP = 44f
        private const val GAP_DP = 20f
        private const val EDGE_DP = 8f

        /**
         * @param x where the finger is along the line
         * @param lineTop the upper edge of the line, or of the finger's surroundings when lines go down the page
         * @param viewWidth the width that the loupe has to stay inside of
         */
        fun over(x: Float, lineTop: Float, lineHeight: Float, viewWidth: Float, density: Float): LoupePlace {
            val edge = EDGE_DP * density
            val width = minOf(WIDTH_DP * density, viewWidth - 2 * edge).coerceAtLeast(0f)
            val height = (lineHeight * ZOOM + ROOM_DP * density).coerceAtLeast(MIN_HEIGHT_DP * density)
            return LoupePlace(
                left = (x - width / 2f).coerceIn(edge, maxOf(edge, viewWidth - edge - width)),
                top = (lineTop - GAP_DP * density - height).coerceAtLeast(edge),
                width = width,
                height = height,
            )
        }
    }
}
