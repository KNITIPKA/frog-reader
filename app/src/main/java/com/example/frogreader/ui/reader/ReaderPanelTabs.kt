package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion

/** What a section of a pull-up panel looks like in the strip on top of it. */
internal interface PanelTab {
    val label: Int
    val glyph: ReaderGlyph

    /** The open section fills its icon; otherwise the lines of the icon are written anew. */
    val fills: Boolean
}

/**
 * The sections of the pull-up panel of a book. Every icon has one small movement of its own, shown when its section
 * opens: folder up, lines written, ribbon dropped in, quotation marks opened.
 */
internal enum class ReaderPanelTab(override val label: Int, override val glyph: ReaderGlyph, override val fills: Boolean) : PanelTab {
    VAULT(R.string.reader_vault, TabGlyphs.Folder, true),
    CONTENTS(R.string.reader_contents, TabGlyphs.List, false),
    BOOKMARKS(R.string.reader_bookmarks, ReaderBookmarkGlyph, true),
    QUOTES(R.string.reader_quotes, TabGlyphs.Quote, true),
}

private object TabGlyphs {
    val Folder = ReaderGlyph(
        GlyphPart("M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
            on = GlyphPose(fill = 1f), push = Offset(0f, -4f)),
        mirrored = true,
    )
    val List = ReaderGlyph(
        GlyphPart("M3 5h.01M3 12h.01M3 19h.01"),
        GlyphPart("M8 5h13", off = GlyphPose(scaleX = .1f), pivot = Offset(7f, 5f)),
        GlyphPart("M8 12h13", off = GlyphPose(scaleX = -.25f, alpha = 0f), pivot = Offset(7f, 12f)),
        GlyphPart("M8 19h13", off = GlyphPose(scaleX = -.6f, alpha = -.4f), pivot = Offset(7f, 19f)),
        mirrored = true,
    )
    val Quote = ReaderGlyph(
        GlyphPart("M16 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
            on = GlyphPose(fill = 1f), push = Offset(2.4f, -2f), pushTurn = 14f),
        GlyphPart("M5 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
            on = GlyphPose(fill = 1f), push = Offset(-2.4f, -2f), pushTurn = -14f),
    )
}

/** The ribbon of a bookmark: an outline, filled where there is one. A push drops it further into the page. */
internal val ReaderBookmarkGlyph = ReaderGlyph(
    GlyphPart("M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1-1.496.868l-4.512-2.578a2 2 0 0 0-1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2-2z",
        on = GlyphPose(fill = 1f), push = Offset(0f, 5f)),
)

/** [on] is what the glyph shows at rest, [push] lasts for a moment after its section was opened. */
internal class TabMotion(private val fills: Boolean, private val state: State<Float>, val push: Animatable<Float, *>, private val written: Animatable<Float, *>) {
    val on: Float get() = if (fills) state.value else written.value
}

@Composable
internal fun rememberTabMotion(tab: PanelTab, selected: Boolean): TabMotion {
    val state = animateFloatAsState(if (selected) 1f else 0f, FrogMotion.quick(.004f), label = "panelTab")
    val push = remember { Animatable(0f, .005f) }
    val written = remember { Animatable(1f, .005f) }
    // The section a panel opens on was not chosen here: its icon stands still.
    var known by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (known == selected) return@LaunchedEffect
        known = selected
        if (!selected) {
            push.snapTo(0f)
            written.snapTo(1f)
        } else if (tab.fills) {
            push.animateTo(1f, FrogMotion.makeWay)
            push.animateTo(0f, FrogMotion.pop())
        } else {
            written.snapTo(0f)
            written.animateTo(1f, FrogMotion.move())
        }
    }
    return remember(state) { TabMotion(tab.fills, state, push, written) }
}

/**
 * Icon and word side by side; where a share is too narrow for both, the icon stands above the word. All sections
 * do the same, so the strip never mixes the two.
 */
@Composable
internal fun ReaderPanelTabs(tabs: List<PanelTab>, selected: Int, colors: ReaderColors, onSelect: (Int) -> Unit) {
    val motions = tabs.mapIndexed { index, tab -> key(tab) { rememberTabMotion(tab, index == selected) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val share = maxWidth / tabs.size
        val beside = share >= SideBySideShare * LocalDensity.current.fontScale.coerceAtLeast(1f)
        ReaderStrip(
            tabs.size, selected, colors, onSelect, edge = StripEdge.WHOLE, itemHeight = if (beside) 42.dp else 54.dp,
        ) { index, _, color ->
            val tab = tabs[index]
            val motion = motions[index]
            val icon: @Composable () -> Unit = {
                ReaderGlyphIcon(
                    tab.glyph, color, 17.dp,
                    on = { motion.on },
                    push = { motion.push.value },
                )
            }
            if (beside) Row(
                Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                icon()
                PanelChoiceText(stringResource(tab.label), color, Modifier.weight(1f, fill = false))
            } else Column(
                Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                icon()
                PanelChoiceText(stringResource(tab.label), color, style = PanelText.copy(fontSize = PanelHint.fontSize, lineHeight = PanelHint.lineHeight))
            }
        }
    }
}

/** Room for the longest of the words, its icon and the air around them. */
private val SideBySideShare = 112.dp
