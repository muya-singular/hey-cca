package ke.co.converters.heycca.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ke.co.converters.heycca.R
import ke.co.converters.heycca.assistant.Phase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The microphone button inside a ring of sound bars that follows what P is doing. */
@Composable
fun VoiceOrb(phase: Phase, level: Float, diameter: Dp, onClick: () -> Unit) {
    val moving = phase != Phase.IDLE && phase != Phase.ERROR && phase != Phase.UNAVAILABLE
    val loudness by animateFloatAsState(level, tween(90), label = "level")
    val color = if (phase == Phase.ERROR || phase == Phase.UNAVAILABLE) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.primary
    val label = when (phase) {
        Phase.LISTENING -> "Finish speaking"
        Phase.SPEAKING -> "Stop P"
        else -> "Speak to P"
    }
    // Animates only while something is happening, so an idle screen costs no battery.
    val turn = if (moving) rememberInfiniteTransition(label = "ring").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "turn"
    ).value else 0f

    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val inner = size.minDimension * 0.37f
            val longest = size.minDimension * 0.12f
            repeat(BARS) { i ->
                val angle = 2 * PI.toFloat() * i / BARS
                val wave = abs(sin(angle * 3 + turn * 2) * cos(angle * 2 - turn))
                val strength = when (phase) {
                    Phase.LISTENING -> 0.12f + 0.88f * loudness * (0.4f + 0.6f * wave)
                    Phase.SPEAKING -> 0.2f + 0.7f * wave
                    // A comet that circles the ring while P is working.
                    Phase.PROCESSING, Phase.EXECUTING ->
                        0.1f + 0.8f * (1f - ((turn - angle + 2 * PI.toFloat()) % (2 * PI.toFloat())) / 2f).coerceAtLeast(0f)
                    else -> 0.12f
                }
                val direction = Offset(sin(angle), -cos(angle))
                drawLine(
                    color.copy(alpha = 0.35f + 0.65f * strength),
                    center + direction * inner, center + direction * (inner + longest * strength),
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                )
            }
        }
        Box(
            Modifier.size(diameter * 0.62f).clip(CircleShape).background(color)
                .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_mic), label, Modifier.size(diameter * 0.24f), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

private const val BARS = 72
