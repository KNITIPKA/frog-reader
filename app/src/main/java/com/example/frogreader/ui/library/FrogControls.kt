package com.example.frogreader.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.sided

/**
 * The controls the library is built out of, shared with every screen that has
 * to sit next to it.
 *
 * They live here rather than inside LibraryScreen because a second screen that
 * re-derives "what a Frog Reader button looks like" from a screenshot ends up
 * subtly wrong in ten places at once — a border here, a stock Material shape
 * there — and the app stops reading as one thing.
 */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrogHeaderContent(
    query: String,
    onQueryChange: (String) -> Unit,
    searchHint: String,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    searchEnabled: Boolean = true,
    onSearchClick: (() -> Unit)? = null,
    controlColor: Color? = null,
    settingsHasBadge: Boolean = false,
    searchShape: Shape = CircleShape,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = WindowInsets.systemBarsIgnoringVisibility
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth()
            .padding(contentPadding)
            .padding(start = 16.dp, end = 16.dp, top = if (controlColor != null) 4.dp else 10.dp,
                bottom = if (controlColor != null) 0.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (controlColor != null) 12.dp else 16.dp),
    ) {
        Row(
            modifier = if (controlColor != null) Modifier.clip(searchShape).background(controlColor)
                .padding(end = 4.dp).height(48.dp) else Modifier,
            horizontalArrangement = Arrangement.spacedBy(if (controlColor != null) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrogSearchField(
                query = query,
                onQueryChange = onQueryChange,
                hint = searchHint,
                enabled = searchEnabled,
                onClick = onSearchClick,
                containerColor = controlColor,
                modifier = Modifier.weight(1f),
            )
            if (controlColor != null) {
                Box(Modifier.size(1.dp, 20.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.26f)))
            }
            GlassIconButton(
                icon = if (controlColor != null) frogIcon(R.drawable.ic_fr_settings) else frogIcon(R.drawable.ic_fr_settings),
                contentDescription = stringResource(R.string.settings_title),
                onClick = onOpenSettings,
                containerColor = controlColor,
                hasBadge = settingsHasBadge,
            )
        }
        content()
    }
}

/**
 * A button whose corners tighten when pressed.
 *
 * The press feedback here is the SHAPE, not a ripple: the corner radius
 * springs from 20dp to 10dp and back.
 */
@Composable
internal fun MorphingButton(
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner = animateFloatAsState(
        targetValue = if (pressed) 10f else 20f,
        animationSpec = FrogMotion.quick(.05f),
        label = "buttonCorner",
    )

    Box(
        modifier = modifier
            .pressScale(interaction)
            .graphicsLayer {
                shape = RoundedCornerShape(corner.value.coerceAtLeast(0f).dp)
                clip = true
            }
            .background(color)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * The rounded glass search pill from the library header.
 *
 * Deliberately not an OutlinedTextField: nothing else in this app has a hairline
 * box drawn around it, and one appearing on a single screen reads as a control
 * borrowed from a different program.
 */
@Composable
internal fun FrogSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    containerColor: Color? = null,
    focusRequester: FocusRequester? = null,
    corner: androidx.compose.ui.unit.Dp = 22.dp,
) {
    val frog = LocalFrogColors.current
    val scheme = MaterialTheme.colorScheme
    val mutedInk = if (containerColor != null) scheme.onSurfaceVariant else frog.ink2
    val primaryInk = if (containerColor != null) scheme.onSurface else frog.ink

    // Composed only while there is something to clear, so an empty field keeps its full width.
    val clearing = remember { MutableTransitionState(enabled && query.isNotEmpty()) }
    clearing.targetState = enabled && query.isNotEmpty()
    val clearable = clearing.currentState || clearing.targetState

    val interactionModifier = when {
        enabled -> Modifier
        onClick != null -> Modifier.clickable(
            role = androidx.compose.ui.semantics.Role.Button,
            onClick = onClick,
        )
        else -> Modifier.semantics(mergeDescendants = true) { disabled() }
    }

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(corner))
            .background(containerColor ?: frog.glass)
            .then(interactionModifier)
            .padding(
                start = if (containerColor != null) 17.dp else 14.dp,
                end = if (containerColor != null && clearable) 6.dp else if (containerColor != null) 17.dp else 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (containerColor != null) 11.dp else 9.dp),
    ) {
        Icon(
            imageVector = if (containerColor != null) frogIcon(R.drawable.ic_fr_search) else frogIcon(R.drawable.ic_fr_search),
            contentDescription = null,
            tint = mutedInk,
            modifier = Modifier.size(if (containerColor != null) 21.dp else 19.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = hint,
                    fontSize = if (containerColor != null) 15.sp else 14.sp,
                    letterSpacing = 0.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    color = mutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (enabled) BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = if (containerColor != null) 15.sp else 14.sp,
                    letterSpacing = 0.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    color = primaryInk,
                ).sided(),
                cursorBrush = SolidColor(scheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            )
        }
        if (clearable) AnimatedVisibility(clearing, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
            if (containerColor != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = frogIcon(R.drawable.ic_fr_x),
                        contentDescription = stringResource(R.string.library_search_clear),
                        tint = mutedInk,
                        modifier = Modifier.size(17.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_x),
                    contentDescription = stringResource(R.string.library_search_clear),
                    tint = mutedInk,
                    modifier = Modifier
                        .size(19.dp)
                        .clickable { onQueryChange("") },
                )
            }
        }
    }
}

/** The circular chrome button the library uses for settings and close. */
@Composable
internal fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    hasBadge: Boolean = false,
) {
    val frog = LocalFrogColors.current
    val badgeColor = MaterialTheme.colorScheme.primary
    val badgeState = if (hasBadge) stringResource(R.string.updates_available) else null
    val badge = animateFloatAsState(if (hasBadge) 1f else 0f, FrogMotion.pop(.002f), label = "badge")
    val badged by remember { derivedStateOf { badge.value > 0f } }
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(containerColor ?: frog.glass)
            .clickable(onClick = onClick)
            .then(
                if (badgeState != null) {
                    Modifier.semantics(mergeDescendants = true) {
                        stateDescription = badgeState
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(27.dp)
                .then(
                    if (hasBadge || badged) {
                        Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (containerColor != null) MaterialTheme.colorScheme.onSurface else frog.ink2,
                modifier = Modifier.size(21.dp),
            )
            if (hasBadge || badged) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(11.5.dp),
                ) {
                    // Punch a 1.5dp ring through the icon glyph so the button surface shows around the dot.
                    drawCircle(
                        color = Color.Transparent,
                        radius = size.minDimension / 2f * badge.value,
                        blendMode = BlendMode.Clear,
                    )
                    drawCircle(
                        color = badgeColor,
                        radius = 4.25.dp.toPx() * badge.value,
                    )
                }
            }
        }
    }
}

/**
 * The title under a cover, and the author under the title.
 *
 * They exist as a pair because of the gap that used to open up between them.
 * A 12.5sp glyph inside a 16sp line box carries ~1.75sp of leading below it and
 * the 11sp author carries ~1.5sp above its own — so a one-line title sat a
 * visible step away from its author while a two-line one did not. Trimming the
 * line box to the glyphs ([LineHeightStyle.Trim.Both], no font padding) makes
 * both cases look the same, and makes the 2dp between them mean 2dp.
 *
 * No `minLines`: the author follows the title wherever it ends. Rows in a grid
 * are then unequal in height, which is the intended look — reserving two lines
 * everywhere is exactly the gap this removes.
 */
@Composable
internal fun TileTitle(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    fontSize: TextUnit = 12.5.sp,
) {
    Text(
        text = text,
        style = TrimmedLineHeight,
        fontSize = fontSize,
        lineHeight = fontSize * 1.28f,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
internal fun TileSubtitle(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 11.sp,
) {
    Text(
        text = text,
        style = TrimmedLineHeight,
        fontSize = fontSize,
        lineHeight = fontSize * 1.27f,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private val TrimmedLineHeight = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/** "ALL BOOKS" — the small uppercase heading that opens a section. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** Rows that must not resize when a tick appears reserve exactly this. */
internal val SelectionCheckDiameter = 26.dp

/**
 * A round tick, in place of the stock Material checkbox.
 *
 * The square box with its own outline is the one shape this app never draws;
 * next to covers with 10dp corners and pill buttons it reads as a form control
 * that wandered in from a settings screen.
 */
@Composable
internal fun SelectionCheck(
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.4f
    val empty = LocalFrogColors.current.chip.copy(alpha = alpha)
    val filled = scheme.primary.copy(alpha = alpha)
    val rim = LocalFrogColors.current.ink2.copy(alpha = 0.35f * alpha)
    val tick = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (selected) FrogMotion.pop(.002f) else FrogMotion.quick(.002f),
        label = "selectionTick",
    )
    val ticked by remember { derivedStateOf { tick.value > 0f } }

    Box(
        modifier = modifier
            .size(SelectionCheckDiameter)
            .drawBehind {
                val amount = tick.value.coerceIn(0f, 1f)
                drawCircle(lerp(empty, filled, amount))
                if (amount < 1f) {
                    val stroke = 1.5.dp.toPx()
                    drawCircle(rim, (size.minDimension - stroke) / 2f, alpha = 1f - amount, style = Stroke(stroke))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected || ticked) {
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_check),
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(16.dp).graphicsLayer {
                    val amount = tick.value.coerceAtLeast(0f)
                    this.alpha = amount.coerceAtMost(1f)
                    scaleX = amount
                    scaleY = amount
                },
            )
        }
    }
}
