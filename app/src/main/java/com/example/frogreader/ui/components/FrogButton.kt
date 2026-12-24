package com.example.frogreader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface

/** [PRIMARY] is the one main action of a page, [QUIET] any other, [PLAIN] steps back, like "Cancel". */
internal enum class ButtonTone { PRIMARY, QUIET, PLAIN, DANGER }

/** The button inside pages and cards. It never has an outline: a fill says it is a button. Panels have [SheetButton], the bottom edge has the dock. */
@Composable
internal fun FrogButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tone: ButtonTone = ButtonTone.PRIMARY,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val fill by animateColorAsState(when {
        !enabled || tone == ButtonTone.PLAIN -> colors.cardInsetSurface
        tone == ButtonTone.PRIMARY -> colors.primary
        tone == ButtonTone.QUIET -> colors.highlightSurface
        else -> colors.error
    }, FrogMotion.fade(), label = "button")
    val ink by animateColorAsState(when {
        !enabled -> colors.onSurfaceVariant
        tone == ButtonTone.PLAIN -> colors.onSurface
        tone == ButtonTone.PRIMARY -> colors.onPrimary
        tone == ButtonTone.QUIET -> colors.onHighlightSurface
        else -> colors.onError
    }, FrogMotion.fade(), label = "button ink")
    Surface(onClick, modifier.pressScale(touch), enabled = enabled, interactionSource = touch, shape = RoundedCornerShape(16.dp),
        color = fill, contentColor = ink) {
        ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}
