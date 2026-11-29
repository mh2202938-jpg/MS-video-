package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonViolet

/**
 * Internal-only developer support action endpoints.
 * STRICT UI REQUIREMENT: Never render raw phone numbers or email addresses as visible text anywhere on screen!
 */
private object SupportIntents {
    private const val WHATSAPP_URL = "https://wa.me/8801646302307"
    private const val TELEGRAM_URL = "https://t.me/+8801646302307"
    private const val FACEBOOK_URL = "https://www.facebook.com/share/1CcUKAPvQS/"
    private const val SUPPORT_EMAIL = "mh2202938@gmail.com"
    private const val EMAIL_SUBJECT = "MS Player Support"

    fun openWhatsApp(context: Context): String? {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(WHATSAPP_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
            null
        } else {
            "WhatsApp could not be opened on this device."
        }
    }

    fun openTelegram(context: Context): String? {
        // Attempt official Telegram app first, then browser/handler fallback.
        val tgUri = Uri.parse(TELEGRAM_URL)
        val telegramPackages = listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram")
        for (pkg in telegramPackages) {
            val direct = Intent(Intent.ACTION_VIEW, tgUri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(direct); true }.getOrDefault(false)) {
                return null
            }
        }
        val generic = Intent(Intent.ACTION_VIEW, tgUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(generic); true }.getOrDefault(false)) {
            null
        } else {
            "Telegram is not installed or does not support direct chat opening on this device."
        }
    }

    fun openFacebook(context: Context): String? {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(FACEBOOK_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
            null
        } else {
            "Unable to open Facebook link on this device."
        }
    }

    fun openGmail(context: Context): String? {
        val mailtoUri = Uri.parse(
            "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(EMAIL_SUBJECT)}"
        )
        // Prefer Gmail app if installed, else fall back to system default email handler
        val gmailIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            setPackage("com.google.android.gm")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(gmailIntent); true }.getOrDefault(false)) {
            return null
        }
        val fallbackIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(fallbackIntent); true }.getOrDefault(false)) {
            null
        } else {
            "No email app found on this device."
        }
    }
}

/**
 * Clean, Minimalist MS Player Developer Support Screen.
 *
 * Strictly displays ONLY the 4 recognizable clickable platform logos:
 * 1. WhatsApp
 * 2. Telegram
 * 3. Facebook
 * 4. Gmail
 *
 * Zero phone numbers, zero email addresses, zero copy buttons, zero clutter!
 */
@Composable
fun SupportScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("support_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("support_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = LocalAppStrings.current.supportTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .border(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(
                                listOf(CyberCyan.copy(alpha = 0.7f), NeonViolet.copy(alpha = 0.7f))
                            ),
                            shape = RoundedCornerShape(22.dp)
                        )
                        .testTag("developer_name_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(NeonViolet.copy(alpha = 0.25f), CyberCyan.copy(alpha = 0.25f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = "Developer",
                                tint = CyberCyan,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Developer",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyberCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "MD Maruf Hasan",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SupportLogoTile(
                        label = "WhatsApp",
                        accentColor = Color(0xFF25D366),
                        testTag = "support_logo_whatsapp",
                        onClick = {
                            SupportIntents.openWhatsApp(context)?.let(onShowMessage)
                        }
                    ) {
                        WhatsAppBrandLogo(modifier = Modifier.size(48.dp))
                    }

                    SupportLogoTile(
                        label = "Telegram",
                        accentColor = Color(0xFF229ED9),
                        testTag = "support_logo_telegram",
                        onClick = {
                            SupportIntents.openTelegram(context)?.let(onShowMessage)
                        }
                    ) {
                        TelegramBrandLogo(modifier = Modifier.size(48.dp))
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SupportLogoTile(
                        label = "Facebook",
                        accentColor = Color(0xFF1877F2),
                        testTag = "support_logo_facebook",
                        onClick = {
                            SupportIntents.openFacebook(context)?.let(onShowMessage)
                        }
                    ) {
                        FacebookBrandLogo(modifier = Modifier.size(48.dp))
                    }

                    SupportLogoTile(
                        label = "Gmail",
                        accentColor = Color(0xFFEA4335),
                        testTag = "support_logo_gmail",
                        onClick = {
                            SupportIntents.openGmail(context)?.let(onShowMessage)
                        }
                    ) {
                        GmailBrandLogo(modifier = Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportLogoTile(
    label: String,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
    logo: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .size(132.dp)
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.7f), NeonViolet.copy(alpha = 0.45f), CyberCyan.copy(alpha = 0.45f))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                logo()
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WhatsAppBrandLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.44f
        val cx = w * 0.5f
        val cy = h * 0.48f

        // Green speech bubble body + bottom-left tail
        drawCircle(color = Color(0xFF25D366), radius = r, center = Offset(cx, cy))
        val tail = Path().apply {
            moveTo(cx - r * 0.72f, cy + r * 0.45f)
            lineTo(cx - r * 0.96f, cy + r * 0.98f)
            lineTo(cx - r * 0.25f, cy + r * 0.80f)
            close()
        }
        drawPath(tail, color = Color(0xFF25D366))

        // Crisp white phone handset arc inside bubble
        val phonePath = Path().apply {
            moveTo(cx - r * 0.36f, cy - r * 0.32f)
            cubicTo(
                cx - r * 0.44f, cy - r * 0.05f,
                cx - r * 0.10f, cy + r * 0.36f,
                cx + r * 0.34f, cy + r * 0.34f
            )
        }
        drawPath(
            path = phonePath,
            color = Color.White,
            style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(color = Color.White, radius = w * 0.075f, center = Offset(cx - r * 0.32f, cy - r * 0.30f))
        drawCircle(color = Color.White, radius = w * 0.075f, center = Offset(cx + r * 0.30f, cy + r * 0.30f))
    }
}

@Composable
private fun TelegramBrandLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.45f
        val cx = w * 0.5f
        val cy = h * 0.5f

        drawCircle(color = Color(0xFF229ED9), radius = r, center = Offset(cx, cy))

        // Iconic white paper plane
        val plane = Path().apply {
            moveTo(cx + r * 0.50f, cy - r * 0.36f)
            lineTo(cx - r * 0.54f, cy + r * 0.02f)
            lineTo(cx - r * 0.14f, cy + r * 0.16f)
            lineTo(cx + r * 0.28f, cy - r * 0.18f)
            lineTo(cx - r * 0.02f, cy + r * 0.22f)
            lineTo(cx + r * 0.28f, cy + r * 0.44f)
            close()
        }
        drawPath(plane, color = Color.White)
    }
}

@Composable
private fun FacebookBrandLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.45f
        val cx = w * 0.5f
        val cy = h * 0.5f

        drawCircle(color = Color(0xFF1877F2), radius = r, center = Offset(cx, cy))

        // Iconic lowercase white 'f'
        val fPath = Path().apply {
            moveTo(cx + r * 0.26f, cy - r * 0.48f)
            lineTo(cx + r * 0.06f, cy - r * 0.48f)
            cubicTo(
                cx - r * 0.10f, cy - r * 0.48f,
                cx - r * 0.12f, cy - r * 0.30f,
                cx - r * 0.12f, cy - r * 0.14f
            )
            lineTo(cx - r * 0.12f, cy + r * 0.78f)
        }
        drawPath(
            path = fPath,
            color = Color.White,
            style = Stroke(width = w * 0.145f, cap = StrokeCap.Butt, join = StrokeJoin.Round)
        )
        drawLine(
            color = Color.White,
            start = Offset(cx - r * 0.30f, cy + r * 0.04f),
            end = Offset(cx + r * 0.26f, cy + r * 0.04f),
            strokeWidth = w * 0.135f,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
private fun GmailBrandLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val left = w * 0.12f
        val right = w * 0.88f
        val top = h * 0.22f
        val bottom = h * 0.78f
        val stroke = w * 0.125f

        // Subtle rounded envelope backdrop
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(left - w * 0.04f, top - h * 0.04f),
            size = Size((right - left) + w * 0.08f, (bottom - top) + h * 0.08f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )

        // Left vertical pillar (Google Blue)
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(left + stroke * 0.35f, bottom - stroke * 0.2f),
            end = Offset(left + stroke * 0.35f, top + stroke * 0.35f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Right vertical pillar (Google Green)
        drawLine(
            color = Color(0xFF34A853),
            start = Offset(right - stroke * 0.35f, bottom - stroke * 0.2f),
            end = Offset(right - stroke * 0.35f, top + stroke * 0.35f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Left diagonal V (Gmail Red)
        drawLine(
            color = Color(0xFFEA4335),
            start = Offset(left + stroke * 0.35f, top + stroke * 0.35f),
            end = Offset(w * 0.50f, h * 0.54f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Right diagonal V (Google Yellow -> Red blend)
        drawLine(
            color = Color(0xFFFBBC05),
            start = Offset(right - stroke * 0.35f, top + stroke * 0.35f),
            end = Offset(w * 0.50f, h * 0.54f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Center red crest highlight
        drawCircle(
            color = Color(0xFFEA4335),
            radius = stroke * 0.45f,
            center = Offset(w * 0.50f, h * 0.54f)
        )
    }
}
