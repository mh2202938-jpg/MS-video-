package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.music.AudioPlayerTheme
import com.example.music.AudioTrack
import com.example.music.MusicPlayerManager
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive Now Playing visual themes for the Audio Player:
 * - SPINNING_VINYL: Rotating realistic vinyl wheel/disc with grooves & center song artwork.
 * - SPINNING_ARTWORK: Rotating circular song picture inside a glowing neon ring.
 * - NEON_WAVE: Animated audio spectrum aura pulsing around the song artwork.
 * - GALAXY_ORBIT: Holographic orbital ring with rotating stardust particles around artwork.
 * - CLASSIC_COVER: Sleek classic rounded cover art.
 */
@Composable
fun AudioNowPlayingVisual(
    track: AudioTrack,
    theme: AudioPlayerTheme,
    isPlaying: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var artBitmap by remember(track.uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(track.uri) {
        artBitmap = withContext(Dispatchers.IO) {
            MusicPlayerManager.loadAlbumArtBitmap(context, track, maxSizePx = 512)
        }
    }

    // Continuous smooth angle that spins while playing and freezes cleanly at its exact angle when paused!
    val rotationAnim = remember { Animatable(0f) }
    LaunchedEffect(isPlaying, theme) {
        val shouldSpin = isPlaying && (
            theme == AudioPlayerTheme.SPINNING_VINYL ||
                theme == AudioPlayerTheme.SPINNING_ARTWORK ||
                theme == AudioPlayerTheme.GALAXY_ORBIT
            )
        while (isActive && shouldSpin) {
            val start = rotationAnim.value % 360f
            rotationAnim.snapTo(start)
            rotationAnim.animateTo(
                targetValue = start + 360f,
                animationSpec = tween(
                    durationMillis = if (theme == AudioPlayerTheme.SPINNING_VINYL) 7500 else 11000,
                    easing = LinearEasing
                )
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "audio_visual_pulse")
    val wavePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Box(
        modifier = modifier
            .size(size)
            .testTag("audio_theme_visual_${theme.code}"),
        contentAlignment = Alignment.Center
    ) {
        when (theme) {
            AudioPlayerTheme.SPINNING_VINYL -> {
                // Realistic glossy vinyl disc wheel with concentric grooves + center song label
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotationAnim.value },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = this.size.minDimension / 2f
                        val c = Offset(this.size.width / 2f, this.size.height / 2f)
                        // Outer neon rim glow
                        drawCircle(
                            brush = Brush.sweepGradient(listOf(NeonViolet, CyberCyan, ElectricPurple, NeonViolet)),
                            radius = r,
                            center = c
                        )
                        // Vinyl record body
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF1F2437), Color(0xFF0A0D16), Color(0xFF171C2C)),
                                center = c,
                                radius = r * 0.95f
                            ),
                            radius = r * 0.95f,
                            center = c
                        )
                        // Concentric vinyl grooves
                        listOf(0.86f, 0.78f, 0.70f, 0.62f, 0.54f).forEach { frac ->
                            drawCircle(
                                color = Color.White.copy(alpha = 0.11f),
                                radius = r * frac,
                                center = c,
                                style = Stroke(width = 1.4f)
                            )
                        }
                        // Specular glossy vinyl highlight wedges so rotation is vividly visible
                        drawArc(
                            color = CyberCyan.copy(alpha = 0.24f),
                            startAngle = -35f,
                            sweepAngle = 55f,
                            useCenter = false,
                            topLeft = Offset(c.x - r * 0.78f, c.y - r * 0.78f),
                            size = androidx.compose.ui.geometry.Size(r * 1.56f, r * 1.56f),
                            style = Stroke(width = r * 0.12f, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = NeonViolet.copy(alpha = 0.24f),
                            startAngle = 145f,
                            sweepAngle = 55f,
                            useCenter = false,
                            topLeft = Offset(c.x - r * 0.78f, c.y - r * 0.78f),
                            size = androidx.compose.ui.geometry.Size(r * 1.56f, r * 1.56f),
                            style = Stroke(width = r * 0.12f, cap = StrokeCap.Round)
                        )
                    }

                    // Center Song Artwork Disc
                    Box(
                        modifier = Modifier
                            .size(size * 0.44f)
                            .clip(CircleShape)
                            .border(2.dp, CyberCyan.copy(alpha = 0.8f), CircleShape)
                            .background(Brush.linearGradient(listOf(NeonViolet, CyberCyan))),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = artBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(size * 0.19f)
                            )
                        }
                        // Center spindle hole
                        Box(
                            modifier = Modifier
                                .size(size * 0.08f)
                                .clip(CircleShape)
                                .background(Color(0xFF0A0D16))
                                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                        )
                    }
                }
            }

            AudioPlayerTheme.SPINNING_ARTWORK -> {
                // Full circular song picture rotating inside a luminous neon halo ring
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = this.size.minDimension / 2f
                        val c = Offset(this.size.width / 2f, this.size.height / 2f)
                        drawCircle(
                            brush = Brush.sweepGradient(listOf(CyberCyan, NeonViolet, SyncEmerald, CyberCyan)),
                            radius = r,
                            center = c,
                            style = Stroke(width = 6f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(size * 0.88f)
                            .graphicsLayer { rotationZ = rotationAnim.value }
                            .clip(CircleShape)
                            .border(2.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .background(Brush.linearGradient(listOf(ElectricPurple, NeonViolet, CyberCyan))),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = artBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(size * 0.34f)
                            )
                        }
                    }
                }
            }

            AudioPlayerTheme.NEON_WAVE -> {
                // Reactive radial spectrum bars pulsing around the circular song artwork
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val c = Offset(this.size.width / 2f, this.size.height / 2f)
                        val baseR = this.size.minDimension * 0.37f
                        val barCount = 32
                        for (i in 0 until barCount) {
                            val angle = (i.toFloat() / barCount) * (2.0 * PI).toFloat()
                            val wave = if (isPlaying) {
                                0.35f + 0.65f * ((sin(wavePhase + i * 0.65f) + 1f) / 2f)
                            } else {
                                0.22f
                            }
                            val barLen = this.size.minDimension * 0.11f * wave
                            val start = Offset(c.x + cos(angle) * baseR, c.y + sin(angle) * baseR)
                            val end = Offset(c.x + cos(angle) * (baseR + barLen), c.y + sin(angle) * (baseR + barLen))
                            drawLine(
                                color = if (i % 2 == 0) CyberCyan else NeonViolet,
                                start = start,
                                end = end,
                                strokeWidth = 4.5f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(size * 0.68f)
                            .clip(CircleShape)
                            .border(2.dp, CyberCyan.copy(alpha = 0.7f), CircleShape)
                            .background(Brush.linearGradient(listOf(NeonViolet, CyberCyan))),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = artBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(size * 0.26f)
                            )
                        }
                    }
                }
            }

            AudioPlayerTheme.GALAXY_ORBIT -> {
                // Orbiting holographic cyan/violet rings & starlight particles around circular song art
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotationAnim.value }
                    ) {
                        val c = Offset(this.size.width / 2f, this.size.height / 2f)
                        val rOuter = this.size.minDimension * 0.47f
                        val rInner = this.size.minDimension * 0.41f
                        drawCircle(
                            brush = Brush.sweepGradient(listOf(CyberCyan, Color.Transparent, NeonViolet, Color.Transparent, CyberCyan)),
                            radius = rOuter,
                            center = c,
                            style = Stroke(width = 3.5f)
                        )
                        drawCircle(
                            brush = Brush.sweepGradient(listOf(SyncEmerald, Color.Transparent, ElectricPurple, Color.Transparent, SyncEmerald)),
                            radius = rInner,
                            center = c,
                            style = Stroke(width = 2.5f)
                        )
                        val particles = listOf(0f to CyberCyan, 120f to NeonViolet, 240f to SyncEmerald)
                        particles.forEach { (deg, col) ->
                            val rad = (deg * PI / 180.0).toFloat()
                            val px = c.x + cos(rad) * rOuter
                            val py = c.y + sin(rad) * rOuter
                            drawCircle(color = col, radius = 6.5f, center = Offset(px, py))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(size * 0.72f)
                            .clip(CircleShape)
                            .border(2.dp, NeonViolet.copy(alpha = 0.7f), CircleShape)
                            .background(Brush.radialGradient(listOf(ElectricPurple, Color(0xFF0E1324)))),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = artBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(size * 0.28f)
                            )
                        }
                    }
                }
            }

            AudioPlayerTheme.CLASSIC_COVER -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.90f)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.5.dp, CyberCyan.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(NeonViolet, CyberCyan))),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = artBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(size * 0.34f)
                        )
                    }
                }
            }
        }
    }
}
