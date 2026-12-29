package com.example.frogreader.ui.reader

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Says once that the number in the bar switches its line between the book and the chapter: to a new reader over the first
 * book, and to everybody who had the app before the line could do that. Remembered on the phone and not in backups.
 */
@Stable
internal class ReaderLineHint(private val prefs: SharedPreferences) {
    var shown by mutableStateOf(false)
        private set
    /** The middle of the number in the window: the hint points at it. */
    var target by mutableFloatStateOf(Float.NaN)

    /** Counts as seen only after it stood long enough to be read. Bars put away sooner bring it back next time. */
    suspend fun offer(possible: Boolean) {
        shown = false
        if (!possible || prefs.getBoolean(Seen, false)) return
        delay(SettleMillis)
        shown = true
        delay(ReadMillis)
        remember()
    }

    /** The number was pressed, or the hint itself. */
    fun understood() {
        shown = false
        remember()
    }

    private fun remember() {
        if (!prefs.getBoolean(Seen, false)) prefs.edit { putBoolean(Seen, true) }
    }

    companion object {
        private const val SettleMillis = 450L
        private const val ReadMillis = 2_500L
        private const val Seen = "line_switch"

        fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("reader_hints", Context.MODE_PRIVATE)
    }
}

@Composable
internal fun rememberReaderLineHint(possible: Boolean): ReaderLineHint {
    val context = LocalContext.current.applicationContext
    val hint = remember(context) { ReaderLineHint(ReaderLineHint.prefs(context)) }
    LaunchedEffect(hint, possible) { hint.offer(possible) }
    return hint
}

/** Stands right over the bar. Only the bubble itself takes a touch, the page around it can still be turned. */
@Composable
internal fun ReaderLineHintBubble(hint: ReaderLineHint, colors: ReaderColors, modifier: Modifier = Modifier) {
    val presence by animateFloatAsState(if (hint.shown) 1f else 0f, FrogMotion.quick(.002f), label = "lineHint")
    if (!hint.shown && presence == 0f) return
    val left = remember { mutableFloatStateOf(0f) }
    val tail = remember { mutableFloatStateOf(0f) }
    val fill = colors.accent
    Layout(
        content = {
            Text(
                stringResource(R.string.reader_line_hint),
                Modifier
                    .graphicsLayer {
                        alpha = presence.coerceIn(0f, 1f)
                        val scale = .86f + .14f * presence
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(if (size.width > 0f) tail.floatValue / size.width else .5f, 1f)
                    }
                    .drawBehind {
                        val half = TailWidth.toPx() / 2
                        val x = tail.floatValue
                        drawPath(Path().apply {
                            moveTo(x - half, size.height - 1f)
                            lineTo(x + half, size.height - 1f)
                            lineTo(x, size.height + TailHeight.toPx())
                            close()
                        }, fill)
                    }
                    .background(fill, BubbleShape)
                    .then(
                        if (hint.shown) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = hint::understood)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                        else Modifier,
                    )
                    .widthIn(max = 250.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                color = colors.onAccent, style = PanelText.copy(lineBreak = LineBreak.Heading),
            )
        },
        modifier = modifier.onGloballyPositioned { left.floatValue = it.positionInWindow().x },
    ) { measurables, constraints ->
        val edge = EdgeGap.roundToPx()
        val bubble = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - edge * 2).coerceAtLeast(0)))
        layout(constraints.maxWidth, bubble.height + (TailHeight + BarGap).roundToPx()) {
            val middle = (hint.target - left.floatValue).takeIf(Float::isFinite) ?: (constraints.maxWidth / 2f)
            val x = (middle - bubble.width / 2f).roundToInt().coerceIn(edge, maxOf(edge, constraints.maxWidth - edge - bubble.width))
            val corner = (BubbleCorner + TailWidth / 2).toPx()
            tail.floatValue = (middle - x).coerceIn(minOf(corner, bubble.width / 2f), maxOf(bubble.width - corner, bubble.width / 2f))
            bubble.place(x, 0)
        }
    }
}

private val BubbleCorner = 16.dp
private val BubbleShape = RoundedCornerShape(BubbleCorner)
private val TailWidth = 16.dp
private val TailHeight = 8.dp
private val BarGap = 4.dp
private val EdgeGap = 12.dp
