package com.example.frogreader.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraBandTest {
    @Test
    fun `an upright phone gets a band as tall as its status bar or its camera`() {
        assertEquals(CameraBand(top = 120), cameraBand(statusBar = 120, cutoutTop = 110, cutoutLeft = 0, cutoutRight = 0))
        assertEquals(CameraBand(top = 140), cameraBand(statusBar = 120, cutoutTop = 140, cutoutLeft = 0, cutoutRight = 0))
    }

    @Test
    fun `a turned phone gets it on the side of the camera and keeps its top`() {
        assertEquals(CameraBand(left = 110), cameraBand(statusBar = 60, cutoutTop = 0, cutoutLeft = 110, cutoutRight = 0))
        assertEquals(CameraBand(right = 110), cameraBand(statusBar = 60, cutoutTop = 0, cutoutLeft = 0, cutoutRight = 110))
    }

    @Test
    fun `curved sides do not take the band from the camera at the top`() {
        assertEquals(CameraBand(top = 120), cameraBand(statusBar = 120, cutoutTop = 110, cutoutLeft = 8, cutoutRight = 8))
    }

    @Test
    fun `without a camera the band takes the place of the status bar`() {
        assertEquals(CameraBand(top = 60), cameraBand(statusBar = 60, cutoutTop = 0, cutoutLeft = 0, cutoutRight = 0))
        assertEquals(CameraBand(), cameraBand(statusBar = 0, cutoutTop = 0, cutoutLeft = 0, cutoutRight = 0))
    }
}
