package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateState

/**
 * Automatic Live Update Prompt Dialog shown to users while MS Player is running
 * whenever a newer version is published on MD Maruf Hasan's live update feed.
 */
@Composable
fun LiveUpdateAvailableDialog(
    updateState: AppUpdateState,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit
) {
    val manifest = updateState.remoteManifest ?: return
    Dialog(
        onDismissRequest = { if (!manifest.forceUpdate) onLater() },
        properties = DialogProperties(
            dismissOnBackPress = !manifest.forceUpdate,
            dismissOnClickOutside = !manifest.forceUpdate,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp)
                .border(
                    1.4.dp,
                    Brush.linearGradient(listOf(SyncEmerald, CyberCyan, NeonViolet)),
                    RoundedCornerShape(24.dp)
                )
                .testTag("live_update_available_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SyncEmerald.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = SyncEmerald,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "New Live Update Available!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v${updateState.currentVersionName}  →  v${manifest.latestVersionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyberCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "What's New",
                            style = MaterialTheme.typography.labelLarge,
                            color = SyncEmerald,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = manifest.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp
                        )
                    }
                }

                Button(
                    onClick = onUpdateNow,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_update_now_btn")
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Update Now (v${manifest.latestVersionName})", color = Color.White, fontWeight = FontWeight.Bold)
                }

                if (!manifest.forceUpdate) {
                    TextButton(
                        onClick = onLater,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_update_later_btn")
                    ) {
                        Text("Later", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Live App Updates & Developer Release Control Dialog (opened from More -> Live App Update).
 * Lets regular users check for live updates AND lets Developer MD Maruf Hasan configure his
 * GitHub Releases or update.json feed URL and copy the JSON template in 1 tap.
 */
@Composable
fun LiveUpdateControlDialog(
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenUpdateDownload: () -> Unit,
    onSaveManifestUrl: (String) -> Unit
) {
    val context = LocalContext.current
    var showDeveloperSetup by remember { mutableStateOf(updateState.manifestUrl.isBlank()) }
    var draftUrl by remember(updateState.manifestUrl) { mutableStateOf(updateState.manifestUrl) }
    val sampleJson = remember(updateState.currentVersionCode) {
        AppUpdateManager.generateSampleUpdateJson(
            nextVersionCode = updateState.currentVersionCode + 1,
            nextVersionName = "2.5"
        )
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
                .heightIn(max = 660.dp)
                .border(1.2.dp, CyberCyan.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                .testTag("live_update_control_dialog")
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
                                .background(SyncEmerald.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = SyncEmerald)
                        }
                        Column {
                            Text("Live App Updates", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Installed: v${updateState.currentVersionName} (Build ${updateState.currentVersionCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("live_update_control_close_x")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Status / Update Banner
                    if (updateState.updateAvailable && updateState.remoteManifest != null) {
                        val remote = updateState.remoteManifest
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SyncEmerald.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SyncEmerald.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Update Ready: v${remote.latestVersionName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SyncEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(remote.releaseNotes, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = onOpenUpdateDownload,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Download & Update Now", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else if (!updateState.errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AlertCrimson.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = updateState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = AlertCrimson,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else if (!updateState.statusMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CyberCyan.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                                Text(updateState.statusMessage, style = MaterialTheme.typography.bodySmall, color = CyberCyan)
                            }
                        }
                    }

                    // Primary Check Now Button
                    Button(
                        onClick = onCheckNow,
                        enabled = !updateState.isChecking,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_live_updates_now_btn")
                    ) {
                        if (updateState.isChecking) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Checking for Live Update...", color = Color.White, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Check for Live Updates", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Developer Release Control Panel (MD Maruf Hasan)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NeonViolet.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Code, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Developer Live Update Control",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                TextButton(onClick = { showDeveloperSetup = !showDeveloperSetup }) {
                                    Text(if (showDeveloperSetup) "Hide" else "Configure", color = CyberCyan)
                                }
                            }

                            AnimatedVisibility(visible = showDeveloperSetup) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Paste your public GitHub repo URL (e.g. https://github.com/username/ms-player) OR a direct update.json link (GitHub Raw / Google Drive / Website). Whenever you publish a newer version, all users running MS Player get a live update popup automatically — and your Share Link updates automatically too!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 18.sp
                                    )

                                    OutlinedTextField(
                                        value = draftUrl,
                                        onValueChange = { draftUrl = it },
                                        singleLine = true,
                                        label = { Text("GitHub Repo or update.json URL") },
                                        placeholder = { Text("https://github.com/user/ms-player") },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("live_update_manifest_input")
                                    )

                                    Button(
                                        onClick = { onSaveManifestUrl(draftUrl) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("save_live_update_feed_btn")
                                    ) {
                                        Text("Save & Test Live Update Feed", color = Color.Black, fontWeight = FontWeight.Bold)
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "update.json Template",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CyberCyan,
                                            fontWeight = FontWeight.Bold
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("update.json", sampleJson))
                                                Toast.makeText(context, "update.json template copied!", Toast.LENGTH_SHORT).show()
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Copy JSON", fontSize = 12.sp)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.Black.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = sampleJson,
                                            fontFamily = MonoFontFamily,
                                            fontSize = 10.5.sp,
                                            color = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
