package com.example.frogreader.ui.profile

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.dock.dockSave
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.colorSchemeFor
import kotlin.math.abs

/**
 * The photo fills the whole screen and moves under a round window, by fingers alone. In every theme
 * the page is as dark as a gallery: next to a photo a bright page would change how it looks.
 */
@Composable
internal fun BoxScope.AvatarEditor(
    state: AvatarEditorState,
    onBack: () -> Unit,
    onPickAnother: () -> Unit,
    onSave: (AvatarCrop) -> Unit,
) {
    val photo = state.photo
    val failed = photo == null && !state.loading
    val haptics = LocalFrogHaptics.current
    val scope = rememberCoroutineScope()
    val frozen by rememberUpdatedState(state.saving)
    val motion = rememberSaveable(photo, saver = AvatarMotion.saver(photo, scope) { frozen }) { AvatarMotion(photo, scope) { frozen } }
    var hint by rememberSaveable(photo) { mutableStateOf(true) }
    LaunchedEffect(motion.held) { if (motion.held) hint = false }

    MaterialTheme(colorScheme = colorSchemeFor(AppTheme.OLED)) {
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(colors.surface)) {
            Swapping(state, Modifier.fillMaxSize(), Alignment.Center, { it.photo ?: it.loading }) { shown ->
                if (shown.photo != null) PhotoStage(shown.photo, shown.backdrop, motion)
                else Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (shown.loading) SlowSpinner() else PhotoProblem(stringResource(shown.error ?: R.string.profile_photo_load_error))
                }
            }
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                OverPhoto(onBack) {
                    Icon(frogIcon(R.drawable.ic_fr_x), stringResource(R.string.settings_close), Modifier.padding(11.dp).size(20.dp))
                }
                Popping(photo != null && !motion.crop.untouched) {
                    OverPhoto({ haptics.tick(); motion.reset() }) {
                        Text(stringResource(R.string.profile_photo_reset), Modifier.padding(horizontal = 16.dp), fontSize = 14.sp,
                            lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Swapping(state.error?.let { stringResource(it) } ?: stringResource(R.string.profile_photo_hint).takeIf { hint },
                Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = dockClearance() + 10.dp), Alignment.Center) { words ->
                if (words != null && photo != null) Text(words,
                    Modifier.background(colors.scrim.copy(alpha = .55f), CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
                    fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, color = colors.onSurface)
            }
        }
    }
    ScreenDock(DockSpec(if (failed) listOf(
        DockItem("photo", frogIcon(R.drawable.ic_fr_image), stringResource(R.string.profile_photo_another), tone = DockTone.ACTION, onClick = onPickAnother),
    ) else listOf(
        DockItem("rotate", frogIcon(R.drawable.ic_fr_rotate_ccw), label = null, tone = DockTone.QUIET, width = 64.dp,
            description = stringResource(R.string.profile_photo_rotate),
            onClick = { if (photo != null && motion.rotate()) haptics.tick() }),
        // Opening a photo is quick: a button that turns on a moment later would only blink.
        dockSave({ if (photo != null) { motion.stop(); onSave(motion.crop) } }, enabled = photo != null || !rememberSlow(state.loading),
            busy = rememberSlow(state.saving), label = stringResource(R.string.edit_save)),
    ), fade = false))
}

/** A control that stays readable on any photo. */
@Composable
private fun OverPhoto(onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.clickable(null, null, role = Role.Button, onClick = onClick).heightIn(min = 48.dp), Alignment.Center) {
        Surface(shape = CircleShape, color = colors.scrim.copy(alpha = .5f), contentColor = colors.onSurface) {
            Box(Modifier.heightIn(min = 42.dp), Alignment.Center) { content() }
        }
    }
}

@Composable
private fun PhotoStage(photo: Bitmap, backdrop: Bitmap?, motion: AvatarMotion) {
    val colors = MaterialTheme.colorScheme
    val image = remember(photo) { photo.asImageBitmap() }
    val blurred = remember(backdrop) { backdrop?.asImageBitmap() }
    val description = stringResource(R.string.profile_photo_preview)
    val density = LocalDensity.current
    val head = with(density) { (WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 56.dp).toPx() }
    val foot = with(density) { (dockClearance() + 48.dp).toPx() }
    val margin = with(density) { 12.dp.toPx() }
    // While it moves, the rest of the photo and the grid come forward to aim by.
    val aim = animateFloatAsState(if (motion.held) 1f else 0f, FrogMotion.fadeAlpha, label = "aim")
    val circle = remember { Path() }
    fun window(size: Size): Rect {
        val across = (minOf(size.width, size.height - head - foot) - margin * 2).coerceAtLeast(1f)
        return Rect(Offset(size.width / 2, head + (size.height - head - foot) / 2), across / 2)
    }
    Canvas(
        Modifier.fillMaxSize()
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(motion.crop.closeness, 0f..1f)
                setProgress { motion.closer(it); true }
            }
            .pointerInput(motion) {
                detectTapGestures(onDoubleTap = { at ->
                    val window = window(Size(size.width.toFloat(), size.height.toFloat()))
                    motion.zoomAt(at - window.center, window.width)
                })
            }
            .pointerInput(motion) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val window = window(Size(size.width.toFloat(), size.height.toFloat()))
                    val speed = VelocityTracker()
                    var way = Offset.Zero
                    var stretch = 1f
                    var moving = false
                    motion.grab()
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        val zoom = event.calculateZoom()
                        way += pan
                        stretch *= zoom
                        // A finger that only taps must not nudge the photo.
                        if (!moving) moving = way.getDistance() > viewConfiguration.touchSlop ||
                            abs(1 - stretch) * event.calculateCentroidSize(useCurrent = false) > viewConfiguration.touchSlop
                        if (moving) {
                            speed.addPosition(event.changes.first().uptimeMillis, way)
                            if (pan != Offset.Zero || zoom != 1f) {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                motion.drag(pan, zoom, centroid - window.center, window.width)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    val velocity = speed.calculateVelocity()
                    motion.letGo(if (moving) Offset(velocity.x, velocity.y) else Offset.Zero, window.width)
                }
            },
    ) {
        val window = window(size)
        blurred?.let {
            val cover = maxOf(size.width / it.width, size.height / it.height)
            drawPhoto(it, false, AvatarCrop(), 0f, center, cover * minOf(it.width, it.height))
            drawRect(colors.scrim, alpha = .45f)
        }
        drawPhoto(image, photo.hasAlpha(), motion.crop, motion.tilt, window.center, window.width)
        circle.reset()
        circle.addOval(window)
        clipPath(circle, ClipOp.Difference) { drawRect(colors.scrim, alpha = .62f - .24f * aim.value) }
        clipPath(circle) {
            val ink = colors.onSurface.copy(alpha = .28f + .42f * aim.value)
            for (part in 1..2) {
                val step = window.width * part / 3
                drawLine(ink, Offset(window.left + step, window.top), Offset(window.left + step, window.bottom), 1.dp.toPx())
                drawLine(ink, Offset(window.left, window.top + step), Offset(window.right, window.top + step), 1.dp.toPx())
            }
        }
        drawCircle(colors.onSurface, window.width / 2, window.center, style = Stroke(2.dp.toPx()))
    }
}

/** The photo placed so that [crop] fills a circle [across] wide around [middle], turned by [tilt] degrees more. */
private fun DrawScope.drawPhoto(image: ImageBitmap, transparent: Boolean, crop: AvatarCrop, tilt: Float, middle: Offset, across: Float) {
    val scale = across * crop.zoom / minOf(image.width, image.height)
    val source = crop.source
    withTransform({
        translate(middle.x, middle.y)
        rotate(crop.turns * 90f + tilt, Offset.Zero)
        scale(scale, scale, Offset.Zero)
        translate(-source.x * image.width, -source.y * image.height)
    }) {
        // The saved avatar has no transparency either.
        if (transparent) drawRect(Color.White, size = Size(image.width.toFloat(), image.height.toFloat()))
        drawImage(image)
    }
}

@Composable
private fun PhotoProblem(message: String) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Icon(frogIcon(R.drawable.ic_fr_circle_alert), null, Modifier.size(34.dp), tint = colors.error)
        Text(message, fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center, color = colors.onSurface)
    }
}
