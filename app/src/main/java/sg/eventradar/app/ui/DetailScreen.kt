package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import sg.eventradar.app.data.UserState
import sg.eventradar.core.Dates
import sg.eventradar.core.EligibilityResult
import sg.eventradar.core.EligibilityStatus
import sg.eventradar.core.Event
import sg.eventradar.core.Personal
import sg.eventradar.core.RegStatus
import sg.eventradar.core.Venues

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    e: Event,
    user: UserState,
    match: Personal.Match?,
    eligibility: EligibilityResult?,
    hasProfile: Boolean,
    onBack: () -> Unit,
    onToggleSaved: () -> Unit,
    onToggleGoing: () -> Unit,
    onHide: () -> Unit,
    onTogglePrep: (Int) -> Unit,
    onEditProfile: () -> Unit,
    travelMinutes: Int? = null,
) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val saved = e.id in user.kept
    val going = e.id in user.going
    val score = match?.score ?: e.score

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Banner only when the event has its own picture; otherwise a plain top bar.
        var imageOk by remember(e.id) { mutableStateOf(e.imageUrl != null) }
        val buttons: @Composable RowScope.() -> Unit = {
            CircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.weight(1f))
            CircleButton(Icons.Filled.Share, "Share") { share(ctx, e) }
            CircleButton(if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (saved) "Remove from saved" else "Save",
                tint = if (saved) Accent else c.onSurface, onClick = onToggleSaved)
        }
        if (imageOk) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                AsyncImage(model = e.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    onError = { imageOk = false })
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, c.background))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
            }
        } else {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
        }

        // Title (with a date tile when there's no banner)
        Row(Modifier.padding(horizontal = 20.dp, vertical = if (imageOk) 0.dp else 4.dp), verticalAlignment = Alignment.Top) {
            if (!imageOk) { DateTile(e.startMs); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(
                    whenText(e) + (e.startMs?.let { " · " + countdown(it) } ?: ""),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Accent,
                )
                Spacer(Modifier.height(4.dp))
                Text(e.title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
                e.organiser?.let { Hint("By $it", Modifier.padding(top = 2.dp)) }
            }
        }

        // Match summary
        MCard(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MatchRing(score, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(scoreLabel(score), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = scoreColor(score))
                    val why = match?.reasons?.take(2)?.takeIf { it.isNotEmpty() } ?: e.gains.take(2).map { it.type.label }
                    why.forEach { Hint("• $it") }
                }
            }
            if (eligibility != null && hasProfile) {
                Spacer(Modifier.height(10.dp))
                Tag(eligibility.status.label(), eligibility.status.color(), eligibility.status.icon())
            }
        }

        // Register + actions
        Column(Modifier.padding(horizontal = 16.dp)) {
            sg.eventradar.core.DontMiss.reason(e)?.let { why ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.12f))
                    .border(1.dp, Accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bolt, null, tint = Accent)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Apply early", fontWeight = FontWeight.Bold, color = Accent)
                        Hint(why)
                    }
                }
            }
            val seats = sg.eventradar.core.Availability.seats(e)
            if (seats == sg.eventradar.core.Availability.Seats.FULL || seats == sg.eventradar.core.Availability.Seats.WAITLIST) {
                val col = if (seats == sg.eventradar.core.Availability.Seats.FULL) badColor() else warnColor()
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(col.copy(alpha = 0.12f))
                    .border(1.dp, col.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EventBusy, null, tint = col)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(when {
                            e.registration == RegStatus.CANCELLED -> "This event has been cancelled"
                            seats == sg.eventradar.core.Availability.Seats.WAITLIST -> "Fully booked: waitlist only"
                            e.regDeadlineMs != null && e.regDeadlineMs!! < System.currentTimeMillis() -> "Registration has closed"
                            else -> "Fully booked or closed"
                        }, fontWeight = FontWeight.Bold, color = col)
                        Hint("Eventually keeps this out of your feed and notifications.")
                    }
                }
            }
            val label = when (e.registration) {
                RegStatus.NOT_YET_OPEN -> "Not open yet · View on ${host(e.registerUrl ?: e.url)}"
                RegStatus.CLOSED, RegStatus.SOLD_OUT -> "View on ${host(e.registerUrl ?: e.url)}"
                RegStatus.WAITLIST -> "Join the waitlist"
                else -> "Register on ${host(e.registerUrl ?: e.url)}"
            }
            PrimaryButton(label, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Filled.OpenInNew) { openUrl(ctx, e.registerUrl ?: e.url) }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                Action(if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Save", saved, onToggleSaved)
                Action(if (going) Icons.Filled.CheckCircle else Icons.Filled.CheckCircleOutline, "Going", going, onToggleGoing)
                val inCal = e.id in user.calendarIds
                var calNote by remember(e.id) { mutableStateOf<String?>(null) }
                val askCal = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                ) { granted ->
                    if (granted.values.all { it }) { if (sg.eventradar.app.data.PhoneCalendar.toggle(ctx, e)) calNote = "Added to your calendar" }
                    else addToCalendar(ctx, e)
                }
                Action(if (inCal) Icons.Filled.EventAvailable else Icons.Filled.CalendarMonth, if (inCal) "In calendar" else "Calendar", inCal) {
                    when {
                        e.startMs == null -> addToCalendar(ctx, e)
                        sg.eventradar.app.data.PhoneCalendar.allowed(ctx) -> {
                            val added = sg.eventradar.app.data.PhoneCalendar.toggle(ctx, e)
                            calNote = if (added) "Added to your calendar" else if (inCal) "Removed from your calendar" else null
                            if (!added && !inCal) addToCalendar(ctx, e)
                        }
                        else -> askCal.launch(arrayOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR))
                    }
                }
                calNote?.let { msg -> LaunchedEffect(msg) { android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show(); calNote = null } }
                Action(Icons.Filled.VisibilityOff, "Hide", false) { onHide(); onBack() }
            }
        }

        // Key facts
        SectionHeader(Icons.Filled.Info, "Details")
        Group {
            Info(Icons.Filled.Schedule, whenText(e), listOfNotNull(timeRange(e).takeIf { e.startMs != null }, duration(e)).joinToString(" · "))
            val place = listOfNotNull(e.venueName, e.address).distinct()
            if (place.isNotEmpty() || e.isOnline) {
                RowDivider()
                Info(
                    if (e.isOnline) Icons.Filled.Videocam else Icons.Filled.Place,
                    place.firstOrNull() ?: "Online",
                    listOfNotNull(place.getOrNull(1), travelMinutes?.takeIf { !e.isOnline }?.let { "About $it minutes from your campus" }).joinToString("\n").ifEmpty { null },
                    onClick = if (!e.isOnline && place.isNotEmpty()) ({ openMaps(ctx, place.last()) }) else null,
                )
            }
            RowDivider()
            Info(Icons.Filled.Payments, e.priceText ?: if (e.isFree == true) "Free" else "Price not listed",
                if (e.priceText == null && e.isFree == null) "Check the event's page" else null)
            regText(e)?.let { r ->
                RowDivider()
                Info(Icons.Filled.HowToReg, r, e.regDeadlineMs?.let { "Closes " + Dates.format(it, "EEEE d MMMM, h:mm a") + " (" + countdown(it) + ")" }, tint = regColor(e.registration))
            }
            if (e.guestCount != null || e.hosts.isNotEmpty()) {
                RowDivider()
                Info(Icons.Filled.Groups, e.guestCount?.let { if (it == 1) "1 person going" else "$it people going" } ?: "Hosts", e.hosts.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Hosted by $it" })
            }
        }
        Spacer(Modifier.height(10.dp))

        // Folded extras
        if (e.gains.isNotEmpty() || !match?.reasons.isNullOrEmpty()) {
            Collapsible(Icons.Filled.AutoAwesome, "Why it's a match", e.gains.joinToString(" · ") { it.type.short() }) {
                match?.reasons?.takeIf { it.isNotEmpty() }?.let { ItemList(it, Icons.Filled.Check); Spacer(Modifier.height(8.dp)) }
                e.gains.forEach { g ->
                    Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surfaceContainerHigh)
                        .border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.Top) {
                        Icon(g.type.icon(), null, tint = g.type.color(), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(g.type.label, fontWeight = FontWeight.Bold, color = g.type.color())
                            Hint(g.reason)
                        }
                    }
                }
                if (e.topics.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    e.topics.forEach { Tag(it, c.onSurfaceVariant) }
                }
            }
        }

        if (eligibility != null) {
            val st = eligibility.status
            Collapsible(st.icon(), "Can you attend?", if (hasProfile) eligibility.summary else "Add your details to check", initiallyOpen = st == EligibilityStatus.NOT_ELIGIBLE, tint = st.color()) {
                Text(st.label(), fontWeight = FontWeight.Bold, color = st.color())
                Hint(eligibility.summary)
                eligibility.restrictions.forEach { r ->
                    Spacer(Modifier.height(8.dp))
                    val col = when (r.ok) { true -> goodColor(); false -> badColor(); null -> warnColor() }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surfaceContainerHigh)
                        .border(1.dp, col.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(when (r.ok) { true -> Icons.Filled.CheckCircle; false -> Icons.Filled.Cancel; null -> Icons.AutoMirrored.Filled.Help },
                            null, tint = col, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.label, fontWeight = FontWeight.Bold, color = c.onSurface)
                            Text(when (r.ok) { true -> "You meet this"; false -> "You don't meet this"; null -> "Can't tell from your details: read the rule" },
                                style = MaterialTheme.typography.bodySmall, color = col, fontWeight = FontWeight.SemiBold)
                            Text("“${r.quote}”", style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                                color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                if (!hasProfile) TextButton(onClick = onEditProfile) { Text("Add your details", color = Accent, fontWeight = FontWeight.Bold) }
                Hint("This is based on the event's own wording, so double-check on the event's page.", Modifier.padding(top = 8.dp))
            }
        }

        if (e.prep.isNotEmpty()) {
            val done = user.prepDone[e.id] ?: emptySet()
            Collapsible(Icons.Filled.Checklist, "How to prepare", "${done.size} of ${e.prep.size} steps done") {
                e.prep.forEachIndexed { i, step ->
                    Row(Modifier.padding(vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (i in done) Accent.copy(alpha = 0.08f) else c.surfaceContainerHigh)
                        .border(1.dp, if (i in done) Accent.copy(alpha = 0.5f) else c.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { onTogglePrep(i) }.padding(end = 12.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = i in done, onCheckedChange = { onTogglePrep(i) },
                            colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = c.onPrimary, uncheckedColor = c.onSurfaceVariant))
                        Text(step, style = MaterialTheme.typography.bodyMedium, color = if (i in done) c.onSurfaceVariant else c.onSurface)
                    }
                }
            }
        }

        if (e.description.isNotBlank()) {
            Collapsible(Icons.Filled.Description, "About this event", e.description.lineSequence().firstOrNull { it.isNotBlank() }) {
                Text(e.description, style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
            }
        }

        Collapsible(Icons.Filled.Radar, "Where Eventually found it", e.sources.minByOrNull { it.firstSeenMs }?.let { "First found on ${it.sourceName}, ${ago(it.firstSeenMs)}" }) {
            e.sources.sortedBy { it.firstSeenMs }.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { openUrl(ctx, s.url) }.padding(vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(s.sourceName, fontWeight = FontWeight.SemiBold, color = c.onSurface)
                        Hint((if (i == 0) "First found " else "Also listed ") + Dates.format(s.firstSeenMs, "d MMMM, h:mm a") + " · " + host(s.url))
                    }
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = c.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            Venues.matchKnown(e)?.let { v -> Hint("${v.name}: ${v.about}", Modifier.padding(top = 8.dp)) }
        }
        Spacer(Modifier.height(48.dp).navigationBarsPadding())
    }
}

private fun duration(e: Event): String? {
    val s = e.startMs ?: return null
    val end = e.endMs ?: return null
    val mins = (end - s) / 60_000L
    if (mins <= 0) return null
    return when {
        mins < 60 -> "$mins minutes"
        mins < 24 * 60 -> (if (mins / 60 == 1L) "1 hour" else "${mins / 60} hours") + if (mins % 60 == 0L) "" else " ${mins % 60} minutes"
        else -> "${(mins + 12 * 60) / (24 * 60)} days"
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape)
                .background(if (active) Accent.copy(alpha = 0.16f) else c.surfaceContainer)
                .border(if (active) 1.5.dp else 1.dp, if (active) Accent else c.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (active) Accent else c.onSurface) }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) Accent else c.onSurfaceVariant)
    }
}

@Composable
private fun Info(icon: ImageVector, title: String, sub: String?, tint: Color = Accent, onClick: (() -> Unit)? = null) {
    if (onClick != null) SettingRow(icon, title, sub, tint = tint, onClick = onClick, trailing = { Icon(Icons.Filled.Map, "Map", tint = Accent) })
    else SettingRow(icon, title, sub, tint = tint)
}
