package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sg.eventradar.core.Event
import sg.eventradar.core.GainType
import sg.eventradar.core.Travel

enum class SortBy(val label: String, val short: String, val icon: ImageVector) {
    DATE("Happening soonest", "Soonest", Icons.Filled.Event),
    MATCH("Best match for you", "Best match", Icons.Filled.Star),
    NEWEST("Most recently found", "Recently found", Icons.Filled.Radar),
    CLOSEST("Closest to your campus", "Closest", Icons.Filled.DirectionsTransit),
    DEADLINE("Registration closing soonest", "Closing soon", Icons.Filled.HourglassBottom),
    FREE("Free events first", "Free first", Icons.Filled.MoneyOff),
}

/** What the lists are narrowed down to. */
data class FeedFilter(
    val gains: Set<GainType> = emptySet(),
    val topics: Set<String> = emptySet(),
    val onlyFree: Boolean = false,
    val onlyNew: Boolean = false,
    val nearby: Boolean = false,
    val onlyEligible: Boolean = false,
) {
    val count: Int get() = gains.size + topics.size + listOf(onlyFree, onlyNew, nearby, onlyEligible).count { it }

    fun accepts(e: Event, f: FeedCtx): Boolean =
        (gains.isEmpty() || e.gains.any { it.type in gains }) &&
            (topics.isEmpty() || e.topics.any { it in topics }) &&
            (!onlyFree || e.isFree == true) &&
            (!onlyNew || isNew(e, f.user)) &&
            (!nearby || e.isOnline || (Travel.minutes(e, f.profile.university) ?: 999) <= 45) &&
            (!onlyEligible || f.status(e) == sg.eventradar.core.EligibilityStatus.ELIGIBLE)
}

/** Keeps each tab's sort and filters while the app is open, so switching tabs doesn't reset them. */
object ListPrefs {
    val discoverSort = mutableStateOf(SortBy.DATE)
    val discoverFilter = mutableStateOf(FeedFilter())
    val forYouSort = mutableStateOf(SortBy.NEWEST)
    val forYouFilter = mutableStateOf(FeedFilter())
    val savedSort = mutableStateOf(SortBy.DATE)
}

fun sortEvents(list: List<Event>, sort: SortBy, f: FeedCtx): List<Event> = when (sort) {
    SortBy.DATE -> list.sortedWith(compareBy<Event> { it.startMs ?: Long.MAX_VALUE }.thenByDescending { f.match(it) })
    SortBy.MATCH -> list.sortedByDescending { f.match(it) }
    SortBy.NEWEST -> list.sortedWith(compareByDescending<Event> { it.firstSeenMs / 86_400_000L }.thenByDescending { f.match(it) })
    SortBy.CLOSEST -> list.sortedWith(compareBy<Event> { if (it.isOnline) 0 else Travel.minutes(it, f.profile.university) ?: 999 }.thenBy { it.startMs ?: Long.MAX_VALUE })
    SortBy.DEADLINE -> list.sortedWith(compareBy<Event> { it.regDeadlineMs ?: it.startMs ?: Long.MAX_VALUE })
    SortBy.FREE -> list.sortedWith(compareByDescending<Event> { it.isFree == true }.thenBy { it.startMs ?: Long.MAX_VALUE })
}

/**
 * Two buttons (Sort, Filters) and, under them, every active filter as a removable chip that wraps
 * onto new lines, so nothing hides off the side of the screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortFilterBar(
    sort: SortBy,
    onSort: (SortBy) -> Unit,
    filter: FeedFilter?,
    onFilter: (FeedFilter) -> Unit,
    events: List<Event>,
    f: FeedCtx,
    resultCount: Int,
) {
    var sortOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BarButton(Icons.AutoMirrored.Filled.Sort, "Sort: " + sort.short, 0, Modifier.weight(1f)) { sortOpen = true }
        if (filter != null) BarButton(Icons.Filled.Tune, "Filters", filter.count, Modifier.weight(1f)) { filterOpen = true }
    }
    if (filter != null && filter.count > 0) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (filter.onlyNew) RemovableChip("New only") { onFilter(filter.copy(onlyNew = false)) }
            if (filter.onlyFree) RemovableChip("Free only") { onFilter(filter.copy(onlyFree = false)) }
            if (filter.nearby) RemovableChip("Within 45 minutes") { onFilter(filter.copy(nearby = false)) }
            if (filter.onlyEligible) RemovableChip("Open to me") { onFilter(filter.copy(onlyEligible = false)) }
            filter.gains.forEach { g -> RemovableChip(g.short()) { onFilter(filter.copy(gains = filter.gains - g)) } }
            filter.topics.forEach { t -> RemovableChip(t) { onFilter(filter.copy(topics = filter.topics - t)) } }
            TextButton(onClick = { onFilter(FeedFilter()) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Clear all", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
    if (sortOpen) SortSheet(sort, { onSort(it); sortOpen = false }) { sortOpen = false }
    if (filterOpen && filter != null) FilterSheet(filter, onFilter, events, f, resultCount) { filterOpen = false }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, badge: Int, modifier: Modifier, onClick: () -> Unit) {
    val press = rememberPress(squeeze = 0.95f, onClick = onClick)
    val pill = RoundedCornerShape(50)
    Row(
        modifier.then(press.scale).height(44.dp).glass(pill, alpha = 0.7f).then(press.click).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
        if (badge > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(20.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                Text("$badge", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RemovableChip(label: String, onRemove: () -> Unit) {
    val press = rememberPress(squeeze = 0.92f, onClick = onRemove)
    val pill = RoundedCornerShape(50)
    Row(
        Modifier.then(press.scale).clip(pill).background(Accent.copy(alpha = 0.14f)).border(1.dp, Accent, pill).then(press.click)
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Filled.Close, "Remove $label", tint = Accent, modifier = Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(current: SortBy, onPick: (SortBy) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(bottom = 28.dp)) {
            Text("Sort by", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            SortBy.entries.forEach { s ->
                SettingRow(s.icon, s.label, onClick = { onPick(s) }, trailing = {
                    RadioButton(s == current, { onPick(s) }, colors = RadioButtonDefaults.colors(selectedColor = Accent))
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(filter: FeedFilter, onFilter: (FeedFilter) -> Unit, events: List<Event>, f: FeedCtx, resultCount: Int, onDismiss: () -> Unit) {
    val topics = remember(events) { events.flatMap { it.topics }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filters", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (filter.count > 0) TextButton(onClick = { onFilter(FeedFilter()) }) { Text("Clear all", color = Accent, fontWeight = FontWeight.Bold) }
            }
            Label("Show only")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("New", filter.onlyNew, icon = Icons.Filled.FiberNew) { onFilter(filter.copy(onlyNew = !filter.onlyNew)) }
                Chip("Free", filter.onlyFree, icon = Icons.Filled.MoneyOff) { onFilter(filter.copy(onlyFree = !filter.onlyFree)) }
                if (Travel.campus(f.profile.university) != null)
                    Chip("Within 45 minutes of campus", filter.nearby, icon = Icons.Filled.DirectionsTransit) { onFilter(filter.copy(nearby = !filter.nearby)) }
                if (!f.profile.isEmpty)
                    Chip("Definitely open to me", filter.onlyEligible, icon = Icons.Filled.CheckCircle) { onFilter(filter.copy(onlyEligible = !filter.onlyEligible)) }
            }
            Label("Kind of event")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GainType.entries.forEach { g ->
                    Chip(g.short(), g in filter.gains, g.color(), g.icon()) { onFilter(filter.copy(gains = if (g in filter.gains) filter.gains - g else filter.gains + g)) }
                }
            }
            if (topics.isNotEmpty()) {
                Label("Topic")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topics.forEach { t -> Chip(t, t in filter.topics) { onFilter(filter.copy(topics = if (t in filter.topics) filter.topics - t else filter.topics + t)) } }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(if (resultCount == 1) "Show 1 event" else "Show $resultCount events", Modifier.fillMaxWidth(), onClick = onDismiss)
        }
    }
}
