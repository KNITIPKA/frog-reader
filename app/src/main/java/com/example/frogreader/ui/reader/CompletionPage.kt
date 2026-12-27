package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.profile.Swapping
import java.io.File

/** What the last page of a book tells about its reading. */
@Immutable
internal data class CompletionInfo(
    val book: Book,
    val cover: File? = null,
    val entry: ReadingLogEntry? = null,
    val review: ReaderCompletionReviewState = ReaderCompletionReviewState(),
    /** The typeface of the text before it: the last page belongs to the same book. */
    val family: FontFamily? = null,
    /** When it was read, for the picture of its days. */
    val intervals: List<ReadingInterval> = emptyList(),
)

internal class CompletionActions(
    val onRate: (Int?) -> Unit,
    val onReview: (String) -> Unit,
    /** Everything is saved on the way out. */
    val onLeave: () -> Unit,
    val onWriting: (Boolean) -> Unit = {},
    /** The statistics of this reading. Null where there is nowhere to go. */
    val onReading: ((readingId: String) -> Unit)? = null,
    /** What was saved from the book. */
    val onQuotes: (() -> Unit)? = null,
    /** Begins another reading. Only in a book that was already finished when it was opened. */
    val onAgain: (() -> Unit)? = null,
)

/** The last page of a book as a page of its own, for paged reading and PDF. */
@Composable
internal fun CompletionPage(
    info: CompletionInfo,
    actions: CompletionActions,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
    keyboard: Modifier = Modifier,
    /** How much of the picture of the days is drawn. */
    drawn: () -> Float = { 1f },
) {
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier) {
        // Measured without the keyboard: the page slides over it, but is not squeezed.
        val height = maxHeight
        Column(Modifier.fillMaxSize().then(keyboard).verticalScroll(scroll)) {
            CompletionContent(info, actions, colors, height, below = { scroll.maxValue - scroll.value }, drawn = drawn)
        }
    }
}

/**
 * The same page without a scroll of its own: in scroll mode it simply follows the text. It is never shorter than the
 * screen, so at the end of the list it stands exactly like a turned page. It tries not to be longer either: the cover
 * gives way first, then the title moves beside it. If even that is not enough, the button stays at the edge of the screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompletionContent(
    info: CompletionInfo,
    actions: CompletionActions,
    colors: ReaderColors,
    screenHeight: Dp,
    modifier: Modifier = Modifier,
    /** How far the page has come up under the finger. */
    arrival: () -> Float = { 1f },
    /** How much of the page is still below the edge of the screen, in pixels. */
    below: () -> Int = { 0 },
    drawn: () -> Float = { 1f },
) {
    val focus = LocalFocusManager.current
    val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues()
    val edges = insets.calculateTopPadding() + insets.calculateBottomPadding() + PageTop + PageBottom
    var writing by remember { mutableStateOf(false) }
    val pageActions = remember(actions) {
        CompletionActions(actions.onRate, actions.onReview, actions.onLeave, { writing = it; actions.onWriting(it) }, actions.onReading, actions.onQuotes, actions.onAgain)
    }
    // Over the keyboard there is only room for what is being written.
    val held by animateFloatAsState(if (writing) 0f else 1f, FrogMotion.fadeAlpha, label = "completionButton")
    SubcomposeLayout(
        modifier.fillMaxWidth()
            // A tap beside the controls puts the keyboard away and never reaches the page turns below.
            .pointerInput(focus) { detectTapGestures { focus.clearFocus() } }
            .padding(insets).padding(start = PageSide, end = PageSide, top = PageTop, bottom = PageBottom),
    ) { constraints ->
        val width = constraints.maxWidth
        val screen = (screenHeight - edges).roundToPx()
        val column = Constraints(maxWidth = minOf(width, 480.dp.roundToPx()))
        val tiles = subcompose("tiles") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CompletionJourney(info, pageActions, colors, drawn)
                SettingsGroup {
                    CompletionRating(info.review.draft.ratingHalfStars, colors, actions.onRate)
                    PanelSeam()
                    CompletionReview(info, colors, pageActions)
                }
            }
        }.first().measure(column)
        val leave = subcompose("leave") { CompletionLeave(info, actions, colors) }.first().measure(column)
        val least = 16.dp.roundToPx()
        val room = screen - tiles.height - leave.height - 2 * least
        val title = subcompose("title") { CompletionTitle(info, colors, beside = false, reopened = actions.onAgain != null) }.first().measure(column)
        val underCover = 20.dp.roundToPx()
        val most = (screenHeight * .29f).coerceAtMost(280.dp).roundToPx()
        val standing = room - title.height - underCover
        val hero = if (standing >= 104.dp.roundToPx()) {
            val cover = subcompose("cover") { CompletionCover(info, colors, arrival) }.first().measure(coverSize(minOf(standing, most)))
            CompletionHero(cover, title, cover.height + underCover + title.height, beside = false)
        } else {
            val cover = subcompose("cover") { CompletionCover(info, colors, arrival) }.first()
                .measure(coverSize(room.coerceIn(84.dp.roundToPx(), 112.dp.roundToPx())))
            val text = subcompose("title-beside") { CompletionTitle(info, colors, beside = true, reopened = actions.onAgain != null) }.first()
                .measure(Constraints(maxWidth = column.maxWidth - cover.width - least))
            CompletionHero(cover, text, maxOf(cover.height, text.height), beside = true)
        }
        val height = maxOf(screen, hero.height + tiles.height + leave.height + 2 * least)
        val over = height - screen
        layout(width, height) {
            val gap = (height - hero.height - tiles.height - leave.height) / 2
            if (hero.beside) {
                val left = (width - column.maxWidth) / 2
                hero.cover.placeRelative(left, (hero.height - hero.cover.height) / 2)
                hero.title.placeRelative(left + hero.cover.width + least, (hero.height - hero.title.height) / 2)
            } else {
                hero.cover.placeRelative((width - hero.cover.width) / 2, 0)
                hero.title.placeRelative((width - hero.title.width) / 2, hero.cover.height + underCover)
            }
            tiles.placeRelative((width - tiles.width) / 2, hero.height + gap)
            leave.placeRelativeWithLayer((width - leave.width) / 2, height - leave.height, zIndex = 1f) {
                translationY = -below().coerceIn(0, over) * held
            }
        }
    }
}

private class CompletionHero(val cover: Placeable, val title: Placeable, val height: Int, val beside: Boolean)

private val PageSide = 20.dp
private val PageTop = 24.dp
private val PageBottom = 12.dp

private fun coverSize(height: Int) = Constraints.fixed(height * 2 / 3, height)

@Composable
private fun CompletionCover(info: CompletionInfo, colors: ReaderColors, arrival: () -> Float) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .graphicsLayer {
                val left = 1f - arrival()
                scaleX = 1f - .14f * left
                scaleY = scaleX
                translationY = 36.dp.toPx() * left
            }
            .dropShadow(shape, Shadow(22.dp, colors.shadow, offset = DpOffset(0.dp, 8.dp), alpha = .28f))
            .clip(shape).background(colors.tile)
            .clearAndSetSemantics {},
    ) { BookCover(info.book, info.cover, titleSize = 16.sp, padding = 12.dp) }
}

@Composable
private fun CompletionTitle(info: CompletionInfo, colors: ReaderColors, beside: Boolean, reopened: Boolean) {
    val book = info.book
    val align = if (beside) TextAlign.Start else TextAlign.Center
    Column(horizontalAlignment = if (beside) Alignment.Start else Alignment.CenterHorizontally) {
        Text(
            book.title, color = colors.text, textAlign = align, maxLines = if (beside) 2 else 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineSmall.let { style ->
                style.copy(
                    fontFamily = info.family ?: style.fontFamily, fontWeight = FontWeight.SemiBold,
                    fontSize = if (beside) 21.sp else 25.sp, lineHeight = if (beside) 26.sp else 31.sp,
                )
            },
            modifier = Modifier.semantics { heading() },
        )
        listOfNotNull(book.author, book.series).filter(String::isNotBlank).takeIf { it.isNotEmpty() }?.let { lines ->
            Text(
                lines.joinToString(" · "), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = colors.secondaryText, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        // Whoever opens the book after a while sees at once why there is no text here.
        if (reopened) Text(
            stringResource(R.string.completion_finished), style = PanelHint.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold), color = colors.accent,
            textAlign = align, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** The way out, on paper of its own: when the page is longer than the screen, it passes underneath. */
@Composable
private fun CompletionLeave(info: CompletionInfo, actions: CompletionActions, colors: ReaderColors) {
    val focus = LocalFocusManager.current
    Column(
        Modifier.fillMaxWidth().drawBehind {
            val soft = 16.dp.toPx()
            val side = PageSide.toPx()
            val under = size.height + 200.dp.toPx()
            val solid = soft / (soft + under)
            drawRect(
                Brush.verticalGradient(0f to colors.background.copy(alpha = 0f), solid to colors.background, startY = -soft, endY = under),
                Offset(-side, -soft), Size(size.width + 2 * side, soft + under),
            )
        },
    ) {
        AnimatedVisibility(info.review.error, enter = FrogMotion.unfold(), exit = FrogMotion.fold()) {
            Text(
                stringResource(R.string.reading_log_save_failed), style = PanelHint, color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            )
        }
        val leave = @Composable { modifier: Modifier, quiet: Boolean, shape: Shape ->
            EndButton(if (quiet) colors.tile else colors.accent, if (quiet) colors.onChrome else colors.onAccent, shape, modifier, {
                focus.clearFocus()
                actions.onLeave()
            }) { style ->
                // It says "save" only while there is something new to save.
                Swapping(info.review.dirty, alignment = Alignment.Center) {
                    Text(stringResource(if (it) R.string.reading_log_reader_save_exit else R.string.reading_log_reader_exit), style = style)
                }
            }
        }
        val again = actions.onAgain
        if (again == null) leave(Modifier.fillMaxWidth(), false, RoundedCornerShape(PanelCorner))
        else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(PanelSeamGap)) {
            leave(Modifier.weight(1f).fillMaxHeight(), true, RoundedCornerShape(PanelCorner, PanelSeamCorner, PanelSeamCorner, PanelCorner))
            EndButton(colors.accent, colors.onAccent, RoundedCornerShape(PanelSeamCorner, PanelCorner, PanelCorner, PanelSeamCorner), Modifier.weight(1f).fillMaxHeight(), {
                focus.clearFocus()
                again()
            }) { style -> Text(stringResource(R.string.library_read_again), style = style) }
        }
    }
}

@Composable
private fun EndButton(color: Color, ink: Color, shape: Shape, modifier: Modifier, onClick: () -> Unit, content: @Composable (TextStyle) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.pressScale(source).heightIn(min = 54.dp).clip(shape).background(color)
            .clickable(source, ripple(color = ink), role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { content(PanelText.copy(fontSize = 16.sp, lineHeight = 21.sp, color = ink, textAlign = TextAlign.Center)) }
}
