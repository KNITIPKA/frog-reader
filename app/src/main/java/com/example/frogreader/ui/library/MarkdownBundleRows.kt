package com.example.frogreader.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.frogreader.ui.components.NoteSheet
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Swap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl

/** A folder, a note or another file of a vault, as one of a connected group. */
@Composable
internal fun BundleRow(
    item: MarkdownBundleFolderItem,
    first: Boolean,
    last: Boolean,
    color: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The note the user is in the middle of. */
    reading: Boolean = false,
    parent: String? = null,
    /** Shows the file's ending in its name. */
    ending: Boolean = false,
    busy: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    val file = item.file
    val fill = animateColorAsState(if (reading) scheme.highlightSurface else color, FrogMotion.fade(), label = "row")
    val ink = if (reading) scheme.onHighlightSurface else scheme.onSurface
    val quiet = if (reading) scheme.onHighlightSurface else scheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().pressScale(press, 2.dp).clip(sheetRowShape(first, last)).drawBehind { drawRect(fill.value) }
            .then(if (onClick == null) Modifier else Modifier.clickable(press, LocalIndication.current, enabled = !busy, role = Role.Button, onClick = onClick))
            .semantics { if (reading) selected = true }
            .heightIn(min = 54.dp).padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // A picture shows itself; everything else only says what it is.
        Box(Modifier.size(34.dp), Alignment.Center) {
            Swap(busy) { opening ->
                if (opening) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (file?.kind == MarkdownBundleFileKind.IMAGE && file.imageRef != null) AsyncImage(file.imageRef, null,
                    Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                else Icon(if (file == null) frogIcon(R.drawable.ic_fr_folder) else fileKindIcon(file.kind), null, Modifier.size(21.dp),
                    tint = if (reading) ink else if (file == null || item.isNote) scheme.primary else scheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(if (item.isNote && !ending) item.displayName else item.fileName, fontSize = 15.sp, lineHeight = 19.sp,
                letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = buildList {
                if (reading) add(stringResource(R.string.markdown_bundle_reading))
                if (parent != null) add(parent)
                if (file == null) add(markdownBundleSubfolderSubtitle(item.nestedNoteCount, item.nestedOtherFileCount))
                else if (!item.isNote) {
                    add(stringResource(fileKindLabelRes(file.kind)))
                    if (file.sizeBytes > 0L) add(formatFileSize(file.sizeBytes))
                }
            }.joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp, color = quiet,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (file == null) Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp), tint = quiet)
    }
}

@Composable
internal fun MarkdownBundleEmptyMessage(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun MarkdownBundleFileSheet(
    entry: MarkdownBundleFileEntry,
    rootFolder: String,
    onOpenExternal: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val displayPath = if (rootFolder.isEmpty()) entry.path else entry.path.removePrefix("$rootFolder/")
    NoteSheet(
        title = entry.fileName, onDismiss = onDismiss, close = stringResource(R.string.markdown_bundle_close),
        action = stringResource(R.string.markdown_bundle_open_with).takeIf { onOpenExternal != null },
        onAction = { onOpenExternal?.invoke() },
    ) {
        if (entry.kind == MarkdownBundleFileKind.IMAGE && entry.imageRef != null) Box(
            Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp).clip(RoundedCornerShape(14.dp)).background(scheme.sheetControl),
            Alignment.Center,
        ) {
            AsyncImage(entry.imageRef, entry.fileName, Modifier.fillMaxWidth().heightIn(max = 240.dp), contentScale = ContentScale.Fit)
        }
        val meta = buildList {
            add(stringResource(fileKindLabelRes(entry.kind)))
            if (entry.sizeBytes > 0L) add(formatFileSize(entry.sizeBytes))
        }.joinToString(" · ")
        Text(meta, fontWeight = FontWeight.SemiBold, color = scheme.primary)
        Text(displayPath)
        Text(stringResource(R.string.markdown_bundle_file_bundled_note))
    }
}

@Composable
internal fun fileKindIcon(kind: MarkdownBundleFileKind): ImageVector = frogIcon(fileKindIconRes(kind))

@DrawableRes
internal fun fileKindIconRes(kind: MarkdownBundleFileKind): Int = when (kind) {
    MarkdownBundleFileKind.NOTE -> R.drawable.ic_fr_file_text
    MarkdownBundleFileKind.IMAGE -> R.drawable.ic_fr_image
    MarkdownBundleFileKind.PDF -> R.drawable.ic_fr_file_type
    MarkdownBundleFileKind.AUDIO -> R.drawable.ic_fr_file_music
    MarkdownBundleFileKind.VIDEO -> R.drawable.ic_fr_file_play
    MarkdownBundleFileKind.CANVAS -> R.drawable.ic_fr_layout_dashboard
    MarkdownBundleFileKind.BASE -> R.drawable.ic_fr_table
    MarkdownBundleFileKind.OTHER -> R.drawable.ic_fr_paperclip
}

internal fun fileKindLabelRes(kind: MarkdownBundleFileKind): Int = when (kind) {
    MarkdownBundleFileKind.NOTE -> R.string.markdown_bundle_label
    MarkdownBundleFileKind.IMAGE -> R.string.markdown_bundle_file_kind_image
    MarkdownBundleFileKind.PDF -> R.string.markdown_bundle_file_kind_pdf
    MarkdownBundleFileKind.AUDIO -> R.string.markdown_bundle_file_kind_audio
    MarkdownBundleFileKind.VIDEO -> R.string.markdown_bundle_file_kind_video
    MarkdownBundleFileKind.CANVAS -> R.string.markdown_bundle_file_kind_canvas
    MarkdownBundleFileKind.BASE -> R.string.markdown_bundle_file_kind_base
    MarkdownBundleFileKind.OTHER -> R.string.markdown_bundle_file_kind_other
}
