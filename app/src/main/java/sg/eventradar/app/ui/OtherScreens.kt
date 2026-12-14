package sg.eventradar.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sg.eventradar.app.data.UserState
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.EngineState
import sg.eventradar.core.Event
import sg.eventradar.core.SourceConfig
import sg.eventradar.core.Venues

@Composable
fun PlacesScreen(events: List<Event>, user: UserState, onOpen: (Event) -> Unit) {
    val ctx = LocalContext.current
    val groups = Venues.group(events.filter { it.score >= CareerScorer.GOOD && it.id !in user.hidden })
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text("Places", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            Text("Where career events are happening, busiest first.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
        }
        if (groups.isEmpty()) item { EmptyState("No in-person events found yet.") }
        items(groups, key = { it.name }) { g ->
            val expanded = open == g.name
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer).clickable { open = if (expanded) null else g.name }
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(g.area, "${g.events.size} upcoming").joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall, color = Orange)
                    }
                    TextButton(onClick = { openMaps(ctx, g.name + " Singapore") }) { Text("Map", color = Orange, fontWeight = FontWeight.Bold) }
                }
                g.about?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val next = g.events.firstOrNull()
                if (!expanded && next != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Next: ${next.title} · ${whenText(next)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                if (expanded) g.events.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { onOpen(e) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(whenText(e).uppercase(), style = MaterialTheme.typography.labelSmall, color = mainGain(e)?.color() ?: Orange)
                            Text(e.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                        }
                        ScoreBadge(e.score, 32)
                    }
                }
            }
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
fun SourcesScreen(
    state: EngineState,
    sources: List<SourceConfig>,
    user: UserState,
    refreshing: Boolean,
    onToggleSource: (String) -> Unit,
    onAlertScore: (Int) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onRefreshAll: () -> Unit,
    header: @Composable () -> Unit = {},
) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text("You", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            header()
            SectionTitle("Alerts")
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notify me about new events", fontWeight = FontWeight.SemiBold)
                    Text("Checked every 15 minutes in the background", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = user.notificationsOn, onCheckedChange = onNotifications, colors = SwitchDefaults.colors(checkedTrackColor = Orange))
            }
            var score by rememberSaveable(user.alertMinScore) { mutableStateOf(user.alertMinScore.toFloat()) }
            Text("Only alert for career match ≥ ${score.toInt()} (${scoreLabel(score.toInt())})", fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            Slider(
                value = score, onValueChange = { score = it }, onValueChangeFinished = { onAlertScore(score.toInt()) },
                valueRange = 10f..70f, steps = 11,
                colors = SliderDefaults.colors(thumbColor = Orange, activeTrackColor = Orange),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                Column(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22F59E0B)).padding(12.dp)) {
                    Text("Samsung may pause background checks", fontWeight = FontWeight.Bold)
                    Text("Allow Event Radar to run in the background so alerts arrive on time. Then in Settings › Battery › Background usage limits, make sure Event Radar is not in 'Sleeping apps'.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Orange),
                    ) { Text("Allow background running") }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onRefreshAll, enabled = !refreshing) { Text(if (refreshing) "Checking…" else "Check every source now") }
                Spacer(Modifier.width(12.dp))
                Text("${state.events.size} events · ${state.followedCalendars.size} organisers followed",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionTitle("Sources")
        }
        items(sources, key = { it.id }) { s ->
            val st = state.statuses[s.id]
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontWeight = FontWeight.SemiBold)
                    val status = when {
                        !s.enabled -> "Off"
                        st == null -> "Not checked yet"
                        st.lastError != null -> "⚠ ${st.lastError} · last OK ${ago(st.lastOkMs)}"
                        else -> "✓ ${st.lastCount} events · ${ago(st.lastRunMs)}"
                    }
                    Text(status, style = MaterialTheme.typography.bodySmall,
                        color = if (st?.lastError != null && s.enabled) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (s.note.isNotBlank()) Text(s.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = s.enabled, onCheckedChange = { onToggleSource(s.id) }, colors = SwitchDefaults.colors(checkedTrackColor = Orange))
            }
        }
        item {
            Text("Event Radar reads public listings only and always links you to the original page to register.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
    }
}
