/* Copyright 2026 FrogReader contributors. Licensed under the Apache License, Version 2.0. */
package androidx.pdf.view

import kotlin.math.abs

/** The sideways part of a drag. With [locked] only a second finger can move the page to a side. */
internal fun sidewaysPan(dx: Int, locked: Boolean, pointerCount: Int): Int =
    if (locked && pointerCount < 2) 0 else dx

/** A fling in a roughly vertical direction, up or down and to either side, was meant to be exactly vertical. */
internal fun sidewaysFling(velocityX: Float, velocityY: Float, locked: Boolean, verticalRatio: Float): Float =
    if (locked || abs(velocityY) > abs(velocityX) * verticalRatio) 0f else velocityX
