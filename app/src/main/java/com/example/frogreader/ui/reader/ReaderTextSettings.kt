package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.BookChoice
import com.example.frogreader.R
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.PublisherStyle
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Margins are counted in the steps of their buttons, not in dp: 0 to 12. */
internal fun ReaderSettings.marginSteps(): Int = sideMarginDp / ReaderSettings.SIDE_MARGIN_STEP_DP

internal fun ReaderSettings.withMarginStep(by: Int): ReaderSettings = copy(
    pageMarginDp = ((marginSteps() + by) * ReaderSettings.SIDE_MARGIN_STEP_DP)
        .coerceIn(ReaderSettings.MIN_SIDE_MARGIN_DP, ReaderSettings.MAX_SIDE_MARGIN_DP),
)

/** What a book is adjusted by most often, in one group: the font, and four measures of equal weight. */
@Composable
internal fun ReaderTextSettings(
    settings: ReaderSettings,
    colors: ReaderColors,
    /** The style of the book while publisher's formatting is on. */
    book: PublisherStyle?,
    /** The gap the book itself asks for, in our steps, while publisher's formatting is on. */
    bookParagraphs: Int?,
    edits: ReaderPublisherEdits,
    rowModifier: (Int) -> Modifier = { Modifier },
    fonts: @Composable () -> Unit,
) {
    val lineHeight = book?.lineHeight ?: settings.lineHeight
    val paragraphs = bookParagraphs ?: settings.paragraphSpacing
    val cells: List<@Composable (Shape, Modifier) -> Unit> = listOf(
        { shape, modifier ->
            StepperCell(
                ReaderGlyphs.TextSize, Offset(.16f, .16f), stringResource(R.string.reader_font_size),
                settings.fontSizeSp, settings.fontSizeSp.roundToInt().toString(), 12f..32f, colors, shape, modifier,
                ReaderGlyphs.Minus, ReaderGlyphs.Plus, R.string.reader_decrease_font_size, R.string.reader_increase_font_size,
            ) { by -> edits.settings { it.copy(fontSizeSp = (it.fontSizeSp + by).coerceIn(12f, 32f)) } }
        },
        { shape, modifier ->
            StepperCell(
                ReaderGlyphs.Margins, Offset(-.2f, 0f), stringResource(R.string.reader_section_margins),
                settings.sideMarginDp.toFloat(), settings.marginSteps().toString(),
                ReaderSettings.MIN_SIDE_MARGIN_DP.toFloat()..ReaderSettings.MAX_SIDE_MARGIN_DP.toFloat(), colors, shape, modifier,
                ReaderGlyphs.Wider, ReaderGlyphs.Narrower, R.string.reader_decrease_side_margins, R.string.reader_increase_side_margins,
            ) { by -> edits.settings { it.withMarginStep(by) } }
        },
        { shape, modifier ->
            StepperCell(
                ReaderGlyphs.Lines, Offset(0f, .2f), stringResource(R.string.reader_line_height),
                lineHeight, "%.1f".format(LocalConfiguration.current.locales[0], lineHeight), 1.2f..2f, colors, shape, modifier,
                ReaderGlyphs.Closer, ReaderGlyphs.Apart, R.string.reader_decrease_line_spacing, R.string.reader_increase_line_spacing,
            ) { by ->
                edits.update(BookChoice.LINE_HEIGHT, dictated = book?.lineHeight != null) {
                    it.copy(lineHeight = ((it.lineHeight * 10).roundToInt() + by).coerceIn(12, 20) / 10f)
                }
            }
        },
        { shape, modifier ->
            StepperCell(
                ReaderGlyphs.Paragraphs, Offset(0f, .2f), stringResource(R.string.reader_paragraph_spacing),
                paragraphs.toFloat(), paragraphs.toString(), 0f..ReaderSettings.MAX_PARAGRAPH_SPACING.toFloat(), colors, shape, modifier,
                ReaderGlyphs.Closer, ReaderGlyphs.Apart, R.string.reader_decrease_paragraph_spacing, R.string.reader_increase_paragraph_spacing,
            ) { by ->
                edits.update(BookChoice.PARAGRAPH_SPACING, dictated = bookParagraphs != null) {
                    it.copy(paragraphSpacing = (it.paragraphSpacing + by).coerceIn(0, ReaderSettings.MAX_PARAGRAPH_SPACING))
                }
            }
        },
    )
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp * fontScale.coerceAtLeast(1f) || fontScale > 1.25f) 1 else 2
        SettingsGroup {
            Box(rowModifier(0)) { fonts() }
            cells.chunked(columns).forEachIndexed { index, row ->
                PanelSeam()
                val last = index == cells.size / columns - 1
                Row(rowModifier(1 + index), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEachIndexed { column, cell ->
                        val start = if (last && column == 0) PanelFillCorner else PanelFillSeamCorner
                        val end = if (last && column == columns - 1) PanelFillCorner else PanelFillSeamCorner
                        cell(RoundedCornerShape(PanelFillSeamCorner, PanelFillSeamCorner, end, start), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A name with its picture, and under it one plate with both buttons and the value between them. */
@Composable
private fun StepperCell(
    glyph: ReaderGlyph,
    /** Which way the picture beside the name grows with the value. */
    stretch: Offset,
    name: String,
    value: Float,
    text: String,
    range: ClosedFloatingPointRange<Float>,
    colors: ReaderColors,
    shape: Shape,
    modifier: Modifier,
    less: ReaderGlyph,
    more: ReaderGlyph,
    lessDescription: Int,
    moreDescription: Int,
    onStep: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val picture = remember { ReaderPush() }
    val lessPush = remember { ReaderPush() }
    val morePush = remember { ReaderPush() }
    fun step(by: Int) {
        scope.launch { picture.kick(by.toFloat()) }
        scope.launch { (if (by < 0) lessPush else morePush).kick(1f) }
        onStep(by)
    }
    Column(
        modifier.clip(RoundedCornerShape(PanelSeamCorner)).background(colors.tile).padding(start = 5.dp, end = 5.dp, top = 9.dp, bottom = 5.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReaderGlyphIcon(glyph, colors.accent, ReaderGlyphSize, push = { picture.value }, stretch = stretch)
            Text(
                name, style = PanelText.copy(fontSize = 14.sp, lineHeight = 20.sp), color = colors.onChrome, maxLines = 1,
                overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(11.sp, 14.sp, .5.sp), modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth().clip(shape).background(colors.controlButton), verticalAlignment = Alignment.CenterVertically) {
            ReaderStepperButton(colors, value > range.start, stringResource(lessDescription), shape, { step(-1) }, Modifier.weight(1f)) {
                ReaderGlyphIcon(less, colors.accent, 22.dp, push = { lessPush.value }, stretch = if (less === ReaderGlyphs.Minus) Offset(-.3f, 0f) else Offset.Zero)
            }
            SteppedValue(value, text, colors, Modifier.width(40.dp))
            ReaderStepperButton(colors, value < range.endInclusive, stringResource(moreDescription), shape, { step(1) }, Modifier.weight(1f)) {
                ReaderGlyphIcon(more, colors.accent, 22.dp, push = { morePush.value })
            }
        }
    }
}

/** A larger number comes from below, a smaller one from above; the old one makes way first. */
@Composable
private fun SteppedValue(value: Float, text: String, colors: ReaderColors, modifier: Modifier) {
    AnimatedContent(
        targetState = value to text,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        contentKey = { it.second },
        contentAlignment = Alignment.Center,
        transitionSpec = {
            val side = if (targetState.first >= initialState.first) 1 else -1
            ContentTransform(
                slideInVertically(FrogMotion.moveOffset) { side * it / 2 } + fadeIn(FrogMotion.takeOver),
                slideOutVertically(FrogMotion.moveOffset) { -side * it / 3 } + fadeOut(FrogMotion.makeWay),
                sizeTransform = SizeTransform(clip = false),
            )
        },
        label = "steppedValue",
    ) { (_, shown) ->
        Box(contentAlignment = Alignment.Center) {
            Text(
                shown, Modifier.fillMaxWidth(), color = colors.onChrome, textAlign = TextAlign.Center, maxLines = 1,
                style = PanelText.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                autoSize = TextAutoSize.StepBased(11.sp, 17.sp, .5.sp),
            )
        }
    }
}
