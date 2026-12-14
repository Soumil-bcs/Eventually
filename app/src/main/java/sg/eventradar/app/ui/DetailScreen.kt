package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import sg.eventradar.app.data.UserState
import sg.eventradar.core.Dates
import sg.eventradar.core.EligibilityResult
import sg.eventradar.core.Event
import sg.eventradar.core.Venues

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    e: Event,
    user: UserState,
    onBack: () -> Unit,
    onToggleInterested: () -> Unit,
    onToggleGoing: () -> Unit,
    onHide: () -> Unit,
    onTogglePrep: (Int) -> Unit,
    onNote: (String) -> Unit,
    eligibility: EligibilityResult? = null,
    hasProfile: Boolean = false,
    onEditProfile: () -> Unit = {},
    regFields: List<Pair<String, String>> = emptyList(),
) {
    val ctx = LocalContext.current
    val accent = mainGain(e)?.color() ?: Orange
    val interested = e.id in user.interested
    val going = e.id in user.going
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
        // Cover: event image, or a solid block in the main gain colour.
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 8f).background(accent)) {
            if (e.imageUrl != null) {
                AsyncImage(model = e.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.25f)))))
            } else {
                Text(mainGain(e)?.emoji ?: "📅", fontSize = 64.sp, modifier = Modifier.align(Alignment.Center))
            }
            IconButton(
                onClick = onBack,
                colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.35f), contentColor = Color.White),
                modifier = Modifier.statusBarsPadding().padding(8.dp),
            ) { Icon(Icons.Filled.ArrowBack, "Back") }
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(whenText(e).uppercase(), style = MaterialTheme.typography.labelSmall, color = accent)
                e.startMs?.let { Text("  ·  " + countdown(it).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Spacer(Modifier.height(4.dp))
            Text(e.title, style = MaterialTheme.typography.titleLarge)
            e.organiser?.let { Text("by $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreBadge(e.score, 46)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(scoreLabel(e.score), fontWeight = FontWeight.ExtraBold, color = scoreColor(e.score))
                    Text(
                        "Career match ${e.score}/100" + if (e.forStudents) " · aimed at students" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Actions, Interested / Going like student event apps
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Action(if (interested) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Interested", interested, onToggleInterested)
            Action(if (going) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle, "Going", going, onToggleGoing)
            Action(Icons.Filled.CalendarMonth, "Calendar", false) { addToCalendar(ctx, e) }
            Action(Icons.Filled.Share, "Share", false) { share(ctx, e) }
            Action(Icons.Filled.VisibilityOff, "Hide", false) { onHide(); onBack() }
        }

        Button(
            onClick = { openUrl(ctx, e.registerUrl ?: e.url) },
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(50.dp),
        ) { Text("Register / view on ${host(e.registerUrl ?: e.url)}", fontWeight = FontWeight.Bold) }

        if (regFields.isNotEmpty()) {
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            var copied by remember(e.id) { mutableStateOf<String?>(null) }
            Text("Tap to copy for the sign-up form" + (copied?.let { " · copied $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                regFields.forEach { (label, value) ->
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Orange,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Orange.copy(alpha = 0.10f))
                            .clickable { clip.setText(androidx.compose.ui.text.AnnotatedString(value)); copied = label }
                            .padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }

        SectionTitle("The details")
        InfoRow(Icons.Filled.Schedule, whenText(e), listOfNotNull(timeRange(e).takeIf { e.startMs != null }, duration(e)).joinToString(" · "))
        val place = listOfNotNull(e.venueName, e.address).distinct()
        if (place.isNotEmpty()) {
            val known = Venues.matchKnown(e)
            InfoRow(Icons.Filled.Place, place.first(), listOfNotNull(place.getOrNull(1), known?.let { "${it.name}: ${it.about}" }).joinToString("\n"),
                action = if (!e.isOnline) "Map" to { openMaps(ctx, place.last()) } else null)
        }
        InfoRow(Icons.Filled.Paid, e.priceText ?: if (e.isFree == true) "Free" else "Price not listed", if (e.priceText == null && e.isFree == null) "Check the event page" else null)
        regText(e)?.let { r ->
            InfoRow(Icons.Filled.HowToReg, r, e.regDeadlineMs?.let { "Closes " + Dates.format(it, "EEE d MMM, h:mm a") + " (" + countdown(it) + ")" }, tint = regColor(e.registration))
        }
        if (e.guestCount != null || e.hosts.isNotEmpty()) {
            InfoRow(Icons.Filled.Groups, e.guestCount?.let { "$it people going" } ?: "Hosts", e.hosts.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Hosted by $it" })
        }

        if (eligibility != null) {
            SectionTitle("Can you go?")
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(eligibility.status.label(), fontWeight = FontWeight.ExtraBold, color = eligibility.status.color())
                Text(eligibility.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                eligibility.restrictions.forEach { r ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        (when (r.ok) { true -> "✓ "; false -> "✗ "; null -> "? " }) + r.label, fontWeight = FontWeight.SemiBold,
                        color = when (r.ok) { true -> Color(0xFF16A34A); false -> Color(0xFFDC2626); null -> Color(0xFFF59E0B) },
                    )
                    Text("“${r.quote}”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!hasProfile) TextButton(onClick = onEditProfile) { Text("Add your details to check this automatically", color = Orange, fontWeight = FontWeight.Bold) }
                Text("Based on the event's wording, so double-check on the event page.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (e.gains.isNotEmpty()) {
            SectionTitle("Why it's worth going")
            e.gains.forEach { g ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(g.type.color()))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(g.type.emoji + " " + g.type.label, fontWeight = FontWeight.Bold, color = g.type.color())
                        Text(g.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (e.topics.isNotEmpty()) {
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    e.topics.forEach {
                        Text(it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        }

        if (e.prep.isNotEmpty()) {
            SectionTitle("How to prepare")
            val done = user.prepDone[e.id] ?: emptySet()
            e.prep.forEachIndexed { i, step ->
                Row(Modifier.fillMaxWidth().clickable { onTogglePrep(i) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = i in done, onCheckedChange = { onTogglePrep(i) }, colors = CheckboxDefaults.colors(checkedColor = Orange))
                    Text(step, style = MaterialTheme.typography.bodyMedium,
                        color = if (i in done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        if (e.description.isNotBlank()) {
            SectionTitle("About this event")
            var expanded by remember(e.id) { mutableStateOf(false) }
            Text(
                e.description, style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 12, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (e.description.lines().size > 12 || e.description.length > 700) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(if (expanded) "Show less" else "Read everything", color = Orange, fontWeight = FontWeight.Bold)
                }
            }
        }

        SectionTitle("Where it was found")
        e.sources.sortedBy { it.firstSeenMs }.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().clickable { openUrl(ctx, s.url) }.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(if (i == 0) "①" else "•", color = Orange, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                Column {
                    Text(s.sourceName, fontWeight = FontWeight.SemiBold)
                    Text((if (i == 0) "First spotted " else "Also listed ") + Dates.format(s.firstSeenMs, "d MMM, h:mm a") + " · " + host(s.url),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SectionTitle("My notes")
        var note by remember(e.id) { mutableStateOf(user.notes[e.id] ?: "") }
        OutlinedTextField(
            value = note, onValueChange = { note = it; onNote(it) },
            placeholder = { Text("Who you met, what you learned, follow-ups…") },
            minLines = 3, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(40.dp))
    }
}

private fun host(url: String) = runCatching { java.net.URI(url).host.removePrefix("www.") }.getOrDefault("site")

private fun duration(e: Event): String? {
    val s = e.startMs ?: return null
    val end = e.endMs ?: return null
    val mins = (end - s) / 60_000L
    if (mins <= 0) return null
    return when {
        mins < 60 -> "$mins min"
        mins < 24 * 60 -> if (mins % 60 == 0L) "${mins / 60} h" else "${mins / 60} h ${mins % 60} min"
        else -> "${(mins + 12 * 60) / (24 * 60)} days"
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (active) Orange else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (active) Orange else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, sub: String?, tint: Color = Orange, action: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) TextButton(onClick = action.second) { Text(action.first, color = Orange, fontWeight = FontWeight.Bold) }
    }
    HorizontalDivider(Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
