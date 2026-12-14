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
import sg.eventradar.core.Personal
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
    const val CH_NEW = "daily_picks"
    const val CH_REMIND = "reminders"
    const val EXTRA_EVENT = "event_id"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_NEW, "Daily picks", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "One summary a day of new events that match you"
        })
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Registration opening and the day before events you're going to"
        })
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, eventId: String?, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (eventId != null) i.putExtra(EXTRA_EVENT, eventId)
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    const val EXTRA_TAB = "tab"

    private fun openTab(context: Context, tab: String, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(EXTRA_TAB, tab)
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun wanted(e: Event): Boolean = Repo.wanted(e)

    @android.annotation.SuppressLint("MissingPermission")
    fun afterRefresh(context: Context, newEvents: List<Event>, state: EngineState, regOpened: List<Event> = emptyList()) {
        val user = Repo.user.value
        val nm = NotificationManagerCompat.from(context)
        val canPost = user.notificationsOn && allowed(context)
        val now = System.currentTimeMillis()

        if (!user.baselineDone) {
            // First scan: everything is "new". Start the daily summary from here.
            Repo.updateUser { it.copy(baselineDone = true, lastDigestMs = now) }
            return
        }

        // Optional instant alerts for top matches only.
        if (canPost && user.instantTopAlerts) {
            newEvents.filter { wanted(it) && Personal.match(it, Repo.profile.value).score >= sg.eventradar.core.CareerScorer.TOP }.take(3).forEach { e ->
                nm.notify(e.id.hashCode(), NotificationCompat.Builder(context, CH_NEW)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle(e.title)
                    .setContentText(listOfNotNull(whenText(e), e.venueName).joinToString(" · "))
                    .setContentIntent(open(context, e.id, e.id.hashCode())).setAutoCancel(true).build())
            }
        }

        // One summary a day: everything that popped up since the last one that the user would like.
        val today = java.time.LocalDate.now(sg.eventradar.core.SGT)
        val lastDay = java.time.Instant.ofEpochMilli(user.lastDigestMs).atZone(sg.eventradar.core.SGT).toLocalDate()
        val hour = java.time.LocalTime.now(sg.eventradar.core.SGT).hour
        if (user.digestOn && lastDay.isBefore(today) && hour >= user.digestHour) {
            val picks = state.events.values.filter { it.firstSeenMs > user.lastDigestMs && wanted(it) }
                .sortedByDescending { Personal.match(it, Repo.profile.value).score }
            if (canPost && picks.isNotEmpty()) {
                val style = NotificationCompat.InboxStyle()
                picks.take(5).forEach { style.addLine("${it.title} · ${whenText(it)}") }
                if (picks.size > 5) style.setSummaryText("+${picks.size - 5} more")
                nm.notify(3, NotificationCompat.Builder(context, CH_NEW)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle("${picks.size} new event${if (picks.size == 1) "" else "s"} you might like")
                    .setContentText(picks.take(2).joinToString(" · ") { it.title })
                    .setStyle(style)
                    .setContentIntent(openTab(context, "foryou", 3)).setAutoCancel(true).build())
            }
            Repo.updateUser { it.copy(lastDigestMs = now, forYouBadge = if (canPost) picks.size else 0) }
        }

        // Registration just opened for an event the user saved or would like (e.g. Hack&Roll).
        if (canPost && user.registrationAlertsOn) regOpened.filter { it.id in user.kept || wanted(it) }.take(3).forEach { e ->
            nm.notify(("o" + e.id).hashCode(), NotificationCompat.Builder(context, CH_REMIND)
                .setSmallIcon(R.drawable.ic_stat_radar)
                .setContentTitle("Registration is open: ${e.title}")
                .setContentText(whenText(e) + " · register early")
                .setContentIntent(open(context, e.id, ("o" + e.id).hashCode())).setAutoCancel(true).build())
        }

        // Day-before reminders for events marked Going.
        val soon = state.events.values.filter { e ->
            e.id in user.going && e.id !in user.reminded && e.startMs != null && e.startMs!! - now in 0..(26 * 3600_000L)
        }
        if (soon.isNotEmpty()) {
            if (canPost && user.remindersOn) soon.forEach { e ->
                nm.notify(("r" + e.id).hashCode(), NotificationCompat.Builder(context, CH_REMIND)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle("Tomorrow: ${e.title}")
                    .setContentText(listOfNotNull(whenText(e), e.venueName).joinToString(" · "))
                    .setContentIntent(open(context, e.id, ("r" + e.id).hashCode()))
                    .setAutoCancel(true).build())
            }
            Repo.updateUser { u -> u.copy(reminded = u.reminded + soon.map { it.id }) }
        }
    }
}
