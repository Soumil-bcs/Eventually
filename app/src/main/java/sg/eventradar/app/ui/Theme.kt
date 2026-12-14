package sg.eventradar.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import sg.eventradar.app.data.ThemeMode
import sg.eventradar.core.CareerScorer
import sg.eventradar.core.GainType

/*
 * Look and feel modelled on Morphe Manager (a student/community-built Android app):
 * near-black background with faint blurred circles, rounded outlined cards, blue line icons,
 * section headers with an icon, circular top-bar buttons and a floating pill navigation bar.
 * Accent is a light sky blue. Every colour has a light and a dark variant so text always contrasts.
 */
val LocalDark = staticCompositionLocalOf { true }
val LocalAmoled = staticCompositionLocalOf { false }

private val SkyDark = Color(0xFF6CC4FF)
private val SkyLight = Color(0xFF1479C9)

val Accent: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary

private fun scheme(mode: ThemeMode, systemDark: Boolean) = when {
    mode == ThemeMode.AMOLED -> darkColorScheme(
        primary = SkyDark, onPrimary = Color(0xFF00233D),
        primaryContainer = Color(0xFF0D2740), onPrimaryContainer = Color(0xFFCDE7FF),
        secondary = SkyDark,
        background = Color.Black, onBackground = Color(0xFFF2F5F9),
        surface = Color.Black, onSurface = Color(0xFFF2F5F9),
        surfaceVariant = Color(0xFF15191F), onSurfaceVariant = Color(0xFFAAB3C0),
        surfaceContainer = Color(0xFF0F1318), surfaceContainerHigh = Color(0xFF181D24), surfaceContainerHighest = Color(0xFF20262E),
        outline = Color(0xFF2A313C), outlineVariant = Color(0xFF1E242C),
        error = Color(0xFFFF8A80),
    )
    mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && systemDark) -> darkColorScheme(
        primary = SkyDark, onPrimary = Color(0xFF00233D),
        primaryContainer = Color(0xFF123150), onPrimaryContainer = Color(0xFFCDE7FF),
        secondary = SkyDark,
        background = Color(0xFF0C0F14), onBackground = Color(0xFFF2F5F9),
        surface = Color(0xFF0C0F14), onSurface = Color(0xFFF2F5F9),
        surfaceVariant = Color(0xFF1C222B), onSurfaceVariant = Color(0xFFAAB3C0),
        surfaceContainer = Color(0xFF181D26), surfaceContainerHigh = Color(0xFF20262F), surfaceContainerHighest = Color(0xFF283039),
        outline = Color(0xFF2E3643), outlineVariant = Color(0xFF242B35),
        error = Color(0xFFFF8A80),
    )
    else -> lightColorScheme(
        primary = SkyLight, onPrimary = Color.White,
        primaryContainer = Color(0xFFD7ECFF), onPrimaryContainer = Color(0xFF00325A),
        secondary = SkyLight,
        background = Color(0xFFF3F6FA), onBackground = Color(0xFF0E1621),
        surface = Color(0xFFF3F6FA), onSurface = Color(0xFF0E1621),
        surfaceVariant = Color(0xFFE6ECF3), onSurfaceVariant = Color(0xFF4D5968),
        surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEEF2F7), surfaceContainerHighest = Color(0xFFE3E9F0),
        outline = Color(0xFFD5DDE7), outlineVariant = Color(0xFFE4E9F0),
        error = Color(0xFFC62828),
    )
}

/** One colour per kind of gain; darker shades on light backgrounds, lighter shades on dark ones. */
@Composable
@ReadOnlyComposable
fun GainType.color(): Color {
    val dark = LocalDark.current
    return when (this) {
        GainType.HIRING -> if (dark) Color(0xFFFF9180) else Color(0xFFC62828)
        GainType.MENTORSHIP -> if (dark) Color(0xFFFFCC66) else Color(0xFF9A5B00)
        GainType.COMPETITION -> if (dark) Color(0xFFC0A8FF) else Color(0xFF6A35D9)
        GainType.SKILLS -> if (dark) Color(0xFF7FD0FF) else Color(0xFF0B5F99)
        GainType.INDUSTRY -> if (dark) Color(0xFF6FE3D2) else Color(0xFF0B6B63)
        GainType.NETWORKING -> if (dark) Color(0xFFFFA6CF) else Color(0xFFAD1457)
        GainType.CREDITS -> if (dark) Color(0xFF8EE6A6) else Color(0xFF1B7A3A)
    }
}

@Composable
@ReadOnlyComposable
fun scoreColor(score: Int): Color {
    val dark = LocalDark.current
    return when {
        score >= CareerScorer.TOP -> if (dark) Color(0xFF7BE39B) else Color(0xFF15803D)
        score >= CareerScorer.GOOD -> if (dark) Color(0xFFFFCC66) else Color(0xFF9A5B00)
        else -> if (dark) Color(0xFFAAB3C0) else Color(0xFF5B6675)
    }
}

@Composable
@ReadOnlyComposable
fun goodColor(): Color = if (LocalDark.current) Color(0xFF7BE39B) else Color(0xFF15803D)

@Composable
@ReadOnlyComposable
fun warnColor(): Color = if (LocalDark.current) Color(0xFFFFCC66) else Color(0xFF9A5B00)

@Composable
@ReadOnlyComposable
fun badColor(): Color = if (LocalDark.current) Color(0xFFFF8A80) else Color(0xFFC62828)

fun scoreLabel(score: Int): String = when {
    score >= CareerScorer.TOP -> "Great match"
    score >= CareerScorer.GOOD -> "Good match"
    else -> "Weak match"
}

private val type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-0.5).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = 0.15.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
    )
}

@Composable
fun RadarTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = mode == ThemeMode.AMOLED || mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && systemDark)
    CompositionLocalProvider(LocalDark provides dark, LocalAmoled provides (mode == ThemeMode.AMOLED)) {
        MaterialTheme(colorScheme = scheme(mode, systemDark), typography = type, content = content)
    }
}

/** Morphe's faint blurred circles behind the content. */
@Composable
fun BlobBackground(modifier: Modifier = Modifier) {
    val dark = LocalDark.current
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.07f else 0.06f)
    val tint2 = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.035f else 0.025f)
    Canvas(modifier.fillMaxSize()) {
        drawCircle(tint, radius = size.width * 0.55f, center = Offset(size.width * 0.05f, size.height * 0.22f))
        drawCircle(tint2, radius = size.width * 0.42f, center = Offset(size.width * 0.95f, size.height * 0.45f))
        drawCircle(tint, radius = size.width * 0.3f, center = Offset(size.width * 0.2f, size.height * 0.85f))
        drawCircle(tint2, radius = size.width * 0.38f, center = Offset(size.width * 0.75f, size.height * 0.9f))
    }
}
