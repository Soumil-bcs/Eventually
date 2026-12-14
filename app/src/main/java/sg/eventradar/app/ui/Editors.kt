package sg.eventradar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sg.eventradar.core.BusyPeriod
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.Citizenship
import sg.eventradar.core.Dates
import sg.eventradar.core.GainType
import sg.eventradar.core.Gender
import sg.eventradar.core.Profile
import sg.eventradar.core.SGT
import sg.eventradar.core.TimeSlot
import java.time.LocalDate

/*
 * Editors for the details kept on the phone. The intro and Settings use the same ones,
 * and every change is passed straight back so it can be saved (encrypted) at once.
 */

private val UNIS = listOf("NTU", "NUS", "SMU", "SUTD", "SIT", "SUSS")
private val PROGRAMME_KINDS = listOf("Double degree", "Second major", "Minor", "Specialisation")

fun GainType.explain(): String = when (this) {
    GainType.HIRING -> "Career fairs, company recruiting nights, internship talks"
    GainType.MENTORSHIP -> "Mentors, resume reviews, career advice"
    GainType.COMPETITION -> "Hackathons, case and coding competitions"
    GainType.SKILLS -> "Hands-on workshops and bootcamps"
    GainType.INDUSTRY -> "Talks by engineers and companies"
    GainType.NETWORKING -> "Meetups to meet people in the industry"
    GainType.CREDITS -> "Free cloud or AI credits, swag and perks"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudiesEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Label("University")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UNIS.forEach { u -> Chip(u, p.university == u) { onChange(p.copy(university = if (p.university == u) null else u)) } }
        }
        Label("Year of study")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { y -> Chip("Year $y", p.yearOfStudy == y) { onChange(p.copy(yearOfStudy = if (p.yearOfStudy == y) null else y)) } }
        }
        Label("Degree length")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 4, 5).forEach { n -> Chip("$n years", p.courseYears == n) { onChange(p.copy(courseYears = n)) } }
        }
        Field("Main degree", p.course, placeholder = "e.g. Computer Science") { onChange(p.copy(course = it)) }

        Label("Double degree, second major or minor")
        Hint("Events for those students count as open to you too.")
        p.extraProgrammes.forEachIndexed { i, prog ->
            MCard(Modifier.padding(top = 8.dp), padding = 0.dp) {
                SettingRow(Icons.Filled.School, prog, trailing = {
                    IconButton(onClick = { onChange(p.copy(extraProgrammes = p.extraProgrammes.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Filled.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                })
            }
        }
        var kind by remember { mutableStateOf(PROGRAMME_KINDS[1]) }
        var name by remember { mutableStateOf("") }
        var fieldKey by remember { mutableIntStateOf(0) }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PROGRAMME_KINDS.forEach { k -> Chip(k, kind == k) { kind = k; name = ""; fieldKey++ } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            key(fieldKey) { Field("$kind in…", null, Modifier.weight(1f), placeholder = "e.g. Business") { name = it ?: "" } }
            Spacer(Modifier.width(8.dp))
            CircleButton(Icons.Filled.Add, "Add", Modifier.padding(top = 6.dp), tint = Accent) {
                if (name.isNotBlank()) {
                    onChange(p.copy(extraProgrammes = p.extraProgrammes + "$kind: ${name.trim()}"))
                    name = ""; fieldKey++
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MCard(padding = 0.dp) {
            ToggleRow(Icons.Filled.WorkspacePremium, "I'm a postgraduate", "Master's or PhD", p.postgraduate) { onChange(p.copy(postgraduate = it)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutYouEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Label("Citizenship")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Citizenship.entries.forEach { c -> Chip(c.label, p.citizenship == c) { onChange(p.copy(citizenship = if (p.citizenship == c) null else c)) } }
        }
        Row {
            Field("Birth year", p.birthYear?.toString(), Modifier.weight(1f), placeholder = "2006", type = KeyboardType.Number) {
                onChange(p.copy(birthYear = it?.filter(Char::isDigit)?.take(4)?.toIntOrNull()))
            }
            Spacer(Modifier.width(12.dp))
            Field("Graduation year", p.gradYear?.toString(), Modifier.weight(1f), placeholder = "2030", type = KeyboardType.Number) {
                onChange(p.copy(gradYear = it?.filter(Char::isDigit)?.take(4)?.toIntOrNull()))
            }
        }
        Label("Gender (only for women-only events)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Gender.entries.forEach { g -> Chip(g.label, p.gender == g) { onChange(p.copy(gender = if (p.gender == g) null else g)) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterestsEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Hint("Pick any. Leave all empty to get every kind.")
        Spacer(Modifier.height(8.dp))
        MCard(padding = 0.dp) {
            GainType.entries.forEachIndexed { i, g ->
                if (i > 0) RowDivider()
                val on = g in p.interests
                SettingRow(g.icon(), g.label, g.explain(), tint = g.color(),
                    onClick = { onChange(p.copy(interests = if (on) p.interests - g else p.interests + g)) },
                    trailing = { Checkbox(on, { onChange(p.copy(interests = if (on) p.interests - g else p.interests + g)) },
                        colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = MaterialTheme.colorScheme.onPrimary)) })
            }
        }
        Label("Topics")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CareerScorer.TOPICS.forEach { t -> Chip(t, t in p.topics) { onChange(p.copy(topics = if (t in p.topics) p.topics - t else p.topics + t)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimesEditor(p: Profile, onChange: (Profile) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Column {
        Hint("Events at other times get a lower match, so they rarely reach your daily picks. Multi-day hackathons are never marked down.")
        Spacer(Modifier.height(8.dp))
        MCard(padding = 0.dp) {
            TimeSlot.entries.forEachIndexed { i, t ->
                if (i > 0) RowDivider()
                val on = t in p.freeTimes
                val sub = when (t) {
                    TimeSlot.WEEKDAY_DAY -> "Mon to Fri, before 5 PM"
                    TimeSlot.WEEKDAY_EVENING -> "Mon to Fri, from 5 PM"
                    TimeSlot.WEEKEND -> "Saturday and Sunday"
                }
                val icon = when (t) {
                    TimeSlot.WEEKDAY_DAY -> Icons.Filled.LightMode
                    TimeSlot.WEEKDAY_EVENING -> Icons.Filled.DarkMode
                    TimeSlot.WEEKEND -> Icons.Filled.Weekend
                }
                ToggleRow(icon, t.label, sub, on) { onChange(p.copy(freeTimes = if (it) p.freeTimes + t else p.freeTimes - t)) }
            }
        }
        Label("Exam weeks and other busy dates")
        Hint("Nothing during these dates reaches your daily picks.")
        p.busyPeriods.forEachIndexed { i, b ->
            MCard(Modifier.padding(top = 8.dp), padding = 0.dp) {
                SettingRow(Icons.Filled.EventBusy, b.label, periodText(b), tint = warnColor(), trailing = {
                    IconButton(onClick = { onChange(p.copy(busyPeriods = p.busyPeriods.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Filled.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                })
            }
        }
        SecondaryButton("Add busy dates", Modifier.padding(top = 10.dp), icon = Icons.Filled.Add) { picking = true }
    }
    if (picking) {
        val state = rememberDateRangePickerState()
        var label by remember { mutableStateOf("Exams") }
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val s = state.selectedStartDateMillis!! / 86_400_000L
                        val e = (state.selectedEndDateMillis ?: state.selectedStartDateMillis!!) / 86_400_000L
                        onChange(p.copy(busyPeriods = (p.busyPeriods + BusyPeriod(label.ifBlank { "Busy" }, s, e)).sortedBy { it.startDay }))
                        picking = false
                    },
                ) { Text("Save", color = Accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            Field("Name", label, Modifier.padding(horizontal = 16.dp)) { label = it ?: "" }
            DateRangePicker(
                    state = state, modifier = Modifier.weight(1f),
                    title = { Text("Pick the first and last day", Modifier.padding(start = 24.dp, top = 12.dp), fontSize = 14.sp) },
                    colors = DatePickerDefaults.colors(
                        selectedDayContainerColor = Accent, todayDateBorderColor = Accent, todayContentColor = Accent,
                        dayInSelectionRangeContainerColor = Accent.copy(alpha = 0.2f),
                    ),
                )
        }
    }
}

fun periodText(b: BusyPeriod): String {
    val s = LocalDate.ofEpochDay(b.startDay).atStartOfDay(SGT).toInstant().toEpochMilli()
    val e = LocalDate.ofEpochDay(b.endDay).atStartOfDay(SGT).toInstant().toEpochMilli()
    return if (b.startDay == b.endDay) Dates.format(s, "EEE d MMM yyyy") else Dates.format(s, "d MMM") + " – " + Dates.format(e, "d MMM yyyy")
}

@Composable
fun RegistrationEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Hint("Optional. These show as copy buttons on each event, so sign-up forms take seconds.")
        Field("Full name", p.fullName) { onChange(p.copy(fullName = it)) }
        Field("Email for sign-ups", p.email, type = KeyboardType.Email) { onChange(p.copy(email = it)) }
        Field("Phone", p.phone, type = KeyboardType.Phone) { onChange(p.copy(phone = it)) }
        Field("LinkedIn", p.linkedin, type = KeyboardType.Uri) { onChange(p.copy(linkedin = it)) }
        Field("GitHub", p.github, type = KeyboardType.Uri) { onChange(p.copy(github = it)) }
        Field("Portfolio or website", p.portfolio, type = KeyboardType.Uri) { onChange(p.copy(portfolio = it)) }
        Field("Resume link", p.resumeLink, placeholder = "e.g. a Google Drive link", type = KeyboardType.Uri) { onChange(p.copy(resumeLink = it)) }
        Field("Matric number (only if asked)", p.matricNumber) { onChange(p.copy(matricNumber = it)) }
        Field("Dietary needs", p.dietary) { onChange(p.copy(dietary = it)) }
        Field("T-shirt size", p.tshirtSize) { onChange(p.copy(tshirtSize = it)) }
    }
}
