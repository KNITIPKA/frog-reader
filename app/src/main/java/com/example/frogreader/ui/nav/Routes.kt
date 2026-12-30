package com.example.frogreader.ui.nav

import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

@Serializable
data object ProfileRoute

@Serializable
data object ProfileSearchRoute

@Serializable
// Stable serialized names preserve navigation state from before the UI rename.
@SerialName("com.example.frogreader.ui.nav.QuotesBookmarksRoute")
data object QuotesAndBookmarksRoute

@Serializable
@SerialName("com.example.frogreader.ui.nav.ReadingListRoute")
data object ReadingQueueRoute

@Serializable
@SerialName("com.example.frogreader.ui.nav.ReadingHistoryRoute")
data object ReadingLogRoute

@Serializable
data class ReadingLogInfoRoute(val entryId: String)

@Serializable
data object ReadingLogCameraRoute

@Serializable
data object TrackerRoute

@Serializable
data class ReaderRoute(
    val bookId: String,
    val quoteId: String? = null,
    val bookmarkId: String? = null,
    val notePath: String? = null,
    val markdownFragment: String? = null,
    val returnCanvasTarget: String? = null,
)

@Serializable
data class SettingsRoute(/** Opens the Backup page at once. */ val backup: Boolean = false)

@Serializable
data object UpdatesRoute

@Serializable
data object StatsRoute

/** The two destinations the navigation bar switches between. */
enum class NavTab {
    LIBRARY,
    PROFILE,
}

/** Edits the actual stored book file. */
@Serializable
data class BookMetadataRoute(val bookId: String)

@Serializable
data class BookInfoRoute(val bookId: String, val reviewRequested: Boolean = false, val editRequested: Boolean = false, val readingTab: Boolean = false, val passId: String? = null)

/** Opens a page once: the second touch of a hurried double tap finds it already on its way. */
internal inline fun <reified T : Any> NavController.open(route: T) {
    val top = currentBackStackEntry
    if (top?.destination?.hasRoute<T>() == true && top.toRoute<T>() == route) return
    navigate(route)
}

/**
 * A book is open only once. When its reader is still below, left on the last page for the statistics or the quotes, the
 * new one takes its place: two of them would write over each other.
 */
internal fun NavController.openBook(route: ReaderRoute) {
    val below = runCatching { getBackStackEntry<ReaderRoute>() }.getOrNull()
    if (below == null || below.id == currentBackStackEntry?.id || below.toRoute<ReaderRoute>().bookId != route.bookId) return open(route)
    navigate(route) { popUpTo<ReaderRoute> { inclusive = true } }
}

/** What was saved from one book. [alone]: Back returns to where it was opened, and not to the list of all books. */
internal fun NavController.openPassages(bookId: String, alone: Boolean = false) {
    open(QuotesAndBookmarksRoute)
    currentBackStackEntry?.savedStateHandle?.set(if (alone) PassagesAlone else PassagesFirst, bookId)
}

/** The book its passages were opened for, and whether it is alone there. Null for the list of all books. */
internal fun NavBackStackEntry.passagesBook(): Pair<String, Boolean>? =
    savedStateHandle.get<String>(PassagesAlone)?.let { it to true }
        ?: savedStateHandle.remove<String>(PassagesFirst)?.let { it to false }

private const val PassagesFirst = "showPassages"
private const val PassagesAlone = "showPassagesAlone"
