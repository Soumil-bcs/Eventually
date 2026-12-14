package sg.eventradar.app.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import sg.eventradar.app.data.Repo
import sg.eventradar.app.work.Notifier
import sg.eventradar.app.work.RefreshWorker
import sg.eventradar.core.CareerScorer

class EventRadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Notifier.createChannels(this)
        RefreshWorker.schedule(this)
    }
}

class MainActivity : ComponentActivity() {
    private val openEvent = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.init(this)
        openEvent.value = intent?.getStringExtra(Notifier.EXTRA_EVENT)
        handleShare(intent)
        setContent { RadarTheme { AppRoot(openEvent.value) { openEvent.value = it } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifier.EXTRA_EVENT)?.let { openEvent.value = it }
        handleShare(intent)
    }

    /** An email or text shared from Outlook, Gmail, Telegram etc.: find the event in it. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: ""
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: ""
        if (subject.isBlank() && text.isBlank()) return
        intent.action = null // handle once
        Toast.makeText(this, "Looking for the event…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val id = runCatching { Repo.ingestShared(this@MainActivity, subject, text) }.getOrNull()
            if (id != null) openEvent.value = id
            else Toast.makeText(this@MainActivity, "Couldn't find an event with a date in that", Toast.LENGTH_LONG).show()
        }
    }
}

private enum class Tab(val label: String) { DISCOVER("Discover"), SAVED("Saved"), PLACES("Places"), SOURCES("You") }

@Composable
private fun AppRoot(detailId: String?, setDetail: (String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by Repo.engineState.collectAsState()
    val user by Repo.user.collectAsState()
    val refreshing by Repo.refreshing.collectAsState()
    val profile by Repo.profile.collectAsState()
    val eligibility by Repo.eligibility.collectAsState()
    val mail by Repo.mail.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.DISCOVER) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Refresh on open if the last run is more than 10 minutes old.
        if (System.currentTimeMillis() - engine.lastRunMs > 10 * 60_000L) scope.launch { runCatching { Repo.refresh(ctx) } }
    }

    val events = remember(engine) { engine.events.values.toList() }
    val detail = detailId?.let { engine.events[it] }
    val newCount = events.count { isNew(it, user) && it.score >= CareerScorer.MIN_SHOWN && it.id !in user.hidden }

    fun toggleInterested(id: String) = Repo.updateUser { u ->
        if (id in u.interested || id in u.going) u.copy(interested = u.interested - id, going = u.going - id) else u.copy(interested = u.interested + id)
    }
    fun open(id: String) { Repo.updateUser { it.copy(opened = it.opened + id) }; setDetail(id) }

    if (detail != null) {
        BackHandler { setDetail(null) }
        DetailScreen(
            e = detail, user = user,
            onBack = { setDetail(null) },
            onToggleInterested = { toggleInterested(detail.id) },
            onToggleGoing = {
                Repo.updateUser { u -> if (detail.id in u.going) u.copy(going = u.going - detail.id) else u.copy(going = u.going + detail.id, interested = u.interested + detail.id) }
            },
            onHide = { Repo.updateUser { it.copy(hidden = it.hidden + detail.id) } },
            onTogglePrep = { i ->
                Repo.updateUser { u ->
                    val cur = u.prepDone[detail.id] ?: emptySet()
                    u.copy(prepDone = u.prepDone + (detail.id to if (i in cur) cur - i else cur + i))
                }
            },
            onNote = { n -> Repo.updateUser { it.copy(notes = it.notes + (detail.id to n)) } },
            eligibility = eligibility[detail.id],
            hasProfile = !profile.isEmpty,
            onEditProfile = { setDetail(null); tab = Tab.SOURCES },
            regFields = profile.registrationFields(),
        )
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = {
                            val icon = when (t) {
                                Tab.DISCOVER -> Icons.Filled.Explore
                                Tab.SAVED -> Icons.Filled.Bookmarks
                                Tab.PLACES -> Icons.Filled.Place
                                Tab.SOURCES -> Icons.Filled.Person
                            }
                            if (t == Tab.DISCOVER && newCount > 0) BadgedBox(badge = { Badge(containerColor = Orange) { Text("$newCount") } }) { Icon(icon, t.label) }
                            else Icon(icon, t.label)
                        },
                        label = { Text(t.label, fontWeight = FontWeight.SemiBold) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Orange, selectedTextColor = Orange, indicatorColor = Orange.copy(alpha = 0.12f)),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).statusBarsPadding()) {
            when (tab) {
                Tab.DISCOVER -> DiscoverScreen(events, user, refreshing, engine.lastRunMs,
                    onRefresh = { scope.launch { runCatching { Repo.refresh(ctx, force = false) } } },
                    onOpen = { open(it.id) }, onToggleSave = { toggleInterested(it.id) },
                    eligibility = eligibility, hasProfile = !profile.isEmpty)
                Tab.SAVED -> SavedScreen(events, user, onOpen = { open(it.id) }, onToggleSave = { toggleInterested(it.id) })
                Tab.PLACES -> PlacesScreen(events, user, onOpen = { open(it.id) })
                Tab.SOURCES -> SourcesScreen(
                    state = engine, sources = Repo.sources(), user = user, refreshing = refreshing,
                    onToggleSource = { id -> Repo.updateUser { u -> u.copy(disabledSources = if (id in u.disabledSources) u.disabledSources - id else u.disabledSources + id) } },
                    onAlertScore = { s -> Repo.updateUser { it.copy(alertMinScore = s) } },
                    onNotifications = { on -> Repo.updateUser { it.copy(notificationsOn = on) } },
                    onRefreshAll = { RefreshWorker.runNow(ctx, force = true) },
                    header = {
                        ProfileAndDataSection(
                            profile = profile,
                            onSave = { Repo.saveProfile(it) },
                            onDeleteProfile = { Repo.deleteProfile() },
                            onClearActivity = { Repo.clearActivity() },
                            onDeleteEverything = { Repo.deleteEverything() },
                        )
                        EmailSection(mail, user)
                    },
                )
            }
        }
    }
}
