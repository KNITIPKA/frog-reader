package com.example.frogreader.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.theme.FrogReaderTheme

@Preview(widthDp = 393, heightDp = 220)
@Composable
private fun ProfileSectionsSmall() = ProfileSectionsPreview(184.dp)

@Preview(widthDp = 393, heightDp = 256)
@Composable
private fun ProfileSectionsMid() = ProfileSectionsPreview(220.dp)

@Preview(widthDp = 393, heightDp = 292)
@Composable
private fun ProfileSectionsLarge() = ProfileSectionsPreview(256.dp)

@Composable
private fun ProfileSectionsPreview(height: Dp) {
    FrogReaderTheme(AppTheme.WHITE) {
        Box(Modifier.padding(16.dp).height(height), propagateMinConstraints = true) {
            ProfileSectionsCard(8, 2, 9, 6, {}, {}, {}, compact = true)
        }
    }
}
