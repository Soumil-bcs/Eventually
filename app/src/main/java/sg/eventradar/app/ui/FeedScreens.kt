package sg.eventradar.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sg.eventradar.app.data.UserState
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.EligibilityResult
import sg.eventradar.core.EligibilityStatus
import sg.eventradar.core.Event
import sg.eventradar.core.GainType
import sg.eventradar.core.SGT
import java.time.Instant

enum class TimeFilter(val label: String) { ALL("Any time"), WEEK("This week"), MONTH("Next 30 days"), LATER("Later") }
enum class SortBy(val label: String) { SOON("Soonest first"), BEST("Best match"), FOUND("Newest found") }

private const val DAY = 86_400_000L

fun isNew(e: Event, user: UserState) = e.id !in user.opened && System.currentTimeMillis() - e.firstSeenMs < 3 * DAY

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiscoverScreen(
    events: List<Event>,
    user: UserState,
    refreshing: Boolean,
    lastRunMs: Long,
    onRefresh: () -> Unit,
    onOpen: (Event) -> Unit,
    onToggleSave: (Event) -> Unit,
    eligibility: Map<String, EligibilityResult> = emptyMap(),
    hasProfile: Boolean = false,
) {
    var hideIneligible by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var whenF by rememberSaveable { mutableStateOf(TimeFilter.ALL) }
    var gainF by rememberSaveable { mutableStateOf<GainType?>(null) }
    var onlyNew by rememberSaveable { mutableStateOf(false) }
    var onlyFree by rememberSaveable { mutableStateOf(false) }
    var showLow by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(SortBy.SOON) }
    var sortMenu by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val visible = remember(events, user, query, whenF, gainF, onlyNew, onlyFree, showLow, sort, eligibility, hideIneligible) {
        events.asSequence()
            .filter { it.id !in user.hidden }
            .filter { !hideIneligible || eligibility[it.id]?.status != EligibilityStatus.NOT_ELIGIBLE }
            .filter { showLow || it.score >= CareerScorer.MIN_SHOWN }
            .filter { gainF == null || it.gains.any { g -> g.type == gainF } }
            .filter { !onlyNew || isNew(it, user) }
            .filter { !onlyFree || it.isFree == true }
            .filter {
                val s = it.startMs
                when (whenF) {
                    TimeFilter.ALL -> true
                    TimeFilter.WEEK -> s != null && s < now + 7 * DAY
                    TimeFilter.MONTH -> s != null && s < now + 30 * DAY
                    TimeFilter.LATER -> s == null || s >= now + 30 * DAY
                }
            }
            .filter {
                query.isBlank() || listOfNotNull(it.title, it.organiser, it.venueName, it.description.take(800)).any { f -> f.contains(query, true) }
            }
            .toList()
            .let { list ->
                when (sort) {
                    SortBy.SOON -> list.sortedWith(compareBy<Event> { it.startMs ?: Long.MAX_VALUE }.thenByDescending { it.score })
                    SortBy.BEST -> list.sortedByDescending { it.score }
                    SortBy.FOUND -> list.sortedByDescending { it.firstSeenMs }
                }
            }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }
    val newCount = events.count { isNew(it, user) && it.score >= CareerScorer.MIN_SHOWN && it.id !in user.hidden }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 80.dp)) {
            item {
                // Header
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Event Radar", style = MaterialTheme.typography.headlineSmall, color = Orange)
                        Text(
                            "${visible.size} career events · updated ${ago(lastRunMs)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Search")
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, "Sort") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortBy.entries.forEach { s ->
                                DropdownMenuItem(text = { Text(s.label, fontWeight = if (s == sort) FontWeight.Bold else null) }, onClick = { sort = s; sortMenu = false })
                            }
                        }
                    }
                    if (refreshing) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                    else IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, "Refresh") }
                }
                if (searching) {
                    TextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Search title, organiser, venue…") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                // Time + toggles
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    item { Chip("🆕 New ($newCount)", onlyNew) { onlyNew = !onlyNew } }
                    items(TimeFilter.entries) { w -> Chip(w.label, whenF == w) { whenF = w } }
                    item { Chip("Free", onlyFree) { onlyFree = !onlyFree } }
                    if (hasProfile) item { Chip("Hide ones I can't attend", hideIneligible) { hideIneligible = !hideIneligible } }
                    item { Chip("Show low matches", showLow) { showLow = !showLow } }
                }
                // Category badges (colour-coded)
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GainType.entries) { g ->
                        Chip("${g.emoji} ${g.label}", gainF == g, g.color()) { gainF = if (gainF == g) null else g }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            if (visible.isEmpty()) {
                item { EmptyState(if (events.isEmpty()) "Looking for events… The first scan takes a minute or two." else "Nothing matches these filters.") }
            }

            if (sort == SortBy.SOON) {
                val groups = visible.groupBy { e -> e.startMs?.let { Instant.ofEpochMilli(it).atZone(SGT).toLocalDate().toEpochDay() } ?: Long.MAX_VALUE }
                groups.forEach { (day, list) ->
                    stickyHeader(key = "h$day") {
                        Text(
                            if (day == Long.MAX_VALUE) "DATE TO BE CONFIRMED" else dayLabel(list.first().startMs!!),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    items(list, key = { it.id }) { e ->
                        EventCard(e, isNew(e, user), e.id in user.kept, { onOpen(e) }, { onToggleSave(e) }, eligibility = eligibility[e.id]?.status)
                    }
                }
            } else {
                items(visible, key = { it.id }) { e ->
                    EventCard(e, isNew(e, user), e.id in user.kept, { onOpen(e) }, { onToggleSave(e) }, showDate = true, eligibility = eligibility[e.id]?.status)
                }
            }
        }
        if (showTop) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = Orange, contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(Icons.Filled.KeyboardArrowUp, "Back to top") }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, color: Color = Orange, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick,
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        shape = RoundedCornerShape(20.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = color.copy(alpha = 0.16f),
            selectedLabelColor = color,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = MaterialTheme.colorScheme.outline, selectedBorderColor = color,
        ),
    )
}

@Composable
fun EmptyState(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
fun SavedScreen(events: List<Event>, user: UserState, onOpen: (Event) -> Unit, onToggleSave: (Event) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val byId = events.associateBy { it.id }
    val now = System.currentTimeMillis()
    val going = user.going.mapNotNull { byId[it] }.sortedBy { it.startMs ?: Long.MAX_VALUE }
    val interested = (user.interested - user.going).mapNotNull { byId[it] }.sortedBy { it.startMs ?: Long.MAX_VALUE }
    val list = if (tab == 0) going else interested
    Column(Modifier.fillMaxSize()) {
        Text("Saved", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp))
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background, contentColor = Orange) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Going (${going.size})", fontWeight = FontWeight.Bold) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Interested (${interested.size})", fontWeight = FontWeight.Bold) })
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            if (list.isEmpty()) item {
                EmptyState(if (tab == 0) "Mark events as Going from their page. You'll get a reminder the day before, with what to prepare." else "Tap the bookmark on any event to keep it here.")
            }
            items(list, key = { it.id }) { e ->
                val past = (e.endMs ?: e.startMs ?: Long.MAX_VALUE) < now
                Box(Modifier.clickable { onOpen(e) }) {
                    EventCard(e, false, true, { onOpen(e) }, { onToggleSave(e) }, showDate = true)
                    if (past) Text("PAST", style = MaterialTheme.typography.labelSmall, color = Color.Gray, modifier = Modifier.align(Alignment.TopEnd).padding(14.dp))
                }
            }
        }
    }
}
