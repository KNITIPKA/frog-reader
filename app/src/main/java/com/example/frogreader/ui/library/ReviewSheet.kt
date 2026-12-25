package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetError
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockButton
import com.example.frogreader.ui.theme.sheetControl

/** Writing a review of a book. Unsaved words keep the panel open until the reader says what to do with them. */
@Composable
internal fun ReviewSheet(
    title: String, text: String, onChange: (String) -> Unit,
    open: Boolean, dirty: Boolean, saving: Boolean, failed: Boolean,
    onSave: () -> Unit, onAskToDiscard: () -> Unit, onDismiss: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    FrogSheet(
        onDismiss, open = open,
        mayClose = {
            when {
                !open -> true
                saving -> false
                dirty -> { onAskToDiscard(); false }
                else -> true
            }
        },
        typing = true,
    ) { close ->
        SheetQuestion(title, null) { if (saving) Unit else if (dirty) onAskToDiscard() else close(onDismiss) }
        FrogField(text, onChange, label = null, stringResource(R.string.reading_log_review_prompt), enabled = !saving,
            fill = MaterialTheme.colorScheme.sheetControl, singleLine = false, minLines = 4, maxLines = 9,
            description = stringResource(R.string.reading_log_review), arrive = true,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Spacer(Modifier.height(12.dp))
        SheetError(stringResource(R.string.reading_log_save_failed).takeIf { failed })
        DockButton(stringResource(R.string.edit_save), frogIcon(R.drawable.ic_fr_check),
            onClick = { focus.clearFocus(); keyboard?.hide(); onSave() }, enabled = dirty, busy = saving)
    }
}
