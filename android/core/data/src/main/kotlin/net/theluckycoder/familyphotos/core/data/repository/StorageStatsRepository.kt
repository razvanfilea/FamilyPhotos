package net.theluckycoder.familyphotos.core.data.repository

import android.util.Log
import dagger.Lazy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.theluckycoder.familyphotos.core.data.model.utilities.CachedStorageStatistics
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageStatsRepository @Inject internal constructor(
    private val photosService: Lazy<PhotosService>,
) {
    private val _storageStatistics = MutableStateFlow<CachedStorageStatistics?>(null)
    val storageStatistics: StateFlow<CachedStorageStatistics?> = _storageStatistics.asStateFlow()

    suspend fun refreshStorageStatistics(): Boolean {
        val response = try {
            photosService.get().getStorageStatistics()
        } catch (e: IOException) {
            Log.w(TAG, "Failed to get the storage statistics", e)
            return false
        }
        val stats = response.body()
        if (!response.isSuccessful || stats == null) {
            Log.w(TAG, "Failed to get the storage statistics: code=${response.code()}")
            return false
        }
        _storageStatistics.value = CachedStorageStatistics(stats, System.currentTimeMillis())
        return true
    }

    fun clearStorageStatistics() {
        _storageStatistics.value = null
    }

    private companion object {
        const val TAG = "StorageStatsRepository"
    }
}
