package sg.eventradar.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import sg.eventradar.app.work.Notifier
import sg.eventradar.core.DefaultSources
import sg.eventradar.core.EligibilityChecker
import sg.eventradar.core.EligibilityResult
import sg.eventradar.core.Profile
import sg.eventradar.core.EngineState
import sg.eventradar.core.OkHttpFetcher
import sg.eventradar.core.RadarEngine
import sg.eventradar.core.SourceConfig
import java.io.File

@Serializable
enum class ThemeMode(val label: String) { SYSTEM("Same as my phone"), LIGHT("Light"), DARK("Dark"), AMOLED("Pure black") }

/** How often Eventually checks in the background: a trade-off between speed and battery or data. */
@Serializable
enum class CheckMode(val minutes: Long, val thrift: Int, val label: String, val about: String) {
    FAST(15, 1, "As fast as possible", "Every 15 minutes. Uses the most battery and data."),
    BALANCED(30, 2, "Balanced", "Every 30 minutes, with fewer page reads. Recommended."),
    SAVER(120, 6, "Battery saver", "Every 2 hours. Best for older phones or small data plans."),
}

/** How the user hears about newly found events. */
@Serializable
enum class NewAlertMode { DAILY, EACH, NONE }

/** What the user has done in the app. Stored on the phone only. */
@Serializable
data class UserState(
    val onboarded: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showIneligible: Boolean = false,
    val showLowMatches: Boolean = false,
    /** One notification a day listing yesterday's good matches. */
    val digestOn: Boolean = true,
    val digestHour: Int = 8,
    val lastDigestMs: Long = 0,
    /** Also alert straight away for top matches (off by default: one notification a day). */
    val instantTopAlerts: Boolean = false,
    val remindersOn: Boolean = true,
    val registrationAlertsOn: Boolean = true,
    val interested: Set<String> = emptySet(),
    val going: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val opened: Set<String> = emptySet(),
    val prepDone: Map<String, Set<Int>> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    val reminded: Set<String> = emptySet(),
    val disabledSources: Set<String> = emptySet(),
    /** Sources that are off by default but the user turned on. */
    val extraSources: Set<String> = emptySet(),
    val alertMinScore: Int = 40,
    val notificationsOn: Boolean = true,
    val baselineDone: Boolean = false,
    val mailLastUid: Long = 0,
    val mailLastCheckMs: Long = 0,
    val mailLastError: String? = null,
    val mailEventsFound: Int = 0,
    /** Picks from the last daily notification that the user hasn't looked at yet (badge on For you). */
    val forYouBadge: Int = 0,
    val newAlertMode: NewAlertMode = NewAlertMode.DAILY,
    val alertRules: sg.eventradar.core.AlertRules = sg.eventradar.core.AlertRules(),
    /** Saved events: almost full, now fully booked, or places opened up again. */
    val savedSeatAlerts: Boolean = true,
    val savedCancelAlerts: Boolean = true,
    /** Show events that are fully booked or closed in Discover and For you. */
    val showFull: Boolean = false,
    val swipeHintSeen: Boolean = false,
    /** Instant alert when an important, limited-place event appears (Don't miss). */
    val dontMissAlerts: Boolean = true,
    /** "Ignore all" on Don't miss: events found before this time are cleared from that tab. */
    val dontMissIgnoredMs: Long = 0,
    val checkMode: CheckMode = CheckMode.BALANCED,
    /** No background checks overnight, from [quietStart] to [quietEnd] o'clock (Singapore time). */
    val nightPause: Boolean = true,
    val quietStart: Int = 1,
    val quietEnd: Int = 7,
    /** Put events marked Going into the phone's calendar automatically. */
    val autoCalendar: Boolean = false,
    /** Event id -> id of the entry Eventually added to the phone's calendar. */
    val calendarIds: Map<String, Long> = emptyMap(),
    val permsBannerDismissedMs: Long = 0,
    val discoverSort: String = "DATE",
) {
    val kept: Set<String> get() = interested + going
}

object Repo {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private lateinit var dir: File
    private val runLock = Mutex()
    private lateinit var engine: RadarEngine

    private val _engine = MutableStateFlow(EngineState())
    val engineState: StateFlow<EngineState> = _engine
    private val _user = MutableStateFlow(UserState())
    val user: StateFlow<UserState> = _user
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    private val _profile = MutableStateFlow(Profile())
    /** Private: stored encrypted on the phone only. */
    val profile: StateFlow<Profile> = _profile
    private val _eligibility = MutableStateFlow<Map<String, EligibilityResult>>(emptyMap())
    val eligibility: StateFlow<Map<String, EligibilityResult>> = _eligibility
    private val _matches = MutableStateFlow<Map<String, sg.eventradar.core.Personal.Match>>(emptyMap())
    /** Personal match per event (career score adjusted for the user's interests and free times). */
    val matches: StateFlow<Map<String, sg.eventradar.core.Personal.Match>> = _matches
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class Derived(
        val eligibility: Map<String, EligibilityResult>,
        val matches: Map<String, sg.eventradar.core.Personal.Match>,
        val dontMiss: Map<String, String>,
        val travel: Map<String, Int>,
    )
    private val _dontMiss = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Event id -> why to apply early, for events in Don't miss. */
    val dontMiss: StateFlow<Map<String, String>> = _dontMiss
    private val _travel = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Event id -> minutes from the user's campus. */
    val travel: StateFlow<Map<String, Int>> = _travel

    private val _mail = MutableStateFlow<MailAccount?>(null)
    /** Login for the forwarding-only inbox; encrypted on the phone. */
    val mail: StateFlow<MailAccount?> = _mail

    @Volatile private var loaded = false
    private lateinit var app: Context

    private val _backup = MutableStateFlow<Backup.Config?>(null)
    /** Where the encrypted copy of the user's data is kept, if they chose a folder. */
    val backup: StateFlow<Backup.Config?> = _backup

    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            dir = context.filesDir
            app = context.applicationContext
            // A small disk cache lets servers answer "not changed" instead of sending whole pages again.
            val client = okhttp3.OkHttpClient.Builder()
                .cache(okhttp3.Cache(File(context.cacheDir, "http"), 8L * 1024 * 1024))
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            engine = RadarEngine(OkHttpFetcher(client), threads = 4, log = { android.util.Log.i("EventRadar", it) })
            _backup.value = Backup.config(dir)
            _engine.value = read("engine.json") ?: EngineState()
            _user.value = read("user.json") ?: UserState()
            _profile.value = SecureStore.read(File(dir, "profile.bin"))
                ?.let { runCatching { json.decodeFromString<Profile>(it) }.getOrNull() } ?: Profile()
            _mail.value = SecureStore.read(File(dir, "mail.bin"))?.let { runCatching { json.decodeFromString<MailAccount>(it) }.getOrNull() }
            // Keep eligibility verdicts up to date whenever events or the profile change.
            // Heavy text checks run once per change, off the main thread; screens only read the results.
            combine(_engine, _profile) { st, p ->
                val now = System.currentTimeMillis()
                Derived(
                    st.events.mapValues { (_, e) -> EligibilityChecker.check(e, p) },
                    st.events.mapValues { (_, e) -> sg.eventradar.core.Personal.match(e, p) },
                    st.events.values.mapNotNull { e -> sg.eventradar.core.DontMiss.reason(e, now)?.let { e.id to it } }.toMap(),
                    st.events.values.mapNotNull { e -> sg.eventradar.core.Travel.minutes(e, p.university)?.let { e.id to it } }.toMap(),
                )
            }.onEach { d -> _eligibility.value = d.eligibility; _matches.value = d.matches; _dontMiss.value = d.dontMiss; _travel.value = d.travel }
                .flowOn(Dispatchers.Default)
                .launchIn(scope)
            // Copy changes to the backup folder a few seconds after they happen.
            scope.launch {
                combine(_user, _profile) { u, p -> u to p }.collectLatest { (u, p) ->
                    kotlinx.coroutines.delay(3_000)
                    if (Backup.config(dir) != null) withContext(Dispatchers.IO) {
                        Backup.write(app, u, p)
                        _backup.value = Backup.config(dir)
                    }
                }
            }
            loaded = true
        }
    }

    private inline fun <reified T> read(name: String): T? = runCatching {
        File(dir, name).takeIf { it.exists() }?.readText()?.let { json.decodeFromString<T>(it) }
    }.onFailure {
        // Never silently throw data away: keep the unreadable file next to the new one.
        android.util.Log.w("EventRadar", "Could not read $name", it)
        runCatching { File(dir, name).copyTo(File(dir, "$name.unreadable"), overwrite = true) }
    }.getOrNull()

    suspend fun enableBackup(tree: android.net.Uri, password: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            Backup.enable(app, tree, password)
            Backup.write(app, _user.value, _profile.value)
            _backup.value = Backup.config(dir)
            _backup.value?.lastError
        }.getOrElse { it.message ?: "Couldn't use that folder" }
    }

    fun disableBackup() {
        Backup.disable(app)
        _backup.value = null
    }

    /** Restores details and saved events from a backup folder, then keeps backing up there. Returns an error, or null. */
    suspend fun restoreBackup(tree: android.net.Uri, password: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val b = Backup.read(app, tree, password)
            saveProfile(b.profile)
            val cur = _user.value
            updateUser {
                b.user.copy(
                    onboarded = true, baselineDone = cur.baselineDone, lastDigestMs = cur.lastDigestMs,
                    mailLastUid = 0, mailLastCheckMs = 0, mailLastError = null, forYouBadge = 0,
                )
            }
            Backup.enable(app, tree, password)
            Backup.write(app, _user.value, _profile.value)
            _backup.value = Backup.config(dir)
            null
        }.getOrElse { it.message ?: "Couldn't restore" }
    }

    private inline fun <reified T> write(name: String, value: T) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(json.encodeToString(kotlinx.serialization.serializer<T>(), value))
        tmp.renameTo(File(dir, name))
    }

    fun saveProfile(p: Profile) {
        _profile.value = p
        synchronized(this) { SecureStore.write(File(dir, "profile.bin"), json.encodeToString(Profile.serializer(), p)) }
    }

    /** Tests the login, then saves it encrypted. Returns an error message, or null on success. */
    suspend fun connectMail(acc: MailAccount): String? = withContext(Dispatchers.IO) {
        MailReader.test(acc)?.let { return@withContext it }
        _mail.value = acc
        synchronized(this@Repo) { SecureStore.write(File(dir, "mail.bin"), json.encodeToString(MailAccount.serializer(), acc)) }
        updateUser { it.copy(mailLastUid = 0, mailLastCheckMs = 0, mailLastError = null, mailEventsFound = 0) }
        null
    }

    fun disconnectMail() {
        _mail.value = null
        File(dir, "mail.bin").delete()
        updateUser { it.copy(mailLastUid = 0, mailLastCheckMs = 0, mailLastError = null, mailEventsFound = 0) }
    }

    /** Reads an email or text shared from another app. Returns the id of the first event found. */
    suspend fun ingestShared(context: Context, subject: String, text: String): String? = withContext(Dispatchers.IO) {
        init(context)
        runLock.withLock {
            val msg = sg.eventradar.core.EmailMessage("share:" + (subject + text).hashCode(), "Shared", subject, text)
            val r = engine.ingestEmails(_engine.value, listOf(msg), sourceName = "Shared")
            _engine.value = r.state
            synchronized(this@Repo) { write("engine.json", r.state) }
            r.touchedIds.firstOrNull()
        }
    }

    private fun checkMail(): List<sg.eventradar.core.Event> {
        val acc = _mail.value ?: return emptyList()
        val u = _user.value
        return try {
            val batch = MailReader.fetch(acc, u.mailLastUid)
            val r = engine.ingestEmails(_engine.value, batch.messages, sourceName = "Email")
            _engine.value = r.state
            updateUser { it.copy(mailLastUid = batch.lastUid, mailLastCheckMs = System.currentTimeMillis(), mailLastError = null, mailEventsFound = it.mailEventsFound + r.touchedIds.size) }
            r.newEvents
        } catch (t: Throwable) {
            updateUser { it.copy(mailLastCheckMs = System.currentTimeMillis(), mailLastError = t.message ?: t.javaClass.simpleName) }
            emptyList()
        }
    }

    fun deleteProfile() {
        _profile.value = Profile()
        File(dir, "profile.bin").delete()
    }

    /** Saved events, Going, notes and checklists (keeps the event list). */
    fun clearActivity() = updateUser { it.copy(interested = emptySet(), going = emptySet(), hidden = emptySet(), opened = emptySet(), prepDone = emptyMap(), notes = emptyMap(), reminded = emptySet()) }

    /** Wipes everything the app has stored and destroys the encryption key. */
    fun deleteEverything() {
        synchronized(this) {
            runCatching { Backup.disable(app, deleteFile = true) }
            _backup.value = null
            dir.listFiles()?.forEach { it.deleteRecursively() }
            SecureStore.destroyKey()
            _mail.value = null
            _profile.value = Profile()
            _user.value = UserState()
            _engine.value = EngineState()
        }
    }

    fun sources(): List<SourceConfig> {
        val u = _user.value
        return DefaultSources.all.map {
            when {
                it.id in u.disabledSources -> it.copy(enabled = false)
                it.id in u.extraSources -> it.copy(enabled = true)
                else -> it
            }
        }
    }

    fun toggleSource(id: String) {
        val on = sources().firstOrNull { it.id == id }?.enabled ?: return
        updateUser { u ->
            if (on) u.copy(disabledSources = u.disabledSources + id, extraSources = u.extraSources - id)
            else u.copy(disabledSources = u.disabledSources - id, extraSources = u.extraSources + id)
        }
    }

    /** Would the user want this event: not hidden, a good enough personal match, and open to them unless they chose to see everything. */
    fun wanted(e: sg.eventradar.core.Event, u: UserState = _user.value, p: Profile = _profile.value): Boolean {
        if (e.id in u.hidden) return false
        // Use the results worked out in the background when they're for the current profile.
        val cached = p === _profile.value
        val score = (if (cached) _matches.value[e.id] else null) ?: sg.eventradar.core.Personal.match(e, p)
        if (score.score < u.alertMinScore) return false
        if (!u.showIneligible && !p.isEmpty) {
            val el = (if (cached) _eligibility.value[e.id] else null) ?: EligibilityChecker.check(e, p)
            if (el.status == sg.eventradar.core.EligibilityStatus.NOT_ELIGIBLE) return false
        }
        if (!u.showFull && !sg.eventradar.core.Availability.canBook(e)) return false
        return true
    }

    /** Would the user want a notification about this new event: wanted, and passes their notification rules. */
    fun alertable(e: sg.eventradar.core.Event, u: UserState = _user.value, p: Profile = _profile.value): Boolean {
        if (!wanted(e, u, p)) return false
        val elig = if (p.isEmpty) null else EligibilityChecker.check(e, p).status
        return u.alertRules.accepts(e, elig, sg.eventradar.core.Travel.minutes(e, p.university))
    }

    /** Less fetching on mobile data and in battery saver, on top of the chosen check mode. */
    private fun thrift(context: Context): Int {
        var t = _user.value.checkMode.thrift
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm?.isActiveNetworkMetered == true) t *= 2
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        if (pm?.isPowerSaveMode == true) t *= 2
        return t.coerceAtMost(8)
    }

    fun updateUser(change: (UserState) -> UserState) {
        _user.update(change)
        synchronized(this) { write("user.json", _user.value) }
    }

    fun batterySaverOn(context: Context): Boolean =
        context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true

    /** Why a background check should wait (night pause, battery saver), or null to go ahead. */
    fun backgroundSkipReason(context: Context, now: Long = System.currentTimeMillis()): String? {
        init(context)
        val u = _user.value
        return sg.eventradar.core.Pacing.skipReason(now, _engine.value.lastRunMs, batterySaverOn(context), u.nightPause, u.quietStart, u.quietEnd)
    }

    /** Fetches due sources (or all when [force]) and sends alerts. Safe to call from the worker and the UI at once. */
    suspend fun refresh(context: Context, force: Boolean = false): Int = withContext(Dispatchers.IO) {
        init(context)
        if (!runLock.tryLock()) return@withContext 0 // a refresh is already running
        try {
            _refreshing.value = true
            val result = engine.run(_engine.value, sources(), force = force, keepIds = _user.value.kept, thrift = if (force) 1 else thrift(context))
            _engine.value = result.state
            val fromMail = checkMail()
            synchronized(this@Repo) { write("engine.json", _engine.value) }
            val fresh = (result.newEvents + fromMail).distinctBy { it.id }
            Notifier.afterRefresh(context, fresh, _engine.value, result.registrationOpened, result.registrationChanged)
            fresh.size
        } finally {
            _refreshing.value = false
            runLock.unlock()
        }
    }
}
