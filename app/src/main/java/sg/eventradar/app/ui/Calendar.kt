package sg.eventradar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sg.eventradar.core.SGT
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Month grid. Each day shows up to three dots (one per event, coloured by how good the best one is).
 * Tap a day to see only that day; tap it again to see the whole month.
 */
@Composable
fun MonthCalendar(
    month: YearMonth,
    onMonth: (YearMonth) -> Unit,
    selected: LocalDate?,
    onSelect: (LocalDate?) -> Unit,
    dots: Map<LocalDate, List<Int>>,
    busy: (LocalDate) -> Boolean = { false },
) {
    val c = MaterialTheme.colorScheme
    val today = LocalDate.now(SGT)
    MCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") { onMonth(month.minusMonths(1)); onSelect(null) }
            Column(Modifier.weight(1f).clickable { onMonth(YearMonth.from(today)); onSelect(null) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                val n = dots.filterKeys { YearMonth.from(it) == month }.values.sumOf { it.size }
                Text(if (n == 0) "No events" else if (n == 1) "1 event" else "$n events", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            CircleButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") { onMonth(month.plusMonths(1)); onSelect(null) }
        }
        Spacer(Modifier.height(10.dp))
        Row {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), color = c.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.height(4.dp))
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1 // Monday first
        val cells = lead + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row {
                for (col in 0 until 7) {
                    val idx = r * 7 + col - lead
                    if (idx < 0 || idx >= month.lengthOfMonth()) { Spacer(Modifier.weight(1f).height(48.dp)); continue }
                    val day = first.plusDays(idx.toLong())
                    val isSel = day == selected
                    val isToday = day == today
                    val list = dots[day].orEmpty()
                    val best = list.maxOrNull() ?: 0
                    val isBusy = busy(day)
                    val heat = when {
                        isSel -> Accent
                        isBusy -> c.onSurface.copy(alpha = 0.08f)
                        best >= sg.eventradar.core.CareerScorer.TOP -> Accent.copy(alpha = 0.30f)
                        best >= sg.eventradar.core.CareerScorer.GOOD -> Accent.copy(alpha = 0.14f)
                        else -> Color.Transparent
                    }
                    Column(
                        Modifier.weight(1f).height(48.dp).padding(2.dp).clip(CircleShape)
                            .background(heat)
                            .then(if (!isSel && isToday) Modifier.border(1.5.dp, Accent, CircleShape) else Modifier)
                            .clickable { onSelect(if (isSel) null else day) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "${day.dayOfMonth}", fontSize = 14.sp,
                            fontWeight = if (list.isNotEmpty() || isToday) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isSel -> c.onPrimary
                                isBusy -> c.onSurfaceVariant.copy(alpha = 0.45f)
                                day.isBefore(today) -> c.onSurfaceVariant.copy(alpha = 0.6f)
                                else -> c.onSurface
                            },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp).padding(top = 2.dp)) {
                            list.sortedDescending().take(3).forEach { s ->
                                Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSel) c.onPrimary else scoreColor(s)))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            HeatKey(Accent.copy(alpha = 0.30f), "Great day")
            HeatKey(Accent.copy(alpha = 0.14f), "Good day")
            HeatKey(c.onSurface.copy(alpha = 0.08f), "Busy or exam days")
        }
    }
}

@Composable
private fun HeatKey(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun dotColor(score: Int): Color = scoreColor(score)
