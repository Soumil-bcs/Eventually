package sg.eventradar.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import sg.eventradar.app.data.Repo
import sg.eventradar.app.data.UserState
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.Dates
import sg.eventradar.core.EligibilityResult
import sg.eventradar.core.EligibilityStatus
import sg.eventradar.core.Event
import sg.eventradar.core.GainType
import sg.eventradar.core.Personal
import sg.eventradar.core.Profile
import sg.eventradar.core.SGT
import sg.eventradar.core.Venues
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

private const val DAY = 86_400_000L
val BottomSpace = 110.dp

fun isNew(e: Event, user: UserState) = e.id !in user.opened && System.currentTimeMillis() - e.firstSeenMs < 3 * DAY

fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(SGT).toLocalDate()

private fun isOver(e: Event, now: Long): Boolean {
    val end = e.endMs ?: e.startMs?.let { it + if (e.allDay) DAY else 3 * 3_600_000L } ?: return false
    return end < now
}

/** Everything a list needs to draw cards the same way on every tab. */
class FeedCtx(
    val user: UserState,
    val profile: Profile,
    val matches: Map<String, Personal.Match>,
    val eligibility: Map<String, EligibilityResult>,
    val onOpen: (Event) -> Unit,
    val onToggleSave: (Event) -> Unit,
    val onHide: (Event) -> Unit = {},
    val onMarkGoing: (Event) -> Unit = {},
    val onSwiped: () -> Unit = {},
    /** Worked out in the background: minutes from campus, and why to apply early. */
    val travelMap: Map<String, Int> = emptyMap(),
    val dontMiss: Map<String, String> = emptyMap(),
) {
    fun travelMin(e: Event): Int? = travelMap[e.id]
    fun travel(e: Event): String? = travelMap[e.id]?.let { "about $it minutes away" }
    fun match(e: Event) = matches[e.id]?.score ?: e.score
    fun status(e: Event) = if (profile.isEmpty) null else eligibility[e.id]?.status

    /** Shown in Discover: not hidden, a real career match (unless weak ones are on), open to you (unless you chose to see all). */
    fun inFeed(e: Event, now: Long): Boolean =
        e.id !in user.hidden && !isOver(e, now) &&
            (user.showLowMatches || match(e) >= CareerScorer.GOOD) &&
            (user.showIneligible || status(e) != EligibilityStatus.NOT_ELIGIBLE) &&
            (user.showFull || sg.eventradar.core.Availability.canBook(e, now))
}

@Composable
fun FeedCtx.Card(e: Event, showFound: Boolean = false, note: String? = null) =
    EventCard(e, match(e), isNew(e, user), e.id in user.kept, status(e), { onOpen(e) }, { onToggleSave(e) }, travel(e), showFound, note)

/** Swipe right to save, left to hide. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedCtx.SwipeCard(e: Event) {
    val saved = e.id in user.kept
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { if (!saved) onToggleSave(e); onSwiped(); false }
            SwipeToDismissBoxValue.EndToStart -> { onHide(e); onSwiped(); true }
            else -> false
        }
    })
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val right = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val col = if (right) Accent else badColor()
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 5.dp).clip(CardShape).background(col.copy(alpha = 0.18f))
                    .border(1.dp, col, CardShape).padding(horizontal = 24.dp),
                horizontalArrangement = if (right) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (right) Icons.Filled.Favorite else Icons.Filled.VisibilityOff, null, tint = col)
                Spacer(Modifier.width(8.dp))
                Text(if (right) (if (saved) "Already saved" else "Save") else "Hide", color = col, fontWeight = FontWeight.Bold)
            }
        },
    ) { Card(e) }
}

@Composable
private fun DayHeader(text: String, count: Int? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)).padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SearchBox(query: String, onQuery: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    TextField(
        value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text("Search events, organisers and places") },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = c.onSurfaceVariant) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, "Clear") } },
        shape = RoundedCornerShape(50),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = c.surfaceContainer, unfocusedContainerColor = c.surfaceContainer,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Accent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).border(1.dp, c.outline, RoundedCornerShape(50)),
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    events: List<Event>,
    f: FeedCtx,
    refreshing: Boolean,
    lastRunMs: Long,
    onRefresh: () -> Unit,
    onPlaces: () -> Unit,
) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val sort = runCatching { SortBy.valueOf(f.user.discoverSort) }.getOrDefault(SortBy.DATE)
    var filter by ListPrefs.discoverFilter
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.now(SGT).toString()) }
    var dayKey by rememberSaveable { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }
    val month = YearMonth.parse(monthKey)
    val day = dayKey?.let { LocalDate.parse(it) }

    val now = System.currentTimeMillis()
    val inFeed = remember(events, f.user, f.matches, f.eligibility) { events.filter { f.inFeed(it, now) } }
    val filtered = remember(inFeed, query, filter) {
        inFeed.filter { e ->
            filter.accepts(e, f) &&
                (query.isBlank() || listOfNotNull(e.title, e.organiser, e.venueName, e.description.take(800)).any { it.contains(query, true) })
        }
    }
    val shown = remember(filtered, calendar, month, day, sort) {
        val list = if (!calendar) filtered else filtered.filter { e ->
            val d = e.startMs?.let(::localDate) ?: return@filter false
            if (day != null) d == day else YearMonth.from(d) == month
        }
        sortEvents(list, sort, f)
    }
    val dots = remember(filtered) {
        filtered.filter { it.startMs != null }.groupBy({ localDate(it.startMs!!) }, { f.match(it) })
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }

    BelowStatusBar {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = BottomSpace)) {
            item {
                TopBar("Discover", "${filtered.size} career events · updated ${ago(lastRunMs)}") {
                    CircleButton(Icons.AutoMirrored.Filled.HelpOutline, "What the numbers mean") { help = true }
                    CircleButton(Icons.Filled.Place, "Places") { onPlaces() }
                    if (refreshing) CircleProgress() else CircleButton(Icons.Filled.Refresh, "Check for new events", onClick = onRefresh)
                }
                SearchBox(query) { query = it }
                Segmented(listOf("List", "Calendar"), if (calendar) 1 else 0) { calendar = it == 1 }
                UpdateBanner()
                PermissionsBanner()
                SortFilterBar(sort, { s -> Repo.updateUser { it.copy(discoverSort = s.name) } }, filter, { filter = it }, inFeed, f, filtered.size)
            }
            if (calendar) {
                item {
                    MonthCalendar(month, { monthKey = it.toString() }, day, { dayKey = it?.toString() }, dots,
                        busy = { d -> f.profile.busyPeriods.any { d.toEpochDay() in it.startDay..it.endDay } })
                    DayHeader(day?.let { Dates.format(it.atStartOfDay(SGT).toInstant().toEpochMilli(), "EEEE d MMMM") } ?: "All of " + Dates.format(month.atDay(1).atStartOfDay(SGT).toInstant().toEpochMilli(), "MMMM"), shown.size)
                }
                if (shown.isEmpty()) item { EmptyState(Icons.Filled.EventBusy, "Nothing on this day", "Choose another day, or tap the month's name to go back to today.") }
                items(shown, key = { it.id }) { Box(Modifier.animateItem()) { f.Card(it) } }
            } else {
                if (shown.isEmpty()) item {
                    if (events.isEmpty()) EmptyState(Icons.Filled.Explore, "Looking for events", "The first scan reads about 20 websites and takes a minute or two.")
                    else EmptyState(Icons.Filled.FilterList, "Nothing matches", "Try removing a filter.")
                }
                if (sort != SortBy.DATE) items(shown, key = { it.id }) { Box(Modifier.animateItem()) { f.Card(it) } }
                else shown.groupBy { e -> e.startMs?.let { localDate(it).toEpochDay() } ?: Long.MAX_VALUE }.forEach { (d, list) ->
                    stickyHeader(key = "h$d") { DayHeader(if (d == Long.MAX_VALUE) "Date to be confirmed" else dayLabel(list.first().startMs!!), list.size) }
                    items(list, key = { it.id }) { Box(Modifier.animateItem()) { f.Card(it) } }
                }
            }
        }
        if (showTop) {
            CircleButton(Icons.Filled.KeyboardArrowUp, "Back to top", Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = BottomSpace), tint = Accent) {
                scope.launch { listState.animateScrollToItem(0) }
            }
        }
    }
    if (help) HelpSheet { help = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("How to read Eventually", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(16.dp))
            Legend()
        }
    }
}

/** Gradient card, like Morphe's app cards. */
@Composable
fun GradientCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape)
            .background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.30f), Accent.copy(alpha = 0.06f))))
            .background(c.surfaceContainer.copy(alpha = 0.55f))
            .border(1.dp, Accent.copy(alpha = 0.45f), CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(18.dp),
        content = content,
    )
}

fun hourLabel(h: Int): String = when {
    h == 0 -> "12 AM"
    h < 12 -> "$h AM"
    h == 12 -> "12 PM"
    else -> "${h - 12} PM"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ForYouScreen(events: List<Event>, f: FeedCtx, onEditPrefs: () -> Unit) {
    val now = System.currentTimeMillis()
    val today = LocalDate.now(SGT)
    var sort by ListPrefs.forYouSort
    var filter by ListPrefs.forYouFilter
    val all = remember(events, f.user, f.profile, f.matches) {
        events.filter { now - it.firstSeenMs < 7 * DAY && !isOver(it, now) && Repo.wanted(it, f.user, f.profile) }
    }
    val picks = remember(all, sort, filter) { sortEvents(all.filter { filter.accepts(it, f) }, sort, f) }
    BelowStatusBar { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            TopBar("For you", if (picks.size == 1) "1 pick this week" else "${picks.size} picks this week") {
                CircleButton(Icons.Filled.Tune, "Change what you're sent", onClick = onEditPrefs)
            }
            SortFilterBar(sort, { sort = it }, filter, { filter = it }, all, f, picks.size)
            if (picks.isNotEmpty() && !f.user.swipeHintSeen) SwipeHint()
        }
        if (picks.isEmpty()) item {
            EmptyState(Icons.Filled.AutoAwesome, "No new picks yet", "New events that suit you show up here as soon as they're found.")
        }
        val pickCard: @Composable (Event) -> Unit = { e ->
            Column {
                f.SwipeCard(e)
                val why = f.matches[e.id]?.reasons.orEmpty().filterNot { it.contains("busy") || it.startsWith("Not ") || it.startsWith("During") }
                why.take(2).forEach { Hint("✓ $it", Modifier.padding(start = 32.dp, end = 24.dp)) }
                if (why.isNotEmpty()) Spacer(Modifier.height(4.dp))
            }
        }
        if (sort == SortBy.NEWEST) {
            picks.groupBy { localDate(it.firstSeenMs) }.toSortedMap(compareByDescending<LocalDate> { it }).forEach { (d, list) ->
                stickyHeader(key = "f$d") {
                    DayHeader(
                        when (java.time.temporal.ChronoUnit.DAYS.between(d, today)) {
                            0L -> "Found today"
                            1L -> "Found yesterday"
                            else -> "Found on " + Dates.format(d.atStartOfDay(SGT).toInstant().toEpochMilli(), "EEEE d MMMM")
                        },
                        list.size, Icons.Filled.Radar,
                    )
                }
                items(list, key = { "fy" + it.id }) { e -> Box(Modifier.animateItem()) { pickCard(e) } }
            }
        } else items(picks, key = { "fy" + it.id }) { e -> Box(Modifier.animateItem()) { pickCard(e) } }
    } }
}

/**
 * Don't miss: important events with limited places or an application step, newest found first,
 * as long as you can still get in. Made for things like Hack&Roll that open months ahead.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DontMissScreen(events: List<Event>, f: FeedCtx) {
    val now = System.currentTimeMillis()
    val list = remember(events, f.user, f.profile, f.matches, f.dontMiss) {
        events.filter { it.id in f.dontMiss && it.firstSeenMs > f.user.dontMissIgnoredMs && !isOver(it, now) && Repo.wanted(it, f.user, f.profile) }
            .sortedWith(compareByDescending<Event> { it.firstSeenMs }.thenByDescending { f.match(it) })
    }
    var confirmIgnore by remember { mutableStateOf(false) }
    // What "Ignore all" changed, so it can be undone: (previous cut-off time, alerts were on).
    var undo by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    if (confirmIgnore) AlertDialog(
        onDismissRequest = { confirmIgnore = false },
        icon = { Icon(Icons.Filled.NotificationsOff, null, tint = Accent) },
        title = { Text("Ignore all Don't miss events?") },
        text = { Text("This clears the ${if (list.size == 1) "event" else "${list.size} events"} on this page and turns off apply-early alerts. The events stay in Discover, and new ones still appear here without a notification. You can turn the alerts back on at any time.") },
        confirmButton = {
            TextButton(onClick = {
                undo = f.user.dontMissIgnoredMs to f.user.dontMissAlerts
                Repo.updateUser { it.copy(dontMissIgnoredMs = System.currentTimeMillis(), dontMissAlerts = false) }
                confirmIgnore = false
            }) { Text("Ignore all", color = Accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = { confirmIgnore = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val groups = list.groupBy { e ->
        val age = (now - e.firstSeenMs) / DAY
        when { age < 1 -> "Found today"; age < 7 -> "Found this week"; else -> "Found earlier and still open" }
    }
    BelowStatusBar {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
            item {
                TopBar("Don't miss", if (list.size == 1) "1 event to apply for early" else "${list.size} events to apply for early") {
                    if (list.isNotEmpty() || f.user.dontMissAlerts) IgnoreAllButton { confirmIgnore = true }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bolt, null, tint = Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Hint("Limited places, deadlines and competitions, newest first")
                }
                AnimatedVisibility(undo != null) {
                    MCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(Icons.Filled.NotificationsOff, MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Ignored", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Hint("The list is cleared and apply-early alerts are off. The events are still in Discover.")
                            }
                            TextButton(onClick = {
                                undo?.let { (ms, alerts) -> Repo.updateUser { it.copy(dontMissIgnoredMs = ms, dontMissAlerts = alerts) } }
                                undo = null
                            }) { Text("Undo", color = Accent, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                if (!f.user.dontMissAlerts && undo == null) {
                    MCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(Icons.Filled.NotificationsOff, MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Apply-early alerts are off", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Hint("New events still appear here. You won't get a notification for them.")
                            }
                            TextButton(onClick = { Repo.updateUser { it.copy(dontMissAlerts = true) } }) { Text("Turn on", color = Accent, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
            if (list.isEmpty()) item {
                EmptyState(Icons.Filled.Bolt, "Nothing urgent right now", "Hackathons and events with limited places appear here the moment they're found.")
            }
            groups.forEach { (title, items) ->
                stickyHeader(key = "dm$title") { DayHeader(title, items.size, Icons.Filled.Radar) }
                items(items, key = { "dm" + it.id }) { e ->
                    Box(Modifier.animateItem()) { f.Card(e, showFound = true, note = f.dontMiss[e.id]) }
                }
            }
        }
    }
}

/** Pill button in the Don't miss top bar. */
@Composable
private fun IgnoreAllButton(onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(squeeze = 0.94f, onClick = onClick)
    Row(
        Modifier.then(press.scale).clip(RoundedCornerShape(50)).border(1.dp, c.outline, RoundedCornerShape(50)).then(press.click)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.NotificationsOff, null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Ignore all", color = c.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/** Shown until the first swipe: two small arrows with icons, no sentence to read. */
@Composable
private fun SwipeHint() {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.SwipeLeft, null, tint = badColor(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Hide", color = c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text("Save", color = c.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.SwipeRight, null, tint = Accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val pill = RoundedCornerShape(50)
    BoxWithConstraints(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().glass(pill, alpha = 0.7f).padding(4.dp),
    ) {
        val w = maxWidth / options.size
        val x by androidx.compose.animation.core.animateDpAsState(w * selected,
            androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 420f), label = "seg")
        // The highlight slides between options instead of jumping.
        Box(Modifier.offset(x = x).width(w).height(42.dp).clip(pill).background(Accent.copy(alpha = 0.16f)).border(1.5.dp, Accent, pill))
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val sel = i == selected
                val press = rememberPress(squeeze = 0.94f) { onSelect(i) }
                Box(
                    Modifier.weight(1f).then(press.scale).height(42.dp).clip(pill).then(press.click),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (sel) Accent else c.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
fun SavedScreen(events: List<Event>, f: FeedCtx) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val byId = remember(events) { events.associateBy { it.id } }
    val now = System.currentTimeMillis()
    val u = f.user
    val all = u.kept.mapNotNull { byId[it] }
    var sort by ListPrefs.savedSort
    val going = sortEvents(all.filter { it.id in u.going && !isOver(it, now) }, sort, f)
    val saved = sortEvents(all.filter { it.id !in u.going && !isOver(it, now) }, sort, f)
    val past = all.filter { isOver(it, now) }.sortedByDescending { it.startMs ?: 0 }
    val attended = past.filter { it.id in u.going }
    BelowStatusBar { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            TopBar("Saved", "Events you want to come back to")
            Segmented(listOf("Saved", "Going", "Road map", "Past"), tab) { tab = it }
            if (tab <= 1) SortFilterBar(sort, { sort = it }, null, {}, emptyList(), f, 0)
        }
        when (tab) {
            0 -> {
                if (saved.isEmpty()) item { EmptyState(Icons.Filled.FavoriteBorder, "Nothing saved yet", "Tap the heart on any event, or swipe right in For you.") }
                items(saved, key = { "s" + it.id }) { Box(Modifier.animateItem()) { f.Card(it) } }
            }
            1 -> {
                if (going.isEmpty()) item { EmptyState(Icons.Filled.EventAvailable, "Not going to anything yet", "Tap Going on an event's page. You'll get a reminder the day before.") }
                items(going, key = { "g" + it.id }) { Box(Modifier.animateItem()) { f.Card(it) } }
            }
            2 -> item { RoadMap(going, saved, f) }
            else -> {
                item { StreakCard(attended) }
                if (past.isEmpty()) item { EmptyState(Icons.Filled.History, "No past events", "Events you saved or attended move here once they're over.") }
                items(past, key = { "p" + it.id }) { e ->
                    Column {
                        f.Card(e)
                        if (e.id in u.going) CvLineBox(e)
                        else Row(Modifier.padding(start = 24.dp, bottom = 6.dp)) {
                            TextButton(onClick = { f.onMarkGoing(e) }) { Text("I went to this", color = Accent, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    } }
}

/** Upcoming saved and Going events on a line that ends at internship season. */
@Composable
private fun RoadMap(going: List<Event>, saved: List<Event>, f: FeedCtx) {
    val c = MaterialTheme.colorScheme
    val today = LocalDate.now(SGT)
    val season = LocalDate.of(if (today.monthValue >= 5) today.year + 1 else today.year, 5, 1)
    val seasonMs = season.atStartOfDay(SGT).toInstant().toEpochMilli()
    val stops = (going + saved).filter { (it.startMs ?: Long.MAX_VALUE) < seasonMs }.sortedBy { it.startMs }
    val weeks = java.time.temporal.ChronoUnit.WEEKS.between(today, season)
    GradientCard {
        Text("Road to internship season", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = c.onSurface)
        Hint("${if (weeks == 1L) "1 week" else "$weeks weeks"} until May ${season.year}, when most summer internships start.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("${going.count { (it.startMs ?: Long.MAX_VALUE) < seasonMs }} going", Accent, Icons.Filled.CheckCircle)
            Tag("${saved.count { (it.startMs ?: Long.MAX_VALUE) < seasonMs }} saved", c.onSurfaceVariant, Icons.Filled.Favorite)
        }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        var lastMonth = ""
        stops.forEach { e ->
            val m = Dates.format(e.startMs!!, "MMMM yyyy")
            if (m != lastMonth) {
                lastMonth = m
                Text(m, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onBackground, modifier = Modifier.padding(start = 34.dp, top = 12.dp, bottom = 4.dp))
            }
            TimelineStop(done = e.id in f.user.going, title = e.title, sub = whenText(e) + (if (e.id in f.user.going) " · Going" else " · Saved")) { f.onOpen(e) }
        }
        TimelineStop(done = false, title = "Internship season", sub = "May to August ${season.year}", last = true, flag = true) {}
        if (stops.isEmpty()) Hint("Events you save or mark as Going appear on your road map.", Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun TimelineStop(done: Boolean, title: String, sub: String, last: Boolean = false, flag: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.width(26.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            if (!last) Box(Modifier.padding(top = 14.dp).width(2.dp).fillMaxHeight().background(Accent.copy(alpha = 0.4f)))
            Box(
                Modifier.padding(top = 8.dp).size(14.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (done || flag) Accent else c.background)
                    .border(2.dp, Accent, androidx.compose.foundation.shape.CircleShape),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp).padding(bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (flag) { Icon(Icons.Filled.Flag, null, tint = Accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(title, fontWeight = FontWeight.SemiBold, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Hint(sub)
        }
    }
}

@Composable
private fun StreakCard(attended: List<Event>) {
    val streak = sg.eventradar.core.CvLines.streak(attended.mapNotNull { it.startMs })
    GradientCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.LocalFireDepartment, if (streak > 0) warnColor() else Accent, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (streak == 1) "1-week streak" else "$streak-week streak", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                Hint("${attended.size} ${if (attended.size == 1) "event" else "events"} attended. Go to one each week to keep your streak.")
            }
        }
    }
}

/** A ready-made résumé line for an event the user attended, with a copy button. */
@Composable
private fun CvLineBox(e: Event) {
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember(e.id) { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(c.surfaceContainerHigh).border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Description, null, tint = Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(sg.eventradar.core.CvLines.line(e), style = MaterialTheme.typography.bodySmall, color = c.onSurface, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(sg.eventradar.core.CvLines.line(e))); copied = true }) {
            Text(if (copied) "Copied" else "Copy résumé line", color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
fun PlacesScreen(events: List<Event>, f: FeedCtx, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val now = System.currentTimeMillis()
    val groups = remember(events, f.user) { Venues.group(events.filter { f.inFeed(it, now) && f.match(it) >= CareerScorer.GOOD }) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { TopBar("Places", "Where career events happen, busiest first", onBack = onBack) }
        if (groups.isEmpty()) item { EmptyState(Icons.Filled.Place, "No places yet", "Venues appear here once Eventually finds in-person events.") }
        items(groups, key = { it.name }) { g ->
            val expanded = open == g.name
            MCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), onClick = { open = if (expanded) null else g.name }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(if (g.known) Icons.Filled.Business else Icons.Filled.Place)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(g.area, if (g.events.size == 1) "1 upcoming event" else "${g.events.size} upcoming events").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Accent)
                    }
                    CircleButton(Icons.Filled.Map, "Open in Maps") { openMaps(ctx, g.name + " Singapore") }
                }
                if (expanded) {
                    g.about?.let { Hint(it, Modifier.padding(top = 10.dp)) }
                    g.events.forEach { e ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { f.onOpen(e) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(whenText(e), style = MaterialTheme.typography.labelMedium, color = Accent)
                                Text(e.title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            MatchRing(f.match(e), 36.dp)
                        }
                    }
                } else g.events.firstOrNull()?.let { next ->
                    Hint("Next: ${next.title} · ${whenText(next)}", Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}
