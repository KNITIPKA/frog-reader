package com.example.frogreader.ui.settings

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.example.frogreader.R
import com.example.frogreader.ui.components.EditorLabel
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.SheetQuickButton
import com.example.frogreader.ui.components.SheetRow
import com.example.frogreader.ui.motion.LocalFrogHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class AboutLink(
    val title: Int,
    val subtitle: Int?,
    val uri: String,
    val drawable: Int,
)

private val supportLinks = listOf(
    AboutLink(
        R.string.settings_about_telegram, null,
        "https://t.me/knitipka", drawable = R.drawable.ic_about_telegram,
    ),
    AboutLink(
        R.string.settings_about_signal, null,
        "https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb",
        drawable = R.drawable.ic_about_signal,
    ),
    AboutLink(
        R.string.settings_about_email, null,
        "mailto:knitipka@proton.me", drawable = R.drawable.ic_fr_mail,
    ),
)

private val projectLinks = listOf(
    AboutLink(
        R.string.settings_about_github, R.string.settings_about_github_subtitle,
        "https://github.com/KNITIPKA/frog-reader", drawable = R.drawable.ic_about_github,
    ),
    AboutLink(
        R.string.settings_about_releases, R.string.settings_about_releases_subtitle,
        "https://github.com/KNITIPKA/frog-reader/releases", drawable = R.drawable.ic_fr_tag,
    ),
)

private val channelLink = AboutLink(
    R.string.settings_about_channel, R.string.settings_about_channel_subtitle,
    "https://t.me/frogreader", drawable = R.drawable.ic_fr_megaphone,
)

@Composable
internal fun AboutSheet(onDismiss: () -> Unit, onOpenFailed: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val appInfo = remember(context) { installedAppInfo(context) }
    val failedMessage = stringResource(R.string.settings_link_failed)
    val copyFailedMessage = stringResource(R.string.settings_about_diagnostics_failed)
    val copyLabel = stringResource(R.string.settings_about_diagnostics)
    val emailSubject = stringResource(R.string.settings_about_email_subject)
    var copied by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var licensePage by remember { mutableStateOf<AboutLicensePage?>(null) }
    val haptics = LocalFrogHaptics.current
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }
    FrogSheet(onDismiss) { close ->
        AboutContent(
            versionName = appInfo.versionName,
            copied = copied,
            onDismiss = { close(onDismiss) },
            onOpenLink = { uri ->
                val intent = if (uri.startsWith("mailto:")) {
                    Intent(Intent.ACTION_SENDTO, uri.toUri()).putExtra(Intent.EXTRA_SUBJECT, emailSubject)
                } else {
                    Intent(Intent.ACTION_VIEW, uri.toUri())
                }
                runCatching { context.startActivity(intent) }
                    .onFailure { onOpenFailed(failedMessage) }
            },
            onCopyDiagnostics = {
                if (!copying) scope.launch {
                    copying = true
                    copied = false
                    try {
                        val diagnostics = collectAppDiagnosticInfo(context, appInfo)
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(copyLabel, diagnostics)))
                        copied = true
                        haptics.confirm()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        onOpenFailed(copyFailedMessage)
                    } finally {
                        copying = false
                    }
                }
            },
            onOpenLicenses = { licensePage = it },
        )
    }
    licensePage?.let { page ->
        AboutLicensesDialog(initialPage = page, onDismiss = { licensePage = null })
    }
}

@Composable
internal fun ColumnScope.AboutContent(
    versionName: String,
    copied: Boolean,
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenLicenses: (AboutLicensePage) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    SheetQuestion(stringResource(R.string.app_name), null, onDismiss)
    Text(
        stringResource(R.string.settings_about_version, versionName),
        Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.settings_about_view_license)) { onOpenLicenses(AboutLicensePage.APP) },
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, color = colors.primary,
    )
    Text(stringResource(R.string.settings_about_intro), Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
        color = colors.onSurfaceVariant)

    AboutSection(R.string.settings_about_support)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            supportLinks.forEachIndexed { index, link ->
                SheetQuickButton(link.drawable, stringResource(link.title), { onOpenLink(link.uri) }, Modifier.weight(1f).fillMaxHeight(),
                    first = index == 0, last = index == supportLinks.lastIndex, topRounded = true)
            }
        }
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            SheetRow(R.drawable.ic_fr_file_text, stringResource(if (copied) R.string.settings_about_diagnostics_copied else R.string.settings_about_diagnostics),
                onCopyDiagnostics, last = true, detail = stringResource(R.string.settings_about_diagnostics_subtitle),
                trailing = if (copied) R.drawable.ic_fr_check else R.drawable.ic_fr_copy)
        }
    }

    AboutSection(R.string.settings_about_project)
    AboutLinks(projectLinks, onOpenLink)
    AboutSection(R.string.settings_about_updates)
    AboutLinks(listOf(channelLink), onOpenLink)

    Text(
        stringResource(R.string.settings_about_credits),
        Modifier.fillMaxWidth().padding(top = 14.dp)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.settings_about_view_third_party)) { onOpenLicenses(AboutLicensePage.THIRD_PARTY) },
        fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

@Composable
private fun AboutSection(title: Int) = EditorLabel(stringResource(title), Modifier.padding(start = 2.dp, top = 18.dp, bottom = 8.dp))

@Composable
private fun AboutLinks(links: List<AboutLink>, onOpenLink: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        links.forEachIndexed { index, link ->
            SheetRow(link.drawable, stringResource(link.title), { onOpenLink(link.uri) }, first = index == 0, last = index == links.lastIndex,
                detail = link.subtitle?.let { stringResource(it) }, trailing = R.drawable.ic_fr_external_link)
        }
    }
}
