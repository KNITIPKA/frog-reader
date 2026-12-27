package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion
import kotlin.math.abs

/**
 * One whole line from its beginning to its end: of the chapter, or of the book when that is asked for.
 * Material handles the gestures; its value and the drawn knob are the same place on the line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderProgressSlider(
    line: ReaderChapterLine,
    /** Under the finger or a scroll nothing is animated. */
    follows: Boolean,
    enabled: Boolean,
    colors: ReaderColors,
    interactionSource: MutableInteractionSource,
    label: String,
    progressDescription: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onScrubMotion: ((fraction: Float, trackPositionDp: Float) -> Unit)? = null,
    /** Another number means that the place has jumped and the knob travels there. Otherwise it goes along with the page. */
    jumps: Int = 0,
    chapters: ReaderBookChapters? = null,
    /** The line is that of the book, with a mark where each of its [chapters] begins. */
    showsChapters: Boolean = false,
) {
    val state = remember { SliderState() }
    val width = remember { floatArrayOf(0f) }
    val shown = readerProgressVisualFraction(line.shown)
    state.value = shown
    Slider(
        state = state,
        onValueChange = { value ->
            onValueChange(value)
            // Repeats within the same page are delivered too, so slowing down can clear the blur immediately.
            onScrubMotion?.invoke(value, value * width[0])
        },
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            width[0] = placeable.width.toDp().value
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }.semantics {
            contentDescription = label
            stateDescription = progressDescription
            progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
            setProgress { target ->
                if (!enabled || !target.isFinite() || target.coerceIn(0f, 1f) == line.shown) false
                else {
                    onValueChange(target.coerceIn(0f, 1f))
                    onValueChangeFinished()
                    true
                }
            }
        },
        thumb = { Spacer(Modifier.size(ProgressKnobWidth.dp, KnobHeldHeight)) },
        track = { ReaderProgressLine(line, jumps, follows, enabled, interactionSource, colors, chapters, showsChapters) },
    )
}

/** How far the knob still is from its place after a jump. The place itself moves freely meanwhile. */
private class KnobTravel(private var place: Float, private var jumps: Int) {
    var rest = Animatable(0f, .0005f)
        private set
    var velocity = 0f
        private set

    fun moveTo(place: Float, jumps: Int, follows: Boolean) = Snapshot.withoutReadObservation {
        if (follows) {
            if (rest.value != 0f) begin(0f, 0f)
        } else if (jumps != this.jumps) begin(this.place + rest.value - place, rest.velocity)
        this.place = place
        this.jumps = jumps
    }

    private fun begin(from: Float, velocity: Float) {
        rest = Animatable(from, .0005f)
        this.velocity = velocity
    }
}

@Composable
private fun ReaderProgressLine(
    line: ReaderChapterLine, jumps: Int, follows: Boolean, enabled: Boolean, touches: MutableInteractionSource, colors: ReaderColors,
    chapters: ReaderBookChapters?, showsChapters: Boolean,
) {
    val travel = remember { KnobTravel(line.shown, jumps) }
    travel.moveTo(line.shown, jumps, follows)
    val rest = travel.rest
    LaunchedEffect(rest) { rest.animateTo(0f, FrogMotion.quick(.0005f), travel.velocity) }
    val pressed by touches.collectIsPressedAsState()
    val dragged by touches.collectIsDraggedAsState()
    // It answers the finger by standing up.
    val knobHeight = animateDpAsState(if (pressed || dragged) KnobHeldHeight else KnobHeight, FrogMotion.quick(), label = "progressKnob")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var room by remember { mutableIntStateOf(0) }
    val roomDp = with(LocalDensity.current) { room.toDp().value } + ProgressKnobWidth
    val marks = remember(chapters, roomDp) { if (chapters == null || room == 0) emptyList() else readerChapterMarks(chapters, roomDp) }
    val presence = animateFloatAsState(if (showsChapters && enabled) 1f else 0f, FrogMotion.move(.002f), label = "chapterMarks")
    val marksTravel = remember { ReaderMarksTravel(marks) }
    marksTravel.moveTo(marks, seen = showsChapters)
    val marksDone = marksTravel.done
    LaunchedEffect(marksDone) { marksDone.animateTo(1f, FrogMotion.move(.002f)) }
    Canvas(
        // Material gives the track the room between the extreme places of the knob; the line reaches past them.
        Modifier.fillMaxWidth().height(KnobHeldHeight).onSizeChanged { room = it.width },
    ) {
        val overhang = ProgressKnobWidth.dp.toPx() / 2
        val width = (size.width + 2 * overhang).toDp().value
        val middle = size.height / 2
        val thick = LineThickness.toPx()
        fun x(dp: Float) = (dp.dp.toPx() - overhang).let { if (rtl) size.width - it else it }

        fun stroke(from: Float, to: Float, color: Color) {
            if (to <= from) return
            val left = minOf(x(from), x(to))
            val length = abs(x(to) - x(from))
            drawRoundRect(color, Offset(left, middle - thick / 2), Size(length, thick), CornerRadius(minOf(thick, length) / 2))
        }
        fun chapter(part: Float, presence: Float) {
            if (presence <= 0f) return
            val rail = ReaderProgressRail.of(width, part + rest.value)
            val progress = colors.progress.copy(alpha = colors.progress.alpha * presence)
            val track = colors.track.copy(alpha = colors.track.alpha * presence)
            if (!enabled) return stroke(rail.lineStart, rail.lineEnd, track)
            val clear = ProgressKnobWidth / 2 + ProgressKnobGap
            stroke(rail.lineStart, rail.knob - clear, progress)
            stroke(rail.knob + clear, rail.lineEnd, track)
            // The knob of the chapter that is left sinks into its line, the other one rises out of it.
            val height = thick + (knobHeight.value.toPx() - thick) * presence
            drawRoundRect(progress, Offset(x(rail.knob) - overhang, middle - height / 2), Size(2 * overhang, height), CornerRadius(overhang))
        }
        val risen = presence.value
        if (risen <= 0f) {
            chapter(line.part, 1f - line.change)
            chapter(line.next, line.change)
            return@Canvas
        }
        // Cut out of the line itself, so that nothing stands out of it and the bar is seen through.
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(-overhang, 0f, size.width + overhang, size.height), Paint())
            chapter(line.part, 1f - line.change)
            chapter(line.next, line.change)
            val rail = ReaderProgressRail.of(width, line.shown + rest.value)
            val markWidth = MarkWidth.toPx()
            marksTravel.forEach(marksDone.value) { _, place, size ->
                val at = ReaderProgressRail.of(width, place).knob
                // The knob passes over them: near it they close, and there is no line under it.
                val clear = (abs(at - rail.knob) - ProgressKnobWidth / 2 - ProgressKnobGap - MarkCrumb) / MarkDuck
                val open = size * clear.coerceIn(0f, 1f) * readerMarkRise(risen, place, line.shown)
                if (open > 0f) drawRect(
                    Color.Black, Offset(x(at) - markWidth / 2, middle - thick * open / 2), Size(markWidth, thick * open), blendMode = BlendMode.Clear,
                )
            }
            canvas.restore()
        }
    }
}

private val LineThickness = 6.dp
private val MarkWidth = 1.5.dp
/** Closer to the end of the line than this many dp a mark would only cut a crumb off it. */
private const val MarkCrumb = 4f
/** The way in dp on which it closes before that. */
private const val MarkDuck = 1.5f
private val KnobHeight = 20.dp
private val KnobHeldHeight = 26.dp
