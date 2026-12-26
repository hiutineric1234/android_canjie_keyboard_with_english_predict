package com.cangjievoice.ime.clipboard

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.prefs.KeyboardPrefs
import java.util.concurrent.TimeUnit

/** Use the original copy time even when the keyboard is reopened or the timer changes. */
internal fun clipboardDelay(oldest: Long, now: Long, retention: Long): Long? {
    if (oldest == Long.MAX_VALUE || retention == Long.MAX_VALUE) return null
    if (oldest >= now) return retention
    return (retention - (now - oldest)).coerceAtLeast(1L)
}

internal object ClipboardExpiry {
    private const val REFRESH = "clipboard-history-refresh"
    internal const val DEADLINE = "clipboard-history-expiry"

    // Coalesce rapid copies. No clip data, identifiers or URIs go into WorkManager.
    fun reschedule(context: Context) {
        if (offlineBuild) return
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            REFRESH, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequest.Builder(ClipboardExpiryWorker::class.java).build(),
        )
    }
}

/** The delayed wake-up and the job replacing it have distinct names to avoid self-cancellation. */
class ClipboardExpiryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (offlineBuild) return Result.success()
        val app = applicationContext
        val deadline = ClipboardExpiry.DEADLINE
        return try {
            if (deadline in tags) {
                ClipboardExpiry.reschedule(app)
                return Result.success()
            }
            val prefs = KeyboardPrefs(app)
            val retention = prefs.clipboardRetention.millis
            val now = System.currentTimeMillis()
            var oldest = Long.MAX_VALUE
            var retry = false
            if (retention != Long.MAX_VALUE || prefs.clipboardCutoffMs > 0L) {
                // A temporarily unavailable vault must not block removal of expired pictures.
                try {
                    oldest = ClipboardTracker.expireStored(app, now)
                } catch (_: Exception) {
                    retry = true
                }
                if (isStopped) return Result.success()
                try {
                    oldest = minOf(oldest, ClipboardPictures(app).expireStored(now))
                } catch (_: Exception) {
                    retry = true
                }
            }
            if (isStopped) return Result.success()
            val manager = WorkManager.getInstance(app)
            val delay = clipboardDelay(oldest, System.currentTimeMillis(), retention)
            if (delay != null) {
                val request = OneTimeWorkRequest.Builder(ClipboardExpiryWorker::class.java)
                    .addTag(deadline)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .build()
                manager.enqueueUniqueWork(deadline, ExistingWorkPolicy.REPLACE, request).result.get()
            } else if (!retry) {
                manager.cancelUniqueWork(deadline).result.get()
            }
            if (retry) Result.retry() else Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
