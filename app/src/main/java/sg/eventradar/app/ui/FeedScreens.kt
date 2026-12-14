package sg.eventradar.app.ui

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
) {
    fun travel(e: Event): String? = sg.eventradar.core.Travel.minutes(e, profile.university)?.let { "~$it min away" }
    fun match(e: Event) = matches[e.id]?.score ?: e.score
    fun status(e: Event) = if (profile.isEmpty) null else eligibility[e.id]?.status

    /** Shown in Discover: not hidden, a real career match (unless weak ones are on), open to you (unless you chose to see all). */
    fun inFeed(e: Event, now: Long): Boolean =
        e.id !in user.hidden && !isOver(e, now) &&
            (user.showLowMatches || match(e) >= CareerScorer.GOOD) &&
            (user.showIneligible || status(e) != EligibilityStatus.NOT_ELIGIBLE)
}

@Composable
fun FeedCtx.Card(e: Event) = EventCard(e, match(e), isNew(e, user), e.id in user.kept, status(e), { onOpen(e) }, { onToggleSave(e) }, travel(e))

/** Swipe right to save, left to hide. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedCtx.SwipeCard(e: Event) {
    val saved = e.id in user.kept
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { if (!saved) onToggleSave(e); false }
            SwipeToDismissBoxValue.EndToStart -> { onHide(e); true }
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
private fun DayHeader(text: String, count: Int? = null) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)).padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SearchBox(query: String, onQuery: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    TextField(
        value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text("Search events, organisers, places") },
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
    var gainF by rememberSaveable { mutableStateOf<GainType?>(null) }
    var onlyFree by rememberSaveable { mutableStateOf(false) }
    var nearby by rememberSaveable { mutableStateOf(false) }
    var onlyNew by rememberSaveable { mutableStateOf(false) }
    var bestFirst by rememberSaveable { mutableStateOf(false) }
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.now(SGT).toString()) }
    var dayKey by rememberSaveable { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf(false) }
    val month = YearMonth.parse(monthKey)
    val day = dayKey?.let { LocalDate.parse(it) }

    val now = System.currentTimeMillis()
    val filtered = remember(events, f.user, f.matches, f.eligibility, query, gainF, onlyFree, onlyNew, nearby) {
        events.filter { e ->
            f.inFeed(e, now) &&
                (gainF == null || e.gains.any { it.type == gainF }) &&
                (!onlyFree || e.isFree == true) &&
                (!nearby || (sg.eventradar.core.Travel.minutes(e, f.profile.university) ?: 999) <= 45) &&
                (!onlyNew || isNew(e, f.user)) &&
                (query.isBlank() || listOfNotNull(e.title, e.organiser, e.venueName, e.description.take(800)).any { it.contains(query, true) })
        }
    }
    val shown = remember(filtered, calendar, month, day, bestFirst) {
        val list = if (!calendar) filtered else filtered.filter { e ->
            val d = e.startMs?.let(::localDate) ?: return@filter false
            if (day != null) d == day else YearMonth.from(d) == month
        }
        if (bestFirst) list.sortedByDescending { f.match(it) }
        else list.sortedWith(compareBy<Event> { it.startMs ?: Long.MAX_VALUE }.thenByDescending { f.match(it) })
    }
    val dots = remember(filtered) {
        filtered.filter { it.startMs != null }.groupBy({ localDate(it.startMs!!) }, { f.match(it) })
    }
    val newCount = remember(filtered) { filtered.count { isNew(it, f.user) } }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = BottomSpace)) {
            item {
                TopBar("Discover", "${filtered.size} career events · updated ${ago(lastRunMs)}") {
                    CircleButton(Icons.AutoMirrored.Filled.HelpOutline, "What the numbers mean") { help = true }
                    CircleButton(Icons.Filled.Place, "Places") { onPlaces() }
                    if (refreshing) CircleProgress() else CircleButton(Icons.Filled.Refresh, "Check for new events", onClick = onRefresh)
                }
                SearchBox(query) { query = it }
                Segmented(listOf("List", "Calendar"), if (calendar) 1 else 0) { calendar = it == 1 }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    item { Chip("New ($newCount)", onlyNew, icon = Icons.Filled.FiberNew) { onlyNew = !onlyNew } }
                    item { Chip("Best first", bestFirst, icon = Icons.Filled.Star) { bestFirst = !bestFirst } }
                    item { Chip("Free", onlyFree, icon = Icons.Filled.MoneyOff) { onlyFree = !onlyFree } }
                    if (sg.eventradar.core.Travel.campus(f.profile.university) != null) item {
                        Chip("Within 45 min of campus", nearby, icon = Icons.Filled.DirectionsTransit) { nearby = !nearby }
                    }
                    items(GainType.entries) { g -> Chip(g.short(), gainF == g, g.color(), g.icon()) { gainF = if (gainF == g) null else g } }
                }
            }
            if (calendar) {
                item {
                    MonthCalendar(month, { monthKey = it.toString() }, day, { dayKey = it?.toString() }, dots,
                        busy = { d -> f.profile.busyPeriods.any { d.toEpochDay() in it.startDay..it.endDay } })
                    DayHeader(day?.let { Dates.format(it.atStartOfDay(SGT).toInstant().toEpochMilli(), "EEEE d MMMM") } ?: "All of " + Dates.format(month.atDay(1).atStartOfDay(SGT).toInstant().toEpochMilli(), "MMMM"), shown.size)
                }
                if (shown.isEmpty()) item { EmptyState(Icons.Filled.EventBusy, "Nothing on this day", "Pick another day, or tap the month name to jump back to today.") }
                items(shown, key = { it.id }) { f.Card(it) }
            } else {
                if (shown.isEmpty()) item {
                    if (events.isEmpty()) EmptyState(Icons.Filled.Explore, "Looking for events", "The first scan reads about 20 sources and takes a minute or two.")
                    else EmptyState(Icons.Filled.FilterList, "Nothing matches", "Try removing a filter.")
                }
                if (bestFirst) items(shown, key = { it.id }) { f.Card(it) }
                else shown.groupBy { e -> e.startMs?.let { localDate(it).toEpochDay() } ?: Long.MAX_VALUE }.forEach { (d, list) ->
                    stickyHeader(key = "h$d") { DayHeader(if (d == Long.MAX_VALUE) "Date to be confirmed" else dayLabel(list.first().startMs!!), list.size) }
                    items(list, key = { it.id }) { f.Card(it) }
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
    val picks = remember(events, f.user, f.profile, f.matches) {
        events.filter { now - it.firstSeenMs < 7 * DAY && !isOver(it, now) && Repo.wanted(it, f.user, f.profile) }
            .sortedByDescending { f.match(it) }
    }
    val groups = picks.groupBy { localDate(it.firstSeenMs) }.toSortedMap(compareByDescending<LocalDate> { it })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            TopBar("For you", "New events that fit you, from the last 7 days")
            GradientCard(onClick = onEditPrefs) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.NotificationsActive)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (f.user.digestOn) "Daily picks at ${hourLabel(f.user.digestHour)}" else "Daily picks are off",
                            fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                        Hint("One notification a day listing what appeared yesterday that suits you.")
                    }
                }
                Spacer(Modifier.height(12.dp))
                val wants = f.profile.interests.joinToString { it.short() }.ifBlank { "every kind of career event" }
                val times = f.profile.freeTimes.joinToString { it.label.lowercase() }.ifBlank { "any time" }
                Text("Looking for $wants · free $times · match of ${f.user.alertMinScore}+",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                Text("Change what you get", color = Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            }
            if (picks.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Hint("← Swipe left to hide")
                Hint("Swipe right to save →")
            }
        }
        if (picks.isEmpty()) item {
            EmptyState(Icons.Filled.AutoAwesome, "No new picks yet", "New events that match what you're looking for show up here as soon as they're found.")
        }
        groups.forEach { (d, list) ->
            stickyHeader(key = "f$d") {
                DayHeader(
                    when (java.time.temporal.ChronoUnit.DAYS.between(d, today)) {
                        0L -> "Found today"
                        1L -> "Found yesterday"
                        else -> "Found " + Dates.format(d.atStartOfDay(SGT).toInstant().toEpochMilli(), "EEEE d MMM")
                    },
                    list.size,
                )
            }
            items(list, key = { "fy" + it.id }) { e ->
                Column {
                    f.SwipeCard(e)
                    val why = f.matches[e.id]?.reasons.orEmpty().filterNot { it.contains("busy") || it.startsWith("Not ") || it.startsWith("During") }
                    why.take(2).forEach { Hint("✓ $it", Modifier.padding(start = 32.dp, end = 24.dp)) }
                    if (why.isNotEmpty()) Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val pill = RoundedCornerShape(50)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(pill).background(c.surfaceContainer).border(1.dp, c.outline, pill).padding(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).height(42.dp).clip(pill)
                    .then(if (sel) Modifier.background(Accent.copy(alpha = 0.16f)).border(1.5.dp, Accent, pill) else Modifier)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (sel) Accent else c.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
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
    val going = all.filter { it.id in u.going && !isOver(it, now) }.sortedBy { it.startMs ?: Long.MAX_VALUE }
    val saved = all.filter { it.id !in u.going && !isOver(it, now) }.sortedBy { it.startMs ?: Long.MAX_VALUE }
    val past = all.filter { isOver(it, now) }.sortedByDescending { it.startMs ?: 0 }
    val attended = past.filter { it.id in u.going }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            TopBar("Saved", "Events you want to come back to")
            Segmented(listOf("Saved", "Going", "Road map", "Past"), tab) { tab = it }
        }
        when (tab) {
            0 -> {
                if (saved.isEmpty()) item { EmptyState(Icons.Filled.FavoriteBorder, "Nothing saved yet", "Tap the heart on any event, or swipe right in For you.") }
                items(saved, key = { "s" + it.id }) { f.Card(it) }
            }
            1 -> {
                if (going.isEmpty()) item { EmptyState(Icons.Filled.EventAvailable, "Not going to anything yet", "Mark an event as Going from its page. You'll get a reminder the day before.") }
                items(going, key = { "g" + it.id }) { f.Card(it) }
            }
            2 -> item { RoadMap(going, saved, f) }
            else -> {
                item { StreakCard(attended) }
                if (past.isEmpty()) item { EmptyState(Icons.Filled.History, "No past events", "Events you saved or went to move here once they're over.") }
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
    }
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
        Hint("$weeks weeks until May ${season.year}, when most summer internships start.")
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
            TimelineStop(done = e.id in f.user.going, title = e.title, sub = whenText(e) + (if (e.id in f.user.going) " · going" else " · saved")) { f.onOpen(e) }
        }
        TimelineStop(done = false, title = "Internship season", sub = "May to August ${season.year}", last = true, flag = true) {}
        if (stops.isEmpty()) Hint("Save or mark events as Going and they'll appear on your road map.", Modifier.padding(top = 10.dp))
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
                Hint("${attended.size} event${if (attended.size == 1) "" else "s"} attended. Go to one a week to keep it going.")
            }
        }
    }
}

/** A ready-made résumé line for an event the user went to, with a copy button. */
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
            Text(if (copied) "Copied" else "Copy CV line", color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
        item { TopBar("Places", "Where career events are happening, busiest first", onBack = onBack) }
        if (groups.isEmpty()) item { EmptyState(Icons.Filled.Place, "No places yet", "Venues appear here once in-person events are found.") }
        items(groups, key = { it.name }) { g ->
            val expanded = open == g.name
            MCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), onClick = { open = if (expanded) null else g.name }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(if (g.known) Icons.Filled.Business else Icons.Filled.Place)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(g.area, "${g.events.size} upcoming").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Accent)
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
