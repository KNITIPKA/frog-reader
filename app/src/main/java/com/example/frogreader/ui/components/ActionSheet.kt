package com.example.frogreader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.navigationBars
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FollowKeyboard
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.KeyboardLeavesWith
import com.example.frogreader.ui.motion.KeyboardSheetEntrance
import com.example.frogreader.ui.motion.standOnKeyboard
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.slideAway
import com.example.frogreader.ui.reader.sheetMaxContentHeight
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import kotlinx.coroutines.launch

/**
 * The bottom panel behind long presses and "more" buttons.
 *
 * [content] receives `close`: it slides the panel away first and then runs the action,
 * so a tap never makes the panel blink out. [onBack] is a step inside the panel.
 * [mayClose] can hold the panel open, for example to ask about unsaved text.
 * Setting [open] to false slides the panel away and then calls [onDismiss].
 * With [typing] a field takes the keyboard at once: the panel and the keyboard come up as one.
 * A [lazy] content scrolls by itself: it brings its own side padding and the space for the system bar below.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FrogSheet(
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    open: Boolean = true,
    mayClose: () -> Boolean = { true },
    typing: Boolean = false,
    lazy: Boolean = false,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val canClose by rememberUpdatedState(mayClose)
    val dismiss by rememberUpdatedState(onDismiss)
    val entrance = remember { KeyboardSheetEntrance(typing) }
    var shaded by remember { mutableStateOf(!typing) }
    LaunchedEffect(Unit) { shaded = true }
    val scope = rememberCoroutineScope()
    val leaving = remember { booleanArrayOf(false) }
    // A second tap while the panel is on its way out must not repeat the choice.
    fun sink(then: () -> Unit) {
        if (leaving[0]) return
        leaving[0] = true
        shaded = false
        scope.launch {
            entrance.sink()
            leaving[0] = false
            then()
        }
    }
    // For typing the panel stands in its place from the start and [KeyboardSheetEntrance] draws its way:
    // a spring of the panel itself would chase the height that the moving keyboard keeps changing.
    val state = rememberBottomSheetState(if (typing) SheetValue.Expanded else SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = {
            when {
                it != SheetValue.Hidden -> true
                leaving[0] || !canClose() -> false
                typing && entrance.settled -> { sink(dismiss); false }
                else -> true
            }
        })
    val colors = MaterialTheme.colorScheme
    val shade by animateFloatAsState(if (shaded) .55f else 0f, FrogMotion.fade(), label = "sheet shade")
    LaunchedEffect(open) {
        if (!open) if (typing) sink(dismiss) else scope.slideAway(state, dismiss)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        modifier = remember(state, entrance) { Modifier.standOnKeyboard(state, entrance) },
        sheetGesturesEnabled = entrance.finished,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.floatingSurface,
        scrimColor = colors.scrim.copy(alpha = shade),
        dragHandle = null,
        // Padded below instead, so the grain reaches the bottom of the screen.
        contentWindowInsets = { WindowInsets(0) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = onBack == null && !typing),
    ) {
        KeyboardLeavesWith(state, entrance)
        if (typing) FollowKeyboard(entrance, closing = !open)
        BackHandler(onBack != null || typing) { if (onBack != null) onBack() else if (canClose()) sink(dismiss) }
        Column(
            Modifier.fillMaxWidth().heightIn(max = sheetMaxContentHeight()).texturedBackground(colors.floatingSurface)
                .then(
                    if (lazy) Modifier.windowInsetsPadding(BottomSheetDefaults.modalWindowInsets.exclude(WindowInsets.navigationBars)).padding(top = 10.dp)
                    else Modifier.windowInsetsPadding(BottomSheetDefaults.modalWindowInsets).verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 16.dp),
                ),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = .35f), CircleShape),
            )
            content { action ->
                if (typing) sink(action) else if (!leaving[0]) {
                    leaving[0] = true
                    scope.slideAway(state) { leaving[0] = false; action() }
                }
            }
        }
    }
}

@Composable
internal fun SheetClose(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.size(48.dp)) {
        Icon(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.settings_close), Modifier.size(21.dp),
            tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** Artwork, title and up to two quiet lines, with the close button in the corner. */
@Composable
internal fun SheetHeading(
    title: String,
    subtitle: String?,
    status: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val long = title.length > 38
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        leading()
        Column(Modifier.weight(1f).align(Alignment.CenterVertically), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = if (long) 16.sp else 18.5.sp, lineHeight = if (long) 20.sp else 22.sp,
                letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            status?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SheetClose(onClose, Modifier.align(Alignment.Top))
    }
}

/** The one main action. With quick actions [joined] under it only its top corners are round. */
@Composable
internal fun SheetPrimary(title: String, detail: String?, onClick: () -> Unit, value: String? = null, joined: Boolean = true) {
    val foot = if (joined) 6.dp else 22.dp
    val colors = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    Surface(onClick, Modifier.pressScale(touch), interactionSource = touch, shape = RoundedCornerShape(22.dp, 22.dp, foot, foot),
        color = colors.highlightSurface, contentColor = colors.onHighlightSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-.25).sp, fontWeight = FontWeight.Bold)
                detail?.let {
                    Text(it, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            value?.let { Text(it, fontWeight = FontWeight.Bold, fontSize = 23.sp) }
            Icon(frogIcon(R.drawable.ic_fr_chevron_right), null, Modifier.size(19.dp))
        }
    }
}

@Composable
internal fun SheetQuickButton(
    @DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    first: Boolean = false, last: Boolean = false, topRounded: Boolean = false, active: Boolean = false,
    /** Rows follow right under the buttons: only the top corners are round. */
    joined: Boolean = false,
    color: Color = MaterialTheme.colorScheme.sheetControl,
) {
    val colors = MaterialTheme.colorScheme
    val start = if (first) 22.dp else 6.dp
    val end = if (last) 22.dp else 6.dp
    val touch = remember { MutableInteractionSource() }
    Surface(
        onClick, modifier.pressScale(touch), interactionSource = touch,
        shape = RoundedCornerShape(if (topRounded) start else 6.dp, if (topRounded) end else 6.dp, if (joined) 6.dp else end, if (joined) 6.dp else start),
        color = if (active) colors.highlightSurface else color,
        contentColor = if (active) colors.onHighlightSurface else colors.onSurface,
    ) {
        Column(Modifier.heightIn(min = 62.dp).padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            Swap(icon) { Icon(frogIcon(it), null, Modifier.size(19.dp), tint = if (active) colors.onHighlightSurface else colors.primary) }
            Swap(label) { Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

internal enum class SheetTone { NORMAL, MUTED, DANGER }

/** A connected row: outer corners of a group are round, inner ones are tight. */
internal fun sheetRowShape(first: Boolean, last: Boolean): Shape {
    val top = if (first) 18.dp else 6.dp
    val bottom = if (last) 18.dp else 6.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun SheetRow(
    @DrawableRes icon: Int?, label: String, onClick: () -> Unit,
    first: Boolean = false, last: Boolean = false,
    detail: String? = null, value: String? = null,
    tone: SheetTone = SheetTone.NORMAL, active: Boolean = false, enabled: Boolean = true,
    chipColor: Color? = null, @DrawableRes trailing: Int? = R.drawable.ic_fr_chevron_right,
    /** Rows on a page, not in a panel, take the color of its cards. */
    color: Color = MaterialTheme.colorScheme.sheetControl,
) {
    val colors = MaterialTheme.colorScheme
    val danger = tone == SheetTone.DANGER
    val touch = remember { MutableInteractionSource() }
    val ink = when {
        danger -> colors.error
        active -> colors.onHighlightSurface
        else -> colors.onSurface
    }
    Surface(
        onClick, enabled = enabled, shape = sheetRowShape(first, last), contentColor = ink,
        modifier = Modifier.pressScale(touch, 2.dp).semantics { if (active) selected = true }, interactionSource = touch,
        color = when {
            danger -> lerp(colors.floatingSurface, colors.error, .10f)
            active -> colors.highlightSurface
            else -> color
        },
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = if (icon == null) 16.dp else 11.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val chip = when {
                danger -> colors.error.copy(alpha = .16f)
                tone == SheetTone.MUTED -> colors.onSurface.copy(alpha = .10f)
                active -> colors.floatingSurface.copy(alpha = .32f)
                else -> colors.highlightSurface
            }
            if (icon != null) Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(chip), Alignment.Center) {
                if (chipColor != null) Box(Modifier.size(17.dp).background(chipColor, CircleShape))
                else Icon(frogIcon(icon), null, Modifier.size(17.dp), tint = when {
                    danger -> colors.error
                    tone == SheetTone.MUTED -> colors.onSurfaceVariant
                    else -> colors.onHighlightSurface
                })
            }
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                detail?.let {
                    Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
                        color = if (danger) lerp(colors.error, colors.onSurfaceVariant, .24f) else colors.onSurfaceVariant)
                }
            }
            value?.let {
                Text(it, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    color = if (active) ink else colors.onSurfaceVariant, maxLines = 1)
            }
            trailing?.let {
                Icon(frogIcon(it), null, Modifier.size(18.dp), tint = if (active) ink else colors.onSurfaceVariant)
            }
        }
    }
}

/** Two equal buttons for a question asked inside a panel. An answer that destroys nothing is not [danger], one that is not [ready] waits. */
@Composable
internal fun SheetConfirm(cancel: String, confirm: String, onCancel: () -> Unit, onConfirm: () -> Unit, cancelColor: Color,
    @DrawableRes icon: Int? = R.drawable.ic_fr_trash_2, danger: Boolean = true, enabled: Boolean = true, ready: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetButton(cancel, onCancel, Modifier.weight(1f), color = cancelColor, enabled = enabled)
        SheetButton(
            confirm, onConfirm, Modifier.weight(1f), icon = icon, enabled = enabled && ready,
            color = when {
                !ready -> colors.sheetControl
                danger -> lerp(colors.floatingSurface, colors.error, .18f)
                else -> colors.highlightSurface
            },
            contentColor = when {
                !ready -> colors.onSurfaceVariant.copy(alpha = .6f)
                danger -> colors.error
                else -> colors.onHighlightSurface
            },
        )
    }
}

@Composable
internal fun SheetButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.sheetControl, contentColor: Color = MaterialTheme.colorScheme.onSurface, @DrawableRes icon: Int? = null) {
    val touch = remember { MutableInteractionSource() }
    val fill = animateColorAsState(color, FrogMotion.fade(), label = "sheet button")
    val ink = animateColorAsState(contentColor, FrogMotion.fade(), label = "sheet button ink")
    Surface(onClick, modifier.pressScale(touch), enabled = enabled, interactionSource = touch, shape = RoundedCornerShape(16.dp),
        color = fill.value, contentColor = ink.value) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(frogIcon(icon), null, Modifier.size(17.dp))
            Text(label, fontSize = 14.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp,
                fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
