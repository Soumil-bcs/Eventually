package sg.eventradar.app.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.haze
import androidx.compose.animation.togetherWith
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import sg.eventradar.app.data.Repo
import sg.eventradar.app.data.ThemeMode
import sg.eventradar.app.work.Notifier
import sg.eventradar.app.work.RefreshWorker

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
    private val openTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.init(this)
        readIntent(intent)
        setContent {
            val user by Repo.user.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val dark = user.themeMode == ThemeMode.AMOLED || user.themeMode == ThemeMode.DARK || (user.themeMode == ThemeMode.SYSTEM && systemDark)
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            RadarTheme(user.themeMode) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(Modifier.fillMaxSize()) {
                        if (!LocalAmoled.current) BlobBackground()
                        AppRoot(openEvent.value, { openEvent.value = it }, openTab.value) { openTab.value = null }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        intent?.getStringExtra(Notifier.EXTRA_EVENT)?.let { openEvent.value = it }
        intent?.getStringExtra(Notifier.EXTRA_TAB)?.let { openTab.value = it; openEvent.value = null }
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

@Composable
private fun AppRoot(detailId: String?, setDetail: (String?) -> Unit, requestedTab: String?, tabHandled: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by Repo.engineState.collectAsState()
    val user by Repo.user.collectAsState()
    val refreshing by Repo.refreshing.collectAsState()
    val profile by Repo.profile.collectAsState()
    val eligibility by Repo.eligibility.collectAsState()
    val matches by Repo.matches.collectAsState()
    val mail by Repo.mail.collectAsState()
    var tab by rememberSaveable { mutableStateOf("discover") }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var places by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) { tab = requestedTab; places = false; tabHandled() }
    }
    LaunchedEffect(Unit) {
        // Check again on open if the last run is more than 10 minutes old.
        if (System.currentTimeMillis() - engine.lastRunMs > 10 * 60_000L) scope.launch { runCatching { Repo.refresh(ctx) } }
    }

    if (!user.onboarded) {
        Onboarding(profile, user) {
            Repo.updateUser { it.copy(onboarded = true) }
            tab = "discover"
            scope.launch { runCatching { Repo.refresh(ctx) } }
        }
        return
    }

    val events = remember(engine) { engine.events.values.toList() }
    fun toggleSaved(id: String) = Repo.updateUser { u ->
        if (id in u.kept) u.copy(interested = u.interested - id, going = u.going - id) else u.copy(interested = u.interested + id)
    }
    fun open(id: String) { Repo.updateUser { it.copy(opened = it.opened + id) }; setDetail(id) }
    val feed = FeedCtx(user, profile, matches, eligibility, onOpen = { open(it.id) }, onToggleSave = { toggleSaved(it.id) },
        onHide = { e -> Repo.updateUser { it.copy(hidden = it.hidden + e.id) } },
        onMarkGoing = { e -> Repo.updateUser { it.copy(going = it.going + e.id, interested = it.interested + e.id) } },
        onSwiped = { if (!user.swipeHintSeen) Repo.updateUser { it.copy(swipeHintSeen = true) } },
    )

    val detail = detailId?.let { engine.events[it] }
    if (detail != null) {
        BackHandler { setDetail(null) }
        DetailScreen(
            e = detail, user = user, match = matches[detail.id], eligibility = eligibility[detail.id],
            hasProfile = !profile.isEmpty,
            travelMinutes = sg.eventradar.core.Travel.minutes(detail, profile.university),
            onBack = { setDetail(null) },
            onToggleSaved = { toggleSaved(detail.id) },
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
            onEditProfile = { setDetail(null); tab = "settings"; settingsPage = SettingsPage.DETAILS },
        )
        return
    }
    if (places) {
        BackHandler { places = false }
        PlacesScreen(events, feed) { places = false }
        return
    }
    BackHandler(enabled = tab == "settings" && settingsPage != null) { settingsPage = null }
    BackHandler(enabled = tab != "discover" && settingsPage == null) { tab = "discover" }

    // The badge only counts picks from the last daily notification, and clears once For you is opened.
    LaunchedEffect(tab, user.forYouBadge) { if (tab == "foryou" && user.forYouBadge > 0) Repo.updateUser { it.copy(forYouBadge = 0) } }
    val haze = remember { dev.chrisbanes.haze.HazeState() }
    CompositionLocalProvider(LocalHaze provides haze) {
    Box(Modifier.fillMaxSize()) {
        // Pages fade and settle into place instead of snapping; the bar below blurs whatever scrolls under it.
        androidx.compose.animation.AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(220), initialScale = 0.985f)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))
            },
            label = "tabs",
            modifier = Modifier.fillMaxSize().haze(haze),
        ) { t ->
            Box(Modifier.fillMaxSize()) {
                when (t) {
                    "foryou" -> ForYouScreen(events, feed) { tab = "settings"; settingsPage = SettingsPage.NOTIFICATIONS }
                    "saved" -> SavedScreen(events, feed)
                    "settings" -> SettingsScreen(settingsPage, { settingsPage = it }, engine, user, profile, mail, refreshing)
                    else -> DiscoverScreen(events, feed, refreshing, engine.lastRunMs,
                        onRefresh = { scope.launch { runCatching { Repo.refresh(ctx, force = false) } } },
                        onPlaces = { places = true })
                }
            }
        }
        PillNav(
            listOf(
                NavItem("discover", "Discover", Icons.Filled.Explore),
                NavItem("foryou", "For you", Icons.Filled.AutoAwesome, user.forYouBadge),
                NavItem("saved", "Saved", Icons.Filled.Favorite),
                NavItem("settings", "Settings", Icons.Filled.Settings),
            ),
            tab, { tab = it; if (it == "settings") settingsPage = null },
            Modifier.align(Alignment.BottomCenter),
        )
        }
    }
}
