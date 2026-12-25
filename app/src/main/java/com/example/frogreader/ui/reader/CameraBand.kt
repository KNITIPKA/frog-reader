package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection

/** Pixels painted black at the edges of the reader, so that the camera in the screen cannot be seen. */
internal data class CameraBand(val top: Int = 0, val left: Int = 0, val right: Int = 0)

/**
 * The camera sits at the top of an upright phone and at the side of a turned one. A screen without a camera gets the
 * band in place of the status bar.
 */
internal fun cameraBand(statusBar: Int, cutoutTop: Int, cutoutLeft: Int, cutoutRight: Int): CameraBand =
    if (cutoutTop == 0 && (cutoutLeft > 0 || cutoutRight > 0)) CameraBand(left = cutoutLeft, right = cutoutRight)
    else CameraBand(top = maxOf(statusBar, cutoutTop))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberCameraBand(enabled: Boolean): CameraBand {
    if (!enabled) return remember { CameraBand() }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    return cameraBand(
        statusBar = WindowInsets.statusBarsIgnoringVisibility.getTop(density),
        cutoutTop = cutout.getTop(density),
        cutoutLeft = cutout.getLeft(density, direction),
        cutoutRight = cutout.getRight(density, direction),
    )
}

/** Paints [band] over everything in the reader. Black in every theme: it has to blend into the camera itself. */
internal fun Modifier.drawCameraBand(band: CameraBand): Modifier =
    if (band == CameraBand()) this else drawWithContent {
        drawContent()
        drawRect(Color.Black, size = Size(size.width, band.top.toFloat()))
        drawRect(Color.Black, size = Size(band.left.toFloat(), size.height))
        drawRect(Color.Black, Offset(size.width - band.right, 0f), Size(band.right.toFloat(), size.height))
    }

/** Moves the content in from the sides of a turned phone. */
internal fun Modifier.besideCameraBand(band: CameraBand): Modifier =
    if (band.left == 0 && band.right == 0) this
    else windowInsetsPadding(WindowInsets(band.left, 0, band.right, 0).only(WindowInsetsSides.Horizontal))

/** For pages without a margin of their own for the status bar. */
internal fun Modifier.belowCameraBand(band: CameraBand): Modifier =
    if (band.top == 0) this else windowInsetsPadding(WindowInsets(0, band.top, 0, 0))
