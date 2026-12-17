package net.theluckycoder.familyphotos.ui

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.repository.LoginRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.ui.message.SnackbarManager
import net.theluckycoder.familyphotos.core.ui.message.UiMessageType
import net.theluckycoder.familyphotos.domain.DownloadPhotosUseCase
import net.theluckycoder.familyphotos.domain.GetPhotoUrisUseCase
import net.theluckycoder.familyphotos.ui.feature.home.HomeSection
import net.theluckycoder.familyphotos.ui.feature.slideshow.SlideshowSelections
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val photosRepository: PhotosRepository,
    private val getPhotoUrisUseCase: GetPhotoUrisUseCase,
    private val downloadPhotosUseCase: DownloadPhotosUseCase,
    private val loginRepository: LoginRepository,
    private val snackbarManager: SnackbarManager,
    private val slideshowSelections: SlideshowSelections,
) : ViewModel() {

    private val _localPhotosToDelete = Channel<List<LocalPhoto>>()
    val localPhotosToDelete = _localPhotosToDelete.receiveAsFlow()

    val selectedSectionState = mutableStateOf(HomeSection.Timeline)

    /** Keeps [photoIds] for a slideshow, see [SlideshowSelections]. */
    fun addSlideshowSelection(photoIds: List<Long>): Long = slideshowSelections.add(photoIds)

    val isLoggedIn = loginRepository.isLoggedIn
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    suspend fun applyBenchmarkCredentials(
        sessionCookie: String,
        username: String,
        serverAddress: String,
    ) = loginRepository.setBenchmarkCredentials(sessionCookie, username, serverAddress)

    fun getNetworkPhotosUriAsync(photoIds: LongArray) = viewModelScope.async(Dispatchers.IO) {
        getPhotoUrisUseCase.getNetworkPhotoUris(photoIds)
    }

    suspend fun getNetworkPhotos(photoIds: LongArray): List<NetworkPhoto> {
        return withContext(Dispatchers.IO) {
            photoIds.map { photosRepository.getNetworkPhoto(it) }.filterNotNull()
        }
    }

    private val _downloadingPhotoIds = MutableStateFlow(emptySet<Long>())
    val downloadingPhotoIds = _downloadingPhotoIds.asStateFlow()

    fun downloadNetworkPhotos(photoIds: LongArray) {
        val newIds = photoIds.filterNot { it in _downloadingPhotoIds.value }.toLongArray()
        if (newIds.isEmpty()) return
        _downloadingPhotoIds.update { it + newIds.toSet() }

        viewModelScope.launch(Dispatchers.IO) {
            val failed = downloadPhotosUseCase(newIds) { photoId ->
                _downloadingPhotoIds.update { it - photoId }
            }
            if (failed == 0) {
                snackbarManager.showPluralMessage(
                    R.plurals.status_photos_downloaded,
                    newIds.size,
                    UiMessageType.Success
                )
            } else {
                snackbarManager.showPluralMessage(
                    R.plurals.error_photos_download_failed,
                    failed,
                    UiMessageType.Error
                )
            }
        }
    }

    fun removeFavorites(photoIds: LongArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val failed = photoIds.count { id ->
                val photo = photosRepository.getNetworkPhoto(id)
                photo == null || !photosRepository.updateFavorite(photo, add = false)
            }
            if (failed == 0) {
                snackbarManager.showPluralMessage(
                    R.plurals.status_photos_unfavorited,
                    photoIds.size,
                    UiMessageType.Success
                )
            } else {
                snackbarManager.showPluralMessage(
                    R.plurals.error_photos_unfavorite_failed,
                    failed,
                    UiMessageType.Error
                )
            }
        }
    }

    fun getLocalPhotosUriAsync(photoIds: LongArray) = viewModelScope.async(Dispatchers.IO) {
        getPhotoUrisUseCase.getLocalPhotoUris(photoIds)
    }

    suspend fun trashNetworkPhotos(photoIds: LongArray): Boolean {
        val result = withContext(Dispatchers.IO) {
            photosRepository.trashNetworkPhoto(photoIds, true)
        }
        if (result) {
            snackbarManager.showPluralMessage(R.plurals.status_photos_trashed, photoIds.size)
        } else {
            snackbarManager.showMessage(R.string.error_trash_failed, UiMessageType.Error)
        }
        return result
    }

    fun deleteLocalPhotos(photoIds: LongArray) {
        viewModelScope.launch(Dispatchers.Default) {
            val photos = photoIds.map { photosRepository.getLocalPhoto(it) }.filterNotNull()
            _localPhotosToDelete.send(photos)
        }
    }
}
