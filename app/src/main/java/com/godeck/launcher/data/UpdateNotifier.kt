package com.godeck.launcher.data

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters

/**
 * Updates are announced in GoDeck itself (a pop-up on Home), not with system notifications.
 * This removes the notification and background check that earlier versions set up.
 */
object UpdateNotifier {
    private const val ID = 4201
    /** Old notifications open Settings › Updates with this action. */
    const val ACTION_OPEN_UPDATES = "com.godeck.launcher.OPEN_UPDATES"

    fun cleanUp(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(ID) }
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("update-check") }
    }
}

/** Kept so a check scheduled by an older version can still run (and do nothing) once. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()
}
