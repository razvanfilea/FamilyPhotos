package net.theluckycoder.familyphotos.core.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.remote.PhotosService
import net.theluckycoder.familyphotos.core.data.utils.fileProviderUri
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours

/**
 * Temporary copies of network photos for sharing, kept out of the MediaStore. The receiving app
 * may read them after the share sheet closes, so they're only swept once they're a day old.
 */
class ShareCacheRepository @Inject internal constructor(
    @param:ApplicationContext
    private val context: Context,
    private val photosService: Lazy<PhotosService>,
) {

    private val directory get() = File(context.cacheDir, "share")

    suspend fun getShareUri(photo: NetworkPhoto): Uri? = withContext(Dispatchers.IO) {
        val photoDir = File(directory, photo.id.toString())
        val file = File(photoDir, photo.name.substringAfterLast('/').ifBlank { photo.id.toString() })

        if (file.isFile) {
            file.setLastModified(System.currentTimeMillis())
            photoDir.setLastModified(System.currentTimeMillis())
            return@withContext context.fileProviderUri(file)
        }

        var partFile: File? = null
        try {
            photoDir.mkdirs()
            partFile = File.createTempFile("download", ".part", photoDir)
            val body = photosService.get().downloadPhoto(photo.id) ?: return@withContext null
            body.use { partFile.outputStream().use { output -> it.byteStream().copyTo(output) } }
            if (!partFile.renameTo(file) && !file.isFile) return@withContext null
            context.fileProviderUri(file)
        } catch (e: IOException) {
            Log.e(TAG, "Failed to download photo ${photo.id} for sharing", e)
            null
        } catch (e: HttpException) {
            Log.e(TAG, "Failed to download photo ${photo.id} for sharing", e)
            null
        } finally {
            partFile?.delete()
        }
    }

    suspend fun deleteStaleCopies() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - MAX_AGE.inWholeMilliseconds
        directory.listFiles()
            ?.filter { it.lastModified() < cutoff }
            ?.forEach { it.deleteRecursively() }
    }

    private companion object {
        const val TAG = "ShareCacheRepository"
        val MAX_AGE = 24.hours
    }
}
