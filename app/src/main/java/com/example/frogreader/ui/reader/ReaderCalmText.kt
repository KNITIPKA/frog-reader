package com.example.frogreader.ui.reader

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.motion.FrogMotion

/** The digits that differ between two phrases: from [start] to [endBefore] in the old one, to [endNow] in the new one. */
internal data class ReaderChangedDigits(val start: Int, val endBefore: Int, val endNow: Int)

/** Null when anything but numbers differs. The two numbers of "29/361" may change together. */
internal fun readerChangedDigits(before: String, now: String): ReaderChangedDigits? {
    val start = before.commonPrefixWith(now).length
    val tail = before.drop(start).commonSuffixWith(now.drop(start)).length
    val change = ReaderChangedDigits(start, before.length - tail, now.length - tail)
    val digits = before.substring(start, change.endBefore) + now.substring(start, change.endNow)
    return change.takeIf { digits.isNotEmpty() && digits.all { it.isDigit() || it == '/' } }
}

/** Changes closer together than this are not animated: hurried pages would only flicker. */
private const val HurriedMillis = 350L

/** One phrase giving way to another. */
private class TextChange(val before: TextLayoutResult?, val digits: ReaderChangedDigits?) {
    val progress = Animatable(if (before == null) 1f else 0f)
}

private class TextMemory(var layout: TextLayoutResult? = null, var changedAt: Long = 0L)

/**
 * A phrase that sits beside the text being read, so it must not draw the eye when it changes. Nothing travels: with
 * [digits] only the digits that differ melt into the new ones, and the words after them settle when the number gets
 * shorter or longer. Any other phrase gives way in its place. Under the finger ([atOnce]) there is no animation.
 * A phrase with [digits] is always English, so it reads from left to right on any phone. [centred] says how its place
 * holds it while the number changes its length.
 */
@Composable
internal fun ReaderCalmText(
    text: String,
    color: Color,
    style: TextStyle,
    atOnce: Boolean,
    modifier: Modifier = Modifier,
    digits: Boolean = false,
    centred: Boolean = false,
    /** The reader has just asked for this change, so it answers them rather than keeps out of the way. */
    asked: Boolean = false,
    maxLines: Int = 1,
) {
    val memory = remember { TextMemory() }
    val change = remember(text) {
        val time = SystemClock.uptimeMillis()
        val hurried = time - memory.changedAt < HurriedMillis
        memory.changedAt = time
        val before = memory.layout?.takeIf { !atOnce && !hurried && it.layoutInput.text.isNotEmpty() && it.layoutInput.text.text != text }
        TextChange(before, if (digits && before != null) readerChangedDigits(before.layoutInput.text.text, text) else null)
    }
    LaunchedEffect(change) {
        if (change.before != null) change.progress.animateTo(1f, if (asked) FrogMotion.fade(.004f) else FrogMotion.move(.004f))
    }
    // How much of a difference in length lies before the text: all of it where the page begins at the right.
    val before = if (centred) .5f else if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f
    val line: @Composable () -> Unit = {
        Text(
            text, modifier.drawWithContent { drawChange(change, memory.layout, color, before) }, color = color, style = style,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { memory.layout = it },
        )
    }
    if (digits) OnePhrase(line) else line()
}

private fun ContentDrawScope.drawChange(change: TextChange, now: TextLayoutResult?, color: Color, share: Float) {
    val progress = change.progress.value
    val before = change.before
    if (before == null || now == null || progress >= 1f) return drawContent()
    val digits = change.digits
    // Where the old phrase began, seen from the place of the new one.
    val origin = (now.size.width - before.size.width) * share
    if (digits == null) {
        // Two different phrases never show through each other.
        val old = progress < OldPhraseShare
        val shown = if (old) before else now
        val alpha = if (old) 1f - progress / OldPhraseShare else (progress - OldPhraseShare) / (1f - OldPhraseShare)
        drawText(shown, color, Offset(if (old) origin else 0f, 0f), alpha.coerceIn(0f, 1f))
        return
    }
    val start = now.getHorizontalPosition(digits.start, true)
    val endBefore = before.getHorizontalPosition(digits.endBefore, true)
    val endNow = now.getHorizontalPosition(digits.endNow, true)
    translate(left = origin * (1f - progress)) {
        clipRect(left = -size.width, right = start) { drawText(now, color) }
        clipRect(left = start, right = endBefore) { drawText(before, color, alpha = (1f - progress).coerceIn(0f, 1f)) }
        clipRect(left = start, right = endNow) { drawText(now, color, alpha = progress.coerceIn(0f, 1f)) }
    }
    translate(left = (origin + endBefore - endNow) * (1f - progress)) {
        clipRect(left = endNow, right = size.width * 2f) { drawText(now, color) }
    }
}

private const val OldPhraseShare = .45f
