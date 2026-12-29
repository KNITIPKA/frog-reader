package com.example.frogreader.ui.reader.pdf

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.reader.GlyphPart
import com.example.frogreader.ui.reader.ReaderGlyph
import com.example.frogreader.ui.reader.ReaderGlyphIcon
import com.example.frogreader.ui.reader.ReaderPanelTab
import com.example.frogreader.ui.reader.rememberTabMotion
import kotlinx.coroutines.launch

/** The icons of the bottom bar. Contents and Saved are those of the panel of a book and move the same way. */
internal enum class PdfBarIcon(internal val glyph: ReaderGlyph, internal val tab: ReaderPanelTab? = null) {
    CONTENTS(ReaderPanelTab.CONTENTS.glyph, ReaderPanelTab.CONTENTS),
    SAVED(ReaderPanelTab.BOOKMARKS.glyph, ReaderPanelTab.BOOKMARKS),
    SEARCH(PdfBarGlyphs.Search),
    SETTINGS(PdfBarGlyphs.Settings),
}

/** Shapes from Lucide 1.17.0, as in `ReaderGlyphs`. */
private object PdfBarGlyphs {
    val Search = ReaderGlyph(
        GlyphPart("m21 21-4.34-4.34M3 11a8 8 0 1 0 16 0a8 8 0 1 0-16 0", push = Offset(-1.5f, -1.5f), pushTurn = -24f),
    )
    val Settings = ReaderGlyph(
        GlyphPart("M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0"),
    )
}

/**
 * Gives way under the finger like the buttons of the book reader, without a plate of its own. The button whose panel
 * is open takes the accent. [turn] rotates the icon together with that panel.
 */
@Composable
internal fun PdfBarButton(
    icon: PdfBarIcon,
    label: String,
    colors: PdfToolbarColors,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    turn: () -> Float = { 0f },
) {
    val source = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val swing = remember { Animatable(0f, .005f) }
    val motion = icon.tab?.let { rememberTabMotion(it, selected) }
    val ink by animateColorAsState(if (selected) colors.selectedInk else colors.ink, FrogMotion.fade(), label = "pdfBarButton")
    Column(
        modifier.fillMaxHeight().pressScale(source)
            .semantics { this.selected = selected }
            .clickable(source, indication = null, role = Role.Button) {
                if (motion == null) scope.launch {
                    swing.animateTo(1f, FrogMotion.makeWay)
                    swing.animateTo(0f, FrogMotion.pop())
                }
                onClick()
            }
            .padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        ReaderGlyphIcon(
            icon.glyph, ink, 22.dp,
            on = { motion?.on ?: 1f }, push = { motion?.push?.value ?: swing.value }, turn = turn,
        )
        Text(
            label,
            color = ink,
            style = MaterialTheme.typography.labelMedium,
            lineHeight = 1.12.em,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            // One word each: with large system text it shrinks instead of breaking in two.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
        )
    }
}

/** Current page over the total; opens the bottom field in page mode. */
@Composable
internal fun PdfPageIndicator(
    page: Int,
    pageCount: Int,
    colors: PdfToolbarColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scrubbing: Boolean = false,
) {
    val description = stringResource(if (scrubbing) R.string.pdf_scrub_page_count else R.string.pdf_page_indicator, page + 1, pageCount)
    val source = remember { MutableInteractionSource() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(52.dp, 64.dp).pressScale(source)
                .background(colors.counterTint, RoundedCornerShape(18.dp))
                .clickable(source, indication = null, enabled = !scrubbing, role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.padding(horizontal = 4.dp, vertical = 4.dp).clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "${page + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    lineHeight = 1.08.em, color = colors.counterInk, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 20.sp, stepSize = 0.5.sp),
                    modifier = Modifier.weight(1f, fill = false),
                )
                HorizontalDivider(Modifier.padding(vertical = 3.dp).width(26.dp), thickness = 1.dp,
                    color = colors.counterInk.copy(alpha = 0.55f))
                Text(
                    "$pageCount", style = MaterialTheme.typography.labelMedium,
                    lineHeight = 1.08.em, color = colors.counterInk, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                    modifier = Modifier.weight(0.8f, fill = false),
                )
            }
        }
    }
}
