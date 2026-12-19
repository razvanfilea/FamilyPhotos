package net.theluckycoder.familyphotos.workers

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.flow.first
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.widget.MemoriesWidget
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

fun WorkManager.enqueueBackupAndUploadWorker(
    skipFolderScan: Boolean,
) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    val inputData = Data.Builder()
        .putBoolean(BackupAndUploadWorker.KEY_SKIP_FOLDER_SCAN, skipFolderScan)
        .build()

    val request = OneTimeWorkRequestBuilder<BackupAndUploadWorker>()
        .setConstraints(constraints)
        .setInputData(inputData)
        .addTag(BackupAndUploadWorker.TAG)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
        .build()

    enqueueUniqueWork(
        BackupAndUploadWorker.UNIQUE_WORK_NAME_MANUAL,
        ExistingWorkPolicy.KEEP,
        request
    )
}

suspend fun WorkManager.enqueueDeferredVideosBackupWorker(settingsStore: SettingsDataStore) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.UNMETERED)
        .setRequiresBatteryNotLow(true)
        .setRequiresCharging(settingsStore.backupOnlyWhileCharging.first())
        .build()

    val request = OneTimeWorkRequestBuilder<BackupAndUploadWorker>()
        .setConstraints(constraints)
        .setInputData(
            Data.Builder().putBoolean(BackupAndUploadWorker.KEY_SKIP_FOLDER_SCAN, true).build()
        )
        .addTag(BackupAndUploadWorker.TAG)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()

    enqueueUniqueWork(
        BackupAndUploadWorker.UNIQUE_WORK_NAME_DEFERRED_VIDEOS,
        ExistingWorkPolicy.KEEP,
        request
    )
}

private const val BACKUP_PERIOD_HOURS = 4L

/** With [skipFirstPeriod], the first run is a period from now instead of right away. */
suspend fun WorkManager.enqueuePeriodBackupWorker(
    settingsStore: SettingsDataStore,
    policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP,
    skipFirstPeriod: Boolean = false,
) {
    val useMobileData = settingsStore.backupOverMobileData.first()
    val networkType = if (useMobileData) NetworkType.NOT_ROAMING else NetworkType.UNMETERED

    val constraints = Constraints.Builder()
        .setRequiredNetworkType(networkType)
        .setRequiresBatteryNotLow(true)
        .setRequiresCharging(settingsStore.backupOnlyWhileCharging.first())
        .build()

    val periodicWork =
        PeriodicWorkRequestBuilder<BackupAndUploadWorker>(BACKUP_PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .apply { if (skipFirstPeriod) setInitialDelay(BACKUP_PERIOD_HOURS, TimeUnit.HOURS) }
            .addTag(BackupAndUploadWorker.TAG)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

    enqueueUniquePeriodicWork(
        BackupAndUploadWorker.UNIQUE_WORK_NAME_AUTOMATIC,
        policy,
        periodicWork
    )
}

/**
 * Stops the backup run [workId]. Cancelling the periodic work would also end automatic backups
 * until the app starts again, so it's enqueued again for its next period instead.
 */
suspend fun WorkManager.cancelBackupRun(workId: UUID, settingsStore: SettingsDataStore) {
    val isPeriodic = getWorkInfoByIdFlow(workId).first()?.periodicityInfo != null
    if (isPeriodic) {
        enqueuePeriodBackupWorker(
            settingsStore,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            skipFirstPeriod = true
        )
    } else {
        cancelWorkById(workId)
    }
}

private val hashConstraints = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED)
    .setRequiresCharging(true)
    .build()

fun WorkManager.enqueueHashWorker() {
    val periodicWork = PeriodicWorkRequestBuilder<HashWorker>(12, TimeUnit.HOURS)
        .setConstraints(hashConstraints)
        .addTag(HashWorker.TAG)
        .build()

    enqueueUniquePeriodicWork(
        HashWorker.UNIQUE_WORK_NAME,
        ExistingPeriodicWorkPolicy.KEEP,
        periodicWork
    )
}

/** Runs after the current continuation, if there's one: appending to itself must not cancel it. */
fun WorkManager.enqueueHashWorkerContinuation() {
    val request = OneTimeWorkRequestBuilder<HashWorker>()
        .setConstraints(hashConstraints)
        .addTag(HashWorker.TAG)
        .build()

    enqueueUniqueWork(
        HashWorker.UNIQUE_WORK_NAME_CONTINUATION,
        ExistingWorkPolicy.APPEND_OR_REPLACE,
        request
    )
}

fun WorkManager.enqueueSharedActivityWorker(
    policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP,
) {
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    val periodicWork = PeriodicWorkRequestBuilder<SharedActivityWorker>(1, TimeUnit.HOURS)
        .setConstraints(constraints)
        .build()

    enqueueUniquePeriodicWork(SharedActivityWorker.UNIQUE_WORK_NAME, policy, periodicWork)
}

fun WorkManager.cancelSharedActivityWorker() {
    cancelUniqueWork(SharedActivityWorker.UNIQUE_WORK_NAME)
}

fun WorkManager.enqueueMemoriesWorker(
    policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
) {
    val now = LocalDateTime.now()
    var next = now.toLocalDate().atTime(MemoriesWorker.NOTIFY_HOUR, 0)
    if (!next.isAfter(now)) next = next.plusDays(1)

    val request = OneTimeWorkRequestBuilder<MemoriesWorker>()
        .setInitialDelay(Duration.between(now, next))
        .build()

    enqueueUniqueWork(MemoriesWorker.UNIQUE_WORK_NAME, policy, request)
}

fun WorkManager.cancelMemoriesWorker() {
    cancelUniqueWork(MemoriesWorker.UNIQUE_WORK_NAME)
}

/** At the start of the next slot, or [immediately] (then it re-enqueues itself for the next slot). */
fun WorkManager.enqueueMemoriesWidgetWorker(
    policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
    immediately: Boolean = false,
) {
    val now = LocalDateTime.now()
    val slotStart = now.truncatedTo(ChronoUnit.HOURS)
        .withHour(now.hour - now.hour % MemoriesWidget.REFRESH_HOURS)
    val next = slotStart.plusHours(MemoriesWidget.REFRESH_HOURS.toLong())

    val request = OneTimeWorkRequestBuilder<MemoriesWidgetWorker>()
        .apply { if (!immediately) setInitialDelay(Duration.between(now, next)) }
        .build()

    enqueueUniqueWork(MemoriesWidgetWorker.UNIQUE_WORK_NAME, policy, request)
}

fun WorkManager.cancelMemoriesWidgetWorker() {
    cancelUniqueWork(MemoriesWidgetWorker.UNIQUE_WORK_NAME)
}
