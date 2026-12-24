package com.example.frogreader.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.ui.library.libraryHeaderCorner
import com.example.frogreader.ui.library.libraryHeaderShadowFraction
import com.example.frogreader.ui.library.libraryDockShadeFraction
import com.example.frogreader.ui.library.LibraryBarMotion
import com.example.frogreader.ui.library.LibraryDockScrollState
import com.example.frogreader.ui.library.libraryBarLimit
import com.example.frogreader.ui.library.libraryCanCollapse
import com.example.frogreader.ui.library.libraryDockHidden
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDockScrollStateTest {
    private fun state() = LibraryDockScrollState(hideThreshold = 20f, showThreshold = 12f)

    @Test fun dragHidesAndReverseDragRestoresWithoutAnyContentMovement() {
        val dock = state()
        assertTrue(dock.onDrag(-9f))
        assertFalse(dock.onDrag(-11f))
        dock.endGesture()
        assertFalse(dock.onDrag(5f))
        assertTrue(dock.onDrag(7f))
    }

    @Test fun smallDirectionChangesDoNotFlicker() {
        val dock = state()
        repeat(20) {
            assertTrue(dock.onDrag(-8f))
            assertTrue(dock.onDrag(8f))
        }
        assertFalse(dock.onDrag(-20f))
        repeat(20) {
            assertFalse(dock.onDrag(5f))
            assertFalse(dock.onDrag(-5f))
        }
    }

    @Test fun longForwardDragDoesNotDelayRevealAfterReversing() {
        val dock = state()
        repeat(100) { dock.onDrag(-50f) }
        assertTrue(dock.onDrag(12f))
    }

    @Test fun separateShortGesturesDoNotAccumulate() {
        val dock = state()
        repeat(10) {
            assertTrue(dock.onDrag(-10f))
            dock.endGesture()
        }
    }

    @Test fun returningFromOverlayOrAnotherTabResetsIntent() {
        val dock = state()
        dock.onDrag(-30f)
        dock.reset()
        assertTrue(dock.visible)
        assertTrue(dock.onDrag(-10f))
    }

    @Test fun explicitFlingVisibilityUpdatesStateAndClearsPendingDistance() {
        val dock = state()
        dock.onDrag(-10f)
        dock.setVisible(false)
        assertFalse(dock.visible)
        assertFalse(dock.onDrag(6f))
        assertTrue(dock.onDrag(6f))
        dock.setVisible(true)
        assertTrue(dock.visible)
    }

    @Test fun startsAtContactEvenBeforeTheUsualDragThreshold() {
        val dock = state()
        for (offset in 0..8) {
            val room = libraryBarLimit(-offset, -120, 112)
            assertEquals(0f, room, 0f)
            assertTrue(dock.onDrag(-1f, room > 0f, contact = true))
        }
        assertFalse(dock.onDrag(-1f, libraryBarLimit(-9, -120, 112) > 0f, contact = true))
        dock.endGesture()
        assertFalse(dock.visible)
        assertFalse(dock.onDrag(2f))
        assertTrue(dock.onDrag(10f))
    }

    @Test fun neverOutrunsTheTopOfTheFirstCover() {
        for (offset in 8..120) {
            assertEquals((offset - 8).toFloat(), libraryBarLimit(-offset, -120, 112) * 112, .001f)
        }
        assertEquals(1f, libraryBarLimit(-150, -120, 112), 0f)
        assertEquals(1f, libraryBarLimit(null, -120, 112), 0f)
    }

    @Test fun shortListRowStillVisibleInTopPaddingDoesNotDropTheBars() {
        // The logical index advances after 77 px. The leading row still has
        // 43 px of clearance to the status area, so neither bar may vanish.
        val spring = mutableStateOf(1f)
        val room = mutableStateOf(0f)
        val motion = LibraryBarMotion(spring).apply { limit = room }
        for (scroll in 76..120) {
            room.value = libraryBarLimit(-scroll, -120, 112)
            assertEquals((120 - scroll).toFloat(), 112 * (1f - motion.value), .001f)
        }
        assertEquals(1f, libraryBarLimit(null, -120, 112), 0f)
    }

    @Test fun fastFlingHasOneContinuousAnimationAndNoBounceAtRest() {
        val dock = state()
        assertFalse(dock.onDrag(-180f, true))
        assertFalse(dock.onDrag(-450f, true))
        dock.endGesture()
        assertFalse(dock.visible)
    }

    @Test fun flingHidesBothBarsBeforeTheSpringCatchesUp() {
        val spring = mutableStateOf(0f)
        val motion = LibraryBarMotion(spring)
        motion.push(180f, 112f)
        assertEquals(1f, motion.value, 0f)
        spring.value = .4f
        assertEquals(1f, motion.value, 0f)
        motion.reset()
        assertEquals(.4f, motion.value, 0f)
    }

    @Test fun consumedPixelsAccumulateWithoutOutrunningFirstCover() {
        val spring = mutableStateOf(0f)
        val motion = LibraryBarMotion(spring)
        val room = mutableStateOf(.2f)
        motion.limit = room
        motion.push(40f, 100f)
        assertEquals(.2f, motion.value, .001f)
        room.value = 1f
        motion.push(30f, 100f)
        assertEquals(.7f, motion.value, .001f)
        spring.value = .85f
        assertEquals(.85f, motion.value, .001f)
        motion.push(30f, 100f)
        assertEquals(1f, motion.value, .001f)
    }

    @Test fun ordinaryReversalRetainsSpringProgress() {
        val spring = mutableStateOf(.65f)
        val motion = LibraryBarMotion(spring)
        motion.push(20f, 100f)
        kotlinx.coroutines.runBlocking { motion.release() }
        spring.value = .05f
        assertEquals(.05f, motion.value, .001f)
        motion.push(120f, 100f)
        assertEquals(1f, motion.value, 0f)
    }

    @Test fun headerShadowStartsOnlyAfterContentPassesTheMovingEdge() {
        fun opacity(scroll: Int, hidden: Float) = libraryHeaderShadowFraction(
            libraryBarLimit(-scroll, -108, 100), hidden, 100f, 8f, 0f,
        )
        for (scroll in 0..8) assertEquals(0f, opacity(scroll, 0f), 0f)
        assertEquals(0f, opacity(33, .25f), 0f)
        assertEquals(.375f, opacity(37, .25f), .001f)
        assertEquals(1f, opacity(60, 0f), 0f)
        assertEquals(0f, opacity(150, 1f), 0f)
    }

    @Test fun cancelledProfileSwipeReversesBothEffects() {
        for (page in listOf(0f, .25f, .5f, 1f, .5f, .25f, 0f)) {
            assertEquals(1f - page, libraryHeaderShadowFraction(1f, 0f, 100f, 8f, page), .001f)
            assertEquals(1f - page, libraryDockShadeFraction(100f, 0, 28f, page), .001f)
        }
    }

    @Test fun dockOnlyShadesRowsItOverlaps() {
        assertEquals(0f, libraryDockShadeFraction(100f, Int.MAX_VALUE, 28f, 0f), 0f)
        assertEquals(0f, libraryDockShadeFraction(100f, 100, 28f, 0f), 0f)
        assertEquals(.5f, libraryDockShadeFraction(100f, 86, 28f, 0f), 0f)
        assertEquals(1f, libraryDockShadeFraction(180f, 86, 28f, 0f), 0f)
    }

    @Test fun profileSearchTracksLibraryDensityAndListMode() {
        for ((columns, corner) in listOf(3 to 14.dp, 4 to 11.dp, 5 to 9.dp)) {
            assertEquals(corner, libraryHeaderCorner(LibraryViewMode.GRID, columns))
            assertEquals(14.dp, libraryHeaderCorner(LibraryViewMode.LIST, columns))
        }
    }

    @Test fun shortFourColumnGridCannotLeaveTheControlsHalfHidden() {
        // 112 px header + 8 px gap, but only 35 px of travel.
        val dock = state()
        for (scroll in 0..35) {
            val canHide = libraryCanCollapse(-scroll, 515 - scroll, 200, 800)
            assertFalse(canHide)
            assertTrue(dock.onDrag(-1f, canHide, contact = true))
        }
        assertTrue(libraryCanCollapse(0, 600, 200, 800))
        assertTrue(libraryCanCollapse(-120, 480, 200, 800))
        assertFalse(libraryCanCollapse(0, 599, 200, 800))
    }

    @Test fun profileDockFollowsTheFingerBeforeSettlingAndOnCancellation() {
        val motion = LibraryBarMotion(mutableStateOf(1f))
        for (page in listOf(0f, .25f, .5f, .75f, .25f, 0f, 1f, .5f, 0f)) {
            assertEquals(1f - page, libraryDockHidden(motion.value, page), .001f)
            assertEquals(1f, motion.value, 0f)
        }
    }

    @Test fun profileDockOnlyRevealsTheHiddenPartOfTheRow() {
        for (page in listOf(0f, .5f, 1f)) {
            assertEquals(0f, libraryDockHidden(0f, page), 0f)
        }
        assertEquals(.2f, libraryDockHidden(.4f, .5f), .001f)
        assertEquals(.4f, libraryDockHidden(.4f, 0f), .001f)
        assertEquals(0f, libraryDockHidden(.4f, 1f), 0f)
    }
}
