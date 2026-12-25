package com.example.frogreader.ui.library

import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.example.frogreader.data.model.FolderColor
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.rememberBackPeek
import com.example.frogreader.ui.theme.sided
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.folderSurface
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

private val FolderTabHeight = 16.dp

// The shoulder ends before the centre grip. Keep the same geometry at both drag stops.
@Composable
private fun rememberFolderShape(): GenericShape {
    val density = LocalDensity.current
    return remember(density) {
        val tab = with(density) { FolderTabHeight.toPx() }
        val radius = with(density) { 28.dp.toPx() }
        GenericShape { size, _ ->
            val w = size.width
            val r = minOf(radius, w * .2f, size.height * .4f)
            moveTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            lineTo(w * .289f, 0f)
            cubicTo(w * .337f, 0f, w * .335f, tab, w * .384f, tab)
            lineTo(w - r, tab)
            quadraticTo(w, tab, w, tab + r)
            lineTo(w, size.height)
            lineTo(0f, size.height)
            close()
        }
    }
}

/** Where a panel is on its way up: 0 out of sight, 1 as high as what it holds, 2 the whole screen. */
@Stable
internal class PanelPlace(start: Float) {
    val stops = ShelfStops()
    val growth = PanelGrowth()
    val restingHeight = mutableIntStateOf(0)
    var position by mutableFloatStateOf(start)

    /** Below the fitted height only the graphics layer and scrim need updating. */
    val expansion by derivedStateOf { (position - 1f).coerceIn(0f, 1f) }
}

/** Made by [rememberFolderPanelState], shown by [FolderPanel]. */
internal class FolderPanelState(
    val place: PanelPlace,
    val full: MutableState<Boolean>,
    val drag: Modifier,
    val peek: () -> Float,
)

/**
 * How a folder comes up, follows a finger and leaves, together with its answer to Back.
 * Call it before the content adds handlers of its own: a later handler gets Back first.
 */
@Composable
internal fun rememberFolderPanelState(
    id: String,
    expanded: Boolean,
    startExpanded: Boolean,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
): FolderPanelState {
    val finish by rememberUpdatedState(onClosed)
    val fullState = rememberSaveable(id) { mutableStateOf(false) }
    var full by fullState
    var restored by rememberSaveable(id) { mutableStateOf(startExpanded) }
    val place = remember(id) { PanelPlace(if (full) 2f else if (restored || startExpanded) 1f else 0f) }
    val stops = place.stops
    var dragging by remember { mutableStateOf(false) }
    var release by remember { mutableIntStateOf(0) }
    // Pixels of the panel's height per second: whatever moves it next goes on from there.
    val speed = remember(id) { floatArrayOf(0f) }
    val density = LocalDensity.current.density
    val haptics = LocalFrogHaptics.current
    val acts = remember { booleanArrayOf(false) }
    val dragState = rememberDraggableState { delta ->
        if (expanded) {
            place.position = stops.move(place.position, delta)
            val changes = stops.settle(place.position, full, 0f) != if (full) 2 else 1
            if (changes != acts[0]) {
                acts[0] = changes
                haptics.threshold(changes)
            }
        }
    }
    val drag = Modifier.draggable(
        orientation = Orientation.Vertical,
        state = dragState,
        enabled = expanded,
        onDragStarted = {
            dragging = true
            acts[0] = false
        },
        onDragStopped = { velocity ->
            dragging = false
            speed[0] = -velocity
            release++
            if (expanded) when (stops.settle(place.position, full, velocity / density)) {
                0 -> onDismiss()
                1 -> full = false
                2 -> full = true
            }
        },
    )
    LaunchedEffect(id, expanded, full, dragging, release) {
        if (dragging && expanded) return@LaunchedEffect
        val target = if (!expanded) 0f else if (full) 2f else 1f
        if (place.position != target) {
            // The two stretches, up to the books and up to the top, are often very different in length,
            // so the spring works in pixels. Nothing is measured yet when a folder has just been tapped.
            val path = ShelfStops().also { it.peek = stops.peek; it.full = stops.full }
            val measured = path.peek > 0f
            val from = if (measured) path.height(place.position) else place.position
            val to = if (measured) path.height(target) else target
            animate(from, to, if (measured) speed[0] else 0f, FrogMotion.move(if (measured) .5f else .0005f)) { value, velocity ->
                if (!dragging || !expanded) {
                    // A strong throw stops at the edge instead of swinging past it.
                    val held = if (to >= from) value.coerceAtMost(to) else value.coerceAtLeast(to)
                    place.position = if (measured) path.position(held) else held
                    speed[0] = if (measured) velocity else 0f
                }
            }
            speed[0] = 0f
            if (!dragging || !expanded) place.position = target
        }
        restored = expanded
        if (!expanded) finish()
    }
    LaunchedEffect(place) { place.growth.settle() }

    val peek = rememberBackPeek(expanded, onDismiss)
    BackHandler(enabled = expanded && full) { full = false }
    return FolderPanelState(place, fullState, drag, peek)
}

/**
 * An open folder: a shelf of books or a Markdown vault. Stands at the bottom, as high as what it holds,
 * and goes up to the whole screen by its handle.
 *
 * @param resting nothing is being searched or picked. Otherwise the panel gets no lower than it was.
 */
@Composable
internal fun FolderPanel(
    state: FolderPanelState,
    color: FolderColor,
    expanded: Boolean,
    resting: Boolean,
    onDismiss: () -> Unit,
    header: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val place = state.place
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                drawRect(scheme.scrim, alpha = 0.42f * place.position.coerceIn(0f, 1f))
                drawContent()
            }
            // While the panel leaves, the library under it is already in use: nothing may stand in its way.
            .then(if (expanded) Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ) else Modifier),
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            val surface = animateColorAsState(scheme.folderSurface(color), FrogMotion.fade(), label = "folder color")
            Surface(
                shape = rememberFolderShape(),
                color = surface.value,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .graphicsLayer {
                        translationY = size.height * (1f - place.position + state.peek()).coerceAtLeast(0f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(
                    Modifier.texturedBackground(surface.value).layout { measurable, constraints ->
                        val max = constraints.maxHeight
                        val cap = (max * .85f).roundToInt()
                        val extra = place.expansion
                        // What is inside is measured once for the whole way up, and the edge of the panel uncovers it.
                        val limit = if (extra > 0f) max else cap
                        val min = if (resting) 0 else place.restingHeight.intValue.coerceAtMost(limit)
                        val content = measurable.measure(constraints.copy(minHeight = min, maxHeight = limit))
                        val peek = content.height.coerceAtMost(cap)
                        if (resting) place.restingHeight.intValue = peek
                        place.stops.peek = peek.toFloat()
                        place.stops.full = max.toFloat()
                        val behind = place.growth.behind(peek, cap)
                        val height = (peek + ((max - peek) * extra) + behind).roundToInt().coerceIn(0, max)
                        layout(content.width, height) { content.placeRelative(0, 0) }
                    }.navigationBarsPadding().padding(bottom = 10.dp),
                ) {
                    val handleLabel = stringResource(if (state.full.value) R.string.shelf_collapse else R.string.shelf_expand)
                    Column(Modifier.fillMaxWidth().then(state.drag).padding(top = FolderTabHeight)) {
                        Box(
                            Modifier.fillMaxWidth().height(32.dp)
                                .semantics { contentDescription = handleLabel }
                                .clickable(
                                    enabled = expanded,
                                    role = Role.Button,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { state.full.value = !state.full.value },
                            contentAlignment = Alignment.Center,
                        ) {
                            Spacer(Modifier.size(36.dp, 4.dp).background(scheme.outlineVariant, CircleShape))
                        }
                        Box(Modifier.padding(horizontal = 16.dp)) { header() }
                    }
                    Column(Modifier.padding(horizontal = 16.dp), content = content)
                }
            }
        }
    }
}

/**
 * Lets the panel's edge catch up when something in it comes or goes. The content is measured at once and
 * only the edge travels. A change of the space itself, such as the keyboard, is followed exactly.
 */
internal class PanelGrowth {
    private var height = -1
    private var cap = 0
    private var behind by mutableFloatStateOf(0f)
    private var changes by mutableIntStateOf(0)

    /** Called while the panel is measured. Pixels to add to the new [height] for now. */
    fun behind(height: Int, cap: Int): Float {
        val before = this.height
        val sameSpace = this.cap == cap
        this.height = height
        this.cap = cap
        if (before < 0 || before == height || !sameSpace) return behind
        changes++
        behind += before - height
        return behind
    }

    suspend fun settle() {
        var speed = 0f
        snapshotFlow { changes }.collectLatest {
            if (it > 0) animate(behind, 0f, speed, FrogMotion.move(.5f)) { value, velocity ->
                behind = value
                speed = velocity
            }
        }
    }
}

/** The name shrinks between these until it fits two lines. */
private const val NameMaxSp = 23f
private const val NameMinSp = 16f

/** What the heading of a folder says. */
@Immutable
internal data class FolderTitle(
    val name: String,
    val subtitle: String,
    /** Which folder it is, when one panel walks through several. */
    val place: String = "",
)

/** The name, what is inside, and the two buttons every folder has. */
@Composable
internal fun FolderHeader(
    title: FolderTitle,
    onNameChange: (String) -> Unit,
    renaming: Boolean,
    /** Null where the name is not the user's to change. */
    onStartRename: (() -> Unit)?,
    onRenamed: () -> Unit,
    nameFocus: FocusRequester,
    nameHint: String,
    unnamed: String,
    searching: Boolean,
    onMenu: ((Rect) -> Unit)?,
    onDismiss: () -> Unit,
    onUp: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        // Its size is not animated: a name on its way to a new width would slide aside.
        AnimatedContent(title, Modifier.weight(1f), { swapInPlace() using null }, contentKey = { it.place },
            contentAlignment = Alignment.CenterStart, label = "folder title") { shown ->
            Column(Modifier.fillMaxWidth()) {
                FolderNameField(shown.name, onNameChange, renaming && onStartRename != null,
                    onStartRename.takeUnless { searching }, onRenamed, unnamed, nameHint, nameFocus)
                Spacer(Modifier.height(3.dp))
                Text(shown.subtitle, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The space stays while the button is away.
        if (onMenu != null || onUp != null) Box(Modifier.size(48.dp)) {
            androidx.compose.animation.AnimatedVisibility(!searching, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) {
                // The menu belongs to the whole folder. Deeper inside, the way back stands in its place, so the name never moves.
                Swap(onUp != null) { inside ->
                    val up = rememberLast(onUp)
                    // Reports its own rect so the folder's menu hangs off this button.
                    val button = remember { arrayOf(Rect.Zero) }
                    if (inside) FolderIconButton(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.markdown_bundle_parent), { up?.invoke() })
                    else FolderIconButton(frogIcon(R.drawable.ic_fr_ellipsis_vertical), stringResource(R.string.library_menu_more),
                        { onMenu?.invoke(button[0]) }, Modifier.onGloballyPositioned { button[0] = Rect(it.positionInRoot(), it.size.toSize()) })
                }
            }
        }
        FolderIconButton(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.settings_close), onDismiss)
    }
}

@Composable
private fun FolderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = scheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun FolderNameField(
    name: String,
    onNameChange: (String) -> Unit,
    renaming: Boolean,
    onStartRename: (() -> Unit)?,
    onDone: () -> Unit,
    placeholder: String,
    hint: String,
    focusRequester: FocusRequester,
) {
    val scheme = MaterialTheme.colorScheme
    val shown = name.ifBlank { placeholder }

    BoxWithConstraints {
        val size = rememberNameSize(shown, maxWidth)
        val style = TextStyle(
            fontSize = size,
            lineHeight = size * 1.18f,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = scheme.onSurface,
        ).sided()

        if (renaming) {
            BasicTextField(
                value = name,
                onValueChange = onNameChange,
                textStyle = style,
                maxLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { onDone() },
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { inner ->
                    if (name.isEmpty()) {
                        Text(
                            text = hint,
                            style = style.copy(color = scheme.onSurfaceVariant),
                        )
                    }
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        } else {
            Text(
                text = shown,
                style = style,
                color = if (name.isBlank()) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() }
                    .then(if (onStartRename == null) Modifier else Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onStartRename,
                    )),
            )
        }
    }
}

@Composable
private fun rememberNameSize(
    text: String,
    maxWidth: Dp,
): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, maxWidth, density) {
        val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        var candidate = NameMaxSp
        while (candidate > NameMinSp) {
            val fits = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    fontSize = candidate.sp,
                    lineHeight = (candidate * 1.18f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                overflow = TextOverflow.Clip,
                maxLines = 2,
                constraints = Constraints(maxWidth = widthPx),
            )
            if (!fits.hasVisualOverflow) break
            candidate -= 1f
        }
        candidate.sp
    }
}

/**
 * The search field of a folder. [query] is null while nothing is searched.
 *
 * @param onOpen for a field that is always there: it stays in place and only gains Cancel.
 * Without it the field is on its way out: the keyboard goes at once, the field fades after it.
 */
@Composable
internal fun FolderSearch(query: String?, hint: String, onOpen: (() -> Unit)? = null, onQuery: (String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val searched = remember { booleanArrayOf(false) }
    LaunchedEffect(query != null) {
        if (query != null) focus.requestFocus() else if (searched[0]) focusManager.clearFocus()
        searched[0] = query != null
    }
    val resting = query == null && onOpen != null
    Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(folderControlColor()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FrogSearchField(
                if (resting) "" else rememberLast(query).orEmpty(), { if (query != null) onQuery(it) },
                hint, Modifier.weight(1f).height(48.dp), enabled = !resting, onClick = onOpen,
                containerColor = Color.Transparent, focusRequester = focus, corner = 14.dp,
            )
            AnimatedVisibility(!resting, enter = expandHorizontally(FrogMotion.resize) + fadeIn(FrogMotion.fadeAlpha),
                exit = shrinkHorizontally(FrogMotion.resize) + fadeOut(FrogMotion.fadeAlpha)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(1.dp, 18.dp).background(scheme.outlineVariant))
                    Box(Modifier.heightIn(min = 48.dp).clickable { onQuery(null) }
                        .padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.library_delete_cancel), color = scheme.primary,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
internal fun folderControlColor(): Color = with(MaterialTheme.colorScheme) {
    if (floatingSurface.luminance() > .5f) lerp(floatingSurface, surfaceContainerHighest, .44f)
    else surfaceContainerHighest
}
