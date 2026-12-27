package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.theme.FrogReaderTheme

@Preview(name = "Progress · line · Light", widthDp = 393, heightDp = 330)
@Composable
private fun ProgressLinePreview() = ProgressLines(AppTheme.WHITE)

@Preview(name = "Progress · line · Midnight · RTL", widthDp = 393, heightDp = 330)
@Composable
private fun RtlProgressLinePreview() = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    ProgressLines(AppTheme.OLED)
}

@Preview(name = "Progress · line · Beige · landscape", widthDp = 760, heightDp = 330)
@Composable
private fun WideProgressLinePreview() = ProgressLines(AppTheme.SEPIA)

/** The beginning, the middle and the end of a chapter, and a book that is not counted yet. */
@Composable
private fun ProgressLines(theme: AppTheme) {
    FrogReaderTheme(theme) {
        val colors = readerColors(theme)
        Column(Modifier.background(colors.chrome).padding(16.dp)) {
            listOf(0f, .02f, .45f, .97f, 1f, null).forEach { fraction ->
                ReaderProgressSlider(
                    line = ReaderChapterLine(fraction ?: .3f), follows = false, enabled = fraction != null, colors = colors,
                    interactionSource = remember { MutableInteractionSource() }, label = "Chapter", progressDescription = "",
                    onValueChange = {}, onValueChangeFinished = {}, modifier = Modifier.fillMaxWidth().height(26.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Preview(name = "Progress · remaining caption motion states", widthDp = 393, heightDp = 320)
@Composable
private fun RemainingCaptionMotionPreview() = CaptionMotionStates(AppTheme.OLED)

@Preview(name = "Progress · caption motion · Light narrow large text", widthDp = 320, heightDp = 390, fontScale = 1.6f)
@Composable
private fun NarrowCaptionMotionPreview() = CaptionMotionStates(AppTheme.WHITE)

@Preview(name = "Progress · caption motion · Beige", widthDp = 393, heightDp = 320)
@Composable
private fun BeigeCaptionMotionPreview() = CaptionMotionStates(AppTheme.SEPIA)

@Preview(name = "Progress · motion blur · speed levels", widthDp = 393, heightDp = 210)
@Composable
private fun CaptionBlurFramesPreview() = CaptionBlurFrames(AppTheme.OLED)

@Preview(name = "Progress · motion blur · Light narrow large text", widthDp = 320, heightDp = 270, fontScale = 1.6f)
@Composable
private fun NarrowCaptionBlurFramesPreview() = CaptionBlurFrames(AppTheme.WHITE)

@Preview(name = "Progress · motion blur · Beige speed levels", widthDp = 393, heightDp = 210)
@Composable
private fun BeigeCaptionBlurFramesPreview() = CaptionBlurFrames(AppTheme.SEPIA)

@Composable
private fun CaptionBlurFrames(theme: AppTheme) {
    FrogReaderTheme(theme) {
        val colors = readerColors(theme)
        Surface(Modifier.fillMaxSize(), color = colors.chrome) {
            Column(Modifier.padding(16.dp)) {
                for ((phase, blurAmount) in listOf("Чётко" to 0f, "Быстрый поиск по книге" to 0.5f, "Резкое движение" to 1f)) {
                    Text(phase, style = MaterialTheme.typography.labelLarge, color = colors.onChrome)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        ReaderProgressCaptionLayer(
                            "3 pages left in chapter", "3 pages left in chapter", colors, { blurAmount },
                            Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("653/1289", color = colors.onChromeVariant, style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
                        ))
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** Static speed/release states; live gesture responsiveness is checked on the phone. */
@Composable
private fun CaptionMotionStates(theme: AppTheme) {
    FrogReaderTheme(theme) {
        val colors = readerColors(theme)
        Surface(Modifier.fillMaxSize(), color = colors.chrome) {
            Column(Modifier.padding(16.dp)) {
                val states = listOf(
                    Triple("Медленное движение / внутри главы", 0f, 525),
                    Triple("Быстрый поиск между главами", 1f, 653),
                    Triple("Пауза или отпускание", 0f, 653),
                )
                for ((phase, blurAmount, page) in states) {
                    val caption = if (page == 525) "3 pages left in chapter" else "Last page of the chapter"
                    Text(phase, style = MaterialTheme.typography.labelLarge, color = colors.onChrome)
                    ReaderProgressSlider(
                        line = ReaderChapterLine((page - 1) / 1288f), follows = blurAmount > 0f, enabled = true, colors = colors,
                        interactionSource = remember { MutableInteractionSource() },
                        label = "Book progress", progressDescription = "$page/1289",
                        onValueChange = {}, onValueChangeFinished = {},
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        ReaderProgressCaptionLayer(caption, caption, colors, { blurAmount }, Modifier.weight(1f, fill = false))
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("$page/1289", color = colors.onChromeVariant, style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
                        ))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
