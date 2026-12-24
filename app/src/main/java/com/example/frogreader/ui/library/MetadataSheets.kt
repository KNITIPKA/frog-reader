package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.FrogField
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetButton
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.components.SheetTone
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.util.Locale

/** A genre of one's own, or several of the usual ones: each tap on a suggestion adds it at once. */
@Composable
internal fun GenreSheet(genres: List<String>, typed: String, onTyped: (String) -> Unit, onGenres: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val suggestions = remember(genres) {
        val have = genres.map { it.lowercase() }.toSet()
        SuggestedGenres.filterNot { it.lowercase() in have }
    }
    FrogSheet(onDismiss) { close ->
        val accept = {
            val added = splitTagInput(typed)
            if (added.isNotEmpty()) close {
                onGenres(appendUniqueTags(genres, added))
                onDismiss()
            }
        }
        SheetQuestion(stringResource(R.string.book_edit_add_genre), null) { close(onDismiss) }
        FrogField(typed, onTyped, label = null, stringResource(R.string.book_details_add_genre_hint), fill = colors.sheetControl,
            description = stringResource(R.string.book_edit_add_genre),
            options = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            actions = KeyboardActions { accept() })
        Spacer(Modifier.height(8.dp))
        // A chip's touch area is taller than the chip, which already keeps the lines apart.
        GlidingChips(suggestions, gap = 7.dp, lineGap = 0.dp) { suggestion ->
            Surface(
                onClick = {
                    haptics.tick()
                    onGenres(appendUniqueTags(genres, listOf(suggestion)))
                },
                shape = RoundedCornerShape(12.dp), color = colors.sheetControl, contentColor = colors.onSurface,
            ) {
                Row(Modifier.heightIn(min = 40.dp).padding(start = 10.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(frogIcon(R.drawable.ic_fr_plus), null, Modifier.size(14.dp), tint = colors.primary)
                    Text(suggestion, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SheetConfirm(stringResource(R.string.metadata_close), stringResource(R.string.fr_add), onCancel = { close(onDismiss) }, onConfirm = accept,
            cancelColor = colors.sheetControl, icon = null, danger = false, ready = typed.isNotBlank())
    }
}

/** The usual languages in one tap; any other by its code. */
@Composable
internal fun LanguageSheet(current: String, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    var code by rememberSaveable { mutableStateOf(current) }
    val names = remember { CommonLanguageTags.map { it to languageName(it) } }
    FrogSheet(onDismiss) { close ->
        val choose = { tag: String ->
            if (!tag.equals(current, ignoreCase = true)) haptics.tick()
            close { onChoose(tag); onDismiss() }
        }
        SheetQuestion(stringResource(R.string.details_language), null) { close(onDismiss) }
        FrogField(code, { code = it.trim() }, stringResource(R.string.book_edit_custom_language), stringResource(R.string.metadata_language_hint),
            fill = colors.sheetControl, options = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            actions = KeyboardActions { choose(code) })
        // Offered only once there is something typed to save.
        Unfolding(code != current && code.isNotEmpty(), gap = 8.dp) {
            SheetButton(stringResource(R.string.edit_save), { choose(code) }, Modifier.fillMaxWidth(),
                color = colors.highlightSurface, contentColor = colors.onHighlightSurface)
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            names.forEachIndexed { index, (tag, name) ->
                val chosen = current.equals(tag, ignoreCase = true)
                SheetRow(null, name, { choose(tag) }, first = index == 0, last = index == names.lastIndex, value = tag,
                    active = chosen, trailing = R.drawable.ic_fr_check.takeIf { chosen })
            }
        }
        if (current.isNotBlank()) {
            Spacer(Modifier.height(9.dp))
            SheetRow(R.drawable.ic_fr_x, stringResource(R.string.library_clear_selection), { choose("") }, first = true, last = true,
                tone = SheetTone.MUTED, trailing = null)
        }
    }
}

private val SuggestedGenres = listOf(
    "Science Fiction",
    "Fantasy",
    "Classic",
    "Literary Fiction",
    "Mystery",
    "Philosophy",
    "History",
    "Non-fiction",
    "Psychology",
    "Biography & Memoir",
    "Poetry",
    "Adventure",
)

/** "English (United States)": two kinds of one language must not look the same. */
private fun languageName(tag: String): String {
    val region = Locale.forLanguageTag(tag).getDisplayCountry(Locale.getDefault())
    val language = formatLanguageDisplay(tag, includeCode = false)
    return if (region.isBlank()) language else "$language ($region)"
}

private val CommonLanguageTags = listOf(
    "en",
    "en-US",
    "en-GB",
    "uk",
    "de",
    "fr",
    "es",
    "pl",
    "it",
    "pt",
    "ja",
    "zh",
    "ru",
)

internal fun splitTagInput(raw: String): List<String> =
    raw.split(',', '\n', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

internal fun appendUniqueTags(existing: List<String>, additions: List<String>): List<String> {
    if (additions.isEmpty()) return existing
    val seen = existing.map { it.lowercase() }.toMutableSet()
    val result = existing.toMutableList()
    additions.forEach { candidate ->
        if (seen.add(candidate.lowercase())) {
            result += candidate
        }
    }
    return result
}
