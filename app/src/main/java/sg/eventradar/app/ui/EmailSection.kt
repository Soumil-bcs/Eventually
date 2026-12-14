package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import sg.eventradar.app.data.MailAccount
import sg.eventradar.app.data.Repo
import sg.eventradar.app.data.UserState

const val GMAIL_FILTER = "from:(luma.com OR lu.ma OR eventbrite OR meetup.com OR peatix.com OR ntu.edu.sg OR e.ntu.edu.sg) " +
    "OR subject:(event OR workshop OR talk OR seminar OR webinar OR \"career fair\" OR hackathon OR networking OR internship OR invitation OR RSVP)"

/** The forwarding-only inbox: the app reads this one inbox, never your real accounts. */
@Composable
fun EmailSection(account: MailAccount?, user: UserState) {
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showHelp by remember { mutableStateOf(account == null) }

    SectionTitle("Event emails")
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (account != null) {
            Text("Reading ${account.email}", fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    user.mailLastCheckMs == 0L -> "Not checked yet"
                    user.mailLastError != null -> "⚠ ${user.mailLastError} · ${ago(user.mailLastCheckMs)}"
                    else -> "✓ Checked ${ago(user.mailLastCheckMs)} · ${user.mailEventsFound} events from email so far"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (user.mailLastError != null) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { Repo.disconnectMail() }) { Text("Disconnect and delete login", color = Color(0xFFDC2626)) }
        } else {
            Text(
                "Connect a separate Gmail inbox that only receives forwarded event emails. Your real inboxes are never accessed. The login is encrypted on this phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(email, { email = it.trim() }, label = { Text("Radar inbox address") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            OutlinedTextField(pass, { pass = it.replace(" ", "") }, label = { Text("App password (16 letters)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            error?.let { Text("Couldn't sign in: $it", color = Color(0xFFDC2626), style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = !busy && email.contains("@") && pass.length >= 12,
                    onClick = {
                        busy = true; error = null
                        scope.launch { error = Repo.connectMail(MailAccount(email, pass)); busy = false; if (error == null) pass = "" }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Orange),
                ) { Text("Connect") }
                if (busy) { Spacer(Modifier.width(12.dp)); CircularProgressIndicator(Modifier.padding(4.dp).width(20.dp).height(20.dp), strokeWidth = 2.dp) }
            }
        }
        TextButton(onClick = { showHelp = !showHelp }) { Text(if (showHelp) "Hide setup steps" else "How to set it up", color = Orange, fontWeight = FontWeight.Bold) }
        if (showHelp) Column(
            Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
        ) {
            Step("1", "Make a new Gmail account just for this, e.g. yourname.radar@gmail.com.")
            Step("2", "In that account, turn on 2-Step Verification, then create an App password (myaccount.google.com › Security › App passwords). Enter it above.")
            Step("3", "In your personal Gmail (on a computer): Settings › Forwarding and POP/IMAP › Add a forwarding address › the radar address. Confirm the code that arrives.")
            Step("4", "Then create a filter with the search below › Create filter › Forward it to the radar address. Only matching emails are forwarded.")
            Text(GMAIL_FILTER, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                modifier = Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp))
            TextButton(onClick = { clip.setText(AnnotatedString(GMAIL_FILTER)) }) { Text("Copy filter", color = Orange) }
            Step("5", "NTU Outlook (outlook.office.com): Settings › Mail › Rules › Add rule: from or subject contains event words › Forward to the radar address. If NTU blocks forwarding you'll get a bounce email; then use Share › Event Radar on any event email in the Outlook app instead.")
        }
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(n, color = Orange, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
