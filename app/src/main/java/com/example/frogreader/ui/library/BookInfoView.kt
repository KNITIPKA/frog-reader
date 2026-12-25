package com.example.frogreader.ui.library

import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.profile.readingLogProgressPercent
import com.example.frogreader.ui.stats.SessionGraph
import com.example.frogreader.ui.stats.sessionHistory
import com.example.frogreader.ui.stats.sessionsOf
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.cardSurface

/**
 * Redesigned Book Info screen (view mode for library books).
 *
 * Designed as an editorial title page followed by a logical reading hub:
 * Hero identity & actions -> Progress & activity -> About (genres + expandable synopsis) ->
 * Interactive personal rating & review -> Populated edition details -> Reading history ->
 * Collapsible technical & embedded metadata.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryBookInfoView(
    state: BookInfoState,
    book: Book,
    canEdit: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onOpenBook: (() -> Unit)?,
    onRateBook: ((Int?) -> Unit)?,
    onEditReview: () -> Unit,
    scrollState: ScrollState,
    readingScroll: ScrollState,
    onRename: (() -> Unit)? = null,
    onRefreshBundle: (() -> Unit)? = null,
    onOpenMarkdownNote: ((String) -> Unit)? = null,
    readingTab: Boolean = false,
    /** A reading without a book in the library: there is nothing to read about the book itself. */
    readingOnly: Boolean = false,
    activePass: ReadingLogEntry? = null,
    onChoosePass: (String) -> Unit = {},
    onEditPass: (String) -> Unit = {},
    onRatePass: ((Int?) -> Unit)? = null,
    onRemovePass: () -> Unit = {},
    onPassages: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme

    val activeScroll = if (readingTab) readingScroll else scrollState
    val titleThresholdPx = with(LocalDensity.current) { 128.dp.toPx() }
    val showCollapsedTitle by remember(activeScroll, titleThresholdPx) {
        derivedStateOf { activeScroll.value > titleThresholdPx }
    }
    val collapsedTitleAlphaState = animateFloatAsState(
        targetValue = if (showCollapsedTitle) 1f else 0f,
        animationSpec = FrogMotion.fadeAlpha,
        label = "collapsedTitleAlpha",
    )
    var overflowMenu by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Box(Modifier.fillMaxSize().texturedBackground(colors.surface).navigationBarsPadding()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Top bar: minimal at rest, reveals title as user scrolls past the hero.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.metadata_back), Modifier.size(22.dp))
                }
                Text(
                    text = book.title,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = collapsedTitleAlphaState.value }
                        .padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if ((readingTab && activePass != null) || canEdit || onRename != null || onRefreshBundle != null || state.fileAvailable) {
                    Box {
                        IconButton(
                            onClick = { overflowMenu = true },
                            enabled = !state.sharing && !state.bundleRefreshing,
                        ) {
                            Swap(state.sharing || state.bundleRefreshing) { busy ->
                                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(frogIcon(R.drawable.ic_fr_ellipsis_vertical), stringResource(R.string.metadata_more_actions), Modifier.size(20.dp))
                            }
                        }
                        FrogMenu(overflowMenu, { overflowMenu = false }) {
                            fun pick(action: () -> Unit) = { overflowMenu = false; action() }
                            if (readingTab && activePass != null) {
                                FrogMenuItem(R.drawable.ic_fr_pencil, stringResource(R.string.reading_log_edit), pick { onEditPass(activePass.id) })
                            } else if (canEdit) {
                                FrogMenuItem(R.drawable.ic_fr_pencil, stringResource(R.string.library_menu_edit), pick(onEdit))
                            }
                            if (onRefreshBundle != null) FrogMenuItem(R.drawable.ic_fr_rotate_ccw, stringResource(R.string.markdown_bundle_refresh), pick(onRefreshBundle))
                            if (onRename != null) FrogMenuItem(R.drawable.ic_fr_pencil, stringResource(R.string.shelf_menu_rename), pick(onRename))
                            if (state.fileAvailable) FrogMenuItem(R.drawable.ic_fr_share_2, stringResource(R.string.book_info_share), pick(onShare))
                            // What takes something away is always last.
                            if (readingTab && activePass != null) FrogMenuItem(R.drawable.ic_fr_trash_2,
                                stringResource(R.string.reading_log_remove_action), pick(onRemovePass), danger = true)
                        }
                    }
                }
            }

            val pages = rememberSaveableStateHolder()
            val stepTo = FrogMotion.rememberStep()
            val step = remember(readingTab, stepTo) { stepTo(readingTab) }
            // Both pages begin with the same heading. While both show it in one place, only what is below it moves.
            val headingStays = remember(readingTab) { readingScroll.value == scrollState.value }
            AnimatedContent(
                targetState = readingTab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using null },
                label = "bookTab",
            ) { reading ->
                val moving = Modifier.animateEnterExit(step.targetContentEnter, step.initialContentExit)
                pages.SaveableStateProvider(reading) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(if (reading) readingScroll else scrollState),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 4.dp, bottom = if (readingOnly) 24.dp else 102.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(if (headingStays) Modifier else moving) { BookHeading(book, state.cover) }
                            Column(moving.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (reading) MyReadingPage(
                                    state, book, activePass, onChoosePass, onEditPass, onRatePass, onRateBook,
                                    onEditReview, onPassages,
                                ) else BookAboutPage(
                                    state, book, canEdit, onOpenBook, onEdit, onOpenMarkdownNote,
                                )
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
private fun MyReadingPage(
    state: BookInfoState,
    book: Book,
    activePass: ReadingLogEntry?,
    onChoosePass: (String) -> Unit,
    onEditPass: (String) -> Unit,
    onRatePass: ((Int?) -> Unit)?,
    onRateBook: ((Int?) -> Unit)?,
    onEditReview: () -> Unit,
    onPassages: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val step = FrogMotion.rememberStep()
    // Another reading of the same book: earlier ones to the left, later ones to the right.
    AnimatedContent(
        targetState = activePass,
        contentKey = { it?.id },
        transitionSpec = {
            step((targetState?.createdAtMillis ?: 0L) >= (initialState?.createdAtMillis ?: 0L))
        },
        label = "readingPass",
    ) { pass ->
        if (pass != null) {
            val allBookSessions = sessionHistory(pass.linkedBookId ?: book.id)
            val passSessions = remember(allBookSessions, pass.id) {
                sessionsOf(allBookSessions.orEmpty(), pass.id)
            }
            // Until the history is read, trust the recorded time: the card above is shaped by the answer.
            val hasSessions = if (allBookSessions != null) passSessions.isNotEmpty()
                else pass.source == ReadingLogSource.FROGREADER && pass.readingSeconds > 0L
            ReadingLogDetails(
                entry = pass,
                onEdit = { onEditPass(pass.id) },
                progressPercent = readingLogProgressPercent(
                    pass,
                    book.progress.fraction.takeIf { pass.id == book.activeReadingLogId },
                ),
                onRate = onRatePass,
                onEditReview = onEditReview,
                hasSessionsBelow = hasSessions,
                book = book,
                readingHistory = state.readingHistory,
                onChoosePass = { if (it != pass.id) { haptics.tick(); onChoosePass(it) } },
                sessions = if (hasSessions) {
                    { SessionGraph(passSessions.takeIf { allBookSessions != null }, pass.id, hasTopNeighbor = true) }
                } else null,
            )
        } else {
            NoReadingYet(book, onRateBook, onEditReview)
        }
    }
    val savedCount = book.quotes.size + book.bookmarks.size
    if (savedCount > 0 && onPassages != null) {
        val press = remember { MutableInteractionSource() }
        Surface(
            onClick = onPassages,
            modifier = Modifier.fillMaxWidth().pressScale(press),
            interactionSource = press,
            shape = RoundedCornerShape(24.dp),
            color = colors.cardSurface,
            tonalElevation = 0.dp,
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Icon(frogIcon(R.drawable.ic_fr_quote), null, Modifier.size(18.dp), tint = colors.primary)
                Text(
                    stringResource(R.string.fr_saved),
                    Modifier.weight(1f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    savedCount.toString(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                )
                Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
private fun BookAboutPage(
    state: BookInfoState,
    book: Book,
    canEdit: Boolean,
    onOpenBook: (() -> Unit)?,
    onEdit: () -> Unit,
    onOpenMarkdownNote: ((String) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val resolvedFormatLabel = if (book.isMarkdownBundle) {
        stringResource(
            markdownOriginFormatLabelRes(book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP),
        )
    } else {
        state.fileInfo?.label ?: book.format.name
    }
    val missing = !book.archived && !state.logOnly && !state.fileLoading && !state.fileAvailable
    val inventory = rememberLast(state.bundleInventory)
    Column {
        if (!book.archived) BookActions(book, onOpenBook.takeIf { state.fileAvailable },
            note = state.bundleInventory?.let { currentNote(it, book) }?.substringAfterLast('/')?.substringBeforeLast('.'))
        if (book.archived) Text(
            stringResource(R.string.fr_archived),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        // Known only after the file is looked at, a moment after the page itself.
        Unfolding(missing, gap = 14.dp) { MissingFileNotice() }
        Unfolding(book.isMarkdownBundle && state.bundleInventory != null, gap = 14.dp) {
            if (inventory != null) VaultContents(
                book = book,
                inventory = inventory,
                onOpenNote = onOpenMarkdownNote,
            )
        }
    }

    val hasDescription = !book.description.isNullOrBlank()
    val cleanGenres = remember(book.genres) { book.genres.filter { it.isNotBlank() } }
    if (hasDescription || cleanGenres.isNotEmpty()) {
        BookAboutCard(
            description = book.description?.trim().orEmpty(),
            genres = cleanGenres,
        )
    }

    BookDetailsAndFileSection(
        state = state,
        book = book,
        formatLabel = resolvedFormatLabel,
        onEdit = onEdit.takeIf { canEdit },
    )
}
