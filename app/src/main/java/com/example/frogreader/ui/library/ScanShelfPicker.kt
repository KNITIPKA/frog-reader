package com.example.frogreader.ui.library

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.model.Shelf
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.theme.cardSurface

/** The folder of the library the scanned books go to. */
@Composable
internal fun ScanShelfPicker(
    destination: ImportShelfDestination?,
    folderName: String,
    shelves: List<Shelf>,
    onSelect: (ImportShelfDestination?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptics = LocalFrogHaptics.current
    fun pick(next: ImportShelfDestination?) {
        expanded = false
        if (next != destination) haptics.tick()
        onSelect(next)
    }
    val unnamedShelf = stringResource(R.string.shelf_unnamed)
    val label = when (destination) {
        null -> stringResource(R.string.scan_shelf_none)
        is ImportShelfDestination.New -> stringResource(R.string.scan_shelf_create)
        is ImportShelfDestination.Existing -> shelves.firstOrNull { it.id == destination.shelfId }
            ?.name?.ifBlank { unnamedShelf } ?: stringResource(R.string.scan_shelf_unavailable)
    }

    Column(modifier = modifier) {
        Box {
            val press = remember { MutableInteractionSource() }
            Surface(
                onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().pressScale(press), interactionSource = press,
                shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.cardSurface,
            ) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.scan_shelf_target, label),
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(frogIcon(R.drawable.ic_fr_chevron_down), contentDescription = null, Modifier.size(18.dp).turnedWhen(expanded),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FrogMenu(expanded, { expanded = false }) {
                FrogMenuItem(R.drawable.ic_fr_library, stringResource(R.string.scan_shelf_none), { pick(null) }, selected = destination == null)
                FrogMenuItem(R.drawable.ic_fr_folder_plus, stringResource(R.string.scan_shelf_create), {
                    pick(ImportShelfDestination.New((destination as? ImportShelfDestination.New)?.name ?: folderName))
                }, selected = destination is ImportShelfDestination.New)
                shelves.forEach { shelf ->
                    FrogMenuItem(R.drawable.ic_fr_folder, shelf.name.ifBlank { unnamedShelf }, { pick(ImportShelfDestination.Existing(shelf.id)) },
                        selected = (destination as? ImportShelfDestination.Existing)?.shelfId == shelf.id)
                }
            }
        }
        val naming = destination as? ImportShelfDestination.New
        Unfolding(naming != null, 8.dp) {
            FrogField(rememberLast(naming)?.name.orEmpty(), { if (naming != null) onSelect(ImportShelfDestination.New(it)) },
                stringResource(R.string.scan_shelf_name), stringResource(R.string.shelf_name_hint))
        }
        Unfolding(destination != null, 8.dp) {
            Text(
                text = stringResource(R.string.scan_shelf_duplicates),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
