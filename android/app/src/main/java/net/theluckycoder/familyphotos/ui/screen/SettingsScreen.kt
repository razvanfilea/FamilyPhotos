package net.theluckycoder.familyphotos.ui.screen

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settingsViewModel: SettingsViewModel = viewModel(),
) {
    val backStack = LocalNavBackStack.current
    var showSignOutDialog by remember { mutableStateOf(false) }
    val serverAddress by settingsViewModel.serverAddress.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = { backStack.removeLastOrNull() }) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_arrow_back),
                            contentDescription = null
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            // Backup
            SectionHeader(stringResource(R.string.backup_title))
            BackupMobileDataItem(settingsViewModel)

            // Notifications
            SectionHeader(stringResource(R.string.settings_notifications))
            NotifySharedFoldersItem(settingsViewModel)
            NotifyMemoriesItem(settingsViewModel)

            // Storage
            SectionHeader(stringResource(R.string.settings_storage))
            CacheSizeItem(settingsViewModel)
            ClearCacheItem(settingsViewModel)
            ResyncItem(settingsViewModel)

            // About
            SectionHeader(stringResource(R.string.settings_about))
            AppVersionItem(settingsViewModel.appVersion)
            ServerAddressItem(serverAddress)

            // Account
            SectionHeader(stringResource(R.string.settings_account))
            SignOutItem(onClick = { showSignOutDialog = true })
        }
    }

    if (showSignOutDialog) {
        SignOutConfirmationDialog(
            onConfirm = {
                settingsViewModel.signOut()
                showSignOutDialog = false
            },
            onDismiss = { showSignOutDialog = false }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 72.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun BackupMobileDataItem(viewModel: SettingsViewModel) {
    val enabled by viewModel.backupOverMobileData.collectAsStateWithLifecycle()

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_cloud_upload_outline), contentDescription = null)
        },
        supportingContent = { Text(stringResource(R.string.settings_backup_mobile_data_summary)) },
        trailingContent = {
            Switch(checked = enabled, onCheckedChange = { viewModel.setBackupOverMobileData(it) })
        },
        onClick = { viewModel.setBackupOverMobileData(!enabled) },
    ) { Text(stringResource(R.string.settings_backup_mobile_data)) }
}

@Composable
private fun NotifySharedFoldersItem(viewModel: SettingsViewModel) {
    val enabled by viewModel.notifySharedFolders.collectAsStateWithLifecycle()

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_folder_outlined), contentDescription = null)
        },
        supportingContent = { Text(stringResource(R.string.settings_notify_shared_folders_summary)) },
        trailingContent = {
            Switch(checked = enabled, onCheckedChange = { viewModel.setNotifySharedFolders(it) })
        },
        onClick = { viewModel.setNotifySharedFolders(!enabled) },
    ) { Text(stringResource(R.string.settings_notify_shared_folders)) }
}

@Composable
private fun NotifyMemoriesItem(viewModel: SettingsViewModel) {
    val enabled by viewModel.notifyMemories.collectAsStateWithLifecycle()

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_large_photos), contentDescription = null)
        },
        supportingContent = { Text(stringResource(R.string.settings_notify_memories_summary)) },
        trailingContent = {
            Switch(checked = enabled, onCheckedChange = { viewModel.setNotifyMemories(it) })
        },
        onClick = { viewModel.setNotifyMemories(!enabled) },
    ) { Text(stringResource(R.string.settings_notify_memories)) }
}

@Composable
private fun CacheSizeItem(viewModel: SettingsViewModel) {
    val cacheSizeMb by viewModel.cacheSizeMb.collectAsStateWithLifecycle()
    val sliderState = remember(cacheSizeMb) { SliderState(cacheSizeMb.toFloat(), trackRange = 512f..4096f) }
    val sliderValue = sliderState.value.roundToInt()
    val context = LocalContext.current
    val formattedSize = remember(sliderValue) {
        Formatter.formatShortFileSize(context, sliderValue * 1024L * 1024L)
    }

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_cloud_download_outline), contentDescription = null)
        },
        supportingContent = {
            Column {
                Text(stringResource(R.string.settings_cache_size_summary))
                Slider(
                    state = sliderState,
                    onValueChange = { sliderState.value = it },
                    onValueChangeFinished = { viewModel.setCacheSize(sliderState.value.roundToInt()) },
                )
            }
        },
    ) { Text(stringResource(R.string.settings_cache_size) + " ($formattedSize)") }
}

@Composable
private fun ClearCacheItem(viewModel: SettingsViewModel) {
    val cacheUsage by viewModel.cacheUsageBytes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val usageText = remember(cacheUsage) { Formatter.formatShortFileSize(context, cacheUsage) }

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_action_delete), contentDescription = null)
        },
        supportingContent = { Text(stringResource(R.string.settings_cache_usage, usageText)) },
        onClick = { viewModel.clearCache() },
    ) { Text(stringResource(R.string.settings_clear_cache)) }
}

@Composable
private fun ResyncItem(viewModel: SettingsViewModel) {
    val state by viewModel.resyncState.collectAsStateWithLifecycle()
    val summary = when (state) {
        SettingsViewModel.ResyncState.Idle -> R.string.settings_resync_summary
        SettingsViewModel.ResyncState.Running -> R.string.settings_resync_running
        SettingsViewModel.ResyncState.Done -> R.string.settings_resync_done
        SettingsViewModel.ResyncState.Failed -> R.string.settings_resync_failed
    }

    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_restore), contentDescription = null)
        },
        supportingContent = { Text(stringResource(summary)) },
        onClick = { viewModel.resync() },
        enabled = state != SettingsViewModel.ResyncState.Running,
    ) { Text(stringResource(R.string.settings_resync)) }
}

@Composable
private fun AppVersionItem(version: String) {
    ListItem(
        leadingContent = {
            Icon(painterResource(R.drawable.ic_outline_info), contentDescription = null)
        },
        supportingContent = { Text(version) }
    ) { Text(stringResource(R.string.settings_app_version)) }
}

@Composable
private fun ServerAddressItem(address: String) {
    ListItem(
        supportingContent = { Text(address) }
    ) { Text(stringResource(R.string.settings_server_address)) }
}

@Composable
private fun SignOutItem(onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
    ) {
        Text(
            text = stringResource(R.string.settings_sign_out),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun SignOutConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_sign_out)) },
        text = { Text(stringResource(R.string.settings_sign_out_confirm)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.settings_sign_out),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
