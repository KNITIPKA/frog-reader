package com.example.frogreader.ui.library

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface

/** Apart from the page, from a card and from the notes lying on it. */
internal fun vaultCoverColor(scheme: ColorScheme): Color =
    if (scheme.surface.luminance() > 0.5f) lerp(scheme.cardInsetSurface, scheme.primary, .12f) else scheme.surfaceContainerHighest

/** A vault as a cover: its first two notes lie in it. Where there is no room for words, only their shape is left. */
@Composable
internal fun VaultCover(summary: MarkdownBundleSummary?, origin: MarkdownBundleOrigin, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxSize().background(vaultCoverColor(scheme))) {
        val tiny = maxWidth < 64.dp
        val small = maxWidth < 92.dp
        if (summary?.noteCount == 0) {
            Icon(frogIcon(R.drawable.ic_fr_folder_open), null, Modifier.align(Alignment.Center).size(if (tiny) 18.dp else 24.dp), tint = scheme.primary)
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize().padding(if (tiny) maxWidth * .11f else if (small) 5.dp else 7.dp),
            verticalArrangement = Arrangement.spacedBy(if (tiny) 3.dp else 5.dp)) {
            if (!tiny) Text("# " + stringResource(markdownOriginBadgeRes(origin)).uppercase(),
                Modifier.padding(horizontal = 3.dp), fontSize = if (small) 9.sp else 10.sp, lineHeight = 14.sp,
                fontWeight = FontWeight.Bold, letterSpacing = if (small) 0.sp else 0.55.sp, color = scheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            for (index in 0 until minOf(2, summary?.noteCount ?: 2)) CoverNote(
                summary?.previewTitles?.getOrNull(index).takeUnless { tiny }, tiny, small, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CoverNote(title: String?, tiny: Boolean, small: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.onSurfaceVariant.copy(alpha = 0.32f)
    val thick = if (tiny) 2.dp else 3.dp
    Column(modifier.fillMaxWidth().background(scheme.cardSurface, RoundedCornerShape(if (tiny) 3.dp else if (small) 5.dp else 7.dp))
        .padding(horizontal = if (small) 5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (tiny) 2.5.dp else 4.dp, Alignment.CenterVertically)) {
        if (title != null) Text(title, fontSize = if (small) 9.5.sp else 11.sp, lineHeight = if (small) 11.sp else 13.sp, letterSpacing = (-.12).sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, color = scheme.onSurface)
        else Spacer(Modifier.fillMaxWidth(.5f).height(thick).background(scheme.primary, CircleShape))
        Spacer(Modifier.fillMaxWidth().height(thick).background(line, CircleShape))
        Spacer(Modifier.fillMaxWidth(.62f).height(thick).background(line, CircleShape))
    }
}

@Composable
internal fun VaultGridTile(
    title: String,
    summary: MarkdownBundleSummary?,
    origin: MarkdownBundleOrigin,
    columns: Int,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    place: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(gridTileCorner(columns))
    Column(modifier.fillMaxWidth().vaultClick(selecting, selected, onClick, onLongClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).then(place).clip(shape).selectionOverlay(selectionAmount(selected), shape)) {
            VaultCover(summary, origin)
            SelectionMark(selecting, selected, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        LibraryCaption(title, markdownBundleSummaryLabel(summary?.noteCount, summary?.otherFileCount ?: 0), columns, folder = true)
    }
}

/** The same row a book has in the list. */
@Composable
internal fun VaultListRow(
    title: String,
    summary: MarkdownBundleSummary?,
    origin: MarkdownBundleOrigin,
    compact: Boolean,
    shape: RoundedCornerShape,
    color: Color,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    place: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().vaultClick(selecting, selected, onClick, onLongClick, Modifier.clip(shape).background(color))
            .selectionOverlay(selectionAmount(selected), shape)
            .padding(horizontal = 11.dp, vertical = if (compact) 5.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(if (compact) 32.dp else 38.dp, if (compact) 46.dp else 56.dp).then(place).clip(RoundedCornerShape(7.dp))) {
            VaultCover(summary, origin)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = if (compact) 14.sp else 15.5.sp, lineHeight = if (compact) 18.sp else 20.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-0.25).sp, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(vaultFacts(origin, summary?.noteCount, summary?.otherFileCount ?: 0), fontSize = if (compact) 12.sp else 13.5.sp,
                lineHeight = 17.5.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SelectingSwap(selecting) { ticking ->
            if (ticking) SelectionCheck(selected = selected, modifier = Modifier.padding(end = 6.dp))
            else Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Modifier.vaultClick(selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, plate: Modifier = Modifier): Modifier {
    val press = remember { MutableInteractionSource() }
    return pressScale(press).then(plate).semantics { if (selecting) this.selected = selected }.combinedClickable(
        interactionSource = press, indication = LocalIndication.current, hapticFeedbackEnabled = false,
        role = Role.Button,
        onClickLabel = if (selecting) null else stringResource(R.string.markdown_bundle_open),
        onLongClickLabel = if (selecting) null else stringResource(R.string.details_menu),
        onClick = onClick, onLongClick = onLongClick,
    )
}

/** What it is and what is inside: "Vault · 13 notes · 5 files". */
@Composable
internal fun vaultFacts(origin: MarkdownBundleOrigin, noteCount: Int?, otherFileCount: Int): String {
    val kind = stringResource(markdownOriginBadgeRes(origin))
    return if (noteCount == null) kind
    else stringResource(R.string.markdown_bundle_counts_combined, kind, markdownBundleSummaryLabel(noteCount, otherFileCount))
}

@Composable
internal fun vaultFacts(book: Book): String {
    val summary = rememberMarkdownBundleSummary(book)
    return vaultFacts(book.markdownBundleOrigin ?: MarkdownBundleOrigin.MDZIP, summary?.noteCount, summary?.otherFileCount ?: 0)
}

internal fun markdownOriginBadgeRes(origin: MarkdownBundleOrigin): Int = when (origin) {
    MarkdownBundleOrigin.VAULT -> R.string.markdown_vault_badge
    MarkdownBundleOrigin.BUNDLE -> R.string.markdown_bundle_badge
    MarkdownBundleOrigin.MDZIP -> R.string.markdown_mdzip_badge
}

internal fun markdownOriginFormatLabelRes(origin: MarkdownBundleOrigin): Int = when (origin) {
    MarkdownBundleOrigin.VAULT -> R.string.markdown_vault_format_label
    MarkdownBundleOrigin.BUNDLE -> R.string.markdown_bundle_format_label
    MarkdownBundleOrigin.MDZIP -> R.string.markdown_mdzip_format_label
}

internal fun markdownOriginRenameTitleRes(origin: MarkdownBundleOrigin): Int = when (origin) {
    MarkdownBundleOrigin.VAULT -> R.string.markdown_vault_rename_title
    MarkdownBundleOrigin.BUNDLE -> R.string.markdown_bundle_rename_title
    MarkdownBundleOrigin.MDZIP -> R.string.markdown_mdzip_rename_title
}

internal fun markdownOriginInfoContentsTitleRes(origin: MarkdownBundleOrigin): Int = when (origin) {
    MarkdownBundleOrigin.VAULT -> R.string.markdown_vault_info_contents
    MarkdownBundleOrigin.BUNDLE -> R.string.markdown_bundle_info_contents
    MarkdownBundleOrigin.MDZIP -> R.string.markdown_mdzip_info_contents
}
