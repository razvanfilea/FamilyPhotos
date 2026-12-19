package net.theluckycoder.familyphotos.workers

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.repository.PhotoHashRepository
import net.theluckycoder.familyphotos.core.data.sync.RefreshPhotosUseCase
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

@HiltWorker
class HashWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refreshPhotosUseCase: RefreshPhotosUseCase,
    private val photoHashRepository: PhotoHashRepository,
    private val userDataStore: UserDataStore,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (userDataStore.getUser() == null) return Result.success()

        // Links can only point to synced network photos
        when (val result = refreshPhotosUseCase()) {
            RefreshPhotosUseCase.Result.Success -> Unit
            RefreshPhotosUseCase.Result.NotLoggedIn -> return Result.success()
            is RefreshPhotosUseCase.Result.Error -> {
                Log.e(TAG, "Failed to refresh photos", result.throwable)
                return Result.retry()
            }
        }

        val deadline = TimeSource.Monotonic.markNow() + RUN_BUDGET
        photoHashRepository.linkUnlinkedPhotos(deadline)

        if (deadline.hasPassedNow()) {
            Log.i(TAG, "Out of time, continuing in another run")
            WorkManager.getInstance(applicationContext).enqueueHashWorkerContinuation()
        }
        return Result.success()
    }

    companion object {
        const val TAG = "HashWorker"
        const val UNIQUE_WORK_NAME = "hash_work"
        const val UNIQUE_WORK_NAME_CONTINUATION = "hash_work_continuation"

        /** Under WorkManager's 10 minutes, leaving time to link what was hashed */
        private val RUN_BUDGET = 7.minutes
    }
}
