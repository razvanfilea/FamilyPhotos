package net.theluckycoder.familyphotos.core.data.model.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** The BLAKE3 hash of a local photo, valid while its MediaStore [dateModified] and [size] don't change. */
@Entity(tableName = "local_photo_hash")
internal data class LocalPhotoHash(
    @PrimaryKey
    val localPhotoId: Long,
    val hash: String,
    val dateModified: Long,
    val size: Long,
)
