package net.theluckycoder.familyphotos.receivers

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.workers.cancelBackupRun
import java.util.UUID
import javax.inject.Inject

/**
 * The upload notification's Cancel action. Also removes the notification itself: if the worker's
 * process died, nothing else would.
 */
@AndroidEntryPoint
class CancelUploadReceiver : BroadcastReceiver() {

    @Inject
    lateinit var settingsStore: SettingsDataStore

    override fun onReceive(context: Context, intent: Intent) {
        val workId = intent.getStringExtra(EXTRA_WORK_ID)?.let(UUID::fromString) ?: return
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WorkManager.getInstance(context)
                    .cancelBackupRun(workId, settingsStore.backupOverMobileData.first())
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_WORK_ID = "work_id"
        private const val EXTRA_NOTIFICATION_ID = "notification_id"

        fun pendingIntent(context: Context, workId: UUID, notificationId: Int): PendingIntent {
            val intent = Intent(context, CancelUploadReceiver::class.java)
                .putExtra(EXTRA_WORK_ID, workId.toString())
                .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
