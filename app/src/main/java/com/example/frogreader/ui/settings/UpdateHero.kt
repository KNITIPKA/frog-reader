package com.example.frogreader.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.stats.insights.InsightInk
import com.example.frogreader.ui.theme.cardSurface

private val FrogSize = 150.dp

@Immutable
internal class UpdateHeroInk(scheme: ColorScheme) {
    private val leaf = InsightInk(scheme, FolderColor.SAGE)
    /** The deep green the frog and its sparkles stand out on. Part of the drawing, so it hardly follows the theme. */
    val ground: Color = if (leaf.isDark) Color(0xFF235C46) else Color(0xFF2F7558)
    val bubble: Color = scheme.cardSurface
    val label: Color = leaf.label
    val text: Color = leaf.text
    val quiet: Color = leaf.quiet
    val spark: Color = Color(0xFFFFCF70)
}

/** The top of the page: the frog of the app says which version this is about. Its glasses show how things stand. */
@Composable
internal fun UpdateHero(label: String, title: String, detail: String, look: FrogLook, installed: String? = null, verifiedBadge: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val ink = remember(scheme) { UpdateHeroInk(scheme) }
    // Large letters need the whole width, so the frog goes under them.
    val stacked = LocalDensity.current.fontScale > 1.25f
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(ink.ground).heightIn(min = 196.dp)) {
        Column(
            Modifier.align(Alignment.CenterStart).fillMaxWidth()
                .padding(start = 14.dp, top = 14.dp, end = if (stacked) 14.dp else FrogSize + 26.dp, bottom = if (stacked) FrogSize + 26.dp else 14.dp)
                .bubble(ink.bubble, stacked).padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Swap(label, Modifier.fillMaxWidth(), Alignment.TopStart) {
                Text(it, style = MaterialTheme.typography.titleMedium, color = ink.label)
            }
            Swap(title, Modifier.fillMaxWidth().padding(top = 2.dp), Alignment.TopStart) {
                Text(
                    it, Modifier.semantics { heading() },
                    // A long name of a build would not fit in the letters of a short one.
                    style = if (it.length <= 8) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, color = ink.text, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
            }
            Unfolding(detail.isNotEmpty(), gap = 6.dp) {
                Swap(rememberLast(detail.ifEmpty { null }).orEmpty(), Modifier.fillMaxWidth(), Alignment.TopStart) {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = ink.quiet)
                }
            }
            Unfolding(!installed.isNullOrEmpty()) {
                Text(rememberLast(installed).orEmpty(), style = MaterialTheme.typography.bodyLarge, color = ink.quiet)
            }
            Unfolding(!verifiedBadge.isNullOrEmpty(), gap = 10.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(frogIcon(R.drawable.ic_fr_circle_check), null, Modifier.size(18.dp), tint = ink.label)
                    Text(rememberLast(verifiedBadge).orEmpty(), style = MaterialTheme.typography.labelLarge, color = ink.label)
                }
            }
        }
        UpdateFrog(look, ink.spark, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp).offset(y = 6.dp).width(FrogSize))
    }
}

/** A speech bubble with its tail towards the frog: at the end of the card, or below in [stacked]. */
private fun Modifier.bubble(color: Color, stacked: Boolean) = drawBehind {
    scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
        drawRoundRect(color, cornerRadius = CornerRadius(22.dp.toPx()))
        val tail = Path().apply {
            if (stacked) {
                val x = size.width - 92.dp.toPx()
                moveTo(x - 14.dp.toPx(), size.height - 1)
                quadraticTo(x + 2.dp.toPx(), size.height + 6.dp.toPx(), x + 10.dp.toPx(), size.height + 18.dp.toPx())
                quadraticTo(x + 16.dp.toPx(), size.height + 8.dp.toPx(), x + 14.dp.toPx(), size.height - 1)
            } else {
                val y = size.height / 2
                moveTo(size.width - 1, y - 14.dp.toPx())
                quadraticTo(size.width + 6.dp.toPx(), y + 2.dp.toPx(), size.width + 17.dp.toPx(), y + 10.dp.toPx())
                quadraticTo(size.width + 8.dp.toPx(), y + 15.dp.toPx(), size.width - 1, y + 13.dp.toPx())
            }
            close()
        }
        drawPath(tail, color)
    }
}
