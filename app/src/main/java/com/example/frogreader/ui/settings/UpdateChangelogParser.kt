package com.example.frogreader.ui.settings

internal enum class ReleaseCategory {
    NEW,
    FIXES,
    PERFORMANCE,
    IMPROVEMENTS,
    OTHER,
}

internal data class ChangelogSection(
    val category: ReleaseCategory,
    val heading: String,
    val items: List<String>,
)

internal data class ParsedChangelog(
    val sections: List<ChangelogSection>,
) {
    val isEmpty: Boolean get() = sections.isEmpty()

    val totalItems: Int get() = sections.sumOf { it.items.size }

    fun countFor(category: ReleaseCategory): Int =
        sections.firstOrNull { it.category == category }?.items?.size ?: 0
}

internal object UpdateChangelogParser {
    private val markdownImageRegex = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val htmlCommentRegex = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val headingRegex = Regex("""^\s{0,3}#{1,6}\s+(.+?)\s*#*\s*$""")
    private val boldHeadingRegex = Regex("""^\s*\*\*([^*]+?)\*\*:?\s*$""")
    private val bulletRegex = Regex("""^\s{0,3}(?:[-*•]|\d+[.)])\s+(.+)$""")
    private val horizontalRuleRegex = Regex("""^\s{0,3}(?:[-*_]\s*){3,}$""")
    private val boldRegex = Regex("""\*\*(.+?)\*\*""")
    private val doubleUnderscoreRegex = Regex("""__(.+?)__""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val extraSpacesRegex = Regex("""\s{2,}""")

    fun parse(notes: String): ParsedChangelog {
        if (notes.isBlank()) return ParsedChangelog(emptyList())

        val cleanedInput = notes
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(htmlCommentRegex, "")

        val grouped = linkedMapOf<ReleaseCategory, MutableList<String>>()
        val headings = mutableMapOf<ReleaseCategory, String>()

        var currentCategory = ReleaseCategory.OTHER
        var activeBulletIndex: Int? = null
        var activeBulletCategory: ReleaseCategory? = null
        val paragraphBuffer = StringBuilder()

        fun flushParagraph() {
            val text = cleanInlineMarkdown(paragraphBuffer.toString())
            paragraphBuffer.clear()
            if (text.isNotEmpty()) {
                grouped.getOrPut(currentCategory) { mutableListOf() }.add(text)
            }
        }

        fun closeBullet() {
            activeBulletIndex = null
            activeBulletCategory = null
        }

        for (rawLine in cleanedInput.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flushParagraph()
                closeBullet()
                continue
            }
            if (horizontalRuleRegex.matches(trimmed)) {
                flushParagraph()
                closeBullet()
                continue
            }

            val headingMatch = headingRegex.matchEntire(rawLine) ?: boldHeadingRegex.matchEntire(rawLine)
            if (headingMatch != null) {
                flushParagraph()
                closeBullet()
                val rawHeading = cleanInlineMarkdown(headingMatch.groupValues[1]).trimEnd(':')
                if (rawHeading.isNotEmpty()) {
                    currentCategory = classifyHeading(rawHeading)
                    headings.putIfAbsent(currentCategory, rawHeading)
                }
                continue
            }

            val bulletMatch = bulletRegex.matchEntire(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                val itemText = cleanInlineMarkdown(bulletMatch.groupValues[1])
                if (itemText.isNotEmpty()) {
                    val list = grouped.getOrPut(currentCategory) { mutableListOf() }
                    list.add(itemText)
                    activeBulletCategory = currentCategory
                    activeBulletIndex = list.lastIndex
                } else {
                    closeBullet()
                }
                continue
            }

            val continuation = cleanInlineMarkdown(trimmed)
            if (continuation.isEmpty()) continue

            val bulletCat = activeBulletCategory
            val bulletIdx = activeBulletIndex
            if (bulletCat != null && bulletIdx != null) {
                val list = grouped[bulletCat]
                if (list != null && bulletIdx in list.indices) {
                    list[bulletIdx] = "${list[bulletIdx]} $continuation"
                    continue
                }
            }

            if (paragraphBuffer.isNotEmpty()) {
                paragraphBuffer.append(' ')
            }
            paragraphBuffer.append(trimmed)
        }

        flushParagraph()

        val orderedCategories = listOf(
            ReleaseCategory.NEW,
            ReleaseCategory.PERFORMANCE,
            ReleaseCategory.IMPROVEMENTS,
            ReleaseCategory.FIXES,
            ReleaseCategory.OTHER,
        )

        val sections = orderedCategories.mapNotNull { category ->
            val items = grouped[category]?.filter { it.isNotBlank() }.orEmpty()
            if (items.isEmpty()) {
                null
            } else {
                ChangelogSection(
                    category = category,
                    heading = headings[category].orEmpty(),
                    items = items,
                )
            }
        }
        return ParsedChangelog(sections)
    }

    fun classifyHeading(heading: String): ReleaseCategory {
        val normalized = heading.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(extraSpacesRegex, " ")
            .trim()

        if (normalized.isEmpty()) return ReleaseCategory.OTHER

        val tokens = normalized.split(' ').toSet()

        fun matchesAny(vararg needles: String): Boolean = needles.any { needle ->
            if (' ' in needle) {
                normalized.contains(needle)
            } else {
                tokens.contains(needle) || tokens.any { it.startsWith(needle) }
            }
        }

        return when {
            matchesAny("performance", "perf", "optimiz", "speed", "faster", "latency", "memory") ->
                ReleaseCategory.PERFORMANCE
            matchesAny("bug fix", "bugfix", "fix", "fixes", "fixed", "bug", "bugs", "hotfix", "crash") ->
                ReleaseCategory.FIXES
            matchesAny("what s new", "whats new", "added", "new", "feature", "features", "highlight", "highlights") ->
                ReleaseCategory.NEW
            matchesAny("what s changed", "whats changed", "changed", "changes", "improv", "enhanc", "updat", "ui", "ux", "polish", "refactor") ->
                ReleaseCategory.IMPROVEMENTS
            else -> ReleaseCategory.OTHER
        }
    }

    internal fun cleanInlineMarkdown(text: String): String = text
        .replace(markdownImageRegex, "")
        .replace(markdownLinkRegex, "$1")
        .replace(boldRegex, "$1")
        .replace(doubleUnderscoreRegex, "$1")
        .replace(inlineCodeRegex, "$1")
        .replace(extraSpacesRegex, " ")
        .trim()
}
