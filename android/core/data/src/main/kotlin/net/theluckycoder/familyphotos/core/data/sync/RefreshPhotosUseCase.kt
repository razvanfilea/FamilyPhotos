package net.theluckycoder.familyphotos.core.data.sync

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.SyncRepository
import net.theluckycoder.familyphotos.core.data.repository.SyncRepository.DownloadResponse
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RefreshPhotosUseCase @Inject internal constructor(
    private val syncRepository: SyncRepository,
    private val foldersRepository: FoldersRepository,
) {
    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)

    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private var activeSyncs = 0

    private val mutex = Mutex()

    suspend operator fun invoke(
        refreshDeviceAlbums: Boolean = true,
        fullResync: Boolean = false
    ): Result {
        updateActiveSyncs(+1)
        try {
            return mutex.withLock { refresh(refreshDeviceAlbums, fullResync) }
        } finally {
            updateActiveSyncs(-1)
        }
    }

    private fun updateActiveSyncs(delta: Int) = synchronized(this) {
        activeSyncs += delta
        _isRefreshing.value = activeSyncs > 0
    }

    private suspend fun refresh(refreshDeviceAlbums: Boolean, fullResync: Boolean): Result =
        coroutineScope {
            val localPhotosJob = async(Dispatchers.IO) {
                if (refreshDeviceAlbums) foldersRepository.updatePhoneAlbums()
            }

            val foldersSynced = try {
                syncRepository.syncFoldersWithChanges(fullLists = fullResync) != null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to sync folders: ${e.message}", e)
                localPhotosJob.await()
                return@coroutineScope Result.Error(e)
            }

            var response = if (fullResync) {
                DownloadResponse.FULL_DOWNLOAD_NEEDED
            } else try {
                syncRepository.downloadPartialPhotos()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to download partial photos: ${e.message}", e)
                DownloadResponse.UNSUCCESSFUL
            }

            if (response == DownloadResponse.NOT_LOGGED_IN) {
                localPhotosJob.await()
                return@coroutineScope Result.NotLoggedIn
            }

            if (response == DownloadResponse.FULL_DOWNLOAD_NEEDED || response == DownloadResponse.UNSUCCESSFUL) {
                try {
                    response = syncRepository.downloadUserPhotos()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to download photos", e)
                    localPhotosJob.await()
                    return@coroutineScope Result.Error(e)
                }
            }

            _isOnline.value = response == DownloadResponse.SUCCESSFUL

            localPhotosJob.await()

            if (fullResync && !(foldersSynced && response == DownloadResponse.SUCCESSFUL)) {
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

    private companion object {
        const val TAG = "RefreshPhotosUseCase"
    }
}
