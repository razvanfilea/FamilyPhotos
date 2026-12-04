package net.theluckycoder.familyphotos.ui.screen.tabs

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.ui.FolderNav
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.LocalSettingsDataStore
import net.theluckycoder.familyphotos.ui.composables.FoldersGridList
import net.theluckycoder.familyphotos.ui.viewmodel.FoldersTabViewModel
import net.theluckycoder.familyphotos.ui.viewmodel.FoldersTabViewModel.BackupStatus
import net.theluckycoder.familyphotos.utils.MediaAccess
import net.theluckycoder.familyphotos.utils.rememberMediaAccessState
import java.util.UUID

@Composable
fun DeviceTab(foldersTabViewModel: FoldersTabViewModel, contentPadding: PaddingValues) {
    val backStack = LocalNavBackStack.current
    val folders by foldersTabViewModel.localFolders.collectAsState()
    val backupFolders by foldersTabViewModel.backupFolders.collectAsState()
    val settingsDataStore = LocalSettingsDataStore.current
    val sortOrder by settingsDataStore.localFolderSortOrder.collectAsState()

    FoldersGridList(
        folders = folders,
        onFolderClick = { folder ->
            backStack.add(FolderNav(FolderNav.Source.Local(folder.name, folder.count)))
        },
        sortOrder = sortOrder,
        contentPadding = TopAppBarDefaults.windowInsets
            .add(WindowInsets(bottom = contentPadding.calculateBottomPadding()))
            .asPaddingValues(),
        onSortOrderChange = settingsDataStore::setLocalFolderSortOrder,
        isBackupEnabled = { folder -> folder.name in backupFolders },
        extraHeader = {
            val backupStatus by foldersTabViewModel.backupStatus.collectAsState()
            val mediaAccess = rememberMediaAccessState(
                onFullAccessGranted = foldersTabViewModel::refreshLocalPhotos
            )

            backupStatus?.let { status ->
                BackupStatusCard(
                    status = status,
                    hasFullMediaAccess = mediaAccess.access == MediaAccess.Full,
                    onRequestMediaAccess = mediaAccess::requestFullAccess,
                    onBackupNow = foldersTabViewModel::triggerBackup,
                    onCancel = foldersTabViewModel::cancelBackup,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    )
}

@Composable
private fun BackupStatusCard(
    status: BackupStatus,
    hasFullMediaAccess: Boolean,
    onRequestMediaAccess: () -> Unit,
    onBackupNow: () -> Unit,
    onCancel: (workId: UUID) -> Unit,
    modifier: Modifier = Modifier
) = Card(modifier = modifier.fillMaxWidth()) {
    val running = status.running
    val needsAccess = !hasFullMediaAccess && running == null
    val isOff =
        status.folders.isEmpty() && running == null && status.waitingCount == 0 && status.failedCount == 0

    val icon = when {
        needsAccess -> R.drawable.ic_error_outline
        isOff -> R.drawable.ic_cloud_off_outline
        running != null -> R.drawable.ic_cloud_upload_outline
        status.failedCount > 0 -> R.drawable.ic_error_outline
        status.waitingCount > 0 -> R.drawable.ic_cloud_upload_outline
        else -> R.drawable.ic_cloud_done_filled
    }
    val title = when {
        needsAccess -> stringResource(R.string.backup_needs_access)
        isOff -> stringResource(R.string.backup_off)
        running != null -> stringResource(
            R.string.backup_uploading,
            (running.done + 1).coerceAtMost(running.total),
            running.total
        )

        status.failedCount > 0 ->
            pluralStringResource(
                R.plurals.backup_photos_failed,
                status.failedCount,
                status.failedCount
            )

        status.waitingCount > 0 ->
            pluralStringResource(
                R.plurals.backup_photos_waiting,
                status.waitingCount,
                status.waitingCount
            )

        else -> stringResource(R.string.backup_all_done)
    }
    val details = buildList {
        if (needsAccess) {
            add(stringResource(R.string.backup_needs_access_summary))
            return@buildList
        }
        if (isOff) {
            add(stringResource(R.string.backup_off_summary))
            return@buildList
        }
        if (running == null && (status.waitingCount > 0 || status.failedCount > 0)) {
            status.nextRun?.let { add(nextRunText(it)) }
        }
        if (running == null) {
            status.lastBackupTime?.let { add(lastBackupText(it)) }
        }
        if (status.folders.isNotEmpty()) add(status.folders.joinToString())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = if (icon == R.drawable.ic_error_outline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                details.forEach {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (running != null && running.total > 0) {
            val progress = (running.done + running.currentPhotoPercent / 100f) / running.total
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        val action = when {
            needsAccess -> R.string.backup_allow_access
            isOff -> null
            running != null -> R.string.action_cancel
            status.failedCount > 0 -> R.string.backup_retry
            status.waitingCount > 0 -> R.string.backup_now
            else -> null
        }
        if (action != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (running != null) {
                    OutlinedButton(onClick = { onCancel(running.workId) }) {
                        Text(stringResource(action))
                    }
                } else {
                    Button(onClick = if (needsAccess) onRequestMediaAccess else onBackupNow) {
                        Text(stringResource(action))
                    }
                }
            }
        }
    }
}

@Composable
private fun nextRunText(nextRun: BackupStatus.NextRun): String {
    // Overdue: it's waiting for its constraints, or for the system to get to it
    if (nextRun.timeMillis <= System.currentTimeMillis()) {
        return stringResource(if (nextRun.wifiOnly) R.string.backup_next_soon_wifi else R.string.backup_next_soon)
    }
    val time = DateUtils.formatDateTime(
        LocalContext.current,
        nextRun.timeMillis,
        DateUtils.FORMAT_SHOW_TIME
    )
    return stringResource(
        if (nextRun.wifiOnly) R.string.backup_next_at_wifi else R.string.backup_next_at,
        time
    )
}

@Composable
private fun lastBackupText(timeMillis: Long): String {
    val now = System.currentTimeMillis()
    if (now - timeMillis < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.backup_last_just_now)
    val relative = DateUtils.getRelativeTimeSpanString(timeMillis, now, DateUtils.MINUTE_IN_MILLIS)
    return stringResource(R.string.backup_last, relative)
}
