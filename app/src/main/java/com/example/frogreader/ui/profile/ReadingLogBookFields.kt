package com.example.frogreader.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.cardSurface

/** A book remembered by hand: its cover with a camera badge, title and author. */
@Composable
internal fun ReadingLogBookFields(
    title: String, author: String, cover: Any?, enabled: Boolean, titleIsError: Boolean,
    onTitleChange: (String) -> Unit, onAuthorChange: (String) -> Unit,
    onGallery: () -> Unit, onCamera: () -> Unit, onRemoveCover: (() -> Unit)?,
) {
    val fill = MaterialTheme.colorScheme.cardSurface
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val fields: @Composable ColumnScope.() -> Unit = {
        FrogField(title, onTitleChange, stringResource(R.string.edit_field_title), stringResource(R.string.reading_log_required), enabled, fill,
            error = stringResource(R.string.metadata_title_required).takeIf { titleIsError },
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))
        FrogField(author, onAuthorChange, stringResource(R.string.reading_queue_author), stringResource(R.string.reading_log_optional), enabled, fill,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            actions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }))
    }
    val picture: @Composable () -> Unit = { CoverChoice(cover, enabled, onGallery, onCamera, onRemoveCover) }
    if (LocalDensity.current.fontScale > 1.3f) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        picture()
        fields()
    } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        picture()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = fields)
    }
}

@Composable
private fun CoverChoice(cover: Any?, enabled: Boolean, onGallery: () -> Unit, onCamera: () -> Unit, onRemove: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var menu by remember { mutableStateOf(false) }
    val action = stringResource(if (cover == null) R.string.metadata_add_cover else R.string.edit_change_cover)
    val open = { focus.clearFocus(); keyboard?.hide(); menu = true }
    Box(Modifier.padding(top = 23.dp).size(90.dp, 128.dp)) {
        Box(Modifier.size(84.dp, 122.dp).clip(RoundedCornerShape(11.dp)).background(colors.cardSurface)
            .clickable(enabled = enabled, role = Role.Button, onClick = open).semantics { contentDescription = action }) {
            Swapping(cover, Modifier.fillMaxSize(), Alignment.Center) { shown ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (shown != null) AsyncImage(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(frogIcon(R.drawable.ic_fr_book_open), null, Modifier.size(26.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).size(30.dp).background(colors.primary, CircleShape)
            .border(2.dp, colors.surface, CircleShape), Alignment.Center) {
            Icon(frogIcon(R.drawable.ic_fr_camera), null, Modifier.size(15.dp), tint = colors.onPrimary)
        }
        FrogMenu(menu && enabled, { menu = false }) {
            FrogMenuItem(R.drawable.ic_fr_image, stringResource(R.string.reading_log_cover_gallery), { menu = false; onGallery() })
            FrogMenuItem(R.drawable.ic_fr_camera, stringResource(R.string.reading_log_cover_camera), { menu = false; onCamera() })
            if (onRemove != null) FrogMenuItem(R.drawable.ic_fr_trash_2, stringResource(R.string.metadata_remove_cover),
                { menu = false; onRemove() }, danger = true)
        }
    }
}
