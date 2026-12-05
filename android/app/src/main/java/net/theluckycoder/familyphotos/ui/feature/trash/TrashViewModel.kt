package net.theluckycoder.familyphotos.ui.feature.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.data.repository.ServerRepository
import net.theluckycoder.familyphotos.ui.common.message.SnackbarManager
import net.theluckycoder.familyphotos.ui.common.message.UiMessageType
import javax.inject.Inject

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val photosRepository: PhotosRepository,
    private val serverRepository: ServerRepository,
    private val snackbarManager: SnackbarManager,
) : ViewModel() {

    val trashedPhotos = photosRepository.getTrashedPhotos()

    suspend fun deleteNetworkPhotos(photoIds: LongArray): Boolean {
        val success = withContext(Dispatchers.IO) {
            photoIds.map { photoId ->
                async {
                    val networkPhoto = photosRepository.getNetworkPhoto(photoId)
                    if (networkPhoto != null && serverRepository.deleteNetworkPhoto(photoId)) {
                        photosRepository.removeNetworkReference(networkPhoto)
                        true
                    } else {
                        false
                    }
                }
            }.awaitAll().all { it }
        }
        if (success) {
            snackbarManager.showPluralMessage(R.plurals.status_photos_deleted, photoIds.size)
        } else {
            snackbarManager.showMessage(R.string.error_delete_failed, UiMessageType.Error)
        }
        return success
    }

    suspend fun getNetworkPhotos(photoIds: LongArray): List<NetworkPhoto> {
        return withContext(Dispatchers.IO) {
            photoIds.map { photosRepository.getNetworkPhoto(it) }.filterNotNull()
        }
    }

    fun restorePhotos(photoIds: LongArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = serverRepository.trashNetworkPhoto(photoIds, false)
            if (result) {
                snackbarManager.showPluralMessage(
                    R.plurals.status_photos_restored,
                    photoIds.size,
                    UiMessageType.Success
                )
            } else {
                snackbarManager.showMessage(R.string.error_restore_failed, UiMessageType.Error)
            }
        }
    }
}