package com.example.frogreader.reader

import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.TableCell
import com.example.frogreader.data.model.TableRow
import com.example.frogreader.ui.reader.CanvasTiles
import com.example.frogreader.ui.reader.LongTableRows
import com.example.frogreader.ui.reader.LongTables
import com.example.frogreader.ui.reader.rememberTableLayout
import com.example.frogreader.ui.reader.tablePieces
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LongTableTest {
    private val table = ContentElement.Table(
        List(2_000) { row -> TableRow(List(3) { TableCell(AnnotatedString("r$row c$it")) }, isHeader = row == 0) },
    )

    @Test fun `only the rows near the screen exist, wherever the list stands`() {
        val list = LazyListState()
        val rows = HashSet<Int>()
        lateinit var tables: LongTables
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            val scope = rememberCoroutineScope()
            tables = remember { LongTables(list, scope) { 0 } }
            LazyColumn(Modifier.fillMaxSize(), list) {
                item { Spacer(Modifier.height(100.dp)) }
                item {
                    val layout = rememberTableLayout(table, 300, ReaderSettings(), 16f, null, emptyMap(), tables, 1)
                    if (layout == null) Spacer(Modifier.height(500.dp))
                    else LongTableRows(layout, tables, 1, Modifier) { piece ->
                        DisposableEffect(piece) { rows += piece; onDispose { rows -= piece.toSet() } }
                        Spacer(Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) {
                            piece.sumOf { layout.rowHeightsPx[it] }.toDp()
                        }))
                    }
                }
                item { Spacer(Modifier.height(2_000.dp)) }
            }
        }
        val view = activity.window.decorView
        // Measured on another thread, however long that takes here.
        repeat(100) { if (rows.isEmpty()) settle(view) }
        assertTrue("$rows", 0 in rows && rows.size < 300)

        val target = SelectionOffsets.of(table, 1_500)
        val top = tables.rowTop(table, target)!!
        runBlocking { list.scrollToItem(1, top) }
        settle(view)
        assertTrue("${rows.minOrNull()}..${rows.maxOrNull()}", 1_500 in rows && 0 !in rows && rows.size < 300)

        // Back into the table from below: its end is there, and the list has not moved.
        runBlocking { list.scrollToItem(2, 0) }
        settle(view)
        runBlocking { list.scrollToItem(1, tables.rowTop(table, SelectionOffsets.of(table, 1_999))!!) }
        settle(view)
        assertTrue(1_999 in rows)
        // In the same test, because Compose under Robolectric runs the effects of only one activity in a process.
        openedInside(activity)
        controller.destroy()
    }

    /** Opened inside a long table, the list keeps its place while the table is measured. */
    private fun openedInside(activity: ComponentActivity) {
        val list = LazyListState(1, 9_000)
        lateinit var tables: LongTables
        var measured = false
        var waited = false
        activity.setContent {
            val scope = rememberCoroutineScope()
            tables = remember { LongTables(list, scope) { 0 } }
            LazyColumn(Modifier.fillMaxSize(), list) {
                item { Spacer(Modifier.height(100.dp)) }
                item {
                    val layout = rememberTableLayout(table, 300, ReaderSettings(), 16f, null, emptyMap(), tables, 1)
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val room = remember { tables.roomPx(1, 2_000) }
                    if (layout == null) waited = true else measured = true
                    Spacer(Modifier.height(with(density) { (layout?.rowHeightsPx?.sum() ?: room).toDp() }))
                }
            }
        }
        repeat(100) { if (!measured) settle(activity.window.decorView) }
        assertTrue("waited $waited, measured $measured, ${list.firstVisibleItemIndex} ${list.firstVisibleItemScrollOffset}", waited && measured)
        assertEquals(1 to 9_000, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }

    @Test fun `pieces cover every row once and do not cut a tall cell`() {
        val tall = BooleanArray(100).also { it.fill(true, 20, 30) }
        val pieces = tablePieces(100, tall, 24)
        assertEquals((0 until 100).toList(), pieces.flatten())
        assertEquals(0..30, pieces.first())
    }

    @Test fun `a repeated background is kept no larger than the screen needs`() {
        assertEquals(1, CanvasTiles.sampleSize(1_024, 300))
        assertEquals(4, CanvasTiles.sampleSize(4_000, 4_000))
        assertEquals(8, CanvasTiles.sampleSize(100, 8_000))
    }

    private object SelectionOffsets {
        fun of(table: ContentElement.Table, row: Int): Int =
            com.example.frogreader.ui.reader.selection.SelectionText.tableCellSpans(table)[row].first().start
    }

    private fun settle(view: View) {
        repeat(40) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            view.requestLayout()
            Thread.sleep(10)
        }
    }
}
