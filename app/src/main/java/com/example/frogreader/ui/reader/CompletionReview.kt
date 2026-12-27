package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.profile.Swapping
import com.example.frogreader.ui.profile.ratingText
import com.example.frogreader.ui.profile.readingLogRatingVerdict
import com.example.frogreader.ui.profile.rememberLanding
import com.example.frogreader.ui.profile.starRatingDrag
import com.example.frogreader.ui.profile.verdictLabel
import com.example.frogreader.ui.theme.LocalFrogColors

/** The gold of the stars, a little deeper: words need more contrast than shapes. */
internal fun verdictInk(gold: Color, colors: ReaderColors): Color = lerp(gold, colors.onChrome, .15f)

/** Tap or drag for half stars. The same tap once more takes the rating back. */
@Composable
internal fun CompletionRating(rating: Int?, colors: ReaderColors, onChange: (Int?) -> Unit) {
    val gold = LocalFrogColors.current.completionInk
    val label = stringResource(R.string.reading_log_rating)
    val clearLabel = stringResource(R.string.reading_log_clear_rating)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalFrogHaptics.current
    val drag = starRatingDrag(rating, true, rtl, onChange)
    val shown = drag.displayedRating
    val spoken = if (shown == null) stringResource(R.string.reading_log_unrated) else stringResource(R.string.reading_log_rating_value, ratingText(shown))
    val change by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(rating)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(PanelSeamCorner)).background(colors.tile).padding(top = 14.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Swapping(shown, Modifier.fillMaxWidth().padding(horizontal = 16.dp), Alignment.Center) { stars ->
            Text(
                if (stars == null) stringResource(R.string.completion_how_was_it)
                else "${ratingText(stars)} · ${stringResource(verdictLabel(readingLogRatingVerdict(stars)))}",
                style = PanelText.copy(textDirection = TextDirection.Ltr), color = if (stars == null) colors.onChrome else verdictInk(gold, colors), textAlign = TextAlign.Center,
            )
        }
        Row(
            Modifier.widthIn(max = 290.dp).fillMaxWidth().height(56.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = spoken
                    progressBarRangeInfo = ProgressBarRangeInfo((shown ?: 2) / 2f, 1f..5f, steps = 7)
                    setProgress { stars -> change(readerHalfStarRatingForValue(stars)); true }
                    if (rating != null) customActions = listOf(CustomAccessibilityAction(clearLabel) { change(null); true })
                }
                .onKeyEvent { event ->
                    val step = if (event.type != KeyEventType.KeyDown) 0 else when (event.key) {
                        Key.DirectionRight -> if (rtl) -1 else 1
                        Key.DirectionLeft -> if (rtl) 1 else -1
                        else -> 0
                    }
                    if (step != 0) change(((rating ?: 2) + step).coerceIn(2, 10))
                    step != 0
                }
                .focusable()
                .pointerInput(rtl) {
                    detectTapGestures { point ->
                        val tapped = readerHalfStarRatingAt(point.x / size.width.coerceAtLeast(1), rtl)
                        haptics.tick()
                        change(tapped.takeIf { it != current })
                    }
                }
                .then(drag.modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(5) { index ->
                val icon = when {
                    (shown ?: 0) >= (index + 1) * 2 -> Icons.Rounded.Star
                    shown == index * 2 + 1 -> Icons.AutoMirrored.Rounded.StarHalf
                    else -> Icons.Rounded.StarOutline
                }
                val lit = (shown ?: 0) > index * 2
                val tint by animateColorAsState(if (lit) gold else colors.outline, FrogMotion.fade(), label = "completionStar")
                val landing = rememberLanding(icon, from = if (lit) .7f else 1f)
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(42.dp).graphicsLayer { scaleX = landing(); scaleY = scaleX }, tint = tint)
                }
            }
        }
    }
}

/** Written on the page itself, in its typeface. It grows with the text; only the page scrolls. */
@Composable
internal fun CompletionReview(info: CompletionInfo, colors: ReaderColors, actions: CompletionActions) {
    val label = stringResource(R.string.reading_log_review)
    // The field owns its text while it is on the screen: a round trip through the model would lose quick letters.
    var text by remember(info.book.id, info.entry?.id) { mutableStateOf(info.review.draft.review) }
    val style = MaterialTheme.typography.bodyLarge.let {
        it.copy(fontFamily = info.family ?: it.fontFamily, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp, color = colors.onChrome,
            // By what is written: the review may be in another direction than the interface.
            textDirection = TextDirection.Content)
    }
    BasicTextField(
        value = text,
        onValueChange = { typed ->
            text = typed.take(ReaderReviewDraft.MaxLength)
            actions.onReview(text)
        },
        textStyle = style,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(PanelSeamCorner)).background(colors.tile)
            .onFocusChanged { actions.onWriting(it.isFocused) }
            .semantics { contentDescription = label },
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 18.dp, vertical = 14.dp)) {
                if (text.isEmpty()) Text(stringResource(R.string.completion_review_hint), style = style, color = colors.onChromeVariant)
                field()
            }
        },
    )
}
