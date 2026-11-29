package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.notice.RemoteAppNotice
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.update.delta.ApkBinaryInspector
import com.example.update.delta.BsDiffEngine
import com.example.update.delta.OwnerUpdateControlState
import com.example.update.delta.ReleaseValidationReport
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdateDeliveryMethod
import com.example.update.delta.UpdatePublishStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val StatusAmber = Color(0xFFFFB74D)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminSmartUpdateSection(
    ownerState: OwnerUpdateControlState,
    onValidateRelease: (
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long
    ) -> ReleaseValidationReport,
    onBuildAndSaveRelease: (
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        fromVersionName: String,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long,
        releaseNotes: String,
        publishStatus: UpdatePublishStatus
    ) -> Result<Pair<SmartUpdateManifest, RemoteAppNotice>>,
    onSetPublishStatus: (UpdatePublishStatus) -> Unit,
    onImportPatchHistoryJson: (String) -> Result<Int>,
    onCopyNoticeJson: (RemoteAppNotice) -> Unit,
    onPreviewUpdateNotice: (RemoteAppNotice) -> Unit,
    onOpenGoogleDrive: () -> Unit
) {
    val context = LocalContext.current
    var installedCertSha256 by remember { mutableStateOf("") }
    var installedApkSha256 by remember { mutableStateOf("") }
    var installedApkSizeBytes by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            installedCertSha256 = ApkBinaryInspector.getInstalledSigningCertSha256(context).orEmpty()
            val apkFile = ApkBinaryInspector.getInstalledApkFile(context)
            if (apkFile != null) {
                installedApkSizeBytes = apkFile.length()
                installedApkSha256 = runCatching { BsDiffEngine.sha256File(apkFile) }.getOrDefault("")
            }
        }
    }

    val savedManifest = ownerState.activeManifest
    val firstPatch = savedManifest?.patches?.firstOrNull()

    var targetVersionName by remember(savedManifest?.targetVersionName) {
        mutableStateOf(savedManifest?.targetVersionName ?: BuildConfig.VERSION_NAME)
    }
    var targetVersionCodeText by remember(savedManifest?.targetVersionCode) {
        mutableStateOf((savedManifest?.targetVersionCode ?: (BuildConfig.VERSION_CODE + 1)).toString())
    }
    var fullApkUrl by remember(savedManifest?.fullApkUrl) {
        mutableStateOf(savedManifest?.fullApkUrl.orEmpty())
    }
    var fullApkSha256 by remember(savedManifest?.fullApkSha256) {
        mutableStateOf(savedManifest?.fullApkSha256.orEmpty())
    }
    var fullApkSizeMbText by remember(savedManifest?.fullApkSizeBytes) {
        mutableStateOf(
            savedManifest?.fullApkSizeBytes?.takeIf { it > 0L }?.let {
                String.format(Locale.US, "%.2f", it / (1024.0 * 1024.0))
            } ?: ""
        )
    }
    var signingCertSha256 by remember(savedManifest?.signingCertSha256) {
        mutableStateOf(savedManifest?.signingCertSha256.orEmpty())
    }

    var fromVersionCodeText by remember(firstPatch?.fromVersionCode) {
        mutableStateOf(firstPatch?.fromVersionCode?.toString() ?: BuildConfig.VERSION_CODE.toString())
    }
    var fromVersionName by remember(firstPatch?.fromVersionName) {
        mutableStateOf(firstPatch?.fromVersionName?.ifBlank { BuildConfig.VERSION_NAME } ?: BuildConfig.VERSION_NAME)
    }
    var baseApkSha256 by remember(firstPatch?.baseApkSha256) {
        mutableStateOf(firstPatch?.baseApkSha256.orEmpty())
    }
    var patchUrl by remember(firstPatch?.patchUrl) {
        mutableStateOf(firstPatch?.patchUrl.orEmpty())
    }
    var patchSha256 by remember(firstPatch?.patchSha256) {
        mutableStateOf(firstPatch?.patchSha256.orEmpty())
    }
    var patchSizeMbText by remember(firstPatch?.patchSizeBytes) {
        mutableStateOf(
            firstPatch?.patchSizeBytes?.takeIf { it > 0L }?.let {
                String.format(Locale.US, "%.2f", it / (1024.0 * 1024.0))
            } ?: ""
        )
    }
    var releaseNotes by remember(savedManifest?.releaseNotes) {
        mutableStateOf(
            savedManifest?.releaseNotes?.ifBlank {
                "Smart Delta Update with automatic integrity checks and Full APK fallback."
            } ?: "Smart Delta Update with automatic integrity checks and Full APK fallback."
        )
    }

    var validationReport by remember { mutableStateOf(ownerState.lastValidationReport) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }

    fun mbTextToBytes(raw: String): Long {
        val mb = raw.trim().toDoubleOrNull() ?: return 0L
        return if (mb > 0.0) (mb * 1024.0 * 1024.0).toLong() else 0L
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Current Build & Signing Identity
        AdminSectionCard(title = "Installed Build & Signing Identity") {
            Text(
                text = "Package ID: ${BuildConfig.APPLICATION_ID}\n" +
                    "Version: ${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})\n" +
                    if (installedApkSizeBytes > 0L) "Installed APK Size: ${formatBytesShort(installedApkSizeBytes)}" else "",
                fontFamily = MonoFontFamily,
                fontSize = 11.5.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
            if (installedCertSha256.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Signing Cert SHA-256", fontSize = 10.5.sp, color = CyberCyan, fontWeight = FontWeight.Bold)
                            Text(
                                text = installedCertSha256,
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { copyText("Signing Cert SHA-256", installedCertSha256) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Cert SHA-256", tint = CyberCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (installedApkSha256.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { copyText("Installed APK SHA-256", installedApkSha256) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy APK SHA-256", color = SyncEmerald, fontSize = 11.5.sp)
                    }
                    if (installedCertSha256.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                signingCertSha256 = installedCertSha256
                                if (baseApkSha256.isBlank()) baseApkSha256 = installedApkSha256
                                Toast.makeText(context, "Filled current cert & base SHA-256", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Use Current Cert", color = CyberCyan, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }

        // 2. Owner Release Status Controls (Publish / Pause / Resume / Disable)
        val statusColor = when (ownerState.activePublishStatus) {
            UpdatePublishStatus.PUBLISHED -> SyncEmerald
            UpdatePublishStatus.PAUSED -> StatusAmber
            UpdatePublishStatus.DISABLED -> AlertCrimson
        }
        AdminSectionCard(title = "Owner Update Lifecycle Control") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Current Update State",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                    Text(
                        text = ownerState.activePublishStatus.displayLabel.uppercase(Locale.US),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = statusColor,
                        modifier = Modifier.testTag("owner_publish_status_label")
                    )
                }
                if (savedManifest != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "v${savedManifest.targetVersionName} (#${savedManifest.targetVersionCode})",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onSetPublishStatus(UpdatePublishStatus.PUBLISHED) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ownerState.activePublishStatus == UpdatePublishStatus.PUBLISHED) SyncEmerald else SyncEmerald.copy(alpha = 0.22f),
                        contentColor = if (ownerState.activePublishStatus == UpdatePublishStatus.PUBLISHED) Color.Black else SyncEmerald
                    ),
                    modifier = Modifier.testTag("owner_btn_publish")
                ) {
                    Icon(
                        imageVector = if (ownerState.activePublishStatus == UpdatePublishStatus.PAUSED) Icons.Filled.PlayCircle else Icons.Filled.Publish,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (ownerState.activePublishStatus == UpdatePublishStatus.PAUSED) "Resume" else "Publish",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = { onSetPublishStatus(UpdatePublishStatus.PAUSED) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ownerState.activePublishStatus == UpdatePublishStatus.PAUSED) StatusAmber else StatusAmber.copy(alpha = 0.22f),
                        contentColor = if (ownerState.activePublishStatus == UpdatePublishStatus.PAUSED) Color.Black else StatusAmber
                    ),
                    modifier = Modifier.testTag("owner_btn_pause")
                ) {
                    Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pause", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                Button(
                    onClick = { onSetPublishStatus(UpdatePublishStatus.DISABLED) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ownerState.activePublishStatus == UpdatePublishStatus.DISABLED) AlertCrimson else AlertCrimson.copy(alpha = 0.22f),
                        contentColor = if (ownerState.activePublishStatus == UpdatePublishStatus.DISABLED) Color.White else AlertCrimson
                    ),
                    modifier = Modifier.testTag("owner_btn_disable")
                ) {
                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Disable", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Text(
                text = "Publish/Pause/Resume/Disable updates your saved notice payload. Copy & paste the updated notice.json to Google Drive to apply remotely for all devices.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.68f)
            )
        }

        // 3. Smart Delta Update & Full APK Package Builder
        AdminSectionCard(title = "Smart Delta Update Package Builder") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = targetVersionName,
                    onValueChange = { targetVersionName = it },
                    label = { Text("New Version") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_delta_target_ver_name")
                )
                OutlinedTextField(
                    value = targetVersionCodeText,
                    onValueChange = { targetVersionCodeText = it.filter(Char::isDigit) },
                    label = { Text("New Code") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_delta_target_ver_code")
                )
            }

            OutlinedTextField(
                value = fullApkUrl,
                onValueChange = { fullApkUrl = it },
                label = { Text("Full APK Google Drive / HTTPS URL (Fallback)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_update_url_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fullApkSha256,
                    onValueChange = { fullApkSha256 = it.trim() },
                    label = { Text("Full APK SHA-256") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.7f)
                )
                OutlinedTextField(
                    value = fullApkSizeMbText,
                    onValueChange = { fullApkSizeMbText = it },
                    label = { Text("Full MB") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.9f)
                )
            }

            OutlinedTextField(
                value = signingCertSha256,
                onValueChange = { signingCertSha256 = it.trim() },
                label = { Text("Signing Certificate SHA-256 (optional check)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Text(
                text = "Delta Patch (.mspatch) — Optional, Auto-Fallbacks to Full APK if Larger or Missing",
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fromVersionCodeText,
                    onValueChange = { fromVersionCodeText = it.filter(Char::isDigit) },
                    label = { Text("From Code") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.9f)
                )
                OutlinedTextField(
                    value = fromVersionName,
                    onValueChange = { fromVersionName = it },
                    label = { Text("From Version") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.1f)
                )
            }

            OutlinedTextField(
                value = patchUrl,
                onValueChange = { patchUrl = it },
                label = { Text("Delta Patch URL (.mspatch on Google Drive)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_delta_patch_url_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = patchSha256,
                    onValueChange = { patchSha256 = it.trim() },
                    label = { Text("Patch SHA-256") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.7f)
                )
                OutlinedTextField(
                    value = patchSizeMbText,
                    onValueChange = { patchSizeMbText = it },
                    label = { Text("Patch MB") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.9f)
                )
            }

            OutlinedTextField(
                value = baseApkSha256,
                onValueChange = { baseApkSha256 = it.trim() },
                label = { Text("Expected Base APK SHA-256 (verifies exact old APK)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = releaseNotes,
                onValueChange = { releaseNotes = it },
                label = { Text("Release Notes / Update Message") },
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Validation Report Box
            val report = validationReport
            if (report != null) {
                val reportColor = if (report.isValid) SyncEmerald else AlertCrimson
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = reportColor.copy(alpha = 0.13f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, reportColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = if (report.isValid) Icons.Filled.Verified else Icons.Filled.Warning,
                                contentDescription = null,
                                tint = reportColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (report.isValid) "Package Verified (${report.effectiveDeliveryMethod.displayLabel})" else "Validation Failed",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = reportColor
                            )
                        }
                        if (report.errors.isNotEmpty()) {
                            report.errors.forEach { err ->
                                Text("• $err", style = MaterialTheme.typography.bodySmall, color = AlertCrimson)
                            }
                        } else {
                            Text(report.summary, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f))
                        }
                        report.warnings.forEach { warn ->
                            Text("Warning: $warn", style = MaterialTheme.typography.bodySmall, color = StatusAmber)
                        }
                    }
                }
            }

            if (!feedbackMessage.isNullOrBlank()) {
                Text(
                    text = feedbackMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackIsError) AlertCrimson else SyncEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = {
                    val vCode = targetVersionCodeText.toIntOrNull() ?: 0
                    val rep = onValidateRelease(
                        targetVersionName,
                        vCode,
                        fullApkUrl,
                        fullApkSha256,
                        mbTextToBytes(fullApkSizeMbText),
                        signingCertSha256,
                        fromVersionCodeText.toIntOrNull(),
                        baseApkSha256,
                        patchUrl,
                        patchSha256,
                        mbTextToBytes(patchSizeMbText)
                    )
                    validationReport = rep
                    feedbackMessage = null
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .testTag("admin_validate_package_btn")
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Validate Release & Compatibility", color = CyberCyan, fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val vCode = targetVersionCodeText.toIntOrNull() ?: 0
                        onBuildAndSaveRelease(
                            targetVersionName,
                            vCode,
                            fullApkUrl,
                            fullApkSha256,
                            mbTextToBytes(fullApkSizeMbText),
                            signingCertSha256,
                            fromVersionCodeText.toIntOrNull(),
                            fromVersionName,
                            baseApkSha256,
                            patchUrl,
                            patchSha256,
                            mbTextToBytes(patchSizeMbText),
                            releaseNotes,
                            ownerState.activePublishStatus
                        ).onSuccess { (manifest, notice) ->
                            onCopyNoticeJson(notice)
                            feedbackMessage = "Verified (${manifest.patches.size} delta patch) & copied notice.json! Paste into Google Drive."
                            feedbackIsError = false
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            feedbackIsError = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_update_save_copy_btn")
                ) {
                    Text("Verify & Copy notice.json", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = {
                        val vCode = targetVersionCodeText.toIntOrNull() ?: 0
                        onBuildAndSaveRelease(
                            targetVersionName,
                            vCode,
                            fullApkUrl,
                            fullApkSha256,
                            mbTextToBytes(fullApkSizeMbText),
                            signingCertSha256,
                            fromVersionCodeText.toIntOrNull(),
                            fromVersionName,
                            baseApkSha256,
                            patchUrl,
                            patchSha256,
                            mbTextToBytes(patchSizeMbText),
                            releaseNotes,
                            ownerState.activePublishStatus
                        ).onSuccess { (_, notice) ->
                            feedbackMessage = null
                            onPreviewUpdateNotice(notice)
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            feedbackIsError = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_update_preview_btn")
                ) {
                    Text("Test Download Flow", color = CyberCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            OutlinedButton(
                onClick = onOpenGoogleDrive,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Google Drive notice.json", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }

        // 4. Patch History Card
        AdminSectionCard(title = "Patch History (${ownerState.patchHistory.size})") {
            OutlinedButton(
                onClick = { showImportDialog = true },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.UploadFile, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import patch_history.json from PC / GitHub", color = CyberCyan, fontSize = 12.sp)
            }

            if (ownerState.patchHistory.isEmpty()) {
                Text(
                    text = "No delta patches recorded yet. Run tools/generate_delta_patch.sh on PC or verify a patch release above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )
            } else {
                ownerState.patchHistory.take(15).forEach { patch ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, CyberCyan.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "v${patch.fromVersionCode} -> v${patch.toVersionCode} (${patch.toVersionName})",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = if (patch.verified) "VERIFIED" else patch.deliveryMethod.displayLabel,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (patch.verified) SyncEmerald else StatusAmber
                                )
                            }
                            Text(
                                text = "${patch.patchFileName} • Patch: ${formatBytesShort(patch.patchSizeBytes)} vs Full: ${formatBytesShort(patch.fullApkSizeBytes)} (Saved ${formatBytesShort(patch.savedBytes)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan
                            )
                            if (patch.patchSha256.isNotBlank()) {
                                Text(
                                    text = "Patch SHA-256: ${patch.patchSha256.take(18)}...",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.68f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Update History Card
        AdminSectionCard(title = "Update History (${ownerState.updateHistory.size})") {
            if (ownerState.updateHistory.isEmpty()) {
                Text(
                    text = "No update publish/install actions logged yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f)
                )
            } else {
                ownerState.updateHistory.take(15).forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, NeonViolet.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.History, contentDescription = null, tint = NeonViolet, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "v${entry.versionName} (#${entry.versionCode})",
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        fontSize = 12.5.sp
                                    )
                                }
                                Text(
                                    text = "${entry.publishStatus.displayLabel} • ${entry.deliveryMethod.displayLabel}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CyberCyan
                                )
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(
                                    text = entry.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Computer vs Phone Workflow Clarity
        AdminSectionCard(title = "PC / Build vs Phone Control") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Code, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                Text("Offline Computer / GitHub Actions", fontWeight = FontWeight.Bold, color = CyberCyan, fontSize = 12.5.sp)
            }
            Text(
                text = "Run ./tools/generate_delta_patch.sh <old.apk> <new.apk> <fullApkUrl> <patchUrl> to auto-generate .mspatch, verify reconstruction, and archive release metadata.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            Text("Android Phone (This Dashboard)", fontWeight = FontWeight.Bold, color = SyncEmerald, fontSize = 12.5.sp)
            Text(
                text = "Validate metadata, Publish / Pause / Resume / Disable updates, import Patch History, and copy notice.json to Google Drive.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = Color(0xFF141126),
            title = { Text("Import patch_history.json", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = importJsonInput,
                    onValueChange = { importJsonInput = it },
                    label = { Text("Paste JSON array or object") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportPatchHistoryJson(importJsonInput).onSuccess { count ->
                            Toast.makeText(context, "Imported $count patch record(s).", Toast.LENGTH_SHORT).show()
                            importJsonInput = ""
                            showImportDialog = false
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Invalid JSON", Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black)
                ) {
                    Text("Import", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }
}

private fun formatBytesShort(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
