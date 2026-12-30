package com.example.frogreader.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.BackupProblem
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.theme.problemSurface

@get:StringRes
private val BackupProblem.short: Int
    get() = when (this) {
        BackupProblem.FOLDER -> R.string.backup_problem_folder
        BackupProblem.SPACE -> R.string.backup_problem_space
        BackupProblem.OTHER -> R.string.backup_problem_other
    }

@get:StringRes
private val BackupProblem.advice: Int
    get() = when (this) {
        BackupProblem.FOLDER -> R.string.backup_problem_folder_advice
        BackupProblem.SPACE -> R.string.backup_problem_space_advice
        BackupProblem.OTHER -> R.string.backup_problem_other_advice
    }

/** Over the library, until it is put away or a backup is made. */
@Composable
internal fun BackupProblemBanner(problem: BackupProblem, onClick: () -> Unit, onDismiss: () -> Unit) = LibraryUpdateBanner(
    offerTitle = stringResource(problem.short),
    statusLabel = stringResource(R.string.backup_problem_title),
    isReady = false,
    downloadProgress = null,
    isFailed = true,
    onClick = onClick,
    onDismiss = onDismiss,
)

/** On the backup page: what went wrong and the one thing that puts it right. */
@Composable
internal fun BackupProblemCard(problem: BackupProblem, enabled: Boolean, onChooseFolder: () -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.problemSurface,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsIconCircle(frogIcon(R.drawable.ic_fr_cloud_off), colors.error, colors.onError)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.backup_problem_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(problem.advice), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val folder = problem == BackupProblem.FOLDER
            FrogButton(
                onClick = if (folder) onChooseFolder else onRetry,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                tone = ButtonTone.DANGER,
            ) {
                Text(stringResource(if (folder) R.string.backup_problem_choose_folder else R.string.backup_retry))
            }
        }
    }
}
