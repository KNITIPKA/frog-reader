package com.example.frogreader.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.librarySurface
import com.example.frogreader.ui.theme.previewCovers

/** Normal or Compact, each shown as a small piece of the library list. */
@Composable
internal fun ListDensityPicker(compact: Boolean, onSelect: (Boolean) -> Unit) {
    val haptics = LocalFrogHaptics.current
    Row(
        Modifier.widthIn(max = 460.dp).fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        listOf(false, true).forEach { option ->
            val selected = compact == option
            val chosen = animateFloatAsState(if (selected) 1f else 0f, FrogMotion.quick(.002f), label = "density")
            val touch = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).pressScale(touch)
                    .selectable(selected, interactionSource = touch, indication = null, role = Role.RadioButton) {
                        if (!selected) {
                            haptics.tick()
                            onSelect(option)
                        }
                    },
            ) {
                Box {
                    MiniList(option, chosen)
                    ChoiceBadge(selected, Modifier.align(Alignment.TopEnd))
                }
                ChoiceLabel(stringResource(if (option) R.string.fr_compact else R.string.fr_normal), selected, chosen,
                    Modifier.fillMaxWidth().padding(top = 7.dp))
            }
        }
    }
}

/**
 * Real rows are 74 dp and 56 dp high, so three normal ones take the place of four compact ones.
 * Everything here keeps that proportion.
 */
@Composable
private fun MiniList(compact: Boolean, chosen: State<Float>) {
    val scheme = MaterialTheme.colorScheme
    val idle = scheme.outlineVariant.copy(alpha = .55f)
    Spacer(
        Modifier.fillMaxWidth().height(116.dp).drawWithCache {
            val progress = if (compact) listOf(0f, .42f, 1f, .28f) else listOf(0f, .42f, .81f)
            // A little stronger than on the theme cards: here they also lie on the tint of a read part.
            val covers = scheme.previewCovers
            val colors = listOf(covers.first, covers.second, covers.third, covers.featured).map { lerp(it, scheme.onSurface, .14f) }
            val inset = 8.dp.toPx()
            val gap = 2.dp.toPx()
            val width = size.width - 2 * inset
            val height = (size.height - 2 * inset - gap * (progress.size - 1)) / progress.size
            val outer = CornerRadius(9.dp.toPx())
            val inner = CornerRadius(3.dp.toPx())
            val rows = progress.indices.map { index ->
                val top = if (index == 0) outer else inner
                val bottom = if (index == progress.lastIndex) outer else inner
                Path().apply {
                    addRoundRect(RoundRect(Rect(Offset(inset, inset + index * (height + gap)), Size(width, height)), top, top, bottom, bottom))
                }
            }
            val row = scheme.librarySurface
            val read = lerp(row, scheme.primary, .13f)
            val title = scheme.onSurface.copy(alpha = .78f)
            val author = scheme.onSurfaceVariant.copy(alpha = .52f)
            val coverHeight = height - (if (compact) 5.dp else 8.dp).toPx()
            val coverWidth = coverHeight * .69f
            val coverCorner = CornerRadius(3.dp.toPx())
            val titleHeight = (if (compact) 3.5.dp else 4.dp).toPx()
            val authorHeight = 3.dp.toPx()
            val lines = titleHeight + authorHeight + (if (compact) 3.dp else 4.5.dp).toPx()
            val percent = Size(12.dp.toPx(), 4.dp.toPx())

            onDrawBehind {
                drawRoundRect(scheme.surface, cornerRadius = CornerRadius(ChoiceCorner.toPx()))
                scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
                    progress.forEachIndexed { index, amount ->
                        val y = inset + index * (height + gap)
                        drawPath(rows[index], row)
                        if (amount > 0f) clipPath(rows[index]) {
                            drawRect(read, Offset(inset, y), Size(width * amount, height))
                        }
                        val coverX = inset + 5.dp.toPx()
                        drawRoundRect(colors[index], Offset(coverX, y + (height - coverHeight) / 2), Size(coverWidth, coverHeight), coverCorner)
                        val textX = coverX + coverWidth + 7.dp.toPx()
                        val textY = y + (height - lines) / 2
                        drawRoundRect(title, Offset(textX, textY), Size(width * (if (index % 2 == 0) .42f else .34f), titleHeight), CornerRadius(titleHeight))
                        drawRoundRect(author, Offset(textX, textY + lines - authorHeight), Size(width * (if (index % 2 == 0) .24f else .28f), authorHeight),
                            CornerRadius(authorHeight))
                        if (amount > 0f) drawRoundRect(scheme.primary, Offset(inset + width - percent.width - 7.dp.toPx(), y + (height - percent.height) / 2),
                            percent, CornerRadius(percent.height))
                    }
                }
                drawChoiceOutline(chosen.value, idle, scheme.primary, ChoiceCorner.toPx())
            }
        },
    )
}

private val ChoiceCorner = 16.dp
