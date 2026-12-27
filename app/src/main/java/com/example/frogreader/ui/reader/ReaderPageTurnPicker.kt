package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.PageTurnAnimation
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.launch

internal val PanelPictureHeight = 74.dp

/** How a page turns, each way as a small drawing of it. Pressed, the drawing turns its page once in that very way. */
@Composable
internal fun ReaderPageTurnPicker(
    selected: PageTurnAnimation,
    colors: ReaderColors,
    edge: StripEdge = StripEdge.SEAMS,
    onSelected: (PageTurnAnimation) -> Unit,
) {
    val ways = PageTurnAnimation.entries
    val turns = remember { ways.map { PictureTurn(it) } }
    val scope = rememberCoroutineScope()
    ReaderStrip(ways.size, ways.indexOf(selected), colors, { index ->
        scope.launch { turns[index].play() }
        onSelected(ways[index])
    }, edge = edge, itemHeight = PanelPictureHeight) { index, _, color ->
        val label = when (ways[index]) {
            PageTurnAnimation.SLIDE -> R.string.reader_anim_slide
            PageTurnAnimation.CASCADE -> R.string.reader_anim_cascade
            PageTurnAnimation.PAGE_CURL -> R.string.reader_anim_curl
            PageTurnAnimation.NONE -> R.string.reader_anim_none
        }
        PanelPicture(stringResource(label), color) { PageTurnPicture(ways[index], colors) { turns[index].place.value } }
    }
}

/** Where a drawing stands in its little book: whole numbers are pages at rest. Pressed again, it goes on from there. */
private class PictureTurn(private val way: PageTurnAnimation) {
    val place = Animatable(0f, .002f)
    private var page = 0

    suspend fun play() {
        page++
        when (way) {
            PageTurnAnimation.NONE -> place.snapTo(page.toFloat())
            PageTurnAnimation.PAGE_CURL -> {
                // First the page goes over, then the corner of the next one lifts.
                place.animateTo(page - .5f, FrogMotion.fill(.02f))
                place.animateTo(page.toFloat(), FrogMotion.move())
            }
            else -> place.animateTo(page.toFloat(), FrogMotion.fill())
        }
    }
}

/** A drawing over its name. */
@Composable
internal fun PanelPicture(label: String, color: androidx.compose.ui.graphics.Color, picture: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = PanelPictureHeight).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        picture()
        PanelChoiceText(label, color, style = PanelText.copy(fontSize = 13.sp, lineHeight = 16.sp), smallest = 10f)
    }
}
