package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.OnDeviceAiTranslator
import com.example.i18n.AppLanguage
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlin.math.PI
import kotlin.math.sin

/**
 * Friendly Break Reminder Dialog shown after every 3 video pauses:
 * Features an animated line-art stick figure drinking water and displays advice
 * from the 1,080+ advice bank in the active app language.
 */
@Composable
fun BreakReminderDialog(
    language: AppLanguage,
    initialAdviceIndex: Int,
    onDismiss: () -> Unit
) {
    val copy = remember(language) { BreakAdviceBank.copyForLanguage(language) }
    var adviceIndex by remember(initialAdviceIndex) { mutableIntStateOf(initialAdviceIndex) }
    val baseAdvice = remember(adviceIndex, language) {
        BreakAdviceBank.adviceAt(adviceIndex, language)
    }
    var displayedAdvice by remember(baseAdvice) { mutableStateOf(baseAdvice) }

    // If the user selected a language other than English or Bengali (e.g. Hindi, Arabic, Spanish),
    // automatically translate the advice on-device if ML Kit model is available; fallback cleanly to English.
    LaunchedEffect(baseAdvice, language) {
        displayedAdvice = baseAdvice
        if (language != AppLanguage.BENGALI && language != AppLanguage.ENGLISH) {
            val translated = runCatching {
                OnDeviceAiTranslator.translateTextIfReadyOrFast(
                    text = baseAdvice,
                    targetLangCode = language.code
                )
            }.getOrNull()
            if (!translated.isNullOrBlank()) {
                displayedAdvice = translated
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF0E1324),
                tonalElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .border(
                        width = 1.4.dp,
                        brush = Brush.linearGradient(listOf(CyberCyan, NeonViolet, SyncEmerald)),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .testTag("break_reminder_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WaterDrop,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = copy.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("break_reminder_close_x")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }

                    // Line-art Stick Figure Drinking Water Canvas
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp)
                            .background(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CyberCyan.copy(alpha = 0.14f),
                                        NeonViolet.copy(alpha = 0.06f),
                                        Color.Transparent
                                    )
                                ),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = CyberCyan.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(18.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        StickFigureDrinkingWaterCanvas(
                            modifier = Modifier
                                .size(width = 180.dp, height = 142.dp)
                                .testTag("stick_figure_drinking_canvas")
                        )
                    }

                    Text(
                        text = copy.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1),
                        textAlign = TextAlign.Center
                    )

                    // Advice Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF171E36),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = SyncEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${copy.adviceBadge} #${adviceIndex + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberCyan
                                )
                            }
                            Text(
                                text = displayedAdvice,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                lineHeight = 22.sp,
                                modifier = Modifier.testTag("break_reminder_advice_text")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { adviceIndex = BreakAdviceBank.nextFreshAdviceIndex() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("break_reminder_next_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(copy.nextAdviceButton, color = CyberCyan, fontSize = 12.5.sp, maxLines = 1)
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonViolet,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("break_reminder_ok_btn")
                        ) {
                            Text(copy.continueButton, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hand-crafted line-art stick figure drawing of a person lifting a glass and drinking water,
 * with smooth gentle sip animation and shimmering water droplets.
 */
@Composable
private fun StickFigureDrinkingWaterCanvas(modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "stick_water_anim")
    val sipPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sip_phase"
    )
    val dropPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "drop_phase"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val lineColor = Color(0xFFF8FAFC)
        val waterColor = Color(0xFF38BDF8)
        val accentColor = Color(0xFFA78BFA)
        val strokePx = (w * 0.022f).coerceIn(3f, 5.5f)
        val lineStroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Subtle ground line
        val groundY = h * 0.90f
        drawLine(
            color = accentColor.copy(alpha = 0.45f),
            start = Offset(w * 0.16f, groundY),
            end = Offset(w * 0.84f, groundY),
            strokeWidth = strokePx * 0.7f,
            cap = StrokeCap.Round
        )

        val bodyX = w * 0.44f
        val headRadius = h * 0.125f
        val headCenter = Offset(bodyX, h * 0.24f)
        val neckY = headCenter.y + headRadius + h * 0.02f
        val shoulderY = neckY + h * 0.04f
        val hipY = h * 0.64f

        // Head circle (line-art)
        drawCircle(
            color = lineColor,
            radius = headRadius,
            center = headCenter,
            style = lineStroke
        )

        // Eyes & gentle drinking mouth
        val eyeY = headCenter.y - headRadius * 0.18f
        drawCircle(color = lineColor, radius = strokePx * 0.55f, center = Offset(headCenter.x + headRadius * 0.34f, eyeY))
        // Relaxed closed/smiling mouth near rim of glass
        drawArc(
            color = waterColor,
            startAngle = 10f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(headCenter.x + headRadius * 0.12f, headCenter.y + headRadius * 0.12f),
            size = Size(headRadius * 0.55f, headRadius * 0.42f),
            style = Stroke(width = strokePx * 0.75f, cap = StrokeCap.Round)
        )

        // Torso line
        drawLine(
            color = lineColor,
            start = Offset(bodyX, neckY),
            end = Offset(bodyX, hipY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        // Left resting arm (bent casually on hip)
        val leftElbow = Offset(bodyX - w * 0.12f, shoulderY + h * 0.14f)
        val leftHand = Offset(bodyX - w * 0.04f, hipY - h * 0.06f)
        drawLine(lineColor, Offset(bodyX, shoulderY), leftElbow, strokeWidth = strokePx, cap = StrokeCap.Round)
        drawLine(lineColor, leftElbow, leftHand, strokeWidth = strokePx, cap = StrokeCap.Round)

        // Right arm lifting water glass toward mouth (smoothly animated sip)
        val sipLift = sin(sipPhase * PI.toFloat())
        val rightElbow = Offset(bodyX + w * 0.13f, shoulderY + h * 0.12f - sipLift * h * 0.04f)
        val rightHand = Offset(
            bodyX + w * 0.165f - sipLift * w * 0.032f,
            headCenter.y + headRadius * 0.55f - sipLift * h * 0.045f
        )
        drawLine(lineColor, Offset(bodyX, shoulderY), rightElbow, strokeWidth = strokePx, cap = StrokeCap.Round)
        drawLine(lineColor, rightElbow, rightHand, strokeWidth = strokePx, cap = StrokeCap.Round)

        // Legs (line-art standing comfortably)
        drawLine(lineColor, Offset(bodyX, hipY), Offset(bodyX - w * 0.10f, groundY), strokeWidth = strokePx, cap = StrokeCap.Round)
        drawLine(lineColor, Offset(bodyX, hipY), Offset(bodyX + w * 0.10f, groundY), strokeWidth = strokePx, cap = StrokeCap.Round)

        // Glass of Water held in rightHand (tilted slightly toward mouth while sipping)
        val glassW = w * 0.095f
        val glassH = h * 0.18f
        val tiltShift = sipLift * w * 0.025f
        val topLeft = Offset(rightHand.x - glassW * 0.5f - tiltShift, rightHand.y - glassH * 0.65f)
        val topRight = Offset(rightHand.x + glassW * 0.5f - tiltShift, rightHand.y - glassH * 0.50f)
        val bottomRight = Offset(rightHand.x + glassW * 0.36f, rightHand.y + glassH * 0.42f)
        val bottomLeft = Offset(rightHand.x - glassW * 0.36f, rightHand.y + glassH * 0.36f)

        // Blue water fill inside the glass
        val waterLevel = 0.35f + (1f - sipLift) * 0.25f
        val wLeft = Offset(
            topLeft.x + (bottomLeft.x - topLeft.x) * (1f - waterLevel),
            topLeft.y + (bottomLeft.y - topLeft.y) * (1f - waterLevel)
        )
        val wRight = Offset(
            topRight.x + (bottomRight.x - topRight.x) * (1f - waterLevel),
            topRight.y + (bottomRight.y - topRight.y) * (1f - waterLevel)
        )
        val waterFill = Path().apply {
            moveTo(wLeft.x, wLeft.y)
            lineTo(wRight.x, wRight.y)
            lineTo(bottomRight.x, bottomRight.y)
            lineTo(bottomLeft.x, bottomLeft.y)
            close()
        }
        drawPath(path = waterFill, color = waterColor.copy(alpha = 0.78f))

        // Glass outline
        val glassOutline = Path().apply {
            moveTo(topLeft.x, topLeft.y)
            lineTo(bottomLeft.x, bottomLeft.y)
            lineTo(bottomRight.x, bottomRight.y)
            lineTo(topRight.x, topRight.y)
        }
        drawPath(
            path = glassOutline,
            color = waterColor,
            style = Stroke(width = strokePx * 0.78f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Small floating water sparkle droplets next to the glass/head
        val dropAlpha = (1f - dropPhase).coerceIn(0.15f, 0.9f)
        val drop1 = Offset(w * 0.72f, h * (0.28f - dropPhase * 0.10f))
        val drop2 = Offset(w * 0.78f, h * (0.42f - ((dropPhase + 0.45f) % 1f) * 0.12f))
        drawCircle(color = waterColor.copy(alpha = dropAlpha), radius = strokePx * 0.85f, center = drop1)
        drawCircle(color = accentColor.copy(alpha = dropAlpha * 0.85f), radius = strokePx * 0.65f, center = drop2)
    }
}
