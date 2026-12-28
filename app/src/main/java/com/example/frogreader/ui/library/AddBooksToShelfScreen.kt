package com.example.frogreader.ui.library

import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface

/**
 * Pick books to put on a shelf.
 *
 * A page over the library rather than a route, exactly as ScanFolderScreen is: it
 * is a detour off the library that ends by handing an answer back, and giving
 * it a nav destination would put it in the back stack of a screen it is
 * conceptually part of.
 *
 * [candidates] is everything not already on this shelf — a book belongs to at
 * most one shelf, so picking one here quietly moves it out of the shelf it was
 * in, and the row says so.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddBooksToShelfScreen(
    shelfName: String,
    candidates: List<Book>,
    shelfNameOf: (Book) -> String?,
    coverOf: (Book) -> java.io.File?,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    // The books change folders at once, while this page is still going away: it leaves as it was.
    var done by remember { mutableStateOf(false) }
    val held = remember { arrayOf(candidates to shelfNameOf) }
    if (!done) held[0] = candidates to shelfNameOf
    val (candidates, shelfNameOf) = held[0]

    var query by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }

    val shown = remember(candidates, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            candidates
        } else {
            candidates.filter {
                it.title.contains(needle, ignoreCase = true) ||
                    it.author?.contains(needle, ignoreCase = true) == true
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        PickerPage(
            title = stringResource(R.string.shelf_add_books),
            subtitle = shelfName,
            query = query,
            onQueryChange = { query = it },
            searchHint = stringResource(R.string.shelf_add_books_search),
            onClose = onDismiss,
        ) {
            val list = rememberLazyListState()
            val lastQuery = remember { arrayOf(query) }
            if (lastQuery[0] != query) {
                lastQuery[0] = query
                SideEffect { list.requestScrollToItem(0) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 14.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(shown, key = { _, book -> book.id }, contentType = { _, _ -> 0 }) { index, book ->
                        CandidateRow(
                            book = book,
                            coverFile = coverOf(book),
                            inShelf = shelfNameOf(book),
                            selected = book.id in picked,
                            shape = sheetRowShape(index == 0, index == shown.lastIndex),
                            onToggle = {
                                haptics.tick()
                                if (!picked.remove(book.id)) picked += book.id
                            },
                            modifier = moving(),
                        )
                    }
                }
                val nothing = when {
                    candidates.isEmpty() -> R.string.shelf_add_books_empty
                    shown.isEmpty() -> R.string.library_search_empty
                    else -> null
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = nothing != null,
                    modifier = Modifier.align(Alignment.Center),
                    enter = fadeIn(FrogMotion.fadeAlpha),
                    exit = fadeOut(FrogMotion.fadeAlpha),
                ) {
                    Text(
                        text = rememberLast(nothing)?.let { stringResource(it) }.orEmpty(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            }
        }
        ScreenDock(DockSpec(listOf(DockItem(
            key = "shelf:add", icon = frogIcon(if (picked.isEmpty()) R.drawable.ic_fr_plus else R.drawable.ic_fr_check),
            label = if (picked.isEmpty()) stringResource(R.string.shelf_add_books_none)
                else stringResource(R.string.shelf_add_books_count, picked.size),
            tone = DockTone.SAVE, enabled = picked.isNotEmpty(),
        ) {
            if (!done) {
                done = true
                onConfirm(picked.toList())
            }
        })))
    }
}

@Composable
private fun CandidateRow(
    book: Book,
    coverFile: java.io.File?,
    inShelf: String?,
    selected: Boolean,
    shape: Shape,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(press, 2.dp)
            .clip(shape)
            .background(scheme.cardSurface)
            .clickable(press, LocalIndication.current, onClick = onToggle)
            .padding(start = 11.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 56.dp)
                .clip(RoundedCornerShape(7.dp)),
        ) {
            BookCover(book = book, coverFile = coverFile, titleSize = 7.sp, padding = 5.dp)
        }

        Column(modifier = Modifier.weight(1f)) {
            TileTitle(text = book.title, fontSize = 15.sp)
            book.author?.let { author ->
                Spacer(Modifier.height(2.dp))
                TileSubtitle(text = author, fontSize = 13.sp)
            }
            // A book lives on one shelf at a time, so say which one it is about
            // to leave rather than silently moving it.
            if (inShelf != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.shelf_add_books_moves_from, inShelf),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(2.dp))
        SelectionCheck(selected = selected)
    }
}
