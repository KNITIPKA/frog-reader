package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.ui.components.OnePhrase

/** Only complete book pagination is supplied to the settings previews. */
@Immutable
data class PageCounterInfo(
    val currentPage: Int,
    val totalPages: Int,
    val pagesLeftInChapter: Int,
)

/** Use the same page ownership as the printed footer, including chapters sharing a page. */
internal fun pageCounterInfoForPage(
    pages: List<BookPage>,
    pageIndex: Int,
    chapterAt: (Int) -> Int,
): PageCounterInfo? {
    val page = pages.getOrNull(pageIndex) ?: return null
    val chapter = chapterAt(page.firstItemIndex)
    var chapterLastPage = pageIndex
    while (chapterLastPage < pages.lastIndex &&
        chapterAt(pages[chapterLastPage + 1].firstItemIndex) == chapter
    ) {
        chapterLastPage++
    }
    return PageCounterInfo(pageIndex + 1, pages.size, chapterLastPage - pageIndex)
}

/** What is printed under the page, each choice as the foot of a page with the numbers of this very book. */
@Composable
internal fun ReaderPageCounterSettings(
    settings: ReaderSettings,
    colors: ReaderColors,
    pageCounterInfo: PageCounterInfo?,
    edge: StripEdge = StripEdge.SEAMS,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    val labels = listOf(
        stringResource(R.string.reader_counter_none), stringResource(R.string.reader_counter_page_only),
        stringResource(R.string.reader_counter_page_total), stringResource(R.string.reader_counter_chapter),
    )
    // Until the pages of the book are counted the drawings keep a dash in the place of a number.
    val dash = stringResource(R.string.reader_counter_unavailable)
    val examples = listOf(
        "",
        pageCounterInfo?.let { stringResource(R.string.reader_page_number, it.currentPage) } ?: dash,
        pageCounterInfo?.let { stringResource(R.string.reader_page_number_total, it.currentPage, it.totalPages) } ?: "$dash / $dash",
        stringResource(R.string.reader_counter_left, pageCounterInfo?.pagesLeftInChapter?.toString() ?: dash),
    )
    val selected = when {
        !settings.showPageCounter -> 0
        settings.showChapterPagesLeft -> 3
        settings.showTotalPageCount -> 2
        else -> 1
    }
    ReaderStrip(labels.size, selected, colors, { index ->
        onUpdate {
            if (index == 0) it.copy(showPageCounter = false)
            else it.copy(showPageCounter = true, showChapterPagesLeft = index == 3, showTotalPageCount = index == 2)
        }
    }, edge = edge, itemHeight = PanelPictureHeight) { index, _, color ->
        PanelPicture(labels[index], color) { PageFoot(examples[index], colors) }
    }
}

@Composable
private fun PageFoot(example: String, colors: ReaderColors) {
    Column(
        Modifier.padding(horizontal = 3.dp).widthIn(max = 70.dp).fillMaxWidth().height(42.dp)
            .background(colors.picturePaper, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
            .padding(start = 7.dp, end = 7.dp, bottom = 4.dp).clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(2) {
            Spacer(Modifier.size(5.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).background(colors.pictureLine, RoundedCornerShape(2.dp)))
        }
        Spacer(Modifier.weight(1f))
        OnePhrase {
            Text(
                example, color = colors.pictureText, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                style = PanelHint.copy(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                autoSize = TextAutoSize.StepBased(7.sp, 12.sp, .5.sp),
            )
        }
    }
}
