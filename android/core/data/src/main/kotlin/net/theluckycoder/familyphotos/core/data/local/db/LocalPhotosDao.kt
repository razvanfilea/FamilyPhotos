package net.theluckycoder.familyphotos.core.data.local.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import net.theluckycoder.familyphotos.core.data.model.LocalFolder
import net.theluckycoder.familyphotos.core.data.model.LocalNetworkReference
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.db.projection.MonthSummary
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceCandidate

/** Shared by the folder grid and the folder slideshow, which must show the same photos in the same order. */
private const val FOLDER_PHOTOS_QUERY =
    "SELECT * FROM local_photo WHERE local_photo.folder = :folder ORDER BY local_photo.timeCreated DESC"

@Dao
internal interface LocalPhotosDao {

    @Query("SELECT * FROM local_photo WHERE id = :photoId")
    fun findById(photoId: Long): LocalPhoto?

    @Query("SELECT * FROM local_photo WHERE id = :photoId")
    fun findByIdFlow(photoId: Long): Flow<LocalPhoto?>

    @Query(
        """
        SELECT folder, id, uri, COUNT(id) FROM local_photo
        WHERE folder <> '' GROUP BY folder HAVING timeCreated = MAX(timeCreated)
        ORDER BY
            CASE WHEN :sortOrder = 0 THEN MAX(timeCreated) END DESC,
            CASE WHEN :sortOrder = 1 THEN folder END ASC,
            CASE WHEN :sortOrder = 2 THEN folder END DESC,
            CASE WHEN :sortOrder = 3 THEN COUNT(id) END DESC,
            folder ASC"""
    )
    fun getFolders(sortOrder: Int): Flow<List<LocalFolder>>

    @Query("SELECT * FROM local_photo WHERE local_photo.folder = :folder ORDER BY local_photo.timeCreated DESC LIMIT :count")
    fun getFolderPhotos(folder: String, count: Int): List<LocalPhoto>

    @Query(FOLDER_PHOTOS_QUERY)
    fun getFolderPhotosPaged(folder: String): PagingSource<Int, LocalPhoto>

    @Query(FOLDER_PHOTOS_QUERY)
    suspend fun getAllFolderPhotos(folder: String): List<LocalPhoto>

    @Query("SELECT * FROM local_photo WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<LocalPhoto>

    @Query(
        """
        SELECT MAX(timeCreated) as timeCreated,
               id as coverPhotoId,
               COUNT(*) as photoCount
        FROM local_photo
        WHERE folder = :folder
        GROUP BY strftime('%Y-%m', datetime(timeCreated, 'unixepoch', 'localtime'))
        ORDER BY timeCreated DESC
        """
    )
    fun getMonthSummariesForFolder(folder: String): Flow<List<MonthSummary>>

    @Query("SELECT * FROM local_photo WHERE local_photo.networkPhotoId = :networkPhotoId")
    suspend fun findByNetworkId(networkPhotoId: Long): LocalPhoto?

    @Query("SELECT EXISTS(SELECT 1 FROM local_photo WHERE networkPhotoId = :networkPhotoId)")
    fun hasLocalCopy(networkPhotoId: Long): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplace(photo: LocalPhoto)

    /** Keyset paged, so that linking the photos of a page doesn't shift the next one. */
    @Query(
        """
        SELECT * FROM local_photo lp WHERE networkPhotoId = 0
        AND EXISTS (SELECT 1 FROM backup_local_folders b WHERE b.name = lp.folder) = :inBackupFolders
        AND (timeCreated < :beforeTime OR (timeCreated = :beforeTime AND id < :beforeId))
        ORDER BY timeCreated DESC, id DESC LIMIT :limit"""
    )
    suspend fun getUnlinkedPhotos(
        inBackupFolders: Boolean,
        beforeTime: Long,
        beforeId: Long,
        limit: Int
    ): List<LocalPhoto>

    @Query(
        """
        SELECT lp.id, lp.networkPhotoId, lp.name, lp.timeCreated, lp.folder, lp.uri, lp.mimeType, np.fileSize
        FROM local_photo lp
        JOIN network_photo np ON np.id = lp.networkPhotoId
        WHERE np.trashedOn IS NULL
        AND lp.timeCreated <= :cutoff
        AND lp.folder IS NOT NULL AND lp.folder NOT IN (:keptFolders)
        AND (:keepPhotos = 0 OR lp.mimeType LIKE 'video/%')
        AND (:keepVideos = 0 OR lp.mimeType LIKE 'image/%')
        AND (:keepFavorites = 0 OR NOT EXISTS (SELECT 1 FROM favorite_network_photo f WHERE f.photoId = np.id))
        ORDER BY lp.timeCreated DESC, lp.id DESC"""
    )
    suspend fun getFreeUpSpaceCandidates(
        cutoff: Long,
        keptFolders: Collection<String>,
        keepPhotos: Boolean,
        keepVideos: Boolean,
        keepFavorites: Boolean,
    ): List<FreeUpSpaceCandidate>

    /** Only to a synced network photo: [replaceAll] drops the other references anyway. */
    @Query(
        """
        UPDATE local_photo SET networkPhotoId = :networkPhotoId
        WHERE id = :localPhotoId AND EXISTS (SELECT 1 FROM network_photo WHERE id = :networkPhotoId)"""
    )
    suspend fun linkToNetworkPhoto(localPhotoId: Long, networkPhotoId: Long): Int

    @Insert
    suspend fun insert(list: Collection<LocalPhoto>)

    // region replaceAll

    @Transaction
    suspend fun replaceAll(list: Collection<LocalPhoto>) {
        val networkReferences =
            getValidNetworkReferences().associateBy({ it.id }, { it.networkPhotoId })

        deleteAll()

        val updatedList = list.map { photo ->
            networkReferences[photo.id]?.let { photo.copy(networkPhotoId = it) } ?: photo
        }
        insert(updatedList)
    }

    @Query(
        """
        SELECT id, networkPhotoId FROM local_photo
        WHERE networkPhotoId <> 0 AND
        EXISTS (
            SELECT 1 FROM network_photo np WHERE np.id = networkPhotoId
        )"""
    )
    suspend fun getValidNetworkReferences(): List<LocalNetworkReference>

    @Query("DELETE FROM local_photo")
    fun deleteAll()

    @Query("DELETE FROM local_photo WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("SELECT id, networkPhotoId FROM local_photo WHERE id IN (:ids) AND networkPhotoId <> 0")
    suspend fun getNetworkReferencesForIds(ids: Collection<Long>): List<LocalNetworkReference>

    // endregion replaceAll
}
