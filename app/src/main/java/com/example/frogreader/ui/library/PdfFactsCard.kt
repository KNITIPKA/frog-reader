package com.example.frogreader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.ui.theme.cardSurface
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What a PDF says about itself, in the same rows as on the book's page. Many have no description, and this is all there is.
 * Names of the programs that made the file stay in the technical details of the added book.
 */
@Composable
internal fun PdfFactsCard(metadata: BookMetadata, modifier: Modifier = Modifier) {
    val facts = buildList {
        metadata.pdfPages?.let { add(EditionFact(stringResource(R.string.book_info_pages_label), it.toString())) }
        if (metadata.genres.isNotEmpty()) add(EditionFact(stringResource(R.string.details_genres), metadata.genres.joinToString(", ")))
        formatSeriesBadge(metadata.series, metadata.seriesNumber)?.let { add(EditionFact(stringResource(R.string.details_series), it)) }
        metadata.language?.takeIf { it.isNotBlank() }?.let {
            add(EditionFact(stringResource(R.string.details_language), formatLanguageDisplay(it, includeCode = false)))
        }
        if (metadata.translators.isNotEmpty()) {
            add(EditionFact(stringResource(R.string.details_translators), metadata.translators.joinToString(", ")))
        }
        metadata.isbn?.takeIf { it.isNotBlank() }?.let { add(EditionFact(stringResource(R.string.details_isbn), it)) }
        pdfDate(metadata.additionalMetadata["CreationDate"])?.let {
            add(EditionFact(stringResource(R.string.pdf_created), DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(it)))
        }
    }
    if (facts.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().background(colors.cardSurface, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 4.dp)) {
        facts.forEachIndexed { index, fact ->
            if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
            EditionFactRow(fact)
        }
    }
}

private val PdfDay = Regex("""^(?:D:)?(\d{4})(\d{2})(\d{2})""")

/** The day out of `D:20260309210436Z`. Null when the file gives less than a real day. */
internal fun pdfDate(raw: String?): LocalDate? {
    val (year, month, day) = PdfDay.find(raw?.trim().orEmpty())?.destructured ?: return null
    return runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()?.takeIf { it.year > 1900 }
}
