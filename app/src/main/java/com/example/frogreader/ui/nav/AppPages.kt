package com.example.frogreader.ui.nav

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.LocalOwnersProvider
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.get
import androidx.navigation.toRoute
import com.example.frogreader.ui.motion.UnderPageVeil
import com.example.frogreader.ui.reader.BookArrival
import com.example.frogreader.ui.reader.BookPull
import com.example.frogreader.ui.reader.LocalBookArrival
import kotlin.coroutines.cancellation.CancellationException

/** What a page may know about its own arrival and departure. */
internal class PageScope(private val page: StagePage<NavBackStackEntry>) {
    /** For the text of a book: it steps back while the book closes. */
    val closingMotion: Modifier = Modifier.graphicsLayer {
        val scale = page.closingScale
        scaleX = scale
        scaleY = scale
    }
}

/** The screens of the app, by route. */
internal class AppPagesBuilder {
    class Page(
        val register: NavGraphBuilder.() -> Unit,
        val matches: (NavDestination) -> Boolean,
        val content: @Composable PageScope.(NavBackStackEntry) -> Unit,
    )

    val pages = mutableListOf<Page>()

    inline fun <reified T : Any> page(noinline content: @Composable PageScope.(NavBackStackEntry) -> Unit) {
        pages += Page({ composable<T> { } }, { it.hasRoute<T>() }, content)
    }
}

/**
 * Shows the last page of the navigation history and moves between pages as [PageStage] describes.
 *
 * It stands in for the library's `NavHost`, whose back gesture asks "forward or back?" anew in every frame:
 * a finger that let go within a frame or two got the forward answer, and the page left in the wrong direction.
 * The history, saved state and view models of the pages remain the library's.
 */
@Composable
internal fun AppPages(
    navController: NavHostController,
    startDestination: Any,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    builder: AppPagesBuilder.() -> Unit,
) {
    val screens = remember(builder) { AppPagesBuilder().apply(builder).pages }
    val graph = remember(navController, startDestination, screens.size) {
        navController.createGraph(startDestination) { screens.forEach { it.register(this) } }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    navController.setViewModelStore(checkNotNull(LocalViewModelStoreOwner.current).viewModelStore)
    navController.graph = graph
    DisposableEffect(lifecycleOwner) {
        navController.setLifecycleOwner(lifecycleOwner)
        onDispose { }
    }

    val navigator = remember(navController) { navController.navigatorProvider[ComposeNavigator::class] }
    val stack by navigator.backStack.collectAsState()
    val scope = rememberCoroutineScope()
    val opening = LocalBookOpening.current
    val stage = remember(navigator) {
        PageStage<NavBackStackEntry>(
            scope = scope,
            keyOf = { it.id },
            isReader = { it.destination.hasRoute<ReaderRoute>() },
            isAlive = { it.lifecycle.currentState != Lifecycle.State.DESTROYED },
            originOf = { entry -> entry.toRoute<ReaderRoute>().takeIf { it == ReaderRoute(it.bookId) }?.let { opening?.originFor(it.bookId) } },
            aimOf = { book, below ->
                opening?.aimFor(book.toRoute<ReaderRoute>().bookId, library = below.destination.hasRoute<LibraryRoute>())
            },
            landingOf = { book, below ->
                val id = book.toRoute<ReaderRoute>().bookId
                opening?.landingFor(id, library = below.destination.hasRoute<LibraryRoute>())
            },
        ).also { it.show(navigator.backStack.value, animate = false) }
    }
    val moves by rememberUpdatedState(animate)
    DisposableEffect(stage, opening) {
        opening?.stage = stage
        onDispose { if (opening?.stage === stage) opening.stage = null }
    }
    LaunchedEffect(stage) { navigator.backStack.collect { stage.show(it, moves) } }

    fun arrived() {
        navController.visibleEntries.value
            .filter { it.destination is ComposeNavigator.Destination }
            .forEach(navigator::onTransitionComplete)
    }
    // Only now may the pages that have left be destroyed, and the one in front become active.
    LaunchedEffect(stage.settled, stack) {
        if (stage.settled && stage.front?.key == stack.lastOrNull()?.id) arrived()
    }
    DisposableEffect(navigator) { onDispose { arrived() } }

    PredictiveBackHandler(enabled = stack.size > 1) { gesture ->
        try {
            var held = false
            gesture.collect { event ->
                if (!held) {
                    val history = navigator.backStack.value
                    if (history.size < 2) return@collect
                    held = true
                    history.takeLast(2).forEach(navigator::prepareForTransition)
                    stage.hold(history[history.size - 2])
                }
                stage.drag(event.progress, event.frameTimeMillis)
            }
            if (!navController.popBackStack()) stage.release()
        } catch (cancelled: CancellationException) {
            stage.release()
            throw cancelled
        }
    }

    val pull = remember(stage, navController) {
        object : BookPull {
            override fun expect() {
                val history = navigator.backStack.value
                val below = history.getOrNull(history.size - 2)?.takeIf { it.destination.hasRoute<LibraryRoute>() } ?: return
                if (stage.front?.key == history.last().id) stage.prepare(below)
            }

            override fun forget() = stage.forget()

            override fun begin(): Boolean {
                val history = navigator.backStack.value
                if (history.size < 2 || !stage.settled || stage.front?.key != history.last().id) return false
                history.takeLast(2).forEach(navigator::prepareForTransition)
                stage.hold(history[history.size - 2])
                return true
            }

            override fun move(down: Float, height: Float) = stage.pull(down, height)

            override fun end(downwards: Float, height: Float, close: (() -> Unit)?) {
                stage.pulled(downwards, height)
                val book = navController.currentBackStackEntry?.id
                close?.invoke()
                if (navController.currentBackStackEntry?.id == book) stage.release()
            }
        }
    }

    val saved = rememberSaveableStateHolder()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier) {
        stage.pages.forEach { page ->
            key(page.key) {
                Box(Modifier.fillMaxSize().onStage(stage, page, rtl).ignoreTouch(page.leaving)) {
                    val pageScope = remember(page) { PageScope(page) }
                    val arrival = remember(page) { page.arrival(pull.takeIf { page.reader }) { stage.ink(page) } }
                    page.entry.LocalOwnersProvider(saved) {
                        CompositionLocalProvider(LocalBookArrival provides arrival) {
                            screens.first { it.matches(page.entry.destination) }.content(pageScope, page.entry)
                        }
                    }
                }
            }
        }
    }
}

/** New pages come from the side reading goes to: the right, or the left where [rtl]. */
internal fun <T> Modifier.onStage(stage: PageStage<T>, page: StagePage<T>, rtl: Boolean): Modifier {
    val origin = page.origin
    return if (origin != null) bookFlight(page, origin) else inPile(stage, page, rtl)
}

private fun <T> Modifier.inPile(stage: PageStage<T>, page: StagePage<T>, rtl: Boolean): Modifier = graphicsLayer {
    val veil = stage.veil(page)
    val reader = stage.readerAbove(page)?.takeIf { it.origin == null }
    val away = if (page.reader) 0f else 1f - page.covers
    translationX = size.width * (away - UnderShift * stage.covered(page)) * (if (rtl) -1 else 1)
    alpha = (if (page.reader) page.covers else 1f) * (1f - (reader?.covers ?: 0f))
    val scale = (if (page.reader) page.readerScale else 1f) * (reader?.behindReaderScale ?: 1f) * (1f - .04f * veil)
    scaleX = scale
    scaleY = scale
}.drawWithContent {
    val covered = stage.covered(page)
    // Behind a page that is all the way over it nothing can be seen, so nothing is drawn.
    if (covered < 1f) {
        drawContent()
        val dark = maxOf(covered, stage.veil(page))
        if (dark > 0f) drawRect(Color.Black, alpha = dark * UnderPageVeil)
    }
}

private fun StagePage<*>.arrival(pull: BookPull?, onShown: () -> Unit) = BookArrival(
    landed = { origin == null && covers == 1f },
    near = { origin?.held == true || origin != null && covers == 0f || covers > .9f },
    held = { origin?.held == true },
    shown = onShown,
    pull = pull,
)

/** A page on its way out does not answer: a hurried tap would open something from the past. */
internal fun Modifier.ignoreTouch(ignore: Boolean): Modifier = if (!ignore) this else pointerInput(Unit) {
    awaitEachGesture {
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
