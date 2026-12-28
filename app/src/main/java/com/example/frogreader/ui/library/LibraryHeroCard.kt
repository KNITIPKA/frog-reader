package com.example.frogreader.ui.library

import com.example.frogreader.ui.motion.Swap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.dockSurface

internal class LibraryHero(
    val key: String,
    /** The book a tap or a swipe up opens; null when the card leads somewhere else first. */
    val bookId: String?,
    val accent: Color?,
    val onDismiss: (() -> Unit)? = null,
    val content: @Composable () -> Unit,
)

internal fun heroDismissKey(book: Book): String =
    "${book.id}:${book.lastOpenedAtMillis ?: 0L}"

/** Moves a just-dismissed loose hero book to slot 0 without duplicating shelved books. */
internal fun promoteDismissedHeroFirst(
    entries: List<LibraryEntry>,
    dismissedHeroBookId: String?,
): List<LibraryEntry> {
    if (dismissedHeroBookId == null) return entries
    val idx = entries.indexOfFirst { it is LibraryEntry.BookEntry && it.book.id == dismissedHeroBookId }
    if (idx <= 0) return entries
    return buildList(entries.size) {
        add(entries[idx])
        entries.forEachIndexed { index, entry ->
            if (index != idx) add(entry)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeroCard(
    coverAccent: Color?,
    chapterTitle: String?,
    book: Book,
    coverFile: java.io.File?,
    onOpenBook: () -> Unit,
    onBrowseBundle: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val resume = !book.isMarkdownBundle || (book.lastOpenedAtMillis != null && book.fileName != null)
    val accent = coverAccent ?: scheme.primary
    val progress = animateFloatAsState(book.libraryProgressFraction, FrogMotion.fill(.001f), label = "heroProgress")
    val base = scheme.dockSurface
    val dark = base.luminance() < 0.5f
    val tint = animateColorAsState(lerp(base, accent, if (dark) 0.24f else 0.16f), FrogMotion.fade(), label = "coverTint")
    val press = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(22.dp)
    val coverShape = RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val largeText = LocalDensity.current.fontScale > 1.3f
    val neutralPctInk = lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.68f)
    val pctColor = lerp(neutralPctInk, accent, 0.22f)
    val subtitleColor = lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.35f)

    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 78.dp)
            .clip(shape)
            .background(base)
            .drawBehind {
                val width = size.width * progress.value.coerceIn(0f, 1f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(tint.value, Offset(left, 0f), Size(width, size.height))
            }
            .tileClick(press, onClick = if (resume) onOpenBook else onBrowseBundle, onLongClick = onMenu),
    ) {
        Row(
            // The dock draws the card's frame, so what gives way is the content in it.
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(press)
                .padding(start = 12.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp, 60.dp)
                    .then(coverPlace(book.id, 7.dp))
                    .shadow(
                        elevation = 3.dp,
                        shape = coverShape,
                        ambientColor = Color.Black.copy(alpha = 0.24f),
                        spotColor = Color.Black.copy(alpha = 0.30f),
                    )
                    .clip(coverShape)
                    .drawWithContent {
                        drawContent()
                        if (!book.isMarkdownBundle) {
                            drawRect(
                                Brush.horizontalGradient(
                                    0.00f to Color.Black.copy(alpha = 0.16f),
                                    0.05f to Color.Transparent,
                                    0.07f to Color.White.copy(alpha = 0.22f),
                                    0.09f to Color.Black.copy(alpha = 0.16f),
                                    0.14f to Color.Transparent,
                                ),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                BookCover(book, coverFile, 0.sp, 2.dp, mini = true)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = book.title,
                    fontSize = 17.sp,
                    letterSpacing = (-0.3).sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val line = if (book.libraryReadPercent == 100) {
                    stringResource(R.string.stats_books_finished)
                } else if (chapterTitle != null) {
                    chapterTitle
                } else if (book.isMarkdownBundle && resume) {
                    vaultFacts(book)
                } else if (book.isMarkdownBundle || book.libraryReadPercent == 0) {
                    book.author.orEmpty().ifBlank { stringResource(R.string.library_start_reading) }
                } else {
                    chapterLine(book)
                }
                // The chapter is read from the book's file, and may arrive a moment after the card.
                Swap(line, alignment = Alignment.CenterStart) {
                    Text(
                        text = it,
                        fontSize = 12.5.sp,
                        letterSpacing = 0.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!book.isMarkdownBundle) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontSize = if (largeText) 20.sp else 26.sp,
                                    fontWeight = FontWeight(760),
                                    letterSpacing = (-1.1).sp,
                                    fontFeatureSettings = "tnum",
                                    color = pctColor,
                                ),
                            ) {
                                append(book.libraryReadPercent.toString())
                            }
                            withStyle(
                                SpanStyle(
                                    fontSize = if (largeText) 12.sp else 14.sp,
                                    fontWeight = FontWeight(580),
                                    letterSpacing = (-0.2).sp,
                                    color = pctColor,
                                ),
                            ) {
                                append("\u200A%")
                            }
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
