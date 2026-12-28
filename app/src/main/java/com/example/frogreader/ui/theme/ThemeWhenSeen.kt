package com.example.frogreader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * A new theme rebuilds everything that is composed, in one frame. What is [hidden] at that moment keeps the colors it
 * has and takes the new ones when the screen has come to rest, or at once if it is about to be seen.
 * Several hidden things get a different [turn], so they do not all share one frame.
 */
@Composable
internal fun ThemeWhenSeen(hidden: Boolean, turn: Int = 0, content: @Composable () -> Unit) {
    // Everything a theme changes has to be held: a single new value from above would rebuild the content after all.
    val scheme = valueWhenSeen(MaterialTheme.colorScheme, hidden, turn)
    val extras = valueWhenSeen(LocalFrogColors.current, hidden, turn)
    val texture = valueWhenSeen(LocalTexture.current, hidden, turn)
    CompositionLocalProvider(LocalFrogColors provides extras, LocalTexture provides texture) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** [value], or while [hidden] the last one that was seen, until the new one has stood for a moment. */
@Composable
internal fun <T> valueWhenSeen(value: T, hidden: Boolean, turn: Int = 0): T {
    var held by remember { mutableStateOf(value) }
    LaunchedEffect(value, hidden, turn) {
        if (!hidden) return@LaunchedEffect
        delay(RestMillis + turn * TurnMillis)
        held = value
    }
    if (hidden) return held
    SideEffect { held = value }
    return value
}

/** Longer than the springs that answer the tap. */
private const val RestMillis = 600L
private const val TurnMillis = 80L
