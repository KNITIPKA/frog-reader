package com.example.frogreader.ui.library

import androidx.compose.ui.unit.Dp
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.EditableBookMetadata
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockAccessory
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockSave
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.profile.ReadingLogRatingEditor
import com.example.frogreader.ui.theme.sided
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.io.File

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
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val editable = !editor.loading && editor.draft != null
    val enabled = !editor.busy && !editor.loading
    val draft = editor.draft ?: EditableBookMetadata.from(book)
    val titleOnly = editor.fileInfo?.titleOnly == true

    var pendingGenre by rememberSaveable(book.id) { mutableStateOf("") }
    var pendingTranslator by rememberSaveable(book.id) { mutableStateOf("") }
    var extraAuthorSlots by rememberSaveable(book.id) { mutableIntStateOf(0) }
    var extraTranslatorSlots by rememberSaveable(book.id) { mutableIntStateOf(0) }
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
        Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .texturedBackground(colors.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Editor Top Bar (matches prototype beTopBar: arrow-left + bold title, no divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.cancel, enabled = !editor.busy) {
                    Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.metadata_back), Modifier.size(22.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(R.string.book_details_edit_title),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Unfolding(effectiveDirty) {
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
                        Icon(frogIcon(R.drawable.ic_fr_ellipsis_vertical), stringResource(R.string.metadata_more_actions), Modifier.size(20.dp))
                    }
                    FrogMenu(overflowMenu, { overflowMenu = false }) {
                        FrogMenuItem(R.drawable.ic_fr_share_2, stringResource(R.string.metadata_export), { overflowMenu = false; actions.export() },
                            enabled = editable && !effectiveDirty, detail = stringResource(R.string.metadata_export_after_save).takeIf { effectiveDirty })
                        FrogMenuItem(R.drawable.ic_fr_info, stringResource(R.string.metadata_about_saving), { overflowMenu = false; onShowAboutSaving() })
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize()) {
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
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Column {
                                val failed = rememberLast(editor.takeIf { it.error != null })
                                Unfolding(editor.error != null) {
                                    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        if (failed != null) MetadataErrorCard(failed.errorAction, onShowErrorDetails)
                                        if (failed?.draft == null) {
                                            FrogButton(onClick = actions.retry, tone = ButtonTone.QUIET) {
                                                Text(stringResource(R.string.metadata_retry))
                                            }
                                        }
                                    }
                                }

                                // Cover + stacked Title & Author + Series / Book #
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
                                }

                                if (!titleOnly) {
                                    // Genres, Language selector, Description
                                    AboutEditorCard(
                                        draft = draft,
                                        pendingGenre = pendingGenre,
                                        onPendingGenreChange = { pendingGenre = it },
                                        enabled = enabled && editable,
                                        onChange = actions.change,
                                    )

                                    // Edition details: Publisher, Year, ISBN, Translators
                                    EditionEditorCard(
                                        draft = draft,
                                        extraTranslatorSlots = extraTranslatorSlots,
                                        onAddTranslatorSlot = { extraTranslatorSlots += 1 },
                                        onShrinkTranslatorSlot = { if (extraTranslatorSlots > 0) extraTranslatorSlots -= 1 },
                                        enabled = enabled && editable,
                                        onChange = actions.change,
                                    )
                                }

                                // Personal rating & review
                                PersonalReviewEditorCard(
                                    ratingHalfStars = editor.ratingHalfStars,
                                    review = editor.review,
                                    enabled = enabled,
                                    onChange = actions.changeReview,
                                )

                                Spacer(Modifier.height(100.dp))
                            }
                        }
                    }
                }
            }
        }
        val invalid = effectiveDirty && !draftValid && !editor.loading
        ScreenDock(DockSpec(
            items = listOf(dockSave(commitAndSave, enabled = canSave, busy = editor.busy)),
            accessory = if (invalid || editor.exported) DockAccessory("metadata:$invalid") { MetadataDockNote(invalid) } else null,
        ))
        }
    }
}

/** What stands in the way of saving, or that a copy was exported, right above the button. */
@Composable
private fun MetadataDockNote(invalid: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (invalid) Icon(frogIcon(R.drawable.ic_fr_circle_alert), null, Modifier.size(15.dp), tint = colors.error)
        Text(
            text = stringResource(if (invalid) R.string.book_details_fix_fields else R.string.metadata_exported),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = if (invalid) colors.error else colors.primary,
        )
    }
}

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
    val largeText = LocalDensity.current.fontScale > 1.25f

    val pickedUri = editor.pickedCover?.let(Uri::parse)
    val effectiveCoverFile = if (editor.removeCover) null else cover ?: editor.cover
    val hasAnyCover = pickedUri != null || effectiveCoverFile != null
    val coverModified = pickedUri != null || editor.removeCover
    val canEditCover = editable && enabled && !titleOnly
    var coverMenuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val identityFields: @Composable () -> Unit = {
            val titleError = draft.title.isBlank()
            var titleFocused by remember { mutableStateOf(false) }
            val lightMode = colors.surface.luminance() > 0.5f
            val titleBorder = when {
                titleError -> colors.error
                titleFocused -> colors.primary
                lightMode -> colors.outlineVariant.copy(alpha = 0.45f)
                else -> Color.Transparent
            }

            Column {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 57.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.cardSurface)
                        .fieldOutline(titleBorder, if (titleFocused || titleError) 1.5.dp else 1.dp, 12.dp)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.edit_field_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (titleError) colors.error else colors.onSurfaceVariant,
                    )
                    BasicTextField(
                        value = draft.title,
                        onValueChange = { next ->
                            onChange(draft.copy(title = next.replace('\n', ' ').replace('\r', ' ')))
                        },
                        enabled = enabled && editable,
                        textStyle = TextStyle(
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        ).sided(),
                        maxLines = 3,
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { titleFocused = it.isFocused },
                        decorationBox = { inner ->
                            if (draft.title.isEmpty()) {
                                Text(
                                    stringResource(R.string.metadata_title_required),
                                    fontSize = 16.sp,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                    )
                }
                Unfolding(titleError, gap = 4.dp) {
                    Text(
                        stringResource(R.string.metadata_title_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            if (!titleOnly) {
                val minRows = (draft.authors.size + extraAuthorSlots).coerceAtLeast(1)
                val rows = List(minRows) { index -> draft.authors.getOrElse(index) { "" } }
                val lastHasValue = rows.lastOrNull()?.isNotBlank() == true
                var authorFocused by remember { mutableStateOf(false) }
                val authorBorder = when {
                    authorFocused -> colors.primary
                    lightMode -> colors.outlineVariant.copy(alpha = 0.45f)
                    else -> Color.Transparent
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 57.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.cardSurface)
                        .fieldOutline(authorBorder, if (authorFocused) 1.5.dp else 1.dp, 12.dp)
                        .animateContentSize(FrogMotion.resize)
                        .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(if (rows.size > 1) R.string.metadata_authors else R.string.reading_queue_author),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant,
                        )
                        if (rows.size > 1) {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = enabled && editable && lastHasValue, role = Role.Button, onClick = onAddAuthorSlot),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    frogIcon(R.drawable.ic_fr_plus),
                                    stringResource(R.string.book_details_add_author),
                                    Modifier.size(17.dp),
                                    tint = if (lastHasValue && enabled && editable) colors.primary else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    rows.forEachIndexed { index, authorValue ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicTextField(
                                value = authorValue,
                                onValueChange = { typed ->
                                    val clean = typed.replace('\n', ' ').replace('\r', ' ')
                                    val updated = rows.toMutableList()
                                    updated[index] = clean
                                    val trimmed = updated.dropLastWhile { it.isBlank() }
                                    if (index >= draft.authors.size && clean.isNotBlank()) {
                                        onShrinkAuthorSlot()
                                    }
                                    onChange(draft.copy(authors = trimmed))
                                },
                                enabled = enabled && editable,
                                textStyle = TextStyle(
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                ).sided(),
                                maxLines = 2,
                                cursorBrush = SolidColor(colors.primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Next,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { if (it.isFocused) authorFocused = true else if (!it.hasFocus) authorFocused = false },
                                decorationBox = { inner ->
                                    if (authorValue.isEmpty()) {
                                        Text(
                                            if (rows.size > 1) stringResource(R.string.book_details_author_numbered, index + 1)
                                            else "Optional",
                                            fontSize = 15.sp,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    inner()
                                },
                            )
                            if (rows.size == 1) {
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable(
                                            enabled = enabled && editable && lastHasValue,
                                            role = Role.Button,
                                            onClick = onAddAuthorSlot,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        frogIcon(R.drawable.ic_fr_plus),
                                        stringResource(R.string.book_details_add_author),
                                        Modifier.size(19.dp),
                                        tint = if (lastHasValue && enabled && editable) colors.primary else colors.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Box(
                                    Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = enabled && editable, role = Role.Button) {
                                            if (index < draft.authors.size) {
                                                val nextAuthors = draft.authors.toMutableList().apply { removeAt(index) }
                                                onChange(draft.copy(authors = nextAuthors))
                                            } else {
                                                onShrinkAuthorSlot()
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        frogIcon(R.drawable.ic_fr_x),
                                        stringResource(R.string.book_details_remove_author),
                                        Modifier.size(15.dp),
                                        tint = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (titleOnly) {
            identityFields()
        } else {
            val coverThumbWithBadge: @Composable () -> Unit = {
                Box(Modifier.size(width = 86.dp, height = 124.dp)) {
                    val onCoverTap = {
                        if (hasAnyCover || coverModified) {
                            coverMenuOpen = true
                        } else {
                            onPickCover()
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 80.dp, height = 120.dp)
                            .align(Alignment.TopStart)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.cardSurface)
                            .then(
                                if (canEditCover) Modifier.clickable(role = Role.Button, onClick = onCoverTap)
                                else Modifier,
                            ),
                    ) {
                        // The cover there was stays until the new picture is decoded, and comes back from under it.
                        Swap(effectiveCoverFile, alignment = Alignment.TopStart) { file ->
                            BookCover(
                                book = book.copy(title = draft.title.ifBlank { book.title }),
                                coverFile = file,
                                titleSize = 11.sp,
                                padding = 6.dp,
                            )
                        }
                        val picked = rememberLast(pickedUri)
                        androidx.compose.animation.AnimatedVisibility(
                            pickedUri != null,
                            enter = fadeIn(FrogMotion.fadeAlpha),
                            exit = fadeOut(FrogMotion.fadeAlpha),
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(picked).crossfade(true).build(),
                                contentDescription = stringResource(R.string.metadata_cover_preview),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    run {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .border(2.dp, colors.surface, CircleShape)
                                .clickable(enabled = canEditCover, role = Role.Button, onClick = onCoverTap),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                frogIcon(R.drawable.ic_fr_camera),
                                stringResource(if (hasAnyCover) R.string.edit_change_cover else R.string.metadata_add_cover),
                                Modifier.size(15.dp),
                                tint = colors.onPrimary,
                            )
                        }
                    }
                    FrogMenu(coverMenuOpen, { coverMenuOpen = false }) {
                        FrogMenuItem(R.drawable.ic_fr_camera, stringResource(if (hasAnyCover) R.string.edit_change_cover else R.string.metadata_add_cover),
                            { coverMenuOpen = false; onPickCover() })
                        if (coverModified) FrogMenuItem(R.drawable.ic_fr_rotate_ccw, stringResource(R.string.metadata_restore_cover),
                            { coverMenuOpen = false; onRestoreCover() })
                        if (hasAnyCover && !editor.removeCover) FrogMenuItem(R.drawable.ic_fr_trash_2, stringResource(R.string.reading_log_cover_remove),
                            { coverMenuOpen = false; onRemoveCover() }, danger = true)
                    }
                }
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (largeText && maxWidth < 300.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        coverThumbWithBadge()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { identityFields() }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        coverThumbWithBadge()
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            identityFields()
                        }
                    }
                }
            }

            val seriesNumberError = draft.seriesNumber.isNotBlank() &&
                (draft.series.isBlank() || draft.seriesNumber.toFloatOrNull()?.let { it.isFinite() && it >= 0 } != true)
            EditorWeightedPair(
                firstWeight = 2.6f,
                secondWeight = 1f,
                first = { mod ->
                    FrogField(
                        value = draft.series,
                        onChange = { onChange(draft.copy(series = it.replace('\n', ' ').replace('\r', ' '))) },
                        label = stringResource(R.string.details_series),
                        singleLine = false,
                        placeholder = "Optional",
                        enabled = enabled && editable,
                        maxLines = 2,
                        modifier = mod,
                        options = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                    )
                },
                second = { mod ->
                    FrogField(
                        value = draft.seriesNumber,
                        onChange = { onChange(draft.copy(seriesNumber = it)) },
                        label = stringResource(R.string.book_details_series_number_short),
                        placeholder = "#",
                        enabled = enabled && editable,
                        error = stringResource(R.string.metadata_series_hint).takeIf { seriesNumberError },
                        modifier = mod,
                        options = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                    )
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutEditorCard(
    draft: EditableBookMetadata,
    pendingGenre: String,
    onPendingGenreChange: (String) -> Unit,
    enabled: Boolean,
    onChange: (EditableBookMetadata) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    var addingGenre by rememberSaveable { mutableStateOf(false) }
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    val cleanGenres = remember(draft.genres) { draft.genres.filter { it.isNotBlank() } }

    val languageError = draft.language.isNotBlank() &&
        !draft.language.matches(BookLanguageRegex)
    val languageDisplay = remember(draft.language) {
        if (draft.language.isBlank()) ""
        else formatLanguageDisplay(draft.language, includeCode = false)
    }

    if (addingGenre) GenreSheet(
        genres = cleanGenres, typed = pendingGenre, onTyped = onPendingGenreChange,
        onGenres = { onChange(draft.copy(genres = it)) }, onDismiss = { onPendingGenreChange(""); addingGenre = false },
    )
    if (choosingLanguage) LanguageSheet(draft.language, onChoose = { onChange(draft.copy(language = it)) },
        onDismiss = { choosingLanguage = false })

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Genres chips + inline "+ Add genre" chip
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                text = stringResource(R.string.details_genres),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            GlidingChips(
                cleanGenres,
                gap = 7.dp,
                // Without the 48 dp a clickable surface reserves, which would push it out of line; touch still reaches that far.
                last = { CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Surface(
                        onClick = { addingGenre = true },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        color = colors.cardInsetSurface,
                        contentColor = colors.primary,
                        tonalElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(frogIcon(R.drawable.ic_fr_plus), null, Modifier.size(15.dp), tint = colors.primary)
                            Text(
                                text = stringResource(R.string.book_edit_add_genre),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } },
            ) { tag ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.highlightSurface,
                    contentColor = colors.onHighlightSurface,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 40.dp).padding(start = 11.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatGenreDisplay(tag),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val removeCd = stringResource(R.string.book_details_remove_tag, tag)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(enabled = enabled, role = Role.Button) {
                                    val next = cleanGenres - tag
                                    onChange(draft.copy(genres = next))
                                }
                                .semantics { contentDescription = removeCd },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(frogIcon(R.drawable.ic_fr_x), null, Modifier.size(14.dp), tint = colors.onHighlightSurface)
                        }
                    }
                }
            }
        }

        // Language selector row (human-readable display + chevron-down)
        Column {
            Text(
                text = stringResource(R.string.details_language),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (languageError) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 6.dp),
            )
            val lightMode = colors.surface.luminance() > 0.5f
            Surface(
                onClick = { choosingLanguage = true },
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                color = colors.cardSurface,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fieldOutline(
                        when {
                            languageError -> colors.error
                            lightMode -> colors.outlineVariant.copy(alpha = 0.45f)
                            else -> Color.Transparent
                        },
                        if (languageError) 1.5.dp else 1.dp,
                        14.dp,
                    ),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = languageDisplay.ifBlank { stringResource(R.string.book_edit_choose_language) },
                        fontSize = 16.sp,
                        color = if (languageDisplay.isNotBlank()) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        frogIcon(R.drawable.ic_fr_chevron_down),
                        null,
                        Modifier.size(19.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            Unfolding(languageError, gap = 6.dp) {
                Text(
                    stringResource(R.string.metadata_language_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        // Description
        FrogField(
            value = draft.description,
            onChange = { onChange(draft.copy(description = it)) },
            label = stringResource(R.string.metadata_description),
            singleLine = false,
            placeholder = stringResource(R.string.book_details_description_hint),
            enabled = enabled,
            minLines = 4,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

@Composable
private fun EditionEditorCard(
    draft: EditableBookMetadata,
    extraTranslatorSlots: Int,
    onAddTranslatorSlot: () -> Unit,
    onShrinkTranslatorSlot: () -> Unit,
    enabled: Boolean,
    onChange: (EditableBookMetadata) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val yearError = draft.year.isNotBlank() && !draft.year.matches(BookYearRegex)

    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.book_details_edition),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )

        EditorWeightedPair(
            firstWeight = 2.6f,
            secondWeight = 1f,
            first = { mod ->
                FrogField(
                    value = draft.publisher,
                    onChange = { onChange(draft.copy(publisher = it.replace('\n', ' ').replace('\r', ' '))) },
                    label = stringResource(R.string.details_publisher),
                    singleLine = false,
                    placeholder = "Optional",
                    enabled = enabled,
                    maxLines = 2,
                    modifier = mod,
                    options = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
            second = { mod ->
                FrogField(
                    value = draft.year,
                    onChange = { onChange(draft.copy(year = it.take(4))) },
                    label = stringResource(R.string.details_year),
                    placeholder = "YYYY",
                    enabled = enabled,
                    error = stringResource(R.string.metadata_year_hint).takeIf { yearError },
                    modifier = mod,
                    options = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                )
            },
        )

        FrogField(
            value = draft.isbn,
            onChange = { onChange(draft.copy(isbn = it.replace('\n', ' ').replace('\r', ' '))) },
            label = stringResource(R.string.details_isbn),
            placeholder = "Optional",
            enabled = enabled,
            options = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
        )

        // Translators rows + "+ Add translator" pill
        val minTrans = (draft.translators.size + extraTranslatorSlots).coerceAtLeast(1)
        val transRows = List(minTrans) { idx -> draft.translators.getOrElse(idx) { "" } }
        val lastTransFilled = transRows.lastOrNull()?.isNotBlank() == true

        Column {
        Column(Modifier.animateContentSize(FrogMotion.resize), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.details_translators),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            transRows.forEachIndexed { index, transValue ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FrogField(
                        value = transValue,
                        onChange = { typed ->
                            val clean = typed.replace('\n', ' ').replace('\r', ' ')
                            val updated = transRows.toMutableList()
                            updated[index] = clean
                            val trimmed = updated.dropLastWhile { it.isBlank() }
                            if (index >= draft.translators.size && clean.isNotBlank()) {
                                onShrinkTranslatorSlot()
                            }
                            onChange(draft.copy(translators = trimmed))
                        },
                        label = null,
                        placeholder = "Optional",
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        options = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    if (transRows.size > 1) {
                        Surface(
                            onClick = {
                                if (index < draft.translators.size) {
                                    val next = draft.translators.toMutableList().apply { removeAt(index) }
                                    onChange(draft.copy(translators = next))
                                } else {
                                    onShrinkTranslatorSlot()
                                }
                            },
                            enabled = enabled,
                            shape = RoundedCornerShape(13.dp),
                            color = colors.cardSurface,
                            contentColor = colors.onSurfaceVariant,
                            modifier = Modifier.size(44.dp),
                            tonalElevation = 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(frogIcon(R.drawable.ic_fr_x), null, Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
            Unfolding(lastTransFilled, gap = 8.dp) {
                Surface(
                    onClick = onAddTranslatorSlot,
                    enabled = enabled,
                    shape = CircleShape,
                    color = colors.cardInsetSurface,
                    contentColor = colors.primary,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        Modifier.heightIn(min = 38.dp).padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(frogIcon(R.drawable.ic_fr_plus), null, Modifier.size(15.dp), tint = colors.primary)
                        Text(
                            stringResource(R.string.book_edit_add_translator),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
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

    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.book_details_your_reading),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.book_details_personal_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardSurface,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.padding(14.dp)) {
                ReadingLogRatingEditor(
                    rating = ratingHalfStars,
                    change = { onChange(it, review) },
                    enabled = enabled,
                    editable = true,
                    compact = true,
                )
            }
        }

        FrogField(
            value = review,
            onChange = { onChange(ratingHalfStars, it.take(20_000)) },
            label = stringResource(R.string.reading_log_review),
            singleLine = false,
            placeholder = stringResource(R.string.reading_log_review_hint),
            enabled = enabled,
            minLines = 3,
            maxLines = 8,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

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
