package com.example.frogreader.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * For one phrase laid out in several pieces, such as a large "3" before a small "/5". The app speaks English,
 * so the pieces keep their order on a right-to-left phone, where a plain row would read "/5 3".
 */
@Composable
internal fun OnePhrase(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
