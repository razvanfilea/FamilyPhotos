package net.theluckycoder.familyphotos.core.data.repository

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import blake.hash.BLAKE3
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotoHashDao
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotosDao
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.db.LocalPhotoHash
import net.theluckycoder.familyphotos.core.data.model.network.CheckHashesRequest
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import javax.inject.Inject
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class PhotoHashRepository @Inject internal constructor(
    @param:ApplicationContext
    private val context: Context,
    private val photosService: Lazy<PhotosService>,
    private val localPhotoHashDao: LocalPhotoHashDao,
    private val localPhotosDao: LocalPhotosDao,
) {

    /**
     * Hashes the unlinked photos, those in backed up folders first, and links the ones already on the server.
     * Goes a page at a time, as there can be too many to hold in memory.
     */
    suspend fun linkUnlinkedPhotos(deadline: TimeMark) {
        localPhotoHashDao.deleteOrphans()
        var checked = 0
        var linked = 0

        for (inBackupFolders in listOf(true, false)) {
            var last: LocalPhoto? = null
            while (true) {
                val page = localPhotosDao.getUnlinkedPhotos(
                    inBackupFolders,
                    beforeTime = last?.timeCreated ?: Long.MAX_VALUE,
                    beforeId = last?.id ?: Long.MAX_VALUE,
                    limit = MAX_CHECKED_HASHES,
                )
                if (page.isEmpty()) break
                last = page.last()

                val hashes = hashPhotos(page, deadline)
                if (hashes.isEmpty()) continue
                linked += linkToServer(hashes) ?: return
                checked += hashes.size
            }
        }
        Log.i(TAG, "Linked $linked/$checked photos to their copies on the server")
    }

    /** At most [MAX_CHECKED_HASHES], returns how many were linked, or null if the server didn't answer. */
    private suspend fun linkToServer(hashes: Map<Long, String>): Int? {
        val response = photosService.get().checkHashes(CheckHashesRequest(hashes.values.toList()))
        val photoIds = response.body()?.photoIds ?: run {
            Log.e(
                TAG,
                "Failed to check hashes: ${response.code()} ${response.errorBody()?.string()}"
            )
            return null
        }
        var linked = 0
        for ((localPhotoId, hash) in hashes) {
            val networkPhotoId = photoIds[hash] ?: continue
            linked += localPhotosDao.linkToNetworkPhoto(localPhotoId, networkPhotoId)
        }
        return linked
    }

    suspend fun getHash(photo: LocalPhoto): String? = hashPhotos(listOf(photo))[photo.id]

    /**
     * Files that aren't cached are only hashed until [deadline].
     */
    suspend fun hashPhotos(
        photos: List<LocalPhoto>,
        deadline: TimeMark? = null
    ): Map<Long, String> =
        withContext(Dispatchers.IO) {
            val hashes = mutableMapOf<Long, String>()
            var hashedCount = 0
            val start = TimeSource.Monotonic.markNow()

            for (batch in photos.chunked(BATCH_SIZE)) {
                val versions = queryVersions(batch.map { it.id })
                val cached =
                    localPhotoHashDao.findByIds(batch.map { it.id }).associateBy { it.localPhotoId }

                val toHash = batch.filter { photo ->
                    val version = versions[photo.id] ?: return@filter false
                    val hash = cached[photo.id]
                    if (hash != null && hash.dateModified == version.first && hash.size == version.second) {
                        hashes[photo.id] = hash.hash
                        false
                    } else true
                }
                if (toHash.isEmpty() || deadline?.hasPassedNow() == true) continue

                val computed = coroutineScope {
                    toHash.map { photo ->
                        async(hashDispatcher) {
                            val (dateModified, size) = versions.getValue(photo.id)
                            computeHash(photo.uri)?.let {
                                LocalPhotoHash(
                                    photo.id,
                                    it,
                                    dateModified,
                                    size
                                )
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                localPhotoHashDao.upsert(computed)
                computed.associateTo(hashes) { it.localPhotoId to it.hash }
                hashedCount += computed.size
            }
            if (hashedCount > 0) Log.i(TAG, "Hashed $hashedCount files in ${start.elapsedNow()}")
            hashes
        }

    /** The (date modified, size) of each photo still in the MediaStore, by id. */
    private fun queryVersions(ids: List<Long>): Map<Long, Pair<Long, Long>> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE,
        )
        val selection = MediaStore.MediaColumns._ID + " IN (" + ids.joinToString(",") + ")"
        val versions = mutableMapOf<Long, Pair<Long, Long>>()

        for (contentUri in listOf(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        )) {
            context.contentResolver.query(contentUri, projection, selection, null, null)
                ?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val dateModifiedColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    while (cursor.moveToNext()) {
                        versions[cursor.getLong(idColumn)] =
                            cursor.getLong(dateModifiedColumn) to cursor.getLong(sizeColumn)
                    }
                }
        }
        return versions
    }

    @OptIn(ExperimentalStdlibApi::class)
    fun computeHash(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val hasher = BLAKE3.Hasher()
                val buffer = ByteArray(HASH_BUFFER_SIZE)
                var bytesRead: Int
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    hasher.update(buffer, 0, bytesRead)
                }
                hasher.finalize().toHexString()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to compute BLAKE3 hash for $uri", e)
            null
        }
    }

    private companion object {
        const val TAG = "PhotoHasher"
        const val BATCH_SIZE = 64
        const val HASH_BUFFER_SIZE = 256 * 1024

        const val MAX_CHECKED_HASHES = 1000 // Server's limit

        val hashDispatcher = Dispatchers.IO.limitedParallelism(4)
    }
}
