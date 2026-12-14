package sg.eventradar.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import sg.eventradar.app.R
import sg.eventradar.app.data.Repo
import sg.eventradar.app.ui.MainActivity
import sg.eventradar.app.ui.whenText
import sg.eventradar.core.EligibilityChecker
import sg.eventradar.core.EligibilityStatus
import sg.eventradar.core.EngineState
import sg.eventradar.core.Event
import java.util.concurrent.TimeUnit

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        return try {
            Repo.refresh(applicationContext, force = inputData.getBoolean("force", false))
            Result.success()
        } catch (t: Throwable) {
            android.util.Log.w("EventRadar", "Refresh failed", t)
            Result.retry()
        }
    }

    companion object {
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every 15 minutes, the shortest interval Android allows for background work. */
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).setConstraints(net).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("radar", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(context: Context, force: Boolean) {
            val req = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(net)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(androidx.work.workDataOf("force" to force))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("radar-now", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

object Notifier {
    const val CH_NEW = "new_events"
    const val CH_REMIND = "reminders"
    const val EXTRA_EVENT = "event_id"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_NEW, "New career events", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "As soon as a relevant event first appears anywhere"
        })
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "The day before events you saved"
        })
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, eventId: String?, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (eventId != null) i.putExtra(EXTRA_EVENT, eventId)
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun afterRefresh(context: Context, newEvents: List<Event>, state: EngineState) {
        val user = Repo.user.value
        val nm = NotificationManagerCompat.from(context)
        val canPost = user.notificationsOn && allowed(context)
        val now = System.currentTimeMillis()

        val profile = Repo.profile.value
        val relevant = newEvents.filter { it.score >= user.alertMinScore && it.id !in user.hidden }
            .filter { profile.isEmpty || EligibilityChecker.check(it, profile).status != EligibilityStatus.NOT_ELIGIBLE }
            .sortedByDescending { it.score }

        if (!user.baselineDone) {
            // First run: everything is "new", so send one summary instead of dozens of alerts.
            Repo.updateUser { it.copy(baselineDone = true) }
            val count = state.events.values.count { it.score >= user.alertMinScore }
            if (canPost && count > 0) nm.notify(1, NotificationCompat.Builder(context, CH_NEW)
                .setSmallIcon(R.drawable.ic_stat_radar)
                .setContentTitle("Event Radar is live")
                .setContentText("Found $count career events. From now on you'll hear about new ones the moment they appear.")
                .setContentIntent(open(context, null, 1)).setAutoCancel(true).build())
        } else if (canPost) {
            relevant.take(8).forEach { e ->
                val text = listOfNotNull(e.startMs?.let { whenText(e) }, e.venueName, e.priceText).joinToString(" · ")
                val why = e.gains.take(2).joinToString("  ") { it.type.emoji + " " + it.type.label }
                nm.notify(e.id.hashCode(), NotificationCompat.Builder(context, CH_NEW)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle(e.title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$why\nFirst spotted on ${e.sources.firstOrNull()?.sourceName ?: "the web"}"))
                    .setSubText("New · match ${e.score}")
                    .setGroup("new")
                    .setContentIntent(open(context, e.id, e.id.hashCode()))
                    .setAutoCancel(true).build())
            }
            if (relevant.size > 1) nm.notify(2, NotificationCompat.Builder(context, CH_NEW)
                .setSmallIcon(R.drawable.ic_stat_radar)
                .setContentTitle("${relevant.size} new career events")
                .setGroup("new").setGroupSummary(true)
                .setContentIntent(open(context, null, 2)).setAutoCancel(true).build())
        }

        // Day-before reminders for saved events.
        val soon = state.events.values.filter { e ->
            e.id in user.kept && e.id !in user.reminded && e.startMs != null && e.startMs!! - now in 0..(26 * 3600_000L)
        }
        if (soon.isNotEmpty()) {
            if (canPost) soon.forEach { e ->
                nm.notify(("r" + e.id).hashCode(), NotificationCompat.Builder(context, CH_REMIND)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle("Coming up: ${e.title}")
                    .setContentText(listOfNotNull(whenText(e), e.venueName).joinToString(" · "))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(
                        listOfNotNull(whenText(e), e.venueName).joinToString(" · ") + "\n" + e.prep.take(3).joinToString("\n") { "• $it" }))
                    .setContentIntent(open(context, e.id, ("r" + e.id).hashCode()))
                    .setAutoCancel(true).build())
            }
            Repo.updateUser { u -> u.copy(reminded = u.reminded + soon.map { it.id }) }
        }
    }
}
