package com.example.frogreader.ui.settings

import android.content.ClipData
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
internal fun AboutSheet(onDismiss: () -> Unit, onOpenFailed: (String) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val appInfo = remember(context) { installedAppInfo(context) }
    val copyFailedMessage = stringResource(R.string.settings_about_diagnostics_failed)
    val copyLabel = stringResource(R.string.settings_about_diagnostics)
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
            onOpenLink = { link -> context.openContact(link)?.let { onOpenFailed(resources.getString(it)) } },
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
    onOpenLink: (ContactLink) -> Unit,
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
            ContactLinks.direct.forEachIndexed { index, link ->
                SheetQuickButton(link.icon, stringResource(link.title), { onOpenLink(link) }, Modifier.weight(1f).fillMaxHeight(),
                    first = index == 0, last = index == ContactLinks.direct.lastIndex, topRounded = true)
            }
        }
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            SheetRow(R.drawable.ic_fr_file_text, stringResource(if (copied) R.string.settings_about_diagnostics_copied else R.string.settings_about_diagnostics),
                onCopyDiagnostics, last = true, detail = stringResource(R.string.settings_about_diagnostics_subtitle),
                trailing = if (copied) R.drawable.ic_fr_check else R.drawable.ic_fr_copy)
        }
    }

    AboutSection(R.string.settings_about_project)
    AboutLinks(listOfNotNull(ContactLinks.repository, ContactLinks.releases, ContactLinks.donate), onOpenLink)
    AboutSection(R.string.settings_about_updates)
    AboutLinks(listOf(ContactLinks.channel), onOpenLink)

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
private fun AboutLinks(links: List<ContactLink>, onOpenLink: (ContactLink) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        links.forEachIndexed { index, link ->
            SheetRow(link.icon, stringResource(link.title), { onOpenLink(link) }, first = index == 0, last = index == links.lastIndex,
                detail = link.subtitle?.let { stringResource(it) }, trailing = R.drawable.ic_fr_external_link)
        }
    }
}
