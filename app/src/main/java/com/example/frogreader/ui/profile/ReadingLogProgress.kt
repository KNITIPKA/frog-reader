package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.components.EditorLabel
import com.example.frogreader.ui.components.FrogSlider
import com.example.frogreader.ui.library.fieldOutline
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.progressFill
import com.example.frogreader.ui.theme.cardInsetSurface
import kotlin.math.roundToInt

/** The page reached in a book of [pages] pages. */
internal fun readingLogPage(fraction: Float?, pages: Int?): Int? =
    if (fraction == null || pages == null || pages <= 0) null else (fraction * pages).roundToInt().coerceIn(0, pages)

/**
 * The progress of the book this reading is open in: a fact, not a field. The reader moves with
 * the book, and a control here would silently move the reader's page.
 */
@Composable
internal fun ProgressFact(percent: Int, pages: Int, stopped: Boolean) {
    val colors = MaterialTheme.colorScheme
    val ink = progressInk(stopped)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorLabel(progressLabel(stopped))
        Text(if (pages > 0) stringResource(R.string.book_info_page_of, (pages * percent / 100f).roundToInt().coerceIn(1, pages), pages) else "",
            Modifier.weight(1f), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
        Text("$percent%", fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-.3).sp, fontWeight = FontWeight.Bold, color = ink,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
    }
    Box(Modifier.padding(top = 12.dp, bottom = 2.dp).fillMaxWidth().height(7.dp).progressFill(percent / 100f, ink, colors.cardInsetSurface))
}

/**
 * How far a remembered reading went. A page, the number of pages and a percentage say the same thing: any of them
 * can be typed and the others follow. The slider is for those who only remember roughly.
 */
@Composable
internal fun ProgressChoice(fraction: Float?, pages: Int?, stopped: Boolean, enabled: Boolean, onChange: (fraction: Float?, pages: Int?) -> Unit) {
    val haptics = LocalFrogHaptics.current
    val focus = LocalFocusManager.current
    val ink = progressInk(stopped)
    val label = progressLabel(stopped)
    val percent = ((fraction ?: 0f) * 100).roundToInt()
    // The page as it was typed. It outlives a change of the total, which a percentage chosen by hand does not need.
    var typedPage by rememberSaveable { mutableStateOf(readingLogPage(fraction, pages)) }

    EditorLabel(label, Modifier.padding(bottom = 10.dp))
    val page: @Composable (Modifier) -> Unit = {
        NumberTile(stringResource(R.string.reading_log_page), if (pages == null) typedPage else readingLogPage(fraction, pages),
            pages ?: ReadingLogEntry.MAX_PAGES, it, enabled) { number ->
            typedPage = number
            if (pages != null) onChange((number ?: 0) / pages.toFloat(), pages)
        }
    }
    val total: @Composable (Modifier) -> Unit = {
        NumberTile(stringResource(R.string.reading_log_total_pages), pages, ReadingLogEntry.MAX_PAGES, it, enabled) { number ->
            val count = number?.takeIf { value -> value > 0 }
            // Half of a number is typed on the way to it: a total below the page is not one yet.
            onChange(typedPage?.takeIf { known -> count != null && known <= count }?.let { known -> known / count!!.toFloat() } ?: fraction, count)
        }
    }
    val share: @Composable (Modifier) -> Unit = {
        NumberTile(stringResource(R.string.reading_log_percent), percent, 100, it, enabled, suffix = "%", last = true) { number ->
            typedPage = null
            onChange((number ?: 0) / 100f, pages)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 260.dp || LocalDensity.current.fontScale > 1.3f) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { page(Modifier.weight(1f)); total(Modifier.weight(1f)) }
            share(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            page(Modifier.weight(1f)); total(Modifier.weight(1f)); share(Modifier.weight(1f))
        }
    }
    Unfolding(Unit.takeIf { pages == null && (typedPage ?: 0) > 0 }) {
        Text(stringResource(R.string.reading_log_total_pages_hint), Modifier.padding(top = 10.dp), fontSize = 13.sp, lineHeight = 18.sp,
            letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val steps = pages ?: 100
    val step = readingLogPage(fraction, steps) ?: 0
    FrogSlider(step.toFloat(), 0f..steps.toFloat(), label, "$percent%", {
        val next = it.roundToInt().coerceIn(0, steps)
        if (next != step) {
            focus.clearFocus()
            if (next * 20 / steps != step * 20 / steps) haptics.detent()
            typedPage = next.takeIf { pages != null }
            onChange(next / steps.toFloat(), pages)
        }
    // The knob needs a taller strip than it fills; the card's own padding is enough under it.
    }, Modifier.padding(top = 4.dp).layout { measurable, limits ->
        val placed = measurable.measure(limits)
        layout(placed.width, placed.height - 10.dp.roundToPx()) { placed.place(0, 0) }
    }, enabled = enabled, ink = ink)
}

@Composable
private fun progressLabel(stopped: Boolean) =
    stringResource(if (stopped) R.string.reading_log_stopped_at else R.string.book_details_reading_progress)

@Composable
private fun progressInk(stopped: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    val ink by animateColorAsState(if (stopped) colors.onSurfaceVariant else colors.primary, FrogMotion.fade(), label = "progress ink")
    return ink
}

/** A number in a tile like those of the dates. A tap selects it whole, so typing replaces it. */
@Composable
private fun NumberTile(
    label: String, value: Int?, max: Int, modifier: Modifier, enabled: Boolean, suffix: String = "",
    last: Boolean = false, onValue: (Int?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > .5f
    var focused by remember { mutableStateOf(false) }
    // Moving the cursor there is the tap's second half, not a wish of its own.
    var arriving by remember { mutableStateOf(false) }
    if (arriving) LaunchedEffect(Unit) { withFrameNanos {}; arriving = false }
    var typed by remember { mutableStateOf(TextFieldValue()) }
    val text = value?.toString().orEmpty()
    val style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = colors.onSurface, fontFeatureSettings = "tnum")
    BasicTextField(
        value = if (focused) typed else TextFieldValue(text),
        onValueChange = { next ->
            val number = next.text.filter(Char::isDigit).trimStart('0').ifEmpty { if (next.text.any(Char::isDigit)) "0" else "" }.toLongOrNull()
            when {
                next.text == (if (focused) typed.text else text) -> if (!arriving) typed = next
                number != null && number > max -> Unit
                else -> {
                    val clean = number?.toString().orEmpty()
                    typed = if (clean == next.text) next else TextFieldValue(clean, TextRange(clean.length))
                    onValue(number?.toInt())
                }
            }
        },
        modifier = modifier.semantics { contentDescription = label }.onFocusChanged {
            if (it.isFocused && !focused) {
                typed = TextFieldValue(text, TextRange(0, text.length))
                arriving = true
            }
            focused = it.isFocused
        },
        enabled = enabled, singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        visualTransformation = remember(suffix) { if (suffix.isEmpty()) VisualTransformation.None else Suffix(suffix) },
        decorationBox = { field ->
            Column(Modifier.heightIn(min = 66.dp).background(colors.cardInsetSurface, RoundedCornerShape(15.dp))
                .fieldOutline(if (focused) colors.primary else if (light) colors.outlineVariant.copy(alpha = .45f) else Color.Transparent,
                    if (focused) 1.5.dp else 1.dp, 15.dp)
                .padding(horizontal = 13.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, Modifier.fillMaxWidth(), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // As wide as the tile: a field no wider than its digits pushes them aside to fit the cursor.
                Box(Modifier.fillMaxWidth()) {
                    if (!focused && text.isEmpty()) Text("–", style = style, color = colors.onSurfaceVariant)
                    field()
                }
            }
        },
    )
}

/** Drawn after the number, out of the cursor's reach. */
private class Suffix(private val text: String) : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(text + AnnotatedString(this.text), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset
        override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(text.length)
    })
}
