package com.example.frogreader.ui.profile

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.farEdge
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

private val RowHorizontalPadding = 16.dp
private val RowGap = 13.dp

/** Follow the space released by the ruler on every frame, without a second animation. */
internal fun profileSectionTileSize(rowHeight: Dp, compact: Boolean): Dp {
    val baseHeight = if (compact) 60.dp else 68.dp
    val baseSize = if (compact) 34.dp else 38.dp
    val fraction = ((rowHeight - baseHeight) / (84.dp - baseHeight)).coerceIn(0f, 1f)
    return baseSize + (44.dp - baseSize) * fraction
}

@Composable
internal fun ProfileSectionsCard(
    quotes: Int,
    bookmarks: Int,
    toRead: Int,
    finished: Int,
    onOpenQuotesAndBookmarks: () -> Unit,
    onOpenReadingQueue: () -> Unit,
    onOpenReadingLog: () -> Unit,
    compact: Boolean = false,
    readyToRead: Int = toRead,
) {
    val rowHeight = if (compact) 70.dp else 74.dp
    val tileSize = profileSectionTileSize(rowHeight, compact).coerceIn(38.dp, 40.dp)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ProfileSectionRow(
            first = true,
            icon = frogIcon(R.drawable.ic_fr_quote),
            title = stringResource(R.string.profile_quotes_bookmarks),
            subtitle = pluralStringResource(R.plurals.profile_bookmarks_count, bookmarks, bookmarks),
            count = quotes,
            countLabel = pluralStringResource(R.plurals.profile_quotes_unit, quotes),
            tileSize = tileSize,
            minHeight = rowHeight,
            onClick = onOpenQuotesAndBookmarks,
        )
        ProfileSectionRow(
            icon = frogIcon(R.drawable.ic_fr_list_start),
            title = stringResource(R.string.profile_reading_queue),
            subtitle = stringResource(R.string.profile_queue_ready_subtitle, readyToRead),
            count = toRead,
            countLabel = pluralStringResource(R.plurals.profile_books_unit, toRead),
            tileSize = tileSize,
            minHeight = rowHeight,
            onClick = onOpenReadingQueue,
        )
        ProfileSectionRow(
            last = true,
            icon = frogIcon(R.drawable.ic_fr_notebook_text),
            title = stringResource(R.string.profile_reading_log),
            subtitle = stringResource(R.string.profile_log_hint),
            count = finished,
            countLabel = pluralStringResource(R.plurals.profile_entries_unit, finished),
            tileSize = tileSize,
            minHeight = rowHeight,
            onClick = onOpenReadingLog,
        )
    }
}

@Composable
private fun ProfileSectionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    count: Int,
    countLabel: String,
    onClick: () -> Unit,
    tileSize: Dp,
    minHeight: Dp,
    first: Boolean = false,
    last: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale > 1.3f
    val top = if (first) 24.dp else 6.dp
    val bottom = if (last) 24.dp else 6.dp
    val press = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth().pressScale(press).clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(scheme.cardSurface).clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .heightIn(min = minHeight).padding(horizontal = RowHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RowGap),
    ) {
        Box(
            Modifier.size(tileSize).background(scheme.highlightSurface, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = scheme.onHighlightSurface)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = scheme.onSurfaceVariant)
            if (largeText) {
                Text("$count $countLabel", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
            }
        }
        if (!largeText) {
            Column(Modifier.width(64.dp), horizontalAlignment = Alignment.End) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    countLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, lineHeight = 13.5.sp),
                    color = scheme.onSurfaceVariant,
                    textAlign = farEdge,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(8.5.sp, 11.5.sp, 0.25.sp),
                )
            }
        }
        Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp),
            tint = scheme.onSurfaceVariant)
    }
}
