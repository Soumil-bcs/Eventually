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
import sg.eventradar.app.data.NewAlertMode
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
        // Scheduled checks rest overnight and slow to once every 5 hours in battery saver.
        // Checks the user asks for (the refresh buttons) always run.
        if (inputData.getBoolean("periodic", false)) {
            Repo.backgroundSkipReason(applicationContext)?.let { why ->
                android.util.Log.i("EventRadar", "Background check skipped: $why")
                return Result.success()
            }
        }
        return try {
            Repo.refresh(applicationContext, force = inputData.getBoolean("force", false))
            // Also look for a newer version of the app, and say so once per version.
            sg.eventradar.app.data.Updater.check(applicationContext)?.let { Notifier.updateAvailable(applicationContext, it) }
            Result.success()
        } catch (t: Throwable) {
            android.util.Log.w("EventRadar", "Refresh failed", t)
            Result.retry()
        }
    }

    companion object {
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /**
         * Runs at the chosen interval, only with a connection and never when the battery is low.
         * Android also batches it with other apps' work, so the phone wakes up less.
         */
        fun schedule(context: Context) {
            val mode = Repo.user.value.checkMode
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(mode.minutes, TimeUnit.MINUTES, (mode.minutes / 3).coerceAtLeast(5), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .setInputData(androidx.work.workDataOf("periodic" to true))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("radar", ExistingPeriodicWorkPolicy.UPDATE, req)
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
    const val CH_EARLY = "dont_miss"
    const val CH_UPDATE = "app_updates"
    const val EXTRA_EVENT = "event_id"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_UPDATE, "App updates", NotificationManager.IMPORTANCE_LOW).apply {
            description = "When a new version of Eventually is ready to install"
        })
        nm.createNotificationChannel(NotificationChannel(CH_NEW, "New events", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "New events that match you"
        })
        nm.createNotificationChannel(NotificationChannel(CH_EARLY, "Don't miss", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Important events with limited places, sent the moment they're found"
        })
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Saved events: registration opening, places, cancellations and the day before"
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

    /** "Eventually 0.1.23 is ready": once per version, opens the app where the Update now button is. */
    fun updateAvailable(context: Context, r: sg.eventradar.core.Updates.Release) {
        if (!allowed(context) || !sg.eventradar.app.data.Updater.shouldNotify(context, r.version)) return
        val text = r.changes.take(3).joinToString("\n").ifBlank { "Open Eventually and tap Update now. It takes under a minute." }
        post(context, NotificationManagerCompat.from(context), 9001, CH_UPDATE, "Eventually ${r.version} is ready to install", text, open(context, null, 9001))
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(context: Context, nm: NotificationManagerCompat, id: Int, channel: String, title: String, text: String, intent: PendingIntent) {
        nm.notify(id, NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_radar)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(intent).setAutoCancel(true).build())
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun afterRefresh(
        context: Context,
        newEvents: List<Event>,
        state: EngineState,
        regOpened: List<Event> = emptyList(),
        regChanged: List<Pair<sg.eventradar.core.RegStatus, Event>> = emptyList(),
    ) {
        val user = Repo.user.value
        val profile = Repo.profile.value
        val nm = NotificationManagerCompat.from(context)
        val canPost = user.notificationsOn && allowed(context)
        val now = System.currentTimeMillis()
        fun meta(e: Event) = listOfNotNull(whenText(e), e.venueName).joinToString(" · ")

        if (!user.baselineDone) {
            // First scan: everything is "new". Start the daily summary from here.
            Repo.updateUser { it.copy(baselineDone = true, lastDigestMs = now) }
            return
        }

        // Don't miss: important limited-place events, straight away, whatever the daily setting.
        val early = if (user.dontMissAlerts) newEvents.filter { sg.eventradar.core.DontMiss.matches(it) && Repo.wanted(it) } else emptyList()
        if (canPost) early.sortedByDescending { Personal.match(it, profile).score }.take(3).forEach { e ->
            post(context, nm, ("e" + e.id).hashCode(), CH_EARLY, "Apply early: ${e.title}",
                listOfNotNull(sg.eventradar.core.DontMiss.reason(e), meta(e)).joinToString("\n"), open(context, e.id, ("e" + e.id).hashCode()))
        }
        val earlyIds = early.map { it.id }.toSet()

        when (user.newAlertMode) {
            // One notification for each new event that passes the user's rules, as soon as it's found.
            NewAlertMode.EACH -> {
                val picks = newEvents.filter { it.id !in earlyIds && Repo.alertable(it) }.sortedByDescending { Personal.match(it, profile).score }
                if (canPost) {
                    picks.take(4).forEach { e -> post(context, nm, e.id.hashCode(), CH_NEW, e.title, meta(e), open(context, e.id, e.id.hashCode())) }
                    if (picks.size > 4) post(context, nm, 4, CH_NEW, "${picks.size - 4} more new events for you", picks.drop(4).take(3).joinToString(" · ") { it.title }, openTab(context, "foryou", 4))
                }
                if (picks.isNotEmpty()) Repo.updateUser { it.copy(forYouBadge = it.forYouBadge + if (canPost) picks.size else 0, lastDigestMs = now) }
            }
            // One summary a day: everything found since the last one that passes the user's rules.
            NewAlertMode.DAILY -> {
                val today = java.time.LocalDate.now(sg.eventradar.core.SGT)
                val lastDay = java.time.Instant.ofEpochMilli(user.lastDigestMs).atZone(sg.eventradar.core.SGT).toLocalDate()
                val hour = java.time.LocalTime.now(sg.eventradar.core.SGT).hour
                if (lastDay.isBefore(today) && hour >= user.digestHour) {
                    val picks = state.events.values.filter { it.firstSeenMs > user.lastDigestMs && Repo.alertable(it) }
                        .sortedByDescending { Personal.match(it, profile).score }
                    if (canPost && picks.isNotEmpty()) {
                        val style = NotificationCompat.InboxStyle()
                        picks.take(5).forEach { style.addLine("${it.title} · ${whenText(it)}") }
                        if (picks.size > 5) style.setSummaryText("and ${picks.size - 5} more")
                        nm.notify(3, NotificationCompat.Builder(context, CH_NEW)
                            .setSmallIcon(R.drawable.ic_stat_radar)
                            .setContentTitle(if (picks.size == 1) "1 new event for you" else "${picks.size} new events for you")
                            .setContentText(picks.take(2).joinToString(" · ") { it.title })
                            .setStyle(style)
                            .setContentIntent(openTab(context, "foryou", 3)).setAutoCancel(true).build())
                    }
                    Repo.updateUser { it.copy(lastDigestMs = now, forYouBadge = if (canPost) picks.size else 0) }
                }
            }
            NewAlertMode.NONE -> {}
        }

        // Changes to saved events: almost full, fully booked, places opened up again, cancelled.
        if (canPost) regChanged.filter { (_, e) -> e.id in user.kept && (e.startMs ?: Long.MAX_VALUE) > now }.take(4).forEach { (before, e) ->
            val going = e.id in user.going
            val full = setOf(sg.eventradar.core.RegStatus.SOLD_OUT, sg.eventradar.core.RegStatus.WAITLIST, sg.eventradar.core.RegStatus.CLOSED)
            val msg: Pair<String, String>? = when {
                e.registration == sg.eventradar.core.RegStatus.CANCELLED && user.savedCancelAlerts -> "Cancelled: ${e.title}" to "The organiser has cancelled this event."
                !user.savedSeatAlerts || going -> null
                e.registration == sg.eventradar.core.RegStatus.NEAR_CAPACITY && before !in full -> "Almost full: ${e.title}" to "Register soon to get a place. ${meta(e)}"
                e.registration in full && before !in full -> "Fully booked: ${e.title}" to "You can still join the waitlist if there is one."
                before in full && sg.eventradar.core.Availability.canBook(e) -> "Places opened up: ${e.title}" to "Register now before they go. ${meta(e)}"
                else -> null
            }
            if (msg != null) post(context, nm, ("c" + e.id).hashCode(), CH_REMIND, msg.first, msg.second, open(context, e.id, ("c" + e.id).hashCode()))
        }

        // Registration just opened for an event the user saved (or, unless new-event alerts are off, would like).
        if (canPost && user.registrationAlertsOn) regOpened.filter { it.id in user.kept || (user.newAlertMode != NewAlertMode.NONE && Repo.alertable(it)) }.take(3).forEach { e ->
            post(context, nm, ("o" + e.id).hashCode(), CH_REMIND, "Registration is open: ${e.title}", whenText(e) + " · register early", open(context, e.id, ("o" + e.id).hashCode()))
        }

        // Day-before reminders for events marked Going.
        val soon = state.events.values.filter { e ->
            e.id in user.going && e.id !in user.reminded && e.startMs != null && e.startMs!! - now in 0..(26 * 3600_000L)
        }
        if (soon.isNotEmpty()) {
            if (canPost && user.remindersOn) soon.forEach { e ->
                nm.notify(("r" + e.id).hashCode(), NotificationCompat.Builder(context, CH_REMIND)
                    .setSmallIcon(R.drawable.ic_stat_radar)
                    .setContentTitle("Starting ${sg.eventradar.app.ui.countdown(e.startMs!!)}: ${e.title}")
                    .setContentText(listOfNotNull(whenText(e), e.venueName).joinToString(" · "))
                    .setContentIntent(open(context, e.id, ("r" + e.id).hashCode()))
                    .setAutoCancel(true).build())
            }
            Repo.updateUser { u -> u.copy(reminded = u.reminded + soon.map { it.id }) }
        }
    }
}
