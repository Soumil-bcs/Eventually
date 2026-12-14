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
import sg.eventradar.app.work.RefreshWorker
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.EngineState
import sg.eventradar.core.Profile
import sg.eventradar.core.SourceConfig

const val GMAIL_FILTER = "from:(luma.com OR lu.ma OR eventbrite OR meetup.com OR peatix.com OR ntu.edu.sg OR e.ntu.edu.sg) " +
    "OR subject:(event OR workshop OR talk OR seminar OR webinar OR \"career fair\" OR hackathon OR networking OR internship OR invitation OR RSVP)"

enum class SettingsPage(val title: String) {
    APPEARANCE("Appearance"), NOTIFICATIONS("Notifications"), DETAILS("Your details"), LOOKING("What you're looking for"),
    SIGNUP("Sign-up details"), EMAIL("Event emails"), SOURCES("Sources"), PRIVACY("Privacy and data"), HELP("Help"),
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
    when (page) {
        null -> SettingsHome(onPage, engine, user, profile, mail)
        SettingsPage.APPEARANCE -> SubPage(page, onPage) { AppearancePage(user) }
        SettingsPage.NOTIFICATIONS -> SubPage(page, onPage) { NotificationsPage(user) }
        SettingsPage.DETAILS -> SubPage(page, onPage) {
            Hint("Used only to check who each event is open to. Encrypted on this phone and never uploaded.", Modifier.padding(horizontal = 20.dp))
            SectionHeader(Icons.Filled.School, "Studies")
            Column(Modifier.padding(horizontal = 16.dp)) { StudiesEditor(profile) { Repo.saveProfile(it) } }
            SectionHeader(Icons.Filled.Badge, "About you")
            Column(Modifier.padding(horizontal = 16.dp)) { AboutYouEditor(profile) { Repo.saveProfile(it) } }
        }
        SettingsPage.LOOKING -> SubPage(page, onPage) { LookingPage(user, profile) }
        SettingsPage.SIGNUP -> SubPage(page, onPage) { Column(Modifier.padding(horizontal = 16.dp)) { RegistrationEditor(profile) { Repo.saveProfile(it) } } }
        SettingsPage.EMAIL -> SubPage(page, onPage) { EmailPage(mail, user) }
        SettingsPage.SOURCES -> SourcesPage(engine, user, refreshing) { onPage(null) }
        SettingsPage.PRIVACY -> SubPage(page, onPage) { PrivacyPage(profile) }
        SettingsPage.HELP -> SubPage(page, onPage) {
            MCard(Modifier.padding(horizontal = 16.dp)) { Legend() }
            Spacer(Modifier.height(12.dp))
            Group {
                SettingRow(Icons.Filled.Replay, "Run the setup again", "Go through the intro questions again", onClick = { Repo.updateUser { it.copy(onboarded = false) } })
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
    val sources = Repo.sources()
    val working = sources.count { s -> s.enabled && engine.statuses[s.id]?.let { it.lastError == null && it.lastCount > 0 } == true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar("Settings")
        GradientCard(onClick = { onPage(SettingsPage.DETAILS) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Text(profile.fullName?.firstOrNull()?.uppercase() ?: "?", color = Accent, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.fullName ?: "Your details", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                    Hint("Studies, degree, citizenship and more")
                    Hint(listOfNotNull(profile.university, profile.yearOfStudy?.let { "Year $it" }, profile.course).joinToString(" · ").ifBlank { "Not filled in yet" })
                    if (profile.extraProgrammes.isNotEmpty()) Hint(profile.extraProgrammes.joinToString(" · "))
                }
                Icon(Icons.Filled.Edit, "Edit", tint = Accent)
            }
        }
        SectionHeader(Icons.Filled.Tune, "App")
        Group {
            SettingRow(Icons.Filled.Palette, "Appearance", ThemeMode.entries.first { it == user.themeMode }.label, onClick = { onPage(SettingsPage.APPEARANCE) })
            RowDivider()
            SettingRow(Icons.Filled.Notifications, "Notifications",
                if (!user.notificationsOn) "Off" else if (user.digestOn) "Daily picks at ${hourLabel(user.digestHour)}" else "Reminders only",
                onClick = { onPage(SettingsPage.NOTIFICATIONS) })
            RowDivider()
            SettingRow(Icons.Filled.TravelExplore, "Sources", "$working of ${sources.count { it.enabled }} sources finding events", onClick = { onPage(SettingsPage.SOURCES) })
        }
        SectionHeader(Icons.Filled.Person, "You")
        Group {
            SettingRow(Icons.Filled.Interests, "What you're looking for", "Event types, topics, free times, exam weeks", onClick = { onPage(SettingsPage.LOOKING) })
            RowDivider()
            SettingRow(Icons.Filled.ContentCopy, "Sign-up details", "${profile.registrationFields().size} saved for quick copying", onClick = { onPage(SettingsPage.SIGNUP) })
            RowDivider()
            SettingRow(Icons.Filled.Mail, "Event emails", mail?.let { "Reading “${it.folder}” in ${it.email}" } ?: "Not connected", onClick = { onPage(SettingsPage.EMAIL) })
        }
        SectionHeader(Icons.Filled.Shield, "Privacy")
        Group {
            SettingRow(Icons.Filled.Lock, "Privacy, backup and data", "Keep a copy that survives reinstalling", onClick = { onPage(SettingsPage.PRIVACY) })
            RowDivider()
            SettingRow(Icons.AutoMirrored.Filled.HelpOutline, "Help", "What the numbers mean, run setup again", onClick = { onPage(SettingsPage.HELP) })
        }
        Hint("Eventually ${BuildConfig.VERSION_NAME} · reads public listings and links you to the original page to register.",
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
                ThemeMode.SYSTEM -> "Light or dark, following your phone"
                ThemeMode.LIGHT -> "Light background"
                ThemeMode.DARK -> "Dark grey background"
                ThemeMode.AMOLED -> "Pure black, saves battery on Samsung screens"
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

@SuppressLint("BatteryLife")
@Composable
private fun NotificationsPage(user: UserState) {
    val ctx = LocalContext.current
    Group {
        ToggleRow(Icons.Filled.Notifications, "Notifications", "Turn every Eventually notification on or off", user.notificationsOn) { on -> Repo.updateUser { it.copy(notificationsOn = on) } }
    }
    SectionHeader(Icons.Filled.AutoAwesome, "Daily picks")
    Group {
        ToggleRow(Icons.Filled.Today, "One summary a day", "What appeared yesterday that suits you", user.digestOn) { on -> Repo.updateUser { it.copy(digestOn = on) } }
        RowDivider()
        Column(Modifier.padding(16.dp)) {
            Text("Send it at", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(7, 8, 9, 12, 18, 21).forEach { h -> Chip(hourLabel(h), user.digestHour == h) { Repo.updateUser { it.copy(digestHour = h) } } }
            }
        }
        RowDivider()
        Column(Modifier.padding(16.dp)) {
            var score by remember(user.alertMinScore) { mutableFloatStateOf(user.alertMinScore.toFloat()) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Only matches of ${score.toInt()} or more", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Hint("${scoreLabel(score.toInt())} and better. Higher means fewer, better picks.")
                }
                MatchRing(score.toInt(), 40.dp)
            }
            Slider(score, { score = it }, onValueChangeFinished = { Repo.updateUser { it.copy(alertMinScore = score.toInt()) } },
                valueRange = 20f..80f, steps = 11,
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest))
        }
        RowDivider()
        ToggleRow(Icons.Filled.Bolt, "Also alert instantly for top matches", "Matches of ${CareerScorer.TOP}+ as soon as they're found", user.instantTopAlerts) { on -> Repo.updateUser { it.copy(instantTopAlerts = on) } }
    }
    SectionHeader(Icons.Filled.Alarm, "Reminders")
    Group {
        ToggleRow(Icons.Filled.HowToReg, "Registration opens", "For saved events and good matches, e.g. Hack&Roll", user.registrationAlertsOn) { on -> Repo.updateUser { it.copy(registrationAlertsOn = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.EventAvailable, "Day before events you're going to", null, user.remindersOn) { on -> Repo.updateUser { it.copy(remindersOn = on) } }
    }
    val pm = ctx.getSystemService(PowerManager::class.java)
    if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
        SectionHeader(Icons.Filled.BatteryAlert, "Background checks")
        MCard(Modifier.padding(horizontal = 16.dp)) {
            Text("Samsung may pause Eventually", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Hint("Allow it to run in the background so new events are found on time. Also check Settings › Battery › Background usage limits and keep Eventually out of “Sleeping apps”.")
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
    SectionHeader(Icons.Filled.FilterList, "In Discover")
    Group {
        ToggleRow(Icons.Filled.Block, "Show events I may not be able to attend", "e.g. other universities only, final-year only", user.showIneligible) { on -> Repo.updateUser { it.copy(showIneligible = on) } }
        RowDivider()
        ToggleRow(Icons.Filled.TrendingDown, "Show weak matches", "Events under ${CareerScorer.MIN_SHOWN}, mostly social", user.showLowMatches) { on -> Repo.updateUser { it.copy(showLowMatches = on) } }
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
            Hint("Connect your Gmail. Eventually reads only the label you name (a Gmail filter puts event emails there), never the rest of your inbox. The login is encrypted on this phone.")
            Field("Gmail address", email, type = KeyboardType.Email) { email = it ?: "" }
            OutlinedTextField(pass, { pass = it.replace(" ", "") }, label = { Text("App password (16 letters)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent, cursorColor = Accent),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Field("Only read this label", label) { label = it ?: "" }
            error?.let { Text("Couldn't sign in: $it", color = badColor(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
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
    Collapsible(Icons.Filled.ListAlt, "How to set it up", "Three steps, about five minutes", initiallyOpen = account == null) {
        Step("1", "Turn on 2-Step Verification for your Gmail, then create an App password (myaccount.google.com › Security › App passwords). Enter it above.")
        Step("2", "In Gmail on a computer, search with the filter below › Create filter › Apply the label “Eventually” (and apply to matching conversations).")
        Text(GMAIL_FILTER, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp))
        TextButton(onClick = { clip.setText(AnnotatedString(GMAIL_FILTER)) }) { Text("Copy filter", color = Accent, fontWeight = FontWeight.Bold) }
        Step("3", "NTU Outlook (outlook.office.com): Settings › Mail › Rules › Add rule: subject or sender has event words › Forward to your Gmail. If NTU blocks forwarding, use Share › Eventually on any event email in the Outlook app instead.")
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
            Hint("Organisers of good events on Luma are followed automatically, so their next events are found the moment they're posted.",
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
        Hint("Your details and email login are encrypted with a key kept in the phone's secure hardware. Phone backups are off for this app and nothing is sent to any server. Eventually only downloads public event pages.")
    }
    BackupSection()
    SectionHeader(Icons.Filled.DeleteSweep, "Delete")
    Group {
        SettingRow(Icons.Filled.Badge, "Delete my details", if (profile.isEmpty) "Nothing saved" else "Studies, eligibility answers, sign-up details", tint = warnColor(),
            onClick = { confirm = "Delete your details? Eligibility checks and personal matching will stop." to { Repo.deleteProfile() } })
        RowDivider()
        SettingRow(Icons.Filled.FavoriteBorder, "Clear saved and hidden events", "Saved, Going, hidden and checklists", tint = warnColor(),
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
    Hint("Normal updates keep your data. The backup is for reinstalling or a new phone. It's locked with a password you choose and never includes your Gmail password.",
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    if (asking) PasswordDialog("Lock the backup", "Choose a password. You'll need it to restore. It can't be recovered if you forget it.",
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
        confirmButton = { TextButton(enabled = pw.length >= 6, onClick = { onOk(pw) }) { Text("Next: pick folder", color = Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
