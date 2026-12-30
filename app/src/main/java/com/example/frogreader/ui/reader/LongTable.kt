package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.selection.SelectionText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/** Tables with more rows than this are drawn in pieces while scrolling: only the rows near the screen exist. */
internal const val LONG_TABLE_ROWS = 60
private const val ROWS_IN_A_PIECE = 24
private const val KEPT_LAYOUTS = 6

/** Up to this many rows are measured before a frame is missed for long, which is better than an empty moment. */
private const val ROWS_AT_ONCE = 300

/** What a layout was measured for. The table itself is compared by identity: it may hold thousands of cells. */
internal class MeasuredFor(
    val table: ContentElement.Table,
    val widthPx: Int,
    val density: Float,
    val fontScale: Float,
    val settings: ReaderSettings,
    val fontSize: Float,
    val language: String?,
    val fonts: Map<String, FontFamily>,
) {
    override fun equals(other: Any?): Boolean = other is MeasuredFor && table === other.table && widthPx == other.widthPx &&
        density == other.density && fontScale == other.fontScale && settings == other.settings &&
        fontSize == other.fontSize && language == other.language && fonts == other.fonts

    override fun hashCode(): Int = System.identityHashCode(table) * 31 + widthPx
}

/**
 * The long tables of one scrolling list: their layouts, kept between visits, and where the list stands. Main thread only.
 * A measurement once begun is finished in [scope] even when its table has been scrolled past.
 */
internal class LongTables(private val list: LazyListState, private val scope: CoroutineScope, private val sliceStart: () -> Int) {
    private val measuring = HashMap<MeasuredFor, Deferred<TableLayout>>()
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val layouts = object : LinkedHashMap<Any, TableLayout>(8, .75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Any, TableLayout>) = size > KEPT_LAYOUTS
    }

    fun find(key: Any): TableLayout? = layouts[key]
    fun keep(key: Any, layout: TableLayout) { layouts[key] = layout }

    suspend fun measured(key: MeasuredFor, measure: () -> TableLayout): TableLayout {
        find(key)?.let { return it }
        // Sizes passed on the way to the chosen one are not worth waiting for.
        measuring.keys.filter { it.table === key.table && it != key }.forEach { measuring.remove(it)?.cancel() }
        return measuring.getOrPut(key) {
            scope.async {
                try {
                    scope.async(worker) { measure() }.await().also { keep(key, it) }
                } finally {
                    measuring -= key
                }
            }
        }.await()
    }

    /** Waits for [table] if it is being measured. */
    suspend fun settle(table: ContentElement.Table) {
        measuring.entries.firstOrNull { it.key.table === table }?.value?.join()
    }

    /** A table above the top edge must have its true height at once, or the text under the finger would jump. */
    fun mustMeasureNow(itemIndex: Int, rows: Int): Boolean = Snapshot.withoutReadObservation {
        val local = itemIndex - sliceStart()
        local < list.firstVisibleItemIndex || local == list.firstVisibleItemIndex && rows <= ROWS_AT_ONCE
    }

    /** The height that stands in for a table being measured: enough to keep a place inside it on a screen of [screenPx]. */
    fun roomPx(itemIndex: Int, screenPx: Int): Int = Snapshot.withoutReadObservation {
        screenPx + if (itemIndex - sliceStart() == list.firstVisibleItemIndex) list.firstVisibleItemScrollOffset else 0
    }

    /** The part of the item to draw, a screen more on both sides, in pixels from its top. */
    fun near(itemIndex: Int, heightPx: Int): IntRange {
        val local = itemIndex - sliceStart()
        val info = list.layoutInfo
        val screen = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
        val first = list.firstVisibleItemIndex
        val top = when {
            // Before the list has been laid out anew this already tells where it is going.
            local == first -> list.firstVisibleItemScrollOffset
            local < first -> heightPx - screen
            else -> -(info.visibleItemsInfo.firstOrNull { it.index == local }?.offset ?: 0)
        }
        return top - screen..top + screen * 2
    }

    /** The top of the row that holds [charOffset], or null when the table was not measured yet. */
    fun rowTop(table: ContentElement.Table, charOffset: Int): Int? {
        if (table.rows.size <= LONG_TABLE_ROWS) return null
        val layout = layouts.entries.lastOrNull { (it.key as MeasuredFor).table === table }?.value ?: return null
        val row = SelectionText.tableCellSpans(table).indexOfLast { cells -> cells.firstOrNull()?.let { it.start <= charOffset } == true }
        return if (row < 0) null else (0 until row).sumOf { layout.rowHeightsPx[it] }
    }
}

/** Splits [rowCount] rows into pieces that no cell reaches across. */
internal fun tablePieces(rowCount: Int, noBreakAfterRow: BooleanArray, size: Int = ROWS_IN_A_PIECE): List<IntRange> = buildList {
    var start = 0
    while (start < rowCount) {
        var end = minOf(start + size, rowCount)
        while (end < rowCount && noBreakAfterRow.getOrElse(end - 1) { false }) end++
        add(start until end)
        start = end
    }
}

/** The layout of [table], measured right here, or beside the screen's own work when nothing depends on it yet. */
@Composable
internal fun rememberTableLayout(
    table: ContentElement.Table,
    widthPx: Int,
    settings: ReaderSettings,
    fontSize: Float,
    language: String?,
    bookFonts: Map<String, FontFamily>,
    longTables: LongTables?,
    itemIndex: Int,
): TableLayout? {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    fun measure() = measureTableLayout(
        table, measurer, Density(density.density, density.fontScale), settings, fontSize, widthPx, language, bookFonts,
    )
    val tables = longTables?.takeIf { table.rows.size > LONG_TABLE_ROWS }
        ?: return remember(table, widthPx, density.density, density.fontScale, settings, fontSize, language, bookFonts) { measure() }
    val key = remember(table, widthPx, density.density, density.fontScale, settings, fontSize, language, bookFonts) {
        MeasuredFor(table, widthPx, density.density, density.fontScale, settings, fontSize, language, bookFonts)
    }
    var layout by remember(key) {
        mutableStateOf(tables.find(key) ?: if (tables.mustMeasureNow(itemIndex, table.rows.size)) measure().also { tables.keep(key, it) } else null)
    }
    if (layout == null) LaunchedEffect(key) { layout = tables.measured(key) { measure() } }
    return layout
}

/** The rows of a long table in pieces. Those far from the screen are empty room of the same height. */
@Composable
internal fun LongTableRows(
    layout: TableLayout,
    longTables: LongTables,
    itemIndex: Int,
    modifier: Modifier,
    piece: @Composable (rows: IntRange) -> Unit,
) {
    val density = LocalDensity.current
    val pieces = remember(layout) { tablePieces(layout.rowHeightsPx.size, layout.grid.noBreakAfterRow) }
    val tops = remember(layout) {
        IntArray(pieces.size + 1).also { tops ->
            pieces.forEachIndexed { index, rows -> tops[index + 1] = tops[index] + rows.sumOf { layout.rowHeightsPx[it] } }
        }
    }
    val shown by remember(layout, longTables, itemIndex) {
        derivedStateOf {
            val near = longTables.near(itemIndex, tops.last())
            val first = pieces.indices.firstOrNull { tops[it + 1] >= near.first } ?: pieces.lastIndex
            val last = pieces.indices.lastOrNull { tops[it] <= near.last } ?: 0
            first..maxOf(first, last)
        }
    }
    Column(modifier) {
        pieces.forEachIndexed { index, rows ->
            key(index) {
                if (index in shown) Box { piece(rows) }
                else Spacer(Modifier.height(with(density) { (tops[index + 1] - tops[index]).toDp() }))
            }
        }
    }
}
