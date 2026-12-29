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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.stats.printGrain
import com.example.frogreader.ui.stats.readingTime
import com.example.frogreader.ui.theme.appColorSchemeFor
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
        is Figure.Watches -> Pair(figure.before, figure.now) { amount, _ ->
            Picture(Modifier.size(54.dp), mirrored = false) { w, _ -> watch(ink, w, amount.size.toLong()) }
        }
        is Figure.OneGo -> OneGo(figure)
        is Figure.Peaks -> Box(Modifier.fillMaxWidth().height(180.dp)) {
            Landscape { w, h -> summits(w, h, (figure.before.size / figure.now.size).toFloat()) }
            Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                Amount(figure.before, Modifier.weight(1f), SkyText)
                Amount(figure.now, Modifier.weight(1f), SkyText)
            }
        }
        is Figure.Race -> Race(figure)
        is Figure.SaidAndTold -> Pair(figure.said, figure.told) { amount, first ->
            val part = (amount.size / maxOf(figure.said.size, figure.told.size)).toFloat()
            Picture(Modifier.size(60.dp, 48.dp)) { w, h -> if (first) speech(ink, w, h, part) else paragraph(ink, w, h, part) }
        }
        is Figure.Tongues -> Languages(figure)
        is Figure.Paces -> Pair(figure.first, figure.later) { amount, _ ->
            Picture(Modifier.size(54.dp), mirrored = false) { w, h -> dial(ink, w, h, amount.size.toInt()) }
        }
        is Figure.Fifths -> Fifths(figure)
        is Figure.LongShelf -> Bookcase(figure.books)
        is Figure.LeftAt -> Box(Modifier.fillMaxWidth().height(134.dp)) {
            Landscape { w, h -> leftOnTable(w, h, figure.part) }
            Box(Modifier.align(Alignment.TopEnd).offset(y = (stopHeight(figure.part) - 20).dp).fillMaxWidth(.275f).height(40.dp), Alignment.Center) {
                Text(stringResource(R.string.insight_percent, (figure.part * 100).roundToInt()),
                    fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = SkyText)
            }
        }
        is Figure.Covers -> CoverRow(figure.bookIds)
        is Figure.Days -> Days(figure)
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
        else -> Unit
    }

    @Composable
    fun Small(figure: Figure) {
        val all = Modifier.fillMaxSize()
        when (figure) {
            is Figure.Nights -> Picture(all, mirrored = false) { w, h -> nights(w, h, figure.count) }
            is Figure.TwoPages -> TwoPages(figure)
            is Figure.Watch -> Picture(all, mirrored = false) { w, _ -> watch(ink, w, figure.seconds) }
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
                    Picture(all, mirrored = false) { w, _ -> watch(ink, w, figure.seconds) }
                }
            }
            Figure.ChapterBreak -> Box(all) {
                Picture(all) { w, h -> chapterBreak(ink, w, h) }
                Text(
                    stringResource(R.string.insight_edge_page), Modifier.align(Alignment.TopCenter).padding(top = 53.dp).clearAndSetSemantics {},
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
                    Text("Aa", Modifier.clearAndSetSemantics {}, fontFamily = FontFamily.Serif, fontSize = 16.sp, lineHeight = 20.sp, color = ink.label, maxLines = 1)
                }
            }
            is Figure.Tabs -> Box(all, Alignment.Center) {
                Cover(bookId, 60.dp)
                Picture(all) { w, h -> tabs(ink, w, h, figure.count) }
            }
            is Figure.Shelf -> Picture(all) { w, h -> shelf(ink, w, h, figure.books) }
            is Figure.Gap -> Picture(all) { w, h -> gap(ink, w, h, figure.days) }
            is Figure.Talk -> Box(all) {
                Cover(bookId, 56.dp, Modifier.align(Alignment.BottomStart))
                Picture(Modifier.size(48.dp, 42.dp).align(Alignment.TopEnd)) { w, h -> talk(ink, w, h, figure.part) }
            }
            else -> Unit
        }
    }

    // Pieces

    @Composable
    private fun Landscape(draw: DrawScope.(Float, Float) -> Unit) {
        Picture(Modifier.fillMaxSize().drawWithContent { drawContent(); printGrain() }) { w, h ->
            clipRect(0f, 0f, w, h) { draw(w, h) }
        }
    }

    @Composable
    private fun Cover(id: String?, width: Dp, modifier: Modifier = Modifier) {
        val book = id?.let(books::get) ?: return
        val shape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
        val file = covers[id]
        Box(modifier.size(width, width * CoverHeight).shadow(3.dp, shape).clip(shape), Alignment.Center) {
            BookCover(book = book, coverFile = file, titleSize = 0.sp, padding = 0.dp, mini = true)
            if (file == null && !book.isMarkdownBundle) {
                // On a tiny book the library's full subtitle would crowd out the title.
                Picture(Modifier.fillMaxSize()) { w, h ->
                    drawRect(PhotoInk, size = Size(w, h), alpha = .32f)
                    for (y in listOf(.155f, .845f)) {
                        drawLine(PhotoPaper, Offset(w * .22f, h * y), Offset(w * .81f, h * y), .75f, alpha = .75f)
                        drawLine(PhotoPaper, Offset(w * .31f, h * (y + .027f)), Offset(w * .72f, h * (y + .027f)), .5f, alpha = .62f)
                    }
                }
                Text(
                    title(id), Modifier.padding(start = width * .13f, end = width * .07f),
                    fontFamily = FontFamily.Serif, fontSize = (width.value / 7.7f).sp, lineHeight = (width.value / 6.3f).sp,
                    textAlign = TextAlign.Center, color = PhotoPaper, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                )
            }
            Picture(Modifier.fillMaxSize()) { w, h ->
                drawRect(Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = .34f), .42f to PhotoPaper.copy(alpha = .17f),
                    .7f to Color.Black.copy(alpha = .25f), 1f to Color.Transparent, endX = w * .12f,
                ), size = Size(w * .12f, h))
            }
        }
    }

    /** Each number stays next to its own illustration. Stack the two rows when the captions need more room. */
    @Composable
    private fun Pair(one: Figure.Amount, other: Figure.Amount, picture: @Composable (Figure.Amount, first: Boolean) -> Unit) {
        @Composable fun Entry(amount: Figure.Amount, first: Boolean, modifier: Modifier) {
            Row(modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Box(Modifier.width(56.dp), Alignment.Center) { picture(amount, first) }
                Column(Modifier.weight(1f)) {
                    Text(amount.value.text(), fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = ink.text)
                    Small(amount.label.text(), ink.quiet, lines = 3)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            if (maxWidth < 310.dp || LocalDensity.current.fontScale > 1.1f) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Entry(one, true, Modifier.fillMaxWidth())
                    Entry(other, false, Modifier.fillMaxWidth())
                }
            } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Entry(one, true, Modifier.weight(1f))
                Entry(other, false, Modifier.weight(1f))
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
    private fun Languages(figure: Figure.Tongues) = BoxWithConstraints(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        val pair = listOf(figure.first, figure.second)
        val names = pair.map { it.label.text() }
        val measure = rememberTextMeasurer()
        val style = LocalTextStyle.current.copy(fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 24.sp)
        val stacked = names.any { measure.measure(it, style).size.width > with(LocalDensity.current) { (maxWidth / 2 - 28.dp).roundToPx() } }
        @Composable fun Entry(i: Int, modifier: Modifier) {
            Column(modifier.background(ink.faint, RoundedCornerShape(12.dp)).padding(12.dp), Arrangement.spacedBy(4.dp)) {
                Text(names[i], style = style, color = ink.text)
                Text(pair[i].value.text(), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = ink.text)
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.indices.forEach { Entry(it, Modifier.fillMaxWidth()) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.indices.forEach { Entry(it, Modifier.weight(1f)) }
        }
    }

    @Composable
    private fun Bookcase(books: Int) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        val capacity = (maxWidth / 11.dp).toInt().coerceIn(8, 36)
        // For a very large library each spine represents a group, with the scale written underneath.
        val group = if (books <= capacity * 3) 1 else (books + capacity * 2 - 1) / (capacity * 2)
        val shown = (books + group - 1) / group
        val rows = (shown + capacity - 1) / capacity
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
            repeat(rows) { index ->
                val count = shown / rows + if (index < shown % rows) 1 else 0
                Picture(Modifier.fillMaxWidth().height(if (rows == 1) 78.dp else 55.dp)) { w, h ->
                    shelf(ink, w, h, count)
                }
            }
            if (group > 1) Small(stringResource(R.string.insight_shelf_scale, group), ink.quiet)
        }
    }

    @Composable
    private fun Skies(figure: Figure.Sky) = Box(Modifier.fillMaxWidth().height(136.dp)) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(3.dp)) {
            figure.views.forEach { view ->
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Landscape { w, h -> sky(w, h, view.minute) }
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 5.dp, bottom = 9.dp)) {
                        Text(
                            view.value.text(), fontSize = if (figure.views.size > 1) 21.sp else 27.sp, lineHeight = 28.sp,
                            letterSpacing = (-.45).sp, fontWeight = FontWeight.Bold, color = SkyText,
                        )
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
    private fun DayAndNight(figure: Figure.DayAndNight) = Box(Modifier.fillMaxWidth().height(192.dp)) {
        Landscape { w, h ->
            dayIntoNight(w, h)
            for (part in listOf(.25f, .75f)) groundShadow(w * part, h - PanoramaFloor, 58f)
        }
        Row(Modifier.fillMaxSize()) {
            listOf(figure.dayBook to R.string.insight_moods_day, figure.nightBook to R.string.insight_moods_night).forEach { (id, part) ->
                val open = onOpen
                val spoken = stringResource(part) + ": " + title(id)
                Column(
                    Modifier.weight(1f).fillMaxHeight().then(if (open != null) Modifier.clickable(role = Role.Button) { open(id) } else Modifier),
                    Arrangement.Bottom, Alignment.CenterHorizontally,
                ) {
                    Cover(id, 58.dp)
                    Column(
                        Modifier.fillMaxWidth().height(PanoramaFloor.dp).padding(start = 6.dp, end = 6.dp, top = 10.dp)
                            .clearAndSetSemantics { contentDescription = spoken },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(part), fontSize = 11.sp, lineHeight = 14.sp, color = PhotoPaper)
                        Text(
                            title(id), Modifier, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                            color = SkyText, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                        )
                    }
                }
            }
        }
    }

    private fun title(id: String) = books[id]?.title?.let(::shortTitle).orEmpty()

    @Composable
    fun Finish(figure: Figure.Finish, summary: @Composable () -> Unit) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val few = figure.minutes.size <= 2
            val cover = (maxWidth * .23f).coerceIn(60.dp, if (few) 90.dp else 78.dp)
            val tilt = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 4f else -4f
            val ribbons = 76.dp
            val read = stringResource(R.string.insight_read_percent, (figure.progress * 100).roundToInt())
            val margin = 18.dp
            Picture(Modifier.fillMaxWidth().height(ribbons).align(Alignment.BottomCenter)) { w, h -> pageEdge(ink, w, h) }
            Column(Modifier.fillMaxWidth().padding(horizontal = margin)) {
                Box(Modifier.padding(start = cover + margin, top = 16.dp, bottom = 14.dp)) { summary() }
                Row(Modifier.fillMaxWidth().height(ribbons), Arrangement.spacedBy(margin)) {
                    if (few) {
                        Column(Modifier.padding(start = cover + margin).weight(1f).align(Alignment.CenterVertically),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Small(read, ink.label, lines = 2)
                            Picture(Modifier.fillMaxWidth().height(5.dp)) { w, h -> bar(ink, w, h, figure.progress) }
                        }
                    } else {
                        Box(Modifier.width(cover).align(Alignment.Bottom).padding(bottom = 13.dp), Alignment.Center) {
                            Small(read, ink.label)
                        }
                    }
                    SessionBookmarks(figure.minutes, if (few) Modifier.width(54.dp * figure.minutes.size) else Modifier.weight(1f))
                }
            }
            val placement = if (few) Modifier.align(Alignment.CenterStart)
                else Modifier.align(Alignment.BottomStart).padding(bottom = 40.dp)
            Cover(bookId, cover, placement.padding(start = margin).rotate(tilt))
        }
    }

    @Composable
    private fun SessionBookmarks(minutes: List<Int>, modifier: Modifier) = BoxWithConstraints(modifier) {
        val slot = maxWidth / minutes.size
        val width = minOf(49.dp, slot * .81f)
        val peak = minutes.max()
        val scale = LocalDensity.current.fontScale
        val labelled = width >= (if (peak < 100) 32.dp else 37.dp) * scale && peak < 1000
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            minutes.forEachIndexed { index, duration ->
                val length = duration.toFloat() / peak
                // Keep the V below the text, even when only a few minutes remain.
                val height = if (labelled) maxOf(21.dp + 31.dp * scale, 64.dp * length) else 12.dp + 29.dp * length
                Box(Modifier.width(width).height(height), Alignment.TopCenter) {
                    Picture(Modifier.fillMaxSize()) { w, h -> bookmark(ink, w, h, index == minutes.lastIndex) }
                    if (labelled) {
                        val spoken = stringResource(R.string.duration_m, duration)
                        Column(
                            Modifier.padding(top = 7.dp).clearAndSetSemantics { contentDescription = spoken },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(duration.toString(), fontSize = if (peak < 100) 17.sp else 14.sp,
                                lineHeight = 19.sp, color = ink.card, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.insight_minutes_unit), fontSize = 11.sp, lineHeight = 12.sp, color = ink.card)
                        }
                    }
                }
            }
        }
        if (!labelled) {
            val duration = readingTime(minutes.first() * 60L)
            val caption = if (minutes.size == 1) duration else stringResource(R.string.insight_usual_session, duration)
            Small(caption, ink.label, Modifier.align(Alignment.TopStart).padding(top = 46.dp))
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

    /** Same scale and baseline in both lanes. The label area is separate even on a small screen. */
    @Composable
    private fun Race(figure: Figure.Race) = BoxWithConstraints(Modifier.fillMaxWidth().height(166.dp)) {
        Landscape { w, h -> runningTrack(w, h) }
        val copy = minOf(150.dp, maxWidth * .49f)
        val cover = 38.dp
        val distance = (maxWidth - copy - cover - 30.dp).coerceAtLeast(0.dp)
        listOf(figure.fast, figure.slow).forEachIndexed { lane, runner ->
            val center = if (lane == 0) 43.dp else 123.dp
            val x = copy + distance * (runner.pace / figure.fast.pace).toFloat()
            Column(Modifier.offset(y = center - 36.dp).width(copy).height(72.dp).padding(start = 14.dp, end = 4.dp), Arrangement.Center) {
                Text(title(runner.bookId), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
                    color = PhotoPaper, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(wordsPerMinute(runner.pace).text(), fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold, color = SkyText)
            }
            Picture(Modifier.offset(x = copy, y = center - 8.dp).width(x - copy).height(16.dp)) { w, h ->
                for (i in -1..1) {
                    val y = h / 2 + i * 5
                    drawLine(PhotoPaper, Offset(w * (if (i == 0) 0f else .32f), y), Offset(w, y), 1.2f, alpha = .6f)
                }
            }
            Cover(runner.bookId, cover, Modifier.offset(x, center - cover * .75f))
        }
    }

    @Composable
    private fun Fifths(figure: Figure.Fifths) = Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column {
            Text(figure.times.text(), fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = ink.label)
            Small(stringResource(if (figure.faster) R.string.insight_faster else R.string.insight_slower), ink.text)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Picture(Modifier.fillMaxWidth().height(62.dp)) { w, h ->
                val peak = figure.speeds.max()
                val column = (w - 4 * 4) / 5
                figure.speeds.forEachIndexed { index, speed ->
                    val height = (speed / peak).toFloat() * h
                    val x = index * (column + 4)
                    val color = if (index == 4) ink.accent else ink.soft
                    drawRoundRect(color, Offset(x, h - height), Size(column, height), CornerRadius(4f))
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Small(stringResource(R.string.insight_first_page), ink.quiet)
                Small(stringResource(R.string.insight_last_page), ink.label)
            }
        }
    }

    @Composable
    private fun Days(figure: Figure.Days) = Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Cover(bookId, 58.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
            val peak = maxOf(figure.days, figure.usual)
            listOf(figure.days, figure.usual).forEachIndexed { index, days ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Small(stringResource(if (index == 0) R.string.insight_this_book else R.string.insight_usual), ink.text)
                    Text(Phrase.count(R.plurals.insight_days, days).text(), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = ink.text)
                }
                Picture(Modifier.fillMaxWidth().height(10.dp)) { w, h ->
                    if (peak * 6 <= w) {
                        val step = w / peak
                        repeat(peak) { i ->
                            val color = if (i >= days) ink.faint else if (index == 0) ink.accent else ink.soft
                            drawRoundRect(color, Offset(i * step, 0f), Size(step - 2f, h), CornerRadius(2f))
                        }
                    } else bar(ink, w, h, days.toFloat() / peak, strong = index == 0)
                }
            }
        }
    }

    /** The book taken from among the dusty ones, and a calendar with how long it had waited. */
    @Composable
    private fun Return(days: String) = BoxWithConstraints(Modifier.fillMaxWidth().height(174.dp)) {
        val width = 68f
        val left = shelfBook(maxWidth.value) - width / 2
        Landscape { w, h ->
            longOnShelf(w, h)
            groundShadow(left + width / 2, h - ShelfFront, width)
        }
        Column(
            Modifier.offset(ShelfCalendar.left.dp, (ShelfCalendar.top + 24).dp).size(ShelfCalendar.width.dp, (ShelfCalendar.height - 26).dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Text(days.substringBefore(' '), fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 25.sp, color = CalendarInk)
            Small(days.substringAfter(' ', ""), CalendarInk)
        }
        Cover(bookId, width.dp, Modifier.align(Alignment.BottomStart).offset(x = left.dp).padding(bottom = ShelfFront.dp))
    }

    /** The book in the middle, and the sky over it from the first minute to the last. */
    @Composable
    private fun OneGo(figure: Figure.OneGo) = Box(Modifier.fillMaxWidth().height(170.dp)) {
        Landscape { w, h ->
            skyOfSitting(w, h, figure.from, figure.minutes)
            groundShadow(w / 2, h - SittingFloor, 66f)
        }
        Cover(bookId, 66.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = SittingFloor.dp))
        for ((minute, side) in listOf(figure.from to Alignment.BottomStart, figure.from + figure.minutes to Alignment.BottomEnd)) Text(
            clock(minute.mod(24 * 60)), Modifier.align(side).padding(horizontal = 14.dp, vertical = 9.dp), fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = SkyText,
        )
    }

    /** Keep a readable title and a real tap target even for a large set of books. */
    @Composable
    private fun CoverRow(ids: List<String>) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        val gap = 10.dp
        val columns = minOf(ids.size, ((maxWidth + gap) / (68.dp + gap)).toInt().coerceAtLeast(1))
        val width = minOf(100.dp, (maxWidth - gap * (columns - 1)) / columns)
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            ids.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { id ->
                        Column(
                            Modifier.width(width).then(onOpen?.let { open -> Modifier.clickable(role = Role.Button) { open(id) } } ?: Modifier),
                            Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
                        ) {
                            Cover(id, minOf(width, 64.dp))
                            Text(title(id), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
                                color = ink.text, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private const val CoverHeight = 1.5f
private val LeafMonth = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
