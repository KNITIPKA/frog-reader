package com.example.frogreader.data.parser

/** Which font of a `font-family` list the book is set in. `css_font_families.rs` does the same. */
internal object CssFontFamilies {

    /** Families the app has itself, and the general kinds. */
    private val inApp = setOf(
        "literata", "ibm plex sans", "ibm plex sans var", "times", "times new roman", "liberation serif", "arial",
        "helvetica", "liberation sans", "courier", "courier new", "liberation mono",
        "serif", "sans-serif", "monospace", "cursive",
    )

    private val cursive = listOf("corsiva", "brush script", "handwriting", "zapfino", "snell", "edwardian script")
    private val monospace = listOf(
        "consola", "courier", "menlo", "monaco", "typewriter", "source code", "fira code", "lucida console", "andale mono",
    )
    private val sansSerif = listOf(
        "sans", "arial", "helvetica", "verdana", "tahoma", "calibri", "trebuchet", "segoe", "futura", "frutiger",
        "univers", "myriad", "roboto", "lucida grande", "century gothic", "franklin gothic", "avenir", "optima",
        "candara", "corbel", "geneva", "lato", "montserrat", "san francisco", "system-ui",
    )
    private val serif = listOf(
        "serif", "times", "georgia", "garamond", "palatino", "book antiqua", "cambria", "constantia", "minion",
        "caslon", "baskerville", "bookman", "schoolbook", "bodoni", "didot", "sabon", "charter", "charis", "gentium",
        "merriweather", "hoefler", "goudy", "bembo", "plantin", "perpetua", "bookerly",
    )

    /**
     * The first font of the list that there is: a missing one is passed over for the next, down to the general
     * kind at the end. When there is none at all, the kind of a well-known font stands for it. Null leaves the
     * declaration alone.
     */
    fun available(names: List<String>, embedded: Set<String>): String? =
        names.firstOrNull { it in embedded || it in inApp } ?: names.firstNotNullOfOrNull(::kindOf)

    private fun kindOf(name: String): String? {
        fun has(known: List<String>) = known.any { it in name }
        val mono = name.split(' ', '-', '_').any { it.endsWith("mono") || it == "monospace" }
        return when {
            has(cursive) -> "cursive"
            mono || has(monospace) -> "monospace"
            has(sansSerif) -> "sans-serif"
            has(serif) -> "serif"
            else -> null
        }
    }

    /** Every file of a `src` list that may be a font Android reads. */
    fun files(src: String): List<String> = URL.findAll(src).map { it.groupValues[1] }.filterNot { url ->
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        path.endsWith(".eot") || path.endsWith(".svg")
    }.take(MAX_FILES).toList()

    private const val MAX_FILES = 256
    private val URL = Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""")
}
