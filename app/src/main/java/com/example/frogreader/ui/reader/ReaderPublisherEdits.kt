package com.example.frogreader.ui.reader

import androidx.compose.ui.text.font.FontFamily
import com.example.frogreader.data.BookChoice
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.ui.theme.isMonospaceFamily
import kotlin.math.roundToInt

/**
 * Changing one thing the book chose takes back only that thing: the frames, colors, pictures and
 * everything else stay the way the publisher made them. The first press starts from the value of
 * the book, not from an old value of the reader.
 */
internal class ReaderPublisherEdits(
    /** The style of the book while publisher's formatting is on, without what was already taken back. */
    private val book: PublisherStyle?,
    private val bookParagraphs: Int?,
    private val onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    fun settings(edit: (ReaderSettings) -> ReaderSettings) = onUpdate(edit)

    /** [dictated]: the thing being changed is the book's own choice. */
    fun update(choice: BookChoice, dictated: Boolean, edit: (ReaderSettings) -> ReaderSettings) = onUpdate { current ->
        // Rapid held steps build on the latest edit even before the panel has seen the first one.
        edit(if (dictated && current.followsBook(choice)) current.startingFromBook(choice) else current)
    }

    private fun ReaderSettings.startingFromBook(choice: BookChoice): ReaderSettings = when (choice) {
        BookChoice.LINE_HEIGHT -> copy(lineHeight = book?.lineHeight ?: lineHeight)
        BookChoice.PARAGRAPH_SPACING -> copy(paragraphSpacing = bookParagraphs ?: paragraphSpacing)
        BookChoice.FONT, BookChoice.JUSTIFY, BookChoice.HYPHENATION, BookChoice.DROP_CAPS -> this
    }.copy(changedBookChoices = changedBookChoices + choice)
}

/** What of the book's style is still in force. */
internal fun PublisherStyle.under(settings: ReaderSettings): PublisherStyle? = if (!settings.bookStyles) null else PublisherStyle(
    justify = justify.takeIf { settings.followsBook(BookChoice.JUSTIFY) },
    lineHeight = lineHeight.takeIf { settings.followsBook(BookChoice.LINE_HEIGHT) },
    hyphenation = hyphenation.takeIf { settings.followsBook(BookChoice.HYPHENATION) },
    dropCaps = dropCaps && settings.followsBook(BookChoice.DROP_CAPS),
    fontName = fontName.takeIf { settings.followsBook(BookChoice.FONT) },
    fontPath = fontPath.takeIf { settings.followsBook(BookChoice.FONT) },
    fontCss = fontCss.takeIf { settings.followsBook(BookChoice.FONT) },
    embeddedFonts = embeddedFonts,
    fontFaces = fontFaces.takeIf { settings.followsBook(BookChoice.FONT) }.orEmpty(),
    fontTypography = fontTypography.takeIf { settings.followsBook(BookChoice.FONT) },
)

/** The fonts of the book, unless the reader has chosen another one over them. */
internal fun ReaderState.Ready.fontsFor(settings: ReaderSettings): Map<String, FontFamily> =
    if (settings.bookStyles && !settings.followsBook(BookChoice.FONT)) {
        ReplacedBookFonts(publisherStyle?.fontCss, bookFonts.filterValues(::isMonospaceFamily))
    } else bookFonts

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
