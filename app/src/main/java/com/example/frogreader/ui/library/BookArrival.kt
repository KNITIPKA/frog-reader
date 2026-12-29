package com.example.frogreader.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.frogreader.ui.motion.FrogMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The books and folders that have just appeared and still owe the user an arrival: each grows into its place
 * while the tiles around it slide aside. The tiles read it themselves, and only the new ones recompose.
 */
@Stable
internal class ShelfPopState {
    /** In the order they come in, which is the order of the shelf. */
    private var waiting by mutableStateOf(emptySet<String>())
    private val turns = HashMap<String, Int>()

    operator fun contains(entryId: String) = entryId in waiting

    fun add(ids: Set<String>) {
        ids.forEachIndexed { index, id -> turns[id] = index }
        waiting = waiting + ids
    }

    /** One after another, but nobody waits for the last of thirty. */
    fun delayOf(entryId: String): Long = minOf(turns[entryId] ?: 0, 8) * 45L

    fun add(id: String) = add(setOf(id))

    fun done(ids: Set<String>) {
        turns -= ids
        if (waiting.any { it in ids }) waiting = waiting - ids
    }

    fun done(id: String) = done(setOf(id))
}

/** Scale a new book or folder grows from. */
internal const val ShelfPopFrom = 0.62f

internal val IdleArrivalState: State<Float> = mutableStateOf(1f)

/**
 * The arrival animation for [entryId], or a flat `1f` for every entry that has been there all along, so existing
 * items allocate no [Animatable] or [LaunchedEffect] when scrolling or switching between grid and list.
 */
@Composable
internal fun rememberEntryArrival(
    entryId: String,
    pop: ShelfPopState,
    // A cover lands like a small thing. A row as wide as the screen does not bounce.
    spec: AnimationSpec<Float> = FrogMotion.pop(.001f),
): State<Float> {
    val justCreated by remember(entryId, pop) { derivedStateOf { entryId in pop } }
    val animating = remember(entryId) { mutableStateOf(justCreated) }
    if (justCreated && !animating.value) animating.value = true
    if (!animating.value) return IdleArrivalState

    val arrival = remember(entryId) { Animatable(0f) }
    LaunchedEffect(justCreated) {
        if (justCreated) {
            // The tile can compose a frame before the new id reaches us, so start from scratch.
            arrival.snapTo(0f)
            delay(pop.delayOf(entryId))
            arrival.animateTo(1f, spec)
            pop.done(entryId)
        } else if (arrival.value != 1f) {
            // Never leave a tile stranded at two-thirds size.
            arrival.animateTo(1f, spec)
        }
        animating.value = false
    }
    return arrival.asState()
}

internal fun Modifier.arriving(arrival: State<Float>): Modifier = if (arrival === IdleArrivalState) this else graphicsLayer {
    // A layer, so the arrival costs a draw and not a new measure of the row it lands in.
    scaleX = lerp(ShelfPopFrom, 1f, arrival.value)
    scaleY = scaleX
    alpha = arrival.value.coerceIn(0f, 1f)
}

/**
 * Carries the cover of an accepted book from its preview to its place in the library.
 *
 * The preview hands over a picture and where it stood, and the cover sets off at once towards [expected], where the
 * library is going to put the book: writing it takes a moment, and a cover hanging still for that long reads as a
 * loading screen. The library then brings the real place into view and calls [land]; the way bends to it and follows
 * it frame by frame, wherever its neighbours push it. A book without a place on the screen lets its cover dissolve.
 */
@Stable
internal class CoverFlight {
    private class Place(val bookId: String, val corner: Dp) {
        var at: LayoutCoordinates? = null
        /** Empty while its cover is in the air. */
        var away by mutableStateOf(false)

        fun bounds(): Rect? = moved(IntOffset.Zero)

        /** The same place [by] further, if that is on the screen. */
        fun moved(by: IntOffset): Rect? {
            val at = at?.takeIf { it.isAttached } ?: return null
            val screen = at.findRootCoordinates().size
            val rect = Rect(at.localToRoot(Offset.Zero), at.localToRoot(Offset(at.size.width.toFloat(), at.size.height.toFloat())))
                .translate(by.x.toFloat(), by.y.toFloat())
            return rect.takeIf { it.width > 0f && it.center.y > 0f && it.center.y < screen.height && it.center.x > 0f && it.center.x < screen.width }
        }
    }

    private val places = ArrayList<Place>()
    private var picture by mutableStateOf<ImageBitmap?>(null)
    private var target by mutableStateOf<Place?>(null)
    private var from = Rect.Zero
    /** Where the cover is headed before its real place is known. Null: it waits for that place. */
    private var aimed: Slot? = null
    private var aim = Rect.Zero
    private var fromCorner = 0f
    private val way = Animatable(0f)
    /** How far the way has bent from [aimed] to the real place. */
    private val bent = Animatable(1f)
    private val strength = Animatable(1f)

    /** Set by the library: where a book with this title will stand once it is added. */
    var expected: (title: String) -> Slot? = { null }

    /** The place of a cover in the library, on the screen. */
    class Slot(val at: Rect, val corner: Dp)

    /** The place of [bookId], [by] further: all covers of the library have the same size. */
    fun slotBeside(bookId: String, by: IntOffset): Slot? = places.firstNotNullOfOrNull { place ->
        if (place.bookId == bookId) place.moved(by)?.let { Slot(it, place.corner) } else null
    }

    /** A cover is in the air, so the book needs no other arrival. */
    val flying: Boolean get() = picture != null

    suspend fun depart(cover: ImageBitmap, title: String, at: Rect, corner: Float) {
        way.snapTo(0f)
        bent.snapTo(1f)
        strength.snapTo(1f)
        from = at
        fromCorner = corner
        target = null
        aimed = expected(title)
        picture = cover
    }

    suspend fun land(bookId: String) {
        if (picture == null) return
        val place = withTimeoutOrNull(PlaceMillis) {
            while (true) {
                withFrameNanos {}
                places.lastOrNull { it.bookId == bookId && it.bounds() != null }?.let { return@withTimeoutOrNull it }
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        if (place == null) return dissolve()
        aim = place.bounds() ?: from
        place.away = true
        if (aimed != null) bent.snapTo(0f)
        target = place
        try {
            coroutineScope {
                launch { bent.animateTo(1f, FrogMotion.quick(.001f)) }
                // Already on its way, it goes on at the speed it has.
                way.animateTo(1f, FrogMotion.move(.0005f))
            }
        } finally {
            place.away = false
            target = null
            picture = null
        }
    }

    suspend fun dissolve() {
        try {
            strength.animateTo(0f, FrogMotion.fade(.004f))
        } finally {
            picture = null
        }
    }

    /** Where the cover of [bookId] is drawn. It stays empty until the flying one has come. */
    @Composable
    fun place(bookId: String, corner: Dp): Modifier {
        val place = remember(bookId, corner) { Place(bookId, corner) }
        DisposableEffect(place) {
            places += place
            onDispose { places -= place }
        }
        return Modifier.onPlaced { place.at = it }.drawWithContent { if (!place.away) drawContent() }
    }

    /** Over everything: the cover leaves one page and lands on another. */
    @Composable
    fun Overlay() {
        val cover = picture ?: return
        // The book was not added after all, or nobody is there to show it.
        LaunchedEffect(cover) {
            if (aimed != null && target == null) launch { way.animateTo(1f, FrogMotion.move(.0005f)) }
            delay(WaitMillis)
            if (target == null) dissolve()
        }
        Spacer(
            Modifier.fillMaxSize().graphicsLayer {
                val at = rect()
                alpha = strength.value
                clip = true
                shape = Rounded(at, corner())
                shadowElevation = lerp(10.dp.toPx(), 0f, way.value.coerceIn(0f, 1f))
            }.drawWithContent { drawCover(cover, rect()) },
        )
    }

    private fun rect(): Rect {
        target?.bounds()?.let { aim = it }
        val guess = aimed?.at
        val to = when {
            target == null -> guess ?: from
            guess == null -> aim
            else -> lerpRect(guess, aim, bent.value)
        }
        return lerpRect(from, to, way.value)
    }

    private fun Density.corner() = lerp(fromCorner, (target?.corner ?: aimed?.corner)?.toPx() ?: fromCorner, way.value)

    private companion object {
        /** The library needs a few frames to lay the new book out. */
        const val PlaceMillis = 700L
        const val WaitMillis = 2_500L
    }
}

private fun DrawScope.drawCover(cover: ImageBitmap, at: Rect) {
    val scale = maxOf(at.width / cover.width, at.height / cover.height)
    val size = Size(cover.width * scale, cover.height * scale)
    drawImage(
        cover,
        dstOffset = IntOffset((at.center.x - size.width / 2f).roundToInt(), (at.center.y - size.height / 2f).roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        filterQuality = FilterQuality.Medium,
    )
}

private class Rounded(private val at: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(at, CornerRadius(corner)))
}

internal val LocalCoverFlight = staticCompositionLocalOf<CoverFlight?> { null }

/** The place [bookId] has in the library, for the cover that comes from its preview. */
@Composable
internal fun coverPlace(bookId: String, corner: Dp): Modifier = LocalCoverFlight.current?.place(bookId, corner) ?: Modifier
