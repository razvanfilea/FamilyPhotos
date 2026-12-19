package net.theluckycoder.familyphotos.ui.feature.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.model.NetworkFolder
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotoUploadRepository
import net.theluckycoder.familyphotos.workers.BackupAndUploadWorker
import net.theluckycoder.familyphotos.workers.cancelBackupRun
import net.theluckycoder.familyphotos.workers.enqueueBackupAndUploadWorker
import java.util.UUID
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FoldersTabViewModel @Inject constructor(
    private val foldersRepository: FoldersRepository,
    private val photoUploadRepository: PhotoUploadRepository,
    userDataStore: UserDataStore,
    private val settingsStore: SettingsDataStore,
    private val workManager: WorkManager,
) : ViewModel() {

    data class BackupStatus(
        val folders: List<String>,
        val waitingCount: Int,
        val failedCount: Int,
        val lastBackupTime: Long?,
        val running: Running?,
        /** Null while running, or if no backup is scheduled */
        val nextRun: NextRun?,
    ) {
        data class Running(
            val workId: UUID,
            val done: Int,
            val total: Int,
            val currentPhotoPercent: Int
        )

        data class NextRun(val timeMillis: Long, val wifiOnly: Boolean)
    }

    init {
        viewModelScope.launch {
            foldersRepository.observeMediaStoreChanges().collect {}
        }
    }

    val activeFolderViewModel = MutableStateFlow<FolderScreenViewModel?>(null)

    val folderPhotosPager = activeFolderViewModel
        .flatMapLatest { it?.photosPager ?: emptyFlow() }

    fun registerFolderViewModel(viewModel: FolderScreenViewModel) {
        activeFolderViewModel.value = viewModel
        viewModel.onClearedCallback = {
            if (activeFolderViewModel.value == viewModel) {
                activeFolderViewModel.value = null
            }
        }
    }

    val localFolders = settingsStore.localFolderSortOrder
        .flatMapLatest { foldersRepository.localFoldersFlow(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    val networkFolders: StateFlow<List<NetworkFolder>> = settingsStore.photoType
        .combine(settingsStore.networkFolderSortOrder) { type, sortOrder -> type to sortOrder }
        .flatMapLatest { [type, sortOrder] ->
            foldersRepository.networkFoldersFlow(type, sortOrder)
        }.map {
            it
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    val currentUser = userDataStore.user

    val backupFolders: StateFlow<Set<String>> = foldersRepository.getBackupFolders()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptySet())

    private val backupWork = workManager.getWorkInfosByTagFlow(BackupAndUploadWorker.TAG)
        .map { workInfos ->
            val running =
                workInfos.firstOrNull { it.state == WorkInfo.State.RUNNING }?.let { info ->
                    BackupStatus.Running(
                        workId = info.id,
                        done = info.progress.getInt(BackupAndUploadWorker.KEY_PROGRESS_CURRENT, 0),
                        total = info.progress.getInt(BackupAndUploadWorker.KEY_PROGRESS_TOTAL, 0),
                        currentPhotoPercent = info.progress.getInt(
                            BackupAndUploadWorker.KEY_PROGRESS_PHOTO_PERCENT,
                            0
                        ),
                    )
                }
            val nextRun = workInfos.filter { it.state == WorkInfo.State.ENQUEUED }
                .minByOrNull { it.nextScheduleTimeMillis }
                ?.let {
                    BackupStatus.NextRun(
                        timeMillis = it.nextScheduleTimeMillis,
                        wifiOnly = it.constraints.requiredNetworkType == NetworkType.UNMETERED,
                    )
                }
            running to nextRun
        }

    /** Null until loaded */
    val backupStatus: StateFlow<BackupStatus?> = combine(
        backupFolders,
        photoUploadRepository.getWaitingCountFlow(),
        photoUploadRepository.getFailedCountFlow(),
        settingsStore.lastBackupTime,
        backupWork,
    ) { folders, waitingCount, failedCount, lastBackupTime, [running, nextRun] ->
        BackupStatus(folders.sorted(), waitingCount, failedCount, lastBackupTime, running, nextRun)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    fun refreshLocalPhotos() {
        viewModelScope.launch(Dispatchers.IO) {
            foldersRepository.updatePhoneAlbums()
        }
    }

    fun triggerBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            photoUploadRepository.resetFailedRetries()
            workManager.enqueueBackupAndUploadWorker(
                skipFolderScan = false
            )
        }
    }

    fun cancelBackup(workId: UUID) {
        viewModelScope.launch(Dispatchers.IO) {
            workManager.cancelBackupRun(workId, settingsStore)
        }
    }
}