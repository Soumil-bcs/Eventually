package sg.eventradar.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import sg.eventradar.app.data.Updater
import sg.eventradar.core.Updates

/** Shown at the top of Discover when a newer version is out, until the user updates or taps "Later". */
@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val release by Updater.available.collectAsState()
    var hiddenFor by remember { mutableStateOf(Updater.skipped(ctx)) }
    val r = release ?: return
    if (hiddenFor == r.version) return
    MCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), padding = 14.dp) {
        UpdateBody(r, onLater = { Updater.skip(ctx, r.version); hiddenFor = r.version })
    }
}

/** The update card's content, also used on the Settings page. */
@Composable
fun UpdateBody(r: Updates.Release, onLater: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val step by Updater.step.collectAsState()
    var showChanges by remember { mutableStateOf(false) }
    var askPermission by remember { mutableStateOf(false) }
    // Coming back from Android's "Install unknown apps" screen: carry on if it was allowed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (askPermission && Updater.canInstall(ctx)) { askPermission = false; scope.launch { Updater.downloadAndInstall(ctx, r) } }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBubble(Icons.Filled.SystemUpdate, Accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Update available", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Hint(listOfNotNull("Version ${r.version}", "you have ${Updater.current}", Updates.sizeText(r.sizeBytes)).joinToString(" · "))
        }
    }
    if (r.changes.isNotEmpty()) {
        TextButton(onClick = { showChanges = !showChanges }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(if (showChanges) "Hide what's new" else "See what's new", color = Accent)
        }
        AnimatedVisibility(showChanges) {
            Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.changes.forEach { line ->
                    Row { Text("•  ", color = Accent); Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    when (val s = step) {
        is Updater.Step.Downloading -> {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), color = Accent)
            Hint("Downloading… ${(s.progress * 100).toInt()} percent", Modifier.padding(top = 6.dp))
        }
        Updater.Step.Installing -> Hint("Opening Android's installer. Tap Update to finish.", Modifier.padding(top = 10.dp))
        is Updater.Step.Failed -> {
            Text(s.message, color = badColor(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
        }
        Updater.Step.Idle -> Unit
    }
    if (askPermission) {
        MCard(Modifier.padding(top = 10.dp), padding = 12.dp) {
            Text("One-time permission", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Hint("Android needs you to allow Eventually to install updates. On the next screen, turn on \"Allow from this source\", then come back. The update starts by itself.")
        }
    }
    val busy = step is Updater.Step.Downloading || step is Updater.Step.Installing
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (onLater != null && !busy) {
            TextButton(onClick = onLater) { Text("Later", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(6.dp))
        }
        PrimaryButton(if (step is Updater.Step.Failed) "Try again" else "Update now", icon = Icons.Filled.Download, enabled = !busy) {
            Updater.clearError()
            if (!Updater.canInstall(ctx)) { askPermission = true; Updater.openInstallPermission(ctx) }
            else scope.launch { Updater.downloadAndInstall(ctx, r) }
        }
    }
}

/** Settings → About: the version, and a button to check for a newer one. */
@Composable
fun UpdateSettingsRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val release by Updater.available.collectAsState()
    val checking by Updater.checking.collectAsState()
    var checkedOnce by remember { mutableStateOf(false) }
    val r = release
    if (r != null) {
        Column(Modifier.padding(16.dp)) { UpdateBody(r) }
    } else {
        val spinner: (@Composable () -> Unit)? =
            if (checking) { { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Accent) } } else null
        SettingRow(
            Icons.Filled.SystemUpdate, "Check for updates",
            when {
                checking -> "Checking…"
                checkedOnce -> "You have the latest version (${Updater.current})"
                else -> "You have version ${Updater.current}"
            },
            onClick = { scope.launch { Updater.check(ctx, force = true); checkedOnce = true } },
            trailing = spinner,
        )
    }
}
