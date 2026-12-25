package com.example.frogreader.ui.motion

import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.WindowInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardSheetTest {
    @Test fun firstMovingKeyboardFrameRevealsThePanelBeforeCompletion() {
        val entrance = KeyboardSheetEntrance()
        assertFalse(entrance.followIme(KeyboardFrame(0, 0, 400)))
        assertFalse(entrance.visible)
        assertFalse(entrance.followIme(KeyboardFrame(100, 0, 400)))
        assertTrue(entrance.visible)
        assertFalse(entrance.followIme(KeyboardFrame(300, 0, 400)))
        assertTrue(entrance.visible)
        assertTrue(entrance.followIme(KeyboardFrame(400, 0, 400)))
        assertTrue(entrance.visible)
    }

    @Test fun aNonzeroAnimationSourceWaitsForTheFirstMovingFrame() {
        val entrance = KeyboardSheetEntrance()
        entrance.followIme(KeyboardFrame(100, 100, 400))
        assertFalse(entrance.visible)
        entrance.followIme(KeyboardFrame(250, 100, 400))
        assertTrue(entrance.visible)
        assertFalse(entrance.finished)
    }

    @Test fun laterFocusAndKeyboardChangesCannotReplayTheEntrance() {
        val entrance = KeyboardSheetEntrance()
        entrance.followIme(KeyboardFrame(400, 0, 400))
        assertTrue(entrance.followIme(KeyboardFrame(0, 400, 0)))
        assertTrue(entrance.followIme(KeyboardFrame(100, 0, 600)))
        assertTrue(entrance.visible)
        assertTrue(entrance.finished)
    }

    @Test fun settledEndFrameCompletesWithoutAnotherEntrance() {
        val entrance = KeyboardSheetEntrance()
        entrance.followIme(KeyboardFrame(390, 0, 400))
        assertFalse(entrance.finished)
        assertTrue(entrance.followIme(KeyboardFrame(400, 400, 400)))
        assertTrue(entrance.visible)
    }

    @Test fun canceledOrRestartedAnimationCannotHideTheRevealedPanel() {
        val entrance = KeyboardSheetEntrance()
        entrance.followIme(KeyboardFrame(100, 0, 400))
        assertFalse(entrance.followIme(KeyboardFrame(100, 100, 100)))
        assertFalse(entrance.followIme(KeyboardFrame(0, 400, 0)))
        entrance.followIme(KeyboardFrame(0, 0, 600))
        assertTrue(entrance.visible)
        entrance.reveal()
        assertTrue(entrance.visible)
        assertTrue(entrance.finished)
    }

    @Test fun alreadyVisibleOrHardwareKeyboardCanRevealWithoutAnAnimation() {
        val entrance = KeyboardSheetEntrance()
        assertFalse(entrance.followIme(KeyboardFrame(0, 0, 0)))
        assertFalse(entrance.followIme(KeyboardFrame(400, 400, 400)))
        entrance.reveal()
        assertTrue(entrance.visible)
        assertTrue(entrance.finished)
        assertTrue(entrance.below == 0f)
    }

    @Test fun withoutAKeyboardThePanelComesUpFromBelow() {
        val entrance = KeyboardSheetEntrance()
        entrance.revealFromBelow()
        assertTrue(entrance.visible)
        assertTrue(entrance.finished)
        assertTrue(entrance.below == 1f)
        entrance.rise(0.5f)
        assertTrue(entrance.below == 0.5f)
        entrance.rise(-0.5f)
        assertTrue(entrance.below == 0f)
    }

    @Test fun panelAndKeyboardRiseTogetherAndOnlyUpwards() {
        val entrance = KeyboardSheetEntrance()
        var last = 1f
        for (bottom in listOf(1, 90, 260, 380, 399, 400)) {
            entrance.followIme(KeyboardFrame(bottom, 0, 400))
            assertEquals((400 - bottom) / 400f, entrance.below, .001f)
            assertTrue(entrance.below <= last)
            last = entrance.below
        }
        assertTrue(entrance.finished)
        // The keyboard restarts with a larger target halfway: the panel waits for it, never steps back.
        val restarted = KeyboardSheetEntrance()
        restarted.followIme(KeyboardFrame(300, 0, 400))
        restarted.followIme(KeyboardFrame(310, 300, 600))
        assertEquals(.25f, restarted.below, .001f)
    }

    @Test fun panelNeverHangsAboveTheKeyboard() {
        assertEquals("settled on the keyboard", 0f, sheetShift(top = 1000f, height = 500f, floor = 1500f, below = 0f), 0f)
        assertEquals("on its way out, faster than the keyboard", 0f, sheetShift(1300f, 500f, 1600f, 0f), 0f)
        assertEquals("the keyboard has run ahead", 300f, sheetShift(1100f, 500f, 1900f, 0f), 0f)
        for (below in listOf(1f, .6f, .1f)) assertTrue(1000f + 500f + sheetShift(1000f, 500f, 1500f, below) >= 1500f)
    }

    @Test
    fun panelFollowsTheLeavingKeyboardWithoutChangingItsLayout() {
        val density = Density(1f)
        val entrance = KeyboardSheetEntrance(typing = false)
        entrance.ime = WindowInsets(bottom = 300)
        entrance.frozen = 300
        assertEquals(0, entrance.fallen(density))
        entrance.ime = WindowInsets(bottom = 120)
        assertEquals("the layout holds still", 300, entrance.layoutInsets.getBottom(density))
        assertEquals(180, entrance.fallen(density))
        // Bottom edge at 700 of the old floor 700: it is drawn on the new floor, 880.
        assertEquals(180f, sheetShift(top = 400f, height = 300f, floor = 700f, below = 0f, fallen = 180f), .001f)
        entrance.frozen = null
        assertEquals(120, entrance.layoutInsets.getBottom(density))
        assertEquals(0, entrance.fallen(density))
    }
}
