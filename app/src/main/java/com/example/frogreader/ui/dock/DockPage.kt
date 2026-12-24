package com.example.frogreader.ui.dock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.UnderPageVeil
import com.example.frogreader.ui.motion.rememberBackPeek
import com.example.frogreader.ui.motion.risingPage

/**
 * A full-screen detour that rises over the screen and shares the app dock, open while [value] is not null.
 * A dialog would be a separate window: the dock could not reshape into its buttons.
 * The content always calls [ScreenDock], with [DockSpec.None] when it has no actions.
 */
@Composable
internal fun <T : Any> DockPage(
    title: String, value: T?, onBack: () -> Unit, content: @Composable BoxScope.(T) -> Unit,
) {
    val host = LocalDockHost.current
    var shown by remember { mutableStateOf(value) }
    if (value != null) shown = value
    val open = value != null
    DisposableEffect(host, open) {
        if (open) host?.openPage(title)
        onDispose { host?.closePage(title) }
    }
    val rise = animateFloatAsState(if (open) 1f else 0f, FrogMotion.move(.0005f), label = "dockPage")
    val mounted by remember { derivedStateOf { rise.value > 0f } }
    // Gone from the screen: what it held, such as a photo, may leave the memory too.
    if (!open && !mounted) SideEffect { shown = null }
    val peek = rememberBackPeek(open, onBack)
    if (open || mounted) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = (rise.value - peek()).coerceIn(0f, 1f) * UnderPageVeil) })
        CompositionLocalProvider(
            LocalDockPage provides title,
            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
            Box(
                Modifier.fillMaxSize().risingPage { rise.value - peek() }.background(MaterialTheme.colorScheme.surface)
                    // Being hit keeps taps from the screen underneath. A drag nothing here wanted stops here too,
                    // or it would turn the Library and Profile pages around this one.
                    .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume() } }
                    .semantics { paneTitle = title; isTraversalGroup = true },
            ) { shown?.let { content(it) } }
        }
    }
}
