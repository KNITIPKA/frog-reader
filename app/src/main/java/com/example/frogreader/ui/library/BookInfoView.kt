package com.example.frogreader.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.profile.ReadingLogRatingEditor
import com.example.frogreader.ui.profile.ReadingLogSection
import com.example.frogreader.ui.profile.ReadingLogSort
import com.example.frogreader.ui.profile.ReadingLogStatusSplitPill
import com.example.frogreader.ui.profile.ReadingLogVerdictBadge
import com.example.frogreader.ui.profile.readingLogDateRange
import com.example.frogreader.ui.profile.readingLogProgressPercent
import com.example.frogreader.ui.profile.sortedReadingLog
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
    onOpenReadingLog: (String) -> Unit,
    scrollState: ScrollState,
) {
    val colors = MaterialTheme.colorScheme
    val frog = LocalFrogColors.current
    val logColors = frog.readingLog
    val isDark = colors.surface.luminance() < 0.5f

    val accent by produceState<Color?>(initialValue = null, state.cover?.path, book.coverFileName) {
        val file = state.cover
        value = if (file != null) {
            val thumbnailBytes = withContext(Dispatchers.IO) {
                decodeCoverThumbnailBytes(file)
            }
            thumbnailBytes?.let { CoverAccent.of(it) }
        } else {
            null
        }
    }
    val glowState = animateFloatAsState(
        targetValue = if (accent != null) 1f else 0f,
        animationSpec = tween(420),
        label = "bookInfoCoverGlow",
    )

    val titleThresholdPx = with(LocalDensity.current) { 210.dp.toPx() }
    val showCollapsedTitle by remember(scrollState, titleThresholdPx) {
        derivedStateOf { scrollState.value > titleThresholdPx }
    }
    val collapsedTitleAlphaState = animateFloatAsState(
        targetValue = if (showCollapsedTitle) 1f else 0f,
        animationSpec = tween(180),
        label = "collapsedTitleAlpha",
    )
    var overflowMenu by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val tint = accent ?: return@drawBehind
                    val glow = glowState.value
                    if (glow <= 0f) return@drawBehind
                    val topAlpha = if (isDark) 0.22f else 0.12f
                    val midAlpha = if (isDark) 0.07f else 0.035f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                tint.copy(alpha = topAlpha * glow),
                                tint.copy(alpha = midAlpha * glow),
                                Color.Transparent,
                            ),
                            endY = size.height * 0.44f,
                        ),
                    )
                }
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar: minimal at rest, reveals title as user scrolls past the hero.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.metadata_back))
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
                if (canEdit || state.fileAvailable) {
                    Box {
                        IconButton(
                            onClick = { overflowMenu = true },
                            enabled = !state.sharing,
                        ) {
                            if (state.sharing) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.MoreVert, stringResource(R.string.metadata_more_actions))
                            }
                        }
                        DropdownMenu(
                            expanded = overflowMenu,
                            onDismissRequest = { overflowMenu = false },
                            shape = RoundedCornerShape(18.dp),
                            containerColor = colors.floatingSurface,
                            tonalElevation = 0.dp,
                        ) {
                            if (canEdit) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_menu_edit)) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                    onClick = { overflowMenu = false; onEdit() },
                                )
                            }
                            if (state.fileAvailable) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.book_info_share)) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                    onClick = { overflowMenu = false; onShare() },
                                )
                            }
                        }
                    }
                }
            }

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
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BookInfoHero(
                        book = book,
                        cover = state.cover,
                        accent = accent,
                        glowState = glowState,
                        formatLabel = state.fileInfo?.label ?: book.format.name,
                        sizeBytes = state.sizeBytes,
                        fileAvailable = state.fileAvailable,
                        canEdit = canEdit,
                        sharing = state.sharing,
                        onOpenBook = onOpenBook,
                        onEdit = onEdit,
                        onShare = onShare,
                    )

                    if (!state.logOnly && !state.fileLoading && !state.fileAvailable) {
                        MissingFileNotice()
                    }

                    val showProgressCard = book.hasFinishedReading ||
                        book.progress.fraction > 0.005f ||
                        book.readingSeconds > 0L ||
                        book.quotes.isNotEmpty() ||
                        book.bookmarks.isNotEmpty()
                    if (showProgressCard) {
                        BookProgressCard(book = book)
                    }

                    val hasDescription = !book.description.isNullOrBlank()
                    val cleanGenres = remember(book.genres) { book.genres.filter { it.isNotBlank() } }
                    if (hasDescription || cleanGenres.isNotEmpty()) {
                        BookAboutCard(
                            description = book.description?.trim().orEmpty(),
                            genres = cleanGenres,
                        )
                    }

                    BookPersonalReadingCard(
                        ratingHalfStars = book.effectiveRatingHalfStars,
                        review = book.review,
                        queueNote = book.readingQueueNote,
                        saving = state.reviewSaving,
                        onRate = onRateBook,
                        onEditReview = onEditReview,
                    )

                    BookEditionDetailsCard(book = book)

                    if (state.readingHistory.isNotEmpty()) {
                        BookReadingHistoryCard(
                            entries = state.readingHistory,
                            activeReadingLogId = book.activeReadingLogId,
                            activeFraction = state.activeProgressFraction ?: book.progress.fraction,
                            onOpen = onOpenReadingLog,
                        )
                    }

                    BookTechnicalAccordionCard(
                        state = state,
                        book = book,
                    )
                }
            }
        }
    }
}

/**
 * Downsamples a cover file straight from disk to a tiny thumbnail (~64px) so CoverAccent never
 * buffers a multi-megabyte cover file into heap memory.
 */
private fun decodeCoverThumbnailBytes(file: File): ByteArray? = runCatching {
    if (!file.isFile || file.length() !in 1L..(16L * 1024 * 1024)) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    if (largest <= 0) return null
    var sample = 1
    while (largest / sample > 64) sample *= 2
    val decoded = BitmapFactory.decodeFile(
        file.path,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return null
    try {
        ByteArrayOutputStream().use { out ->
            if (decoded.compress(Bitmap.CompressFormat.PNG, 100, out)) out.toByteArray() else null
        }
    } finally {
        decoded.recycle()
    }
}.getOrNull()

@Composable
private fun BookInfoHero(
    book: Book,
    cover: File?,
    accent: Color?,
    glowState: State<Float>,
    formatLabel: String,
    sizeBytes: Long,
    fileAvailable: Boolean,
    canEdit: Boolean,
    sharing: Boolean,
    onOpenBook: (() -> Unit)?,
    onEdit: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val isDark = colors.surface.luminance() < 0.5f
    val largeText = LocalDensity.current.fontScale > 1.25f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Framed cover with soft ambient halo
        Box(
            modifier = Modifier
                .drawBehind {
                    val tint = accent ?: return@drawBehind
                    val glow = glowState.value
                    if (glow <= 0f) return@drawBehind
                    val haloAlpha = if (isDark) 0.52f else 0.28f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                tint.copy(alpha = haloAlpha * glow),
                                tint.copy(alpha = haloAlpha * 0.35f * glow),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.height * 0.84f,
                        ),
                        radius = size.height * 0.84f,
                    )
                }
                .width(if (largeText) 116.dp else 138.dp)
                .aspectRatio(2f / 3f)
                .shadow(14.dp, RoundedCornerShape(14.dp), clip = false)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, logColors.cardBorder, RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerHighest),
        ) {
            BookCover(
                book = book,
                coverFile = cover,
                titleSize = 15.sp,
                padding = 12.dp,
            )
        }

        Spacer(Modifier.height(16.dp))

        // Series badge above title if present (quiet neutral pill so the primary CTA stands alone)
        val seriesLine = formatSeriesBadge(book.series, book.seriesNumber)
        if (seriesLine != null) {
            Surface(
                shape = CircleShape,
                color = logColors.noteContainer,
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, logColors.noteBorder),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.CollectionsBookmark, null, Modifier.size(13.dp), tint = colors.primary)
                    Text(
                        text = seriesLine,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        SelectionContainer {
            Text(
                text = book.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        book.author?.takeIf { it.isNotBlank() }?.let { author ->
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }

        val metaSummary = remember(book.year, formatLabel, sizeBytes) {
            listOfNotNull(
                book.year?.takeIf { it.isNotBlank() },
                formatLabel.takeIf { it.isNotBlank() },
                sizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
            ).joinToString(" · ")
        }
        if (metaSummary.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = metaSummary,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Action Bar
        val showReadCta = onOpenBook != null && fileAvailable
        if (showReadCta || canEdit || fileAvailable) {
            Spacer(Modifier.height(16.dp))
            HeroActionRow(
                book = book,
                showReadCta = showReadCta,
                canEdit = canEdit,
                fileAvailable = fileAvailable,
                sharing = sharing,
                onOpenBook = onOpenBook,
                onEdit = onEdit,
                onShare = onShare,
            )
        }
    }
}

@Composable
private fun HeroActionRow(
    book: Book,
    showReadCta: Boolean,
    canEdit: Boolean,
    fileAvailable: Boolean,
    sharing: Boolean,
    onOpenBook: (() -> Unit)?,
    onEdit: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val largeText = LocalDensity.current.fontScale > 1.25f

    val readLabel = when {
        book.hasFinishedReading -> stringResource(R.string.book_details_read_again)
        book.progress.fraction > 0.005f -> stringResource(R.string.book_details_continue_reading)
        else -> stringResource(R.string.book_details_start_reading)
    }
    val readIcon = if (book.hasFinishedReading) Icons.Rounded.Replay else Icons.Rounded.PlayArrow

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = largeText && maxWidth < 340.dp
        if (showReadCta && onOpenBook != null) {
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenBook,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(readIcon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(readLabel, fontWeight = FontWeight.SemiBold)
                    }
                    if (canEdit || fileAvailable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (canEdit) {
                                SecondaryActionPill(
                                    label = stringResource(R.string.library_menu_edit),
                                    icon = Icons.Rounded.Edit,
                                    onClick = onEdit,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (fileAvailable) {
                                SecondaryActionPill(
                                    label = stringResource(R.string.book_info_share),
                                    icon = Icons.Rounded.Share,
                                    loading = sharing,
                                    onClick = onShare,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onOpenBook,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(readIcon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(readLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (canEdit) {
                        Surface(
                            onClick = onEdit,
                            modifier = Modifier.size(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceContainerLowest,
                            contentColor = colors.onSurface,
                            border = BorderStroke(1.dp, logColors.cardBorder),
                            tonalElevation = 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Edit, stringResource(R.string.library_menu_edit), Modifier.size(20.dp))
                            }
                        }
                    }
                    if (fileAvailable) {
                        Surface(
                            onClick = onShare,
                            enabled = !sharing,
                            modifier = Modifier.size(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceContainerLowest,
                            contentColor = colors.onSurface,
                            border = BorderStroke(1.dp, logColors.cardBorder),
                            tonalElevation = 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (sharing) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Share, stringResource(R.string.book_info_share), Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Opened from inside the reader (no separate Read CTA needed): clean balanced Edit & Share pills.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canEdit) {
                    SecondaryActionPill(
                        label = stringResource(R.string.library_menu_edit),
                        icon = Icons.Rounded.Edit,
                        onClick = onEdit,
                        prominent = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (fileAvailable) {
                    SecondaryActionPill(
                        label = stringResource(R.string.book_info_share),
                        icon = Icons.Rounded.Share,
                        loading = sharing,
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SecondaryActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    prominent: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        onClick = onClick,
        enabled = !loading,
        modifier = modifier.heightIn(min = 46.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (prominent) colors.secondaryContainer else colors.surfaceContainerLowest,
        contentColor = if (prominent) colors.onSecondaryContainer else colors.onSurface,
        border = if (prominent) null else BorderStroke(1.dp, logColors.cardBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(icon, null, Modifier.size(18.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MissingFileNotice() {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, logColors.cardBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Info, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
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
private fun BookProgressCard(book: Book) {
    val colors = MaterialTheme.colorScheme
    val frog = LocalFrogColors.current
    val logColors = frog.readingLog
    val finished = book.hasFinishedReading
    val progress = if (finished) 1f else book.progress.fraction.coerceIn(0f, 1f)
    val percent = (progress * 100f).roundToInt()

    val badgeFill = if (finished) logColors.finished.leadingFill else logColors.inProgress.leadingFill
    val badgeInk = if (finished) logColors.finished.leadingInk else logColors.inProgress.leadingInk
    val badgeBorder = if (finished) logColors.finished.border else logColors.inProgress.border
    val barColor = if (finished) frog.completionInk else colors.primary
    val statusText = when {
        finished -> stringResource(R.string.reading_log_finished)
        progress > 0.005f -> stringResource(R.string.reading_log_in_progress)
        else -> stringResource(R.string.book_details_reading_progress)
    }

    ReadingLogSection {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = CircleShape,
                color = badgeFill,
                contentColor = badgeInk,
                border = BorderStroke(1.dp, badgeBorder),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (finished) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(
                text = stringResource(R.string.reading_log_progress_percent, percent),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (finished) frog.completionInk else colors.onSurface,
            )
        }

        // Clean pill progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceAtLeast(if (progress > 0f) 0.02f else 0f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor),
            )
        }

        val metrics = buildList {
            if (book.readingSeconds > 0L) {
                val hours = book.readingSeconds / 3600
                val minutes = book.readingSeconds % 3600 / 60
                val value = if (hours > 0) stringResource(R.string.details_time_hm, hours, minutes)
                else stringResource(R.string.details_time_m, minutes.coerceAtLeast(1))
                add(Triple(Icons.Rounded.Schedule, stringResource(R.string.details_time_read), value))
            }
            if (book.quotes.isNotEmpty()) {
                add(Triple(Icons.Rounded.FormatQuote, stringResource(R.string.book_details_quotes_count), book.quotes.size.toString()))
            }
            if (book.bookmarks.isNotEmpty()) {
                add(Triple(Icons.Rounded.Bookmark, stringResource(R.string.book_details_bookmarks_count), book.bookmarks.size.toString()))
            }
        }

        if (metrics.size == 1) {
            val (icon, label, value) = metrics.single()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(icon, null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
            }
        } else if (metrics.size > 1) {
            val largeText = LocalDensity.current.fontScale > 1.25f
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (largeText || (metrics.size > 2 && maxWidth < 300.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        metrics.forEach { (icon, label, value) ->
                            BookMetricTile(icon = icon, label = label, value = value)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        metrics.forEach { (icon, label, value) ->
                            BookMetricTile(
                                icon = icon,
                                label = label,
                                value = value,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(icon, null, Modifier.size(13.dp), tint = colors.onSurfaceVariant)
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookAboutCard(
    description: String,
    genres: List<String>,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var expanded by rememberSaveable(description) { mutableStateOf(false) }
    var hasOverflow by remember(description) { mutableStateOf(false) }

    ReadingLogSection {
        Text(
            text = stringResource(R.string.book_details_about),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        if (genres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                genres.forEach { genre ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = logColors.noteContainer,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, logColors.noteBorder),
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = formatGenreDisplay(genre),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (description.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(220)),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = colors.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!expanded) hasOverflow = result.hasVisualOverflow
                        },
                    )
                }
                if (hasOverflow || expanded) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Text(
                            text = stringResource(if (expanded) R.string.book_details_show_less else R.string.book_details_read_more),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookPersonalReadingCard(
    ratingHalfStars: Int?,
    review: String?,
    queueNote: String?,
    saving: Boolean,
    onRate: ((Int?) -> Unit)?,
    onEditReview: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog

    ReadingLogSection {
        Text(
            text = stringResource(R.string.book_details_your_reading),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        ReadingLogRatingEditor(
            rating = ratingHalfStars,
            change = { onRate?.invoke(it) },
            enabled = !saving,
            editable = onRate != null,
            compact = true,
        )

        HorizontalDivider(color = logColors.noteBorder)

        if (!review.isNullOrBlank()) {
            ReadingLogReviewPreview(review, onEditReview, previewLines = 4)
        } else {
            Surface(
                onClick = onEditReview,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = logColors.noteContainer,
                border = BorderStroke(1.dp, logColors.noteBorder),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.primary,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.reading_log_add_review),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.reading_log_tap_to_review),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (!queueNote.isNullOrBlank()) {
            HorizontalDivider(color = logColors.noteBorder)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.reading_queue_saved_note),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = queueNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                }
            }
        }
    }
}

private data class EditionFact(
    val label: String,
    val value: String,
    val copyable: Boolean = false,
    val fullWidth: Boolean = false,
)

@Composable
private fun BookEditionDetailsCard(book: Book) {
    val seriesValue = formatSeriesBadge(book.series, book.seriesNumber)
    val translatorsValue = book.translators.filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() }
    val languageValue = book.language?.trim()?.takeIf { it.isNotBlank() }?.let(::formatLanguageDisplay)

    val compactFacts = buildList {
        seriesValue?.let { add(EditionFact(stringResource(R.string.details_series), it)) }
        book.publisher?.trim()?.takeIf { it.isNotBlank() }?.let { add(EditionFact(stringResource(R.string.details_publisher), it)) }
        book.year?.trim()?.takeIf { it.isNotBlank() }?.let { add(EditionFact(stringResource(R.string.details_year), it)) }
        languageValue?.let { add(EditionFact(stringResource(R.string.details_language), it)) }
    }
    val wideFacts = buildList {
        translatorsValue?.let {
            val isWide = book.translators.size > 1 || it.length > 18
            if (isWide) add(EditionFact(stringResource(R.string.details_translators), it, fullWidth = true))
        }
        book.isbn?.trim()?.takeIf { it.isNotBlank() }?.let {
            add(EditionFact(stringResource(R.string.details_isbn), it, copyable = true, fullWidth = true))
        }
    }
    val pairedFacts = buildList {
        addAll(compactFacts)
        translatorsValue?.let {
            val isWide = book.translators.size > 1 || it.length > 18
            if (!isWide) add(EditionFact(stringResource(R.string.details_translators), it))
        }
    }

    if (pairedFacts.isEmpty() && wideFacts.isEmpty()) return

    val largeText = LocalDensity.current.fontScale > 1.25f

    ReadingLogSection {
        Text(
            text = stringResource(R.string.book_details_edition),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val singleColumn = maxWidth < 300.dp || largeText
            if (singleColumn) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    (pairedFacts + wideFacts).forEach { fact -> EditionFactTile(fact, Modifier.fillMaxWidth()) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    pairedFacts.chunked(2).forEach { pair ->
                        if (pair.size == 2) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                EditionFactTile(pair[0], Modifier.weight(1f).fillMaxHeight())
                                EditionFactTile(pair[1], Modifier.weight(1f).fillMaxHeight())
                            }
                        } else {
                            EditionFactTile(pair[0], Modifier.fillMaxWidth())
                        }
                    }
                    wideFacts.forEach { fact ->
                        EditionFactTile(fact, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun EditionFactTile(
    fact: EditionFact,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(13.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 12.dp,
                top = 10.dp,
                bottom = 10.dp,
                end = if (fact.copyable) 6.dp else 12.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = fact.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = fact.value,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                }
            }
            if (fact.copyable) {
                IconButton(
                    onClick = {
                        copyTextToClipboard(context, fact.label, fact.value)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        copied = true
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(if (copied) R.string.book_details_copied else R.string.book_details_copy),
                        modifier = Modifier.size(16.dp),
                        tint = if (copied) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookReadingHistoryCard(
    entries: List<ReadingLogEntry>,
    activeReadingLogId: String?,
    activeFraction: Float?,
    onOpen: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val sorted = remember(entries) { sortedReadingLog(entries, ReadingLogSort.FINISHED_NEWEST) }

    ReadingLogSection {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.reading_log_history),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (sorted.size > 1) {
                Surface(
                    shape = CircleShape,
                    color = logColors.noteContainer,
                    border = BorderStroke(1.dp, logColors.noteBorder),
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = sorted.size.toString(),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sorted.forEach { entry ->
                val progress = if (entry.status == ReadingLogStatus.IN_PROGRESS && entry.id == activeReadingLogId) {
                    readingLogProgressPercent(entry, activeFraction)
                } else {
                    readingLogProgressPercent(entry, null)
                }
                Surface(
                    onClick = { onOpen(entry.id) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = logColors.noteContainer,
                    border = BorderStroke(1.dp, logColors.noteBorder),
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                ReadingLogStatusSplitPill(entry.status, progress)
                                entry.ratingHalfStars?.let { ReadingLogVerdictBadge(it) }
                            }
                            Text(
                                text = readingLogDateRange(entry),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.reading_log_open_reading),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookTechnicalAccordionCard(
    state: BookInfoState,
    book: Book,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var expanded by rememberSaveable { mutableStateOf(false) }
    var embeddedExpanded by rememberSaveable { mutableStateOf(false) }
    val formatLabel = state.fileInfo?.label ?: book.format.name
    val summary = listOfNotNull(
        formatLabel,
        state.sizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
    ).joinToString(" · ")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, logColors.cardBorder),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.animateContentSize(tween(220))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = { expanded = !expanded })
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                    tonalElevation = 0.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Description, null, Modifier.size(19.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.book_info_technical),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(150)) + expandVertically(tween(200)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
            ) {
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

                    if (book.additionalMetadata.isNotEmpty()) {
                        HorizontalDivider(color = logColors.noteBorder)
                        Surface(
                            onClick = { embeddedExpanded = !embeddedExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = logColors.noteContainer,
                            border = BorderStroke(1.dp, logColors.noteBorder),
                            tonalElevation = 0.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.book_details_embedded_count, book.additionalMetadata.size),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurface,
                                )
                                Icon(
                                    imageVector = if (embeddedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.onSurfaceVariant,
                                )
                            }
                        }
                        if (embeddedExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                book.additionalMetadata.forEach { (key, value) ->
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

@Composable
private fun TechnicalKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    copyable: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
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
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    copied = true
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(if (copied) R.string.book_details_copied else R.string.book_details_copy),
                    modifier = Modifier.size(16.dp),
                    tint = if (copied) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun formatSeriesBadge(series: String?, number: Float?): String? {
    val name = series?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val num = number?.let { it.toString().removeSuffix(".0") }?.takeIf { it.isNotBlank() }
    return if (num != null) "$name · #$num" else name
}

internal fun formatLanguageDisplay(code: String, includeCode: Boolean = true): String {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return ""
    val normalized = if (trimmed.equals("ua", ignoreCase = true)) "uk" else trimmed
    val display = runCatching {
        Locale.forLanguageTag(normalized).getDisplayLanguage(Locale.getDefault())
    }.getOrNull()?.trim().orEmpty()
    return if (display.isNotBlank() && !display.equals(normalized, ignoreCase = true)) {
        val titled = display.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
        if (includeCode) "$titled (${normalized.lowercase(Locale.ROOT)})" else titled
    } else {
        normalized.uppercase(Locale.ROOT)
    }
}

internal fun formatGenreDisplay(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val mapped = Fb2GenreLabels[trimmed.lowercase(Locale.ROOT)]
    if (mapped != null) return mapped
    if ('_' in trimmed && trimmed.all { it.isLowerCase() || it.isDigit() || it == '_' }) {
        val cleaned = trimmed
            .removePrefix("sf_")
            .removePrefix("det_")
            .removePrefix("prose_")
            .removePrefix("love_")
            .removePrefix("adv_")
            .removePrefix("child_")
            .removePrefix("sci_")
            .removePrefix("nonf_")
            .replace('_', ' ')
            .trim()
        if (cleaned.isNotEmpty()) {
            return cleaned.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
    }
    return trimmed
}

private val Fb2GenreLabels = mapOf(
    "sf" to "Sci-Fi",
    "sf_fantasy" to "Fantasy",
    "sf_heroic" to "Heroic Fantasy",
    "sf_epic" to "Epic Fantasy",
    "sf_urban" to "Urban Fantasy",
    "sf_history" to "Alternative History",
    "sf_action" to "Sci-Fi Action",
    "sf_cyberpunk" to "Cyberpunk",
    "sf_space" to "Space Opera",
    "sf_social" to "Social Sci-Fi",
    "sf_horror" to "Horror",
    "sf_detective" to "Sci-Fi Detective",
    "sf_humor" to "Humorous Sci-Fi",
    "sf_mystic" to "Mystery & Supernatural",
    "sf_postapocalyptic" to "Post-Apocalyptic",
    "detective" to "Detective",
    "det_classic" to "Classic Detective",
    "det_police" to "Police Procedural",
    "det_action" to "Action",
    "det_irony" to "Ironic Detective",
    "det_history" to "Historical Detective",
    "det_espionage" to "Espionage",
    "det_crime" to "Crime",
    "det_political" to "Political Thriller",
    "det_maniac" to "Thriller",
    "det_hard" to "Hardboiled",
    "thriller" to "Thriller",
    "prose_classic" to "Classics",
    "prose_history" to "Historical Fiction",
    "prose_contemporary" to "Contemporary Fiction",
    "prose_counter" to "Counterculture",
    "prose_rus_classic" to "Classic Prose",
    "prose_su_classics" to "20th-Century Prose",
    "love_contemporary" to "Contemporary Romance",
    "love_history" to "Historical Romance",
    "love_detective" to "Romantic Suspense",
    "love_short" to "Short Romance",
    "love_sf" to "Sci-Fi Romance",
    "adventure" to "Adventure",
    "adv_history" to "Historical Adventure",
    "adv_western" to "Western",
    "adv_maritime" to "Maritime Adventure",
    "adv_geo" to "Travel & Exploration",
    "children" to "Children's",
    "child_tale" to "Fairy Tales",
    "child_sf" to "Young Adult Fantasy",
    "child_adv" to "Children's Adventure",
    "poetry" to "Poetry",
    "dramaturgy" to "Drama",
    "humor" to "Humor",
    "humor_prose" to "Humorous Prose",
    "nonf_biography" to "Biography & Memoir",
    "nonf_publicism" to "Essays & Journalism",
    "nonf_criticism" to "Criticism",
    "sci_history" to "History",
    "sci_psychology" to "Psychology",
    "sci_philosophy" to "Philosophy",
    "sci_business" to "Business",
    "sci_popular" to "Popular Science",
    "sci_phys" to "Physics",
    "sci_biology" to "Biology",
    "sci_tech" to "Technology",
    "computers" to "Computers",
    "comp_programming" to "Programming",
    "economics" to "Economics",
)

private fun copyTextToClipboard(context: android.content.Context, label: String, value: String) {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, value))
}
