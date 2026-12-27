package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LiterataFamily
import com.example.frogreader.ui.theme.displayNameRes
import com.example.frogreader.ui.theme.readingPageBackground
import com.example.frogreader.ui.theme.readingPageText

@Composable
internal fun ReaderThemeChips(
    selected: AppTheme,
    colors: ReaderColors,
    onSelect: (AppTheme) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val themes = AppTheme.entries
        val columns = if (maxWidth < 280.dp || fontScale >= 1.75f) 2 else themes.size
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            themes.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { theme ->
                        val isSelected = theme == selected
                        ReaderThemeCard(
                            theme = theme,
                            selected = isSelected,
                            colors = colors,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(theme)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderThemeCard(
    theme: AppTheme,
    selected: Boolean,
    colors: ReaderColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(PanelCorner)
    val pageBg = theme.readingPageBackground
    val pageInk = theme.readingPageText
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.track,
        animationSpec = FrogMotion.fade(),
        label = "themeCardBorder",
    )
    val badgeProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (selected) FrogMotion.pop(.001f) else FrogMotion.quick(.001f),
        label = "themeCardBadge",
    )
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(theme.displayNameRes)

    Box(
        modifier = modifier
            .heightIn(min = 74.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(pageBg)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = borderColor,
                shape = shape,
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        if (badgeProgress > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(18.dp)
                    .graphicsLayer {
                        scaleX = badgeProgress
                        scaleY = badgeProgress
                        alpha = badgeProgress.coerceAtMost(1f)
                    }
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_check),
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Aa",
                fontFamily = LiterataFamily,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Normal,
                color = pageInk,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = label,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = pageInk,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 9.5.sp / LocalDensity.current.fontScale.coerceAtLeast(1f),
                    maxFontSize = 12.5.sp,
                    stepSize = 0.5.sp,
                ),
            )
        }
    }
}
