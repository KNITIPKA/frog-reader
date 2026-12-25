package com.example.frogreader.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.library.GenreTags
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.MaterialTypography

private val Short = listOf("Poetry", "Epic", "War", "Myth", "Greek", "Classics")
private val Long = listOf("Science fiction", "Space opera", "Politics", "Ecology", "Religion", "Adventure", "Classics", "Desert planets", "Philosophy")

/** Genre tags closed and open: one row, several rows, large text, right to left. */
internal fun AppDriver.genreTags(theme: AppTheme) {
    show {
        FrogReaderTheme(theme) {
            MaterialExpressiveTheme(typography = MaterialTypography) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(horizontal = 18.dp, vertical = 48.dp),
                    Arrangement.spacedBy(20.dp)) {
                    Both(Short)
                    Both(Long)
                    Scaled(1f, LayoutDirection.Rtl) { Both(Long) }
                    Scaled(1.6f, LayoutDirection.Ltr) { Both(Long) }
                }
            }
        }
    }
    shot("53_genres")
    show {
        var open by remember { mutableStateOf(false) }
        FrogReaderTheme(theme) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(horizontal = 18.dp, vertical = 48.dp)) {
                GenreTags(Long, open) { open = it }
            }
        }
    }
    click("+5", settleMillis = 0)
    film("53_genres_open", 5, 32)
    settle()
    click("Show less", settleMillis = 0)
    film("53_genres_close", 5, 32)
    restart()
}

@Composable
private fun Both(genres: List<String>) = listOf(false, true).forEach { GenreTags(genres, it) {} }

@Composable
private fun Scaled(text: Float, direction: LayoutDirection, content: @Composable () -> Unit) = CompositionLocalProvider(
    LocalDensity provides Density(LocalDensity.current.density, text), LocalLayoutDirection provides direction, content = content)
