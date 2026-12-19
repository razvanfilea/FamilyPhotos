package net.theluckycoder.familyphotos.core.data.local.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import net.theluckycoder.familyphotos.core.data.model.NetworkPhotoThumbnail
import net.theluckycoder.familyphotos.core.data.model.db.projection.MonthSummary

/** Shared by the favorites grid and its slideshow, which must show the same photos in the same order. */
private const val FAVORITE_PHOTOS_QUERY =
    """SELECT p.id, p.timeCreated, p.thumbHash, p.name FROM network_photo p
    JOIN favorite_network_photo ON p.id = favorite_network_photo.photoId
    WHERE p.trashedOn IS NULL
    ORDER BY p.timeCreated DESC"""

@Dao
internal interface FavoritePhotosDao {

    @Query("SELECT EXISTS(SELECT * FROM favorite_network_photo WHERE photoId = :photoId)")
    fun isFavorite(photoId: Long): Flow<Boolean>

    @Query(FAVORITE_PHOTOS_QUERY)
    fun getFavoritePhotosPaged(): PagingSource<Int, NetworkPhotoThumbnail>

    @Query(FAVORITE_PHOTOS_QUERY)
    suspend fun getFavoritePhotos(): List<NetworkPhotoThumbnail>

    @Query("INSERT INTO favorite_network_photo VALUES (:photoId)")
    suspend fun addFavorite(photoId: Long)

    @Query("DELETE FROM favorite_network_photo WHERE photoId = :photoId")
    suspend fun removeFavorite(photoId: Long)

    @Query("SELECT photoId FROM favorite_network_photo")
    suspend fun getAllIds(): List<Long>

    @Query("INSERT OR IGNORE INTO favorite_network_photo SELECT id FROM network_photo WHERE id IN (:photoIds)")
    suspend fun insertExisting(photoIds: List<Long>)

    @Query("DELETE FROM favorite_network_photo WHERE photoId IN (:photoIds)")
    suspend fun deleteAll(photoIds: List<Long>)

    @Transaction
    suspend fun replaceAll(photoIds: Collection<Long>) {
        val newIds = photoIds.toSet()
        val currentIds = getAllIds().toSet()
        (currentIds - newIds).chunked(500).forEach { deleteAll(it) }
        (newIds - currentIds).chunked(500).forEach { insertExisting(it) }
    }

    @Query(
        """
        SELECT MAX(p.timeCreated) as timeCreated,
               p.id as coverPhotoId,
               COUNT(*) as photoCount
        FROM network_photo p
        JOIN favorite_network_photo ON p.id = favorite_network_photo.photoId
        WHERE p.trashedOn IS NULL
        GROUP BY strftime('%Y-%m', datetime(p.timeCreated, 'unixepoch', 'localtime'))
        ORDER BY p.timeCreated DESC
    """
    )
    fun getMonthSummaries(): Flow<List<MonthSummary>>

    @Query("DELETE FROM favorite_network_photo")
    suspend fun deleteAll()
}