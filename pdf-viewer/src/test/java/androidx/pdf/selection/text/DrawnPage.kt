package androidx.pdf.selection.text

/** A page described by what is drawn on it, for tests. Every letter is [size] / 2 wide. */
internal class DrawnPage(private val width: Float = 600f, private val height: Float = 800f) {
    private val codes = ArrayList<Int>()
    private val flags = ArrayList<Byte>()
    private val boxes = ArrayList<Float>()

    fun text(x: Float, y: Float, text: String, size: Float = 10f) = apply {
        var left = x
        for (char in text) {
            put(char.code, left, y, left + size / 2, y + size)
            left += size / 2
        }
        breakLine()
    }

    fun rtl(right: Float, y: Float, text: String, size: Float = 10f) = apply {
        var edge = right
        for (char in text) {
            put(char.code, edge - size / 2, y, edge, y + size)
            edge -= size / 2
        }
        breakLine()
    }

    fun down(x: Float, y: Float, text: String, size: Float = 10f) = apply {
        text.forEachIndexed { i, char -> put(char.code, x, y + i * size, x + size, y + (i + 1) * size) }
        breakLine()
    }

    fun put(code: Int, left: Float, top: Float, right: Float, bottom: Float, generated: Boolean = false) = apply {
        codes += code
        flags += if (generated) PageGlyphs.GENERATED else 0
        boxes += listOf(left, top, right, bottom)
    }

    private fun breakLine() = put('\n'.code, 0f, 0f, 0f, 0f, generated = true)

    fun glyphs() = PageGlyphs(width, height, codes.toIntArray(), flags.toByteArray(), boxes.toFloatArray())
    fun read(): PageText = PageText.of(glyphs())!!
}

internal val PageText.all: String get() = text(TextSpan(0, length))
internal fun PageText.wordTextAt(x: Float, y: Float, reach: Float = 8f): String? = wordAt(x, y, reach)?.let(::text)
