package com.example.frogreader.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.search.BookmarkSearchHit
import com.example.frogreader.data.search.MatchSpan
import com.example.frogreader.data.search.QuoteSearchHit
import com.example.frogreader.data.search.ReadingLogSearchHit
import com.example.frogreader.data.search.ReadingQueueSearchHit
import com.example.frogreader.data.search.SearchMatchHighlighter
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.ProfileSearchCategoryPalette

@Composable
private fun CategoryItemBadge(
    icon: ImageVector,
    palette: ProfileSearchCategoryPalette,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.iconBadgeContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.iconInk,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
internal fun QuoteResultRow(
    hit: QuoteSearchHit,
    query: String,
    palette: ProfileSearchCategoryPalette,
    onClick: () -> Unit,
) {
    val quotedAnnotated = remember(hit.quoteText, hit.quoteSpans, query, palette.highlightFill, palette.highlightInk) {
        buildQuotedHighlightedText(
            quoteText = hit.quoteText,
            quoteSpans = hit.quoteSpans,
            query = query,
            highlightFill = palette.highlightFill,
            highlightInk = palette.highlightInk,
        )
    }
    val noteAnnotated = remember(hit.noteText, hit.noteSpans, palette.highlightFill, palette.highlightInk) {
        hit.noteText?.let { note ->
            SearchMatchHighlighter.buildHighlightedAnnotatedString(
                text = note,
                spans = hit.noteSpans,
                highlightBackground = palette.highlightFill,
                highlightTextColor = palette.highlightInk,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CategoryItemBadge(
            icon = if (hit.noteText != null) frogIcon(R.drawable.ic_fr_notebook_pen) else frogIcon(R.drawable.ic_fr_quote),
            palette = palette,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = quotedAnnotated,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Medium,
                color = palette.titleInk,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (noteAnnotated != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.accentInk),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.quotes_bookmarks_my_thoughts),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.subtitleInk,
                        )
                        Text(
                            text = noteAnnotated,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = palette.titleInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val meta = passageLocationMeta(
                bookTitle = hit.bookTitle,
                bookFormat = hit.bookFormat,
                documentLocation = hit.documentLocation,
                chapterIndex = hit.chapterIndex,
            )
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = palette.subtitleInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
            contentDescription = null,
            tint = palette.accentInk,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .size(20.dp),
        )
    }
}

@Composable
internal fun BookmarkResultRow(
    hit: BookmarkSearchHit,
    palette: ProfileSearchCategoryPalette,
    onClick: () -> Unit,
) {
    val snippetAnnotated = remember(hit.snippetText, hit.snippetSpans, palette.highlightFill, palette.highlightInk) {
        SearchMatchHighlighter.buildHighlightedAnnotatedString(
            text = hit.snippetText,
            spans = hit.snippetSpans,
            highlightBackground = palette.highlightFill,
            highlightTextColor = palette.highlightInk,
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryItemBadge(
            icon = frogIcon(R.drawable.ic_fr_bookmark),
            palette = palette,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = snippetAnnotated,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Medium,
                color = palette.titleInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val meta = passageLocationMeta(
                bookTitle = hit.bookTitle,
                bookFormat = hit.bookFormat,
                documentLocation = hit.documentLocation,
                chapterIndex = hit.chapterIndex,
            )
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = palette.subtitleInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
            contentDescription = null,
            tint = palette.accentInk,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun ReadingQueueResultRow(
    hit: ReadingQueueSearchHit,
    palette: ProfileSearchCategoryPalette,
    onClick: () -> Unit,
) {
    val titleAnnotated = remember(hit.title, hit.titleSpans, palette.highlightFill, palette.highlightInk) {
        SearchMatchHighlighter.buildHighlightedAnnotatedString(
            text = hit.title,
            spans = hit.titleSpans,
            highlightBackground = palette.highlightFill,
            highlightTextColor = palette.highlightInk,
        )
    }
    val authorAnnotated = remember(hit.author, hit.authorSpans, palette.highlightFill, palette.highlightInk) {
        if (hit.author.isBlank()) null
        else SearchMatchHighlighter.buildHighlightedAnnotatedString(
            text = hit.author,
            spans = hit.authorSpans,
            highlightBackground = palette.highlightFill,
            highlightTextColor = palette.highlightInk,
        )
    }
    val noteAnnotated = remember(hit.noteSnippet, hit.noteSpans, palette.highlightFill, palette.highlightInk) {
        hit.noteSnippet?.let { snippet ->
            SearchMatchHighlighter.buildHighlightedAnnotatedString(
                text = snippet,
                spans = hit.noteSpans,
                highlightBackground = palette.highlightFill,
                highlightTextColor = palette.highlightInk,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryItemBadge(
            icon = frogIcon(R.drawable.ic_fr_book_open),
            palette = palette,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = titleAnnotated,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Medium,
                color = palette.titleInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (authorAnnotated != null) {
                Text(
                    text = authorAnnotated,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = palette.subtitleInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (noteAnnotated != null) {
                Text(
                    text = noteAnnotated,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = palette.subtitleInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
            contentDescription = null,
            tint = palette.accentInk,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun ReadingLogResultRow(
    hit: ReadingLogSearchHit,
    palette: ProfileSearchCategoryPalette,
    onClick: () -> Unit,
) {
    val titleAnnotated = remember(hit.title, hit.titleSpans, palette.highlightFill, palette.highlightInk) {
        SearchMatchHighlighter.buildHighlightedAnnotatedString(
            text = hit.title,
            spans = hit.titleSpans,
            highlightBackground = palette.highlightFill,
            highlightTextColor = palette.highlightInk,
        )
    }
    val statusText = stringResource(
        when (hit.status) {
            ReadingLogStatus.FINISHED -> R.string.reading_log_finished
            ReadingLogStatus.IN_PROGRESS -> R.string.reading_log_in_progress
            ReadingLogStatus.ABANDONED -> R.string.reading_log_abandoned
        },
    )
    val subtitleAnnotated = remember(
        hit.author,
        hit.authorSpans,
        hit.series,
        hit.seriesSpans,
        statusText,
        palette.highlightFill,
        palette.highlightInk,
    ) {
        buildLogSubtitleAnnotated(hit, statusText, palette.highlightFill, palette.highlightInk)
    }
    val reviewAnnotated = remember(hit.reviewSnippet, hit.reviewSpans, palette.highlightFill, palette.highlightInk) {
        hit.reviewSnippet?.let { snippet ->
            SearchMatchHighlighter.buildHighlightedAnnotatedString(
                text = snippet,
                spans = hit.reviewSpans,
                highlightBackground = palette.highlightFill,
                highlightTextColor = palette.highlightInk,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryItemBadge(
            icon = frogIcon(R.drawable.ic_fr_book_open),
            palette = palette,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = titleAnnotated,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                fontWeight = FontWeight.Medium,
                color = palette.titleInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitleAnnotated,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                color = palette.subtitleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (reviewAnnotated != null) {
                Text(
                    text = reviewAnnotated,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = palette.subtitleInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
            contentDescription = null,
            tint = palette.accentInk,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun passageLocationMeta(
    bookTitle: String,
    bookFormat: BookFormat,
    documentLocation: DocumentLocation?,
    chapterIndex: Int,
): String {
    if (bookTitle.isBlank()) return ""
    return when (documentLocation) {
        is DocumentLocation.Pdf ->
            stringResource(R.string.profile_search_meta_page, bookTitle, documentLocation.pageIndex + 1)
        is DocumentLocation.Reflowable ->
            if (documentLocation.chapterIndex >= 0) {
                stringResource(R.string.profile_search_meta_chapter, bookTitle, documentLocation.chapterIndex + 1)
            } else {
                bookTitle
            }
        null ->
            if (bookFormat != BookFormat.PDF && chapterIndex >= 0) {
                stringResource(R.string.profile_search_meta_chapter, bookTitle, chapterIndex + 1)
            } else {
                bookTitle
            }
    }
}

private fun buildQuotedHighlightedText(
    quoteText: String,
    quoteSpans: List<MatchSpan>,
    query: String,
    highlightFill: Color,
    highlightInk: Color,
): AnnotatedString {
    // Long passages are windowed around the first word match so the highlighted word is always
    // within the three visible lines instead of hiding behind the ellipsis.
    val (displayBody, bodySpans) = if (quoteText.length > 160) {
        val snippet = SearchMatchHighlighter.extractContextSnippet(
            text = quoteText,
            query = query,
            beforeChars = 40,
            afterChars = 110,
            maxFallbackChars = 150,
        )
        snippet.text to snippet.spans
    } else {
        quoteText to quoteSpans
    }
    val wrapped = "“$displayBody”"
    val shiftedSpans = bodySpans.map { MatchSpan(it.start + 1, it.endExclusive + 1) }
    return SearchMatchHighlighter.buildHighlightedAnnotatedString(
        text = wrapped,
        spans = shiftedSpans,
        highlightBackground = highlightFill,
        highlightTextColor = highlightInk,
    )
}

private fun buildLogSubtitleAnnotated(
    hit: ReadingLogSearchHit,
    statusText: String,
    highlightFill: Color,
    highlightInk: Color,
): AnnotatedString {
    val highlightStyle = SpanStyle(color = highlightInk, background = highlightFill)
    return buildAnnotatedString {
        var needsDot = false
        if (hit.author.isNotBlank()) {
            val startOffset = length
            append(hit.author)
            for (span in hit.authorSpans) {
                val s = (startOffset + span.start).coerceIn(startOffset, length)
                val e = (startOffset + span.endExclusive).coerceIn(s, length)
                if (e > s) addStyle(highlightStyle, s, e)
            }
            needsDot = true
        }
        if (hit.series.isNotBlank() && (hit.seriesSpans.isNotEmpty() || hit.author.isBlank())) {
            if (needsDot) append(" · ")
            val startOffset = length
            append(hit.series)
            for (span in hit.seriesSpans) {
                val s = (startOffset + span.start).coerceIn(startOffset, length)
                val e = (startOffset + span.endExclusive).coerceIn(s, length)
                if (e > s) addStyle(highlightStyle, s, e)
            }
            needsDot = true
        }
        if (needsDot) append(" · ")
        append(statusText)
    }
}
