package sg.eventradar.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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

/** What the user has done in the app. Stored on the phone only. */
@Serializable
data class UserState(
    val interested: Set<String> = emptySet(),
    val going: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val opened: Set<String> = emptySet(),
    val prepDone: Map<String, Set<Int>> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    val reminded: Set<String> = emptySet(),
    val disabledSources: Set<String> = emptySet(),
    val alertMinScore: Int = 30,
    val notificationsOn: Boolean = true,
    val baselineDone: Boolean = false,
) {
    val kept: Set<String> get() = interested + going
}

object Repo {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private lateinit var dir: File
    private val runLock = Mutex()
    private val engine = RadarEngine(OkHttpFetcher(), log = { android.util.Log.i("EventRadar", it) })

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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            dir = context.filesDir
            _engine.value = read("engine.json") ?: EngineState()
            _user.value = read("user.json") ?: UserState()
            _profile.value = SecureStore.read(File(dir, "profile.bin"))
                ?.let { runCatching { json.decodeFromString<Profile>(it) }.getOrNull() } ?: Profile()
            // Keep eligibility verdicts up to date whenever events or the profile change.
            combine(_engine, _profile) { st, p -> st.events.mapValues { (_, e) -> EligibilityChecker.check(e, p) } }
                .onEach { _eligibility.value = it }
                .launchIn(scope)
            loaded = true
        }
    }

    private inline fun <reified T> read(name: String): T? = runCatching {
        File(dir, name).takeIf { it.exists() }?.readText()?.let { json.decodeFromString<T>(it) }
    }.onFailure { android.util.Log.w("EventRadar", "Could not read $name", it) }.getOrNull()

    private inline fun <reified T> write(name: String, value: T) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(json.encodeToString(kotlinx.serialization.serializer<T>(), value))
        tmp.renameTo(File(dir, name))
    }

    fun saveProfile(p: Profile) {
        _profile.value = p
        synchronized(this) { SecureStore.write(File(dir, "profile.bin"), json.encodeToString(Profile.serializer(), p)) }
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
            dir.listFiles()?.forEach { it.deleteRecursively() }
            SecureStore.destroyKey()
            _profile.value = Profile()
            _user.value = UserState()
            _engine.value = EngineState()
        }
    }

    fun sources(): List<SourceConfig> {
        val off = _user.value.disabledSources
        return DefaultSources.all.map { if (it.id in off) it.copy(enabled = false) else it }
    }

    fun updateUser(change: (UserState) -> UserState) {
        _user.update(change)
        synchronized(this) { write("user.json", _user.value) }
    }

    /** Fetches due sources (or all when [force]) and sends alerts. Safe to call from the worker and the UI at once. */
    suspend fun refresh(context: Context, force: Boolean = false): Int = withContext(Dispatchers.IO) {
        init(context)
        if (!runLock.tryLock()) return@withContext 0 // a refresh is already running
        try {
            _refreshing.value = true
            val result = engine.run(_engine.value, sources(), force = force, keepIds = _user.value.kept)
            _engine.value = result.state
            synchronized(this@Repo) { write("engine.json", result.state) }
            Notifier.afterRefresh(context, result.newEvents, result.state)
            result.newEvents.size
        } finally {
            _refreshing.value = false
            runLock.unlock()
        }
    }
}
