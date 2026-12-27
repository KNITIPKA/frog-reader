package com.example.frogreader.ui.reader

/** Exact transient locations used by the reader's in-book Back affordance. */
sealed interface ReaderReturnLocation {
    data class Main(
        val flatItemIndex: Int,
        /** Stable source-text anchor, or null for a non-text item/fallback. */
        val charOffset: Int? = null,
        val scrollOffset: Int = 0,
        /** Note-local location survives a change in the archive's chapter order. */
        val bundleAnchor: BundleAnchor? = null,
    ) : ReaderReturnLocation

    data class BundleAnchor(val path: String, val elementIndex: Int)

    data class Linked(
        val documentId: String,
        val itemIndex: Int,
        val scrollOffset: Int = 0,
    ) : ReaderReturnLocation

    /** Rich footnote surface plus the exact book surface underneath it. */
    data class Note(
        val noteKey: String,
        val itemIndex: Int = 0,
        val scrollOffset: Int = 0,
        val underlay: ReaderReturnLocation,
        val contextualReturn: Boolean = false,
    ) : ReaderReturnLocation
}

/**
 * Session-only browser-style history. It intentionally lives above format
 * parsers: FB2, EPUB, MOBI6 and KF8 links all arrive at the same typed reader
 * destinations and therefore get identical Back behaviour.
 */
internal class ReaderNavigationHistory(private val maxEntries: Int = 32) {
    private data class Entry(val location: ReaderReturnLocation, val temporary: Boolean, val systemBack: Boolean)

    private val entries = ArrayDeque<Entry>()

    init {
        require(maxEntries > 0)
    }

    val canGoBack: Boolean get() = entries.isNotEmpty()
    val size: Int get() = entries.size
    val lastIsTemporary: Boolean get() = entries.lastOrNull()?.temporary == true

    fun peek(): ReaderReturnLocation? = entries.lastOrNull()?.location

    fun usesSystemBack(): Boolean = entries.lastOrNull()?.systemBack == true

    fun push(location: ReaderReturnLocation, temporary: Boolean = false, systemBack: Boolean = false) {
        val entry = Entry(location, temporary, systemBack)
        if (entries.lastOrNull() == entry) return
        if (entries.size == maxEntries) entries.removeFirst()
        entries.addLast(entry)
    }

    fun pop(): ReaderReturnLocation? = entries.removeLastOrNull()?.location

    /** All at once: using a newer way back must not bring up a place that was left long before. */
    fun dropTemporary() {
        entries.removeAll { it.temporary }
    }

    fun clear() = entries.clear()
}
