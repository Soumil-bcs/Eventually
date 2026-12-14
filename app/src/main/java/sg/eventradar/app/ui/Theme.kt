package sg.eventradar.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.GainType

/*
 * Look and feel borrowed from student-built apps rather than a generic template:
 *  - NUSMods (built by NUS students): bright orange accent, white/near-black surfaces,
 *    and a vivid colour per item (they colour-code modules; we colour-code the career gain).
 *  - WesEvents (Wesleyan student app): same-style category badges for fast scanning,
 *    day / category filters, Interested + Going, back-to-top button.
 *  - myCCDS (NTU CCDS student app): no login, one tap to what you need, everything in sections.
 */
val Orange = Color(0xFFFF5138)
private val Ink = Color(0xFF1A1A1A)

private val Light = lightColorScheme(
    primary = Orange, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3DE), onPrimaryContainer = Color(0xFF5C1408),
    secondary = Color(0xFF2EAADC), onSecondary = Color.White,
    background = Color.White, onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFF3F3F5), onSurfaceVariant = Color(0xFF5F6368),
    surfaceContainer = Color(0xFFF7F7F9), surfaceContainerHigh = Color(0xFFF0F0F3),
    outline = Color(0xFFDADCE0), outlineVariant = Color(0xFFEBEBEF),
)
private val Dark = darkColorScheme(
    primary = Orange, onPrimary = Color.White,
    primaryContainer = Color(0xFF5C1E14), onPrimaryContainer = Color(0xFFFFDAD3),
    secondary = Color(0xFF5BC0EB),
    background = Color(0xFF141414), onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF141414), onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF232325), onSurfaceVariant = Color(0xFFA9ABB0),
    surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF242427),
    outline = Color(0xFF3A3A3D), outlineVariant = Color(0xFF2C2C2F),
)

/** One vivid colour per kind of gain, like NUSMods' module colours. */
fun GainType.color(): Color = when (this) {
    GainType.HIRING -> Color(0xFFFF5138)
    GainType.MENTORSHIP -> Color(0xFFF59E0B)
    GainType.COMPETITION -> Color(0xFF8B5CF6)
    GainType.SKILLS -> Color(0xFF2EAADC)
    GainType.INDUSTRY -> Color(0xFF14B8A6)
    GainType.NETWORKING -> Color(0xFFEC4899)
    GainType.CREDITS -> Color(0xFF22C55E)
}

fun scoreColor(score: Int): Color = when {
    score >= CareerScorer.TOP -> Color(0xFF16A34A)
    score >= CareerScorer.GOOD -> Color(0xFFF59E0B)
    else -> Color(0xFF9CA3AF)
}

fun scoreLabel(score: Int): String = when {
    score >= CareerScorer.TOP -> "Top pick"
    score >= CareerScorer.GOOD -> "Worth it"
    else -> "Maybe"
}

private val type = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.Bold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
    )
}

@Composable
fun RadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = type, content = content)
}
