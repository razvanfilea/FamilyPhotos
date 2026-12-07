package net.theluckycoder.familyphotos.domain

import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.theluckycoder.familyphotos.core.data.repository.MediaStoreRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import javax.inject.Inject

@ViewModelScoped
class DownloadPhotosUseCase @Inject constructor(
    private val photosRepository: PhotosRepository,
    private val mediaStoreRepository: MediaStoreRepository,
) {
    private val mutex = Mutex()

    /** Returns how many of [photoIds] failed. */
    suspend operator fun invoke(photoIds: LongArray, onPhotoDone: (Long) -> Unit): Int =
        mutex.withLock {
            photoIds.count { photoId ->
                val downloaded = download(photoId)
                onPhotoDone(photoId)
                !downloaded
            }
        }

    private suspend fun download(photoId: Long): Boolean {
        val photo = photosRepository.getNetworkPhoto(photoId) ?: return false
        return photosRepository.getLocalPhotoFromNetwork(photo.id) != null
                || mediaStoreRepository.saveNetworkPhotoToStorage(photo) != null
    }
}
