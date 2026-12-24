package com.example.frogreader.ui.nav

import androidx.navigation.NavController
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
data object SettingsRoute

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
