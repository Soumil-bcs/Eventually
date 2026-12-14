package sg.eventradar.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import sg.eventradar.app.data.Repo
import sg.eventradar.app.data.UserState
import sg.eventradar.core.Profile

private data class IntroStep(val icon: ImageVector, val title: String, val text: String, val skippable: Boolean = false)

private val STEPS = listOf(
    IntroStep(Icons.Filled.Explore, "Eventually", "Career events in Singapore, picked for you."),
    IntroStep(Icons.AutoMirrored.Filled.HelpOutline, "Reading an event", "Three things to know."),
    IntroStep(Icons.Filled.School, "Your studies", "To check which events you can join.", skippable = true),
    IntroStep(Icons.Filled.Badge, "About you", "Some events have rules. Skip anything.", skippable = true),
    IntroStep(Icons.Filled.Interests, "What do you want?", "Your daily picks use this.", skippable = true),
    IntroStep(Icons.Filled.Schedule, "When are you free?", "Busy times get fewer picks.", skippable = true),
    IntroStep(Icons.Filled.ContentCopy, "Sign-up details", "Copy them into forms in one tap.", skippable = true),
    IntroStep(Icons.Filled.NotificationsActive, "Notifications", "Choose what you hear about."),
)

/** First-run setup. Answers are saved encrypted on the phone as you go, and can be changed in Settings. */
@SuppressLint("BatteryLife")
@Composable
fun Onboarding(profile: Profile, user: UserState, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    fun save(p: Profile) = Repo.saveProfile(p)
    BackHandler(enabled = step > 0) { step-- }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    var restorePw by remember { mutableStateOf("") }
    var restoreError by remember { mutableStateOf<String?>(null) }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch { restoreError = Repo.restoreBackup(uri, restorePw); restorePw = "" }
    }
    if (restoring) PasswordDialog("Restore a backup", "Enter the backup's password, then pick the folder it's in.", onDismiss = { restoring = false }) { pw ->
        restorePw = pw; restoring = false; pickBackup.launch(null)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // Progress
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            STEPS.indices.forEach { i ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) Accent else c.outline))
            }
        }
        AnimatedContent(
            targetState = step, modifier = Modifier.weight(1f), label = "step",
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it * dir / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it * dir / 4 } + fadeOut())
            },
        ) { s ->
            val st = STEPS[s]
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                if (s == 0) {
                    Spacer(Modifier.height(60.dp))
                    Box(Modifier.align(Alignment.CenterHorizontally).size(110.dp).clip(CircleShape).background(Accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                        Icon(st.icon, null, tint = Accent, modifier = Modifier.size(60.dp))
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(st.title, style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(st.text, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(28.dp))
                    MCard {
                        Bullet(Icons.Filled.TravelExplore, "20+ sources", "Luma, Meetup, universities, Telegram")
                        Bullet(Icons.Filled.AutoAwesome, "Picked for you", "By what you want and when you're free")
                        Bullet(Icons.Filled.Lock, "Private", "Everything stays on this phone")
                    }
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton("Restore from a backup", Modifier.fillMaxWidth(), icon = Icons.Filled.Restore) { restoring = true }
                    restoreError?.let { Text(it, color = badColor(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                } else {
                    IconBubble(st.icon, size = 52.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(st.title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground)
                    Spacer(Modifier.height(4.dp))
                    Text(st.text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    when (s) {
                        1 -> MCard(Modifier.padding(top = 8.dp)) { Legend() }
                        2 -> StudiesEditor(profile, ::save)
                        3 -> AboutYouEditor(profile, ::save)
                        4 -> InterestsEditor(profile, ::save)
                        5 -> {
                            TimesEditor(profile, ::save)
                            Label("Daily picks arrive at")
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                listOf(7, 8, 9, 12, 18, 21).forEach { h -> Chip(hourLabel(h), user.digestHour == h) { Repo.updateUser { it.copy(digestHour = h) } } }
                            }
                        }
                        6 -> RegistrationEditor(profile, ::save)
                        7 -> {
                            MCard(padding = 0.dp) {
                                ToggleRow(Icons.Filled.Today, "Daily picks", "One a day", user.digestOn) { on -> Repo.updateUser { it.copy(digestOn = on) } }
                                RowDivider()
                                ToggleRow(Icons.Filled.HowToReg, "Sign-ups open", "For events you'd want", user.registrationAlertsOn) { on -> Repo.updateUser { it.copy(registrationAlertsOn = on) } }
                                RowDivider()
                                ToggleRow(Icons.Filled.Block, "Show events I can't join", "Off hides them", user.showIneligible) { on -> Repo.updateUser { it.copy(showIneligible = on) } }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (Build.VERSION.SDK_INT >= 33) SecondaryButton("Allow notifications", Modifier.fillMaxWidth(), icon = Icons.Filled.Notifications) {
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            Spacer(Modifier.height(8.dp))
                            SecondaryButton("Let it check in the background", Modifier.fillMaxWidth(), icon = Icons.Filled.BatteryChargingFull) {
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        // Buttons
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) TextButton(onClick = { step-- }) { Text("Back", color = c.onSurfaceVariant, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.weight(1f))
            if (STEPS[step].skippable) TextButton(onClick = { step++ }) { Text("Skip", color = c.onSurfaceVariant) }
            Spacer(Modifier.width(8.dp))
            val last = step == STEPS.lastIndex
            PrimaryButton(if (step == 0) "Get started" else if (last) "Start" else "Next", icon = if (last) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward) {
                if (last) onDone() else step++
            }
        }
    }
}

@Composable
private fun Bullet(icon: ImageVector, title: String, text: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            Hint(text)
        }
    }
}
