package com.example.frogreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.ui.library.fieldOutline
import com.example.frogreader.ui.motion.awaitArrival
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.profile.Fading
import com.example.frogreader.ui.profile.Unfolding
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.sided

@Composable
internal fun EditorLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * The app's text field: label above, quiet [fill], and an outline that answers to focus.
 *
 * [description] names a field without a label for screen readers. With [arrive] the field is why its panel
 * was opened: it takes the keyboard as soon as the panel has come up.
 */
@Composable
internal fun FrogField(
    value: String, onChange: (String) -> Unit, label: String?, placeholder: String, enabled: Boolean = true,
    fill: Color = MaterialTheme.colorScheme.cardSurface, modifier: Modifier = Modifier, error: String? = null,
    singleLine: Boolean = true, minHeight: Dp = 46.dp, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    note: String? = null, description: String? = label, arrive: Boolean = false,
    options: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val light = colors.surface.luminance() > .5f
    val edge = when {
        error != null -> colors.error
        focused -> colors.primary
        light -> colors.outlineVariant.copy(alpha = .45f)
        else -> Color.Transparent
    }
    // The cursor waits after the text, not before it.
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = typed.copy(text = value)
    SideEffect { if (field.selection != typed.selection || field.composition != typed.composition) typed = field }
    var lastText by remember(value) { mutableStateOf(value) }

    val focus = remember { FocusRequester() }
    // The keyboard waits for the panel to arrive, otherwise both fight over its height.
    val arrival = remember { floatArrayOf(Float.NaN) }
    if (arrive) LaunchedEffect(Unit) {
        awaitArrival { arrival[0] }
        runCatching { focus.requestFocus() }
    }
    Column(modifier.fillMaxWidth()) {
        if (label != null) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            EditorLabel(label, Modifier.weight(1f))
            Fading(note != null) { EditorLabel(rememberLast(note).orEmpty()) }
        }
        val style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = colors.onSurface).sided()
        BasicTextField(
            field,
            {
                typed = it
                val changed = lastText != it.text
                lastText = it.text
                if (changed) onChange(it.text)
            },
            enabled = enabled, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            textStyle = style, cursorBrush = SolidColor(colors.primary), keyboardOptions = options, keyboardActions = actions,
            modifier = Modifier.fillMaxWidth().semantics { description?.let { contentDescription = it } }
                .then(if (arrive) Modifier.onGloballyPositioned { arrival[0] = it.boundsInWindow().run { if (height > 0f) top else Float.NaN } } else Modifier)
                .focusRequester(focus).onFocusChanged { focused = it.isFocused },
            decorationBox = { text ->
                Box(Modifier.heightIn(min = minHeight).background(fill, RoundedCornerShape(14.dp))
                    .fieldOutline(edge, if (focused || error != null) 1.5.dp else 1.dp, 14.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = colors.onSurfaceVariant)
                    Box(Modifier.fillMaxWidth()) { text() }
                }
            },
        )
        Unfolding(error) {
            Text(it, Modifier.padding(top = 5.dp), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.error)
        }
    }
}
