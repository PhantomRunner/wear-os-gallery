package com.pixelwatchgallery.shared.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Daily check on an unmetered network. The watch also waits for its charger. */
class UpdateJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(parameters: JobParameters): Boolean {
        scope.launch {
            runCatching { UpdateRepository.get(applicationContext).runInBackground() }
                .onFailure { Log.w("GalleryUpdate", "Background update failed", it) }
            jobFinished(parameters, false)
        }
        return true
    }

    override fun onStopJob(parameters: JobParameters): Boolean = false
    override fun onDestroy() { scope.cancel() }

    internal companion object {
        private const val JOB = 6001

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB) != null) return
            scheduler.schedule(JobInfo.Builder(JOB, ComponentName(context, UpdateJobService::class.java))
                // Without a flex window Android starts the first run at once, in the middle of the app's launch.
                .setPeriodic(24 * 60 * 60 * 1000L, 6 * 60 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setRequiresBatteryNotLow(true)
                .setRequiresCharging(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
                .setPersisted(true)
                .build())
        }
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = UpdateRepository.get(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            updates.installFinished(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            return
        }
        val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        // Android blocks screens opened from the background. Offer the update again on the next visit.
        val shown = updates.visible && confirmation != null && runCatching {
            context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!shown) updates.installFinished(
            if (updates.visible) PackageInstaller.STATUS_FAILURE else PackageInstaller.STATUS_FAILURE_ABORTED, "Confirmation unavailable")
    }
}
