package com.example.frogreader.ui.translation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.translation.EXTERNAL_TEXT_ASK_EVERY_TIME
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.data.translation.ExternalTextApp
import com.example.frogreader.data.translation.TextIntentMechanism
import com.example.frogreader.ui.settings.ExternalTextActionSettingsRow
import com.example.frogreader.ui.settings.SettingsCard
import com.example.frogreader.ui.settings.SettingsDivider
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.floatingSurface

@Preview(name = "Translate picker · Light", widthDp = 393, heightDp = 640)
@Composable
private fun TranslatePickerLightPreview() = PickerPreview(AppTheme.WHITE, ExternalTextAction.TRANSLATE)

@Preview(name = "Translate picker · Beige expanded", widthDp = 393, heightDp = 680)
@Composable
private fun TranslatePickerBeigeExpandedPreview() = PickerPreview(
    theme = AppTheme.SEPIA,
    action = ExternalTextAction.TRANSLATE,
    initialOtherAppsExpanded = true,
)

@Preview(name = "Dictionary picker · Beige", widthDp = 393, heightDp = 640)
@Composable
private fun DictionaryPickerBeigePreview() = PickerPreview(AppTheme.SEPIA, ExternalTextAction.DEFINE)

@Preview(name = "Search picker · Midnight", widthDp = 393, heightDp = 640)
@Composable
private fun SearchPickerMidnightPreview() = PickerPreview(AppTheme.OLED, ExternalTextAction.SEARCH)

@Preview(name = "Translate picker · narrow large text", widthDp = 320, heightDp = 720, fontScale = 1.5f)
@Composable
private fun TranslatePickerLargeTextPreview() = PickerPreview(AppTheme.WHITE, ExternalTextAction.TRANSLATE)

@Preview(name = "Dictionary picker · narrow large text", widthDp = 320, heightDp = 720, fontScale = 1.5f)
@Composable
private fun DictionaryPickerLargeTextPreview() = PickerPreview(AppTheme.SEPIA, ExternalTextAction.DEFINE)

@Preview(name = "Search picker · narrow large text", widthDp = 320, heightDp = 720, fontScale = 1.5f)
@Composable
private fun SearchPickerLargeTextPreview() = PickerPreview(AppTheme.OLED, ExternalTextAction.SEARCH)

@Preview(name = "Dictionary picker · empty", widthDp = 393, heightDp = 560)
@Composable
private fun EmptyDictionaryPickerPreview() = PickerPreview(AppTheme.SEPIA, ExternalTextAction.DEFINE, emptyList())

@Preview(name = "Search picker · loading", widthDp = 393, heightDp = 560)
@Composable
private fun LoadingSearchPickerPreview() = PickerPreview(AppTheme.WHITE, ExternalTextAction.SEARCH, null)

@Preview(name = "External app settings · Light", widthDp = 393, heightDp = 640)
@Composable
private fun ExternalSettingsLightPreview() = SettingsPreview(AppTheme.WHITE)

@Preview(name = "External app settings · Beige", widthDp = 393, heightDp = 640)
@Composable
private fun ExternalSettingsBeigePreview() = SettingsPreview(AppTheme.SEPIA)

@Preview(name = "External app settings · Midnight", widthDp = 393, heightDp = 640)
@Composable
private fun ExternalSettingsMidnightPreview() = SettingsPreview(AppTheme.OLED)

@Preview(name = "External app settings · narrow large text", widthDp = 320, heightDp = 720, fontScale = 1.5f)
@Composable
private fun ExternalSettingsLargeTextPreview() = SettingsPreview(AppTheme.SEPIA)

/** In-memory fixtures exercise the production content without querying installed packages. */
private fun sampleApps(action: ExternalTextAction): List<ExternalTextApp> {
    val mechanism = when (action) {
        ExternalTextAction.TRANSLATE -> TextIntentMechanism.PROCESS_TEXT
        ExternalTextAction.DEFINE -> TextIntentMechanism.DEFINE
        ExternalTextAction.SEARCH -> TextIntentMechanism.WEB_SEARCH
    }
    return listOf(
        ExternalTextApp("sample/First", "Preferred app", "Selected text", mechanism, "sample/First"),
        ExternalTextApp("sample/Second", "Offline reference", "Look up words and phrases", mechanism, "sample/Second"),
        ExternalTextApp(
            id = "sample/Third",
            label = "Another installed app",
            actionLabel = "Search reference",
            mechanism = mechanism,
            component = "sample/Third",
            isSecondary = action == ExternalTextAction.TRANSLATE,
        ),
    )
}

@Composable
private fun PickerPreview(
    theme: AppTheme,
    action: ExternalTextAction,
    apps: List<ExternalTextApp>? = sampleApps(action),
    initialOtherAppsExpanded: Boolean = false,
) {
    var selected by remember { mutableStateOf<String?>(apps?.firstOrNull()?.id) }
    FrogReaderTheme(theme) {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.scrim.copy(alpha = 0.32f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                color = scheme.floatingSurface,
                tonalElevation = 0.dp,
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 10.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(scheme.outlineVariant),
                    )
                    ExternalTextAppPickerSheetContent(
                        action = action,
                        apps = apps,
                        selected = selected,
                        onChoose = { selected = it.id },
                        onDismiss = {},
                        onReset = { selected = null },
                        onAskEveryTime = { selected = EXTERNAL_TEXT_ASK_EVERY_TIME },
                        initialOtherAppsExpanded = initialOtherAppsExpanded,
                        appIcon = { _, isSelected ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) scheme.surfaceContainerLowest else scheme.surfaceContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPreview(theme: AppTheme) {
    FrogReaderTheme(theme) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            SettingsCard {
                ExternalTextAction.entries.forEachIndexed { index, action ->
                    if (index > 0) SettingsDivider()
                    ExternalTextActionSettingsRow(
                        action = action,
                        selectedLabel = stringResource(
                            when (action) {
                                ExternalTextAction.TRANSLATE -> R.string.external_text_ask_every_time
                                ExternalTextAction.DEFINE -> R.string.external_text_not_selected
                                ExternalTextAction.SEARCH -> R.string.external_text_unavailable
                            },
                        ),
                        onClick = {},
                    )
                }
            }
        }
    }
}
