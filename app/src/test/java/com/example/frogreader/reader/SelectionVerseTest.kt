package com.example.frogreader.reader

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.SelectionEdge
import com.example.frogreader.ui.reader.selection.SelectionText
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Verse is one element per line: what the handles mark on the page must be what the quote keeps, letter for letter. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class SelectionVerseTest {
    private val verse = listOf("Meantime was Neptune moved with grief", "To see the Greeks so overmatched; and thus", "His fellow-warriors he addressed in haste.")
    private val controller = SelectionController().apply { textAt = verse::getOrNull }

    private fun quote() = controller.selectedText(verse.size) { ContentElement.Paragraph(AnnotatedString(verse[it])) }

    private fun showVerse() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            val highlights = rememberReaderHighlights(controller, emptyList(), emptyMap(), Color.Yellow)
            Box(Modifier.fillMaxSize().onGloballyPositioned { controller.space = it }) {
                Column(Modifier.padding(start = 40.dp, top = 80.dp)) {
                    verse.forEachIndexed { index, line ->
                        val fragment = rememberTextFragment(highlights, index, 0, line.length)
                        BasicText(line, Modifier.padding(start = (index * 14).dp).readerHighlights(fragment, highlights),
                            style = TextStyle(fontSize = 18.sp), onTextLayout = { fragment?.layout = it })
                    }
                }
            }
        }
        val root = activity.window.decorView
        repeat(8) {
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            root.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
        }
    }

    @Test fun `a handle stands at the letter it was put on, in every line`() {
        showVerse()
        verse.forEachIndexed { item, line ->
            for (offset in 1..line.length) {
                controller.set(BookSelection.of(BookAnchor(item, 0), BookAnchor(item, offset)))
                val caret = checkNotNull(controller.caretOf(SelectionEdge.END))
                assertEquals("${line.take(offset)}|", BookAnchor(item, offset), controller.anchorAt(caret.center))
                assertEquals(line.take(offset).trim(), quote())
            }
        }
    }

    @Test fun `words are taken whole, and only a handle can stop inside one`() {
        showVerse()
        val last = verse.last()
        val inside = last.indexOf("warriors") + 1
        controller.set(BookSelection.of(BookAnchor(2, 0), BookAnchor(2, inside)))
        val finger = checkNotNull(controller.caretOf(SelectionEdge.END)).center
        assertEquals("the handle keeps the exact letter", "His fellow-w", quote())
        // The same finger after a long press, which selects by words.
        val first = BookSelection.of(0, SelectionText.wordAt(verse[0], 0))
        controller.set(first.union(checkNotNull(controller.wordAt(finger))))
        assertEquals("Meantime was Neptune moved with grief\n\nTo see the Greeks so overmatched; and thus\n\nHis fellow-warriors", quote())
    }

    @Test fun `a tap finds the character under it and nothing beside the lines`() {
        showVerse()
        controller.set(BookSelection.of(BookAnchor(1, 7), BookAnchor(1, 8)))
        val start = checkNotNull(controller.caretOf(SelectionEdge.START)).center
        val end = checkNotNull(controller.caretOf(SelectionEdge.END)).center
        assertEquals(BookAnchor(1, 7), controller.characterAt((start + end) / 2f))
        assertNull(controller.characterAt(Offset(2f, start.y)))
        assertNull(controller.characterAt(Offset(start.x, 5f)))
    }
}
