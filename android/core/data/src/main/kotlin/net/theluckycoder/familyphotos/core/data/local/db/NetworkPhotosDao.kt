package net.theluckycoder.familyphotos.core.data.local.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.model.NetworkPhotoThumbnail
import net.theluckycoder.familyphotos.core.data.model.PhotoType
import net.theluckycoder.familyphotos.core.data.model.db.MemoryCandidate
import net.theluckycoder.familyphotos.core.data.model.db.MonthSummary
import net.theluckycoder.familyphotos.core.data.model.network.FolderSyncDto
import net.theluckycoder.familyphotos.core.data.model.network.PhotoEventLog
import net.theluckycoder.familyphotos.core.data.model.network.toEntity

/** Shared by the folder grid and the folder slideshow, which must show the same photos in the same order. */
private const val FOLDER_PHOTOS_QUERY =
    """SELECT id, timeCreated, thumbHash, name FROM network_photo
    WHERE network_photo.folderId = :folderId
    AND trashedOn IS NULL
    ORDER BY network_photo.timeCreated DESC"""

internal const val PHOTO_TYPE_FILTER = """CASE
    WHEN :photoType = 1 THEN (userId = :currentUserId)
    WHEN :photoType = 2 THEN (userId IS NULL)
    WHEN :photoType = 3 THEN (userId <> :currentUserId)
    ELSE 1
END"""

private const val MONTH_SUMMARY_COLUMNS =
    "MAX(timeCreated) AS timeCreated, id AS coverPhotoId, COUNT(*) AS photoCount"

private const val GROUP_BY_MONTH =
    """GROUP BY strftime('%Y-%m', datetime(timeCreated, 'unixepoch', 'localtime'))
    ORDER BY timeCreated DESC"""

private const val SEARCH_WHERE = """p.trashedOn IS NULL
    AND (:text IS NULL
        OR p.name GLOB :text
        OR p.folderId IN (SELECT id FROM network_folder WHERE name GLOB :text))
    AND (:year IS NULL
        OR CAST(strftime('%Y', p.timeCreated, 'unixepoch', 'localtime') AS INTEGER) = :year
        OR p.name GLOB :yearText
        OR p.folderId IN (SELECT id FROM network_folder WHERE name GLOB :yearText))
    AND (:month IS NULL
        OR CAST(strftime('%m', p.timeCreated, 'unixepoch', 'localtime') AS INTEGER) = :month
        OR p.name GLOB :monthText
        OR p.folderId IN (SELECT id FROM network_folder WHERE name GLOB :monthText))
    AND (:videosOnly = 0
        -- RTRIM strips the name back to its last dot, leaving the extension
        OR LOWER(SUBSTR(p.name, LENGTH(RTRIM(p.name, REPLACE(p.name, '.', ''))) + 1)) IN (:videoExtensions))
    AND (:favoritesOnly = 0 OR EXISTS(SELECT 1 FROM favorite_network_photo f WHERE f.photoId = p.id))
    AND $PHOTO_TYPE_FILTER"""

private const val SEARCH_ORDER =
    """ORDER BY CASE WHEN :recentlyAdded THEN p.id ELSE p.timeCreated END DESC
    LIMIT :limit"""

@Dao
internal interface NetworkPhotosDao {

    @Query("SELECT * FROM network_photo WHERE id = :photoId")
    suspend fun findById(photoId: Long): NetworkPhoto?

    @Query("SELECT * FROM network_photo WHERE id = :photoId")
    fun findByIdFlow(photoId: Long): Flow<NetworkPhoto?>

    @Query(
        """SELECT id, timeCreated, thumbHash, name FROM network_photo
            WHERE $PHOTO_TYPE_FILTER
            AND trashedOn IS NULL
            ORDER BY network_photo.timeCreated DESC"""
    )
    fun getPhotosPaged(
        photoType: PhotoType,
        currentUserId: String
    ): PagingSource<Int, NetworkPhotoThumbnail>

    @Query(FOLDER_PHOTOS_QUERY)
    fun getFolderPhotos(folderId: Long): PagingSource<Int, NetworkPhotoThumbnail>

    @Query(FOLDER_PHOTOS_QUERY)
    suspend fun getAllFolderPhotos(folderId: Long): List<NetworkPhotoThumbnail>

    @Query("SELECT id, timeCreated, thumbHash, name FROM network_photo WHERE id IN (:photoIds) AND trashedOn IS NULL")
    suspend fun getThumbnails(photoIds: List<Long>): List<NetworkPhotoThumbnail>


    /**
     * Coarse filter for memories: photos taken between [minTime] and [maxTime] whose day of the
     * year is near [todayDayOfYear]'s. `MemoriesBuilder` does the exact matching (leap years, New Year).
     */
    @Query(
        """SELECT p.id, p.timeCreated, p.thumbHash, p.name, p.fileSize,
              EXISTS(SELECT 1 FROM favorite_network_photo f WHERE f.photoId = p.id) AS isFavorite
        FROM network_photo p
        WHERE $PHOTO_TYPE_FILTER
        AND p.trashedOn IS NULL
        AND p.timeCreated BETWEEN :minTime AND :maxTime
        AND MIN(
            ABS(:todayDayOfYear - CAST(strftime('%j', p.timeCreated, 'unixepoch', 'localtime') AS INTEGER)),
            366 - ABS(:todayDayOfYear - CAST(strftime('%j', p.timeCreated, 'unixepoch', 'localtime') AS INTEGER))
        ) <= 5"""
    )
    fun getMemoryCandidates(
        photoType: PhotoType,
        currentUserId: String,
        todayDayOfYear: Int,
        minTime: Long,
        maxTime: Long,
    ): Flow<List<MemoryCandidate>>

    @Query(
        """
        SELECT $MONTH_SUMMARY_COLUMNS
        FROM network_photo
        WHERE trashedOn IS NULL
        AND $PHOTO_TYPE_FILTER
        $GROUP_BY_MONTH
        """
    )
    fun getMonthSummaries(photoType: PhotoType, currentUserId: String): Flow<List<MonthSummary>>

    @Query(
        """
        SELECT $MONTH_SUMMARY_COLUMNS
        FROM network_photo
        WHERE folderId = :folderId
        AND trashedOn IS NULL
        $GROUP_BY_MONTH
        """
    )
    fun getMonthSummariesForFolder(folderId: Long): Flow<List<MonthSummary>>

    @Query(
        """SELECT p.id, p.timeCreated, p.thumbHash, p.name FROM network_photo p
        WHERE $SEARCH_WHERE
        $SEARCH_ORDER"""
    )
    fun searchPhotosPaged(
        text: String?,
        year: Int?,
        yearText: String?,
        month: Int?,
        monthText: String?,
        videosOnly: Boolean,
        favoritesOnly: Boolean,
        photoType: PhotoType,
        currentUserId: String,
        videoExtensions: Set<String>,
        recentlyAdded: Boolean,
        limit: Int,
    ): PagingSource<Int, NetworkPhotoThumbnail>

    @Query(
        """SELECT COUNT(*) FROM (SELECT p.id FROM network_photo p
        WHERE $SEARCH_WHERE
        $SEARCH_ORDER)"""
    )
    fun searchCount(
        text: String?,
        year: Int?,
        yearText: String?,
        month: Int?,
        monthText: String?,
        videosOnly: Boolean,
        favoritesOnly: Boolean,
        photoType: PhotoType,
        currentUserId: String,
        videoExtensions: Set<String>,
        recentlyAdded: Boolean,
        limit: Int,
    ): Flow<Int>

    @Query(
        """SELECT $MONTH_SUMMARY_COLUMNS
        FROM network_photo p
        WHERE $SEARCH_WHERE
        $GROUP_BY_MONTH"""
    )
    fun searchMonthSummaries(
        text: String?,
        year: Int?,
        yearText: String?,
        month: Int?,
        monthText: String?,
        videosOnly: Boolean,
        favoritesOnly: Boolean,
        photoType: PhotoType,
        currentUserId: String,
        videoExtensions: Set<String>,
    ): Flow<List<MonthSummary>>

    /** The folders whose name has all the words of the query, and that have photos in its results. */
    @Query(
        """SELECT DISTINCT folderId FROM (SELECT p.folderId FROM network_photo p
        WHERE $SEARCH_WHERE
        $SEARCH_ORDER)
        WHERE folderId IN (SELECT id FROM network_folder
            WHERE (:text IS NULL OR name GLOB :text)
            AND (:year IS NULL OR name GLOB :yearText)
            AND (:month IS NULL OR name GLOB :monthText))"""
    )
    fun searchFolderIds(
        text: String?,
        year: Int?,
        yearText: String?,
        month: Int?,
        monthText: String?,
        videosOnly: Boolean,
        favoritesOnly: Boolean,
        photoType: PhotoType,
        currentUserId: String,
        videoExtensions: Set<String>,
        recentlyAdded: Boolean,
        limit: Int,
    ): Flow<List<Long>>

    @Query(
        """SELECT DISTINCT CAST(strftime('%Y', timeCreated, 'unixepoch', 'localtime') AS INTEGER) AS year
        FROM network_photo
        WHERE trashedOn IS NULL
        ORDER BY year DESC"""
    )
    fun getYears(): Flow<List<Int>>

    @Query("SELECT * FROM network_photo WHERE trashedOn IS NOT NULL ORDER BY trashedOn ASC")
    fun getTrashedPhotos(): Flow<List<NetworkPhoto>>

    @Query(
        """
        SELECT * FROM network_photo
        WHERE trashedOn IS NULL AND fileSize > :minSizeBytes
        ORDER BY fileSize DESC
        """
    )
    fun getLargePhotos(minSizeBytes: Long): Flow<List<NetworkPhoto>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(photo: NetworkPhoto)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(list: Collection<NetworkPhoto>)

    @Query("DELETE FROM network_photo WHERE id = :photoId")
    suspend fun delete(photoId: Long)

    @Query("SELECT eventLogId FROM server_state LIMIT 1")
    suspend fun getEventLogId(): Long

    @Query("UPDATE server_state SET eventLogId = :eventLogId WHERE id = 0")
    suspend fun updateEventLogId(eventLogId: Long)

    @Query("DELETE FROM network_photo WHERE id = :photoId AND (userId = :userId OR userId IS NULL)")
    suspend fun deleteOwnOrPublic(photoId: Long, userId: String)

    @Query("DELETE FROM network_photo WHERE id = :photoId AND folderId = :folderId")
    suspend fun deleteFromFolder(photoId: Long, folderId: Long)

    @Transaction
    suspend fun updatePartialSync(
        events: Collection<PhotoEventLog>,
        eventLogId: Long,
        userId: String
    ) {
        for (event in events.associateBy { it.photoId }.values) {
            val photo = event.decodePhoto()
            if (photo != null) {
                insert(photo)
            } else {
                deleteOwnOrPublic(event.photoId, userId)
            }
        }

        updateEventLogId(eventLogId)
    }

    @Transaction
    suspend fun updateFullSync(
        list: Collection<NetworkPhoto>,
        eventLogId: Long,
        userId: String,
    ) {
        deletePersonalAndPublicPhotos(userId)
        insert(list)
        updateEventLogId(eventLogId)
    }

    @Query("DELETE FROM network_photo WHERE userId = :userId OR userId IS NULL")
    suspend fun deletePersonalAndPublicPhotos(userId: String)

    @Query("DELETE FROM network_photo WHERE folderId = :folderId")
    suspend fun deletePhotosByFolderId(folderId: Long)

    @Query("SELECT id FROM network_photo WHERE folderId = :folderId")
    suspend fun getPhotoIdsInFolder(folderId: Long): List<Long>

    @Query("SELECT id FROM network_photo WHERE id IN (:photoIds)")
    suspend fun getExistingPhotoIds(photoIds: List<Long>): List<Long>

    @Transaction
    suspend fun applySharedFolderSync(folders: List<FolderSyncDto>) {
        val latestEvents = folders.associate { folder ->
            folder.id to folder.events.orEmpty()
                .associateBy { it.photoId }.values.map { it.photoId to it.decodePhoto() }
        }
        for (folder in folders) {
            if (folder.photos != null) deletePhotosByFolderId(folder.id)
            for ((photoId, photo) in latestEvents.getValue(folder.id)) {
                if (photo == null) deleteFromFolder(photoId, folder.id)
            }
        }
        for (folder in folders) {
            folder.photos?.let { photos -> insert(photos.map { it.toEntity() }) }
            insert(latestEvents.getValue(folder.id).mapNotNull { it.second })
        }
    }
}
