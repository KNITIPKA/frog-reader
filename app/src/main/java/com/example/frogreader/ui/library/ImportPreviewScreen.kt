package com.example.frogreader.ui.library

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.R
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.StagedImport
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.DockTone
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.dock.dockClearance
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.LocalFrogColors

/**
 * A book that arrived from somewhere else, shown before it is kept.
 *
 * Tapping a file in a browser or a messenger used to add it and open it in one
 * motion, which gets two things wrong at once: a mis-tap silently becomes a
 * library entry, and a book the user wanted to look at first — is this the
 * right translation? the right edition? — was decided for them.
 *
 * Laid out as a title page: the cover with its own colour thrown onto the page
 * behind it, then the title, the author, the imprint, a rule carrying the
 * file's own facts, and the annotation. Everything a parser can dig out beyond
 * that — genres, ISBN, translators — is inventory, not a reason to say yes, and
 * it costs the annotation its place on the screen.
 *
 * An overlay inside the app's own composition rather than a Dialog. A dialog is
 * a separate window, and a cover cannot fly out of one window into another —
 * which is exactly what accepting the book does.
 */
@Composable
fun ImportPreviewScreen(
    staged: StagedImport,
    onCancel: () -> Unit,
    onAdd: () -> Unit,
) {
    val frog = LocalFrogColors.current
    val scheme = MaterialTheme.colorScheme
    val metadata = staged.metadata

    // Decoding even a thumbnail is too much for a frame, so the glow arrives a
    // moment late and fades in rather than popping.
    val accent by produceState<Color?>(initialValue = null, staged.contentHash) {
        value = staged.coverBytes?.let { CoverAccent.of(it) }
    }
    // Accepted, the cover leaves this page for its place in the library, and the page goes down without it.
    val flight = LocalCoverFlight.current
    val picture = rememberGraphicsLayer()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var leaving by remember(staged) { mutableStateOf(false) }
    // The light belongs to the cover: without it there would be a coloured cloud over the library.
    val glowing = animateFloatAsState(
        targetValue = if (accent != null && !leaving) 1f else 0f,
        animationSpec = if (leaving) FrogMotion.fade(.004f) else FrogMotion.fill(.004f),
        label = "coverGlow",
    )

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .texturedBackground(scheme.surface)
            // The book's colour washing down the top of the page, not just a
            // halo around the artwork. This is the part that makes the screen
            // feel like it belongs to the book rather than to the app.
            .drawBehind {
                val colour = accent ?: return@drawBehind
                val glow = glowing.value
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colour.copy(alpha = 0.22f * glow),
                            colour.copy(alpha = 0.05f * glow),
                            Color.Transparent,
                        ),
                        endY = size.height * 0.62f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(34.dp))

            Box(
                modifier = Modifier
                    // BEFORE the shadow and the clip, so the glow is painted
                    // outside them and can spill past the cover's edges. It is
                    // a draw, not a layout: the old version put the glow in a
                    // 300dp box around a 224dp cover, and those 38dp of nothing
                    // above and below were the gap under the artwork.
                    .drawBehind {
                        val colour = accent ?: return@drawBehind
                        val glow = glowing.value
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    colour.copy(alpha = 0.85f * glow),
                                    colour.copy(alpha = 0.34f * glow),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = size.height * 0.92f,
                            ),
                            radius = size.height * 0.92f,
                        )
                    }
                    .size(width = 186.dp, height = 274.dp)
                    .onPlaced { place = it }
                    // In the air it is drawn over the library, not here.
                    .drawWithContent { if (flight?.flying != true) drawContent() }
                    .shadow(6.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .drawWithContent {
                        picture.record { this@drawWithContent.drawContent() }
                        drawLayer(picture)
                    }
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (staged.coverBytes != null) {
                    AsyncImage(
                        model = staged.coverBytes,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        frogIcon(R.drawable.ic_fr_book_open),
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = frog.ink2,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // Shrinks to fit rather than ellipsizing. A title is the one thing
            // on this screen that must be readable whole — «Защита от тёмных
            // искусств. Путеводитель по миру паранормальных явлений» cut off at
            // "Путеводит…" answers nothing.
            Text(
                text = staged.title,
                fontSize = 26.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 15.sp,
                    maxFontSize = 26.sp,
                    stepSize = 0.5.sp,
                ),
                modifier = Modifier.padding(horizontal = 28.dp),
            )

            staged.author?.let { author ->
                Spacer(Modifier.height(7.dp))
                Text(
                    text = author,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }

            // Publisher and year read as one fact — this edition, from this
            // press, that year — so they are set as one line.
            val imprint = listOfNotNull(
                metadata.publisher?.takeIf { it.isNotBlank() },
                metadata.year?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (imprint.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = imprint,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = frog.ink2,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }

            Spacer(Modifier.height(22.dp))

            // The file's own facts, set into the rule that closes the title
            // page. They belong to the download, not to the book, and this is
            // how you say that without a label.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = scheme.outlineVariant.copy(alpha = 0.45f),
                )
                Text(
                    text = "${staged.format.name} · ${formatFileSize(staged.sizeBytes)}",
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = frog.ink2,
                    maxLines = 1,
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = scheme.outlineVariant.copy(alpha = 0.45f),
                )
            }

            // No heading over it. The rule above already separates it, and a
            // block of prose after a book's title page can only be one thing.
            metadata.description?.takeIf { it.isNotBlank() }?.let { description ->
                Spacer(Modifier.height(22.dp))
                Text(
                    text = description,
                    textAlign = TextAlign.Start,
                    fontSize = 14.5.sp,
                    lineHeight = 23.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }

            if (staged.format == BookFormat.PDF) PdfFactsCard(metadata, Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp))

            Spacer(Modifier.height(28.dp + dockClearance()))
        }
    }
    ScreenDock(DockSpec(listOf(
        DockItem("import:cancel", frogIcon(R.drawable.ic_fr_x), stringResource(R.string.dup_action_cancel),
            DockTone.QUIET, weight = .62f, onClick = onCancel),
        DockItem("import:add", frogIcon(R.drawable.ic_fr_book_plus), stringResource(R.string.preview_add),
            DockTone.SAVE, selected = true) {
            if (!leaving) {
                leaving = true
                scope.launch {
                    val at = place?.takeIf { it.isAttached }
                    if (flight != null && at != null) runCatching {
                        withTimeoutOrNull(PictureMillis) { picture.toImageBitmap() }?.let { cover ->
                            flight.depart(cover, staged.title, Rect(at.localToRoot(Offset.Zero), at.size.toSize()), with(density) { 16.dp.toPx() })
                        }
                    }
                    onAdd()
                }
            }
        },
    )))
    }
}

/** A picture that takes longer is not worth waiting for: the book is added without the flight. */
private const val PictureMillis = 250L
