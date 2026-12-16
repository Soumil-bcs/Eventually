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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.SizeTransform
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
    IntroStep(Icons.Filled.School, "Your studies", "This checks which events you can attend.", skippable = true),
    IntroStep(Icons.Filled.Badge, "About you", "Some events have entry rules. You can skip any question.", skippable = true),
    IntroStep(Icons.Filled.Interests, "What are you looking for?", "Your picks are based on this.", skippable = true),
    IntroStep(Icons.Filled.Schedule, "When are you free?", "You'll get fewer picks for times you're busy.", skippable = true),
    IntroStep(Icons.Filled.NotificationsActive, "Notifications", "Choose how you hear about new events."),
    IntroStep(Icons.Filled.AdminPanelSettings, "Phone permissions", "Each one is optional, and you can change them later in Settings."),
    IntroStep(Icons.Filled.CheckCircle, "You're all set", "Here is where to find everything."),
)

/** Smooth, unhurried motion for the setup screens. */
private val Ease = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Each part of a step drifts up and fades in a moment after the one above it, so a new step
 * settles into place instead of appearing all at once.
 */
@Composable
private fun Modifier.rise(order: Int): Modifier {
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(90L + order * 70L)
        a.animateTo(1f, androidx.compose.animation.core.tween(520, easing = Ease))
    }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28.dp.toPx() }
}

/** First-run setup. Answers are saved encrypted on the phone as you go, and can be changed in Settings. */
@SuppressLint("BatteryLife")
@Composable
fun Onboarding(profile: Profile, user: UserState, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    fun save(p: Profile) = Repo.saveProfile(p)
    BackHandler(enabled = step > 0) { step-- }
    // "Let's get started": the setup gently fades and lifts away, then the app fades in underneath.
    var leaving by remember { mutableStateOf(false) }
    val away by animateFloatAsState(if (leaving) 1f else 0f, tween(420, easing = Ease), label = "leave") { if (leaving) onDone() }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    var restorePw by remember { mutableStateOf("") }
    var restoreError by remember { mutableStateOf<String?>(null) }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch { restoreError = Repo.restoreBackup(uri, restorePw); restorePw = "" }
    }
    if (restoring) PasswordDialog("Restore a backup", "Enter the backup's password, then choose the folder it's in.", onDismiss = { restoring = false }) { pw ->
        restorePw = pw; restoring = false; pickBackup.launch(null)
    }

    Column(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - away; scaleX = 1f + away * 0.04f; scaleY = 1f + away * 0.04f; translationY = -away * 24.dp.toPx() }
        .statusBarsPadding().navigationBarsPadding()) {
        // Progress: each segment fills in smoothly as you move through the steps.
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            STEPS.indices.forEach { i ->
                val fill by animateFloatAsState(if (i <= step) 1f else 0f, tween(500, easing = Ease), label = "seg")
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.outline)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(Accent))
                }
            }
        }
        AnimatedContent(
            targetState = step, modifier = Modifier.weight(1f), label = "step",
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                // The old step drifts out and fades first; the new one glides in slightly after.
                (slideInHorizontally(tween(560, delayMillis = 60, easing = Ease)) { it * dir / 6 } + fadeIn(tween(420, delayMillis = 120, easing = Ease))) togetherWith
                    (slideOutHorizontally(tween(380, easing = Ease)) { -it * dir / 8 } + fadeOut(tween(220, easing = Ease))) using SizeTransform(clip = false)
            },
        ) { s ->
            val st = STEPS[s]
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                if (s == STEPS.lastIndex) {
                    AllSet()
                } else if (s == 0) {
                    Spacer(Modifier.height(60.dp))
                    Box(Modifier.align(Alignment.CenterHorizontally).rise(0).size(110.dp).clip(CircleShape).background(Accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                        Icon(st.icon, null, tint = Accent, modifier = Modifier.size(60.dp))
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(st.title, style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.fillMaxWidth().rise(1), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(st.text, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, modifier = Modifier.fillMaxWidth().rise(2), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(28.dp))
                    MCard(Modifier.rise(3)) {
                        Bullet(Icons.Filled.TravelExplore, "More than 20 sources", "Luma, Meetup, universities and Telegram channels")
                        Bullet(Icons.Filled.AutoAwesome, "Picked for you", "Based on what you want and when you're free")
                        Bullet(Icons.Filled.Lock, "Private", "Everything stays on this phone")
                    }
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton("Restore from a backup", Modifier.fillMaxWidth().rise(4), icon = Icons.Filled.Restore) { restoring = true }
                    restoreError?.let { Text(it, color = badColor(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                } else {
                    Box(Modifier.rise(0)) { IconBubble(st.icon, size = 52.dp) }
                    Spacer(Modifier.height(14.dp))
                    Text(st.title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.rise(1))
                    Spacer(Modifier.height(4.dp))
                    Text(st.text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.rise(2))
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.rise(3)) { when (s) {
                        1 -> MCard(Modifier.padding(top = 8.dp)) { Legend() }
                        2 -> StudiesEditor(profile, ::save)
                        3 -> AboutYouEditor(profile, ::save)
                        4 -> InterestsEditor(profile, ::save)
                        5 -> {
                            TimesEditor(profile, ::save)
                        }
                        6 -> {
                            NewAlertModePicker(user)
                            Hint("You can choose which kinds of events and topics to hear about in Settings.", Modifier.padding(top = 10.dp))
                        }
                        7 -> PermissionsList()
                    } }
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
            val label = if (step == 0) "Get started" else if (last) "Let's get started" else "Next"
            // The button's words cross-fade instead of jumping when they change.
            AnimatedContent(label, label = "button", transitionSpec = { fadeIn(tween(260, delayMillis = 80)) togetherWith fadeOut(tween(160)) using SizeTransform(clip = false) }) { text ->
                PrimaryButton(text, icon = if (last) Icons.Filled.RocketLaunch else Icons.AutoMirrored.Filled.ArrowForward, enabled = !leaving) {
                    if (last) leaving = true else step++
                }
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

/** The last step: a calm summary before the app opens. */
@Composable
private fun ColumnScope.AllSet() {
    val c = MaterialTheme.colorScheme
    val pop = remember { androidx.compose.animation.core.Animatable(0.6f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 260f))
    }
    Spacer(Modifier.height(56.dp))
    Box(
        Modifier.align(Alignment.CenterHorizontally).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
            .size(110.dp).clip(CircleShape).background(nearColor(0).copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.CheckCircle, null, tint = nearColor(0), modifier = Modifier.size(62.dp)) }
    Spacer(Modifier.height(26.dp))
    Text("You're all set", style = MaterialTheme.typography.displaySmall, color = c.onBackground, modifier = Modifier.fillMaxWidth().rise(1), textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    Text("Your first events appear in a moment. Here is where to find everything.", style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().rise(2), textAlign = TextAlign.Center)
    Spacer(Modifier.height(26.dp))
    MCard(Modifier.rise(3)) {
        Bullet(Icons.Filled.Explore, "Discover", "Every career event found, soonest first")
        Bullet(Icons.Filled.AutoAwesome, "For you", "Your best matches. Swipe right to save, left to hide")
        Bullet(Icons.Filled.Bolt, "Don't miss", "Hackathons and limited places to apply for early")
        Bullet(Icons.Filled.Settings, "Settings", "Change any answer from this setup at any time")
    }
}
