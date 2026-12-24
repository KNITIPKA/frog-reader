package com.example.frogreader.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.ReadingLogStatusColors

/** One meaning, one color: the theme's accent goes on, gold is done, gray was put aside. */
internal val ReadingLogStatus.colors: ReadingLogStatusColors
    @Composable get() = LocalFrogColors.current.readingLog.let {
        when (this) {
            ReadingLogStatus.IN_PROGRESS -> it.inProgress
            ReadingLogStatus.FINISHED -> it.finished
            ReadingLogStatus.ABANDONED -> it.abandoned
        }
    }

internal val ReadingLogStatus.icon: Int get() = when (this) {
    ReadingLogStatus.IN_PROGRESS -> R.drawable.ic_fr_book_open
    ReadingLogStatus.FINISHED -> R.drawable.ic_fr_book_check
    ReadingLogStatus.ABANDONED -> R.drawable.ic_fr_book_x
}

/** The short names a reader chooses from: Reading, Finished, Abandoned. */
internal val ReadingLogStatus.shortLabel: Int
    get() = if (this == ReadingLogStatus.IN_PROGRESS) R.string.reading_log_filter_reading else statusLabel(this)

@Composable
internal fun ReadingLogStatusChip(status: ReadingLogStatus, percent: Int?, modifier: Modifier = Modifier) {
    val palette = status.colors
    val label = stringResource(status.shortLabel)
    val shown = percent?.takeUnless { status == ReadingLogStatus.FINISHED }
    val spoken = if (shown == null) label else "$label, " + stringResource(
        if (status == ReadingLogStatus.ABANDONED) R.string.reading_log_progress_stopped else R.string.reading_log_progress_read, shown)
    Row(
        modifier.heightIn(min = 25.dp).background(palette.fill, RoundedCornerShape(8.dp)).padding(start = 7.dp, end = 9.dp, top = 3.dp, bottom = 3.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(frogIcon(status.icon), null, Modifier.size(14.dp), tint = palette.ink)
        Text(if (shown == null) label else "$label $shown%", fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold, color = palette.ink, maxLines = 1,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
    }
}
