package net.theluckycoder.familyphotos.core.data.repository

import android.content.Context
import android.provider.MediaStore
import android.util.Log
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.core.data.local.db.LocalPhotosDao
import net.theluckycoder.familyphotos.core.data.local.db.NetworkPhotosDao
import net.theluckycoder.familyphotos.core.data.model.network.CheckHashesRequest
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceCandidate
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceSettings
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceSettings.KeepMediaType
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

class FreeUpSpaceRepository @Inject internal constructor(
    @param:ApplicationContext
    private val context: Context,
    private val photosService: Lazy<PhotosService>,
    private val localPhotosDao: LocalPhotosDao,
    private val networkPhotosDao: NetworkPhotosDao,
    private val photoHashRepository: PhotoHashRepository,
) {

    suspend fun findCandidates(settings: FreeUpSpaceSettings): List<FreeUpSpaceCandidate> =
        withContext(Dispatchers.IO) {
            val cutoff = when (val cutoff = settings.cutoff ?: return@withContext emptyList()) {
                is FreeUpSpaceSettings.Cutoff.OlderThanDays ->
                    System.currentTimeMillis() / 1000 - cutoff.days * SECONDS_PER_DAY

                is FreeUpSpaceSettings.Cutoff.TakenBefore ->
                    LocalDate.ofEpochDay(cutoff.epochDay)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toEpochSecond() - 1
            }
            val candidates = localPhotosDao.getFreeUpSpaceCandidates(
                cutoff,
                settings.keptFolders,
                keepPhotos = settings.keepMediaType == KeepMediaType.Photos,
                keepVideos = settings.keepMediaType == KeepMediaType.Videos,
                keepFavorites = settings.keepFavorites,
            )
            if (!settings.keepFavorites) return@withContext candidates

            val deviceFavorites = queryDeviceFavorites()
            candidates.filter { it.photo.id !in deviceFavorites }
        }

    suspend fun verify(
        candidates: List<FreeUpSpaceCandidate>,
        onProgress: (checked: Int, total: Int) -> Unit,
    ): List<FreeUpSpaceCandidate>? = withContext(Dispatchers.IO) {
        val verified = ArrayList<FreeUpSpaceCandidate>(candidates.size)
        var checked = 0
        onProgress(0, candidates.size)

        for (chunk in candidates.chunked(MAX_CHECKED_HASHES)) {
            val hashes = HashMap<Long, String>(chunk.size)
            for (part in chunk.chunked(PROGRESS_STEP)) {
                hashes += photoHashRepository.hashPhotos(part.map { it.photo })
                checked += part.size
                onProgress(checked, candidates.size)
            }
            if (hashes.isEmpty()) continue

            val response =
                photosService.get().checkHashes(CheckHashesRequest(hashes.values.distinct()))
            val serverIds = response.body()?.photoIds ?: run {
                Log.e(TAG, "Failed to check hashes: ${response.code()}")
                return@withContext null
            }
            val untrashed = serverIds.values.distinct().chunked(MAX_QUERY_IDS)
                .flatMap { networkPhotosDao.getUntrashedPhotoIds(it) }
                .toSet()

            chunk.filterTo(verified) { candidate ->
                val serverId = hashes[candidate.photo.id]?.let { serverIds[it] }
                serverId != null && serverId in untrashed
            }
        }
        Log.i(TAG, "Verified ${verified.size}/${candidates.size} photos")
        verified
    }

    private fun queryDeviceFavorites(): Set<Long> {
        val favorites = mutableSetOf<Long>()
        for (contentUri in listOf(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        )) {
            context.contentResolver.query(
                contentUri,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.IS_FAVORITE} = 1",
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) favorites += cursor.getLong(0)
            }
        }
        return favorites
    }

    private companion object {
        const val TAG = "FreeUpSpace"
        const val SECONDS_PER_DAY = 86_400L
        const val MAX_CHECKED_HASHES = 1000
        const val MAX_QUERY_IDS = 900
        const val PROGRESS_STEP = 100
    }
}
