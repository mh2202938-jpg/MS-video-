package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonViolet
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen animated Welcome overlay shown when entering MS Player.
 * Renders layered translucent ocean/cinema water waves while the word "Welcome"
 * gently floats and bobs on the wave crests. Tap anywhere or wait ~2.3s to dismiss.
 */
@Composable
fun WelcomeWaveSplash(
    visible: Boolean,
    welcomeText: String,
    tagline: String,
    onFinished: () -> Unit
) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(1050L)
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(180)),
        exit = fadeOut(animationSpec = tween(280))
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "welcome_water_waves")

        val wavePhase1 by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase_1"
        )
        val wavePhase2 by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase_2"
        )
        val floatBob by infiniteTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "welcome_float_bob"
        )

        val interactionSource = remember { MutableInteractionSource() }
        val wavePaths = remember { Array(3) { Path() } }
        val backgroundBrush = remember {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF050716),
                    Color(0xFF0B1430),
                    Color(0xFF0E2547),
                    Color(0xFF071A33)
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onFinished
                )
                .testTag("welcome_wave_splash"),
            contentAlignment = Alignment.Center
        ) {
            // Layered flowing water wave ribbons behind & below the floating Welcome text
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midY = h * 0.56f

                fun drawWaveLayer(
                    path: Path,
                    baseY: Float,
                    amplitude: Float,
                    wavelengthFactor: Float,
                    phase: Float,
                    topColor: Color,
                    bottomColor: Color
                ) {
                    path.reset()
                    path.moveTo(0f, h)
                    path.lineTo(0f, baseY)
                    val steps = 24
                    for (i in 0..steps) {
                        val x = w * i / steps
                        val angle = (x / w) * (2f * PI.toFloat() * wavelengthFactor) + phase
                        val y = baseY + sin(angle) * amplitude
                        path.lineTo(x, y)
                    }
                    path.lineTo(w, h)
                    path.close()
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            colors = listOf(topColor, bottomColor),
                            startY = baseY - amplitude,
                            endY = h
                        )
                    )
                }

                // Back deep violet-ocean swell
                drawWaveLayer(
                    path = wavePaths[0],
                    baseY = midY - 26f,
                    amplitude = 26f,
                    wavelengthFactor = 1.35f,
                    phase = wavePhase2,
                    topColor = NeonViolet.copy(alpha = 0.34f),
                    bottomColor = Color(0xFF09102A).copy(alpha = 0.78f)
                )

                // Middle electric-blue wave
                drawWaveLayer(
                    path = wavePaths[1],
                    baseY = midY + 6f,
                    amplitude = 32f,
                    wavelengthFactor = 1.65f,
                    phase = -wavePhase1 * 1.1f + 1.2f,
                    topColor = ElectricBlue.copy(alpha = 0.42f),
                    bottomColor = Color(0xFF071B36).copy(alpha = 0.88f)
                )

                // Front glowing cyber-cyan water surface wave
                drawWaveLayer(
                    path = wavePaths[2],
                    baseY = midY + 34f,
                    amplitude = 24f,
                    wavelengthFactor = 2.0f,
                    phase = wavePhase1,
                    topColor = CyberCyan.copy(alpha = 0.48f),
                    bottomColor = Color(0xFF041428).copy(alpha = 0.94f)
                )

                // Gentle floating water droplets / shimmer bubbles rising near the crest
                for (i in 0 until 10) {
                    val seed = i * 0.73f
                    val bx = (w * ((i + 0.5f) / 10f)) + sin(wavePhase2 + seed) * 18f
                    val by = midY - 60f + cos(wavePhase1 + seed * 1.4f) * 34f + (i % 3) * 26f
                    val radius = if (i % 2 == 0) 4.5f else 3f
                    drawCircle(
                        color = CyberCyan.copy(alpha = 0.35f),
                        radius = radius,
                        center = Offset(bx, by)
                    )
                }
            }

            // Floating "Welcome" typography riding gently on the water wave
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        val bobPx = floatBob * 14f + sin(wavePhase1) * 5f
                        translationY = bobPx - 28f
                        rotationZ = floatBob * 2.2f
                    }
            ) {
                Text(
                    text = welcomeText,
                    fontSize = 46.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.displayMedium.copy(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.White, CyberCyan, ElectricPurple, Color.White)
                        )
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "MS Player",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan.copy(alpha = 0.92f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.76f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
