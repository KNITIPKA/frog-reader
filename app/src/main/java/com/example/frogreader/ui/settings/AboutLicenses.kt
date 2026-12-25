package com.example.frogreader.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.profile.ReadingLogChoice
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.floatingSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AboutLicensePage { APP, THIRD_PARTY }

private val LicenseParagraphSplitRegex = Regex("\\n\\s*\\n")

/** Packaged texts remain available without a network connection. */
@Composable
internal fun AboutLicensesDialog(initialPage: AboutLicensePage, onDismiss: () -> Unit) {
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.floatingSurface) {
            Column(Modifier.texturedBackground(MaterialTheme.colorScheme.floatingSurface).safeDrawingPadding().padding(horizontal = 16.dp)) {
                SheetQuestion(stringResource(R.string.settings_about_licenses), null, onDismiss)
                ReadingLogChoice(
                    listOf(stringResource(R.string.settings_about_license_app), stringResource(R.string.settings_about_license_third_party)),
                    page.ordinal, enabled = true, { page = AboutLicensePage.entries[it] }, Modifier.padding(bottom = 14.dp),
                )
                val step = FrogMotion.rememberStep()
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = { step(targetState > initialState) },
                    label = "licensePage",
                ) { LicenseTexts(it) }
            }
        }
    }
}

@Composable
private fun LicenseTexts(page: AboutLicensePage) {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.settings_about_license_failed)
    val paragraphs by produceState<List<String>?>(null, page, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val files = if (page == AboutLicensePage.APP) {
                    listOf("gpl-3.0.txt")
                } else {
                    listOf("third-party-notices.txt", "Apache-2.0.txt", "jsoup-MIT.txt", "brotli-MIT.txt",
                        "commonmark-BSD.txt", "pdfium-LICENSE.txt", "pdfium-third-party-notices.txt",
                        "rust-third-party-notices.txt", "mermaid-MIT.txt", "mermaid-third-party-notices.txt",
                        "literata-OFL.txt", "ibm-plex-OFL.txt", "liberation-OFL.txt", "tabler-icons-MIT.txt")
                }
                files.flatMap { file ->
                    context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
                        .split(LicenseParagraphSplitRegex)
                }
            }.getOrDefault(listOf(unavailable))
        }
    }
    val texts = paragraphs.orEmpty()
    val shown = animateFloatAsState(if (paragraphs == null) 0f else 1f, FrogMotion.fadeAlpha, label = "licenseTexts")
    LazyColumn(
        Modifier.fillMaxSize().graphicsLayer { alpha = shown.value },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (page == AboutLicensePage.APP) {
            item(key = "app_notice", contentType = "notice") {
                Text(stringResource(R.string.settings_about_license_notice), style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(count = texts.size, key = { it }, contentType = { "paragraph" }) { index ->
            Text(texts[index], style = MaterialTheme.typography.bodySmall)
        }
    }
}
