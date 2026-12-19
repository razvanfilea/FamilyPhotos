package net.theluckycoder.familyphotos.domain

import android.net.Uri
import dagger.hilt.android.scopes.ViewModelScoped
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.data.repository.ShareCacheRepository
import javax.inject.Inject

@ViewModelScoped
class GetPhotoUrisUseCase @Inject constructor(
    private val photosRepository: PhotosRepository,
    private val shareCacheRepository: ShareCacheRepository,
) {
    suspend fun getNetworkPhotoUris(photoIds: LongArray): List<Uri> {
        return photoIds.toList().mapNotNull { photoId ->
            val photo = photosRepository.getNetworkPhoto(photoId) ?: return@mapNotNull null
            photosRepository.getLocalPhotoFromNetwork(photo.id)?.uri
                ?: shareCacheRepository.getShareUri(photo)
        }
    }

    fun getLocalPhotoUris(photoIds: LongArray): List<Uri> {
        return photoIds.toList().mapNotNull { photosRepository.getLocalPhoto(it)?.uri }
    }
}
