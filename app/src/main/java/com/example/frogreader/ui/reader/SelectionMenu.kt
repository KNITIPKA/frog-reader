package com.example.frogreader.ui.reader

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.motion.pressScale

internal val SelectionMenuShape = RoundedCornerShape(24.dp)
internal val SelectionMenuWidth = 312.dp

private val EdgePadding = 6.dp

/** Shows only under a finger: the menu is one plain surface, without tiles or lines. */
private val ButtonShape = RoundedCornerShape(18.dp)

private class MenuAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * What can be done with selected text, the same in books and PDF. A color saves the quote at once, so there is
 * no separate button for it. [current] is the color the text already has.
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
    onAddNote: (() -> Unit)? = null,
    deleteLabel: String? = null,
    onDelete: () -> Unit = {},
) {
    val palette = remember(colors) { selectionMenuPalette(colors) }
    val actions = listOf(
        MenuAction(R.drawable.ic_fr_search, stringResource(R.string.selection_search), onSearch),
        MenuAction(R.drawable.ic_fr_book_open, stringResource(R.string.selection_define), onDefine),
        MenuAction(R.drawable.ic_fr_languages, stringResource(R.string.selection_translate), onTranslate),
        MenuAction(R.drawable.ic_fr_copy, stringResource(R.string.selection_copy), onCopy),
    )
    BoxWithConstraints(modifier.widthIn(max = SelectionMenuWidth)) {
        // Large text gets two rows of two, so that no word is cut.
        val cell = (maxWidth - EdgePadding * 2) / 4
        val columns = if (cell < 60.dp * LocalDensity.current.fontScale) 2 else 4
        Column(
            // A short landscape screen scrolls the menu instead of cutting it.
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(EdgePadding),
        ) {
            actions.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { row.forEach { ActionButton(it, palette) } }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                QuoteSwatches(colors, current, onColor, Modifier.weight(5f))
                if (onAddNote != null) NoteButton(palette, onAddNote, Modifier.weight(1f))
            }
            if (deleteLabel != null) DeleteButton(deleteLabel, onDelete)
        }
    }
}

/** One dot for every quote color. The one in use carries a check mark. */
@Composable
internal fun QuoteSwatches(colors: ReaderColors, current: QuoteColor?, onColor: (QuoteColor) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier) {
        QuoteColor.entries.forEach { color ->
            val source = remember { MutableInteractionSource() }
            val name = stringResource(R.string.quote_in_color, stringResource(color.labelRes))
            val selected = color == current
            Box(
                Modifier.weight(1f).height(54.dp).pressScale(source)
                    .selectable(selected, source, ripple(bounded = false, radius = 24.dp), role = Role.RadioButton) { onColor(color) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(30.dp).background(colors.quoteInk(color), CircleShape), contentAlignment = Alignment.Center) {
                    // The panel color reads on every quote color: ThemePaletteTest checks the pair.
                    if (selected) Icon(painterResource(R.drawable.ic_fr_check), null, Modifier.size(18.dp), tint = colors.chrome)
                }
            }
        }
    }
}

@Composable
private fun RowScope.ActionButton(action: MenuAction, palette: SelectionMenuPalette) {
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).fillMaxHeight().pressScale(source).clip(ButtonShape)
            .clickable(source, ripple(), role = Role.Button, onClick = action.onClick)
            .heightIn(min = 68.dp).padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(action.icon), null, Modifier.size(22.dp), tint = palette.icon)
        Text(action.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            color = palette.label, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoteButton(palette: SelectionMenuPalette, onClick: () -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.height(54.dp).pressScale(source)
            .clickable(source, ripple(bounded = false, radius = 24.dp), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_fr_notebook_pen), stringResource(R.string.pdf_selection_add_note),
            Modifier.size(22.dp), tint = palette.icon)
    }
}

@Composable
private fun DeleteButton(label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val ink = MaterialTheme.colorScheme.error
    Row(
        Modifier.fillMaxWidth().pressScale(source).clip(ButtonShape)
            .clickable(source, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_fr_trash_2), null, Modifier.size(20.dp), tint = ink)
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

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
