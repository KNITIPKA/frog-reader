package com.example.frogreader.ui.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.LibraryProblem
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon

@Composable
internal fun EmptyLibrary(modifier: Modifier = Modifier) {
    LibraryNotice(R.drawable.ic_fr_book_open, R.string.library_empty_title, R.string.library_empty_subtitle, modifier)
}

/** The books are there, or were, but cannot be shown: this must never look like an empty library. */
@Composable
internal fun LibraryTrouble(problem: LibraryProblem, onRetry: () -> Unit, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    when (problem) {
        LibraryProblem.UNAVAILABLE -> LibraryNotice(
            R.drawable.ic_fr_circle_alert, R.string.library_unavailable_title, R.string.library_unavailable_hint, modifier,
            action = R.string.backup_retry, onAction = onRetry,
        )
        LibraryProblem.DAMAGED -> LibraryNotice(
            R.drawable.ic_fr_circle_alert, R.string.library_damaged_title, R.string.library_damaged_hint, modifier,
            action = R.string.library_damaged_action, onAction = onOpenSettings,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryNotice(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes hint: Int,
    modifier: Modifier = Modifier,
    @StringRes action: Int? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .background(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = frogIcon(icon),
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 28.dp),
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            FrogButton(onClick = onAction) { Text(stringResource(action)) }
        }
    }
}

@Composable
internal fun NoSearchResults(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_search),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.library_search_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ----------------------------------------------------------------- dialogs

// ----------------------------------------------------------------- helpers
