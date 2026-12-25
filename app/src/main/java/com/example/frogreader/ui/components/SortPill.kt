package com.example.frogreader.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.profile.Swapping
import com.example.frogreader.ui.theme.dockSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

/**
 * The order of a list: a pill that lights up while its menu hangs under it. The icon repeats the chosen order,
 * so where room is short it can stand without [label]. [options] receives `close`.
 */
@Composable
internal fun SortPill(
    @DrawableRes icon: Int, label: String?, spoken: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.dockSurface, options: @Composable (close: () -> Unit) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val fill = animateColorAsState(if (open) colors.highlightSurface else color, FrogMotion.fade(), label = "sort fill")
    val ink by animateColorAsState(if (open) colors.onHighlightSurface else colors.onSurface, FrogMotion.fade(), label = "sort ink")
    val accent by animateColorAsState(if (open) colors.onHighlightSurface else colors.primary, FrogMotion.fade(), label = "sort accent")
    val quiet by animateColorAsState(if (open) colors.onHighlightSurface else colors.onSurfaceVariant, FrogMotion.fade(), label = "sort arrow")
    val press = remember { MutableInteractionSource() }
    Box(modifier) {
        // The finger gets 48 dp, the pill stays 40.
        Box(
            Modifier.heightIn(min = 48.dp).clickable(press, null, enabled, role = Role.Button) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = spoken },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.pressScale(press).heightIn(min = if (label == null) 34.dp else 40.dp).clip(CircleShape).drawBehind { drawRect(fill.value) }
                    .indication(press, ripple()).padding(horizontal = if (label == null) 11.dp else 14.dp).clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (label == null) 5.dp else 7.dp),
            ) {
                Swap(icon) { Icon(frogIcon(it), null, Modifier.size(16.dp), tint = accent) }
                if (label != null) Swapping(label) {
                    Text(it, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                }
                Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(16.dp).turnedWhen(open), tint = quiet)
            }
        }
        FrogMenu(open, { open = false }) { options { open = false } }
    }
}
