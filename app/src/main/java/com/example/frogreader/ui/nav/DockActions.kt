package com.example.frogreader.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.example.frogreader.data.importing.ImportState
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.dock.DockGap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.menuControl
import com.example.frogreader.ui.theme.onHighlightSurface

@Composable
internal fun DockAddMenu(
    enabled: Boolean,
    adding: AddingBooks,
    morphProgress: () -> Float,
    onScanLast: () -> Unit,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
    onAddToQueue: () -> Unit,
    onLogBook: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rowBackground = scheme.menuControl
    val lowerShape = RoundedCornerShape(6.dp, 6.dp, 16.dp, 16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val m = morphProgress().coerceIn(0f, 1f)
                // The book card has gone by now: its words and these never overlap.
                alpha = ((m - 0.26f) / 0.5f).coerceIn(0f, 1f)
                val scale = 0.97f + 0.03f * m
                scaleX = scale
                scaleY = scale
                translationY = -(1f - m) * 8.dp.toPx()
            }
            // Block taps through the seams without announcing an empty button.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(DockGap.dp),
    ) {
        Unfolding(adding.state != null) {
            rememberLast(adding.state)?.let {
                ImportProgressRow(it, rowBackground, enabled && adding.state != null, adding.onStop, Modifier.padding(bottom = 9.dp))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(DockGap.dp),
        ) {
            DockReadingAction(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                iconRes = R.drawable.ic_fr_list_start,
                label = stringResource(R.string.fab_add_queue),
                background = rowBackground,
                shape = RoundedCornerShape(16.dp, 6.dp, 6.dp, 6.dp),
                enabled = enabled,
                onClick = onAddToQueue,
            )
            DockReadingAction(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                iconRes = R.drawable.ic_fr_notebook_pen,
                label = stringResource(R.string.fab_log_book),
                background = rowBackground,
                shape = RoundedCornerShape(6.dp, 16.dp, 6.dp, 6.dp),
                enabled = enabled,
                onClick = onLogBook,
            )
        }
        DockLibraryAction(
            iconRes = R.drawable.ic_fr_folder_plus,
            title = stringResource(R.string.fab_new_shelf),
            subtitle = stringResource(R.string.fab_new_folder_sub),
            background = rowBackground,
            shape = lowerShape,
            minHeight = 52.dp,
            enabled = enabled,
            onClick = onNewShelf,
        )
        Column(
            modifier = Modifier.padding(top = 9.dp),
            verticalArrangement = Arrangement.spacedBy(DockGap.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(DockGap.dp)) {
                val last = adding.lastFolder
                DockLibraryAction(
                    iconRes = R.drawable.ic_fr_folder_search,
                    title = stringResource(R.string.fab_scan_folder_short),
                    subtitle = stringResource(if (last == null) R.string.fab_scan_folder_sub else R.string.fab_scan_folder_sub_short),
                    background = rowBackground,
                    shape = RoundedCornerShape(16.dp, if (last == null) 16.dp else 6.dp, 6.dp, 6.dp),
                    minHeight = 54.dp,
                    enabled = enabled,
                    onClick = onScanFolder,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                if (last != null) LastFolder(last, rowBackground, enabled, onScanLast)
            }
            DockLibraryAction(
                iconRes = R.drawable.ic_fr_book_plus,
                title = stringResource(R.string.fab_add_book),
                subtitle = stringResource(R.string.fab_import_book_sub),
                background = scheme.highlightSurface,
                shape = lowerShape,
                minHeight = 56.dp,
                emphasized = true,
                enabled = enabled,
                onClick = onAddBook,
            )
        }
    }
}

internal val ImportState.position: Int get() = (done + 1).coerceAtMost(total)

@Composable
internal fun importProgressText(state: ImportState): String = when {
    state.packing -> stringResource(R.string.scan_packing_collection)
    state.total > 1 -> stringResource(R.string.import_progress, state.position, state.total)
    else -> stringResource(R.string.import_reading)
}

/** How far the adding has got, filling up like a book in the library, and the way to stop it. */
@Composable
private fun ImportProgressRow(state: ImportState, background: Color, enabled: Boolean, onStop: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val filled = animateFloatAsState(state.fraction ?: 0f, FrogMotion.fill(.002f), label = "importRow")
    val fill = lerp(background, scheme.primary, .16f)
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(background)
            .drawBehind {
                val width = size.width * filled.value.coerceIn(0f, 1f)
                drawRect(fill, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 0f), Size(width, size.height))
            }
            .padding(start = 14.dp, end = 7.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(importProgressText(state), fontSize = 14.5.sp, lineHeight = 18.sp, letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.SemiBold, color = scheme.onSurface, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
            state.name?.let {
                Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val touch = remember { MutableInteractionSource() }
        Box(
            Modifier.pressScale(touch).clip(RoundedCornerShape(12.dp)).background(scheme.highlightSurface)
                .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onStop)
                .heightIn(min = 40.dp).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(if (state.total > 1) R.string.import_stop else R.string.dup_action_cancel), fontSize = 14.sp,
                lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = scheme.onHighlightSurface)
        }
    }
}

/** Scans the same folder again, without the system picker. */
@Composable
private fun LastFolder(name: String, background: Color, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val description = stringResource(R.string.fab_scan_again, name)
    Column(
        Modifier.pressScale(touch).width(92.dp).fillMaxHeight().clip(RoundedCornerShape(6.dp, 16.dp, 6.dp, 6.dp)).background(background)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_fr_refresh_cw), null, Modifier.size(18.dp), tint = scheme.primary)
        Text(name, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DockReadingAction(
    iconRes: Int,
    label: String,
    background: Color,
    shape: RoundedCornerShape,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .pressScale(touch)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(background)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(painterResource(iconRes), null, Modifier.size(20.dp), tint = scheme.primary)
        Text(
            text = label,
            fontSize = 14.5.sp,
            lineHeight = 18.sp,
            letterSpacing = (-0.2).sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun DockLibraryAction(
    iconRes: Int,
    title: String,
    subtitle: String,
    background: Color,
    shape: RoundedCornerShape,
    minHeight: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .pressScale(touch)
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(background)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (emphasized) scheme.onHighlightSurface else scheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = if (emphasized) 15.sp else 14.5.sp,
                lineHeight = 18.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold,
                color = if (emphasized) scheme.onHighlightSurface else scheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                color = if (emphasized) scheme.onHighlightSurface else scheme.onSurfaceVariant,
            )
        }
    }
}
