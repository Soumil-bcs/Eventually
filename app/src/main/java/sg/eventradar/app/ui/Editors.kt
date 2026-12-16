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

private val UNIS = listOf(
    "Nanyang Technological University (NTU)",
    "National University of Singapore (NUS)",
    "Singapore Management University (SMU)",
    "Singapore University of Technology and Design (SUTD)",
    "Singapore Institute of Technology (SIT)",
    "Singapore University of Social Sciences (SUSS)",
    "University of the Arts Singapore (UAS)",
)
private val DEGREES = listOf(
    "Computer Science", "Computer Engineering", "Data Science and Artificial Intelligence", "Information Systems",
    "Information Engineering and Media", "Electrical and Electronic Engineering", "Mechanical Engineering",
    "Business", "Business Analytics", "Accountancy", "Economics", "Mathematical Sciences", "Physics",
    "Biological Sciences", "Communication Studies", "Psychology", "Law", "Medicine",
)
private const val NOT_APPLICABLE = "Not applicable (single degree)"
private val PROGRAMME_KINDS = listOf("Double degree", "Double major", "Second major", "Minor", "Specialisation")
private val SUBJECTS = listOf(
    "Business", "Economics", "Entrepreneurship", "Mathematics", "Finance", "Computer Science",
    "Data Science and Artificial Intelligence", "Psychology", "Sustainability", "Communication Studies",
)

fun GainType.explain(): String = when (this) {
    GainType.HIRING -> "Career fairs, company recruiting nights and internship talks"
    GainType.MENTORSHIP -> "Mentors, résumé reviews and career advice"
    GainType.COMPETITION -> "Hackathons, case and coding competitions"
    GainType.SKILLS -> "Hands-on workshops and bootcamps"
    GainType.INDUSTRY -> "Talks by engineers and companies"
    GainType.NETWORKING -> "Meetups to meet people in the industry"
    GainType.CREDITS -> "Free cloud or artificial intelligence credits, merchandise and perks"
}

@Composable
fun StudiesEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Dropdown("University", p.university, UNIS) { onChange(p.copy(university = it)) }
        Dropdown("Year of study", p.yearOfStudy?.let { "Year $it" }, (1..5).map { "Year $it" }, otherLabel = null) {
            onChange(p.copy(yearOfStudy = it?.removePrefix("Year ")?.toIntOrNull()))
        }
        Dropdown("Usual length of your degree", "${p.courseYears} years", listOf("3 years", "4 years", "5 years"), otherLabel = null) {
            onChange(p.copy(courseYears = it?.substringBefore(" ")?.toIntOrNull() ?: 4))
        }
        Dropdown("Main degree", p.course, DEGREES) { onChange(p.copy(course = it)) }
        Dropdown("Level of study", if (p.postgraduate) "Postgraduate (Master's or PhD)" else "Undergraduate",
            listOf("Undergraduate", "Postgraduate (Master's or PhD)"), otherLabel = null) { onChange(p.copy(postgraduate = it?.startsWith("Post") == true)) }

        Label("Double degree, double major, second major or minor")
        val none = p.singleDegree && p.extraProgrammes.isEmpty()
        p.extraProgrammes.forEachIndexed { i, prog ->
            MCard(Modifier.padding(top = 6.dp), padding = 0.dp) {
                SettingRow(Icons.Filled.School, prog, trailing = {
                    IconButton(onClick = { onChange(p.copy(extraProgrammes = p.extraProgrammes.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Filled.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                })
            }
        }
        var kind by remember { mutableStateOf<String?>(null) }
        Dropdown(
            if (p.extraProgrammes.isEmpty()) "Add one" else "Add another",
            if (none) NOT_APPLICABLE else kind,
            listOf(NOT_APPLICABLE) + PROGRAMME_KINDS,
        ) {
            if (it == NOT_APPLICABLE) { kind = null; onChange(p.copy(singleDegree = true, extraProgrammes = emptyList())) }
            else { kind = it; if (p.singleDegree) onChange(p.copy(singleDegree = false)) }
        }
        val k = kind
        if (k != null && !none) {
            var subject by remember(k) { mutableStateOf<String?>(null) }
            Dropdown("Subject of your ${k.lowercase()}", subject, SUBJECTS) { subject = it }
            PrimaryButton("Add ${k.lowercase()}", Modifier.padding(top = 10.dp), icon = Icons.Filled.Add, enabled = !subject.isNullOrBlank()) {
                onChange(p.copy(singleDegree = false, extraProgrammes = p.extraProgrammes + "$k: ${subject!!.trim()}"))
                kind = null
            }
        }
    }
}

@Composable
fun AboutYouEditor(p: Profile, onChange: (Profile) -> Unit) {
    val thisYear = java.time.LocalDate.now().year
    Column {
        Dropdown("Citizenship or residency status", p.citizenship?.label, Citizenship.entries.map { it.label }, otherLabel = null) { v ->
            onChange(p.copy(citizenship = Citizenship.entries.firstOrNull { it.label == v }))
        }
        Dropdown("Year of birth", p.birthYear?.toString(), (thisYear - 15 downTo thisYear - 45).map { it.toString() }, otherLabel = null) {
            onChange(p.copy(birthYear = it?.toIntOrNull()))
        }
        Dropdown("Expected year of graduation", p.gradYear?.toString(), (thisYear - 1..thisYear + 7).map { it.toString() }, otherLabel = null) {
            onChange(p.copy(gradYear = it?.toIntOrNull()))
        }
        Dropdown("Gender (only used for women-only events)", p.gender?.label, Gender.entries.map { it.label }, otherLabel = null) { v ->
            onChange(p.copy(gender = Gender.entries.firstOrNull { it.label == v }))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterestsEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Hint("Choose any, or none to see every kind.")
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
        Hint("Leave them all off if you're flexible.")
        Spacer(Modifier.height(8.dp))
        MCard(padding = 0.dp) {
            TimeSlot.entries.forEachIndexed { i, t ->
                if (i > 0) RowDivider()
                val on = t in p.freeTimes
                val sub = when (t) {
                    TimeSlot.WEEKDAY_DAY -> "Monday to Friday, before 5 PM"
                    TimeSlot.WEEKDAY_EVENING -> "Monday to Friday, from 5 PM"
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
        Hint("You won't get picks on these dates.")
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
                    title = { Text("Choose the first and last day", Modifier.padding(start = 24.dp, top = 12.dp), fontSize = 14.sp) },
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
    return if (b.startDay == b.endDay) Dates.format(s, "EEEE d MMMM yyyy") else Dates.format(s, "d MMMM") + " – " + Dates.format(e, "d MMMM yyyy")
}

@Composable
fun RegistrationEditor(p: Profile, onChange: (Profile) -> Unit) {
    Column {
        Hint("Optional.")
        Field("Full name", p.fullName) { onChange(p.copy(fullName = it)) }
        Field("Email for sign-ups", p.email, type = KeyboardType.Email) { onChange(p.copy(email = it)) }
        Field("Phone", p.phone, type = KeyboardType.Phone) { onChange(p.copy(phone = it)) }
        Field("LinkedIn", p.linkedin, type = KeyboardType.Uri) { onChange(p.copy(linkedin = it)) }
        Field("GitHub", p.github, type = KeyboardType.Uri) { onChange(p.copy(github = it)) }
        Field("Portfolio or website", p.portfolio, type = KeyboardType.Uri) { onChange(p.copy(portfolio = it)) }
        Field("Résumé link", p.resumeLink, placeholder = "For example, a Google Drive link", type = KeyboardType.Uri) { onChange(p.copy(resumeLink = it)) }
        Field("Matric number (only if asked)", p.matricNumber) { onChange(p.copy(matricNumber = it)) }
        Field("Dietary needs", p.dietary) { onChange(p.copy(dietary = it)) }
        Field("T-shirt size", p.tshirtSize) { onChange(p.copy(tshirtSize = it)) }
    }
}
