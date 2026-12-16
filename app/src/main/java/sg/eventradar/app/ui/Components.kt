package sg.eventradar.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sg.eventradar.core.CareerScorer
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
    val s = e.startMs ?: return "Date to be confirmed"
    if (e.allDay) return "All day"
    val start = Dates.format(s, "h:mm a")
    val end = e.endMs?.let {
        if (it / 86_400_000L == s / 86_400_000L) Dates.format(it, "h:mm a") else Dates.format(it, "d MMMM, h:mm a")
    }
    return if (end != null) "$start – $end" else start
}

fun dayLabel(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(SGT).toLocalDate()
    val today = LocalDate.now(SGT)
    return when (ChronoUnit.DAYS.between(today, d)) {
        0L -> "Today · " + Dates.format(ms, "EEEE d MMMM")
        1L -> "Tomorrow · " + Dates.format(ms, "EEEE d MMMM")
        else -> Dates.format(ms, "EEEE d MMMM")
    }
}

/** For example "Saturday 20 December, 6:30 PM". */
fun whenText(e: Event): String {
    val s = e.startMs ?: return "Date to be confirmed"
    return Dates.format(s, "EEEE d MMMM") + if (e.allDay) "" else ", " + Dates.format(s, "h:mm a")
}

/** "Today", "Tomorrow", "In 5 days": always about when the event happens. */
fun untilLabel(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(SGT).toLocalDate()
    val days = ChronoUnit.DAYS.between(LocalDate.now(SGT), d)
    return when {
        days < 0 -> "Started"
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        days < 14 -> "In $days days"
        days < 60 -> "In ${days / 7} weeks"
        days < 365 -> if (days / 30 == 1L) "In 1 month" else "In ${days / 30} months"
        else -> "Next year"
    }
}

fun countdown(ms: Long): String {
    val diff = ms - System.currentTimeMillis()
    if (diff < 0) return "happening now"
    val days = diff / 86_400_000L
    val hours = diff / 3_600_000L
    return when {
        days >= 14 -> "in ${days / 7} weeks"
        days >= 2 -> "in $days days"
        hours >= 2 -> "in $hours hours"
        hours == 1L -> "in 1 hour"
        else -> "in ${diff / 60_000L} minutes"
    }
}

fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val m = (System.currentTimeMillis() - ms) / 60_000L
    return when {
        m < 1 -> "just now"
        m == 1L -> "1 minute ago"
        m < 60 -> "$m minutes ago"
        m < 120 -> "1 hour ago"
        m < 48 * 60 -> "${m / 60} hours ago"
        else -> "${m / 1440} days ago"
    }
}

fun regText(e: Event): String? = when (e.registration) {
    RegStatus.OPEN -> "Registration open"
    RegStatus.NOT_YET_OPEN -> "Registration not open yet"
    RegStatus.APPROVAL_REQUIRED -> "The host approves each guest"
    RegStatus.NEAR_CAPACITY -> "Almost full" + (e.spotsRemaining?.let { " · $it ${if (it == 1) "place" else "places"} left" } ?: "")
    RegStatus.WAITLIST -> "Waitlist only"
    RegStatus.SOLD_OUT -> "Fully booked"
    RegStatus.CLOSED -> "Registration closed"
    RegStatus.CANCELLED -> "Cancelled"
    RegStatus.UNKNOWN -> null
}

@Composable
fun regColor(r: RegStatus): Color = when (r) {
    RegStatus.OPEN -> goodColor()
    RegStatus.APPROVAL_REQUIRED, RegStatus.NEAR_CAPACITY, RegStatus.WAITLIST, RegStatus.NOT_YET_OPEN -> warnColor()
    RegStatus.SOLD_OUT, RegStatus.CLOSED, RegStatus.CANCELLED -> badColor()
    RegStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

fun mainGain(e: Event): GainType? = e.gains.minByOrNull { it.type.ordinal }?.type

fun GainType.icon(): ImageVector = when (this) {
    GainType.HIRING -> Icons.Filled.Work
    GainType.MENTORSHIP -> Icons.Filled.School
    GainType.COMPETITION -> Icons.Filled.EmojiEvents
    GainType.SKILLS -> Icons.Filled.Build
    GainType.INDUSTRY -> Icons.Filled.Business
    GainType.NETWORKING -> Icons.Filled.Groups
    GainType.CREDITS -> Icons.Filled.CardGiftcard
}

/** Short names for the filter chips. */
fun GainType.short(): String = when (this) {
    GainType.HIRING -> "Hiring and internships"
    GainType.MENTORSHIP -> "Mentoring"
    GainType.COMPETITION -> "Hackathons and competitions"
    GainType.SKILLS -> "Hands-on workshops"
    GainType.INDUSTRY -> "Industry talks"
    GainType.NETWORKING -> "Networking"
    GainType.CREDITS -> "Free credits and perks"
}

fun host(url: String) = runCatching { java.net.URI(url).host.removePrefix("www.") }.getOrDefault("site")

// ------------------------------------------------------------------ intents

fun openUrl(context: Context, url: String) {
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {}
}

fun openMaps(context: Context, query: String) = openUrl(context, "geo:0,0?q=" + Uri.encode(query))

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

// ------------------------------------------------------------------ Morphe-style building blocks

val CardShape = RoundedCornerShape(22.dp)

/** True inside lists that already keep clear of the status bar (so sticky headers never slide under the clock). */
val LocalInsetHandled = staticCompositionLocalOf { false }

/**
 * A scrolling page that stops below the status bar, so headers that stick to the top sit under the
 * phone's clock and icons, not behind them, at any display size.
 */
@Composable
fun BelowStatusBar(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        CompositionLocalProvider(LocalInsetHandled provides true) { content() }
    }
}
private val Pill = RoundedCornerShape(50)

/** Rounded, outlined card. */
@Composable
fun MCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(enabled = onClick != null, squeeze = 0.975f) { onClick?.invoke() }
    Column(
        modifier
            .then(if (onClick != null) press.scale else Modifier)
            .fillMaxWidth()
            .clip(CardShape)
            .background(c.surfaceContainer)
            .border(1.dp, c.outline, CardShape)
            .then(if (onClick != null) press.click else Modifier)
            .padding(padding),
        content = content,
    )
}

/** A card holding settings rows, separated by thin lines. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    MCard(modifier.padding(horizontal = 16.dp), padding = 0.dp, content = content)

@Composable
fun RowDivider() = HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Section header with a blue icon, as in Morphe. */
@Composable
fun SectionHeader(icon: ImageVector, title: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun CircleButton(icon: ImageVector, desc: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    val press = rememberPress(squeeze = 0.88f, onClick = onClick)
    Box(
        modifier.then(press.scale).size(44.dp).glass(CircleShape, alpha = 0.7f).then(press.click),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
fun CircleProgress(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(modifier.size(44.dp).glass(CircleShape, alpha = 0.7f), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Accent)
    }
}

/** Big title on the left, round buttons on the right. */
@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (LocalInsetHandled.current) Modifier else Modifier.statusBarsPadding()).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            CircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (onBack == null) MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

data class NavItem(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0)

/** Floating pill navigation; the selected item is a blue-outlined tinted pill with its label. */
@Composable
fun PillNav(items: List<NavItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .shadow(18.dp, Pill, ambientColor = Accent.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.35f))
            .glass(Pill, fill = c.surfaceContainerHigh, alpha = 0.72f, blur = true)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val sel = item.key == selected
            val w by animateFloatAsState(if (sel) 1.9f else 1f,
                androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 380f), label = "w")
            val glow by animateFloatAsState(if (sel) 1f else 0f, label = "glow")
            val press = rememberPress(squeeze = 0.92f) { onSelect(item.key) }
            Row(
                Modifier
                    .weight(w)
                    .then(press.scale)
                    .height(50.dp)
                    .clip(Pill)
                    .background(Accent.copy(alpha = 0.16f * glow))
                    .border(1.5.dp, Accent.copy(alpha = glow), Pill)
                    .then(press.click),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgedBox(badge = {
                    if (item.badge > 0) Badge(containerColor = Accent, contentColor = c.onPrimary) { Text("${item.badge.coerceAtMost(99)}") }
                }) {
                    Icon(item.icon, item.label, tint = if (sel) Accent else c.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                if (sel) {
                    Spacer(Modifier.width(8.dp))
                    Text(item.label, color = Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Switch with a check / cross on the thumb. */
@Composable
fun MSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        thumbContent = { Icon(if (checked) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(SwitchDefaults.IconSize)) },
        colors = SwitchDefaults.colors(
            checkedThumbColor = c.onPrimary, checkedTrackColor = Accent, checkedIconColor = Accent, checkedBorderColor = Accent,
            uncheckedThumbColor = c.onSurfaceVariant, uncheckedTrackColor = c.surfaceContainerHighest,
            uncheckedBorderColor = c.outline, uncheckedIconColor = c.surfaceContainerHighest,
        ),
    )
}

@Composable
fun IconBubble(icon: ImageVector, tint: Color = Accent, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun SettingRow(
    icon: ImageVector?,
    title: String,
    subtitle: String? = null,
    tint: Color = Accent,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { IconBubble(icon, tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        else if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ToggleRow(icon: ImageVector?, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(icon, title, subtitle, onClick = { onChange(!checked) }, trailing = { MSwitch(checked, onChange) })

/** Selectable pill. */
@Composable
fun Chip(label: String, selected: Boolean, color: Color = Accent, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(squeeze = 0.92f, onClick = onClick)
    Row(
        Modifier
            .then(press.scale)
            .clip(Pill)
            .background(if (selected) color.copy(alpha = 0.16f) else c.surfaceContainer)
            .border(1.dp, if (selected) color else c.outline, Pill)
            .then(press.click)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ic = if (selected) Icons.Filled.Check else icon
        if (ic != null) {
            Icon(ic, null, tint = if (selected) color else c.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (selected) color else c.onSurface, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = Accent, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, shape = Pill,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = MaterialTheme.colorScheme.onPrimary),
        contentPadding = PaddingValues(horizontal = 22.dp),
        modifier = modifier.height(52.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Accent, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = Pill,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = modifier.height(48.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Text field that keeps its own text while typing, so saving on every key never moves the cursor. */
@Composable
fun Field(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    type: KeyboardType = KeyboardType.Text,
    onChange: (String?) -> Unit,
) {
    var text by remember(label) { mutableStateOf(value ?: "") }
    LaunchedEffect(value) { if (value != null && value != text.trim()) text = value }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onChange(it.trim().ifBlank { null }) },
        singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent, focusedLabelColor = Accent, cursorColor = Accent,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
        modifier = modifier.fillMaxWidth().padding(top = 6.dp),
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 14.dp, bottom = 6.dp))
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** Card whose body opens and closes, to keep pages short. */
@Composable
fun Collapsible(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    initiallyOpen: Boolean = false,
    tint: Color = Accent,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chev")
    MCard(modifier.padding(horizontal = 16.dp, vertical = 5.dp), padding = 0.dp) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, tint, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                if (!open && !subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ExpandMore, if (open) "Close" else "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(
            open,
            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 380f)) +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 60)),
            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 500f)) +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content)
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBubble(icon, size = 60.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ------------------------------------------------------------------ event pieces

@Composable
fun GainBadge(type: GainType, modifier: Modifier = Modifier) {
    val c = type.color()
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.13f)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(type.icon(), null, tint = c, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(type.short(), color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun Tag(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(3.dp)) }
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Ring around the match number: the fuller and greener, the better the event fits you. */
@Composable
fun MatchRing(score: Int, size: Dp = 46.dp) {
    val col = scoreColor(score)
    val track = MaterialTheme.colorScheme.outline
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.minDimension * 0.09f
            val inset = w / 2
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            drawArc(col, -90f, 360f * score.coerceIn(0, 100) / 100f, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text("$score", color = col, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.34f).sp)
    }
}

/**
 * When the event happens. The countdown ("In 12 days") is the headline, in the coloured band at the
 * top, with the date under it, so it can't be mistaken for the day the event was found.
 */
/**
 * Date colour, from green (today) through teal to blue (a month or more away), picked in OKLCH so the
 * steps look evenly spaced. White text stays readable on every step (contrast at least 4.5 to 1).
 * The web app, the extension and the website use the same seven colours.
 */
private val NearSteps = listOf(0xFF1B7F4A, 0xFF008564, 0xFF00847B, 0xFF008294, 0xFF007EAD, 0xFF007BC6, 0xFF1876DB).map { Color(it) }

fun nearColor(days: Long): Color = NearSteps[
    when {
        days <= 0 -> 0
        days == 1L -> 1
        days <= 3 -> 2
        days <= 7 -> 3
        days <= 14 -> 4
        days <= 30 -> 5
        else -> 6
    }
]

@Composable
fun DateTile(ms: Long?, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val page = RoundedCornerShape(12.dp)
    val days = ms?.let { ChronoUnit.DAYS.between(LocalDate.now(SGT), Instant.ofEpochMilli(it).atZone(SGT).toLocalDate()) }
    val band = if (days == null) c.onSurfaceVariant else nearColor(days)
    Column(
        modifier.width(62.dp).clip(page).background(c.surfaceContainerHighest).border(1.dp, band.copy(alpha = 0.6f), page),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().background(band).padding(horizontal = 3.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Text(
                if (ms == null) "DATE NOT SET" else untilLabel(ms).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, lineHeight = 12.sp, maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        if (ms == null) {
            Icon(Icons.Filled.EventNote, null, tint = c.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp).size(22.dp))
        } else {
            Text(Dates.format(ms, "d"), color = c.onSurface, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, modifier = Modifier.padding(top = 2.dp))
            val month = Dates.format(ms, "MMMM")
            // Full month names: "September" needs a smaller size to fit the 62 dp tile on one line.
            Text(month, color = c.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = if (month.length > 7) 9.sp else 11.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

/** When Eventually first found an event: a radar sweep icon and past tense, unlike the date tile. */
@Composable
fun FoundTag(ms: Long, fresh: Boolean) {
    val col = if (fresh) Accent else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(col.copy(alpha = if (fresh) 0.14f else 0.08f)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Radar, null, tint = col, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text((if (fresh) "New · found " else "Found ") + ago(ms), color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun EligibilityStatus.color(): Color = when (this) {
    EligibilityStatus.ELIGIBLE -> goodColor()
    EligibilityStatus.CHECK -> warnColor()
    EligibilityStatus.NOT_ELIGIBLE -> badColor()
}

fun EligibilityStatus.label(): String = when (this) {
    EligibilityStatus.ELIGIBLE -> "You can go"
    EligibilityStatus.CHECK -> "Check who can attend"
    EligibilityStatus.NOT_ELIGIBLE -> "Not open to you"
}

fun EligibilityStatus.icon(): ImageVector = when (this) {
    EligibilityStatus.ELIGIBLE -> Icons.Filled.CheckCircle
    EligibilityStatus.CHECK -> Icons.AutoMirrored.Filled.Help
    EligibilityStatus.NOT_ELIGIBLE -> Icons.Filled.Block
}

/** List card: date tile, title, one line of facts, up to two badges, match ring and heart. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventCard(
    e: Event,
    match: Int,
    isNew: Boolean,
    saved: Boolean,
    eligibility: EligibilityStatus?,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    travel: String? = null,
    showFound: Boolean = false,
    note: String? = null,
) {
    val c = MaterialTheme.colorScheme
    MCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.Top) {
            DateTile(e.startMs)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    if (e.startMs != null) Dates.format(e.startMs!!, "EEEE d MMMM") + (if (e.allDay) "" else ", " + Dates.format(e.startMs!!, "h:mm a")) else null,
                    e.venueName ?: if (e.isOnline) "Online" else null,
                    travel,
                    if (e.isFree == true) "Free" else e.priceText,
                ).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(7.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 1) {
                    if ((isNew || showFound) && e.firstSeenMs > 0) FoundTag(e.firstSeenMs, fresh = isNew)
                    if (eligibility == EligibilityStatus.NOT_ELIGIBLE || eligibility == EligibilityStatus.CHECK) Tag(eligibility.label(), eligibility.color(), eligibility.icon())
                    when (e.registration) {
                        RegStatus.NOT_YET_OPEN, RegStatus.WAITLIST, RegStatus.SOLD_OUT, RegStatus.CLOSED, RegStatus.CANCELLED, RegStatus.NEAR_CAPACITY ->
                            Tag(regText(e)!!.substringBefore(" ·"), regColor(e.registration))
                        else -> {}
                    }
                    e.gains.sortedBy { it.type.ordinal }.take(2).forEach { GainBadge(it.type) }
                }
                if (note != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bolt, null, tint = Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(note, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MatchRing(match)
                IconButton(onClick = onToggleSave, modifier = Modifier.size(40.dp)) {
                    Icon(
                        if (saved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        if (saved) "Remove from saved" else "Save",
                        tint = if (saved) Accent else c.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Short explanation of the numbers and badges, used in the intro and behind the "?" button. Each item has its own box. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Legend() {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LegendBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MatchRing(82)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Match score out of 100", fontWeight = FontWeight.Bold, color = c.onSurface)
                    Hint("How well the event fits you.")
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot(scoreColor(CareerScorer.TOP), "Great", "${CareerScorer.TOP}+")
                LegendDot(scoreColor(CareerScorer.GOOD), "Good", "${CareerScorer.GOOD}+")
                LegendDot(scoreColor(0), "Weak", "below")
            }
        }
        LegendBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DateTile(System.currentTimeMillis())
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("When the event happens", fontWeight = FontWeight.Bold, color = c.onSurface)
                    Hint("A countdown to the event, with its date underneath.")
                }
            }
        }
        LegendBox {
            Text("What you'd gain", fontWeight = FontWeight.Bold, color = c.onSurface)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GainType.entries.forEach { GainBadge(it) }
            }
        }
        LegendBox {
            Text("Tags", fontWeight = FontWeight.Bold, color = c.onSurface)
            Spacer(Modifier.height(8.dp))
            LegendTag({ FoundTag(System.currentTimeMillis() - 2 * 3_600_000L, fresh = true) }, "When Eventually found it")
            LegendTag({ Tag(EligibilityStatus.NOT_ELIGIBLE.label(), EligibilityStatus.NOT_ELIGIBLE.color(), EligibilityStatus.NOT_ELIGIBLE.icon()) }, "Your details don't fit")
            LegendTag({ Tag(EligibilityStatus.CHECK.label(), EligibilityStatus.CHECK.color(), EligibilityStatus.CHECK.icon()) }, "Read the rules on the event's page")
        }
    }
}

@Composable
private fun LegendBox(content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceContainerHigh)
            .border(1.dp, c.outlineVariant, RoundedCornerShape(16.dp)).padding(12.dp),
        content = content,
    )
}

@Composable
private fun LegendTag(tag: @Composable () -> Unit, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        tag()
        Spacer(Modifier.width(10.dp))
        Hint(text)
    }
}

@Composable
private fun LegendDot(color: Color, label: String, range: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text("$label $range", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Form-style drop-down (like an official application form). The last choice can be "Other",
 * which opens a text box for anything not in the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dropdown(
    label: String,
    value: String?,
    options: List<String>,
    modifier: Modifier = Modifier,
    otherLabel: String? = "Other (type your own)",
    placeholder: String = "Select",
    onChange: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val isOther = value != null && value !in options
    var typing by remember(label) { mutableStateOf(isOther) }
    val shown = when {
        typing || isOther -> otherLabel ?: value ?: ""
        else -> value ?: ""
    }
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
            OutlinedTextField(
                value = shown, onValueChange = {}, readOnly = true, singleLine = true,
                label = { Text(label) },
                placeholder = { Text(placeholder) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, focusedLabelColor = Accent,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o, color = MaterialTheme.colorScheme.onSurface, fontWeight = if (o == value) FontWeight.Bold else FontWeight.Normal) },
                        onClick = { typing = false; onChange(o); open = false },
                    )
                }
                if (otherLabel != null) DropdownMenuItem(
                    text = { Text(otherLabel, color = Accent, fontWeight = FontWeight.SemiBold) },
                    onClick = { typing = true; if (value in options) onChange(null); open = false },
                )
                if (value != null) DropdownMenuItem(
                    text = { Text("Clear", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = { typing = false; onChange(null); open = false },
                )
            }
        }
        if (typing || isOther) Field("Type your answer", value?.takeIf { it !in options }) { onChange(it) }
    }
}

/** A list where each item sits in its own bordered row, so sentences never run together. */
@Composable
fun ItemList(items: List<String>, icon: ImageVector = Icons.Filled.Circle, tint: Color = Accent) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { t ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.padding(top = 4.dp).size(if (icon == Icons.Filled.Circle) 8.dp else 16.dp))
                Spacer(Modifier.width(10.dp))
                Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
