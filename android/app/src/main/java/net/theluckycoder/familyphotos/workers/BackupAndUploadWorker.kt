package net.theluckycoder.familyphotos.workers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.model.db.UploadQueueEntry
import net.theluckycoder.familyphotos.core.data.model.upload.UploadChoice
import net.theluckycoder.familyphotos.core.data.model.upload.UploadSource
import net.theluckycoder.familyphotos.core.data.model.upload.toUploadSource
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotoUploadRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.data.sync.RefreshPhotosUseCase
import net.theluckycoder.familyphotos.notifications.canPostNotifications
import net.theluckycoder.familyphotos.receivers.CancelUploadReceiver
import net.theluckycoder.familyphotos.ui.MainActivity
import net.theluckycoder.familyphotos.utils.media.MediaAccess
import net.theluckycoder.familyphotos.utils.media.mediaAccess

@HiltWorker
class BackupAndUploadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val foldersRepository: FoldersRepository,
    private val photosRepository: PhotosRepository,
    private val photoUploadRepository: PhotoUploadRepository,
    private val refreshPhotosUseCase: RefreshPhotosUseCase,
    private val settingsStore: SettingsDataStore,
) : CoroutineWorker(context, workerParams) {

    private val notificationId = id.hashCode()

    // Guarded by manualNotificationLock: progress updates come from OkHttp's thread,
    // which can still report after doWork has cleared the notification
    private val manualNotificationLock = Any()
    private var postedManually = false
    private var finished = false

    /** Whether the last [setForegroundSafe] failed, so progress updates must be posted manually too */
    @Volatile
    private var foregroundDenied = false

    override suspend fun doWork(): Result {
        if (!workerMutex.tryLock()) {
            Log.i(
                TAG,
                "Another backup/upload worker is already running. Exiting periodic worker cleanly."
            )
            return Result.success()
        }

        try {
            prepareWorkerState()

            // Step 1: Scan folders if not skipped
            val skipScan = inputData.getBoolean(KEY_SKIP_FOLDER_SCAN, false)
            if (!skipScan) {
                if (applicationContext.mediaAccess() == MediaAccess.Full) {
                    scanFoldersAndQueue()
                } else {
                    Log.w(TAG, "No full media access, skipping the folder scan")
                }
            }

            // Step 2: Process upload queue
            var successCount = 0
            var failCount = 0
            val deferredVideoIds = mutableSetOf<Long>()
            val videosOnWifiOnly = settingsStore.backupVideosOnWifiOnly.first()
            val connectivityManager =
                applicationContext.getSystemService(ConnectivityManager::class.java)

            while (true) {
                val entry = photoUploadRepository.getNextPending(deferredVideoIds) ?: break
                val pending = photoUploadRepository.getPendingCountFlow().first()
                val total = successCount + pending - deferredVideoIds.size

                val source = resolveSource(entry)
                if (source == null) {
                    photoUploadRepository.removeFromQueue(entry)
                    continue
                }

                if (videosOnWifiOnly && !entry.isManualUpload &&
                    source.mimeType?.startsWith("video/") == true &&
                    connectivityManager.isActiveNetworkMetered
                ) {
                    deferredVideoIds += entry.id
                    continue
                }

                setForegroundSafe(
                    createForegroundInfo(
                        applicationContext.getString(
                            R.string.notification_backup_progress,
                            successCount,
                            total
                        ),
                        0
                    )
                )
                setProgress(
                    Data.Builder()
                        .putInt(KEY_PROGRESS_CURRENT, successCount)
                        .putInt(KEY_PROGRESS_TOTAL, total)
                        .build()
                )

                val success = try {
                    var lastPercent = -1
                    var lastUpdate = 0L
                    photoUploadRepository.uploadFile(
                        source,
                        entry.toUploadChoice()
                    ) { bytesWritten, totalBytes ->
                        if (totalBytes > 0) {
                            val percent =
                                ((bytesWritten * 100) / totalBytes).toInt().coerceIn(0, 100)
                            val now = System.currentTimeMillis()
                            if (percent != lastPercent && (percent == 100 || now - lastUpdate >= 500L)) {
                                lastPercent = percent
                                lastUpdate = now
                                setProgressAsync(
                                    Data.Builder()
                                        .putInt(KEY_PROGRESS_CURRENT, successCount)
                                        .putInt(KEY_PROGRESS_TOTAL, total)
                                        .putInt(KEY_PROGRESS_PHOTO_PERCENT, percent)
                                        .build()
                                )
                                val text = applicationContext.getString(
                                    R.string.notification_backup_progress,
                                    successCount,
                                    total
                                )
                                setForegroundAsyncSafe(createForegroundInfo(text, percent))
                            }
                        }
                    }
                } catch (e: java.io.IOException) {
                    // Network interruption (socket drop, connection loss, timeout)
                    Log.w(
                        TAG,
                        "Network failure uploading ${source.name}. Requesting WorkManager retry.",
                        e
                    )
                    return Result.retry()
                } catch (e: Exception) {
                    Log.e(TAG, "Caught exception while uploading ${source.name}", e)
                    false
                }

                if (success) {
                    photoUploadRepository.removeFromQueue(entry)
                    successCount++
                } else {
                    photoUploadRepository.incrementRetryCount(entry.id)
                    failCount++
                }
            }

            if (deferredVideoIds.isNotEmpty()) {
                Log.i(TAG, "Deferred ${deferredVideoIds.size} videos until Wi-Fi")
                WorkManager.getInstance(applicationContext)
                    .enqueueDeferredVideosBackupWorker(settingsStore)
            }
            if (successCount > 0) settingsStore.setLastBackupTime(System.currentTimeMillis())
            createSuccessNotification(successCount, failCount)
            return Result.success()
        } catch (e: CancellationException) {
            if (isStopped) {
                Log.i(TAG, "Worker stopped by WorkManager due to constraint change. Rescheduling.")
                throw e // WorkManager will automatically reschedule
            }
            createFailNotification(FailReason.Cancelled)
            return Result.failure()
        } catch (e: Exception) {

            createFailNotification(FailReason.Other, e.stackTraceToString())
            return Result.failure()
        } finally {
            // WorkManager only removes the notification of its own foreground service,
            // so the one posted by notifyManually would otherwise stay forever
            synchronized(manualNotificationLock) {
                finished = true
                if (postedManually) {
                    NotificationManagerCompat.from(applicationContext).cancel(notificationId)
                }
            }
            workerMutex.unlock()
        }
    }

    /** Null if there's nothing to upload anymore */
    private suspend fun resolveSource(entry: UploadQueueEntry): UploadSource? {
        val localPhotoId = entry.localPhotoId
        if (localPhotoId != null) {
            val localPhoto = photosRepository.getLocalPhoto(localPhotoId)
            return localPhoto?.takeUnless { it.isSavedToCloud }?.toUploadSource()
        }
        return entry.sharedFileName?.let { photoUploadRepository.getSharedUploadSource(it) }
    }

    private suspend fun prepareWorkerState() {
        val ctx = applicationContext
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL,
            ctx.getString(R.string.notification_channel_backup),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        NotificationManagerCompat.from(ctx).createNotificationChannel(channel)

        try {
            refreshPhotosUseCase()
        } catch (e: Exception) {
            Log.e(TAG, "Error refreshing photos before upload", e)
        }

        photoUploadRepository.resetFailedRetries()
    }

    private suspend fun scanFoldersAndQueue() {
        Log.i(TAG, "Scanning folders for backup")
        foldersRepository.updatePhoneAlbums()

        val folderNames = foldersRepository.getBackupFolders().first()
        Log.i(TAG, "Folders to backup: $folderNames")

        val entries = mutableListOf<UploadQueueEntry>()

        for (folderName in folderNames) {
            Log.i(TAG, "Scanning folder: $folderName")
            val photos = foldersRepository.localPhotosFromFolder(folderName, 1000)
                .filter { !it.isSavedToCloud }

            photos.mapTo(entries) { localPhoto ->
                UploadQueueEntry.forLocalPhoto(
                    localPhotoId = localPhoto.id,
                    uploadChoice = UploadChoice.NewFolder(folderName, isPublic = false),
                    isManualUpload = false,
                )
            }
        }

        if (entries.isNotEmpty()) {
            Log.i(TAG, "Queuing ${entries.size} photos for upload")
            photoUploadRepository.enqueueUploads(entries)
        }
    }

    private fun createForegroundInfo(
        text: String,
        progress: Int
    ): ForegroundInfo {
        val ctx = applicationContext

        val title = ctx.getString(R.string.notification_backup_title)
        val cancel = ctx.getString(R.string.action_cancel)

        val cancelIntent = CancelUploadReceiver.pendingIntent(ctx, id, notificationId)
        val icon = Icon.createWithResource(ctx, R.drawable.ic_close)

        val cancelAction = Notification.Action.Builder(icon, cancel, cancelIntent).build()

        val notification = Notification.Builder(ctx, NOTIFICATION_CHANNEL)
            .setTicker(title)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setProgress(100, progress, false)
            .setContentIntent(openBackupStatusIntent())
            .addAction(cancelAction)
            .build()

        return ForegroundInfo(
            notificationId,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    @SuppressLint("MissingPermission") // checked through canPostNotifications, which lint can't follow
    private fun createFailNotification(failReason: FailReason, str: String? = null) {
        val ctx = applicationContext

        val title = ctx.getString(R.string.notification_backup_fail)

        val messageRes = when (failReason) {
            FailReason.Cancelled -> R.string.notification_backup_fail_cancelled
            FailReason.NoInternet -> R.string.notification_backup_fail_internet
            FailReason.Other -> R.string.notification_backup_fail_unknown
        }

        val message = str ?: ctx.getString(messageRes)

        val notification = NotificationCompat.Builder(ctx, NOTIFICATION_CHANNEL)
            .setTicker(title)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setSmallIcon(R.drawable.ic_error_outline)
            .setContentIntent(openBackupStatusIntent())
            .setAutoCancel(true)
            .build()

        if (ctx.canPostNotifications()) {
            NotificationManagerCompat.from(ctx).notify(NOTIFICATION_FAIL_ID, notification)
        }
    }

    @SuppressLint("MissingPermission") // checked through canPostNotifications, which lint can't follow
    private fun createSuccessNotification(successfulCount: Int, failedCount: Int) {
        val ctx = applicationContext
        val title = ctx.getString(R.string.notification_backup_finished)

        val res = ctx.resources
        val uploaded = res.getQuantityString(
            R.plurals.notification_backup_finished_desc_uploaded,
            successfulCount,
            successfulCount
        )
        val content = when {
            successfulCount == 0 && failedCount == 0 -> return // Nothing to notify
            successfulCount == 0 -> res.getQuantityString(
                R.plurals.notification_backup_finished_desc_failed,
                failedCount,
                failedCount
            )

            failedCount == 0 -> uploaded

            else -> ctx.getString(
                R.string.notification_backup_finished_desc,
                uploaded,
                res.getQuantityString(
                    R.plurals.notification_backup_finished_desc_failed_short,
                    failedCount,
                    failedCount
                )
            )
        }

        val notification = NotificationCompat.Builder(ctx, NOTIFICATION_CHANNEL)
            .setTicker(title)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setSmallIcon(R.drawable.ic_cloud_done_filled)
            .setContentIntent(openBackupStatusIntent())
            .setAutoCancel(true)
            .build()

        if (ctx.canPostNotifications()) {
            NotificationManagerCompat.from(ctx).notify(NOTIFICATION_FAIL_ID, notification)
        }
    }

    private fun openBackupStatusIntent(): PendingIntent {
        val ctx = applicationContext
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_BACKUP_STATUS, true)
        return PendingIntent.getActivity(
            ctx,
            OPEN_BACKUP_STATUS_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private suspend fun setForegroundSafe(foregroundInfo: ForegroundInfo) {
        try {
            setForeground(foregroundInfo)
            foregroundDenied = false
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            foregroundDenied = true
            notifyManually(foregroundInfo)
        }
    }

    private fun setForegroundAsyncSafe(foregroundInfo: ForegroundInfo) {
        // setForegroundAsync reports a denial through its future, not by throwing
        if (foregroundDenied) {
            notifyManually(foregroundInfo)
            return
        }
        try {
            setForegroundAsync(foregroundInfo)
        } catch (e: Exception) {
            notifyManually(foregroundInfo)
        }
    }

    @SuppressLint("MissingPermission") // checked through canPostNotifications, which lint can't follow
    private fun notifyManually(foregroundInfo: ForegroundInfo) {
        val ctx = applicationContext
        if (!ctx.canPostNotifications()) return
        // If the process dies, the finally in doWork never clears it: let it expire on its own,
        // since each progress update reposts it while the upload is alive
        val notification = Notification.Builder.recoverBuilder(ctx, foregroundInfo.notification)
            .setTimeoutAfter(MANUAL_NOTIFICATION_TIMEOUT_MILLIS)
            .build()
        synchronized(manualNotificationLock) {
            if (finished) return
            postedManually = true
            NotificationManagerCompat.from(ctx).notify(notificationId, notification)
        }
    }

    private enum class FailReason {
        Cancelled,
        NoInternet,
        Other
    }

    companion object {
        private val workerMutex = Mutex()
        private const val NOTIFICATION_FAIL_ID = -100
        private const val OPEN_BACKUP_STATUS_REQUEST_CODE = 0
        private const val MANUAL_NOTIFICATION_TIMEOUT_MILLIS = 10L * 60 * 1000
        private const val NOTIFICATION_CHANNEL = "backup"
        const val TAG = "backup_upload"
        const val UNIQUE_WORK_NAME_AUTOMATIC = "backup_upload_work"
        const val UNIQUE_WORK_NAME_MANUAL = "backup_upload_work_manual"
        const val UNIQUE_WORK_NAME_DEFERRED_VIDEOS = "backup_upload_work_deferred_videos"
        const val KEY_SKIP_FOLDER_SCAN = "skip_folder_scan"
        const val KEY_PROGRESS_CURRENT = "progress_current"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_PROGRESS_PHOTO_PERCENT = "progress_photo_percent"
    }
}
