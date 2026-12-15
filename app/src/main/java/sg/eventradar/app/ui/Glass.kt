package sg.eventradar.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/** The page content behind floating bars, so they can blur it like frosted glass. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/** Light glass: a see-through fill, a soft shine at the top and a bright top edge. */
@Composable
fun Modifier.glass(shape: Shape, fill: Color = MaterialTheme.colorScheme.surfaceContainer, alpha: Float = 0.62f, blur: Boolean = false): Modifier {
    val dark = LocalDark.current
    // Live blur redraws on every scroll frame; skip it when the phone is saving power.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val saving = remember { ctx.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true }
    val haze = if (saving) null else LocalHaze.current
    val shine = Color.White.copy(alpha = if (dark) 0.08f else 0.45f)
    val edgeTop = Color.White.copy(alpha = if (dark) 0.22f else 0.95f)
    val edgeBottom = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val base = if (blur && haze != null) {
        this.hazeChild(haze, shape, HazeStyle(fill.copy(alpha = 1f), listOf(HazeTint(fill.copy(alpha = alpha))), 22.dp, 0.04f, HazeTint(fill.copy(alpha = 0.96f))))
    } else this
    return base.clip(shape)
        .background(if (blur && haze != null) Color.Transparent else fill.copy(alpha = alpha))
        .background(Brush.verticalGradient(listOf(shine, Color.Transparent)))
        .border(1.dp, Brush.verticalGradient(listOf(edgeTop, edgeBottom)), shape)
}

/** Squeeze plus ripple in one: returns the scale modifier (first in chain) and the click modifier (after clip). */
class Press(val scale: Modifier, val click: Modifier)

@Composable
fun rememberPress(enabled: Boolean = true, squeeze: Float = 0.965f, onClick: () -> Unit): Press {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) squeeze else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    return Press(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        Modifier.clickable(interactionSource = source, indication = ripple(), enabled = enabled, onClick = onClick),
    )
}
