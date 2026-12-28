package com.example.frogreader.ui.stats.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.theme.appColorSchemeFor
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Draws in dp. Pictures with a direction turn around together with the page. */
@Composable
internal fun Picture(modifier: Modifier = Modifier, mirrored: Boolean = true, draw: DrawScope.(w: Float, h: Float) -> Unit) = Canvas(modifier) {
    val dp = density
    scale(if (mirrored && layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
        scale(dp, dp, Offset.Zero) { draw(size.width / dp, size.height / dp) }
    }
}

/** Puts the pictures of [Figure] together out of drawings, covers and words. */
internal class InsightScene(
    private val ink: InsightInk,
    private val bookId: String?,
    private val books: Map<String, Book>,
    private val covers: Map<String, File?>,
    private val onOpen: ((String) -> Unit)?,
) {
    @Composable
    fun Wide(figure: Figure) = when (figure) {
        is Figure.Sky -> Skies(figure)
        is Figure.DayAndNight -> DayAndNight(figure)
        is Figure.Watches -> Pair(figure.before, figure.now) { amount, _ -> Watches(amount.size.toLong(), 56.dp) }
        is Figure.OneGo -> OneGo(figure)
        is Figure.Peaks -> Box(Modifier.fillMaxWidth().height(180.dp)) {
            Picture(Modifier.fillMaxSize()) { w, h -> clipRect(0f, 0f, w, h) { summits(w, h, (figure.before.size / figure.now.size).toFloat()) } }
            Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                Amount(figure.before, Modifier.weight(.47f), SkyText)
                Amount(figure.now, Modifier.weight(.53f), SkyText)
            }
        }
        is Figure.Race -> Race(figure)
        is Figure.SaidAndTold -> Pair(figure.said, figure.told) { amount, first ->
            val part = (amount.size / maxOf(figure.said.size, figure.told.size)).toFloat()
            Picture(Modifier.size(60.dp, 48.dp)) { w, h -> if (first) speech(ink, w, h, part) else paragraph(ink, w, h, part) }
        }
        is Figure.Tongues -> Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf(figure.first to true, figure.second to false).forEach { (tongue, first) ->
                Column(
                    Modifier.weight(1f).background(if (first) ink.fill else ink.faint, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 14.dp),
                    Arrangement.spacedBy(4.dp),
                ) {
                    val color = if (first) ink.card else ink.text
                    Text(tongue.label.text(), fontFamily = FontFamily.Serif, fontSize = 20.sp, lineHeight = 25.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tongue.value.text(), fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = color)
                }
            }
        }
        is Figure.Flames -> Pair(figure.first, figure.later) { amount, first ->
            // A difference of a fifth has to be seen in a flame, the exact numbers stand under it.
            val part = (amount.size / maxOf(figure.first.size, figure.later.size)).toFloat().let { it * it }
            Picture(Modifier.size(56.dp, 68.dp), mirrored = false) { w, h -> flame(ink, w, h, part, hot = !first) }
        }
        is Figure.Slope -> Box(Modifier.fillMaxWidth().height(124.dp)) {
            Picture(Modifier.fillMaxSize()) { w, h -> slope(ink, w, h, figure.down) }
            Column(Modifier.align(if (figure.down) Alignment.BottomStart else Alignment.TopStart).padding(horizontal = 16.dp, vertical = 10.dp)) {
                val color = if (figure.down) ink.card else ink.text
                Big(figure.times.text(), Modifier, color)
                Small(stringResource(if (figure.down) R.string.insight_end_down else R.string.insight_end_up), color)
            }
        }
        is Figure.LongShelf -> Picture(Modifier.fillMaxWidth().height(if (figure.books > OneShelf) 146.dp else 86.dp).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { w, h ->
            if (figure.books > OneShelf) {
                longShelf(ink, w, h / 2 - 4, figure.books / 2)
                translate(0f, h / 2 + 4) { longShelf(ink, w, h / 2 - 4, figure.books - figure.books / 2) }
            } else longShelf(ink, w, h, figure.books)
        }
        is Figure.LeftAt -> Picture(Modifier.fillMaxWidth().height(176.dp)) { w, h -> clipRect(0f, 0f, w, h) { leftOnTable(w, h, figure.part) } }
        is Figure.Covers -> CoverRow(figure.bookIds)
        is Figure.Days -> Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Cover(bookId, 56.dp)
            Picture(Modifier.weight(1f).height(84.dp)) { w, h -> days(ink, w, h, figure.days, figure.usual) }
        }
        is Figure.Return -> Return(figure.days.text())
        is Figure.Stretches -> Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Cover(bookId, 56.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                listOf(figure.first, figure.rest).forEachIndexed { index, part ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                            Small(part.label.text(), ink.text)
                            Text(part.value.text(), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = ink.text, maxLines = 1)
                        }
                        val length = (part.size / maxOf(figure.first.size, figure.rest.size)).toFloat()
                        Picture(Modifier.fillMaxWidth().height(12.dp)) { w, h -> bar(ink, w, h, length, strong = index == 1) }
                    }
                }
            }
        }
        is Figure.Steps -> Steps(figure.left)
        else -> Unit
    }

    @Composable
    fun Small(figure: Figure) {
        val all = Modifier.fillMaxSize()
        when (figure) {
            is Figure.Nights -> Picture(all, mirrored = false) { w, h -> nights(w, h, figure.count) }
            is Figure.TwoPages -> TwoPages(figure)
            is Figure.Watch -> Box(all, Alignment.Center) { Watches(figure.seconds, if (figure.seconds > 3600) 40.dp else 72.dp) }
            is Figure.Chapters -> Picture(all) { w, h -> chapters(ink, w, h, figure.count) }
            is Figure.CoverBar -> Column(all, Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Cover(bookId, 54.dp)
                Picture(Modifier.size(84.dp, 9.dp)) { w, h -> bar(ink, w, h, figure.part) }
            }
            is Figure.CoverDay -> Box(all) {
                Cover(bookId, 60.dp, Modifier.align(Alignment.CenterStart))
                Leaf(figure.day.format(LeafMonth).uppercase(Locale.ENGLISH), figure.day.dayOfMonth.toString(), Modifier.align(Alignment.BottomEnd).size(56.dp, 54.dp))
            }
            is Figure.CoverWatch -> Box(all) {
                Cover(bookId, 60.dp, Modifier.align(Alignment.CenterStart))
                Box(Modifier.align(Alignment.BottomEnd).size(54.dp).background(ink.card, CircleShape).padding(3.dp)) {
                    Picture(all, mirrored = false) { w, _ -> watch(ink, w, ((figure.seconds + 30) / 60).toInt().coerceIn(1, 60)) }
                }
            }
            Figure.ChapterBreak -> Box(all) {
                Picture(all) { w, h -> chapterBreak(ink, w, h) }
                Text(
                    stringResource(R.string.insight_edge_page), Modifier.align(Alignment.TopCenter).padding(top = 55.dp).clearAndSetSemantics {},
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, lineHeight = 13.sp, color = ink.text, maxLines = 1,
                )
            }
            is Figure.Photo -> Photo(figure.day)
            is Figure.Dial -> Picture(all, mirrored = false) { w, h -> dial(ink, w, h, figure.wordsPerMinute) }
            is Figure.ChapterPage -> ChapterPage(figure.title)
            is Figure.Ring -> Picture(all, mirrored = false) { w, h -> ring(ink, w, h, figure.part) }
            Figure.TurnedBack -> Box(all, Alignment.Center) {
                Cover(bookId, 60.dp)
                Picture(all) { w, h -> turnedBack(ink, w, h) }
            }
            Figure.Lens -> Box(all) {
                Picture(all) { w, h -> lens(ink, w, h) }
                Box(Modifier.fillMaxSize(.76f), Alignment.Center) {
                    Text("Aa", Modifier.clearAndSetSemantics {}, fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 23.sp, color = ink.accent, maxLines = 1)
                }
            }
            is Figure.Tabs -> Box(all, Alignment.Center) {
                Picture(all) { w, h -> tabs(w, h, figure.count, dark = ink.isDark) }
                Cover(bookId, 62.dp)
            }
            is Figure.Shelf -> Picture(all) { w, h -> shelf(ink, w, h, figure.books) }
            is Figure.Gap -> Picture(all) { w, h -> gap(ink, w, h, figure.days) }
            is Figure.Talk -> Box(all) {
                Cover(bookId, 56.dp, Modifier.align(Alignment.BottomStart))
                Picture(Modifier.size(66.dp, 58.dp).align(Alignment.TopEnd)) { w, h -> talk(ink, w, h, figure.part) }
            }
            else -> Unit
        }
    }

    // Pieces

    @Composable
    private fun Cover(id: String?, width: Dp, modifier: Modifier = Modifier) {
        val book = id?.let(books::get) ?: return
        val shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 7.dp, bottomEnd = 7.dp)
        Box(modifier.size(width, width * CoverHeight).shadow(3.dp, shape).clip(shape)) {
            BookCover(book = book, coverFile = covers[id], titleSize = (width.value / 8.5f).sp, padding = 4.dp, mini = true)
        }
    }

    /** Two amounts beside each other, each with its own drawing. */
    @Composable
    private fun Pair(one: Figure.Amount, other: Figure.Amount, picture: @Composable (Figure.Amount, first: Boolean) -> Unit) = Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        listOf(one, other).forEachIndexed { index, amount ->
            Row(Modifier.weight(1f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                picture(amount, index == 0)
                Column(Modifier.weight(1f)) {
                    Text(amount.value.text(), fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = ink.text, maxLines = 2)
                    Small(amount.label.text(), ink.text, lines = 2)
                }
            }
        }
    }

    /** A leaf of the calendar. */
    @Composable
    private fun Leaf(month: String, day: String, modifier: Modifier) = Column(
        modifier.shadow(3.dp, RoundedCornerShape(7.dp)).background(PhotoPaper, RoundedCornerShape(7.dp)).clip(RoundedCornerShape(7.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            month, Modifier.fillMaxWidth().background(LeafRed).padding(vertical = 2.dp), fontSize = 8.5.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, color = PhotoPaper, maxLines = 1, softWrap = false,
        )
        Box(Modifier.weight(1f), Alignment.Center) {
            Text(day, fontSize = 24.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, color = PhotoInk, maxLines = 1)
        }
    }

    @Composable
    private fun Amount(amount: Figure.Amount, modifier: Modifier, color: Color) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            amount.value.text(), fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Small(amount.label.text(), color)
    }

    @Composable
    private fun Small(text: String, color: Color, modifier: Modifier = Modifier, lines: Int = 1) = Text(
        text, modifier, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = color,
        maxLines = lines, overflow = TextOverflow.Ellipsis,
    )

    @Composable
    private fun Big(text: String, modifier: Modifier, color: Color) =
        Text(text, modifier, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-.6).sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)

    /** Whole hours are whole faces. They are [most] high as long as all of them fit. */
    @Composable
    private fun Watches(seconds: Long, most: Dp, modifier: Modifier = Modifier) {
        val minutes = ((seconds + 30) / 60).toInt().coerceAtLeast(1)
        val faces = List((minutes + 59) / 60) { index -> (minutes - index * 60).coerceAtMost(60) }.take(5)
        val gap = 5.dp
        Layout({ faces.forEach { filled -> Picture(mirrored = false) { w, _ -> watch(ink, w, filled) } } }, modifier) { parts, limits ->
            val room = if (limits.hasBoundedWidth) (limits.maxWidth - gap.roundToPx() * (faces.size - 1)) / faces.size else Int.MAX_VALUE
            val side = minOf(most.roundToPx(), room)
            val placed = parts.map { it.measure(Constraints.fixed(side, side)) }
            val step = side + gap.roundToPx()
            layout((step * faces.size - gap.roundToPx()).coerceAtLeast(limits.minWidth), side) {
                placed.forEachIndexed { index, face -> face.placeRelative(index * step, 0) }
            }
        }
    }

    @Composable
    private fun Skies(figure: Figure.Sky) = Box(Modifier.fillMaxWidth().height(136.dp)) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(3.dp)) {
            figure.views.forEach { view ->
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Picture(Modifier.fillMaxSize()) { w, h -> clipRect(0f, 0f, w, h) { sky(w, h, view.minute) } }
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 10.dp, bottom = 10.dp)) {
                        Big(view.value.text(), Modifier, SkyText)
                        view.label?.let { Small(it.text(), SkyText) }
                    }
                }
            }
        }
        if (figure.moved) Box(Modifier.align(Alignment.Center).offset(y = (-14).dp).size(36.dp).background(ink.card, CircleShape), Alignment.Center) {
            Icon(frogIcon(R.drawable.ic_fr_arrow_right), null, Modifier.size(18.dp), tint = ink.accent)
        }
    }

    @Composable
    private fun DayAndNight(figure: Figure.DayAndNight) = Box(Modifier.fillMaxWidth().height(204.dp)) {
        Picture(Modifier.fillMaxSize()) { w, h ->
            clipRect(0f, 0f, w, h) {
                dayIntoNight(w, h)
                for (part in listOf(.25f, .75f)) groundShadow(w * part, h - PanoramaFloor, 70f)
            }
        }
        Row(Modifier.fillMaxSize()) {
            listOf(figure.dayBook to R.string.insight_moods_day, figure.nightBook to R.string.insight_moods_night).forEach { (id, part) ->
                val open = onOpen
                val spoken = stringResource(part) + ": " + title(id)
                Column(
                    Modifier.weight(1f).fillMaxHeight().then(if (open != null) Modifier.clickable(role = Role.Button) { open(id) } else Modifier),
                    Arrangement.Bottom, Alignment.CenterHorizontally,
                ) {
                    Cover(id, 70.dp)
                    Box(Modifier.fillMaxWidth().height(PanoramaFloor.dp).padding(horizontal = 12.dp), Alignment.Center) {
                        Text(
                            title(id), Modifier.semantics { contentDescription = spoken }, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                            color = SkyText, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                        )
                    }
                }
            }
        }
    }

    private fun title(id: String) = books[id]?.title?.let(::shortTitle).orEmpty()

    /** The book at the foot of the stairs, as many steps as sittings, and the flag on the last of them. */
    @Composable
    private fun Steps(left: Int) = BoxWithConstraints(Modifier.fillMaxWidth().height(172.dp)) {
        val plan = Stairs(maxWidth.value, maxHeight.value, left)
        Picture(Modifier.fillMaxSize()) { w, h ->
            clipRect(0f, 0f, w, h) {
                stairs(w, h, left)
                groundShadow(16 + 36f, plan.floor + 3, 72f)
            }
        }
        Cover(bookId, 72.dp, Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 11.dp))
        repeat(left) { step ->
            Text(
                (step + 1).toString(), Modifier.offset(plan.left(step).dp, (plan.top(step) + 9).dp).width(plan.width.dp).clearAndSetSemantics {},
                fontSize = if (left > 8) 12.sp else 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, color = SkyText, textAlign = TextAlign.Center, maxLines = 1,
            )
        }
    }

    @Composable
    private fun BoxScope.Page(theme: com.example.frogreader.data.AppTheme, night: Boolean, modifier: Modifier) {
        val scheme = appColorSchemeFor(theme, false)
        Picture(modifier.fillMaxSize(.7f), mirrored = false) { w, h -> page(scheme.surface, scheme.onSurface, ink.soft, w, h, night) }
    }

    @Composable
    private fun TwoPages(figure: Figure.TwoPages) = Box(Modifier.fillMaxSize()) {
        Page(figure.day, false, Modifier.align(Alignment.TopStart).rotate(-6f))
        Page(figure.night, true, Modifier.align(Alignment.BottomEnd).rotate(6f))
    }

    @Composable
    private fun Photo(day: Phrase) = Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.rotate(5f).shadow(4.dp, RoundedCornerShape(4.dp)).background(PhotoPaper, RoundedCornerShape(4.dp)).padding(start = 9.dp, end = 9.dp, top = 9.dp, bottom = 5.dp),
            Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
        ) {
            Cover(bookId, 42.dp)
            Text(day.text(), fontFamily = FontFamily.Serif, fontSize = 9.sp, lineHeight = 11.sp, color = PhotoInk, maxLines = 1)
        }
    }

    @Composable
    private fun ChapterPage(title: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
        Picture(Modifier.fillMaxSize()) { w, h -> chapterPage(ink, w, h) }
        Text(
            title, Modifier.width(66.dp).align(Alignment.TopCenter).padding(top = 20.dp).clearAndSetSemantics {}, fontFamily = FontFamily.Serif, fontSize = 11.sp, lineHeight = 13.sp,
            textAlign = TextAlign.Center, color = ink.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }

    /** The slower book is further behind. */
    @Composable
    private fun Race(figure: Figure.Race) = BoxWithConstraints(Modifier.fillMaxWidth().height(184.dp)) {
        val turn = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        val far = 46f
        val near = 56f
        val fast = maxWidth.value - 80
        // As far behind as it is slower, but never in front of the other.
        val slow = (fast * (figure.slow.pace / figure.fast.pace).toFloat()).coerceIn(150f, fast - far - 8)
        Picture(Modifier.fillMaxSize()) { w, h ->
            clipRect(0f, 0f, w, h) {
                runningTrack(w, h)
                rush(fast - far - 7, FarLane)
                groundShadow(fast - far / 2, FarLane, far)
                groundShadow(slow - near / 2, NearLane, near)
            }
        }
        listOf(Triple(figure.fast, fast - far, FarLane), Triple(figure.slow, slow - near, NearLane)).forEachIndexed { lane, (runner, left, foot) ->
            val width = if (lane == 0) far else near
            Cover(runner.bookId, width.dp, Modifier.offset(left.dp, (foot - width * CoverHeight).dp).rotate(if (lane == 0) 7f * turn else 0f))
            Box(Modifier.offset((left + width / 2 - 60).dp, (foot - width * CoverHeight - 26).dp).width(120.dp), Alignment.TopCenter) {
                Text(
                    wordsPerMinute(runner.pace).text(), Modifier.background(TrackPlate, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp),
                    fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = SkyText, maxLines = 1,
                )
            }
        }
    }

    /** The book taken from among the dusty ones, and a calendar with how long it had waited. */
    @Composable
    private fun Return(days: String) = BoxWithConstraints(Modifier.fillMaxWidth().height(190.dp)) {
        val width = 78f
        val left = shelfBook(maxWidth.value) - width / 2
        Picture(Modifier.fillMaxSize()) { w, h ->
            clipRect(0f, 0f, w, h) {
                longOnShelf(w, h)
                groundShadow(left + width / 2, h - ShelfFront, width)
            }
        }
        Column(
            Modifier.offset(ShelfCalendar.left.dp, (ShelfCalendar.top + 24).dp).size(ShelfCalendar.width.dp, (ShelfCalendar.height - 26).dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Big(days.substringBefore(' '), Modifier, CalendarInk)
            Small(days.substringAfter(' ', ""), CalendarInk)
        }
        Cover(bookId, width.dp, Modifier.align(Alignment.BottomStart).offset(x = left.dp).padding(bottom = ShelfFront.dp))
    }

    /** The book in the middle, and the sky over it from the first minute to the last. */
    @Composable
    private fun OneGo(figure: Figure.OneGo) = Box(Modifier.fillMaxWidth().height(196.dp)) {
        Picture(Modifier.fillMaxSize()) { w, h ->
            clipRect(0f, 0f, w, h) {
                skyOfSitting(w, h, figure.from, figure.minutes)
                groundShadow(w / 2, h - SittingFloor, 74f)
            }
        }
        Cover(bookId, 74.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = SittingFloor.dp))
        for ((minute, side) in listOf(figure.from to Alignment.BottomStart, figure.from + figure.minutes to Alignment.BottomEnd)) Text(
            clock(minute.mod(24 * 60)), Modifier.align(side).padding(horizontal = 16.dp, vertical = 10.dp), fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = SkyText,
        )
    }

    /** Side by side while there is room, overlapping only when there are many. */
    @Composable
    private fun CoverRow(ids: List<String>) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 2.dp), Alignment.Center) {
        val gap = 10.dp
        val width = minOf(68.dp, (maxWidth - gap * (ids.size - 1)) / ids.size)
        // A narrow name is no longer a name.
        val named = width >= 54.dp
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            ids.forEach { id ->
                Column(
                    Modifier.width(width).then(onOpen?.let { open -> Modifier.clickable(role = Role.Button) { open(id) } } ?: Modifier),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                ) {
                    Cover(id, width)
                    if (named) Text(
                        title(id), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = ink.text, textAlign = TextAlign.Center,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val CoverHeight = 1.5f
/** More books than this stand on two shelves. */
private const val OneShelf = 32
private val LeafMonth = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
