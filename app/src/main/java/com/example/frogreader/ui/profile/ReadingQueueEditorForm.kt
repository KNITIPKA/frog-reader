package com.example.frogreader.ui.profile

import android.content.Context
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.SoftwareKeyboardControllerCompat
import androidx.core.widget.doAfterTextChanged
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingQueueEntry
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.EditorLabel
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockButton
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl

@Composable
internal fun ReadingQueueEditorForm(
    editor: ReadingQueueEditor, busy: Boolean, actions: ReadingQueueActions, close: () -> Unit,
    autoFocusTitle: Boolean = false, index: Int = -1, count: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val titleId = remember { View.generateViewId() }
    val authorId = remember { View.generateViewId() }
    val noteId = remember { View.generateViewId() }
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val endInput = {
        SoftwareKeyboardControllerCompat(view).hide()
        focus.clearFocus()
    }
    // Saving takes a moment: the fields keep their look, the model ignores what is typed meanwhile.
    val locked = rememberSlow(busy)
    LaunchedEffect(busy) { if (busy) endInput() }
    Column(Modifier.fillMaxWidth()) {
        SheetQuestion(
            title = stringResource(if (editor.id == null) R.string.rq_add else R.string.reading_queue_edit),
            detail = when {
                editor.id == null -> stringResource(R.string.rq_later)
                index == 0 -> stringResource(R.string.rq_edit_first)
                index > 0 -> stringResource(R.string.rq_edit_position, index + 1, count)
                else -> null
            },
            onClose = { if (!busy) close() },
        )
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ReadingQueueEditorField(value = editor.title,
                onValueChange = { actions.change(it, null, null) },
                enabled = !locked, label = stringResource(R.string.edit_field_title),
                placeholder = stringResource(R.string.rq_title_hint), id = titleId, nextId = authorId,
                softLimit = ReadingQueueEntry.TITLE_LIMIT, autoFocus = autoFocusTitle)
            ReadingQueueEditorField(value = editor.author,
                onValueChange = { actions.change(null, it, null) },
                enabled = !locked, label = stringResource(R.string.reading_queue_author),
                placeholder = stringResource(R.string.rq_author_hint),
                id = authorId, nextId = noteId, softLimit = ReadingQueueEntry.AUTHOR_LIMIT,
                capitalization = InputType.TYPE_TEXT_FLAG_CAP_WORDS)
            Column { ReadingQueueEditorField(value = editor.note, onValueChange = { actions.change(null, null, it) },
                enabled = !locked, id = noteId, softLimit = ReadingQueueEntry.NOTE_LIMIT, singleLine = false,
                label = stringResource(R.string.reading_queue_note), placeholder = stringResource(R.string.rq_note_hint),
                errorMessage = if (!editor.noteValid)
                    pluralStringResource(R.plurals.reading_queue_legacy_note, ReadingQueueEntry.NOTE_LIMIT, ReadingQueueEntry.NOTE_LIMIT) else null)
                val tooLong = editor.originalNote.length > ReadingQueueEntry.NOTE_LIMIT && editor.note.length > ReadingQueueEntry.NOTE_LIMIT
                Unfolding(Unit.takeIf { tooLong }) {
                    Text(pluralStringResource(R.plurals.reading_queue_legacy_note, ReadingQueueEntry.NOTE_LIMIT, ReadingQueueEntry.NOTE_LIMIT),
                        Modifier.padding(top = 11.dp), style = MaterialTheme.typography.bodySmall,
                        color = if (editor.noteValid) colors.onSurfaceVariant else colors.error)
                }
            }
            Column { QueueFileRow(editor.attachment?.takeIf { it.fileName != null }, !locked,
                pick = { endInput(); actions.pickFile(null) }, detach = actions.removeDraftFile)
                Unfolding(Unit.takeIf { editor.failed }) {
                    Text(stringResource(R.string.reading_queue_save_failed), Modifier.padding(top = 11.dp),
                        color = colors.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        DockButton(stringResource(if (editor.id == null) R.string.rq_add else R.string.rq_save),
            frogIcon(R.drawable.ic_fr_check), { endInput(); actions.save() }, enabled = editor.valid, busy = busy)
    }
}

@Composable
private fun ReadingQueueEditorField(
    value: String, onValueChange: (String) -> Unit, label: String, placeholder: String,
    id: Int, softLimit: Int, enabled: Boolean, nextId: Int = View.NO_ID, autoFocus: Boolean = false,
    singleLine: Boolean = true, capitalization: Int = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
    errorMessage: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val updateValue by rememberUpdatedState(onValueChange)
    var focused by remember { mutableStateOf(false) }
    val accent by animateColorAsState(if (errorMessage != null) colors.error else colors.primary, FrogMotion.fade(), label = "queue field")
    val outline = animateFloatAsState(if (enabled && (focused || errorMessage != null)) 1f else 0f, FrogMotion.fadeAlpha, label = "queue field outline")
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EditorLabel(label, Modifier.weight(1f).clearAndSetSemantics {})
            if (!singleLine) EditorLabel("${value.length} / $softLimit")
        }
        Box(Modifier.fillMaxWidth().background(colors.sheetControl, shape)
            .drawWithContent {
                drawContent()
                val line = 1.5.dp.toPx()
                if (outline.value > 0f) drawRoundRect(accent, Offset(line / 2, line / 2), Size(size.width - line, size.height - line),
                    CornerRadius(14.dp.toPx() - line / 2), Stroke(line), alpha = outline.value)
            }
            .semantics { if (errorMessage != null) error(errorMessage) }) {
            // Keep native focus handoff between the three fields in the same IME session.
            AndroidView(
                modifier = Modifier.fillMaxWidth().heightIn(min = if (singleLine) 46.dp else 66.dp),
                factory = { context ->
                    ReadingQueueEditText(context, softLimit, singleLine).apply {
                        this.id = id
                        background = null
                        includeFontPadding = false
                        gravity = (if (singleLine) Gravity.CENTER_VERTICAL else Gravity.TOP) or Gravity.START
                        setSingleLine(singleLine)
                        setRawInputType(InputType.TYPE_CLASS_TEXT or capitalization or
                            if (singleLine) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE)
                        if (!singleLine) { minLines = 2; maxLines = 4 }
                        nextFocusForwardId = nextId
                        if (nextId != View.NO_ID) {
                            imeOptions = EditorInfo.IME_ACTION_NEXT
                            setOnEditorActionListener { view, action, _ ->
                                action == EditorInfo.IME_ACTION_NEXT &&
                                    view.rootView.findViewById<View>(nextId)?.requestFocus() == true
                            }
                        }
                        onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus -> focused = hasFocus }
                        doAfterTextChanged { if (!applyingDraft) updateValue(it.toString()) }
                        if (autoFocus) post { focusAndShowKeyboard() }
                    }
                },
                update = { input ->
                    input.contentDescription = label
                    input.isEnabled = enabled
                    input.updateDraft(value)
                    with(density) {
                        input.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.sp.toPx())
                        input.setPaddingRelative(14.dp.roundToPx(), 12.dp.roundToPx(),
                            14.dp.roundToPx(), 12.dp.roundToPx())
                        if (!singleLine) input.setLineHeight(21.sp.roundToPx())
                    }
                    if (input.hint != placeholder) input.hint = placeholder
                    input.setHintTextColor(colors.onSurfaceVariant.toArgb())
                    input.setTextColor(colors.onSurface.toArgb())
                    if (Build.VERSION.SDK_INT >= 29) {
                        input.textCursorDrawable?.setTint((if (errorMessage != null) colors.error else colors.primary).toArgb())
                    }
                },
            )
        }
    }
}

private class ReadingQueueEditText(context: Context, limit: Int, singleLine: Boolean) : EditText(context) {
    var applyingDraft = false
        private set
    private var showKeyboardOnWindowFocus = false

    init {
        val singleLineLimit = InputFilter.LengthFilter(limit)
        filters = arrayOf(InputFilter { source, start, end, dest, dstart, dend ->
            when {
                applyingDraft -> null
                singleLine -> singleLineLimit.filter(source, start, end, dest, dstart, dend)
                // Let an existing long note shrink without truncating it or letting it grow.
                dest.length - (dend - dstart) + (end - start) > maxOf(limit, dest.length) ->
                    dest.subSequence(dstart, dend)
                else -> null
            }
        })
    }

    fun updateDraft(value: String) {
        if (value.contentEquals(text)) return
        applyingDraft = true
        try {
            setText(value)
            setSelection(value.length)
        } finally {
            applyingDraft = false
        }
    }

    fun focusAndShowKeyboard() {
        if (requestFocus()) {
            if (hasWindowFocus()) showKeyboard() else showKeyboardOnWindowFocus = true
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && showKeyboardOnWindowFocus) {
            showKeyboardOnWindowFocus = false
            showKeyboard()
        }
    }

    private fun showKeyboard() {
        post {
            if (isFocused) SoftwareKeyboardControllerCompat(this).show()
        }
    }
}

@Composable
private fun QueueFileRow(attached: Book?, enabled: Boolean, pick: () -> Unit, detach: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ready = attached != null
    val fileAction = stringResource(if (ready) R.string.reading_queue_replace_file else R.string.fr_attach)
    Row(Modifier.fillMaxWidth().background(colors.sheetControl, RoundedCornerShape(16.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClickLabel = fileAction, onClick = pick),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val plate = animateColorAsState(if (ready) colors.highlightSurface else colors.floatingSurface, FrogMotion.fade(), label = "queue file")
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).drawBehind { drawRect(plate.value) }, contentAlignment = Alignment.Center) {
                Swapping(ready) {
                    Icon(frogIcon(if (it) R.drawable.ic_fr_file_check_2 else R.drawable.ic_fr_paperclip),
                        null, Modifier.size(18.dp), tint = if (it) colors.onHighlightSurface else colors.primary)
                }
            }
            Swapping(attached?.format, Modifier.weight(1f)) { format ->
                Column(Modifier.fillMaxWidth()) {
                    Text(if (format != null) stringResource(R.string.rq_file_attached, format.name)
                        else stringResource(R.string.rq_no_file), fontSize = 13.sp, lineHeight = 18.sp,
                        letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(if (format != null) R.string.rq_file_ready else R.string.rq_file_hint),
                        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
                }
            }
        }
        FrogButton(onClick = if (ready) detach else pick, enabled = enabled, tone = if (ready) ButtonTone.PLAIN else ButtonTone.QUIET) {
            Text(stringResource(if (ready) R.string.rq_detach else R.string.rq_attach),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
        }
    }
}
