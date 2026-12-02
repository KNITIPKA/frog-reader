package com.example.frogreader.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.theme.LocalFrogColors
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogEditorForm(
    editor: ReadingLogEditor,
    busy: Boolean,
    cover: Any?,
    actions: ReadingLogActions,
    close: () -> Unit,
    snackbar: SnackbarHostState? = null,
) {
    val draft = editor.draft
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var dateTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var titleTouched by rememberSaveable(draft.id) { mutableStateOf(false) }
    val canEditIdentity = editor.canEditIdentity
    val endLabel = stringResource(
        when (draft.status) {
            ReadingLogStatus.FINISHED -> R.string.reading_log_completed
            ReadingLogStatus.ABANDONED -> R.string.reading_log_stopped
            ReadingLogStatus.IN_PROGRESS -> R.string.reading_log_completed
        },
    )

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = close, enabled = !busy) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.metadata_back))
                }
                Text(
                    text = stringResource(if (editor.isNew) R.string.reading_log_add else R.string.reading_log_edit),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (canEditIdentity) {
                        ReadingLogBookFields(
                            title = draft.title,
                            author = draft.author.orEmpty(),
                            cover = cover,
                            enabled = !busy,
                            titleIsError = draft.title.isBlank() && (!editor.isNew || titleTouched),
                            onTitleChange = {
                                titleTouched = true
                                actions.change(draft.copy(title = it.replace('\n', ' ').replace('\r', ' ').take(200)))
                            },
                            onAuthorChange = {
                                actions.change(draft.copy(author = it.replace('\n', ' ').replace('\r', ' ').take(160)))
                            },
                            onGallery = { focus.clearFocus(); keyboard?.hide(); actions.gallery() },
                            onCamera = { focus.clearFocus(); keyboard?.hide(); actions.camera() },
                            onRemoveCover = if (cover != null) {
                                { focus.clearFocus(); keyboard?.hide(); actions.removeCover() }
                            } else null,
                        )
                    } else {
                        LockedFrogReaderIdentityCard(draft = draft, cover = cover)
                    }

                    ReadingLogSection {
                        Text(
                            text = stringResource(R.string.reading_log_status_short),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        ReadingLogStatusSegmented(
                            status = draft.status,
                            enabled = !busy,
                            onSelect = { status ->
                                focus.clearFocus()
                                actions.change(draft.withEditedStatus(status))
                            },
                        )

                        if (canEditIdentity) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.reading_log_source),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                            ReadingLogSourceSegmented(
                                source = draft.source,
                                enabled = !busy,
                                onSelect = { source ->
                                    focus.clearFocus()
                                    actions.change(draft.copy(source = source))
                                },
                            )
                        }
                    }

                    ReadingLogSection {
                        Text(
                            text = stringResource(R.string.reading_log_period),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        val startText = formatReadingLogDate(draft.startedOn)
                        val endText = formatReadingLogDate(draft.finishedOn)
                        ReadingLogFieldPair(
                            first = { modifier ->
                                ReadingLogDetailControl(
                                    label = stringResource(R.string.reading_log_started),
                                    value = startText ?: stringResource(R.string.reading_log_date_not_set),
                                    modifier = modifier,
                                    enabled = !busy,
                                    icon = Icons.Rounded.CalendarToday,
                                    placeholder = startText == null,
                                    onClear = if (draft.startedOn != null) {
                                        { focus.clearFocus(); actions.change(draft.copy(startedOn = null)) }
                                    } else null,
                                    click = { focus.clearFocus(); dateTarget = "start" },
                                )
                            },
                            second = { modifier ->
                                ReadingLogDetailControl(
                                    label = endLabel,
                                    value = endText ?: stringResource(
                                        if (draft.status == ReadingLogStatus.IN_PROGRESS) R.string.reading_log_not_finished
                                        else R.string.reading_log_date_not_set,
                                    ),
                                    modifier = modifier,
                                    enabled = !busy,
                                    icon = Icons.Rounded.CalendarToday,
                                    placeholder = endText == null,
                                    onClear = if (draft.finishedOn != null) {
                                        { focus.clearFocus(); actions.change(draft.withEditedEndDate(null)) }
                                    } else null,
                                    click = { focus.clearFocus(); dateTarget = "end" },
                                )
                            },
                        )

                        val showStartedToday = draft.startedOn == null
                        val showEndedToday = draft.status != ReadingLogStatus.IN_PROGRESS && draft.finishedOn == null
                        if (showStartedToday || showEndedToday) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (showStartedToday) {
                                    QuickTodayChip(
                                        label = stringResource(R.string.reading_log_started_today),
                                        enabled = !busy,
                                        onClick = {
                                            focus.clearFocus()
                                            val today = todayReadingLogDate()
                                            actions.change(draft.copy(startedOn = today))
                                        },
                                    )
                                }
                                if (showEndedToday) {
                                    QuickTodayChip(
                                        label = stringResource(
                                            if (draft.status == ReadingLogStatus.ABANDONED) R.string.reading_log_stopped_today
                                            else R.string.reading_log_finished_today,
                                        ),
                                        enabled = !busy,
                                        onClick = {
                                            focus.clearFocus()
                                            val today = todayReadingLogDate()
                                            actions.change(draft.withEditedEndDate(today))
                                        },
                                    )
                                }
                            }
                        }

                        if (!datesInOrder(draft.startedOn, draft.finishedOn)) {
                            Text(
                                text = stringResource(R.string.reading_log_date_order),
                                color = colors.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    ReadingLogSection {
                        ReadingLogRatingEditor(
                            rating = draft.ratingHalfStars,
                            change = { actions.change(draft.copy(ratingHalfStars = it)) },
                            enabled = !busy,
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
                                if (draft.review.length > 500) {
                                    Text(
                                        text = "${draft.review.length} / 20000",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = draft.review,
                                onValueChange = { actions.change(draft.copy(review = it.take(20000))) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                placeholder = { Text(stringResource(R.string.reading_log_review_hint)) },
                                minLines = 3,
                                maxLines = 8,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = logColors.noteContainer,
                                    unfocusedContainerColor = logColors.noteContainer,
                                    disabledContainerColor = logColors.noteContainer,
                                    focusedBorderColor = colors.primary,
                                    unfocusedBorderColor = logColors.noteBorder,
                                    disabledBorderColor = logColors.noteBorder,
                                ),
                            )
                        }
                    }

                    if (editor.failed) {
                        Text(
                            text = stringResource(R.string.reading_log_save_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            snackbar?.let { FrogSnackbarHost(it) }
            HorizontalDivider(color = logColors.cardBorder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Button(
                    onClick = { focus.clearFocus(); keyboard?.hide(); actions.save() },
                    enabled = editor.valid && !busy && (editor.isNew || editor.dirty),
                    modifier = Modifier
                        .widthIn(max = 648.dp)
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = colors.onPrimary, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.edit_save))
                }
            }
        }
    }

    dateTarget?.let { target ->
        ReadingLogDateDialog(
            value = if (target == "start") draft.startedOn else draft.finishedOn,
            title = if (target == "start") stringResource(R.string.reading_log_started) else endLabel,
            dismiss = { dateTarget = null },
            otherDate = if (target == "start") draft.finishedOn else draft.startedOn,
            isEndDate = target == "end",
        ) { date ->
            actions.change(if (target == "start") draft.copy(startedOn = date) else draft.withEditedEndDate(date))
            dateTarget = null
        }
    }
}

@Composable
private fun LockedFrogReaderIdentityCard(
    draft: ReadingLogEntry,
    cover: Any?,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val largeText = LocalDensity.current.fontScale > 1.25f
    val coverWidth = if (largeText) 52.dp else 60.dp
    val book = remember(draft.id, draft.title, draft.author, draft.bookFormat) {
        Book(
            id = draft.linkedBookId ?: draft.id,
            title = draft.title,
            author = draft.author,
            format = draft.bookFormat ?: BookFormat.EPUB,
            addedAtMillis = draft.createdAtMillis,
        )
    }

    ReadingLogSection {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(coverWidth)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                if (cover != null && cover !is File) {
                    AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    BookCover(book, cover as? File, 9.sp, 5.dp)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = draft.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (draft.author.isNotBlank()) {
                    Text(
                        text = draft.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Surface(
                    shape = CircleShape,
                    color = logColors.noteContainer,
                    border = BorderStroke(1.dp, logColors.noteBorder),
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = buildString {
                            append(stringResource(sourceLabel(ReadingLogSource.FROGREADER)))
                            draft.bookFormat?.let { append(" · ${it.name}") }
                        },
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTodayChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = logColors.noteContainer,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Today,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun todayReadingLogDate(): ReadingLogDate =
    LocalDate.now().let { ReadingLogDate(it.year, it.monthValue, it.dayOfMonth) }
