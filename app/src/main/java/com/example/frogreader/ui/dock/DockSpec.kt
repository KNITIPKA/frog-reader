package com.example.frogreader.ui.dock

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon

/** What a dock tile means. The dock itself decides how each meaning looks. */
internal enum class DockTone { TAB, ADD, ACTION, SAVE, QUIET, DANGER }

@Immutable
internal data class DockItem(
    val key: String,
    val icon: ImageVector,
    /** Null for a tile with an icon alone; [description] then names it. */
    val label: String?,
    val tone: DockTone = DockTone.TAB,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    /** Work with a known end, drawn as a ring around the icon. */
    val ring: DockRing? = null,
    /** A tile with a width keeps it. The others share the rest by [weight]. */
    val width: Dp? = null,
    val weight: Float = 1f,
    val description: String? = null,
    val state: String? = null,
    /** Follows a finger or another animation instead of jumping with [selected]. */
    val selection: (() -> Float)? = null,
    val turn: (() -> Float)? = null,
    /** The fill of a disabled [DockTone.SAVE], where the usual one is the color of the panel under it. */
    val idle: Color? = null,
    val onClick: () -> Unit,
)

/** Read while drawing, so a ring that fills costs no composition. */
@Stable
internal class DockRing(val amount: () -> Float, val strength: () -> Float)

/** Something the current screen keeps right above the tiles, such as a period switch. */
@Immutable
internal class DockAccessory(val key: String, val content: @Composable () -> Unit)

@Immutable
internal data class DockSpec(
    val items: List<DockItem>,
    val accessory: DockAccessory? = null,
    /** The page melts away under the tiles. Off for one that already ends above the dock. */
    val fade: Boolean = true,
) {
    companion object {
        /** The screen has no actions: the dock leaves. */
        val None = DockSpec(emptyList())
    }
}

/**
 * The one dock of the app. Screens describe their actions with [ScreenDock]; the dock stays
 * where it is and reshapes, so moving between screens never swaps one button for another.
 */
@Stable
internal class DockHost {
    private class Published(val token: Any, val spec: DockSpec)

    private val specs = mutableStateMapOf<String, Published>()

    /** How tall the tiles are with their accessory, in pixels. */
    var height by mutableIntStateOf(0)

    /** A page above the navigation graph takes the dock over while it is open. */
    var page by mutableStateOf<String?>(null)
        private set

    fun publish(owner: String, token: Any, spec: DockSpec) {
        val old = specs[owner]
        if (old?.token !== token || old.spec != spec) specs[owner] = Published(token, spec)
    }

    /** Only the last publisher can take its actions back: a leaving part must not clear its successor. */
    fun withdraw(owner: String, token: Any) {
        if (specs[owner]?.token === token) specs.remove(owner)
    }

    fun openPage(owner: String) { page = owner }

    fun closePage(owner: String) { if (page == owner) page = null }

    /** Null while the screen in front has not said anything yet. */
    fun current(screen: String?): DockSpec? = (page ?: screen)?.let { specs[it]?.spec }
}

internal val LocalDockHost = staticCompositionLocalOf<DockHost?> { null }

/** Set by pages that live outside the navigation graph. */
internal val LocalDockPage = compositionLocalOf<String?> { null }

/**
 * Hands the bottom actions of this screen to the app dock. Publishing nothing ([active] off)
 * keeps the previous tiles until something is ready to replace them.
 * Without an app around it, as in previews, the dock is drawn in place.
 *
 * Call it in the box that fills the page, after the content: the content melts away right here. [fades] stays
 * on for a page that only lends the dock to another one over it.
 */
@Composable
internal fun BoxScope.ScreenDock(spec: DockSpec, active: Boolean = true, fades: Boolean = active) {
    val host = LocalDockHost.current
    val ends = fades && spec.fade && spec.items.isNotEmpty()
    if (host == null) {
        val height = remember { mutableIntStateOf(0) }
        DockFade(ends) { height.intValue }
        if (active) FrogDock(spec, Modifier.align(Alignment.BottomCenter), onHeight = { height.intValue = it })
        return
    }
    DockFade(ends) { host.height }
    val owner = LocalDockPage.current ?: (LocalLifecycleOwner.current as? NavBackStackEntry)?.id ?: return
    val token = remember { Any() }
    SideEffect { if (active) host.publish(owner, token, spec) else host.withdraw(owner, token) }
    DisposableEffect(host, owner) { onDispose { host.withdraw(owner, token) } }
}

/** Never shown disabled: a list that is still loading would make the button arrive gray and then turn. */
@Composable
internal fun dockAdd(onClick: () -> Unit) = DockSpec(listOf(DockItem(
    key = "add", icon = frogIcon(R.drawable.ic_fr_plus), label = stringResource(R.string.reading_queue_add),
    tone = DockTone.ACTION, onClick = onClick,
)))

@Composable
internal fun dockSave(
    onClick: () -> Unit,
    enabled: Boolean,
    busy: Boolean = false,
    label: String = stringResource(R.string.book_details_save_changes),
) = DockItem(
    key = "save", icon = frogIcon(R.drawable.ic_fr_check),
    label = if (busy) stringResource(R.string.metadata_saving) else label,
    tone = DockTone.SAVE, enabled = enabled && !busy, busy = busy, onClick = onClick,
)
