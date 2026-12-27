package com.example.frogreader.ui.reader

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.isDark
import kotlinx.coroutines.flow.first

/** Hides/shows system bars with the chrome and keeps icon contrast correct. */
@Composable
internal fun SystemBarsEffect(
    theme: AppTheme,
    chromeVisible: Boolean,
    restoreTheme: AppTheme = theme,
    /** The status bar lies on black, whatever the theme. */
    blackTop: Boolean = false,
) {
    val activity = LocalActivity.current
    val exitTheme by rememberUpdatedState(restoreTheme)

    LaunchedEffect(theme, chromeVisible, blackTop) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !theme.isDark() && !blackTop
        controller.isAppearanceLightNavigationBars = !theme.isDark()
        // Transient-by-swipe, not BEHAVIOR_DEFAULT: under DEFAULT anything that
        // reveals the bars leaves them up for good, and immersion measurably
        // lasted about three seconds before some system event ended it.
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (!chromeVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            // Reset the BEHAVIOUR first, and not just the visibility. Left in
            // BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE, the status bar comes back
            // as a TRANSIENT bar — which Android draws with its own translucent
            // dark scrim — and only loses it once the system settles the bar
            // into a normal one. That was the dark band flashing across the top
            // of the library for a tenth of a second after closing a book.
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = !exitTheme.isDark()
            controller.isAppearanceLightNavigationBars = !exitTheme.isDark()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderTopBar(
    visible: Boolean,
    title: String,
    author: String?,
    colors: ReaderColors,
    chromeStyle: ReaderChromeStyle,
    searchVisible: Boolean,
    searchInput: TextFieldValue,
    onSearchInputChange: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
    panelFraction: () -> Float = { 0f },
    chromeMorph: State<Float> = rememberReaderChromeFloatingProgress(chromeStyle),
) {
    val layoutDirection = LocalLayoutDirection.current
    val safePadding = WindowInsets.systemBarsIgnoringVisibility.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
    ).asPaddingValues()
    val safeStart = safePadding.calculateStartPadding(layoutDirection)
    val safeEnd = safePadding.calculateEndPadding(layoutDirection)
    val safeTop = safePadding.calculateTopPadding()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val hasSearchQuery = searchInput.text.isNotEmpty()
    val headerAlpha by animateFloatAsState(
        targetValue = if (searchVisible) 0f else 1f,
        animationSpec = FrogMotion.fade(),
        label = "readerHeaderAlpha",
    )

    AnimatedVisibility(
        visible = visible || searchVisible,
        modifier = modifier,
        enter = slideInVertically(FrogMotion.moveOffset) { -it },
        exit = slideOutVertically(FrogMotion.moveOffset) { -it },
    ) {
        val floatingProgress = chromeMorph.value.coerceIn(0f, 1f)
        // Stays when the bar itself makes way for a panel: the clock is still there.
        Spacer(readerBarFade().fillMaxWidth().height(safeTop + 14.dp).drawBehind {
            drawPageEdge(colors.background, top = true, safeTop.toPx(), 14.dp.toPx())
        })
        ReaderBarSurface(
            colors = colors,
            chromeStyle = chromeStyle,
            topBar = true,
            floatingProgress = floatingProgress,
            modifier = readerBarFade()
                .graphicsLayer {
                    // Ignore drawer pull when searching so the field stays put.
                    translationY = if (searchVisible) 0f else -panelFraction() * size.height * 1.25f
                }
                .padding(
                    start = lerp(0.dp, safeStart + 8.dp, floatingProgress),
                    end = lerp(0.dp, safeEnd + 8.dp, floatingProgress),
                    // The status bar already leaves room above a floating bar; without one it keeps its distance.
                    top = lerp(0.dp, safeTop.coerceAtLeast(8.dp), floatingProgress),
                    bottom = lerp(0.dp, 8.dp, floatingProgress),
                )
                .fillMaxWidth(),
        ) {
            // The book header always measures the bar. Search fills that exact
            // space, including wrapped metadata, without changing its height.
            Box(
                modifier = Modifier.padding(
                    start = lerp(safeStart, 0.dp, floatingProgress),
                    end = lerp(safeEnd, 0.dp, floatingProgress),
                    top = lerp(safeTop + 2.dp, 0.dp, floatingProgress),
                ),
            ) {
                ReaderBookHeader(
                    title, author, colors, onBack, onSearch, chromeStyle,
                    enabled = !searchVisible,
                    floatingProgress = floatingProgress,
                    largestTitleSp = 15,
                    modifier = Modifier
                        .graphicsLayer { alpha = headerAlpha }
                        .then(if (searchVisible) Modifier.clearAndSetSemantics {} else Modifier),
                )
                AnimatedVisibility(
                    visible = searchVisible,
                    modifier = Modifier.matchParentSize(),
                    enter = fadeIn(FrogMotion.takeOver),
                    exit = fadeOut(FrogMotion.makeWay),
                ) {
                    LaunchedEffect(searchVisible) {
                        if (searchVisible) {
                            focusRequester.requestFocus()
                            keyboard?.show()
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                            .padding(2.dp),
                    ) {
                        ReaderChromeButton(
                            icon = frogIcon(R.drawable.ic_fr_arrow_left),
                            contentDescription = stringResource(R.string.reader_back),
                            colors = colors,
                            onClick = {
                                keyboard?.hide()
                                onCloseSearch()
                            },
                        )
                        Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            if (!hasSearchQuery) {
                                Text(
                                    text = stringResource(R.string.reader_search_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onChromeVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchInput,
                                onValueChange = onSearchInputChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onChrome),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                        ReaderChromeButton(
                            icon = frogIcon(if (hasSearchQuery) R.drawable.ic_fr_x else R.drawable.ic_fr_search),
                            contentDescription = stringResource(
                                if (hasSearchQuery) R.string.reader_search_clear else R.string.reader_search,
                            ),
                            colors = colors,
                            onClick = {
                                if (hasSearchQuery) onSearchInputChange(TextFieldValue())
                                focusRequester.requestFocus()
                                keyboard?.show()
                            },
                        )
                    }
                }
            }
        }
    }
}
