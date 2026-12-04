package net.theluckycoder.familyphotos.domain

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.ServerRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RefreshPhotosUseCase @Inject constructor(
    private val serverRepository: ServerRepository,
    private val foldersRepository: FoldersRepository,
) {
    val isOnlineState = MutableStateFlow(true)

    // Callers (screens, workers) can overlap; two syncs at once would consume the same event delta
    private val mutex = Mutex()

    suspend operator fun invoke(
        refreshDeviceAlbums: Boolean = true,
        fullResync: Boolean = false
    ): Result =
        mutex.withLock { refresh(refreshDeviceAlbums, fullResync) }

    private suspend fun refresh(refreshDeviceAlbums: Boolean, fullResync: Boolean): Result =
        coroutineScope {
            val localPhotosJob = async(Dispatchers.IO) {
                if (refreshDeviceAlbums) foldersRepository.updatePhoneAlbums()
            }

            val foldersSynced = try {
                serverRepository.syncFolders(fullLists = fullResync)
            } catch (e: Exception) {
                Log.e("RefreshPhotosUseCase", "Failed to sync folders: ${e.message}", e)
                localPhotosJob.await()
                return@coroutineScope Result.Error(e)
            }

            var response = if (fullResync) {
                ServerRepository.DownloadResponse.FULL_DOWNLOAD_NEEDED
            } else try {
                serverRepository.downloadPartialPhotos()
            } catch (e: Exception) {
                Log.e("RefreshPhotosUseCase", "Failed to download partial photos: ${e.message}", e)
                ServerRepository.DownloadResponse.UNSUCCESSFUL
            }

            if (response == ServerRepository.DownloadResponse.NOT_LOGGED_IN) {
                localPhotosJob.await()
                return@coroutineScope Result.NotLoggedIn
            }

            if (response == ServerRepository.DownloadResponse.FULL_DOWNLOAD_NEEDED || response == ServerRepository.DownloadResponse.UNSUCCESSFUL) {
                try {
                    response = serverRepository.downloadUserPhotos()
                } catch (e: Exception) {
                    Log.e("RefreshPhotosUseCase", "Failed to download photos", e)
                    localPhotosJob.await()
                    return@coroutineScope Result.Error(e)
                }
            }

            isOnlineState.value = response == ServerRepository.DownloadResponse.SUCCESSFUL

            localPhotosJob.await()

            if (fullResync && !(foldersSynced && response == ServerRepository.DownloadResponse.SUCCESSFUL)) {
                Result.Error()
            } else {
                Result.Success
            }
        }

    sealed class Result {
        object Success : Result()
        object NotLoggedIn : Result()
        data class Error(val throwable: Throwable? = null) : Result()
    }
}