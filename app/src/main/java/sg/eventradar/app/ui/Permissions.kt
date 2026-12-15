package sg.eventradar.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import sg.eventradar.app.data.PhoneCalendar
import sg.eventradar.app.data.Repo

object Perms {
    fun notifications(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun background(ctx: Context) = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) != false
    fun calendar(ctx: Context) = PhoneCalendar.allowed(ctx)
    fun missing(ctx: Context) = listOf(notifications(ctx), background(ctx), calendar(ctx)).count { !it }
}

/** Re-reads permission state whenever the user comes back from a system screen. */
@Composable
fun rememberPermTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return tick
}

/** One row per permission, each with its own Allow button; rows already allowed show a tick. */
@SuppressLint("BatteryLife")
@Composable
fun PermissionsList() {
    val ctx = LocalContext.current
    val tick = rememberPermTick()
    var refresh by remember { mutableIntStateOf(0) }
    val notif = remember(tick, refresh) { Perms.notifications(ctx) }
    val bg = remember(tick, refresh) { Perms.background(ctx) }
    val cal = remember(tick, refresh) { Perms.calendar(ctx) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val askCal = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val user by Repo.user.collectAsState()
    Group {
        PermRow(Icons.Filled.Notifications, "Notifications", "So you hear about new events and reminders", notif) {
            if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        RowDivider()
        PermRow(Icons.Filled.BatteryChargingFull, "Run in the background", "So events are found while the app is closed. Battery use stays low.", bg) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))) }
        }
        RowDivider()
        PermRow(Icons.Filled.CalendarMonth, "Calendar", "Add events to your phone's calendar with one tap", cal) {
            askCal.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        }
        if (cal) {
            RowDivider()
            ToggleRow(Icons.Filled.EventAvailable, "Add events I'm going to automatically", "When you tap Going, it goes straight into your calendar", user.autoCalendar) { on ->
                Repo.updateUser { it.copy(autoCalendar = on) }
            }
        }
    }
}

@Composable
private fun PermRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, about: String, granted: Boolean, onAllow: () -> Unit) {
    SettingRow(icon, title, about, tint = if (granted) goodColor() else Accent, trailing = {
        if (granted) Icon(Icons.Filled.CheckCircle, "Allowed", tint = goodColor())
        else Button(onClick = onAllow, colors = ButtonDefaults.buttonColors(containerColor = Accent), contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text("Allow", fontWeight = FontWeight.Bold)
        }
    })
}

/** Shown on Discover when a permission is off, until the user fixes it or says "Not now" (asks again a week later). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsBanner() {
    val ctx = LocalContext.current
    val tick = rememberPermTick()
    val user by Repo.user.collectAsState()
    val missing = remember(tick) { Perms.missing(ctx) }
    var open by remember { mutableStateOf(false) }
    if (missing == 0 || System.currentTimeMillis() - user.permsBannerDismissedMs < 7 * 86_400_000L) return
    MCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), padding = 14.dp) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconBubble(Icons.Filled.AdminPanelSettings, warnColor())
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (missing == 1) "1 phone permission is off" else "$missing phone permissions are off", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Hint("Eventually may miss events or alerts.")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { Repo.updateUser { it.copy(permsBannerDismissedMs = System.currentTimeMillis()) } }) { Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(6.dp))
            PrimaryButton("Fix it", icon = Icons.Filled.Build) { open = true }
        }
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(bottom = 28.dp)) {
            Text("Phone permissions", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            PermissionsList()
        }
    }
}
