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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.folderAccent
import java.util.Random

private val CoverLabelWidth = 32.dp
private val coverTints = listOf(FolderColor.SAGE, FolderColor.BLUE, FolderColor.VIOLET, FolderColor.ROSE, FolderColor.AMBER)

internal data class VaultPattern(val base: FolderColor, val crest: Float, val left: Float, val right: Float)

/** Stable across renaming, edits to notes and sorting. */
internal fun vaultPattern(id: String): VaultPattern {
    val random = Random(id.fold(0L) { seed, char -> seed * 131 + char.code })
    return VaultPattern(
        base = coverTints[random.nextInt(coverTints.size)],
        crest = .25f + random.nextFloat() * .5f,
        left = .24f + random.nextFloat() * .32f,
        right = .24f + random.nextFloat() * .32f,
    )
}

internal class VaultCoverColors(scheme: ColorScheme, tint: FolderColor) {
    val accent = scheme.folderAccent(tint)
    val top = lerp(scheme.cardSurface, accent, .32f)
    val bottom = lerp(scheme.cardSurface, accent, .14f)
    val ink = lerp(accent, scheme.onSurface, .55f)
}

internal fun vaultCoverIcon(origin: MarkdownBundleOrigin): Int = when (origin) {
    MarkdownBundleOrigin.VAULT -> R.drawable.ic_fr_waypoints
    MarkdownBundleOrigin.MDZIP -> R.drawable.ic_fr_archive
    MarkdownBundleOrigin.BUNDLE -> R.drawable.ic_fr_notebook_text
}

internal fun vaultCoverExtension(origin: MarkdownBundleOrigin): String = when (origin) {
    MarkdownBundleOrigin.VAULT, MarkdownBundleOrigin.BUNDLE -> ".md"
    MarkdownBundleOrigin.MDZIP -> ".md.zip"
}

@Composable
internal fun VaultCover(origin: MarkdownBundleOrigin, id: String, contentDescription: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val pattern = remember(id) { vaultPattern(id) }
    val colors = remember(scheme, pattern.base) { VaultCoverColors(scheme, pattern.base) }
    BoxWithConstraints(Modifier.fillMaxSize().vaultBackground(colors, pattern), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, maxHeight)
        val showLabel = width >= CoverLabelWidth
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(width * .035f),
        ) {
            val iconWidth = if (showLabel) (width * .29f).coerceAtLeast(16.dp) else width * .56f
            Icon(frogIcon(vaultCoverIcon(origin)), contentDescription, Modifier.size(iconWidth), tint = colors.ink)
            if (showLabel) {
                // Scale the extension with the artwork, leaving room for the full ".md.zip" in list rows.
                val size = with(LocalDensity.current) { (width * .14f).coerceAtLeast(9.dp).toSp() }
                Text(
                    vaultCoverExtension(origin), Modifier.clearAndSetSemantics {},
                    color = colors.ink, fontSize = size, lineHeight = size * 1.2f,
                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
        }
    }
}

/** Cache the curves at cover size. Fewer lines keep small thumbnails legible. */
private fun Modifier.vaultBackground(colors: VaultCoverColors, pattern: VaultPattern) = drawWithCache {
    val fill = Brush.verticalGradient(listOf(colors.top, colors.bottom))
    val w = size.width
    // Keep the lines outside the extension, even on a compact list row.
    val h = size.height * if (size.minDimension < 60.dp.toPx()) .48f else .9f
    val count = (w / 8.dp.toPx()).toInt().coerceIn(4, 16)
    val stroke = Stroke((w * .0037f).coerceAtLeast(1f))
    val peak = pattern.crest
    val tangent = Offset(w * minOf(peak, 1f - peak) * .6f, h * .04f)
    val paths = List(count) { index ->
        val t = index.toFloat() / (count - 1)
        val crest = Offset(w * peak, h * (-.08f + t * .24f))
        Path().apply {
            moveTo(-w * .08f, h * (pattern.left - .36f * (1f - t)))
            cubicTo(
                w * peak * .64f, h * (pattern.left - .08f - .36f * (1f - t)),
                crest.x - tangent.x, crest.y - tangent.y,
                crest.x, crest.y,
            )
            cubicTo(
                crest.x + tangent.x, crest.y + tangent.y,
                w * .93f, h * (pattern.right - .07f - .36f * (1f - t)),
                w * 1.08f, h * (pattern.right - .36f * (1f - t)),
            )
        }
    }
    onDrawBehind {
        drawRect(fill)
        repeat(2) { end ->
            rotate(end * 180f) {
                paths.forEachIndexed { i, path ->
                    drawPath(path, colors.accent, alpha = .2f + .24f * i / count, style = stroke)
                }
            }
        }
    }
}

@Composable
internal fun VaultGridTile(
    id: String,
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
            VaultCover(origin, id, contentDescription = stringResource(markdownOriginBadgeRes(origin)))
            SelectionMark(selecting, selected, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        LibraryCaption(title, markdownBundleSummaryLabel(summary?.noteCount, summary?.otherFileCount ?: 0), columns, folder = true)
    }
}

/** The same row a book has in the list. */
@Composable
internal fun VaultListRow(
    id: String,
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
            VaultCover(origin, id)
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
