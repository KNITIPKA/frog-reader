package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.texturedBackground

/**
 * A page to tick books on: what a scanned folder holds, or what the library has for a folder.
 * The title is on the left and the cross on the right, with the search under them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PickerPage(
    title: String,
    subtitle: String,
    query: String,
    onQueryChange: (String) -> Unit,
    searchHint: String,
    onClose: () -> Unit,
    searchable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().texturedBackground(scheme.surface).imePadding()) {
        Column(Modifier.fillMaxWidth().padding(WindowInsets.statusBarsIgnoringVisibility.asPaddingValues()).padding(bottom = 14.dp)) {
            Row(
                Modifier.padding(start = 19.dp, end = 8.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
                        color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, fontSize = 13.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClose) {
                    Icon(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.dup_action_cancel), Modifier.size(20.dp), tint = scheme.onSurface)
                }
            }
            Unfolding(searchable) {
                FrogSearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    hint = searchHint,
                    containerColor = scheme.cardSurface,
                    corner = 14.dp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth(),
                )
            }
        }
        content()
    }
}
