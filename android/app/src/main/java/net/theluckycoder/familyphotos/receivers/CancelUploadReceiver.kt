package net.theluckycoder.familyphotos.receivers

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import java.util.UUID

/**
 * The upload notification's Cancel action. Also removes the notification itself: if the worker's
 * process died, nothing else would.
 */
class CancelUploadReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val workId = intent.getStringExtra(EXTRA_WORK_ID)?.let(UUID::fromString) ?: return
        WorkManager.getInstance(context).cancelWorkById(workId)
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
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
