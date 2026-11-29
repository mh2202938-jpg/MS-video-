package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.MediaPermissionSnapshot
import com.example.i18n.LocalAppStrings
import com.example.ui.components.MsBrandWordmark
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonViolet

/**
 * Clean First-Launch In-App Permission Introduction Screen for MS Player.
 *
 * Explains clearly why MS Player needs Video & Audio access and launches Android's
 * native runtime permission prompt directly inside the app — supporting Android 13,
 * Android 14 (full and selected-media access), and older Android versions without
 * forcing users into System Settings on normal first-time setup.
 *
 * Handles three states cleanly:
 * 1. First launch -> Direct in-app "Allow Media Access" button.
 * 2. Denied -> Clear explanation + "Try Again & Allow" retry CTA.
 * 3. Permanently denied -> Clear guidance + "Open App Settings" CTA.
 */
@Composable
fun PermissionIntroScreen(
    mediaPermission: MediaPermissionSnapshot,
    denialCount: Int,
    isPermanentlyDenied: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onContinueWithoutPermission: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isAndroid14Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val hasBeenDenied = denialCount > 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF140D2E),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF070912)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("permission_intro_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                MsBrandWordmark(tagline = strings.tagline)

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = when {
                        isPermanentlyDenied -> "Enable Media Access in Settings"
                        hasBeenDenied -> "Media Access Needed"
                        else -> "Access Your Videos & Music"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = when {
                        isPermanentlyDenied ->
                            "Android has blocked in-app permission popups for MS Player. Open App Settings -> Permissions and allow Videos & Music so your library loads automatically."
                        hasBeenDenied ->
                            "MS Player needs permission to read your device's video and audio files to display your local library, remember playback progress, and move private videos to Lock Folder."
                        else ->
                            "Allow MS Player to discover and play your local videos and music directly from your device. No unnecessary permissions are requested."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Permission Cards explaining exact runtime scopes
                PermissionReasonCard(
                    icon = Icons.Filled.VideoLibrary,
                    iconTint = CyberCyan,
                    title = "Videos Access",
                    description = if (isAndroid14Plus) {
                        "Browse, play, and organize your videos. On Android 14+, you can allow all videos or choose specific videos — and select more anytime."
                    } else {
                        "Scan and play local MP4, MKV, and HD videos stored across your device and SD card."
                    }
                )

                PermissionReasonCard(
                    icon = Icons.Filled.MusicNote,
                    iconTint = NeonViolet,
                    title = "Music & Audio Access",
                    description = "Load your device songs, build playlists, and enjoy background music playback with synchronized lyrics."
                )

                PermissionReasonCard(
                    icon = Icons.Filled.Lock,
                    iconTint = Color(0xFF4ADE80),
                    title = "Private & On-Device",
                    description = "Your media stays strictly on your device. Moving or deleting files always uses Android's official confirmation dialog."
                )

                // Subtle privacy guarantee pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Standard Android media permissions only — no full-disk file manager access required.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isPermanentlyDenied) {
                    Button(
                        onClick = onOpenSystemSettings,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonViolet,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("permission_intro_open_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Open App Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onRequestPermissions,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("permission_intro_retry_btn")
                    ) {
                        Text(text = "Try Permission Prompt Again")
                    }
                } else {
                    Button(
                        onClick = onRequestPermissions,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonViolet,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("permission_intro_allow_btn")
                    ) {
                        Text(
                            text = if (hasBeenDenied) "Try Again & Allow" else "Allow Media Access",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                TextButton(
                    onClick = onContinueWithoutPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("permission_intro_skip_btn")
                ) {
                    Text(
                        text = if (hasBeenDenied || isPermanentlyDenied) "Continue Without Access" else "Not Now",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionReasonCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = MsPrimaryGradient,
                shape = RoundedCornerShape(18.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
