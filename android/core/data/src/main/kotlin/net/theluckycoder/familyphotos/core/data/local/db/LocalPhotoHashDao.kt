package net.theluckycoder.familyphotos.core.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import net.theluckycoder.familyphotos.core.data.model.db.LocalPhotoHash

@Dao
internal interface LocalPhotoHashDao {

    @Query("SELECT * FROM local_photo_hash WHERE localPhotoId IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<LocalPhotoHash>

    @Upsert
    suspend fun upsert(hashes: List<LocalPhotoHash>)

    @Query("DELETE FROM local_photo_hash WHERE localPhotoId NOT IN (SELECT id FROM local_photo)")
    suspend fun deleteOrphans()
}
