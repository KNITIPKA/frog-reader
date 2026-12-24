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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.dock.DockGap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.librarySurface
import com.example.frogreader.ui.theme.onHighlightSurface

@Composable
internal fun DockAddMenu(
    enabled: Boolean,
    morphProgress: () -> Float,
    onAddBook: () -> Unit,
    onScanFolder: () -> Unit,
    onNewShelf: () -> Unit,
    onAddToQueue: () -> Unit,
    onLogBook: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val soft = if (scheme.surface.luminance() > 0.5f) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest
    val rowBackground = lerp(scheme.librarySurface, soft, 0.56f)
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
            DockLibraryAction(
                iconRes = R.drawable.ic_fr_folder_search,
                title = stringResource(R.string.fab_scan_folder_short),
                subtitle = stringResource(R.string.fab_scan_folder_sub),
                background = rowBackground,
                shape = RoundedCornerShape(16.dp, 16.dp, 6.dp, 6.dp),
                minHeight = 54.dp,
                enabled = enabled,
                onClick = onScanFolder,
            )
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
