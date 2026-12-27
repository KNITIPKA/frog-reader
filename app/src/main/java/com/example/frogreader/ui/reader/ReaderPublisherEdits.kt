package com.example.frogreader.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.frogreader.data.CustomFontGroup
import com.example.frogreader.data.ReaderFont
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.groupCustomFonts
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.data.selectCustomFontFamily
import com.example.frogreader.data.storeBookFontFamily
import com.example.frogreader.ui.theme.IBMPlexSansFamily
import com.example.frogreader.ui.theme.LiterataFamily
import com.example.frogreader.ui.theme.bundledFontFamilyForCss
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Changing something the book itself chose steps out of publisher's
 * formatting — the mode is a starting point, not a cage. What it had
 * already given is kept: the book's choices are written into the
 * reader's own settings first, and the edit lands on top of them, so
 * only the one thing the reader touched actually changes.
 */
internal class ReaderPublisherEdits(
    /** The style of the book while publisher's formatting is on. */
    private val book: PublisherStyle?,
    private val bookParagraphs: Int?,
    private val fontsDir: File,
    private val scope: CoroutineScope,
    /** The copy of the book's font family, shared by the ticks of a held stepper. */
    private val fontCopy: Array<Deferred<CustomFontGroup?>?>,
    private val onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    fun settings(edit: (ReaderSettings) -> ReaderSettings) = onUpdate(edit)

    /** [keepFont] is false when the edit IS the font — no point copying the book's face just to replace it. */
    fun leaving(dictated: Boolean, keepFont: Boolean = false, storedFamily: CustomFontGroup? = null): (ReaderSettings) -> ReaderSettings {
        if (!dictated) return { it }
        // Keep a book's generic category when leaving publisher formatting.
        // Sans adopts the reader's bundled IBM Plex Sans default.
        val genericFont = book?.fontCss?.takeIf { keepFont && book.fontPath == null }?.let {
            val bundled = bundledFontFamilyForCss(it)
            when {
                bundled === LiterataFamily -> ReaderFont.LITERATA
                bundled === IBMPlexSansFamily -> ReaderFont.SANS
                it == "serif" -> ReaderFont.SERIF
                it == "sans-serif" -> ReaderFont.SANS
                else -> null // monospace/cursive have no reader equivalent
            }
        }
        return { current ->
            // Rapid held steps build on the latest edit even before the
            // composition has observed that publisher formatting was left.
            if (!current.bookStyles) current else {
                var out = current.copy(bookStyles = false)
                bookParagraphs?.let { out = out.copy(paragraphSpacing = it) }
                book?.justify?.let { out = out.copy(justify = it) }
                book?.lineHeight?.let { out = out.copy(lineHeight = it) }
                book?.hyphenation?.let { out = out.copy(hyphenation = it) }
                if (book?.dropCaps == true) out = out.copy(dropCaps = true)
                when {
                    storedFamily != null -> out = out.selectCustomFontFamily(storedFamily)
                        .copy(customFontAxes = book?.fontTypography?.variationAxes.orEmpty())

                    genericFont != null -> out = out.copy(font = genericFont)
                }
                out
            }
        }
    }

    /** [dictated]: the thing being changed is the book's own choice. */
    fun update(dictated: Boolean, edit: (ReaderSettings) -> ReaderSettings) {
        val path = book?.fontPath?.takeIf { dictated }
        if (path == null) {
            val leave = leaving(dictated, keepFont = true)
            onUpdate { edit(leave(it)) }
            return
        }
        val faces = book.fontFaces
        val copy = fontCopy[0] ?: scope.async(Dispatchers.IO) {
            groupCustomFonts((faces.map { File(it.path) } + File(path)).distinct())
                .firstOrNull { it.contains(path) }
                ?.let { storeBookFontFamily(fontsDir, it) }
        }.also { fontCopy[0] = it }
        scope.launch {
            val leave = leaving(dictated = true, keepFont = true, storedFamily = copy.await())
            onUpdate { edit(leave(it)) }
        }
    }
}

@Composable
internal fun rememberReaderPublisherEdits(
    book: PublisherStyle?,
    bookParagraphs: Int?,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
): ReaderPublisherEdits {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update by rememberUpdatedState(onUpdate)
    val fontCopy = remember(book?.fontPath, book?.fontFaces) { arrayOfNulls<Deferred<CustomFontGroup?>>(1) }
    return remember(book, bookParagraphs, context, scope, fontCopy) {
        ReaderPublisherEdits(book, bookParagraphs, File(context.filesDir, "fonts"), scope, fontCopy) { update(it) }
    }
}

/**
 * The gap the book sets between ordinary paragraphs around the place being read, in the steps of the panel.
 * Null when the book leaves it to the reader.
 */
internal fun bookParagraphSpacing(items: List<ReaderItem>, around: Int, fontSize: Float): Int? {
    if (items.isEmpty()) return null
    val from = (around - 20).coerceIn(0, items.lastIndex)
    val gaps = items.subList(from, (from + 60).coerceAtMost(items.size)).mapNotNull { item ->
        val paragraph = item.element.takeUnless { item.isLoading } as? ContentElement.Paragraph ?: return@mapNotNull null
        val block = paragraph.block ?: return@mapNotNull null
        if (paragraph.style != ParagraphStyle.NORMAL || !block.spaceBeforeSpecified && !block.spaceAfterSpecified) return@mapNotNull null
        val (top, bottom) = ReaderMetrics.verticalPaddings(paragraph, fontSize, bookStyles = true)
        // The margins of the paragraph itself, not of a quote or a section around it.
        val own = item.publisherBoxes.lastOrNull { it.startsAtElement && it.endsAtElement }?.style
        top.value + bottom.value + ((own?.marginTopEm ?: 0f) + (own?.marginBottomEm ?: 0f)).coerceAtLeast(0f) * fontSize
    }
    if (gaps.isEmpty()) return null
    return (gaps.sorted()[gaps.size / 2] / ReaderSettings.PARAGRAPH_SPACING_STEP_DP).roundToInt()
        .coerceIn(0, ReaderSettings.MAX_PARAGRAPH_SPACING)
}
