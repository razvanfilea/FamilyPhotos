package net.theluckycoder.familyphotos.core.data.repository

import android.util.Log
import dagger.Lazy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import net.theluckycoder.familyphotos.core.data.domain.DuplicateGroups
import net.theluckycoder.familyphotos.core.data.domain.MemoriesBuilder
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.local.db.FavoritePhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkPhotosDao
import net.theluckycoder.familyphotos.core.data.model.Memory
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.model.PhotoMetadata
import net.theluckycoder.familyphotos.core.data.model.PhotoType
import net.theluckycoder.familyphotos.core.data.model.mostMemorable
import net.theluckycoder.familyphotos.core.data.model.network.UpdateFavoritesRequest
import net.theluckycoder.familyphotos.core.data.model.network.UpdatePhotosDateRequest
import net.theluckycoder.familyphotos.core.data.model.network.toEntity
import net.theluckycoder.familyphotos.core.data.model.upload.UploadChoice
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
class PhotosRepository @Inject internal constructor(
    private val localPhotosDao: LocalPhotosDao,
    private val networkPhotosDao: NetworkPhotosDao,
    private val favoritePhotosDao: FavoritePhotosDao,
    private val userDataStore: UserDataStore,
    private val photosService: Lazy<PhotosService>,
    private val foldersRepository: FoldersRepository,
) {
    private val currentUserId: String get() = userDataStore.user.value?.userId ?: ""

    fun getLocalPhoto(photoId: Long) = localPhotosDao.findById(photoId)

    fun getLocalPhotoFlow(photoId: Long) = localPhotosDao.findByIdFlow(photoId)

    suspend fun getNetworkPhoto(photoId: Long) = networkPhotosDao.findById(photoId)

    fun getNetworkPhotoFlow(photoId: Long) = networkPhotosDao.findByIdFlow(photoId)

    suspend fun getLocalPhotoFromNetwork(networkPhotoId: Long) =
        localPhotosDao.findByNetworkId(networkPhotoId)

    fun hasLocalCopy(networkPhotoId: Long) = localPhotosDao.hasLocalCopy(networkPhotoId)

    /** The memories worth showing, re-computed at midnight: memories are relative to today. */
    fun getMemories(photoType: PhotoType): Flow<List<Memory>> =
        todayFlow().flatMapLatest { today ->
            memoriesFlow(photoType, currentUserId, today).map { it.mostMemorable() }
        }

    /** All of today's memories, including those [getMemories] leaves out (see [mostMemorable]). */
    suspend fun getMemoriesNow(photoType: PhotoType): List<Memory> {
        val userId = userDataStore.getUser()?.userId ?: return emptyList()
        return memoriesFlow(photoType, userId, LocalDate.now()).first()
    }

    private fun memoriesFlow(
        photoType: PhotoType,
        userId: String,
        today: LocalDate
    ): Flow<List<Memory>> {
        val zone = ZoneId.systemDefault()
        // A few days of slack on both ends: MemoriesBuilder does the exact matching
        val minTime = today.minusYears(MemoriesBuilder.MAX_YEARS_AGO.toLong()).minusDays(7)
            .atStartOfDay(zone).toEpochSecond()
        val maxTime = today.minusYears(MemoriesBuilder.MIN_YEARS_AGO.toLong()).plusDays(7)
            .atStartOfDay(zone).toEpochSecond()

        // The same "today" for the query and the matching, even if the query re-runs after midnight
        return networkPhotosDao
            .getMemoryCandidates(photoType, userId, today.dayOfYear, minTime, maxTime)
            .map { candidates -> MemoriesBuilder.build(candidates, today, zone) }
    }

    private fun todayFlow(): Flow<LocalDate> = flow {
        while (true) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            emit(today)
            val untilMidnight =
                Duration.between(ZonedDateTime.now(zone), today.plusDays(1).atStartOfDay(zone))
            delay(untilMidnight.toMillis().coerceAtLeast(1_000L))
        }
    }.distinctUntilChanged()

    suspend fun removeNetworkReference(photo: NetworkPhoto) {
        getLocalPhotoFromNetwork(photo.id)?.let { localPhoto ->
            localPhotosDao.insertOrReplace(localPhoto.copy(networkPhotoId = 0L))
        }
    }

    fun getAllPhotosPaged(photoType: PhotoType) =
        networkPhotosDao.getPhotosPaged(photoType, currentUserId)

    fun getFavoritePhotosPaged() = favoritePhotosDao.getFavoritePhotosPaged()

    suspend fun getFavoritePhotos() = favoritePhotosDao.getFavoritePhotos()

    /** Without the trashed or missing ones, in no particular order. */
    suspend fun getNetworkPhotoThumbnails(photoIds: List<Long>) =
        photoIds.chunked(MAX_QUERY_IDS).flatMap { networkPhotosDao.getThumbnails(it) }

    /** Without the missing ones, in no particular order. */
    suspend fun getLocalPhotos(photoIds: List<Long>) =
        photoIds.chunked(MAX_QUERY_IDS).flatMap { localPhotosDao.findByIds(it) }

    fun getFavoriteMonthSummaries() = favoritePhotosDao.getMonthSummaries()

    fun isNetworkPhotoFavorite(photoId: Long) = favoritePhotosDao.isFavorite(photoId)

    fun getTrashedPhotos() = networkPhotosDao.getTrashedPhotos()

    fun getMonthSummaries(photoType: PhotoType) =
        networkPhotosDao.getMonthSummaries(photoType, currentUserId)

    fun getLargePhotos(minSizeBytes: Long = 52_428_800L) =
        networkPhotosDao.getLargePhotos(minSizeBytes)

    suspend fun trashNetworkPhoto(photoIds: LongArray, trash: Boolean): Boolean {
        val service = photosService.get()
        val response =
            if (trash) service.trashPhotos(photoIds.toList()) else service.restorePhotos(photoIds.toList())
        val successful = response.isSuccessful

        if (successful) {
            Log.d(TAG, "Trashed photo ($trash): ${photoIds.contentToString()}")
            networkPhotosDao.insert(response.body()!!.map { it.toEntity() })
        } else {
            Log.e(
                TAG,
                "Failed to trash photo ($trash): ${photoIds.contentToString()}, code=${response.code()}, error=${
                    response.errorBody()?.string()
                }"
            )
        }

        return successful
    }

    suspend fun deleteNetworkPhoto(photoId: Long): Boolean {
        val response = photosService.get().deletePhoto(photoId)
        val successful = response.isSuccessful

        if (successful) {
            Log.d(TAG, "Deleting photo $photoId")
            networkPhotosDao.delete(photoId)
        }

        return successful
    }

    suspend fun getPhotoMetadata(photo: NetworkPhoto): PhotoMetadata? =
        photosService.get().getPhotoMetadata(photo.id).body()

    /** @return how many photos the server moved (it skips those it can't move), or null if the request failed */
    suspend fun movePhotos(photos: List<NetworkPhoto>, uploadChoice: UploadChoice): Int? {
        val targetFolderId =
            foldersRepository.resolveUploadChoiceToFolderId(uploadChoice).getOrElse { return null }

        val response = photosService.get().movePhotos(
            makePublic = uploadChoice.isPublic,
            targetFolderId = targetFolderId,
            photoId = photos.map { it.id },
        )

        val changedPhotos = response.body()
        if (!response.isSuccessful || changedPhotos == null) {
            Log.e(TAG, "Failed to move photos: ${response.errorBody()?.string()}")
            return null
        }

        networkPhotosDao.insert(changedPhotos.map { it.toEntity() })
        return changedPhotos.size
    }

    suspend fun updatePhotosDate(photoIds: List<Long>, epochSeconds: Long): Int? {
        val response = try {
            photosService.get().updatePhotosDate(UpdatePhotosDateRequest(photoIds, epochSeconds))
        } catch (e: IOException) {
            Log.e(TAG, "Failed to change the date", e)
            return null
        }
        val changedPhotos = response.body()
        if (!response.isSuccessful || changedPhotos == null) {
            Log.e(
                TAG,
                "Failed to change the date: code=${response.code()}, error=${
                    response.errorBody()?.string()
                }"
            )
            return null
        }

        networkPhotosDao.insert(changedPhotos.map { it.toEntity() })
        return changedPhotos.size
    }

    /** @return how many photos were updated: the server skips those the user can't see */
    suspend fun updateFavorites(photoIds: List<Long>, favorite: Boolean): Int {
        var updatedCount = 0
        for (ids in photoIds.chunked(MAX_QUERY_IDS)) {
            val response = try {
                photosService.get().updateFavorites(UpdateFavoritesRequest(ids, favorite))
            } catch (e: IOException) {
                Log.e(TAG, "Failed to update the favorites", e)
                break
            }
            val updatedIds = response.body()
            if (!response.isSuccessful || updatedIds == null) {
                Log.e(
                    TAG,
                    "Failed to update the favorites: code=${response.code()}, error=${
                        response.errorBody()?.string()
                    }"
                )
                break
            }

            if (favorite)
                favoritePhotosDao.insertExisting(updatedIds)
            else
                favoritePhotosDao.deleteAll(updatedIds)
            updatedCount += updatedIds.size
        }
        return updatedCount
    }

    suspend fun getDuplicates(): List<List<NetworkPhoto>>? {
        val list = photosService.get().getDuplicates().body() ?: return null
        return DuplicateGroups.sanitize(
            list.map { ids -> ids.map { id -> networkPhotosDao.findById(id) } }
        )
    }

    private companion object {
        const val TAG = "PhotosRepository"
    }
}

/** Under SQLite's limit of variables in a query (999 before 3.32). */
private const val MAX_QUERY_IDS = 900
