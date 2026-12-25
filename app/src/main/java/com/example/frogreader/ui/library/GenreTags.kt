package com.example.frogreader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

private const val FewGenres = 5

/** The genres of a book. A long list shows its beginning and one control that opens it and closes it again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenreTags(genres: List<String>, expanded: Boolean, onExpanded: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Revealing(expanded) { all ->
        val long = genres.size > FewGenres
        val shown = if (all || !long) genres else genres.take(FewGenres - 1)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { Tag(formatGenreDisplay(it), FontWeight.Medium, colors.cardSurface, colors.onSurfaceVariant) }
            if (long) Tag(
                if (all) stringResource(R.string.book_details_show_less) else "+${genres.size - shown.size}",
                FontWeight.SemiBold, colors.highlightSurface, colors.onHighlightSurface,
            ) { onExpanded(!all) }
        }
    }
}

/**
 * One size with and without [onClick]. A clickable Material surface would take 48 dp in the row and stand out of line;
 * a plain clickable is still touched within 48 dp but takes only the room it is drawn in.
 */
@Composable
private fun Tag(text: String, weight: FontWeight, fill: Color, ink: Color, onClick: (() -> Unit)? = null) = Text(
    text,
    Modifier.clip(RoundedCornerShape(8.dp)).background(fill)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 9.dp, vertical = 5.dp),
    color = ink, fontSize = 12.5.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis,
)
