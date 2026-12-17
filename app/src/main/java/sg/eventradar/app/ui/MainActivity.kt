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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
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
            // Look for a newer version of the app (at most every 6 hours).
            LaunchedEffect(Unit) { sg.eventradar.app.data.Updater.check(this@MainActivity) }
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
    val travel by Repo.travel.collectAsState()
    val dontMiss by Repo.dontMiss.collectAsState()
    var tab by rememberSaveable { mutableStateOf("discover") }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var places by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) { tab = requestedTab; places = false; tabHandled() }
    }
    LaunchedEffect(Unit) {
        // Check again on open if the last run is more than 10 minutes old.
        // In battery saver, opening the app only checks if the last check was 5 hours ago (the refresh button still works).
        val wait = if (Repo.batterySaverOn(ctx)) sg.eventradar.core.Pacing.BATTERY_SAVER_MINUTES * 60_000L else 10 * 60_000L
        if (System.currentTimeMillis() - engine.lastRunMs > wait) scope.launch { runCatching { Repo.refresh(ctx) } }
    }

    // Set when the setup has just finished, so the app fades in gently instead of snapping into view.
    var fromSetup by rememberSaveable { mutableStateOf(false) }
    if (!user.onboarded) {
        Onboarding(profile, user) {
            fromSetup = true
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
        travelMap = travel, dontMiss = dontMiss,
    )

    BackHandler(enabled = tab == "settings" && settingsPage != null) { settingsPage = null }
    BackHandler(enabled = tab != "discover" && settingsPage == null) { tab = "discover" }

    // The badge only counts picks from the last daily notification, and clears once For you is opened.
    LaunchedEffect(tab, user.forYouBadge) { if (tab == "foryou" && user.forYouBadge > 0) Repo.updateUser { it.copy(forYouBadge = 0) } }
    val haze = remember { dev.chrisbanes.haze.HazeState() }
    // Badge: Don't miss events found in the last 3 days that haven't been opened yet.
    val dontMissNew = remember(engine, user.opened, user.hidden, dontMiss) {
        val now = System.currentTimeMillis()
        events.count { it.id in dontMiss && it.firstSeenMs > user.dontMissIgnoredMs && now - it.firstSeenMs < 3 * 86_400_000L && it.id !in user.opened && Repo.wanted(it, user, profile) }
    }
    val enter = remember { androidx.compose.animation.core.Animatable(if (fromSetup) 0f else 1f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, androidx.compose.animation.core.tween(650, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)))
        fromSetup = false
    }
    CompositionLocalProvider(LocalHaze provides haze) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = enter.value
        val s = 0.96f + 0.04f * enter.value
        scaleX = s; scaleY = s
        translationY = (1f - enter.value) * 32.dp.toPx()
    }) {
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
                    "early" -> DontMissScreen(events, feed)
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
                NavItem("early", "Don't miss", Icons.Filled.Bolt, dontMissNew),
                NavItem("saved", "Saved", Icons.Filled.Favorite),
                NavItem("settings", "Settings", Icons.Filled.Settings),
            ),
            tab, { tab = it; if (it == "settings") settingsPage = null },
            Modifier.align(Alignment.BottomCenter),
        )
        // Places and event pages slide in over the tabs, so the list underneath keeps its place.
        androidx.compose.animation.AnimatedVisibility(visible = places, enter = androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f)) { it / 3 } +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f), initialScale = 0.96f), exit = androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(220)) { it / 4 } +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                if (!LocalAmoled.current) BlobBackground()
                BackHandler(enabled = detailId == null) { places = false }
                PlacesScreen(events, feed) { places = false }
            }
        }
        val detail = detailId?.let { engine.events[it] }
        // Keep showing the last event while its page slides away.
        val lastDetailId = remember { mutableStateOf<String?>(null) }
        androidx.compose.runtime.SideEffect { if (detailId != null) lastDetailId.value = detailId }
        val lastDetail = detail ?: lastDetailId.value?.let { engine.events[it] }
        androidx.compose.animation.AnimatedVisibility(visible = detail != null, enter = androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f)) { it / 3 } +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 320f), initialScale = 0.96f), exit = androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(220)) { it / 4 } +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))) {
            val d = lastDetail ?: return@AnimatedVisibility
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                if (!LocalAmoled.current) BlobBackground()
                BackHandler(enabled = detail != null) { setDetail(null) }
                DetailScreen(
                    e = d, user = user, match = matches[d.id], eligibility = eligibility[d.id],
                    hasProfile = !profile.isEmpty,
                    travelMinutes = travel[d.id],
                    onBack = { setDetail(null) },
                    onToggleSaved = { toggleSaved(d.id) },
                    onToggleGoing = {
                        val going = d.id in user.going
                        Repo.updateUser { u -> if (going) u.copy(going = u.going - d.id) else u.copy(going = u.going + d.id, interested = u.interested + d.id) }
                        if (!going && user.autoCalendar && d.id !in user.calendarIds) sg.eventradar.app.data.PhoneCalendar.toggle(ctx, d)
                    },
                    onHide = { Repo.updateUser { it.copy(hidden = it.hidden + d.id) } },
                    onTogglePrep = { i ->
                        Repo.updateUser { u ->
                            val cur = u.prepDone[d.id] ?: emptySet()
                            u.copy(prepDone = u.prepDone + (d.id to if (i in cur) cur - i else cur + i))
                        }
                    },
                    onEditProfile = { setDetail(null); tab = "settings"; settingsPage = SettingsPage.DETAILS },
                )
            }
        }
        }
    }
}
