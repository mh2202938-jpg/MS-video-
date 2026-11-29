package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.cast.CastTvDevice
import com.example.cast.TvCastUiState
import com.example.data.VideoRecordEntity
import com.example.i18n.LocalAppStrings
import com.example.share.AppShareState
import com.example.transfer.QrCodeUtils
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Cast to TV Modal — Supports DLNA Smart TVs (Samsung, LG, Sony, Mi TV, Android TV),
 * Smart TV Browser / QR Watch Link, and Android System Wireless Display / Smart View.
 */
@Composable
fun CastToTvDialog(
    castState: TvCastUiState,
    onDismiss: () -> Unit,
    onRefreshDevices: () -> Unit,
    onCastToDevice: (CastTvDevice) -> Unit,
    onRemotePlay: () -> Unit,
    onRemotePause: () -> Unit,
    onStopCasting: () -> Unit,
    onOpenAndroidCastSettings: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val qrBitmap = remember(castState.watchPageUrl) {
        castState.watchPageUrl?.let { QrCodeUtils.generateQrBitmap(it, 420) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = 640.dp)
                .border(1.2.dp, CyberCyan.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                .testTag("cast_to_tv_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CyberCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (castState.connectedDevice != null) Icons.Filled.CastConnected else Icons.Filled.Cast,
                                contentDescription = null,
                                tint = CyberCyan
                            )
                        }
                        Column {
                            Text(strings.castToTvTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = castState.videoTitle.ifBlank { "Smart TV • DLNA • Wireless Display" },
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("cast_dialog_close_x")) {
                        Icon(Icons.Filled.Close, contentDescription = strings.closeButton)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    castState.errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AlertCrimson.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, AlertCrimson.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    castState.statusMessage?.let { status ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SyncEmerald.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SyncEmerald.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = SyncEmerald,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Active DLNA TV Remote Control Bar
                    val connected = castState.connectedDevice
                    if (connected != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NeonViolet.copy(alpha = 0.18f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CyberCyan.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Connected to ${connected.friendlyName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberCyan
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onRemotePlay,
                                        colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.playAction, color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = onRemotePause,
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Pause", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = onStopCasting,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson)
                                    ) {
                                        Icon(Icons.Filled.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // 1. Nearby Smart TVs (Auto-discovered via DLNA / UPnP)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Nearby Smart TVs (Same Wi-Fi)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan
                        )
                        TextButton(onClick = onRefreshDevices, modifier = Modifier.testTag("cast_refresh_btn")) {
                            if (castState.isDiscovering) {
                                CircularProgressIndicator(
                                    color = CyberCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scanning...")
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Scan TVs")
                            }
                        }
                    }

                    if (castState.discoveredDevices.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (castState.isDiscovering) {
                                    "Searching for DLNA Smart TVs (Samsung, LG, Sony, Mi TV, Android TV) on your Wi-Fi..."
                                } else {
                                    "No DLNA TV responded yet. Make sure TV & phone are on the same Wi-Fi, or use the Smart TV Browser Link / Wireless Display below!"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        castState.discoveredDevices.forEach { device ->
                            val isSelected = castState.connectedDevice?.id == device.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) CyberCyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isSelected) CyberCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onCastToDevice(device) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Filled.Tv, contentDescription = null, tint = CyberCyan)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(device.friendlyName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(device.modelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = if (isSelected) "Casting" else "Cast",
                                        color = if (isSelected) SyncEmerald else CyberCyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    // 2. Instant Smart TV Web Browser / QR Code Cast
                    val watchUrl = castState.watchPageUrl
                    if (watchUrl != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Smart TV Browser / PC / Fire TV Link",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberCyan
                                )
                                Text(
                                    text = "Open this link in your Smart TV browser or scan the QR code to watch in full-screen HD!",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (qrBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(164.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White)
                                            .padding(8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = qrBitmap.asImageBitmap(),
                                            contentDescription = "Cast to TV QR Code",
                                            modifier = Modifier.size(148.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = watchUrl,
                                            fontFamily = MonoFontFamily,
                                            fontSize = 12.sp,
                                            color = CyberCyan,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("TV Cast URL", watchUrl))
                                                Toast.makeText(context, "TV Cast link copied!", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy TV link", tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. System Wireless Display / Smart View / Chromecast shortcut
                    Button(
                        onClick = onOpenAndroidCastSettings,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cast_wireless_display_btn")
                    ) {
                        Icon(Icons.Filled.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Wireless Display / Smart View / Chromecast", color = Color.White, fontWeight = FontWeight.Bold)
                    }

                    if (castState.isServerRunning) {
                        OutlinedButton(
                            onClick = onStopCasting,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop TV Cast Session", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Share MS Player App Dialog — Send MS-Player.apk directly to a friend, send an invite message
 * via Messages/WhatsApp/Telegram/Messenger, or start a Zero-MB Offline Wi-Fi QR link.
 */
@Composable
fun ShareMsPlayerDialog(
    shareState: AppShareState,
    onDismiss: () -> Unit,
    onShareApkFile: () -> Unit,
    onShareLink: () -> Unit,
    onCopyLink: () -> Unit = {},
    onToggleOfflineServer: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    val activeOfflineUrl = if (shareState.isOfflineServerRunning && !shareState.offlineWifiUrl.isNullOrBlank()) {
        shareState.offlineWifiUrl
    } else null
    val qrBitmap = remember(activeOfflineUrl) {
        activeOfflineUrl?.let { QrCodeUtils.generateQrBitmap(it, 420) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = 650.dp)
                .border(1.2.dp, NeonViolet.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                .testTag("share_ms_player_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeonViolet.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, tint = CyberCyan)
                        }
                        Column {
                            Text(strings.shareAppTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = strings.shareDialogSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("share_app_close_x")) {
                        Icon(Icons.Filled.Close, contentDescription = strings.closeButton)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    shareState.statusMessage?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SyncEmerald.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = SyncEmerald,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // 1. Direct APK Share (WhatsApp / Telegram / Nearby Share / Bluetooth)
                    Button(
                        onClick = onShareApkFile,
                        enabled = !shareState.isPreparingApk,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("share_apk_direct_btn")
                    ) {
                        if (shareState.isPreparingApk) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.preparingApkLabel, color = Color.White, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            val sz = shareState.apkSizeMbText.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                            Text("${strings.shareSendApkButton}$sz", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    // 2. Message Friend Invite via SMS / WhatsApp / Messenger / Telegram
                    Button(
                        onClick = onShareLink,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("share_app_link_btn")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.shareMessageFriendButton, color = Color.Black, fontWeight = FontWeight.Bold)
                    }

                    // 2b. Admin-Configured Public App Link (shown ONLY if Admin saved a link in Admin Dashboard)
                    if (shareState.hasPublicShareLink) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CyberCyan.copy(alpha = 0.1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CyberCyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .testTag("share_admin_public_link_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Official App Link",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyberCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = shareState.shareLink,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onCopyLink,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("share_copy_admin_link_btn")
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy Link", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Button(
                                        onClick = onShareLink,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("share_send_admin_link_btn")
                                    ) {
                                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // 3. Zero-MB Offline Wi-Fi / Hotspot Download Link
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (shareState.isOfflineServerRunning) SyncEmerald.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (shareState.isOfflineServerRunning) SyncEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, tint = SyncEmerald)
                                Text(
                                    text = strings.shareOfflineWifiTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = strings.shareOfflineWifiBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (qrBitmap != null && activeOfflineUrl != null) {
                                Box(
                                    modifier = Modifier
                                        .size(164.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Share MS Player QR Code",
                                        modifier = Modifier.size(148.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.32f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = activeOfflineUrl,
                                        fontFamily = MonoFontFamily,
                                        fontSize = 11.5.sp,
                                        color = CyberCyan,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("MS Player Offline Link", activeOfflineUrl))
                                        Toast.makeText(context, strings.offlineLinkCopiedToast, Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("copy_app_link_btn")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.copyOfflineLinkLabel, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Button(
                                onClick = onToggleOfflineServer,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (shareState.isOfflineServerRunning) AlertCrimson else SyncEmerald
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_offline_apk_server_btn")
                            ) {
                                Text(
                                    text = if (shareState.isOfflineServerRunning) strings.shareOfflineWifiStopButton else strings.shareOfflineWifiButton,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Special Gift Modal: "MS Cinema Club" — Live Cinema Rank, Watch Stats & Lucky Video Roulette!
 */
@Composable
fun MsCinemaClubGiftDialog(
    localVideos: List<VideoRecordEntity>,
    watchHistory: List<VideoRecordEntity>,
    onDismiss: () -> Unit,
    onPlayLuckyVideo: (VideoRecordEntity) -> Unit,
    onShareCinemaCard: (String) -> Unit
) {
    val favoriteCount = remember(localVideos) { localVideos.count { it.isFavorite } }
    val watchedCount = watchHistory.size
    val totalWatchedMs = remember(watchHistory) {
        watchHistory.sumOf { it.lastPositionMs.coerceAtLeast(0L) }
    }
    val watchedHours = totalWatchedMs / (1000.0 * 60.0 * 60.0)
    val totalWatchLabel = remember(totalWatchedMs) {
        val totalMins = (totalWatchedMs / 60_000L).toInt()
        when {
            totalMins >= 60 -> "${totalMins / 60}h ${totalMins % 60}m"
            totalMins > 0 -> "${totalMins}m"
            else -> "Ready!"
        }
    }

    val (rankTitle, rankEmoji) = remember(watchedCount, watchedHours, localVideos.size) {
        when {
            watchedCount >= 25 || watchedHours >= 10.0 -> "MS Cinema Legend" to "👑"
            watchedCount >= 10 || watchedHours >= 4.0 -> "Golden Cinephile" to "🏆"
            watchedCount >= 4 || localVideos.size >= 15 -> "Night Owl Director" to "🎬"
            else -> "Rising Movie Buff" to "🍿"
        }
    }

    var isSpinning by remember { mutableStateOf(false) }
    var spinningTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isSpinning) {
        if (isSpinning && localVideos.isNotEmpty()) {
            val pool = localVideos.shuffled()
            repeat(10) { idx ->
                spinningTitle = pool[idx % pool.size].title
                delay(95L)
            }
            val winner = pool.random()
            spinningTitle = winner.title
            delay(320L)
            isSpinning = false
            onDismiss()
            onPlayLuckyVideo(winner)
        } else {
            isSpinning = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF131126),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 22.dp)
                .border(
                    1.5.dp,
                    Brush.linearGradient(listOf(NeonViolet, CyberCyan, ElectricPurple)),
                    RoundedCornerShape(26.dp)
                )
                .testTag("ms_cinema_club_gift_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = Color(0xFFFBBF24))
                        Text("MS Cinema Club Gift", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                // Glowing Cinema Rank Badge
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF3B1A7A), Color(0xFF153462), Color(0xFF1B103A))
                            )
                        )
                        .border(1.dp, CyberCyan.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(rankEmoji, fontSize = 36.sp)
                        Text(
                            text = rankTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "Also unlocked in Player (⋮): 5-Band Pro Cinema Equalizer & Ambient Cinema Glow!",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyberCyan,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // 4 Live Cinema Stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CinemaStatBox("Videos", "${localVideos.size}", Modifier.weight(1f))
                    CinemaStatBox("Watched", "$watchedCount", Modifier.weight(1f))
                    CinemaStatBox("Favorites", "$favoriteCount", Modifier.weight(1f))
                    CinemaStatBox("Watch Time", totalWatchLabel, Modifier.weight(1f))
                }

                if (spinningTitle != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CyberCyan.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "🎲 Picking: $spinningTitle",
                            color = CyberCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Lucky Movie Roulette Button
                Button(
                    onClick = { if (localVideos.isNotEmpty()) isSpinning = true },
                    enabled = localVideos.isNotEmpty() && !isSpinning,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lucky_video_roulette_btn")
                ) {
                    Icon(Icons.Filled.Casino, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSpinning) "Spinning Lucky Roulette..." else "Surprise Me! Play Random Video",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        val cardMsg = buildString {
                            appendLine("$rankEmoji My MS Player Cinema Rank: $rankTitle")
                            appendLine("🎬 Library: ${localVideos.size} videos | Watched: $watchedCount | Favorites: $favoriteCount | Watch Time: $totalWatchLabel")
                            append("Try MS Player – Play Smart, Watch Better!")
                        }
                        onShareCinemaCard(cardMsg)
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share My Cinema Card", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CinemaStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.06f),
        modifier = modifier.border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(value, color = CyberCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
            Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, maxLines = 1)
        }
    }
}
