package net.theluckycoder.familyphotos.ui.feature.folders

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.data.model.sharing.SharedFolderAccess
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotoUploadRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.data.repository.SharingRepository
import net.theluckycoder.familyphotos.core.ui.message.SnackbarManager
import net.theluckycoder.familyphotos.core.ui.message.UiMessageType
import net.theluckycoder.familyphotos.core.ui.photos.TimelineLayout
import net.theluckycoder.familyphotos.notifications.SharedFolderNotifier
import net.theluckycoder.familyphotos.ui.navigation.FolderNav
import net.theluckycoder.familyphotos.utils.PAGING_CONFIG
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FolderScreenViewModel @Inject constructor(
    private val photosRepository: PhotosRepository,
    private val foldersRepository: FoldersRepository,
    private val photoUploadRepository: PhotoUploadRepository,
    private val sharingRepository: SharingRepository,
    userDataStore: UserDataStore,
    private val snackbarManager: SnackbarManager,
    private val sharedFolderNotifier: SharedFolderNotifier,
) : ViewModel() {

    val currentUser = userDataStore.user
    val serverAddress = userDataStore.serverAddress

    var onClearedCallback: (() -> Unit)? = null

    val photoListState = MutableStateFlow(LazyGridState())

    private val _source = MutableStateFlow<FolderNav.Source?>(null)

    val networkFolder = _source.flatMapLatest { source ->
        if (source is FolderNav.Source.Network) {
            foldersRepository.getFolderFlow(source.folderId)
        } else {
            flowOf(null)
        }
    }

    @Suppress("UNCHECKED_CAST")
    val photosPager = _source
        .flatMapLatest { source ->
            when (source) {
                is FolderNav.Source.Network -> Pager(PAGING_CONFIG) {
                    foldersRepository.networkPhotosFromFolderPaged(source.folderId)
                }.flow

                is FolderNav.Source.Local -> Pager(PAGING_CONFIG) {
                    foldersRepository.localPhotosFromFolderPaged(source.name)
                }.flow

                is FolderNav.Source.Favorites -> Pager(PAGING_CONFIG) {
                    photosRepository.getFavoritePhotosPaged()
                }.flow

                null -> emptyFlow()
            } as Flow<PagingData<Photo>>
        }
        .cachedIn(viewModelScope)

    private val _timelineLayout = MutableStateFlow(TimelineLayout.EMPTY)
    val timelineLayout: StateFlow<TimelineLayout> = _timelineLayout.asStateFlow()

    init {
        viewModelScope.launch {
            _source.flatMapLatest { source ->
                when (source) {
                    is FolderNav.Source.Network -> foldersRepository.networkMonthSummariesForFolder(
                        source.folderId
                    )

                    is FolderNav.Source.Local -> foldersRepository.localMonthSummariesForFolder(
                        source.name
                    )

                    is FolderNav.Source.Favorites -> photosRepository.getFavoriteMonthSummaries()
                    null -> flowOf(emptyList())
                }
            }
                .map { summaries -> TimelineLayout.build(summaries) }
                .flowOn(Dispatchers.Default)
                .collect { _timelineLayout.value = it }
        }
    }

    fun setSource(source: FolderNav.Source, photoCount: Int = 0) {
        if (_source.value != source) {
            if (source is FolderNav.Source.Network) {
                viewModelScope.launch { sharedFolderNotifier.dismiss(source.folderId) }
            }
            photoListState.value = LazyGridState()
            _timelineLayout.value = TimelineLayout.provisional(photoCount)
            _source.value = source
        }
    }

    fun isLocalFolderBackupUp(folderName: String): Flow<Boolean> =
        foldersRepository.getBackupFolders()
            .map { it.firstOrNull { folder -> folder == folderName } != null }

    fun backupLocalFolder(folder: String, add: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (add) {
                foldersRepository.addBackupFolder(folder)
            } else {
                foldersRepository.removeBackupFolder(folder)
                photoUploadRepository.removeFromQueueByFolder(folder)
            }
        }
    }

    private val _sharingRefreshTrigger = MutableStateFlow(0)

    val folderShares: Flow<SharedFolderAccess> =
        combine(_source, _sharingRefreshTrigger) { source, _ -> source }
            .flatMapLatest { source ->
                if (source is FolderNav.Source.Network) {
                    flow { emit(sharingRepository.getFolderShares(source.folderId)) }
                } else {
                    flowOf(SharedFolderAccess.EMPTY)
                }
            }
            .flowOn(Dispatchers.IO)

    fun addMemberToFolder(folderId: Long, userId: String, expiresAt: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = sharingRepository.createUserShare(
                folderId = folderId,
                granteeId = userId,
                expiresAt = expiresAt,
            )
            if (result != null) {
                _sharingRefreshTrigger.update { it + 1 }
                snackbarManager.showMessage(R.string.status_member_added, UiMessageType.Success)
            } else {
                snackbarManager.showMessage(R.string.error_member_add_failed, UiMessageType.Error)
            }
        }
    }

    fun createLink(folderId: Long, canUpload: Boolean, expiresAt: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = sharingRepository.createLinkShare(
                folderId = folderId,
                canUpload = canUpload,
                expiresAt = expiresAt,
            )
            if (result != null) {
                _sharingRefreshTrigger.update { it + 1 }
                snackbarManager.showMessage(R.string.status_link_created, UiMessageType.Success)
            } else {
                snackbarManager.showMessage(R.string.error_link_create_failed, UiMessageType.Error)
            }
        }
    }

    fun updateMemberFolderPermissions(shareId: Long, canUpload: Boolean, canDelete: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = sharingRepository.updateShare(
                shareId = shareId,
                canUpload = canUpload,
                canDelete = canDelete
            )
            if (result != null) {
                _sharingRefreshTrigger.update { it + 1 }
                snackbarManager.showMessage(
                    R.string.status_permissions_updated,
                    UiMessageType.Success
                )
            } else {
                snackbarManager.showMessage(
                    R.string.error_permissions_update_failed,
                    UiMessageType.Error
                )
            }
        }
    }

    fun removeMemberFromFolder(shareId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = sharingRepository.revokeShare(shareId = shareId)
            if (result) {
                _sharingRefreshTrigger.update { it + 1 }
                snackbarManager.showMessage(R.string.status_member_removed, UiMessageType.Success)
            } else {
                snackbarManager.showMessage(
                    R.string.error_member_remove_failed,
                    UiMessageType.Error
                )
            }
        }
    }

    fun renameFolder(folderId: Long, newName: String, isPublic: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = foldersRepository.renameFolder(folderId, newName, isPublic)
            if (result) {
                snackbarManager.showMessage(R.string.status_folder_renamed, UiMessageType.Success)
            } else {
                snackbarManager.showMessage(
                    R.string.error_folder_rename_failed,
                    UiMessageType.Error
                )
            }
        }
    }

    override fun onCleared() {
        onClearedCallback?.invoke()
    }
}
