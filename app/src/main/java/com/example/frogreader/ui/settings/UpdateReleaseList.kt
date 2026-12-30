package com.example.frogreader.ui.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.stats.insights.InsightInk
import com.example.frogreader.ui.theme.cardSurface

/** Between the joined parts of one group, as in the rest of Settings. */
private val UpdateSeam = 3.dp
private val UpdateSeamShape = RoundedCornerShape(6.dp)
private val UpdateGroupShape = RoundedCornerShape(28.dp)

private const val COLLAPSED_BULLET_LIMIT = 4

internal data class TimelineReleaseItem(
    val key: String,
    val title: String,
    val notes: String,
    val publishedAt: String? = null,
    val isLatest: Boolean = false,
    val isPrerelease: Boolean = false,
    val isInstalled: Boolean = false,
)

/** The only release needs no name of its own: the top of the page has just said it. Several fold under theirs. */
@Composable
internal fun ReleaseTimelineList(releases: List<TimelineReleaseItem>) {
    if (releases.size == 1) Column(Modifier.fillMaxWidth().clip(UpdateGroupShape)) { ReleaseNotes(releases.single()) }
    else Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        releases.forEachIndexed { index, release -> FoldingRelease(release, defaultExpanded = index == 0) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoldingRelease(release: TimelineReleaseItem, defaultExpanded: Boolean) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(release.key) { mutableStateOf(defaultExpanded) }
    val date = remember(release.publishedAt) { formatReleaseDate(release.publishedAt) }
    val spoken = stringResource(if (expanded) R.string.updates_expanded else R.string.updates_collapsed)
    Column(Modifier.fillMaxWidth().clip(UpdateGroupShape)) {
        Row(
            Modifier.fillMaxWidth().clip(UpdateSeamShape).background(colors.cardSurface)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = spoken }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(release.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
                    if (release.isLatest) Badge(R.string.updates_badge_latest, colors.primaryContainer, colors.onPrimaryContainer)
                    if (release.isPrerelease) Badge(R.string.updates_badge_prerelease, colors.tertiaryContainer, colors.onTertiaryContainer)
                    if (release.isInstalled) Badge(R.string.updates_badge_installed, colors.secondaryContainer, colors.onSecondaryContainer)
                }
                if (date != null) Text(date, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.turnedWhen(expanded), tint = colors.onSurfaceVariant)
        }
        Unfolding(expanded, gap = UpdateSeam) { ReleaseNotes(release) }
    }
}

@Composable
private fun Badge(label: Int, container: Color, content: Color) = Text(
    stringResource(label),
    Modifier.clip(RoundedCornerShape(percent = 50)).background(container).padding(horizontal = 8.dp, vertical = 3.dp),
    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = content, maxLines = 1,
)

@Composable
private fun ReleaseNotes(release: TimelineReleaseItem) {
    val parsed = remember(release.notes) { UpdateChangelogParser.parse(release.notes) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(UpdateSeam)) {
        if (parsed.isEmpty) Text(
            stringResource(R.string.updates_no_notes),
            Modifier.fillMaxWidth().clip(UpdateSeamShape).background(MaterialTheme.colorScheme.cardSurface).padding(20.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        parsed.sections.forEach { CategoryNotes(release.key, it) }
    }
}

/** One kind of change on a card of its own color, with letters large enough to be read at a glance. */
@Composable
private fun CategoryNotes(releaseKey: String, section: ChangelogSection) {
    val ink = categoryInk(section.category)
    var showAll by rememberSaveable(releaseKey, section.category.name) { mutableStateOf(false) }
    val first = remember(section.items) { section.items.take(COLLAPSED_BULLET_LIMIT) }
    val rest = remember(section.items) { section.items.drop(COLLAPSED_BULLET_LIMIT) }
    val title = stringResource(categoryTitle(section.category))

    Column(Modifier.fillMaxWidth().clip(UpdateSeamShape).background(ink.card).padding(20.dp)) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(categoryIcon(section.category), null, Modifier.size(28.dp), tint = ink.label)
            Text(
                if (section.category == ReleaseCategory.OTHER) section.heading.ifBlank { title } else title,
                Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ink.label,
            )
            Text(section.items.size.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ink.label)
        }
        Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(16.dp)) { first.forEach { Change(it, ink) } }
        Unfolding(showAll && rest.isNotEmpty(), gap = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { rest.forEach { Change(it, ink) } }
        }
        if (rest.isNotEmpty()) {
            val touch = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp).pressScale(touch).clip(RoundedCornerShape(16.dp)).background(ink.faint)
                    .clickable(touch, LocalIndication.current, role = Role.Button) { showAll = !showAll }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                Arrangement.Center, Alignment.CenterVertically,
            ) {
                Swap(showAll) { all ->
                    Text(
                        if (all) stringResource(R.string.updates_show_less) else stringResource(R.string.updates_show_all, section.items.size),
                        style = MaterialTheme.typography.titleMedium, color = ink.text,
                    )
                }
                Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.padding(start = 6.dp).size(20.dp).turnedWhen(showAll), tint = ink.text)
            }
        }
    }
}

@Composable
private fun Change(text: String, ink: InsightInk) {
    val (lead, more) = remember(text) { splitChange(text) }
    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp)
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
        // As tall as a line of the text, so the dot stands at the middle of the first one.
        Box(Modifier.size(8.dp, line), Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(ink.accent)) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(lead, style = style, color = ink.text)
            if (more != null) Text(more, style = MaterialTheme.typography.bodyLarge, color = ink.quiet)
        }
    }
}

private val ExplainingComma = Regex(""", (?=(?:an?|with|from) .{24})""")

/** "Statistics is here: charts and more" is a headline and what it means. A sentence without that, or with only a few words after it, stays whole. */
internal fun splitChange(text: String): Pair<String, String?> {
    val colon = text.indexOf(": ").takeIf { it > 0 }
    val cut = colon ?: ExplainingComma.find(text)?.range?.first ?: return text to null
    return text.take(cut) to text.substring(cut + 2).trim().replaceFirstChar(Char::uppercase)
}

@Composable
private fun categoryInk(category: ReleaseCategory): InsightInk {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme, category) {
        InsightInk(
            scheme,
            when (category) {
                ReleaseCategory.NEW -> FolderColor.SAGE
                ReleaseCategory.PERFORMANCE -> FolderColor.AMBER
                ReleaseCategory.IMPROVEMENTS -> FolderColor.BLUE
                ReleaseCategory.FIXES -> FolderColor.ROSE
                ReleaseCategory.OTHER -> FolderColor.VIOLET
            },
        )
    }
}

@Composable
private fun categoryIcon(category: ReleaseCategory): ImageVector = frogIcon(
    when (category) {
        ReleaseCategory.NEW -> R.drawable.ic_fr_sparkles
        ReleaseCategory.PERFORMANCE -> R.drawable.ic_fr_gauge
        ReleaseCategory.IMPROVEMENTS -> R.drawable.ic_fr_sliders_horizontal
        ReleaseCategory.FIXES -> R.drawable.ic_fr_bug
        ReleaseCategory.OTHER -> R.drawable.ic_fr_file_text
    },
)

private fun categoryTitle(category: ReleaseCategory): Int = when (category) {
    ReleaseCategory.NEW -> R.string.updates_category_new
    ReleaseCategory.PERFORMANCE -> R.string.updates_category_performance
    ReleaseCategory.IMPROVEMENTS -> R.string.updates_category_improvements
    ReleaseCategory.FIXES -> R.string.updates_category_fixes
    ReleaseCategory.OTHER -> R.string.updates_category_other
}
