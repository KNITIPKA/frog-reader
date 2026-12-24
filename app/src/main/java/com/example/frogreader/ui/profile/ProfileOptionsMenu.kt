package com.example.frogreader.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem

@Composable
internal fun ProfileOptionsMenu(expanded: Boolean, onDismiss: () -> Unit, onChangeName: () -> Unit, onChangeAvatar: () -> Unit) {
    FrogMenu(expanded, onDismiss) {
        FrogMenuItem(R.drawable.ic_fr_pencil, stringResource(R.string.profile_edit_name), { onDismiss(); onChangeName() })
        FrogMenuItem(R.drawable.ic_fr_image, stringResource(R.string.profile_photo_change), { onDismiss(); onChangeAvatar() })
    }
}
