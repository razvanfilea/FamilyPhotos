package net.theluckycoder.familyphotos.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import net.theluckycoder.familyphotos.core.data.model.db.UploadQueueEntry
import net.theluckycoder.familyphotos.core.data.model.upload.SharedUploadFile

@Dao
internal interface UploadQueueDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<UploadQueueEntry>)

    @Query("SELECT * FROM upload_queue WHERE retryCount < maxRetries AND id NOT IN (:excludedIds) ORDER BY isManualUpload DESC, retryCount DESC, createdAt ASC LIMIT 1")
    suspend fun getNextPending(excludedIds: Collection<Long>): UploadQueueEntry?

    @Query("UPDATE upload_queue SET retryCount = retryCount + 1 WHERE id = :entryId")
    suspend fun incrementRetryCount(entryId: Long)

    @Query("UPDATE upload_queue SET retryCount = 0 WHERE retryCount >= maxRetries")
    suspend fun resetFailedRetries()

    @Query("DELETE FROM upload_queue WHERE id = :entryId")
    suspend fun deleteById(entryId: Long)

    @Query("DELETE FROM upload_queue WHERE newFolderName = :folderName AND isManualUpload = 0")
    suspend fun deleteByFolder(folderName: String)

    @Query("UPDATE upload_queue SET folderId = :folderId, newFolderName = NULL WHERE newFolderName = :folderName")
    suspend fun convertNewFolderToExisting(folderName: String, folderId: Long)

    @Query("DELETE FROM upload_queue WHERE isManualUpload = 1")
    suspend fun deleteManualUploads()

    @Query("DELETE FROM upload_queue")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSharedFiles(files: List<SharedUploadFile>)

    @Transaction
    suspend fun insertSharedUploads(
        files: List<SharedUploadFile>,
        entries: List<UploadQueueEntry>
    ) {
        insertSharedFiles(files)
        insertAll(entries)
    }

    @Query("SELECT * FROM shared_upload WHERE fileName = :fileName")
    suspend fun getSharedFile(fileName: String): SharedUploadFile?

    @Query("SELECT fileName FROM shared_upload")
    suspend fun getSharedFileNames(): List<String>

    // Cascades to the queue entries
    @Query("DELETE FROM shared_upload WHERE fileName = :fileName")
    suspend fun deleteSharedFile(fileName: String)

    @Query("DELETE FROM shared_upload")
    suspend fun deleteAllSharedFiles()

    @Query("SELECT COUNT(*) FROM upload_queue WHERE retryCount < maxRetries")
    fun getPendingCountFlow(): Flow<Int>

    /**
     * What the next backup will upload: the photos of backup folders that aren't on the server yet,
     * except failed ones, and the other queued uploads (manual, shared). Queued photos of backup
     * folders are already in the first count.
     */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM local_photo lp
             WHERE lp.folder IN (SELECT name FROM backup_local_folders) AND lp.networkPhotoId = 0
             AND NOT EXISTS (SELECT 1 FROM upload_queue q WHERE q.localPhotoId = lp.id AND q.retryCount >= q.maxRetries))
          + (SELECT COUNT(*) FROM upload_queue q
             WHERE q.retryCount < q.maxRetries
             AND (q.localPhotoId IS NULL OR q.localPhotoId IN (
                 SELECT id FROM local_photo
                 WHERE networkPhotoId = 0 AND folder NOT IN (SELECT name FROM backup_local_folders))))
        """
    )
    fun getWaitingCountFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM upload_queue WHERE retryCount >= maxRetries")
    fun getFailedCountFlow(): Flow<Int>

    @Query("SELECT * FROM upload_queue ORDER BY createdAt ASC")
    fun getAllFlow(): Flow<List<UploadQueueEntry>>
}
