package com.example.frogreader.ui.reader

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.width
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.motion.pressScale

internal val SelectionMenuShape = RoundedCornerShape(24.dp)
internal val SelectionMenuWidth = 312.dp

private val EdgePadding = 6.dp
private val LabelPadding = 2.dp

/** Shows only under a finger: the menu is one plain surface, without tiles or lines. */
private val ButtonShape = RoundedCornerShape(18.dp)

private class MenuAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit, val description: String = label)

/**
 * What can be done with selected text, the same in books and PDF. A color saves the quote at once, so there is
 * no separate button for it. [current] is the color the text already has. Without [noteLabel] there is no Note.
 */
@Composable
internal fun SelectionMenu(
    colors: ReaderColors,
    current: QuoteColor?,
    onColor: (QuoteColor) -> Unit,
    onSearch: () -> Unit,
    onDefine: () -> Unit,
    onTranslate: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    noteLabel: String? = null,
    onNote: () -> Unit = {},
    deleteLabel: String? = null,
    onDelete: () -> Unit = {},
) {
    val palette = remember(colors) { selectionMenuPalette(colors) }
    val actions = listOfNotNull(
        MenuAction(R.drawable.ic_fr_search, stringResource(R.string.selection_search), onSearch),
        MenuAction(R.drawable.ic_fr_book_open, stringResource(R.string.selection_define), onDefine),
        MenuAction(R.drawable.ic_fr_languages, stringResource(R.string.selection_translate), onTranslate),
        noteLabel?.let { MenuAction(R.drawable.ic_fr_notebook_pen, stringResource(R.string.selection_note), onNote, it) },
        MenuAction(R.drawable.ic_fr_copy, stringResource(R.string.selection_copy), onCopy),
    )
    BoxWithConstraints(modifier.widthIn(max = SelectionMenuWidth)) {
        // Words that do not fit in one row get two, so that none is cut.
        val style = menuLabelStyle()
        val measurer = rememberTextMeasurer()
        val widest = with(LocalDensity.current) { actions.maxOf { measurer.measure(it.label, style).size.width }.toDp() } + LabelPadding * 2
        val columns = if (widest <= (maxWidth - EdgePadding * 2) / actions.size) actions.size else (actions.size + 1) / 2
        Column(
            // A short landscape screen scrolls the menu instead of cutting it.
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(EdgePadding),
        ) {
            actions.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { row.forEach { ActionButton(it, palette) } }
            }
            QuoteSwatches(colors, current, onColor, Modifier)
            deleteLabel?.let { DeleteRow(it, onDelete) }
        }
    }
}

private val SwatchSize = 30.dp

/** One dot for every quote color. The one in use carries a check mark. */
@Composable
internal fun QuoteSwatches(colors: ReaderColors, current: QuoteColor?, onColor: (QuoteColor) -> Unit, modifier: Modifier = Modifier) =
    QuoteSwatches(colors::quoteInk, colors.chrome, current, onColor, modifier)

@Composable
internal fun QuoteSwatches(ink: (QuoteColor) -> Color, check: Color, current: QuoteColor?, onColor: (QuoteColor) -> Unit,
    modifier: Modifier = Modifier) = Row(modifier) {
    QuoteColor.entries.forEach { color ->
        QuoteSwatch(ink(color), check, color, color == current, SwatchSize, { onColor(color) }, Modifier.weight(1f).height(54.dp))
    }
}

private val GroupSwatch = 28.dp
private val GroupGap = 12.dp
internal val SwatchGroupWidth = GroupSwatch * QuoteColor.entries.size + GroupGap * (QuoteColor.entries.size - 1)

/** The dots as one close group. Their targets meet halfway and reach past the group, whose own edges are those of the outer dots. */
@Composable
internal fun QuoteSwatchGroup(ink: (QuoteColor) -> Color, check: Color, current: QuoteColor?, onColor: (QuoteColor) -> Unit,
    modifier: Modifier = Modifier) = Row(modifier.width(SwatchGroupWidth).wrapContentWidth(unbounded = true)) {
    QuoteColor.entries.forEach { color ->
        QuoteSwatch(ink(color), check, color, color == current, GroupSwatch, { onColor(color) }, Modifier.size(GroupSwatch + GroupGap, 48.dp))
    }
}

@Composable
private fun QuoteSwatch(ink: Color, check: Color, color: QuoteColor, selected: Boolean, size: Dp, onClick: () -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val name = quoteColorLabel(color)
    Box(
        modifier.pressScale(source)
            .selectable(selected, source, ripple(bounded = false, radius = 24.dp), role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size).background(ink, CircleShape), contentAlignment = Alignment.Center) {
            // The panel color reads on every quote color: ThemePaletteTest checks the pair.
            if (selected) Icon(painterResource(R.drawable.ic_fr_check), null, Modifier.size(18.dp), tint = check)
        }
    }
}

@Composable
private fun RowScope.ActionButton(action: MenuAction, palette: SelectionMenuPalette) {
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).fillMaxHeight().pressScale(source).clip(ButtonShape)
            .clickable(source, ripple(), role = Role.Button, onClick = action.onClick)
            .semantics { if (action.description != action.label) contentDescription = action.description }
            .heightIn(min = 68.dp).padding(horizontal = LabelPadding, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(action.icon), null, Modifier.size(22.dp), tint = palette.icon)
        Text(action.label, style = menuLabelStyle(),
            color = palette.label, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun menuLabelStyle() = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)

@Composable
private fun DeleteRow(label: String, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.error
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(source).clip(ButtonShape)
            .clickable(source, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_fr_trash_2), null, Modifier.size(20.dp), tint = ink)
        Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold, color = ink)
    }
}

/** "Quote in blue", for a screen reader. */
@Composable
internal fun quoteColorLabel(color: QuoteColor): String = stringResource(R.string.quote_in_color, stringResource(color.labelRes))

private val QuoteColor.labelRes: Int
    get() = when (this) {
        QuoteColor.DEFAULT -> R.string.quote_color_default
        QuoteColor.BLUE -> R.string.quote_color_blue
        QuoteColor.ROSE -> R.string.quote_color_rose
        QuoteColor.AMBER -> R.string.quote_color_amber
        QuoteColor.VIOLET -> R.string.quote_color_violet
    }

@Immutable
internal data class SelectionMenuPalette(val container: Color, val icon: Color, val label: Color)

internal fun selectionMenuPalette(colors: ReaderColors): SelectionMenuPalette {
    val dark = colors.background.luminance() < 0.5f
    // A step away from the page in every theme, so the menu needs no outline.
    val container = if (dark) colors.accent.copy(alpha = 0.05f).compositeOver(colors.controlStrong.compositeOver(colors.chrome))
    else colors.control.compositeOver(colors.chrome)
    return SelectionMenuPalette(container, icon = colors.accent, label = colors.onChrome)
}
