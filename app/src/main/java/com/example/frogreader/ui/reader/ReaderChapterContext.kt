package com.example.frogreader.ui.reader

import java.util.Locale

/**
 * Where the chapters begin that the bottom bar names. An entry of the contents is a chapter of its own, unless it is
 * only a number inside a named one: "15" in "Chapter 1: Mrs. Tassenbaum" still belongs to that chapter.
 */
internal fun readerNamedChapterStarts(
    navigation: List<ReaderNavigationEntry>,
    chapterStarts: List<Int>,
    chapterTitles: List<String?>,
    itemCount: Int,
): List<Int> {
    val tree = ReaderContentsTree(navigation.map { it.depth })
    fun ownerOf(entry: Int): Int {
        if (!isIndexWithoutTitle(cleanChapterTitle(navigation[entry].title.orEmpty()))) return entry
        val parent = tree.ancestorsOf(entry).firstOrNull { !navigation[it].title.isNullOrBlank() } ?: return entry
        return if (readerChapterHeading(navigation[parent].title.orEmpty()).label != null) parent else entry
    }
    val entries = navigation.indices.mapNotNull { index ->
        (navigation[index].target as? ReaderNavigationTarget.ReadingOrder)?.let { it.chapterIndex to (it.flatItemIndex to index) }
    }.groupBy({ it.first }, { it.second })
    val starts = sortedSetOf<Int>()
    var owner = -1
    chapterStarts.forEachIndexed { chapter, start ->
        val end = chapterStarts.getOrNull(chapter + 1) ?: itemCount
        // Parent and child often share an anchor: the deepest entry names it, as in the bar.
        val named = entries[chapter].orEmpty().filter { it.first in start until end }.groupBy { it.first }
            .map { (item, same) -> item to same.maxWith(compareBy({ navigation[it.second].depth }, { it.second })).second }
            .sortedBy { it.first }
        val first = named.firstOrNull()
        val title = chapterTitles.getOrNull(chapter)?.let(::cleanChapterTitle).orEmpty()
        // A picture or an ornament above the first heading is a part of the same chapter.
        val ownBeginning = first == null || first.first > start && title.isNotEmpty() &&
            title != cleanChapterTitle(navigation[first.second].title.orEmpty())
        if (ownBeginning) {
            starts += start
            owner = -1
        }
        named.forEachIndexed { index, (item, entry) ->
            val next = ownerOf(entry)
            if (next != owner) starts += if (index == 0 && !ownBeginning) start else item
            owner = next
        }
    }
    return starts.filter { it in 0 until itemCount.coerceAtLeast(1) }
}

/** How deep in the contents the chapters lie that begin at [starts]. Those the contents do not name are the deepest. */
internal fun readerChapterLevels(navigation: List<ReaderNavigationEntry>, starts: List<Int>): Map<Int, Int> {
    val levels = HashMap<Int, Int>()
    for (entry in navigation) {
        val item = (entry.target as? ReaderNavigationTarget.ReadingOrder)?.flatItemIndex ?: continue
        // A picture above the heading belongs to the chapter, so the chapter may begin a little before its entry.
        val found = starts.binarySearch(item)
        val start = starts.getOrNull(if (found >= 0) found else -found - 2) ?: continue
        levels[start] = minOf(entry.depth, levels[start] ?: Int.MAX_VALUE)
    }
    return levels
}

internal data class ReaderChapterHeading(val label: String?, val title: String)

private val numberedChapter = Regex(
    "^(chapter|section|part|book|глава|раздел|часть|книга|розділ|підрозділ|частина)\\s+" +
        "(\\d+(?:\\.\\d+)*|[ivxlcdm]+)(?=\\s|[.:：—–-]|$)",
    RegexOption.IGNORE_CASE,
)
private val bareChapterNumber = Regex("^(?:[IVXLCDM]+|\\d+(?:\\.\\d+)*)(?=[.:：](?!\\d))")
private val chapterTitleSeparator = Regex("^\\s*[.:：—–-]?\\s*")

internal fun cleanChapterTitle(text: String): String =
    text.replace('\u00A0', ' ').trim().replace(Regex("""\s+"""), " ")

/** Split only recognizable numbering; an ordinary title must never lose its first word. */
internal fun readerChapterHeading(text: String): ReaderChapterHeading {
    val normalized = cleanChapterTitle(text)
    val prefix = numberedChapter.find(normalized) ?: bareChapterNumber.find(normalized)
        ?: return ReaderChapterHeading(null, normalized)
    val title = normalized.substring(prefix.range.last + 1).replaceFirst(chapterTitleSeparator, "")
    return if (title.isBlank()) ReaderChapterHeading(null, normalized)
        else ReaderChapterHeading(prefix.value, title)
}

internal data class ReaderBottomBarHeading(val context: String, val title: String)

private val bareSubchapter = Regex(
    """^(?:[0-9]+(?:\.[0-9]+)*|[ivxlcdm]+|§\s*[0-9]+)$""",
    RegexOption.IGNORE_CASE,
)

/** True when the entry is merely a numbering marker without its own descriptive subtitle. */
private fun isIndexWithoutTitle(text: String): Boolean {
    if (text.matches(bareSubchapter)) return true
    val prefix = numberedChapter.find(text) ?: bareChapterNumber.find(text) ?: return false
    val title = text.substring(prefix.range.last + 1).replaceFirst(chapterTitleSeparator, "").trim()
    return title.isEmpty()
}

/**
 * Resolves context line and title line for the reader bottom bar.
 * Ensures:
 * - No raw newlines or unnormalized whitespace cause premature line truncation
 * - Subchapters like "15" or "Раздел 1" inside "Глава 1: Миссис Тассенбаум..." promote the real chapter name
 *   to the title line while showing chapter and section numbers in the context line
 * A title too long for one line is fitted by the bar itself, see ReaderBarChapter.
 */
internal fun resolveReaderBottomBarHeading(
    activeLabel: String,
    activeParents: List<String>,
): ReaderBottomBarHeading {
    val cleanLabel = cleanChapterTitle(activeLabel)
    val cleanParents = activeParents.map(::cleanChapterTitle).filter(String::isNotBlank)

    if (isIndexWithoutTitle(cleanLabel) && cleanParents.isNotEmpty()) {
        val parentHeading = readerChapterHeading(cleanParents.last())
        if (parentHeading.label != null) {
            val ancestorContext = cleanParents.dropLast(1).lastOrNull()?.let { anc ->
                val ancHeading = readerChapterHeading(anc)
                ancHeading.label ?: ancHeading.title
            }
            val context = listOfNotNull(ancestorContext, parentHeading.label, cleanLabel).joinToString(" · ")
            return ReaderBottomBarHeading(context = context, title = parentHeading.title)
        } else {
            val ancestorContext = cleanParents.dropLast(1).lastOrNull()?.let { anc ->
                val ancHeading = readerChapterHeading(anc)
                ancHeading.label ?: ancHeading.title
            }
            val context = listOfNotNull(ancestorContext, cleanParents.last()).joinToString(" · ")
            return ReaderBottomBarHeading(context = context, title = cleanLabel)
        }
    }

    val heading = readerChapterHeading(cleanLabel)
    if (heading.label != null) {
        val parentContext = cleanParents.lastOrNull()?.let { anc ->
            val ancHeading = readerChapterHeading(anc)
            ancHeading.label ?: ancHeading.title
        }
        val context = listOfNotNull(parentContext, heading.label).joinToString(" · ")
        return ReaderBottomBarHeading(context = context, title = heading.title)
    } else {
        val parentContext = cleanParents.lastOrNull()?.let { anc ->
            val ancHeading = readerChapterHeading(anc)
            ancHeading.label ?: ancHeading.title
        }
        val context = parentContext.orEmpty()
        return ReaderBottomBarHeading(context = context, title = heading.title)
    }
}

/** A nav root sometimes repeats the publication title rather than naming a part. */
internal fun readerVisibleChapterParents(bookTitle: String, parents: List<String>): List<String> {
    fun identity(text: String) = text.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    val book = identity(bookTitle)
    return parents.map(::cleanChapterTitle).dropWhile { book.isNotEmpty() && identity(it) == book }
}

/** The current TOC section, including its enclosing books/parts/chapters. */
internal data class ReaderChapterContext(
    val title: String?,
    val parents: List<String>,
    val firstItem: Int,
    val endItemExclusive: Int,
    val navigationIndex: Int? = null,
)

/** Resolves navigation anchors, including several subchapters in one spine chapter. */
internal class ReaderChapterContexts(
    private val navigation: List<ReaderNavigationEntry>,
    private val chapterStarts: List<Int>,
    private val chapterTitles: List<String?>,
    chapterDepths: List<Int>,
    private val itemCount: Int,
) {
    private val navigationTree = ReaderContentsTree(navigation.map { it.depth })
    private val chapterTree = ReaderContentsTree(chapterDepths)
    private val readingEntries = navigation.mapIndexedNotNull { index, entry ->
        (entry.target as? ReaderNavigationTarget.ReadingOrder)?.let { index to it }
    }.groupBy { it.second.chapterIndex }

    fun at(flatIndex: Int, chapter: Int): ReaderChapterContext {
        val chapterStart = chapterStarts.getOrElse(chapter) { 0 }
        val chapterEnd = chapterStarts.getOrNull(chapter + 1) ?: itemCount
        val entries = readingEntries[chapter].orEmpty().filter {
            it.second.flatItemIndex in chapterStart until chapterEnd
        }
        // Parent and child often share an anchor. Prefer the deepest entry;
        // later sibling aliases win only when their depth also matches.
        val current = entries.filter { it.second.flatItemIndex <= flatIndex }
            .maxWithOrNull(
                compareBy<Pair<Int, ReaderNavigationTarget.ReadingOrder>> { it.second.flatItemIndex }
                    .thenBy { navigation[it.first].depth }
                    .thenBy { it.first },
            )
        if (current == null) {
            return ReaderChapterContext(
                title = chapterTitles.getOrNull(chapter),
                parents = chapterTree.ancestorsOf(chapter).asReversed().mapNotNull {
                    chapterTitles.getOrNull(it)?.takeIf(String::isNotBlank)
                },
                firstItem = chapterStart,
                endItemExclusive = entries.minOfOrNull { it.second.flatItemIndex } ?: chapterEnd,
            )
        }
        val (entryIndex, target) = current
        return ReaderChapterContext(
            title = navigation[entryIndex].title?.takeIf(String::isNotBlank)
                ?: chapterTitles.getOrNull(chapter),
            parents = navigationTree.ancestorsOf(entryIndex).asReversed().mapNotNull {
                navigation[it].title?.takeIf(String::isNotBlank)
            },
            firstItem = target.flatItemIndex,
            endItemExclusive = entries.asSequence().map { it.second.flatItemIndex }
                .filter { it > target.flatItemIndex }.minOrNull() ?: chapterEnd,
            navigationIndex = entryIndex,
        )
    }
}

/** Preview metadata for chapter display and haptic tick identification while scrubbing. */
internal data class ReaderChapterPreview(
    val chapterId: Any,
    val label: String,
    val parents: List<String> = emptyList(),
)

/** Pure function resolving the chapter preview for any given track fraction. */
internal fun resolveReaderChapterPreview(
    fraction: Float,
    usePages: Boolean,
    pageCount: Int?,
    fullPages: List<BookPage>?,
    chapterStartPages: List<Int>?,
    chapterStarts: List<Int>,
    itemCount: Int,
    chapterAtItem: (Int) -> Int,
    chapterContexts: ReaderChapterContexts,
    bookTitle: String,
    defaultChapterName: (Int) -> String,
): ReaderChapterPreview {
    val safeF = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    val item = if (usePages && pageCount != null && pageCount > 0) {
        val targetPage = ReaderNavigationPolicy.progressTargetIndex(
            fraction = safeF,
            firstIndex = 0,
            lastIndexInclusive = pageCount - 1,
        )
        fullPages?.getOrNull(targetPage)?.firstItemIndex
            ?: run {
                val chap = chapterStartPages?.indexOfLast { it <= targetPage }?.coerceAtLeast(0) ?: 0
                chapterStarts.getOrElse(chap) { 0 }
            }
    } else {
        ReaderNavigationPolicy.progressTargetIndex(
            fraction = safeF,
            firstIndex = 0,
            lastIndexInclusive = (itemCount - 1).coerceAtLeast(0),
        )
    }
    val safeItem = item.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    val chapter = chapterAtItem(safeItem)
    val ctx = chapterContexts.at(safeItem, chapter)
    val label = ctx.title?.takeIf(String::isNotBlank) ?: defaultChapterName(chapter)
    val parents = readerVisibleChapterParents(bookTitle, ctx.parents)
    return ReaderChapterPreview(
        chapterId = ctx.navigationIndex?.let { "nav_$it" } ?: "chap_$chapter",
        label = label,
        parents = parents,
    )
}

