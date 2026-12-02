package com.example.frogreader.ui.library

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.EditableBookMetadata
import com.example.frogreader.ui.profile.ReadingLogRatingEditor
import com.example.frogreader.ui.profile.ReadingLogSection
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface
import java.io.File

/**
 * Purpose-built Book Metadata & Details editor screen.
 *
 * Replaces raw inline underlines with crisp rounded Material 3 fields, direct cover actions,
 * dynamic multi-author rows, interactive tag/chip editors for genres & translators,
 * proportion-weighted edition field pairs, and transparent file-vs-personal saving separation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookMetadataEditorView(
    book: Book,
    cover: File?,
    editor: MetadataEditorState,
    actions: BookDetailsEditActions,
    onShowAboutSaving: () -> Unit,
    onShowErrorDetails: () -> Unit,
    onPendingDirtyChange: (Boolean) -> Unit = {},
    scrollState: ScrollState,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val editable = !editor.loading && editor.draft != null
    val enabled = !editor.busy && !editor.loading
    val draft = editor.draft ?: EditableBookMetadata.from(book)
    val titleOnly = editor.fileInfo?.titleOnly == true

    var pendingGenre by rememberSaveable(book.id) { mutableStateOf("") }
    var pendingTranslator by rememberSaveable(book.id) { mutableStateOf("") }
    var extraAuthorSlots by rememberSaveable(book.id) { mutableIntStateOf(0) }
    var overflowMenu by remember { mutableStateOf(false) }

    fun mergePendingTags(base: EditableBookMetadata): EditableBookMetadata {
        val addedGenres = splitTagInput(pendingGenre)
        val addedTranslators = splitTagInput(pendingTranslator)
        if (addedGenres.isEmpty() && addedTranslators.isEmpty()) return base
        return base.copy(
            genres = appendUniqueTags(base.genres, addedGenres),
            translators = appendUniqueTags(base.translators, addedTranslators),
        )
    }

    val effectiveDraft = remember(draft, pendingGenre, pendingTranslator) { mergePendingTags(draft) }
    val hasEffectivePendingTags = effectiveDraft != draft
    LaunchedEffect(hasEffectivePendingTags) { onPendingDirtyChange(hasEffectivePendingTags) }

    val effectiveDirty = editor.dirty || hasEffectivePendingTags
    val draftValid = remember(effectiveDraft) {
        runCatching { effectiveDraft.normalized().validate() }.isSuccess
    }
    val canSave = !editor.loading && !editor.busy && effectiveDirty && draftValid &&
        editor.review.length <= 20_000 && (editor.ratingHalfStars == null || editor.ratingHalfStars in 2..10)

    val commitAndSave = {
        focus.clearFocus()
        keyboard?.hide()
        if (hasEffectivePendingTags && editable) {
            pendingGenre = ""
            pendingTranslator = ""
            actions.change(effectiveDraft)
        }
        actions.save()
    }

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Editor Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.cancel, enabled = !editor.busy) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.library_delete_cancel))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(R.string.book_details_edit_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AnimatedVisibility(visible = effectiveDirty) {
                        Text(
                            text = stringResource(R.string.metadata_unsaved),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { overflowMenu = true }, enabled = enabled) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.metadata_more_actions))
                    }
                    DropdownMenu(
                        expanded = overflowMenu,
                        onDismissRequest = { overflowMenu = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = colors.floatingSurface,
                        tonalElevation = 0.dp,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.metadata_export)) },
                            leadingIcon = { Icon(Icons.Rounded.IosShare, null) },
                            enabled = editable && !effectiveDirty,
                            onClick = { overflowMenu = false; actions.export() },
                        )
                        if (effectiveDirty) {
                            Text(
                                text = stringResource(R.string.metadata_export_after_save),
                                modifier = Modifier
                                    .widthIn(max = 260.dp)
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.metadata_about_saving)) },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = { overflowMenu = false; onShowAboutSaving() },
                        )
                    }
                }
            }

            HorizontalDivider(color = logColors.cardBorder)

            if (editor.loading && editor.draft == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (editor.error != null) {
                            MetadataErrorCard(editor.errorAction, onShowErrorDetails)
                            if (editor.draft == null) {
                                OutlinedButton(onClick = actions.retry) {
                                    Text(stringResource(R.string.metadata_retry))
                                }
                            }
                        }

                        // Compact transparent saving hint strip
                        SaveScopeBanner(
                            book = book,
                            formatLabel = editor.fileInfo?.label ?: book.format.name,
                            titleOnly = titleOnly,
                            onClick = onShowAboutSaving,
                        )

                        // Card 1: Cover & Identity
                        CoverAndIdentityEditorCard(
                            book = book,
                            draft = draft,
                            cover = cover,
                            editor = editor,
                            editable = editable,
                            enabled = enabled,
                            titleOnly = titleOnly,
                            extraAuthorSlots = extraAuthorSlots,
                            onAddAuthorSlot = { extraAuthorSlots += 1 },
                            onShrinkAuthorSlot = { if (extraAuthorSlots > 0) extraAuthorSlots -= 1 },
                            onChange = actions.change,
                            onPickCover = actions.pickCover,
                            onRemoveCover = actions.removeCover,
                            onRestoreCover = actions.resetCover,
                        )

                        // Card 2: Description & Genres
                        if (!titleOnly) {
                            AboutEditorCard(
                                draft = draft,
                                pendingGenre = pendingGenre,
                                onPendingGenreChange = { pendingGenre = it },
                                enabled = enabled && editable,
                                onChange = actions.change,
                            )

                            // Card 3: Series & Edition
                            EditionEditorCard(
                                draft = draft,
                                pendingTranslator = pendingTranslator,
                                onPendingTranslatorChange = { pendingTranslator = it },
                                enabled = enabled && editable,
                                onChange = actions.change,
                            )
                        }

                        // Card 4: Personal rating & review
                        PersonalReviewEditorCard(
                            ratingHalfStars = editor.ratingHalfStars,
                            review = editor.review,
                            enabled = enabled,
                            onChange = actions.changeReview,
                        )

                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            // Sticky bottom Save Bar
            HorizontalDivider(color = logColors.cardBorder)
            Surface(color = colors.surface, tonalElevation = 0.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (effectiveDirty && !draftValid && !editor.loading) {
                        Row(
                            modifier = Modifier.widthIn(max = 648.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(15.dp), tint = colors.error)
                            Text(
                                text = stringResource(R.string.book_details_fix_fields),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.error,
                            )
                        }
                    }
                    Button(
                        onClick = commitAndSave,
                        enabled = canSave,
                        modifier = Modifier
                            .widthIn(max = 648.dp)
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (editor.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = colors.onPrimary,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(if (editor.busy) R.string.metadata_saving else R.string.book_details_save_changes),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (editor.exported) {
                        Text(
                            text = stringResource(R.string.metadata_exported),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveScopeBanner(
    book: Book,
    formatLabel: String,
    titleOnly: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val message = when {
        titleOnly -> stringResource(R.string.metadata_palmdoc_hint)
        book.format == BookFormat.PDF -> stringResource(R.string.book_details_saved_to_library)
        else -> stringResource(R.string.book_details_saved_to_file, formatLabel)
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = colors.primary,
            )
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.metadata_about_saving),
                modifier = Modifier.size(16.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverAndIdentityEditorCard(
    book: Book,
    draft: EditableBookMetadata,
    cover: File?,
    editor: MetadataEditorState,
    editable: Boolean,
    enabled: Boolean,
    titleOnly: Boolean,
    extraAuthorSlots: Int,
    onAddAuthorSlot: () -> Unit,
    onShrinkAuthorSlot: () -> Unit,
    onChange: (EditableBookMetadata) -> Unit,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onRestoreCover: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val largeText = LocalDensity.current.fontScale > 1.25f

    val pickedUri = editor.pickedCover?.let(Uri::parse)
    val effectiveCoverFile = if (editor.removeCover) null else cover ?: editor.cover
    val hasAnyCover = pickedUri != null || effectiveCoverFile != null
    val coverModified = pickedUri != null || editor.removeCover
    val canEditCover = editable && enabled && !titleOnly

    ReadingLogSection {
        Text(
            text = stringResource(R.string.metadata_basics),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        if (!titleOnly) {
            val coverThumb: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .width(82.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, logColors.noteBorder, RoundedCornerShape(12.dp))
                        .background(logColors.noteContainer)
                        .then(
                            if (canEditCover) Modifier.clickable(role = Role.Button, onClick = onPickCover)
                            else Modifier
                        ),
                ) {
                    when {
                        pickedUri != null -> AsyncImage(
                            model = pickedUri,
                            contentDescription = stringResource(R.string.metadata_cover_preview),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        effectiveCoverFile != null -> BookCover(
                            book = book.copy(title = draft.title.ifBlank { book.title }),
                            coverFile = effectiveCoverFile,
                            titleSize = 11.sp,
                            padding = 6.dp,
                        )
                        else -> BookCover(
                            book = book.copy(title = draft.title.ifBlank { book.title }),
                            coverFile = null,
                            titleSize = 11.sp,
                            padding = 6.dp,
                        )
                    }
                }
            }

            val coverActions: @Composable ColumnScope.() -> Unit = {
                if (coverModified) {
                    Surface(
                        shape = CircleShape,
                        color = if (editor.removeCover) colors.errorContainer else logColors.inProgress.leadingFill,
                        contentColor = if (editor.removeCover) colors.onErrorContainer else logColors.inProgress.leadingInk,
                        border = if (editor.removeCover) null else BorderStroke(1.dp, logColors.inProgress.border),
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = stringResource(
                                if (editor.removeCover) R.string.book_details_cover_removed
                                else R.string.book_details_cover_changed,
                            ),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onPickCover,
                    enabled = canEditCover,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (hasAnyCover) R.string.edit_change_cover else R.string.metadata_add_cover),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (hasAnyCover && !editor.removeCover) {
                        TextButton(
                            onClick = onRemoveCover,
                            enabled = canEditCover,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(15.dp), tint = colors.error)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.reading_log_cover_remove),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.error,
                            )
                        }
                    }
                    if (coverModified) {
                        TextButton(
                            onClick = onRestoreCover,
                            enabled = canEditCover,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.metadata_restore_cover),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (largeText && maxWidth < 300.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        coverThumb()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = coverActions)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        coverThumb()
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            content = coverActions,
                        )
                    }
                }
            }

            HorizontalDivider(color = logColors.noteBorder)
        }

        // Title field
        val titleError = draft.title.isBlank()
        EditorOutlinedField(
            value = draft.title,
            onValueChange = { next ->
                onChange(draft.copy(title = next.replace('\n', ' ').replace('\r', ' ')))
            },
            label = stringResource(R.string.edit_field_title),
            enabled = enabled && editable,
            isError = titleError,
            supportingText = stringResource(R.string.metadata_title_required).takeIf { titleError },
            maxLines = 3,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
        )

        // Dynamic Authors list
        if (!titleOnly) {
            val minRows = (draft.authors.size + extraAuthorSlots).coerceAtLeast(1)
            val rows = List(minRows) { index -> draft.authors.getOrElse(index) { "" } }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { index, authorValue ->
                    val label = if (rows.size == 1) {
                        stringResource(R.string.reading_queue_author)
                    } else {
                        stringResource(R.string.book_details_author_numbered, index + 1)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EditorOutlinedField(
                            value = authorValue,
                            onValueChange = { typed ->
                                val clean = typed.replace('\n', ' ').replace('\r', ' ')
                                val updated = rows.toMutableList()
                                updated[index] = clean
                                // Trim trailing empty slots from draft while preserving non-empty entries
                                val trimmed = updated.dropLastWhile { it.isBlank() }
                                if (index >= draft.authors.size && clean.isNotBlank()) {
                                    onShrinkAuthorSlot()
                                }
                                onChange(draft.copy(authors = trimmed))
                            },
                            label = label,
                            enabled = enabled && editable,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        if (rows.size > 1) {
                            IconButton(
                                onClick = {
                                    if (index < draft.authors.size) {
                                        val nextAuthors = draft.authors.toMutableList().apply { removeAt(index) }
                                        onChange(draft.copy(authors = nextAuthors))
                                    } else {
                                        onShrinkAuthorSlot()
                                    }
                                },
                                enabled = enabled && editable,
                                modifier = Modifier
                                    .padding(bottom = 8.dp)
                                    .size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.book_details_remove_author),
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Add co-author pill (shown when last row has text so users aren't stuck with empty boxes)
                val lastHasValue = rows.lastOrNull()?.isNotBlank() == true
                if (lastHasValue) {
                    Surface(
                        onClick = onAddAuthorSlot,
                        enabled = enabled && editable,
                        shape = CircleShape,
                        color = logColors.noteContainer,
                        contentColor = colors.primary,
                        border = BorderStroke(1.dp, logColors.noteBorder),
                        tonalElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.book_details_add_author),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutEditorCard(
    draft: EditableBookMetadata,
    pendingGenre: String,
    onPendingGenreChange: (String) -> Unit,
    enabled: Boolean,
    onChange: (EditableBookMetadata) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog

    ReadingLogSection {
        Text(
            text = stringResource(R.string.book_details_about),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.metadata_description),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                if (draft.description.length > 500) {
                    Text(
                        text = draft.description.length.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            EditorOutlinedField(
                value = draft.description,
                onValueChange = { onChange(draft.copy(description = it)) },
                placeholder = stringResource(R.string.book_details_description_hint),
                enabled = enabled,
                minLines = 4,
                maxLines = 10,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }

        HorizontalDivider(color = logColors.noteBorder)

        EditorTagField(
            label = stringResource(R.string.details_genres),
            placeholder = stringResource(R.string.book_details_add_genre_hint),
            tags = draft.genres.filter { it.isNotBlank() },
            pendingInput = pendingGenre,
            onPendingInputChange = onPendingGenreChange,
            onTagsChange = { updated -> onChange(draft.copy(genres = updated)) },
            enabled = enabled,
            capitalization = KeyboardCapitalization.Sentences,
        )
    }
}

@Composable
private fun EditionEditorCard(
    draft: EditableBookMetadata,
    pendingTranslator: String,
    onPendingTranslatorChange: (String) -> Unit,
    enabled: Boolean,
    onChange: (EditableBookMetadata) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog

    val seriesNumberError = draft.seriesNumber.isNotBlank() &&
        (draft.series.isBlank() || draft.seriesNumber.toFloatOrNull()?.let { it.isFinite() && it >= 0 } != true)
    val yearError = draft.year.isNotBlank() && !draft.year.matches(Regex("[0-9]{4}"))
    val languageError = draft.language.isNotBlank() &&
        !draft.language.matches(Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*"))

    val hasExtraContent = draft.language.isNotBlank() ||
        draft.isbn.isNotBlank() ||
        draft.translators.any { it.isNotBlank() } ||
        pendingTranslator.isNotBlank() ||
        languageError
    var moreExpanded by rememberSaveable { mutableStateOf(hasExtraContent) }
    LaunchedEffect(languageError) { if (languageError) moreExpanded = true }

    ReadingLogSection {
        Text(
            text = stringResource(R.string.metadata_edition),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        // Series (wide) + Book # (compact)
        EditorWeightedPair(
            firstWeight = 2.3f,
            secondWeight = 1f,
            first = { mod ->
                EditorOutlinedField(
                    value = draft.series,
                    onValueChange = { onChange(draft.copy(series = it.replace('\n', ' ').replace('\r', ' '))) },
                    label = stringResource(R.string.details_series),
                    enabled = enabled,
                    maxLines = 2,
                    modifier = mod,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
            second = { mod ->
                EditorOutlinedField(
                    value = draft.seriesNumber,
                    onValueChange = { onChange(draft.copy(seriesNumber = it)) },
                    label = stringResource(R.string.book_details_series_number_short),
                    enabled = enabled,
                    singleLine = true,
                    isError = seriesNumberError,
                    supportingText = stringResource(R.string.metadata_series_hint).takeIf { seriesNumberError },
                    modifier = mod,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
        )

        // Publisher (wide) + Year (compact)
        EditorWeightedPair(
            firstWeight = 2.3f,
            secondWeight = 1f,
            first = { mod ->
                EditorOutlinedField(
                    value = draft.publisher,
                    onValueChange = { onChange(draft.copy(publisher = it.replace('\n', ' ').replace('\r', ' '))) },
                    label = stringResource(R.string.details_publisher),
                    enabled = enabled,
                    maxLines = 2,
                    modifier = mod,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
            second = { mod ->
                EditorOutlinedField(
                    value = draft.year,
                    onValueChange = { onChange(draft.copy(year = it.take(4))) },
                    label = stringResource(R.string.details_year),
                    enabled = enabled,
                    singleLine = true,
                    isError = yearError,
                    supportingText = stringResource(R.string.metadata_year_hint).takeIf { yearError },
                    modifier = mod,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
        )

        HorizontalDivider(color = logColors.noteBorder)

        // Expandable publication details (Language, ISBN, Translators)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = { moreExpanded = !moreExpanded })
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.book_details_publication_more),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                imageVector = if (moreExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = moreExpanded,
            enter = fadeIn(tween(150)) + expandVertically(tween(200)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val languagePreview = remember(draft.language, languageError) {
                    if (!languageError && draft.language.isNotBlank()) formatLanguageDisplay(draft.language, includeCode = false)
                    else null
                }

                // Language (compact) + ISBN (wide)
                EditorWeightedPair(
                    firstWeight = 1f,
                    secondWeight = 2.15f,
                    first = { mod ->
                        EditorOutlinedField(
                            value = draft.language,
                            onValueChange = { onChange(draft.copy(language = it.trim())) },
                            label = stringResource(R.string.details_language),
                            enabled = enabled,
                            singleLine = true,
                            isError = languageError,
                            supportingText = when {
                                languageError -> stringResource(R.string.metadata_language_hint)
                                languagePreview != null -> languagePreview
                                else -> null
                            },
                            modifier = mod,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Next,
                            ),
                        )
                    },
                    second = { mod ->
                        EditorOutlinedField(
                            value = draft.isbn,
                            onValueChange = { onChange(draft.copy(isbn = it.replace('\n', ' ').replace('\r', ' '))) },
                            label = stringResource(R.string.details_isbn),
                            enabled = enabled,
                            singleLine = true,
                            modifier = mod,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Next,
                            ),
                        )
                    },
                )

                EditorTagField(
                    label = stringResource(R.string.details_translators),
                    placeholder = stringResource(R.string.book_details_add_translator_hint),
                    tags = draft.translators.filter { it.isNotBlank() },
                    pendingInput = pendingTranslator,
                    onPendingInputChange = onPendingTranslatorChange,
                    onTagsChange = { updated -> onChange(draft.copy(translators = updated)) },
                    enabled = enabled,
                    capitalization = KeyboardCapitalization.Words,
                )
            }
        }
    }
}

@Composable
private fun PersonalReviewEditorCard(
    ratingHalfStars: Int?,
    review: String,
    enabled: Boolean,
    onChange: (Int?, String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog

    ReadingLogSection {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.book_details_your_reading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.book_details_personal_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }

        ReadingLogRatingEditor(
            rating = ratingHalfStars,
            change = { onChange(it, review) },
            enabled = enabled,
            editable = true,
            compact = true,
        )

        HorizontalDivider(color = logColors.noteBorder)

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.reading_log_review),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                if (review.length > 500) {
                    Text(
                        text = "${review.length} / 20000",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            EditorOutlinedField(
                value = review,
                onValueChange = { onChange(ratingHalfStars, it.take(20_000)) },
                placeholder = stringResource(R.string.reading_log_review_hint),
                enabled = enabled,
                minLines = 3,
                maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorTagField(
    label: String,
    placeholder: String,
    tags: List<String>,
    pendingInput: String,
    onPendingInputChange: (String) -> Unit,
    onTagsChange: (List<String>) -> Unit,
    enabled: Boolean,
    capitalization: KeyboardCapitalization,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var hadFocus by remember { mutableStateOf(false) }

    fun commitPending() {
        val added = splitTagInput(pendingInput)
        if (added.isNotEmpty()) {
            onTagsChange(appendUniqueTags(tags, added))
            onPendingInputChange("")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(180)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )

        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tags.forEachIndexed { index, tag ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        border = BorderStroke(1.dp, logColors.noteBorder),
                        tonalElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val removeCd = stringResource(R.string.book_details_remove_tag, tag)
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = enabled, role = Role.Button) {
                                        val next = tags.toMutableList().apply { removeAt(index) }
                                        onTagsChange(next)
                                    }
                                    .semantics { contentDescription = removeCd },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, null, Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        val fieldColors = editorFieldColors(colors, logColors)
        OutlinedTextField(
            value = pendingInput,
            onValueChange = { typed ->
                if (typed.contains(',') || typed.contains('\n')) {
                    val parts = splitTagInput(typed)
                    if (parts.isNotEmpty()) {
                        onTagsChange(appendUniqueTags(tags, parts))
                    }
                    onPendingInputChange("")
                } else {
                    onPendingInputChange(typed)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { state ->
                    if (hadFocus && !state.isFocused) commitPending()
                    hadFocus = state.isFocused
                },
            enabled = enabled,
            placeholder = { Text(placeholder) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(
                capitalization = capitalization,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { commitPending() }),
            trailingIcon = {
                if (pendingInput.isNotBlank()) {
                    IconButton(onClick = { commitPending() }, enabled = enabled) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.book_details_add_tag),
                            tint = colors.primary,
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun EditorOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            placeholder = placeholder?.let { { Text(it) } },
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            isError = isError,
            shape = RoundedCornerShape(14.dp),
            colors = editorFieldColors(colors, logColors),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) colors.error else colors.onSurfaceVariant,
                maxLines = if (isError) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun editorFieldColors(
    colors: ColorScheme,
    logColors: com.example.frogreader.ui.theme.ReadingLogColors,
) = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = logColors.noteContainer,
    unfocusedContainerColor = logColors.noteContainer,
    disabledContainerColor = logColors.noteContainer,
    errorContainerColor = logColors.noteContainer,
    focusedBorderColor = colors.primary,
    unfocusedBorderColor = logColors.noteBorder,
    disabledBorderColor = logColors.noteBorder,
    errorBorderColor = colors.error,
)

@Composable
private fun EditorWeightedPair(
    firstWeight: Float,
    secondWeight: Float,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.25f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp || largeText) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                first(Modifier.weight(firstWeight))
                second(Modifier.weight(secondWeight))
            }
        }
    }
}

private fun splitTagInput(raw: String): List<String> =
    raw.split(',', '\n', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

private fun appendUniqueTags(existing: List<String>, additions: List<String>): List<String> {
    if (additions.isEmpty()) return existing
    val seen = existing.map { it.lowercase() }.toMutableSet()
    val result = existing.toMutableList()
    additions.forEach { candidate ->
        if (seen.add(candidate.lowercase())) {
            result += candidate
        }
    }
    return result
}
