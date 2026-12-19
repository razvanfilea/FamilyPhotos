package net.theluckycoder.familyphotos.core.data.repository

import android.util.Log
import androidx.room.withTransaction
import dagger.Lazy
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import net.theluckycoder.familyphotos.core.data.domain.FolderSyncDelta
import net.theluckycoder.familyphotos.core.data.domain.PhotoEvent
import net.theluckycoder.familyphotos.core.data.domain.SharedFolderChangeDetector
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.local.datastore.SharedActivityStore
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.local.db.FavoritePhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkFoldersDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkPhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.PhotosDatabase
import net.theluckycoder.familyphotos.core.data.model.db.NetworkFolderEntity
import net.theluckycoder.familyphotos.core.data.model.network.PhotoEventLog
import net.theluckycoder.familyphotos.core.data.model.network.toEntity
import net.theluckycoder.familyphotos.core.data.model.sharing.SharedFolderChange
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import net.theluckycoder.familyphotos.core.data.remote.SyncService
import net.theluckycoder.familyphotos.core.data.sync.RefreshPhotosUseCase
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject

/**
 * Downloads the server state into the local DB. Not thread-safe: each delta must be read once,
 * so only [RefreshPhotosUseCase] calls it, under its mutex.
 */
internal class SyncRepository @Inject constructor(
    private val syncService: Lazy<SyncService>,
    private val photosService: Lazy<PhotosService>,
    private val networkPhotosDao: NetworkPhotosDao,
    private val networkFoldersDao: NetworkFoldersDao,
    private val favoritePhotosDao: FavoritePhotosDao,
    private val userDataStore: UserDataStore,
    private val settingsDataStore: SettingsDataStore,
    private val sharedActivityStore: SharedActivityStore,
    private val database: PhotosDatabase,
    private val appUpdateRepository: AppUpdateRepository,
) {

    enum class DownloadResponse {
        SUCCESSFUL,
        UNSUCCESSFUL,
        NOT_LOGGED_IN,
        FULL_DOWNLOAD_NEEDED
    }

    suspend fun downloadPartialPhotos(): DownloadResponse = coroutineScope {
        val currentUserId = userDataStore.getUser()?.userId
            ?: return@coroutineScope DownloadResponse.NOT_LOGGED_IN

        val lastSyncedEventLogId = networkPhotosDao.getEventLogId()
        Log.i(TAG, "Last synced event id: $lastSyncedEventLogId")

        // The server doesn't log favorite changes, so they are fetched in full on every sync
        val favoritesAsync = async {
            try {
                photosService.get().getFavorites()
            } catch (e: IOException) {
                Log.e(TAG, "Failed to get favorites", e)
                null
            }
        }

        val response = syncService.get().getEventLogsList(lastSyncedEventLogId)
        recordLatestAppVersion(response)

        if (!response.isSuccessful) {
            favoritesAsync.cancel()
            return@coroutineScope when (response.code()) {
                401 -> DownloadResponse.NOT_LOGGED_IN // UNAUTHORIZED
                409 -> DownloadResponse.FULL_DOWNLOAD_NEEDED // CONFLICT
                else -> DownloadResponse.UNSUCCESSFUL
            }
        }

        val partialPhotos = response.body()!!
        if (partialPhotos.events.isNotEmpty()) {
            // Has to be read before the events are applied to the DB
            val changes = if (lastSyncedEventLogId != 0L) {
                detectOwnFolderChanges(currentUserId, partialPhotos.events)
            } else {
                emptyList()
            }
            networkPhotosDao.updatePartialSync(
                partialPhotos.events,
                partialPhotos.eventLogId,
                currentUserId
            )
            if (changes.isNotEmpty()) sharedActivityStore.recordSync(currentUserId, changes)
        }

        Log.i(TAG, "Downloaded partial photos. EventLogId: ${partialPhotos.eventLogId}")

        // Applied after the events, which may have added the favorited photos
        favoritesAsync.await()?.let { saveFavorites(it) }

        DownloadResponse.SUCCESSFUL
    }

    private suspend fun saveFavorites(response: Response<List<Long>>) {
        val favorites = response.body()
        if (response.isSuccessful && favorites != null) {
            favoritePhotosDao.replaceAll(favorites)
        } else {
            Log.e(TAG, "Failed to get favorites ${response.errorBody()?.string()}")
        }
    }

    private suspend fun detectOwnFolderChanges(
        currentUserId: String,
        events: Collection<PhotoEventLog>,
    ): List<SharedFolderChange> {
        if (!settingsDataStore.notifySharedFolders.first()) return emptyList()
        // Before the first folder sync of this user every photo would look new
        if (sharedActivityStore.isFirstSync(currentUserId)) return emptyList()

        val ownFolderIds = networkFoldersDao.getOwnedFolderIds(currentUserId).toSet()
        if (ownFolderIds.isEmpty()) return emptyList()

        val photoEvents = events.map { event ->
            val photo = event.decodePhoto()
            PhotoEvent(
                event.photoId,
                present = photo != null && photo.trashedOn == null,
                folderId = photo?.folderId
            )
        }
        val candidates = photoEvents.filter { it.present && it.folderId in ownFolderIds }
            .map { it.photoId }.distinct()
        if (candidates.isEmpty()) return emptyList()

        val alreadyKnown = candidates.chunked(500)
            .flatMap { networkPhotosDao.getExistingPhotoIds(it) }
            .toSet()

        return SharedFolderChangeDetector.detectInOwnFolders(
            currentUserId,
            ownFolderIds,
            alreadyKnown,
            photoEvents
        )
    }

    private fun recordLatestAppVersion(response: Response<*>) {
        response.headers()[LATEST_APP_VERSION_HEADER]?.toIntOrNull()
            ?.let { appUpdateRepository.setLatestVersion(it) }
    }

    suspend fun downloadUserPhotos(): DownloadResponse = coroutineScope {
        val userId = userDataStore.getUser()?.userId
            ?: return@coroutineScope DownloadResponse.NOT_LOGGED_IN

        val service = syncService.get()
        val photosAsync = async { service.getFullPhotosList() }

        val favoritePhotosResponse = photosService.get().getFavorites()

        val photosResponse = photosAsync.await()
        recordLatestAppVersion(photosResponse)

        if (photosResponse.isSuccessful) {
            val fullPhotos = photosResponse.body()!!

            if (fullPhotos.photos.isNotEmpty()) {
                networkPhotosDao.updateFullSync(
                    fullPhotos.photos.map { it.toEntity() },
                    fullPhotos.eventLogId,
                    userId
                )
                Log.i(TAG, "Downloaded all user photos. EventLogId: ${fullPhotos.eventLogId}")

                saveFavorites(favoritePhotosResponse)

                return@coroutineScope DownloadResponse.SUCCESSFUL
            }
        }

        photosResponse.errorBody()
            ?.let { Log.e(TAG, "Failed to get photos ${it.string()}") }

        DownloadResponse.UNSUCCESSFUL
    }

    /**
     * Syncs the shared folders and reports what changed for the user (for notifications).
     * The changes are also recorded in [SharedActivityStore], because this sync is run by several
     * callers and only the first one to run sees the server-side delta.
     *
     * @return null if the sync failed
     */
    suspend fun syncFoldersWithChanges(fullLists: Boolean = false): List<SharedFolderChange>? {
        val currentUserId = userDataStore.getUser()?.userId ?: return null

        val localCursors = networkFoldersDao.getSharedFolderCursors(currentUserId)
        val requestBody =
            localCursors.associate { it.id to if (fullLists) 0L else it.latestEventId }
        val isFirstSync = sharedActivityStore.isFirstSync(currentUserId)

        val response = syncService.get().syncFolders(requestBody)
        if (!response.isSuccessful) {
            Log.e(TAG, "Folder sync failed: ${response.code()}")
            return null
        }

        val responseFolders = response.body()!!

        // Has to be read before the events are applied to the DB
        val deltas = responseFolders.map { folder ->
            FolderSyncDelta(
                id = folder.id,
                ownerId = folder.ownerId,
                isFullList = folder.photos != null,
                events = folder.events.orEmpty().map { event ->
                    val photo = event.decodePhoto()
                    PhotoEvent(event.photoId, present = photo != null && photo.trashedOn == null)
                },
            )
        }
        val photoIdsAlreadyInFolder = deltas
            .filter { it.id in requestBody && it.events.any { e -> e.present } }
            .associate { it.id to networkPhotosDao.getPhotoIdsInFolder(it.id).toSet() }
        val changes = if (settingsDataStore.notifySharedFolders.first()) {
            SharedFolderChangeDetector.detect(
                currentUserId = currentUserId,
                isFirstSync = isFirstSync,
                knownFolderIds = requestBody.keys,
                photoIdsAlreadyInFolder = photoIdsAlreadyInFolder,
                folders = deltas,
            )
        } else {
            emptyList()
        }

        // Events and cursors change together: if this fails midway the next sync must see the same delta
        database.withTransaction {
            val responseFolderIds = responseFolders.map { it.id }.toSet()
            val localSharedFolderIds = localCursors.map { it.id }.toSet()
            for (folderId in (localSharedFolderIds - responseFolderIds)) {
                networkPhotosDao.deletePhotosByFolderId(folderId)
            }

            networkPhotosDao.applySharedFolderSync(responseFolders)

            val existingCursors = localCursors.associate { it.id to it.latestEventId }
            val folderEntities = responseFolders.map { folder ->
                NetworkFolderEntity(
                    id = folder.id,
                    ownerId = folder.ownerId,
                    name = folder.name,
                    latestEventId = folder.latestEventId ?: existingCursors[folder.id] ?: 0L,
                    createdAt = 0L,
                )
            }
            networkFoldersDao.replaceAll(folderEntities)
        }

        sharedActivityStore.recordSync(currentUserId, changes)

        return changes
    }

    private companion object {
        const val TAG = "SyncRepository"
        const val LATEST_APP_VERSION_HEADER = "X-App-Latest-Version"
    }
}
