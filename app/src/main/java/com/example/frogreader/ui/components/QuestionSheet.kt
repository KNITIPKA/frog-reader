package com.example.frogreader.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.theme.sheetControl

/**
 * The app's only "are you sure?". Use it instead of an `AlertDialog`; for something to read there is [NoteSheet], for a name [NameSheet].
 *
 * The answer runs after the panel has slid away, then [onDismiss], which follows every way of leaving. With [waits] the panel stays: the caller shows [busy] and
 * [error] in it, and sets [open] to false when the work is done.
 */
@Composable
internal fun QuestionSheet(
    title: String,
    detail: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancel: String = stringResource(R.string.library_delete_cancel),
    danger: Boolean = true,
    @DrawableRes icon: Int? = null,
    open: Boolean = true,
    waits: Boolean = false,
    busy: Boolean = false,
    error: String? = null,
) {
    FrogSheet(onDismiss, open = open, mayClose = { !busy }) { close ->
        SheetQuestion(title, detail) { if (!busy) close(onDismiss) }
        SheetError(error)
        SheetConfirm(cancel, confirm, onCancel = { close(onDismiss) },
            onConfirm = { if (waits) onConfirm() else close { onConfirm(); onDismiss() } },
            cancelColor = MaterialTheme.colorScheme.sheetControl, icon = icon, danger = danger, enabled = !busy)
    }
}

/**
 * Something to read: an explanation, a result, an error. Use it instead of an `AlertDialog`.
 * [action] is the one thing worth doing about it; it runs once the panel is gone.
 */
@Composable
internal fun NoteSheet(
    title: String,
    onDismiss: () -> Unit,
    close: String = stringResource(R.string.metadata_close),
    action: String? = null,
    onAction: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    FrogSheet(onDismiss) { leave ->
        SheetQuestion(title, null) { leave(onDismiss) }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
        Spacer(Modifier.height(16.dp))
        if (action == null) SheetButton(close, { leave(onDismiss) }, Modifier.fillMaxWidth())
        else SheetConfirm(close, action, onCancel = { leave(onDismiss) }, onConfirm = { leave { onDismiss(); onAction() } },
            cancelColor = MaterialTheme.colorScheme.sheetControl, icon = null, danger = false)
    }
}

/** One name to type, for something new or something renamed. The keyboard comes with it. */
@Composable
internal fun NameSheet(
    title: String, placeholder: String, confirm: String,
    onConfirm: (String) -> Unit, onDismiss: () -> Unit, initial: String = "", limit: Int = 240,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val colors = MaterialTheme.colorScheme
    FrogSheet(onDismiss, typing = true) { close ->
        val accept = { if (name.isNotBlank()) close { onConfirm(name.trim()); onDismiss() } }
        SheetQuestion(title, null) { close(onDismiss) }
        FrogField(name, { name = it.take(limit) }, label = null, placeholder, fill = colors.sheetControl, description = title, arrive = true,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            actions = KeyboardActions { accept() })
        Spacer(Modifier.height(12.dp))
        SheetConfirm(stringResource(R.string.library_delete_cancel), confirm, onCancel = { close(onDismiss) }, onConfirm = accept,
            cancelColor = colors.sheetControl, icon = null, danger = false, ready = name.isNotBlank())
    }
}

/** What is asked and what follows from it, above [SheetConfirm] or a few [SheetRow] choices. */
@Composable
internal fun SheetQuestion(title: String, detail: String?, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = if (detail == null) 8.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 18.5.sp, lineHeight = 23.sp, letterSpacing = (-.35).sp, fontWeight = FontWeight.Bold)
            SheetClose(onClose)
        }
        if (detail != null) Text(detail, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Unfolds under a question whose answer did not work out. */
@Composable
internal fun ColumnScope.SheetError(error: String?) {
    val shown = rememberLast(error)
    Unfolding(error != null) {
        Text(shown.orEmpty(), Modifier.padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
            fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, color = MaterialTheme.colorScheme.error)
    }
}
