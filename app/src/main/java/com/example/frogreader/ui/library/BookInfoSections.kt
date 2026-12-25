package com.example.frogreader.ui.library

import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.turnedWhen
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.bookTransferFormat
import com.example.frogreader.data.bookTransferName
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.farEdge
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.nearEdge
import com.example.frogreader.ui.theme.onHighlightSurface
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
internal fun MissingFileNotice() {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(frogIcon(R.drawable.ic_fr_info), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(
                text = stringResource(R.string.book_info_missing_file),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookAboutCard(
    description: String,
    genres: List<String>,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(description) { mutableStateOf(false) }
    var genresExpanded by rememberSaveable(genres) { mutableStateOf(false) }

    Column(Modifier.padding(horizontal = 3.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (description.isNotBlank()) {
            UnfoldingText(
                text = description,
                foldedLines = 4,
                expanded = expanded,
                style = LocalTextStyle.current.copy(fontSize = 15.sp, lineHeight = 22.5.sp, textAlign = TextAlign.Start),
                color = colors.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Swap(expanded, alignment = Alignment.CenterStart) { open ->
                        Text(
                            text = stringResource(if (open) R.string.book_details_show_less else R.string.book_details_read_more),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                    }
                    Icon(
                        imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp).turnedWhen(expanded),
                        tint = colors.primary,
                    )
                }
            }
        }
        if (genres.isNotEmpty()) Revealing(genresExpanded) { all ->
            val visibleGenres = if (all || genres.size <= 5) genres else genres.take(4)
            val hiddenCount = genres.size - visibleGenres.size
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                visibleGenres.forEach { genre ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.cardSurface,
                        contentColor = colors.onSurfaceVariant,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = formatGenreDisplay(genre),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (hiddenCount > 0) {
                    Surface(
                        onClick = { genresExpanded = true },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.highlightSurface,
                        contentColor = colors.onHighlightSurface,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = "+$hiddenCount",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else if (all && genres.size > 5) {
                    Surface(
                        onClick = { genresExpanded = false },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.cardSurface,
                        contentColor = colors.primary,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = stringResource(R.string.book_details_show_less),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private data class EditionFact(
    val label: String,
    val value: String,
    val copyable: Boolean = false,
)

@Composable
internal fun BookDetailsAndFileSection(
    state: BookInfoState,
    book: Book,
    formatLabel: String,
    onEdit: (() -> Unit)?,
) {
    val translatorsValue = book.translators.filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() }
    val languageValue = book.language?.trim()?.takeIf { it.isNotBlank() }?.let { formatLanguageDisplay(it, includeCode = false) }
    val fileSummary = remember(formatLabel, state.sizeBytes) {
        listOfNotNull(
            formatLabel.takeIf { it.isNotBlank() },
            state.sizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
        ).joinToString(" · ")
    }
    val editionSummary = remember(book.year, book.publisher) {
        listOfNotNull(
            book.year?.trim()?.takeIf { it.isNotBlank() },
            book.publisher?.trim()?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    val facts = buildList {
        if (fileSummary.isNotEmpty() && !book.isMarkdownBundle) {
            add(EditionFact(stringResource(R.string.book_info_file_label), fileSummary))
        }
        if (book.progress.totalPages > 0 && !book.isMarkdownBundle) {
            add(EditionFact(stringResource(R.string.book_info_pages_label), book.progress.totalPages.toString()))
        }
        if (editionSummary.isNotEmpty()) {
            add(EditionFact(stringResource(R.string.book_details_edition), editionSummary))
        }
        languageValue?.let { add(EditionFact(stringResource(R.string.details_language), it)) }
        translatorsValue?.let { add(EditionFact(stringResource(R.string.details_translators), it)) }
        book.isbn?.trim()?.takeIf(String::isNotEmpty)?.let {
            add(EditionFact(stringResource(R.string.details_isbn), it, copyable = true))
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.book_info_details_heading),
                Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            if (onEdit != null) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onEdit)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(frogIcon(R.drawable.ic_fr_pencil), null, Modifier.size(16.dp), tint = colors.primary)
                    Text(
                        stringResource(R.string.fr_edit),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (facts.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            colors.cardSurface,
                            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    facts.forEachIndexed { index, fact ->
                        if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        key(fact.label) { EditionFactRow(fact) }
                    }
                }
            }
            BookTechnicalAccordionCard(
                state = state,
                book = book,
                pairedTop = facts.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun EditionFactRow(fact: EditionFact) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalFrogHaptics.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val stacked = LocalDensity.current.fontScale > 1.25f
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!stacked) Text(
            fact.label,
            Modifier.weight(.36f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant,
        )
        Column(
            Modifier.weight(.64f).padding(vertical = 8.dp),
            horizontalAlignment = if (stacked) Alignment.Start else Alignment.End,
        ) {
            if (stacked) Text(fact.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
            SelectionContainer {
                Text(
                    fact.value,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    textAlign = if (stacked) nearEdge else farEdge,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
        }
        if (fact.copyable) {
            IconButton(
                onClick = {
                    copyTextToClipboard(context, fact.label, fact.value)
                    haptic.confirm()
                    copied = true
                },
                modifier = Modifier.size(40.dp),
            ) {
                Swap(copied) { done ->
                    Icon(
                        imageVector = frogIcon(if (done) R.drawable.ic_fr_check else R.drawable.ic_fr_copy),
                        contentDescription = stringResource(if (done) R.string.book_details_copied else R.string.book_details_copy),
                        modifier = Modifier.size(16.dp),
                        tint = colors.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookTechnicalAccordionCard(
    state: BookInfoState,
    book: Book,
    pairedTop: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var expanded by rememberSaveable { mutableStateOf(false) }
    var embeddedExpanded by rememberSaveable { mutableStateOf(false) }
    val formatLabel = if (book.isMarkdownBundle) {
        stringResource(
            markdownOriginFormatLabelRes(book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP),
        )
    } else {
        state.fileInfo?.label ?: book.format.name
    }

    val shape = if (pairedTop) {
        RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        RoundedCornerShape(20.dp)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = colors.cardSurface,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = { expanded = !expanded })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    frogIcon(R.drawable.ic_fr_file_text),
                    null,
                    Modifier.size(16.dp),
                    tint = colors.primary,
                )
                Text(
                    text = stringResource(R.string.book_info_technical),
                    modifier = Modifier.weight(1f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).turnedWhen(expanded),
                    tint = colors.onSurfaceVariant,
                )
            }

            Unfolding(expanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = logColors.noteBorder)

                    if (state.fileAvailable) {
                        val fileName = bookTransferName(book.title, bookTransferFormat(book.format, state.fileInfo?.label))
                        TechnicalKeyValueRow(
                            label = stringResource(R.string.book_info_filename),
                            value = fileName,
                            copyable = true,
                        )
                    }

                    val techPairs = buildList {
                        add(stringResource(R.string.details_format) to formatLabel)
                        if (state.sizeBytes > 0L) add(stringResource(R.string.book_info_size) to formatFileSize(state.sizeBytes))
                        if (book.isMarkdownBundle) {
                            val inv = state.bundleInventory
                            val notesCount = inv?.noteCount ?: book.markdownBundleNoteCount
                            if (notesCount != null) {
                                add(
                                    stringResource(R.string.markdown_bundle_info_notes_label) to
                                        pluralStringResource(R.plurals.markdown_bundle_note_count, notesCount, notesCount),
                                )
                            }
                            if (inv != null && inv.otherFileCount > 0) {
                                add(
                                    stringResource(R.string.markdown_bundle_info_attachments_label) to
                                        pluralStringResource(R.plurals.markdown_bundle_file_count, inv.otherFileCount, inv.otherFileCount),
                                )
                            }
                            val folderCount = remember(inv, book.title) { inv?.let { countBundleFolders(it, book.title) } ?: 0 }
                            if (folderCount > 0) {
                                add(
                                    stringResource(R.string.markdown_bundle_info_folders_label) to
                                        pluralStringResource(R.plurals.markdown_bundle_folder_count, folderCount, folderCount),
                                )
                            }
                            book.markdownBundleSyncedAtMillis?.let { syncedAt ->
                                add(
                                    stringResource(R.string.markdown_bundle_synced_label) to
                                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(syncedAt)),
                                )
                            }
                        }
                        state.fileInfo?.charset?.let { add(stringResource(R.string.book_info_encoding) to it) }
                        if (book.addedAtMillis > 0L) {
                            add(stringResource(R.string.details_added) to DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(book.addedAtMillis)))
                        }
                    }
                    techPairs.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            TechnicalKeyValueRow(
                                label = pair[0].first,
                                value = pair[0].second,
                                modifier = Modifier.weight(1f),
                            )
                            if (pair.size == 2) {
                                TechnicalKeyValueRow(
                                    label = pair[1].first,
                                    value = pair[1].second,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (book.publishedMetadata.isNotEmpty()) {
                        HorizontalDivider(color = logColors.noteBorder)
                        Column {
                        Surface(
                            onClick = { embeddedExpanded = !embeddedExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = logColors.noteContainer,
                            tonalElevation = 0.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.book_details_embedded_count, book.publishedMetadata.size),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurface,
                                )
                                Icon(
                                    imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp).turnedWhen(embeddedExpanded),
                                    tint = colors.onSurfaceVariant,
                                )
                            }
                        }
                        Unfolding(embeddedExpanded, gap = 10.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                book.publishedMetadata.forEach { (key, value) ->
                                    TechnicalKeyValueRow(label = key, value = value)
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TechnicalKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    copyable: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalFrogHaptics.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            SelectionContainer {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurface,
                )
            }
        }
        if (copyable) {
            IconButton(
                onClick = {
                    copyTextToClipboard(context, label, value)
                    haptic.confirm()
                    copied = true
                },
                modifier = Modifier.size(36.dp),
            ) {
                Swap(copied) { done ->
                    Icon(
                        imageVector = if (done) frogIcon(R.drawable.ic_fr_check) else frogIcon(R.drawable.ic_fr_copy),
                        contentDescription = stringResource(if (done) R.string.book_details_copied else R.string.book_details_copy),
                        modifier = Modifier.size(16.dp),
                        tint = if (done) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun copyTextToClipboard(context: android.content.Context, label: String, value: String) {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, value))
}
