package sg.eventradar.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sg.eventradar.core.Dates
import sg.eventradar.core.EligibilityStatus
import sg.eventradar.core.Event
import sg.eventradar.core.GainType
import sg.eventradar.core.RegStatus
import sg.eventradar.core.SGT
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ------------------------------------------------------------------ text helpers

fun timeRange(e: Event): String {
    val s = e.startMs ?: return "Date TBC"
    if (e.allDay) return "Time TBC"
    val start = Dates.format(s, "h:mm a")
    val end = e.endMs?.let {
        if (it / 86_400_000L == s / 86_400_000L) Dates.format(it, "h:mm a") else Dates.format(it, "d MMM, h:mm a")
    }
    return if (end != null) "$start – $end" else start
}

fun dayLabel(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(SGT).toLocalDate()
    val today = LocalDate.now(SGT)
    return when (ChronoUnit.DAYS.between(today, d)) {
        0L -> "TODAY · " + Dates.format(ms, "EEE d MMM").uppercase()
        1L -> "TOMORROW · " + Dates.format(ms, "EEE d MMM").uppercase()
        else -> Dates.format(ms, "EEEE d MMM").uppercase()
    }
}

/** e.g. "Sat 20 Dec, 6:30 PM". */
fun whenText(e: Event): String {
    val s = e.startMs ?: return "Date TBC"
    return Dates.format(s, "EEE d MMM") + if (e.allDay) "" else ", " + Dates.format(s, "h:mm a")
}

fun countdown(ms: Long): String {
    val diff = ms - System.currentTimeMillis()
    if (diff < 0) return "happening now"
    val days = diff / 86_400_000L
    val hours = diff / 3_600_000L
    return when {
        days >= 14 -> "in ${days / 7} weeks"
        days >= 2 -> "in $days days"
        hours >= 1 -> "in $hours h"
        else -> "in ${diff / 60_000L} min"
    }
}

fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val m = (System.currentTimeMillis() - ms) / 60_000L
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / 1440} days ago"
    }
}

fun regText(e: Event): String? = when (e.registration) {
    RegStatus.OPEN -> "Registration open"
    RegStatus.NOT_YET_OPEN -> "Registration not open yet"
    RegStatus.APPROVAL_REQUIRED -> "Apply: host approves guests"
    RegStatus.NEAR_CAPACITY -> "Almost full" + (e.spotsRemaining?.let { " · $it spots left" } ?: "")
    RegStatus.WAITLIST -> "Waitlist only"
    RegStatus.SOLD_OUT -> "Full"
    RegStatus.CLOSED -> "Registration closed"
    RegStatus.CANCELLED -> "Cancelled"
    RegStatus.UNKNOWN -> null
}

fun regColor(r: RegStatus): Color = when (r) {
    RegStatus.OPEN -> Color(0xFF16A34A)
    RegStatus.APPROVAL_REQUIRED, RegStatus.NEAR_CAPACITY, RegStatus.WAITLIST, RegStatus.NOT_YET_OPEN -> Color(0xFFF59E0B)
    RegStatus.SOLD_OUT, RegStatus.CLOSED, RegStatus.CANCELLED -> Color(0xFFDC2626)
    RegStatus.UNKNOWN -> Color(0xFF9CA3AF)
}

fun mainGain(e: Event): GainType? = e.gains.minByOrNull { it.type.ordinal }?.type

// ------------------------------------------------------------------ intents

fun openUrl(context: Context, url: String) {
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {}
}

fun openMaps(context: Context, query: String) {
    openUrl(context, "geo:0,0?q=" + Uri.encode(query))
}

fun addToCalendar(context: Context, e: Event) {
    val start = e.startMs ?: return
    val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.endMs ?: (start + 2 * 3_600_000L))
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.allDay)
        .putExtra(CalendarContract.Events.TITLE, e.title)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(e.venueName, e.address).distinct().joinToString(", "))
        .putExtra(CalendarContract.Events.DESCRIPTION, (e.registerUrl ?: e.url) + "\n\n" + e.description.take(1500))
    try { context.startActivity(i) } catch (_: ActivityNotFoundException) {}
}

fun share(context: Context, e: Event) {
    val text = "${e.title}\n${whenText(e)}${e.venueName?.let { " · $it" } ?: ""}\n${e.url}"
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share event"))
}

// ------------------------------------------------------------------ small pieces

@Composable
fun GainBadge(type: GainType, modifier: Modifier = Modifier) {
    val c = type.color()
    Text(
        text = "${type.emoji} ${type.label}",
        color = c,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
fun ScoreBadge(score: Int, size: Int = 40) {
    val c = scoreColor(score)
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(c.copy(alpha = 0.14f)).border(2.dp, c, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("$score", color = c, fontWeight = FontWeight.ExtraBold, fontSize = (size * 0.36).sp)
    }
}

@Composable
fun NewDot() {
    Text(
        "NEW", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Orange).padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** List card: coloured strip on the left (main gain), time first, then title, place and badges. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventCard(
    e: Event,
    isNew: Boolean,
    saved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    showDate: Boolean = false,
    eligibility: EligibilityStatus? = null,
) {
    val strip = mainGain(e)?.color() ?: MaterialTheme.colorScheme.outline
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(strip))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (showDate) whenText(e) else timeRange(e)).uppercase(),
                    style = MaterialTheme.typography.labelSmall, color = strip,
                )
                if (isNew) { Spacer(Modifier.width(6.dp)); NewDot() }
            }
            Spacer(Modifier.height(3.dp))
            Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(
                e.venueName?.let { "📍 $it" },
                e.priceText,
                e.registration.takeIf { it != RegStatus.OPEN && it != RegStatus.UNKNOWN }?.let { regText(e) },
            ).joinToString("  ·  ")
            if (line.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (e.gains.isNotEmpty() || eligibility != null) {
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 1) {
                    if (eligibility != null && eligibility != EligibilityStatus.ELIGIBLE) EligibilityTag(eligibility)
                    e.gains.take(3).forEach { GainBadge(it.type) }
                }
            }
        }
        Column(Modifier.padding(top = 8.dp, end = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ScoreBadge(e.score)
            IconButton(onClick = onToggleSave) {
                Icon(
                    if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (saved) "Remove from saved" else "Save",
                    tint = if (saved) Orange else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
    )
}

fun EligibilityStatus.color(): Color = when (this) {
    EligibilityStatus.ELIGIBLE -> Color(0xFF16A34A)
    EligibilityStatus.CHECK -> Color(0xFFF59E0B)
    EligibilityStatus.NOT_ELIGIBLE -> Color(0xFFDC2626)
}

fun EligibilityStatus.label(): String = when (this) {
    EligibilityStatus.ELIGIBLE -> "✅ You can go"
    EligibilityStatus.CHECK -> "⚠️ Check eligibility"
    EligibilityStatus.NOT_ELIGIBLE -> "⛔ Not open to you"
}

@Composable
fun EligibilityTag(status: EligibilityStatus) {
    val c = status.color()
    Text(
        status.label(), color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, c, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
