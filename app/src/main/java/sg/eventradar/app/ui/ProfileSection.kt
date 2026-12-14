package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import sg.eventradar.core.Citizenship
import sg.eventradar.core.Gender
import sg.eventradar.core.Profile

private val UNIS = listOf("NTU", "NUS", "SMU", "SUTD", "SIT", "SUSS")

/** "Your details" (for eligibility checks) and "My data" (see, change or delete everything). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileAndDataSection(
    profile: Profile,
    onSave: (Profile) -> Unit,
    onDeleteProfile: () -> Unit,
    onClearActivity: () -> Unit,
    onDeleteEverything: () -> Unit,
) {
    var p by remember(profile) { mutableStateOf(profile) }
    var birth by remember(profile) { mutableStateOf(profile.birthYear?.toString() ?: "") }
    var grad by remember(profile) { mutableStateOf(profile.gradYear?.toString() ?: "") }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val dirty = p != profile || birth != (profile.birthYear?.toString() ?: "") || grad != (profile.gradYear?.toString() ?: "")

    SectionTitle("Your details")
    Text(
        "Used only to check who each event is open to. Encrypted and kept on this phone; never uploaded.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    Column(Modifier.padding(horizontal = 16.dp)) {
        Label("University")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UNIS.forEach { u -> Chip(u, p.university == u) { p = p.copy(university = if (p.university == u) null else u) } }
        }
        Label("Year of study")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { y -> Chip("Year $y", p.yearOfStudy == y) { p = p.copy(yearOfStudy = if (p.yearOfStudy == y) null else y) } }
        }
        Label("Degree length")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 4, 5).forEach { n -> Chip("$n years", p.courseYears == n) { p = p.copy(courseYears = n) } }
        }
        Label("Course")
        OutlinedTextField(
            value = p.course ?: "", onValueChange = { p = p.copy(course = it.ifBlank { null }) }, singleLine = true,
            placeholder = { Text("e.g. Computer Science") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
        )
        Label("Citizenship")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Citizenship.entries.forEach { c -> Chip(c.label, p.citizenship == c) { p = p.copy(citizenship = if (p.citizenship == c) null else c) } }
        }
        Row {
            Column(Modifier.weight(1f)) {
                Label("Birth year")
                OutlinedTextField(birth, { birth = it.filter(Char::isDigit).take(4) }, singleLine = true, placeholder = { Text("2006") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Label("Graduation year")
                OutlinedTextField(grad, { grad = it.filter(Char::isDigit).take(4) }, singleLine = true, placeholder = { Text("2030") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
            }
        }
        Label("Gender (optional, for women-only events)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Gender.entries.forEach { g -> Chip(g.label, p.gender == g) { p = p.copy(gender = if (p.gender == g) null else g) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("I'm a postgraduate student", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Switch(p.postgraduate, { p = p.copy(postgraduate = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Orange))
        }
        Text("For registration forms", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        Text("Optional. Shown with copy buttons on each event page so sign-up forms take seconds.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Field("Full name", p.fullName) { p = p.copy(fullName = it) }
        Field("Email for registrations", p.email, KeyboardType.Email) { p = p.copy(email = it) }
        Field("Phone", p.phone, KeyboardType.Phone) { p = p.copy(phone = it) }
        Field("LinkedIn URL", p.linkedin, KeyboardType.Uri) { p = p.copy(linkedin = it) }
        Field("GitHub URL", p.github, KeyboardType.Uri) { p = p.copy(github = it) }
        Field("Portfolio / website", p.portfolio, KeyboardType.Uri) { p = p.copy(portfolio = it) }
        Field("Resume link (e.g. Google Drive)", p.resumeLink, KeyboardType.Uri) { p = p.copy(resumeLink = it) }
        Field("Matric number (only if events ask)", p.matricNumber) { p = p.copy(matricNumber = it) }
        Field("Dietary requirements", p.dietary) { p = p.copy(dietary = it) }
        Field("T-shirt size", p.tshirtSize) { p = p.copy(tshirtSize = it) }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { onSave(p.copy(birthYear = birth.toIntOrNull(), gradYear = grad.toIntOrNull())) },
                enabled = dirty, colors = ButtonDefaults.buttonColors(containerColor = Orange),
            ) { Text("Save details") }
            Spacer(Modifier.width(8.dp))
            if (!profile.isEmpty) TextButton(onClick = { confirm = "Delete your details? Eligibility checks will stop." to onDeleteProfile }) {
                Text("Delete details", color = Color(0xFFDC2626))
            }
        }
    }

    SectionTitle("My data")
    Column(
        Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp).fillMaxWidth(),
    ) {
        Text("Everything Event Radar knows about you stays on this phone. Phone backups are turned off for this app, and nothing is sent to any server.",
            style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { confirm = "Clear saved and Going events, hidden events, notes and checklists?" to onClearActivity }, modifier = Modifier.fillMaxWidth()) {
            Text("Clear saved events, notes and checklists")
        }
        Button(
            onClick = { confirm = "Delete everything? This wipes your details, saved events, notes, connected email accounts and all events found, and destroys the encryption key." to onDeleteEverything },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)), modifier = Modifier.fillMaxWidth(),
        ) { Text("Delete all my data") }
    }

    confirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { action(); confirm = null }) { Text("Delete", color = Color(0xFFDC2626), fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(label: String, value: String?, type: KeyboardType = KeyboardType.Text, onChange: (String?) -> Unit) {
    OutlinedTextField(
        value = value ?: "", onValueChange = { onChange(it.ifBlank { null }) }, singleLine = true,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = type),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}
