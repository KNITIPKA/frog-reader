package com.example.frogreader.ui.library

import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.nav.bookOrigin
import com.example.frogreader.ui.nav.rememberBookOrigin
import com.example.frogreader.ui.nav.preparesBook
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.finishedBookInk
import com.example.frogreader.ui.theme.folderSurface
import com.example.frogreader.ui.theme.folderTile
import com.example.frogreader.ui.theme.librarySurface
import kotlin.math.roundToInt

/** One book's spine in a folder's list row, and how narrow it may go to fit. */
private val MinSpineWidth = 26.dp

private val SpineGap = 7.dp

// -------------------------------------------------------------- grid tiles

@Composable
internal fun BookGridTile(
    book: Book,
    columns: Int,
    coverFile: java.io.File?,
    pop: ShelfPopState,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    seriesLabel: String? = null,
) {
    val tileRadius = gridTileCorner(columns)
    val tileShape = RoundedCornerShape(tileRadius)
    if (book.isMarkdownBundle) {
        VaultGridTile(book.title, rememberMarkdownBundleSummary(book), book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP,
            columns, selecting, selected, onClick, onLongClick, modifier)
        return
    }

    // A book that has just been added grows into its slot while the tiles
    // around it slide aside — the same arrival a new folder gets.
    val arrival = rememberEntryArrival(book.id, pop)
    val arrivalAnimating = arrival !== IdleArrivalState
    val percent = book.libraryReadPercent
    val press = remember { MutableInteractionSource() }
    val origin = rememberBookOrigin(book.id)
    val ring = selectionAmount(selected)

    Column(
        modifier = (if (arrivalAnimating) {
            modifier.graphicsLayer {
                // Grows from ShelfPopFrom into place. A layer, so the arrival
                // costs a draw and not a re-measure of the row it lands in.
                val progress = arrival.value
                scaleX = ShelfPopFrom + (1f - ShelfPopFrom) * progress
                scaleY = ShelfPopFrom + (1f - ShelfPopFrom) * progress
                alpha = progress.coerceIn(0f, 1f)
            }
        } else {
            modifier
        }).preparesBook(origin).pressScale(press).tileClick(press, onClick, onLongClick),
    ) {
        val rimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .bookOrigin(origin, tileRadius)
                .clip(tileShape)
                .drawWithContent {
                    drawContent()
                    val plain = 1f - ring.value.coerceIn(0f, 1f)
                    if (plain > 0f) {
                        val strokePx = 1.dp.toPx()
                        val half = strokePx / 2f
                        val r = tileRadius.toPx()
                        drawRoundRect(
                            color = rimColor,
                            topLeft = Offset(half, half),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = strokePx),
                            alpha = plain,
                        )
                    }
                }
                .selectionOverlay(ring, tileShape),
        ) {
            BookCover(book = book, coverFile = coverFile, titleSize = 12.sp, padding = 10.dp)
            if (percent > 0) {
                Box(Modifier.align(Alignment.TopEnd)) {
                    // Next to the ticks of a selection a finished book says so in figures.
                    if (percent == 100) SelectingSwap(selecting) { ProgressBadge(percent, icon = !it, columns, tileRadius) }
                    else ProgressBadge(percent, icon = false, columns, tileRadius)
                }
            }
            SelectionMark(selecting, selected, Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        LibraryCaption(book.title, book.author.orEmpty(), columns, seriesLabel = seriesLabel)
    }
}

@Composable
private fun ProgressBadge(percent: Int, icon: Boolean, columns: Int, tileRadius: Dp) {
    Box(
        Modifier
            .background(
                Color(0xFF0E1110).copy(alpha = 0.82f),
                RoundedCornerShape(topEnd = tileRadius, bottomStart = if (columns == 3) 10.dp else 7.dp),
            )
            .heightIn(min = if (columns == 3) 21.dp else 19.dp)
            .padding(horizontal = if (icon) 6.dp else if (columns == 3) 7.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon) {
            Icon(frogIcon(R.drawable.ic_fr_check), stringResource(R.string.stats_books_finished),
                modifier = Modifier.size(15.dp), tint = Color.White)
        } else {
            Text("$percent%", fontSize = 11.sp, letterSpacing = 0.sp, lineHeight = 12.sp,
                fontWeight = FontWeight.Bold, color = Color.White,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** Every tile and row opens on a tap and answers a long press. The long press vibrates by meaning, not by itself. */
@Composable
internal fun Modifier.tileClick(source: MutableInteractionSource, onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    combinedClickable(
        interactionSource = source,
        indication = LocalIndication.current,
        hapticFeedbackEnabled = false,
        onLongClick = onLongClick,
        onClick = onClick,
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfGridTile(
    columns: Int,
    entry: LibraryEntry.ShelfEntry,
    coverOf: (Book) -> java.io.File?,
    pop: ShelfPopState,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val compact = columns > 3
    val tileRadius = gridTileCorner(columns)
    val radiusPx = with(LocalDensity.current) { tileRadius.toPx() }
    val shape = remember(radiusPx) {
        androidx.compose.foundation.shape.GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val r = radiusPx.coerceAtMost(w / 5f)
            val step = w * .1f
            moveTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            lineTo(w * .325f, 0f)
            cubicTo(w * .425f, 0f, w * .417f, step, w * .517f, step)
            lineTo(w - r, step)
            quadraticTo(w, step, w, step + r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            close()
        }
    }
    val innerShape = RoundedCornerShape(if (compact) 4.dp else 7.dp)
    val gap = if (compact) 3.dp else 4.dp
    val extra = entry.books.size - 4
    val arrival = rememberEntryArrival(entry.shelf.id, pop)
    val arrivalAnimating = arrival !== IdleArrivalState
    val press = remember { MutableInteractionSource() }
    val ring = selectionAmount(selected)
    val ringColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.pressScale(press).tileClick(press, onClick, onLongClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.folderTile(entry.shelf.color))
                .drawWithCache {
                    // Twice as wide as it looks: the outer half is outside the clip.
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val stroke = Stroke(6.dp.toPx())
                    onDrawWithContent {
                        drawContent()
                        val amount = ring.value.coerceIn(0f, 1f)
                        if (amount > 0f) drawOutline(outline, ringColor, amount, stroke)
                    }
                },
        ) {
            val inset = when (columns) { 3 -> 7.dp; 4 -> 5.dp; else -> 4.dp }
            Column(Modifier.fillMaxSize().padding(inset).padding(top = when (columns) {
                3 -> 12.dp
                4 -> 9.dp
                else -> 7.dp
            })) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .let { base ->
                            if (arrivalAnimating) {
                                // The artwork pops, the label under it does not: an
                                // overshoot spring on 12sp type is visibly jittery.
                                base.graphicsLayer {
                                    scaleX = lerp(ShelfPopFrom, 1f, arrival.value)
                                    scaleY = scaleX
                                }
                            } else {
                                base
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    repeat(2) { row ->
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            repeat(2) { column ->
                                val slot = row * 2 + column
                                val book = entry.books.getOrNull(slot)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        // Cropped a little squarer than 2:3 to
                                        // leave the plate room for its label.
                                        .fillMaxHeight()
                                        .let { base ->
                                            if (arrivalAnimating) {
                                                // Mini covers land one after another, so a
                                                // new folder reads as books dropping in
                                                // rather than a card appearing.
                                                base.graphicsLayer {
                                                    val t = ((arrival.value - slot * 0.07f) / 0.6f)
                                                        .coerceIn(0f, 1f)
                                                    alpha = t
                                                    scaleX = lerp(0.7f, 1f, t)
                                                    scaleY = scaleX
                                                }
                                            } else {
                                                base
                                            }
                                        }
                                        .clip(innerShape)
                                        .background(
                                            if (book == null) {
                                                MaterialTheme.colorScheme.librarySurface.copy(alpha = 0.48f)
                                            } else {
                                                Color.Transparent
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (book != null) {
                                        BookCover(
                                            book = book,
                                            coverFile = coverOf(book),
                                            titleSize = 0.sp,
                                            padding = 0.dp,
                                            mini = true,
                                        )
                                    }
                                    // The count of what is NOT shown, over the last
                                    // cover that is. Floating in the corner of the
                                    // tile it looked like a badge on the folder;
                                    // over the fourth cover it reads as "and this
                                    // many more behind this one".
                                    if (extra > 0 && slot == 3) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(Color.Black.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "+$extra",
                                                fontSize = if (compact) 11.sp else 15.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            SelectionMark(selecting, selected, Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        LibraryCaption(shelfName(entry),
            pluralStringResource(R.plurals.shelf_books_count, entry.books.size, entry.books.size), columns, folder = true)
    }
}

@Composable
internal fun LibraryCaption(title: String, subtitle: String, columns: Int, folder: Boolean = false, seriesLabel: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val normal = columns == 3
    val titleSize = when (columns) { 3 -> 14.sp; 4 -> 12.sp; else -> 11.5.sp }
    Column(Modifier.padding(start = 1.dp, end = 1.dp, top = if (normal) 8.dp else 5.dp),
        verticalArrangement = Arrangement.spacedBy(if (normal) 3.dp else 2.dp)) {
        Text(title, fontSize = titleSize, lineHeight = if (normal) 17.5.sp else 14.5.sp,
            letterSpacing = (-.2).sp, fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (seriesLabel != null) FolderSeriesCaption(seriesLabel)
        if (columns < 5 && subtitle.isNotBlank()) Text(subtitle, fontSize = if (normal) 12.5.sp else 11.5.sp,
            lineHeight = if (normal) 16.sp else 14.sp, letterSpacing = (-.1).sp,
            color = scheme.onSurfaceVariant, maxLines = if (normal) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FolderSeriesCaption(label: String) {
    Text(label, fontSize = 12.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** The ring a ticked tile wears. Drawn, not laid out, so it costs no measure pass. */
@Composable
internal fun Modifier.selectionOverlay(
    amount: State<Float>,
    shape: RoundedCornerShape,
): Modifier {
    val primary = MaterialTheme.colorScheme.primary
    return this.drawWithContent {
        drawContent()
        val shown = amount.value.coerceIn(0f, 1f)
        if (shown == 0f) return@drawWithContent
        val cornerPx = shape.topStart.toPx(size, this)
        val radius = CornerRadius(cornerPx, cornerPx)
        drawRoundRect(color = primary.copy(alpha = 0.22f), cornerRadius = radius, alpha = shown)
        val inset = 1.5.dp.toPx()
        drawRoundRect(
            color = primary,
            cornerRadius = radius,
            style = Stroke(3.dp.toPx()),
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            alpha = shown,
        )
    }
}

// -------------------------------------------------------------- list rows

private val ListOuterCorner = 22.dp

internal fun libraryRowShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) ListOuterCorner else 6.dp
    val bottom = if (last) ListOuterCorner else 6.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun BookListRow(
    compact: Boolean,
    first: Boolean,
    last: Boolean,
    book: Book,
    coverFile: java.io.File?,
    pop: ShelfPopState,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    baseColor: Color = MaterialTheme.colorScheme.librarySurface,
    seriesLabel: String? = null,
) {
    val rowShape = libraryRowShape(first, last)
    if (book.isMarkdownBundle) {
        VaultListRow(book.title, rememberMarkdownBundleSummary(book), book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP,
            compact, rowShape, baseColor, selecting, selected, onClick, onLongClick, modifier)
        return
    }

    val arrival = rememberEntryArrival(book.id, pop, FrogMotion.move(.001f))
    val arrivalAnimating = arrival !== IdleArrivalState
    val press = remember { MutableInteractionSource() }
    val origin = rememberBookOrigin(book.id)
    val scheme = MaterialTheme.colorScheme
    val percent = book.libraryReadPercent
    val progressInk = if (percent == 100) scheme.finishedBookInk else scheme.primary
    val fill = lerp(baseColor, progressInk, if (percent == 100) .18f else .13f)

    Box(
        modifier = modifier
            .let { base ->
                if (arrivalAnimating) {
                    base.graphicsLayer {
                        val progress = arrival.value
                        scaleX = ShelfPopFrom + (1f - ShelfPopFrom) * progress
                        scaleY = ShelfPopFrom + (1f - ShelfPopFrom) * progress
                        alpha = progress.coerceIn(0f, 1f)
                    }
                } else {
                    base
                }
            }
            .fillMaxWidth()
            .preparesBook(origin)
            .pressScale(press)
            .bookOrigin(origin, 18.dp, baseColor)
            .clip(rowShape)
            .background(baseColor)
            .drawWithCache {
                val width = size.width * book.libraryProgressFraction.coerceIn(0f, 1f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                onDrawBehind {
                    if (width > 0f) drawRect(fill, Offset(left, 0f), Size(width, size.height))
                }
            }
            .tileClick(press, onClick, onLongClick)
            .selectionOverlay(selectionAmount(selected), rowShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = if (compact) 5.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 32.dp else 38.dp, if (compact) 46.dp else 56.dp)
                    .clip(RoundedCornerShape(7.dp)),
            ) {
                BookCover(book = book, coverFile = coverFile, titleSize = 7.sp, padding = 6.dp)
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(book.title, fontSize = if (compact) 14.sp else 15.5.sp, lineHeight = if (compact) 18.sp else 20.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp, color = scheme.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (seriesLabel != null) FolderSeriesCaption(seriesLabel)
                book.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(author, fontSize = if (compact) 12.sp else 13.5.sp, lineHeight = 17.5.sp, fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            SelectingSwap(selecting) { ticking ->
                if (ticking) {
                    SelectionCheck(selected = selected, modifier = Modifier.padding(end = 6.dp))
                } else if (percent > 0) {
                    Text(
                        text = "$percent%",
                        fontSize = 14.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = progressInk,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfListRow(
    compact: Boolean,
    rowShape: RoundedCornerShape,
    entry: LibraryEntry.ShelfEntry,
    coverOf: (Book) -> java.io.File?,
    pop: ShelfPopState,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAddBooks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spineSize = if (compact) 34.dp else 42.dp
    val arrival = rememberEntryArrival(entry.shelf.id, pop, FrogMotion.move(.001f))
    val arrivalAnimating = arrival !== IdleArrivalState
    val press = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { base ->
                if (arrivalAnimating) {
                    // The whole card is the folder here, so all of it pops.
                    base.graphicsLayer {
                        scaleX = lerp(ShelfPopFrom, 1f, arrival.value)
                        scaleY = scaleX
                    }
                } else {
                    base
                }
            }
            .pressScale(press)
            .clip(rowShape)
            .background(scheme.folderSurface(entry.shelf.color, scheme.librarySurface))
            .tileClick(press, onClick, onLongClick)
            .selectionOverlay(selectionAmount(selected), rowShape)
            .padding(start = if (compact) 9.dp else 11.dp, end = 16.dp, top = 10.dp, bottom = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(shelfName(entry), Modifier.weight(1f), fontSize = 15.5.sp, lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            SelectingSwap(selecting) { ticking ->
                if (ticking) SelectionCheck(selected = selected)
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val finished = entry.books.count { it.hasFinishedReading }
                    val count = pluralStringResource(R.plurals.shelf_books_count, entry.books.size, entry.books.size)
                    Text(if (finished == 0) count else stringResource(R.string.fr_shelf_count, count, finished),
                        fontSize = if (compact) 11.5.sp else 12.5.sp, color = scheme.onSurfaceVariant, maxLines = 1)
                    Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(if (compact) 7.dp else 10.dp))
        BoxWithConstraints(
            // The strip keeps its height whether or not there is anything in
            // it, so an empty folder is the same size as a full one.
            modifier = Modifier.height(spineSize * 3 / 2),
            contentAlignment = Alignment.Center,
        ) {
            if (entry.books.isEmpty()) {
                Box(
                    modifier = Modifier
                        .size(SelectionCheckDiameter + 12.dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                        .clickable(onClick = onAddBooks),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = frogIcon(R.drawable.ic_fr_plus),
                        contentDescription = stringResource(R.string.shelf_add_books),
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                return@BoxWithConstraints
            }

            // Every book that can be shown at a readable size, rather than a
            // fixed six that stopped short of the right-hand edge. Spines
            // narrow a little to let one more in before any of them is dropped,
            // and the row is filled exactly when some have to be.
            val fit = ((maxWidth + SpineGap) / (MinSpineWidth + SpineGap))
                .toInt()
                .coerceAtLeast(1)
            val spines = entry.books.take(fit)
            val hidden = entry.books.size - spines.size
            val spineWidth = minOf(
                spineSize,
                (maxWidth - SpineGap * (spines.size - 1)) / spines.size,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpineGap),
            ) {
                spines.forEachIndexed { index, book ->
                    Box(
                        modifier = Modifier
                            .size(width = spineWidth, height = spineWidth * 3 / 2)
                            .clip(MiniCoverShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        BookCover(
                            book = book,
                            coverFile = coverOf(book),
                            titleSize = 5.5.sp,
                            padding = 4.dp,
                            alignBottom = true,
                            mini = true,
                        )
                        // The count rides the last spine there is room for, the
                        // same way it rides the fourth cover of a grid tile.
                        if (hidden > 0 && index == spines.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "+$hidden",
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ empty states

@Composable
internal fun shelfName(entry: LibraryEntry.ShelfEntry): String =
    entry.shelf.name.ifBlank { stringResource(R.string.shelf_unnamed) }

/** How far the end is: of the chapter, of a PDF, or in percent where there are no pages at all. */
@Composable
internal fun chapterLine(book: Book): String {
    val progress = book.progress
    val left = progress.pagesLeftInChapter
    val pdfPage = (progress.documentLocation as? DocumentLocation.Pdf)?.pageIndex
    return if (left >= 0) {
        pluralStringResource(R.plurals.library_pages_left_in_chapter, left, left)
    } else if (pdfPage != null && progress.totalPages > 0) {
        val pages = (progress.totalPages - 1 - pdfPage).coerceAtLeast(0)
        pluralStringResource(R.plurals.library_pages_left, pages, pages)
    } else {
        stringResource(R.string.library_percent_left, ((1f - book.libraryProgressFraction) * 100).roundToInt())
    }
}
