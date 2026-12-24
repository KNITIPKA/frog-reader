package com.example.frogreader.ui.profile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon

/** The photo in a circle, or the first letter of the name without one. */
@Composable
internal fun ProfileAvatar(
    name: String, avatar: Bitmap?, description: String?, modifier: Modifier = Modifier,
    /** Off while a photo is still being decoded: a letter must not announce it. */
    known: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(CircleShape).background(colors.primary), Alignment.Center) {
        val initial = if (name.isBlank()) "" else String(Character.toChars(name.codePointAt(0))).uppercase()
        Swapping(avatar ?: initial.takeIf { known }, Modifier.fillMaxSize(), Alignment.Center) { shown ->
            when (shown) {
                is Bitmap -> Image(remember(shown) { shown.asImageBitmap() }, description, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop)
                "" -> Icon(frogIcon(R.drawable.ic_fr_user), description, Modifier.size(30.dp), tint = colors.onPrimary)
                is String -> Text(shown, color = colors.onPrimary,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
