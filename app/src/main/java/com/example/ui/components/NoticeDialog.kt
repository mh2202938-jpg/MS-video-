package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.notice.ApkUpdateDownloadPhase
import com.example.notice.ApkUpdateDownloadState
import com.example.notice.RemoteAppNotice
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald

/**
 * Advanced Material 3 Notice & In-App APK Update Dialog.
 *
 * Behavior guarantees:
 * - Top-right `X` button and system Back press trigger [onTemporaryDismiss] (NOT acknowledge),
 *   so the notice cleanly repeats per Admin's repeat count & interval rules.
 * - Important / Until-Acknowledged notices provide a dedicated Acknowledge button ([onAcknowledge])
 *   that stops further repeats permanently for this `noticeId`.
 * - Notices with a valid `downloadUrl` display a native in-app Download Update flow with real
 *   progress, Cancel, Retry, Android 8+ install permission guidance, and verified Install Update button.
 */
@Composable
fun AppNoticeDialog(
    notice: RemoteAppNotice,
    apkDownloadState: ApkUpdateDownloadState = ApkUpdateDownloadState(),
    isPreviewMode: Boolean = false,
    onTemporaryDismiss: () -> Unit,
    onAcknowledge: () -> Unit,
    onStartApkDownload: () -> Unit = {},
    onCancelApkDownload: () -> Unit = {},
    onRetryApkDownload: () -> Unit = {},
    onDownloadFullApkFallback: () -> Unit = {},
    onInstallApk: () -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {}
) {
    val visual = noticeVisualForType(notice.type)
    val isThisNoticeDownloading = apkDownloadState.noticeId == notice.noticeId
    val activePhase = if (isThisNoticeDownloading) apkDownloadState.phase else ApkUpdateDownloadPhase.IDLE

    Dialog(
        onDismissRequest = onTemporaryDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(listOf(visual.accent, NeonViolet, CyberCyan)),
                    shape = RoundedCornerShape(24.dp)
                )
                .testTag("app_notice_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header row with icon, badges, title, and explicit X close button
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(visual.accent.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = visual.badgeLabel,
                            tint = visual.accent,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = visual.accent.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (isPreviewMode) "PREVIEW • ${visual.badgeLabel}" else visual.badgeLabel,
                                    color = visual.accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (!notice.latestVersion.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SyncEmerald.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "v${notice.latestVersion}",
                                        color = SyncEmerald,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MonoFontFamily,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!notice.publishedAt.isNullOrBlank()) {
                                Text(
                                    text = notice.publishedAt,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = notice.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = onTemporaryDismiss,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("app_notice_close_x")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close notice",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Scrollable Notice Message
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 230.dp)
                ) {
                    Text(
                        text = notice.message,
                        style = MaterialTheme.typography.bodyLarge,
                        lineHeight = 23.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(14.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }

                // Native In-App APK Update Download Status / Progress Panel (when downloadUrl exists)
                if (notice.hasDownloadUpdate && activePhase != ApkUpdateDownloadPhase.IDLE) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = when (activePhase) {
                                    ApkUpdateDownloadPhase.READY_TO_INSTALL -> SyncEmerald.copy(alpha = 0.7f)
                                    ApkUpdateDownloadPhase.ERROR -> AlertCrimson.copy(alpha = 0.7f)
                                    ApkUpdateDownloadPhase.PERMISSION_REQUIRED -> Color(0xFFF59E0B).copy(alpha = 0.75f)
                                    else -> CyberCyan.copy(alpha = 0.5f)
                                },
                                shape = RoundedCornerShape(14.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (activePhase) {
                                ApkUpdateDownloadPhase.PREPARING,
                                ApkUpdateDownloadPhase.DOWNLOADING,
                                ApkUpdateDownloadPhase.RECONSTRUCTING,
                                ApkUpdateDownloadPhase.VERIFYING -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = CyberCyan.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = apkDownloadState.updateMethodLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = CyberCyan,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (apkDownloadState.downloadedBytes > 0L) {
                                            val sizeLabel = if (apkDownloadState.totalBytes > 0L) {
                                                "${formatFileSize(apkDownloadState.downloadedBytes)} / ${formatFileSize(apkDownloadState.totalBytes)}"
                                            } else {
                                                formatFileSize(apkDownloadState.downloadedBytes)
                                            }
                                            Text(
                                                text = sizeLabel,
                                                fontFamily = MonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = apkDownloadState.statusMessage ?: "Downloading update...",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = CyberCyan,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if ((activePhase == ApkUpdateDownloadPhase.DOWNLOADING ||
                                                activePhase == ApkUpdateDownloadPhase.RECONSTRUCTING) &&
                                            apkDownloadState.progressPercent > 0
                                        ) {
                                            Text(
                                                text = "${apkDownloadState.progressPercent}%",
                                                fontFamily = MonoFontFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    if ((activePhase == ApkUpdateDownloadPhase.DOWNLOADING && apkDownloadState.totalBytes > 0L) ||
                                        activePhase == ApkUpdateDownloadPhase.RECONSTRUCTING
                                    ) {
                                        LinearProgressIndicator(
                                            progress = { (apkDownloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(CircleShape),
                                            color = CyberCyan,
                                            trackColor = Color.White.copy(alpha = 0.14f)
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(CircleShape),
                                            color = CyberCyan,
                                            trackColor = Color.White.copy(alpha = 0.14f)
                                        )
                                    }
                                    if (!apkDownloadState.fallbackReason.isNullOrBlank()) {
                                        Text(
                                            text = apkDownloadState.fallbackReason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFFBBF24)
                                        )
                                    }
                                }

                                ApkUpdateDownloadPhase.READY_TO_INSTALL -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(18.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = apkDownloadState.updateMethodLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = CyberCyan
                                            )
                                            Text(
                                                text = apkDownloadState.statusMessage ?: "Verified MS Player update ready to install.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SyncEmerald,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }

                                ApkUpdateDownloadPhase.PERMISSION_REQUIRED -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Security, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                                        Text(
                                            text = apkDownloadState.statusMessage
                                                ?: "Android requires 'Install unknown apps' permission for MS Player before installing this update.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFFBBF24)
                                        )
                                    }
                                }

                                ApkUpdateDownloadPhase.DELTA_FALLBACK_AVAILABLE -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "Delta Patch Unavailable — Full APK Fallback Ready",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color(0xFFFBBF24),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = apkDownloadState.fallbackReason
                                                ?: apkDownloadState.errorMessage
                                                ?: "Delta patch could not be applied safely. Download the full APK instead.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                ApkUpdateDownloadPhase.ERROR -> {
                                    Text(
                                        text = apkDownloadState.errorMessage ?: "APK download failed.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AlertCrimson,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                ApkUpdateDownloadPhase.CANCELLED -> {
                                    Text(
                                        text = "Update download cancelled.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                ApkUpdateDownloadPhase.IDLE -> Unit
                            }
                        }
                    }
                }

                // Action Buttons Row(s)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (notice.hasDownloadUpdate) {
                        when (activePhase) {
                            ApkUpdateDownloadPhase.PREPARING,
                            ApkUpdateDownloadPhase.DOWNLOADING,
                            ApkUpdateDownloadPhase.RECONSTRUCTING,
                            ApkUpdateDownloadPhase.VERIFYING -> {
                                OutlinedButton(
                                    onClick = onCancelApkDownload,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_cancel_download_btn")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel Download", fontWeight = FontWeight.Bold)
                                }
                            }

                            ApkUpdateDownloadPhase.DELTA_FALLBACK_AVAILABLE -> {
                                Button(
                                    onClick = onDownloadFullApkFallback,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SyncEmerald,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_full_apk_fallback_btn")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Download Full APK (Fallback)", fontWeight = FontWeight.Bold)
                                }
                            }

                            ApkUpdateDownloadPhase.READY_TO_INSTALL -> {
                                Button(
                                    onClick = onInstallApk,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SyncEmerald,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_install_update_btn")
                                ) {
                                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Install Update", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                }
                            }

                            ApkUpdateDownloadPhase.PERMISSION_REQUIRED -> {
                                Button(
                                    onClick = onOpenInstallPermissionSettings,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFF59E0B),
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_install_permission_btn")
                                ) {
                                    Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Allow Install Permission", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onInstallApk,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_install_retry_btn")
                                ) {
                                    Text("Install Update Now", color = CyberCyan, fontWeight = FontWeight.Bold)
                                }
                            }

                            ApkUpdateDownloadPhase.ERROR,
                            ApkUpdateDownloadPhase.CANCELLED -> {
                                Button(
                                    onClick = onRetryApkDownload,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyberCyan,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_retry_download_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry Download", fontWeight = FontWeight.Bold)
                                }
                            }

                            ApkUpdateDownloadPhase.IDLE -> {
                                Button(
                                    onClick = onStartApkDownload,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SyncEmerald,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("app_notice_download_update_btn")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = notice.buttonText.ifBlank { "Download Update" },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (notice.requiresExplicitAcknowledge) {
                            OutlinedButton(
                                onClick = onAcknowledge,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("app_notice_acknowledge_button")
                            ) {
                                Text(
                                    text = notice.acknowledgeButtonText.ifBlank { "Acknowledge" },
                                    color = CyberCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (notice.requiresExplicitAcknowledge) {
                        Button(
                            onClick = onAcknowledge,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = visual.accent,
                                contentColor = if (visual.accent == CyberCyan || visual.accent == SyncEmerald) Color.Black else Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("app_notice_acknowledge_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = notice.acknowledgeButtonText.ifBlank { "Acknowledge" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Button(
                            onClick = onTemporaryDismiss,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = visual.accent,
                                contentColor = if (visual.accent == CyberCyan || visual.accent == SyncEmerald) Color.Black else Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("app_notice_confirm_button")
                        ) {
                            Text(
                                text = notice.buttonText.ifBlank { "OK" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class NoticeVisualStyle(
    val icon: ImageVector,
    val accent: Color,
    val badgeLabel: String
)

private fun noticeVisualForType(rawType: String): NoticeVisualStyle {
    return when (rawType.trim().lowercase()) {
        "warning", "alert", "important", "urgent" -> NoticeVisualStyle(
            icon = Icons.Filled.Warning,
            accent = AlertCrimson,
            badgeLabel = "IMPORTANT"
        )
        "update", "release", "feature", "new" -> NoticeVisualStyle(
            icon = Icons.Filled.NewReleases,
            accent = SyncEmerald,
            badgeLabel = "UPDATE"
        )
        "info", "tip", "guide" -> NoticeVisualStyle(
            icon = Icons.Filled.Info,
            accent = NeonViolet,
            badgeLabel = "INFO"
        )
        else -> NoticeVisualStyle(
            icon = Icons.Filled.Campaign,
            accent = CyberCyan,
            badgeLabel = rawType.trim().uppercase().ifBlank { "NOTICE" }
        )
    }
}
