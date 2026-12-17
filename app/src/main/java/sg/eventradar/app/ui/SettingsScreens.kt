package sg.eventradar.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import sg.eventradar.app.BuildConfig
import sg.eventradar.app.data.MailAccount
import sg.eventradar.app.data.Repo
import sg.eventradar.app.data.ThemeMode
import sg.eventradar.app.data.UserState
import sg.eventradar.app.data.NewAlertMode
import sg.eventradar.app.data.CheckMode
import androidx.compose.animation.togetherWith
import sg.eventradar.app.work.RefreshWorker
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.GainType
import sg.eventradar.core.EngineState
import sg.eventradar.core.Profile
import sg.eventradar.core.SourceConfig

const val GMAIL_FILTER = "from:(luma.com OR lu.ma OR eventbrite OR meetup.com OR peatix.com OR ntu.edu.sg OR e.ntu.edu.sg) " +
    "OR subject:(event OR workshop OR talk OR seminar OR webinar OR \"career fair\" OR hackathon OR networking OR internship OR invitation OR RSVP)"

enum class SettingsPage(val title: String) {
    APPEARANCE("Appearance"), NOTIFICATIONS("Notifications"), DETAILS("Your details"), LOOKING("What you're looking for"),
    EMAIL("Event emails"), SOURCES("Sources"), PERMISSIONS("Phone permissions"), PRIVACY("Privacy, backup and data"), HELP("Help"),
}

@Composable
fun SettingsScreen(
    page: SettingsPage?,
    onPage: (SettingsPage?) -> Unit,
    engine: EngineState,
    user: UserState,
    profile: Profile,
    mail: MailAccount?,
    refreshing: Boolean,
) {
    // Sub-pages slide in from the right and back out, instead of switching instantly.
    androidx.compose.animation.AnimatedContent(
        targetState = page, label = "settings",
        transitionSpec = {
            val forward = targetState != null
            val spring = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.88f, stiffness = 340f)
            (androidx.compose.animation.slideInHorizontally(spring) { if (forward) it / 3 else -it / 3 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200))) togetherWith
                (androidx.compose.animation.slideOutHorizontally(spring) { if (forward) -it / 5 else it / 5 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150)))
        },
    ) { page ->
    when (page) {
        null -> SettingsHome(onPage, engine, user, profile, mail)
        SettingsPage.APPEARANCE -> SubPage(page, onPage) { AppearancePage(user) }
        SettingsPage.NOTIFICATIONS -> SubPage(page, onPage) { NotificationsPage(user) }
        SettingsPage.DETAILS -> SubPage(page, onPage) {
            Hint("Used only to check who each event is open to. It is encrypted on this phone and never uploaded.", Modifier.padding(horizontal = 20.dp))
            SectionHeader(Icons.Filled.School, "Studies")
            Column(Modifier.padding(horizontal = 16.dp)) { StudiesEditor(profile) { Repo.saveProfile(it) } }
            SectionHeader(Icons.Filled.Badge, "About you")
            Column(Modifier.padding(horizontal = 16.dp)) { AboutYouEditor(profile) { Repo.saveProfile(it) } }
        }
        SettingsPage.LOOKING -> SubPage(page, onPage) { LookingPage(user, profile) }
        SettingsPage.EMAIL -> SubPage(page, onPage) { EmailPage(mail, user) }
        SettingsPage.SOURCES -> SourcesPage(engine, user, refreshing) { onPage(null) }
        SettingsPage.PRIVACY -> SubPage(page, onPage) { PrivacyPage(profile) }
        SettingsPage.PERMISSIONS -> SubPage(page, onPage) {
            Hint("Each one is optional. You can change them here at any time.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Spacer(Modifier.height(6.dp))
            PermissionsList()
        }
        SettingsPage.HELP -> SubPage(page, onPage) {
            MCard(Modifier.padding(horizontal = 16.dp)) { Legend() }
            Spacer(Modifier.height(12.dp))
            Group {
                SettingRow(Icons.Filled.Replay, "Run the setup again", "Answer the first-time questions again", onClick = { Repo.updateUser { it.copy(onboarded = false) } })
            }
        }
    }
    }
}

@Composable
private fun SubPage(page: SettingsPage, onPage: (SettingsPage?) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(page.title, onBack = { onPage(null) })
        Spacer(Modifier.height(4.dp))
        content()
        Spacer(Modifier.height(BottomSpace))
    }
}

@Composable
private fun SettingsHome(onPage: (SettingsPage?) -> Unit, engine: EngineState, user: UserState, profile: Profile, mail: MailAccount?) {
    val ctx = LocalContext.current
    val sources = Repo.sources()
    val working = sources.count { s -> s.enabled && engine.statuses[s.id]?.let { it.lastError == null && it.lastCount > 0 } == true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar("Settings")
        // Most important first: who you are drives eligibility and matching.
        Group(Modifier.padding(top = 4.dp)) {
            SettingRow(Icons.Filled.AccountCircle, "Your details",
                listOfNotNull(profile.university?.substringBefore(" ("), profile.yearOfStudy?.let { "Year $it" }, profile.course).joinToString(" · ").ifBlank { "Not filled in yet" },
                onClick = { onPage(SettingsPage.DETAILS) })
        }
        SectionHeader(Icons.Filled.AutoAwesome, "Your picks")
        Group {
            SettingRow(Icons.Filled.Interests, "What you're looking for", "Kinds of events, free times and exam weeks", onClick = { onPage(SettingsPage.LOOKING) })
            RowDivider()
            SettingRow(Icons.Filled.Notifications, "Notifications",
                when {
                    !user.notificationsOn -> "Off"
                    user.newAlertMode == NewAlertMode.DAILY -> "Once a day at ${hourLabel(user.digestHour)}"
                    user.newAlertMode == NewAlertMode.EACH -> "Each new event as it's found"
                    else -> "Saved events only"
                },
                onClick = { onPage(SettingsPage.NOTIFICATIONS) })
        }
        SectionHeader(Icons.Filled.TravelExplore, "Finding events")
        Group {
            SettingRow(Icons.Filled.Language, "Sources", "$working of ${sources.count { it.enabled }} websites are finding events", onClick = { onPage(SettingsPage.SOURCES) })
            RowDivider()
            SettingRow(Icons.Filled.Mail, "Event emails", mail?.let { "Reading “${it.folder}” in ${it.email}" } ?: "Not connected", onClick = { onPage(SettingsPage.EMAIL) })
        }
        SectionHeader(Icons.Filled.Palette, "Look")
        Group {
            SettingRow(Icons.Filled.Contrast, "Appearance", ThemeMode.entries.first { it == user.themeMode }.label, onClick = { onPage(SettingsPage.APPEARANCE) })
        }
        SectionHeader(Icons.Filled.Shield, "Privacy and help")
        Group {
            SettingRow(Icons.Filled.AdminPanelSettings, "Phone permissions",
                remember(rememberPermTick()) { Perms.missing(ctx) }.let { if (it == 0) "All allowed" else if (it == 1) "1 is off" else "$it are off" },
                onClick = { onPage(SettingsPage.PERMISSIONS) })
            RowDivider()
            SettingRow(Icons.Filled.Lock, "Privacy, backup and data", if (Repo.backup.value != null) "Backing up to a folder" else "Everything stays on this phone", onClick = { onPage(SettingsPage.PRIVACY) })
            RowDivider()
            SettingRow(Icons.AutoMirrored.Filled.HelpOutline, "Help", "What the numbers and tags mean", onClick = { onPage(SettingsPage.HELP) })
        }
        SectionHeader(Icons.Filled.Info, "About")
        Group {
            UpdateSettingsRow()
            RowDivider()
            SettingRow(Icons.Filled.Person, "Made by Soumil", "github.com/Soumil-bcs", onClick = { openUrl(ctx, "https://github.com/Soumil-bcs") })
            RowDivider()
            SettingRow(Icons.Filled.Code, "Source code", "See how Eventually works on GitHub", onClick = { openUrl(ctx, "https://github.com/Soumil-bcs/Eventually") })
            RowDivider()
            SettingRow(Icons.Filled.Language, "Website", "eventually-7iq.pages.dev", onClick = { openUrl(ctx, "https://eventually-7iq.pages.dev") })
        }
        Hint("Eventually ${BuildConfig.VERSION_NAME}. It reads public listings and sends you to each event's own page to register. New versions install from inside the app: you'll see an Update available card when one is ready.",
            Modifier.padding(horizontal = 24.dp, vertical = 18.dp))
        Spacer(Modifier.height(BottomSpace))
    }
}

@Composable
private fun AppearancePage(user: UserState) {
    SectionHeader(Icons.Filled.Contrast, "Theme")
    Group {
        ThemeMode.entries.forEachIndexed { i, m ->
            if (i > 0) RowDivider()
            val (bg, card) = when (m) {
                ThemeMode.SYSTEM -> Color(0xFF0C0F14) to Color(0xFFF3F6FA)
                ThemeMode.LIGHT -> Color(0xFFF3F6FA) to Color.White
                ThemeMode.DARK -> Color(0xFF0C0F14) to Color(0xFF181D26)
                ThemeMode.AMOLED -> Color.Black to Color(0xFF0F1318)
            }
            SettingRow(null, m.label, when (m) {
                ThemeMode.SYSTEM -> "Light or dark, matching your phone"
                ThemeMode.LIGHT -> "Light background"
                ThemeMode.DARK -> "Dark grey background"
                ThemeMode.AMOLED -> "Saves battery on Samsung screens"
            }, onClick = { Repo.updateUser { it.copy(themeMode = m) } }, trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(bg).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(card))
                    }
                    Spacer(Modifier.width(8.dp))
                    RadioButton(user.themeMode == m, { Repo.updateUser { it.copy(themeMode = m) } }, colors = RadioButtonDefaults.colors(selectedColor = Accent))
                }
            })
        }
    }
}

/** Three ways to hear about new events, as tappable cards. Used in Settings and in the first-time setup. */
@Composable
fun NewAlertModePicker(user: UserState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(NewAlertMode.DAILY, Icons.Filled.Today, "Once a day" to "One summary of new events at a time you choose"),
            Triple(NewAlertMode.EACH, Icons.Filled.Bolt, "Every new event" to "A notification as soon as each one is found"),
            Triple(NewAlertMode.NONE, Icons.Filled.Favorite, "Saved events only" to "Nothing about new events, only updates on events you saved"),
        ).forEach { (mode, icon, text) ->
            val sel = user.newAlertMode == mode
            val shape = RoundedCornerShape(18.dp)
            val press = rememberPress(squeeze = 0.97f) { Repo.updateUser { it.copy(newAlertMode = mode) } }
            Row(
                Modifier.then(press.scale).fillMaxWidth().clip(shape)
                    .background(if (sel) Accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainer)
                    .border(if (sel) 1.5.dp else 1.dp, if (sel) Accent else MaterialTheme.colorScheme.outline, shape)
                    .then(press.click).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBubble(icon, if (sel) Accent else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(text.first, fontWeight = FontWeight.Bold, color = if (sel) Accent else MaterialTheme.colorScheme.onSurface)
                    Hint(text.second)
                }
                RadioButton(sel, { Repo.updateUser { it.copy(newAlertMode = mode) } }, colors = RadioButtonDefaults.colors(selectedColor = Accent))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("BatteryLife")
@Composable
private fun NotificationsPage(user: UserState) {
    val ctx = LocalContext.current
    val rules = user.alertRules
    fun setRules(r: sg.eventradar.core.AlertRules) = Repo.updateUser { it.copy(alertRules = r) }
    Group {
        ToggleRow(Icons.Filled.Notifications, "Notifications", "Turn every Eventually notification on or off", user.notificationsOn) { on -> Repo.updateUser { it.copy(notificationsOn = on) } }
    }
    SectionHeader(Icons.Filled.Bolt, "Don't miss")
    Group {
        ToggleRow(Icons.Filled.Bolt, "Apply-early alerts", "Hackathons and events with limited places or deadlines, the moment they're found", user.dontMissAlerts) { on -> Repo.updateUser { it.copy(dontMissAlerts = on) } }
    }
    SectionHeader(Icons.Filled.FiberNew, "New events")
    Column(Modifier.padding(horizontal = 16.dp)) { NewAlertModePicker(user) }
    if (user.newAlertMode == NewAlertMode.DAILY) {
        Label("Send the summary at", Modifier.padding(horizontal = 20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            listOf(7, 8, 9, 12, 18, 21).forEach { h -> Chip(hourLabel(h), user.digestHour == h) { Repo.updateUser { it.copy(digestHour = h) } } }
        }
    }
    if (user.newAlertMode != NewAlertMode.NONE) {
        SectionHeader(Icons.Filled.Tune, "Which new events", trailing = {
            if (rules.activeCount > 0) TextButton(onClick = { setRules(sg.eventradar.core.AlertRules()) }) { Text("Reset", color = Accent, fontWeight = FontWeight.Bold) }
        })
        Group {
            Column(Modifier.padding(16.dp)) {
                var score by remember(user.alertMinScore) { mutableFloatStateOf(user.alertMinScore.toFloat()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Match of ${score.toInt()} or more", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Hint("Higher means fewer but better events.")
                    }
                    MatchRing(score.toInt(), 40.dp)
                }
                Slider(score, { score = it }, onValueChangeFinished = { Repo.updateUser { it.copy(alertMinScore = score.toInt()) } },
                    valueRange = 20f..80f, steps = 11,
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest))
            }
            RowDivider()
            Column(Modifier.padding(16.dp)) {
                Text("Kinds of event", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Hint(if (rules.gains.isEmpty()) "All kinds. Choose some to hear only about those." else "Only the kinds you chose.")
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GainType.entries.forEach { g -> Chip(g.short(), g in rules.gains, g.color(), g.icon()) { setRules(rules.copy(gains = if (g in rules.gains) rules.gains - g else rules.gains + g)) } }
                }
            }
            RowDivider()
            Column(Modifier.padding(16.dp)) {
                Text("Topics", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Hint(if (rules.topics.isEmpty()) "All topics. Choose some to hear only about those." else "Only the topics you chose.")
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CareerScorer.TOPICS.forEach { t -> Chip(t, t in rules.topics) { setRules(rules.copy(topics = if (t in rules.topics) rules.topics - t else rules.topics + t)) } }
                }
            }
            RowDivider()
            ToggleRow(Icons.Filled.VerifiedUser, "Only events I can definitely attend", "Skips events whose entry rules are unclear", rules.onlyCertainlyEligible) { on -> setRules(rules.copy(onlyCertainlyEligible = on)) }
            RowDivider()
            ToggleRow(Icons.Filled.MoneyOff, "Only free events", null, rules.onlyFree) { on -> setRules(rules.copy(onlyFree = on)) }
            RowDivider()
            ToggleRow(Icons.Filled.DirectionsTransit, "Only within 45 minutes of campus", "Online events still count", rules.maxTravelMinutes != null) { on -> setRules(rules.copy(maxTravelMinutes = if (on) 45 else null)) }
        }
    }
    SectionHeader(Icons.Filled.Favorite, "Saved events")
    Group {
        ToggleRow(Icons.Filled.HowToReg, "Registration opens", "Also for good matches you haven't saved, like Hack&Roll", user.registrationAlertsOn) { on -> Repo.updateUser { it.copy(registrationAlertsOn = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.EventSeat, "Places", "Almost full, fully booked, or places opened up again", user.savedSeatAlerts) { on -> Repo.updateUser { it.copy(savedSeatAlerts = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.EventBusy, "Cancelled", null, user.savedCancelAlerts) { on -> Repo.updateUser { it.copy(savedCancelAlerts = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.EventAvailable, "The day before events you're going to", null, user.remindersOn) { on -> Repo.updateUser { it.copy(remindersOn = on) } }
    }
    SectionHeader(Icons.Filled.BatterySaver, "Background checks")
    Group {
        CheckMode.entries.forEachIndexed { i, m ->
            if (i > 0) RowDivider()
            SettingRow(null, m.label, m.about, onClick = {
                Repo.updateUser { it.copy(checkMode = m) }; RefreshWorker.schedule(ctx)
            }, trailing = {
                RadioButton(user.checkMode == m, { Repo.updateUser { it.copy(checkMode = m) }; RefreshWorker.schedule(ctx) },
                    colors = RadioButtonDefaults.colors(selectedColor = Accent))
            })
        }
    }
    Group(Modifier.padding(top = 10.dp)) {
        ToggleRow(Icons.Filled.Bedtime, "Pause overnight",
            "No checks from ${sg.eventradar.core.Pacing.hourText(user.quietStart)} to ${sg.eventradar.core.Pacing.hourText(user.quietEnd)}. Anything posted overnight is found at ${sg.eventradar.core.Pacing.hourText(user.quietEnd)}.",
            user.nightPause) { on -> Repo.updateUser { it.copy(nightPause = on) } }
        if (user.nightPause) {
            Label("Pause from", Modifier.padding(start = 20.dp, top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                listOf(22, 23, 0, 1, 2).forEach { h -> Chip(sg.eventradar.core.Pacing.hourText(h), user.quietStart == h) { Repo.updateUser { it.copy(quietStart = h) } } }
            }
            Label("Until", Modifier.padding(start = 20.dp, top = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                listOf(5, 6, 7, 8, 9).forEach { h -> Chip(sg.eventradar.core.Pacing.hourText(h), user.quietEnd == h) { Repo.updateUser { it.copy(quietEnd = h) } } }
            }
        }
    }
    MCard(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.BatterySaver, if (Repo.batterySaverOn(ctx)) warnColor() else Accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (Repo.batterySaverOn(ctx)) "Battery saver is on" else "In battery saver", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Hint("Eventually checks only once every 5 hours while your phone's battery saver is on, whichever option you pick above.")
            }
        }
    }
    Hint("Checks also use fewer page reads on mobile data, and pause when the battery is low. The refresh button always checks straight away.",
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
    if (!Perms.background(ctx)) {
        MCard(Modifier.padding(horizontal = 16.dp)) {
            Text("Samsung may pause Eventually", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Hint("Allow it to run in the background so new events are found on time. Also open your phone's Settings › Battery › Background usage limits and make sure Eventually isn't in “Sleeping apps”.")
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Allow background running") {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))) }
            }
        }
    }
}

@Composable
private fun LookingPage(user: UserState, profile: Profile) {
    SectionHeader(Icons.Filled.Interests, "Kinds of events")
    Column(Modifier.padding(horizontal = 16.dp)) { InterestsEditor(profile) { Repo.saveProfile(it) } }
    SectionHeader(Icons.Filled.Schedule, "When you're free")
    Column(Modifier.padding(horizontal = 16.dp)) { TimesEditor(profile) { Repo.saveProfile(it) } }
    SectionHeader(Icons.Filled.FilterList, "In Discover and For you")
    Group {
        ToggleRow(Icons.Filled.Block, "Show events I may not be allowed to attend", "For example, events only for other universities or final-year students", user.showIneligible) { on -> Repo.updateUser { it.copy(showIneligible = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.EventBusy, "Show fully booked and closed events", "They're hidden because you can't sign up", user.showFull) { on -> Repo.updateUser { it.copy(showFull = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.TrendingDown, "Show weak matches", "Matches under ${CareerScorer.GOOD}", user.showLowMatches) { on -> Repo.updateUser { it.copy(showLowMatches = on) } }
    }
}

@Composable
private fun EmailPage(account: MailAccount?, user: UserState) {
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("Eventually") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (account != null) {
            MCard(padding = 0.dp) {
                SettingRow(Icons.Filled.MarkEmailRead, account.email, "Reading only “${account.folder}”")
                RowDivider()
                SettingRow(
                    if (user.mailLastError != null) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                    when {
                        user.mailLastCheckMs == 0L -> "Not checked yet"
                        user.mailLastError != null -> "Problem: ${user.mailLastError}"
                        else -> "Checked ${ago(user.mailLastCheckMs)}"
                    },
                    "${user.mailEventsFound} events found in email so far",
                    tint = if (user.mailLastError != null) badColor() else goodColor(),
                )
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Disconnect and delete the login", color = badColor(), icon = Icons.Filled.LinkOff) { Repo.disconnectMail() }
        } else {
            Hint("Connect a Gmail account. Eventually reads only the one label you name, never the rest of your inbox. A Gmail filter puts event emails under that label. Your login is encrypted on this phone.")
            Field("Gmail address", email, type = KeyboardType.Email) { email = it ?: "" }
            OutlinedTextField(pass, { pass = it.replace(" ", "") }, label = { Text("App password (16 letters)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent, cursorColor = Accent),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Field("Only read this label", label) { label = it ?: "" }
            error?.let { Text("Couldn't sign in. $it", color = badColor(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Connect", enabled = !busy && email.contains("@") && pass.length >= 12) {
                    busy = true; error = null
                    scope.launch {
                        error = Repo.connectMail(MailAccount(email.trim(), pass, folder = label.trim().ifBlank { "INBOX" }))
                        busy = false
                        if (error == null) pass = ""
                    }
                }
                if (busy) { Spacer(Modifier.width(12.dp)); CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Accent) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Collapsible(Icons.Filled.ListAlt, "How to set up Gmail", "Two steps, about five minutes", initiallyOpen = account == null) {
        Step("1", "Turn on 2-Step Verification for your Gmail account. Then go to myaccount.google.com › Security › App passwords, create one and enter it above.")
        Step("2", "In Gmail on a computer, paste the search below into the search bar, then choose Create filter › Apply the label “Eventually”. Tick “Also apply filter to matching conversations”.")
        Text(GMAIL_FILTER, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp))
        TextButton(onClick = { clip.setText(AnnotatedString(GMAIL_FILTER)) }) { Text("Copy filter", color = Accent, fontWeight = FontWeight.Bold) }
    }
    Collapsible(Icons.Filled.School, "University email (NTU Outlook)", "Why automatic forwarding doesn't work, and what to do") {
        Hint("University accounts are run by the university, and most of them, NTU included, switch off automatic forwarding to outside addresses. That's why the forwarding setting is missing or the rule never sends anything.")
        Spacer(Modifier.height(8.dp))
        Step("1", "Forward one email yourself: open it in Outlook, tap Forward and send it to your Gmail. Forwarding by hand is allowed, and Gmail's filter puts it under the label.")
        Step("2", "Or skip email: press and hold the event text in any app, tap Select all › Share › Eventually. The event is added straight away.")
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Text(n, color = Accent, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SourcesPage(engine: EngineState, user: UserState, refreshing: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sources = Repo.sources()
    fun works(s: SourceConfig) = engine.statuses[s.id]?.let { it.lastError == null && it.lastCount > 0 } == true
    val groups = listOf(
        "Finding events" to sources.filter { it.enabled && works(it) },
        "Nothing right now" to sources.filter { it.enabled && !works(it) },
        "Off" to sources.filter { !it.enabled },
    ).filter { it.second.isNotEmpty() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            TopBar("Sources", "${engine.events.size} events · ${engine.followedCalendars.size} organisers followed", onBack = onBack) {
                if (refreshing) CircleProgress() else CircleButton(Icons.Filled.Refresh, "Check every source now") { RefreshWorker.runNow(ctx, force = true) }
            }
            Hint("Eventually follows the Luma organisers of good events, so their next events are found as soon as they're posted.",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        groups.forEach { (title, list) ->
            item {
                SectionHeader(if (title == "Off") Icons.Filled.PowerSettingsNew else if (title == "Finding events") Icons.Filled.CheckCircle else Icons.Filled.HourglassEmpty, "$title (${list.size})")
            }
            items(list, key = { it.id }) { s ->
                val st = engine.statuses[s.id]
                val status = when {
                    !s.enabled -> s.note.ifBlank { "Off" }
                    st == null -> "Not checked yet"
                    st.lastError != null -> "Problem: ${st.lastError} · last worked ${ago(st.lastOkMs)}"
                    st.lastCount == 0 -> "No upcoming events listed · checked ${ago(st.lastRunMs)}" + (s.note.takeIf { it.isNotBlank() }?.let { ". $it" } ?: "")
                    st.lastCount == 1 -> "1 event · checked ${ago(st.lastRunMs)}"
                    else -> "${st.lastCount} events · checked ${ago(st.lastRunMs)}"
                }
                MCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), padding = 0.dp) {
                    SettingRow(null, s.name, status, trailing = { MSwitch(s.enabled, { Repo.toggleSource(s.id) }) })
                }
            }
        }
    }
}

@Composable
private fun PrivacyPage(profile: Profile) {
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    MCard(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.PhoneAndroid)
            Spacer(Modifier.width(12.dp))
            Text("Everything stays on this phone", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(8.dp))
        Hint("Your details and email login are encrypted with a key kept in the phone's secure hardware. Nothing is sent to any server: Eventually only downloads public event pages.")
    }
    BackupSection()
    SectionHeader(Icons.Filled.DeleteSweep, "Delete")
    Group {
        SettingRow(Icons.Filled.Badge, "Delete my details", if (profile.isEmpty) "Nothing saved" else "Studies and the answers used to check entry rules", tint = warnColor(),
            onClick = { confirm = "Delete your details? Eligibility checks and personal matching will stop." to { Repo.deleteProfile() } })
        RowDivider()
        SettingRow(Icons.Filled.FavoriteBorder, "Clear saved and hidden events", "Saved, Going, hidden events and checklists", tint = warnColor(),
            onClick = { confirm = "Clear saved, Going and hidden events and checklists?" to { Repo.clearActivity() } })
        RowDivider()
        SettingRow(Icons.Filled.DeleteForever, "Delete all my data", "Wipes everything and destroys the encryption key", tint = badColor(),
            onClick = { confirm = "Delete everything? This wipes your details, saved events, the email login and every event found, and destroys the encryption key." to { Repo.deleteEverything() } })
    }
    confirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            text = { Text(msg, color = MaterialTheme.colorScheme.onSurface) },
            confirmButton = { TextButton(onClick = { action(); confirm = null }) { Text("Delete", color = badColor(), fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel", color = Accent) } },
        )
    }
}


/** Lets the user keep an encrypted copy of their details and saved events in a folder on the phone. */
@Composable
fun BackupSection() {
    val scope = rememberCoroutineScope()
    val cfg by Repo.backup.collectAsState()
    var asking by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch { error = Repo.enableBackup(uri, password); password = "" }
    }
    SectionHeader(Icons.Filled.Backup, "Backup folder")
    Group {
        val c = cfg
        if (c == null) {
            SettingRow(Icons.Filled.CreateNewFolder, "Choose a backup folder", "Keeps your details and saved events if you ever reinstall", onClick = { asking = true })
        } else {
            val folder = Uri.decode(c.treeUri).substringAfterLast(":").ifBlank { "your folder" }
            SettingRow(Icons.Filled.Folder, "Backing up to $folder",
                if (c.lastError != null) "Problem: ${c.lastError}" else "Last saved ${ago(c.lastWriteMs)}",
                tint = if (c.lastError != null) badColor() else goodColor())
            RowDivider()
            SettingRow(Icons.Filled.FolderOff, "Stop backing up", "The file already there stays", onClick = { Repo.disableBackup() })
        }
    }
    error?.let { Text(it, color = badColor(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
    Hint("Updating the app keeps your data. The backup is for reinstalling or moving to a new phone. It's locked with a password you choose and never includes your Gmail password.",
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    if (asking) PasswordDialog("Lock the backup", "Choose a password. You'll need it to restore the backup, and it can't be recovered if you forget it.",
        onDismiss = { asking = false }) { pw -> password = pw; asking = false; pick.launch(null) }
}

@Composable
fun PasswordDialog(title: String, text: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(title, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Hint(text)
                OutlinedTextField(pw, { pw = it }, label = { Text("Password (6+ characters)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent, cursorColor = Accent),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        },
        confirmButton = { TextButton(enabled = pw.length >= 6, onClick = { onOk(pw) }) { Text("Next: choose a folder", color = Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
