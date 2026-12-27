package com.example.frogreader.ui.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

/** The way to the last page of a book marked as finished. */
internal fun <T> readerChapterSwitchSpec(): TweenSpec<T> =
    tween(durationMillis = 240, easing = FastOutSlowInEasing)
