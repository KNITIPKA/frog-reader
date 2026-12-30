package com.example.frogreader.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LibraryProblem
import com.example.frogreader.ui.library.LibraryTrouble
import com.example.frogreader.ui.theme.FrogReaderTheme

/** What stands in the library when its books cannot be read. */
internal fun AppDriver.libraryTrouble(theme: AppTheme) {
    show {
        FrogReaderTheme(theme) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 48.dp), Arrangement.spacedBy(48.dp)) {
                    LibraryProblem.entries.forEach { LibraryTrouble(it, onRetry = {}, onOpenSettings = {}) }
                }
            }
        }
    }
    shot("54_library_trouble")
}
