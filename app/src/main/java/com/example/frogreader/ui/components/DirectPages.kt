package com.example.frogreader.ui.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import com.example.frogreader.ui.motion.FrogMotion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Lets a pager go straight to a far page. The page is lent the place next to the current one, so
 * nothing in between flies past; once the pager rests, everything is back in its own place unseen.
 *
 * A *slot* is a place in the pager, a *page* is what belongs there. They differ only during such a move:
 * show `pageAt(slot)` in the pager and use it for its keys.
 */
@Stable
internal class DirectPages(val pager: PagerState) {
    /** Slots that hold another page for now. Always complete swaps, so each page has exactly one slot. */
    private var lent by mutableStateOf(emptyMap<Int, Int>())
    private var moves by mutableIntStateOf(0)
    private var wanted by mutableStateOf<Int?>(null)

    fun pageAt(slot: Int): Int = lent[slot] ?: slot
    private fun slotOf(page: Int): Int = lent.entries.firstOrNull { it.value == page }?.key ?: page

    val current get() = pageAt(pager.currentPage)
    /** Where it is going, known from the very tap. */
    val target get() = wanted ?: pageAt(pager.targetPage)
    val settled get() = pageAt(pager.settledPage)

    /** How much of [page] is in view: 1 when it fills the pager, 0 when it is away. */
    fun shown(page: Int): Float =
        (1f - abs(slotOf(page) - pager.currentPage - pager.currentPageOffsetFraction)).coerceIn(0f, 1f)

    suspend fun goTo(page: Int) {
        moves++
        wanted = page
        try {
            val position = pager.currentPage + pager.currentPageOffsetFraction
            val first = floor(position + .001f).toInt()
            val last = ceil(position - .001f).toInt()
            var slot = slotOf(page)
            if (slot !in first - 1..last + 1) {
                val forward = page > current
                val near = if (forward) last + 1 else first - 1
                val place = if (near in 0 until pager.pageCount) near else if (forward) first - 1 else last + 1
                lent = lent + (place to page) + (slot to pageAt(place))
                slot = place
            }
            pager.animateScrollToPage(slot, animationSpec = FrogMotion.move(.5f))
        } finally {
            if (--moves == 0) wanted = null
        }
    }

    val needsReturn get() = moves == 0 && lent.isNotEmpty() && !pager.isScrollInProgress

    fun returnPages() = Snapshot.withMutableSnapshot {
        val page = current
        lent = emptyMap()
        pager.requestScrollToPage(page)
    }
}

@Composable
internal fun rememberDirectPages(pager: PagerState): DirectPages {
    val pages = remember(pager) { DirectPages(pager) }
    LaunchedEffect(pages) { snapshotFlow { pages.needsReturn }.collect { if (it) pages.returnPages() } }
    return pages
}
