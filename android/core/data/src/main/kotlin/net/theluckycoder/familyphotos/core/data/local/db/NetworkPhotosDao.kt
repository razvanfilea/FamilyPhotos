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
import net.theluckycoder.familyphotos.core.data.model.db.MonthSummary
import net.theluckycoder.familyphotos.core.data.model.db.MemoryCandidate
import net.theluckycoder.familyphotos.core.data.model.db.PhotoStatistics
import net.theluckycoder.familyphotos.core.data.model.network.FolderSyncDto
import net.theluckycoder.familyphotos.core.data.model.network.PhotoEventLog
import net.theluckycoder.familyphotos.core.data.model.network.toEntity

/** Shared by the folder grid and the folder slideshow, which must show the same photos in the same order. */
private const val FOLDER_PHOTOS_QUERY = """SELECT id, timeCreated, thumbHash, name FROM network_photo
    WHERE network_photo.folderId = :folderId
    AND trashedOn IS NULL
    ORDER BY network_photo.timeCreated DESC"""

@Dao
internal interface NetworkPhotosDao {

    @Query("SELECT * FROM network_photo WHERE id = :photoId")
    suspend fun findById(photoId: Long): NetworkPhoto?

    @Query("SELECT * FROM network_photo WHERE id = :photoId")
    fun findByIdFlow(photoId: Long): Flow<NetworkPhoto?>

    @Query(
        """SELECT id, timeCreated, thumbHash, name FROM network_photo
            WHERE CASE
                WHEN :photoType = 1 THEN (userId = :currentUserId)
                WHEN :photoType = 2 THEN (userId IS NULL)
                WHEN :photoType = 3 THEN (userId <> :currentUserId)
                ELSE 1
            END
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
        WHERE CASE
            WHEN :photoType = 1 THEN (p.userId = :currentUserId)
            WHEN :photoType = 2 THEN (p.userId IS NULL)
            WHEN :photoType = 3 THEN (p.userId <> :currentUserId)
            ELSE 1
        END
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
        SELECT MAX(timeCreated) as timeCreated,
               id as coverPhotoId,
               COUNT(*) as photoCount
        FROM network_photo
        WHERE trashedOn IS NULL
        AND CASE
            WHEN :photoType = 1 THEN (userId = :currentUserId)
            WHEN :photoType = 2 THEN (userId IS NULL)
            WHEN :photoType = 3 THEN (userId <> :currentUserId)
            ELSE 1
        END
        GROUP BY strftime('%Y-%m', datetime(timeCreated, 'unixepoch', 'localtime'))
        ORDER BY timeCreated DESC
        """
    )
    fun getMonthSummaries(photoType: PhotoType, currentUserId: String): Flow<List<MonthSummary>>

    @Query(
        """
        SELECT MAX(timeCreated) as timeCreated,
               id as coverPhotoId,
               COUNT(*) as photoCount
        FROM network_photo
        WHERE folderId = :folderId
        AND trashedOn IS NULL
        GROUP BY strftime('%Y-%m', datetime(timeCreated, 'unixepoch', 'localtime'))
        ORDER BY timeCreated DESC
        """
    )
    fun getMonthSummariesForFolder(folderId: Long): Flow<List<MonthSummary>>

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

    @Query(
        """
        WITH photos AS (
            SELECT userId, fileSize,
                CASE WHEN LOWER(name) LIKE '%.mp4' OR LOWER(name) LIKE '%.mov'
                     OR LOWER(name) LIKE '%.mkv' OR LOWER(name) LIKE '%.webm'
                     OR LOWER(name) LIKE '%.avi' OR LOWER(name) LIKE '%.3gp'
                THEN 1 ELSE 0 END as isVideo
            FROM network_photo
            WHERE trashedOn IS NULL
            AND (userId = :currentUserId OR userId IS NULL)
        )
        SELECT
            COUNT(CASE WHEN userId IS NULL THEN 1 END) as familyCount,
            COUNT(CASE WHEN userId = :currentUserId THEN 1 END) as personalCount,
            COALESCE(SUM(CASE WHEN userId IS NULL THEN fileSize ELSE 0 END), 0) as familySize,
            COALESCE(SUM(CASE WHEN userId = :currentUserId THEN fileSize ELSE 0 END), 0) as personalSize,
            COUNT(CASE WHEN isVideo = 0 THEN 1 END) as imageCount,
            COUNT(CASE WHEN isVideo = 1 THEN 1 END) as videoCount,
            COALESCE(SUM(CASE WHEN isVideo = 0 THEN fileSize ELSE 0 END), 0) as imageSize,
            COALESCE(SUM(CASE WHEN isVideo = 1 THEN fileSize ELSE 0 END), 0) as videoSize
        FROM photos
        """
    )
    fun getPhotoStatistics(currentUserId: String): Flow<PhotoStatistics>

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
    suspend fun updatePartialSync(events: Collection<PhotoEventLog>, eventLogId: Long, userId: String) {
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
            folder.id to folder.events.orEmpty().associateBy { it.photoId }.values.map { it.photoId to it.decodePhoto() }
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
