package com.example.frogreader.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.model.ProfileSearchCategory
import com.example.frogreader.data.search.BookmarkSearchHit
import com.example.frogreader.data.search.QuoteSearchHit
import com.example.frogreader.data.search.ReadingLogSearchHit
import com.example.frogreader.data.search.ReadingQueueSearchHit
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.ProfileSearchCategoryPalette
import com.example.frogreader.ui.theme.ProfileSearchColors
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.texturedBackground

private const val COLLAPSED_PREVIEW_LIMIT = 2

private enum class SearchAnswer { PROMPT, HIDDEN, NOTHING, RESULTS }

@Composable
fun ProfileSearchScreen(
    searchCorner: Dp,
    onBack: () -> Unit,
    onOpenQuote: (QuoteSearchHit) -> Unit,
    onOpenBookmark: (BookmarkSearchHit) -> Unit,
    onOpenReadingQueue: (ReadingQueueSearchHit) -> Unit,
    onOpenReadingLog: (ReadingLogSearchHit) -> Unit,
    viewModel: ProfileSearchViewModel = viewModel(factory = ProfileSearchViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = state.isCategoryOrderExpanded) {
        viewModel.dismissCategoryOrderCard()
    }

    ProfileSearchContent(
        state = state,
        searchCorner = searchCorner,
        autoFocusSearch = true,
        onBack = onBack,
        onQueryChange = viewModel::setQuery,
        onClearQuery = viewModel::clearQuery,
        onToggleCategoryOrder = viewModel::toggleCategoryOrderCard,
        onDismissCategoryOrder = viewModel::dismissCategoryOrderCard,
        onToggleCategoryVisibility = viewModel::toggleCategoryVisibility,
        onMoveCategory = { from, to -> viewModel.moveCategory(from, to) },
        onToggleCategoryExpanded = viewModel::toggleCategoryExpanded,
        onOpenQuote = onOpenQuote,
        onOpenBookmark = onOpenBookmark,
        onOpenReadingQueue = onOpenReadingQueue,
        onOpenReadingLog = onOpenReadingLog,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileSearchContent(
    state: ProfileSearchUiState,
    searchCorner: Dp = 14.dp,
    autoFocusSearch: Boolean = false,
    onBack: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onClearQuery: () -> Unit = {},
    onToggleCategoryOrder: () -> Unit = {},
    onDismissCategoryOrder: () -> Unit = {},
    onToggleCategoryVisibility: (ProfileSearchCategory) -> Unit = {},
    onMoveCategory: (Int, Int) -> Unit = { _, _ -> },
    onToggleCategoryExpanded: (ProfileSearchCategory) -> Unit = {},
    onOpenQuote: (QuoteSearchHit) -> Unit = {},
    onOpenBookmark: (BookmarkSearchHit) -> Unit = {},
    onOpenReadingQueue: (ReadingQueueSearchHit) -> Unit = {},
    onOpenReadingLog: (ReadingLogSearchHit) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val searchColors = LocalFrogColors.current.profileSearch
    val topSystemPadding = WindowInsets.systemBarsIgnoringVisibility
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        .asPaddingValues()

    Column(
        modifier = modifier
            .fillMaxSize()
            .texturedBackground(scheme.surface)
            .padding(topSystemPadding),
    ) {
        ProfileSearchTopBar(
            searchCorner = searchCorner,
            query = state.query,
            searchColors = searchColors,
            autoFocus = autoFocusSearch,
            onBack = onBack,
            onQueryChange = onQueryChange,
            onClear = onClearQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        )

        val hasQuery = state.query.isNotBlank()
        val isSearching = hasQuery && state.results.query != state.query
        val visibleNonEmptyCategories = remember(state.categoryOrder, state.hiddenCategories, state.results) {
            state.categoryOrder.filter { category ->
                category !in state.hiddenCategories && state.results.countFor(category) > 0
            }
        }

        val answer = when {
            !hasQuery -> SearchAnswer.PROMPT
            state.allCategoriesHidden -> SearchAnswer.HIDDEN
            visibleNonEmptyCategories.isNotEmpty() -> SearchAnswer.RESULTS
            isSearching -> null
            else -> SearchAnswer.NOTHING
        }
        // Between two letters the page keeps what it says until the new answer is there, instead of blinking empty.
        val shownAnswer = rememberLast(answer)
        val moving = rememberMoving(listOf(shownAnswer, visibleNonEmptyCategories, state.results, state.expandedCategories))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 28.dp,
            ),
        ) {
            item(key = "toolbar", contentType = "toolbar") {
                ProfileSearchToolbarRow(
                    hasQuery = hasQuery,
                    visibleCount = state.visibleResultCount,
                    isCategoryOrderExpanded = state.isCategoryOrderExpanded,
                    onToggleCategoryOrder = onToggleCategoryOrder,
                )
            }

            item(key = "category_order_panel", contentType = "category_order") {
                Unfolding(Unit.takeIf { state.isCategoryOrderExpanded }) {
                    Box(Modifier.padding(top = 16.dp)) {
                        CategoryOrderCard(
                            categoryOrder = state.categoryOrder,
                            hiddenCategories = state.hiddenCategories,
                            searchColors = searchColors,
                            onToggleVisibility = onToggleCategoryVisibility,
                            onMoveCategory = onMoveCategory,
                            onDone = onDismissCategoryOrder,
                        )
                    }
                }
            }

            when (shownAnswer) {
                SearchAnswer.PROMPT -> {
                    item(key = "empty_prompt", contentType = "status_placeholder") {
                        ProfileSearchStatusPlaceholder(
                            modifier = itemMotion(moving),
                            icon = frogIcon(R.drawable.ic_fr_search),
                            title = stringResource(R.string.profile_search_empty_prompt_title),
                            subtitle = stringResource(R.string.profile_search_empty_prompt_subtitle),
                        )
                    }
                }
                SearchAnswer.HIDDEN -> {
                    item(key = "all_hidden", contentType = "status_placeholder") {
                        ProfileSearchStatusPlaceholder(
                            modifier = itemMotion(moving),
                            icon = frogIcon(R.drawable.ic_fr_eye_off),
                            title = stringResource(R.string.profile_search_all_hidden_title),
                            subtitle = stringResource(R.string.profile_search_all_hidden_subtitle),
                        )
                    }
                }
                SearchAnswer.NOTHING -> {
                    item(key = "no_results", contentType = "status_placeholder") {
                        ProfileSearchStatusPlaceholder(
                            modifier = itemMotion(moving),
                            icon = frogIcon(R.drawable.ic_fr_search),
                            title = stringResource(R.string.profile_search_no_results_title, state.query.trim()),
                            subtitle = stringResource(R.string.profile_search_no_results_subtitle),
                        )
                    }
                }
                else -> {
                    visibleNonEmptyCategories.forEach { category ->
                        profileSearchCategorySection(
                            category = category,
                            query = state.results.query.ifBlank { state.query },
                            results = state.results,
                            expanded = category in state.expandedCategories,
                            moving = moving,
                            palette = searchColors.paletteFor(category),
                            onToggleExpand = { onToggleCategoryExpanded(category) },
                            onOpenQuote = onOpenQuote,
                            onOpenBookmark = onOpenBookmark,
                            onOpenReadingQueue = onOpenReadingQueue,
                            onOpenReadingLog = onOpenReadingLog,
                        )
                    }
                }
            }

            item(key = "nav_spacer", contentType = "nav_spacer") {
                Spacer(Modifier.height(16.dp).navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun ProfileSearchTopBar(
    searchCorner: Dp,
    query: String,
    searchColors: ProfileSearchColors,
    autoFocus: Boolean,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    if (autoFocus) {
        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(searchCorner),
        color = searchColors.searchBarContainer,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_arrow_left),
                    contentDescription = stringResource(R.string.profile_search_back),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.profile_search_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = scheme.onSurface,
                        textDirection = TextDirection.Content,
                    ),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }

            Popping(query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = frogIcon(R.drawable.ic_fr_x),
                        contentDescription = stringResource(R.string.profile_search_clear),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (query.isEmpty()) Spacer(Modifier.width(10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileSearchToolbarRow(
    hasQuery: Boolean,
    visibleCount: Int,
    isCategoryOrderExpanded: Boolean,
    onToggleCategoryOrder: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Swapping(if (hasQuery) pluralStringResource(R.plurals.profile_search_results_count, visibleCount, visibleCount) else "") {
            Text(
                text = it,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }

        val fill by animateColorAsState(if (isCategoryOrderExpanded) scheme.highlightSurface else scheme.cardSurface,
            FrogMotion.fade(), label = "order fill")
        val ink by animateColorAsState(if (isCategoryOrderExpanded) scheme.onHighlightSurface else scheme.onSurface, FrogMotion.fade(), label = "order ink")
        PressSurface(
            onClick = onToggleCategoryOrder,
            shape = CircleShape,
            color = fill,
            contentColor = ink,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_arrow_up_down),
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = stringResource(R.string.profile_search_category_order_button),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private val CategoryCardCornerRadius = 22.dp

private fun LazyListScope.profileSearchCategorySection(
    category: ProfileSearchCategory,
    query: String,
    results: com.example.frogreader.data.search.ProfileSearchResults,
    expanded: Boolean,
    moving: Boolean,
    palette: ProfileSearchCategoryPalette,
    onToggleExpand: () -> Unit,
    onOpenQuote: (QuoteSearchHit) -> Unit,
    onOpenBookmark: (BookmarkSearchHit) -> Unit,
    onOpenReadingQueue: (ReadingQueueSearchHit) -> Unit,
    onOpenReadingLog: (ReadingLogSearchHit) -> Unit,
) {
    val totalCount = results.countFor(category)
    if (totalCount == 0) return
    val hasFooter = totalCount > COLLAPSED_PREVIEW_LIMIT

    item(key = "section_header_${category.name}", contentType = "category_header") {
        Row(
            modifier = itemMotion(moving)
                .fillMaxWidth()
                .padding(start = 2.dp, end = 2.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = categoryHeaderIcon(category),
                contentDescription = null,
                tint = palette.headerInk,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = categoryDisplayName(category),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.headerInk,
                modifier = Modifier.weight(1f),
            )
            Swapping(totalCount) {
                Text(
                    text = it.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.headerInk,
                )
            }
        }
    }

    when (category) {
        ProfileSearchCategory.QUOTES -> {
            val shown = if (expanded) results.quotes else results.quotes.take(COLLAPSED_PREVIEW_LIMIT)
            itemsIndexed(
                items = shown,
                key = { _, hit -> "quote_${hit.quoteId}" },
                contentType = { _, _ -> "quote_hit" },
            ) { index, hit ->
                CategoryCardSlice(
                    modifier = itemMotion(moving),
                    isFirst = index == 0,
                    isLast = index == shown.lastIndex && !hasFooter,
                    palette = palette,
                    showTopDivider = index > 0,
                    insetDivider = true,
                ) {
                    QuoteResultRow(
                        hit = hit,
                        query = query,
                        palette = palette,
                        onClick = { onOpenQuote(hit) },
                    )
                }
            }
        }
        ProfileSearchCategory.BOOKMARKS -> {
            val shown = if (expanded) results.bookmarks else results.bookmarks.take(COLLAPSED_PREVIEW_LIMIT)
            itemsIndexed(
                items = shown,
                key = { _, hit -> "bookmark_${hit.bookmarkId}" },
                contentType = { _, _ -> "bookmark_hit" },
            ) { index, hit ->
                CategoryCardSlice(
                    modifier = itemMotion(moving),
                    isFirst = index == 0,
                    isLast = index == shown.lastIndex && !hasFooter,
                    palette = palette,
                    showTopDivider = index > 0,
                    insetDivider = true,
                ) {
                    BookmarkResultRow(
                        hit = hit,
                        palette = palette,
                        onClick = { onOpenBookmark(hit) },
                    )
                }
            }
        }
        ProfileSearchCategory.READING_QUEUE -> {
            val shown = if (expanded) results.readingQueue else results.readingQueue.take(COLLAPSED_PREVIEW_LIMIT)
            itemsIndexed(
                items = shown,
                key = { _, hit -> "queue_${hit.entryId}" },
                contentType = { _, _ -> "queue_hit" },
            ) { index, hit ->
                CategoryCardSlice(
                    modifier = itemMotion(moving),
                    isFirst = index == 0,
                    isLast = index == shown.lastIndex && !hasFooter,
                    palette = palette,
                    showTopDivider = index > 0,
                    insetDivider = true,
                ) {
                    ReadingQueueResultRow(
                        hit = hit,
                        palette = palette,
                        onClick = { onOpenReadingQueue(hit) },
                    )
                }
            }
        }
        ProfileSearchCategory.READING_LOG -> {
            val shown = if (expanded) results.readingLog else results.readingLog.take(COLLAPSED_PREVIEW_LIMIT)
            itemsIndexed(
                items = shown,
                key = { _, hit -> "log_${hit.entryId}" },
                contentType = { _, _ -> "log_hit" },
            ) { index, hit ->
                CategoryCardSlice(
                    modifier = itemMotion(moving),
                    isFirst = index == 0,
                    isLast = index == shown.lastIndex && !hasFooter,
                    palette = palette,
                    showTopDivider = index > 0,
                    insetDivider = true,
                ) {
                    ReadingLogResultRow(
                        hit = hit,
                        palette = palette,
                        onClick = { onOpenReadingLog(hit) },
                    )
                }
            }
        }
    }

    if (hasFooter) {
        val remaining = totalCount - COLLAPSED_PREVIEW_LIMIT
        item(key = "section_footer_${category.name}", contentType = "category_footer") {
            CategoryCardSlice(
                modifier = itemMotion(moving),
                isFirst = false,
                isLast = true,
                palette = palette,
                showTopDivider = true,
                insetDivider = false,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clickable(role = Role.Button, onClick = onToggleExpand)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Swapping(if (expanded) stringResource(R.string.profile_search_show_less) else showMoreLabel(category, remaining)) {
                        Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = palette.accentInk)
                    }
                }
            }
        }
    }
}

/**
 * Renders one virtualized slice of a grouped category card with continuous outer borders
 * and rounded top/bottom caps so expanded results stay virtualized in the parent [LazyColumn].
 */
@Composable
private fun CategoryCardSlice(
    modifier: Modifier,
    isFirst: Boolean,
    isLast: Boolean,
    palette: ProfileSearchCategoryPalette,
    showTopDivider: Boolean,
    insetDivider: Boolean,
    content: @Composable () -> Unit,
) {
    val shape = remember(isFirst, isLast) {
        when {
            isFirst && isLast -> RoundedCornerShape(CategoryCardCornerRadius)
            isFirst -> RoundedCornerShape(topStart = CategoryCardCornerRadius, topEnd = CategoryCardCornerRadius)
            isLast -> RoundedCornerShape(bottomStart = CategoryCardCornerRadius, bottomEnd = CategoryCardCornerRadius)
            else -> RectangleShape
        }
    }
    val borderColor = palette.cardBorder
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardContainer)
            .drawWithCache {
                val strokePx = 1.dp.toPx()
                val half = strokePx / 2f
                val w = size.width
                val h = size.height
                val maxRadius = if (isFirst && isLast) {
                    ((minOf(w, h) - strokePx) / 2f).coerceAtLeast(0f)
                } else {
                    minOf((w - strokePx) / 2f, h - half).coerceAtLeast(0f)
                }
                val radius = (CategoryCardCornerRadius.toPx() - half).coerceIn(0f, maxRadius)
                val stroke = Stroke(width = strokePx)
                val openBorderPath = when {
                    isFirst && isLast -> null
                    isFirst -> Path().apply {
                        moveTo(half, h)
                        lineTo(half, half + radius)
                        arcTo(Rect(half, half, half + 2f * radius, half + 2f * radius), 180f, 90f, false)
                        lineTo(w - half - radius, half)
                        arcTo(Rect(w - half - 2f * radius, half, w - half, half + 2f * radius), 270f, 90f, false)
                        lineTo(w - half, h)
                    }
                    isLast -> Path().apply {
                        moveTo(half, 0f)
                        lineTo(half, h - half - radius)
                        arcTo(Rect(half, h - half - 2f * radius, half + 2f * radius, h - half), 180f, -90f, false)
                        lineTo(w - half - radius, h - half)
                        arcTo(Rect(w - half - 2f * radius, h - half - 2f * radius, w - half, h - half), 90f, -90f, false)
                        lineTo(w - half, 0f)
                    }
                    else -> null
                }
                onDrawWithContent {
                    drawContent()
                    if (w <= strokePx || h <= strokePx) return@onDrawWithContent
                    when {
                        isFirst && isLast -> drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(half, half),
                            size = Size((w - strokePx).coerceAtLeast(0f), (h - strokePx).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius(radius, radius),
                            style = stroke,
                        )
                        openBorderPath != null -> drawPath(openBorderPath, color = borderColor, style = stroke)
                        else -> {
                            drawLine(borderColor, Offset(half, 0f), Offset(half, h), strokePx)
                            drawLine(borderColor, Offset(w - half, 0f), Offset(w - half, h), strokePx)
                        }
                    }
                }
            },
    ) {
        if (showTopDivider) {
            CategoryCardDivider(palette.cardDivider, inset = insetDivider)
        }
        content()
    }
}

@Composable
private fun CategoryCardDivider(
    color: Color,
    inset: Boolean,
) {
    HorizontalDivider(
        modifier = if (inset) Modifier.padding(horizontal = 16.dp) else Modifier,
        thickness = 1.dp,
        color = color,
    )
}

@Composable
private fun ProfileSearchStatusPlaceholder(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(38.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun categoryDisplayName(category: ProfileSearchCategory): String = stringResource(
    when (category) {
        ProfileSearchCategory.QUOTES -> R.string.profile_search_category_quotes
        ProfileSearchCategory.BOOKMARKS -> R.string.profile_search_category_bookmarks
        ProfileSearchCategory.READING_QUEUE -> R.string.profile_search_category_reading_queue
        ProfileSearchCategory.READING_LOG -> R.string.profile_search_category_reading_log
    },
)

@Composable
internal fun categoryHeaderIcon(category: ProfileSearchCategory): ImageVector = when (category) {
    ProfileSearchCategory.QUOTES -> frogIcon(R.drawable.ic_fr_quote)
    ProfileSearchCategory.BOOKMARKS -> frogIcon(R.drawable.ic_fr_bookmark)
    ProfileSearchCategory.READING_QUEUE -> frogIcon(R.drawable.ic_fr_list_start)
    ProfileSearchCategory.READING_LOG -> frogIcon(R.drawable.ic_fr_notebook_text)
}

@Composable
private fun showMoreLabel(category: ProfileSearchCategory, count: Int): String = pluralStringResource(
    when (category) {
        ProfileSearchCategory.QUOTES -> R.plurals.profile_search_more_quotes
        ProfileSearchCategory.BOOKMARKS -> R.plurals.profile_search_more_bookmarks
        ProfileSearchCategory.READING_QUEUE -> R.plurals.profile_search_more_queue
        ProfileSearchCategory.READING_LOG -> R.plurals.profile_search_more_log
    },
    count,
    count,
)
