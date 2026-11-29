package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.admin.AdminAuthResult
import com.example.admin.AdminFileCategory
import com.example.admin.AdminPasswordLength
import com.example.admin.AdminSecurityState
import com.example.admin.AdminSessionTimeout
import com.example.admin.AdminSharedFileItem
import com.example.notice.ApkUpdateDownloadState
import com.example.notice.AppNoticeManager
import com.example.notice.AppNoticeState
import com.example.notice.NoticeApkUpdateDownloader
import com.example.notice.NoticeRepeatMode
import com.example.notice.NoticeType
import com.example.notice.RemoteAppNotice
import com.example.share.AppShareState
import com.example.ui.components.AppNoticeDialog
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.update.delta.OwnerUpdateControlState
import com.example.update.delta.ReleaseValidationReport
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdatePublishStatus

enum class AdminDashboardTab(val label: String, val icon: ImageVector) {
    NOTICE("Notices", Icons.Filled.Campaign),
    UPDATE("Updates", Icons.Filled.SystemUpdate),
    FILE_SHARE("File Share", Icons.Filled.FolderShared),
    SECURITY("Security", Icons.Filled.Security)
}

/**
 * Hidden, Owner-Controlled MS Player Admin Dashboard.
 *
 * Premium Dark Theme (Neon Violet + Cyber Cyan) with 4 clean sections:
 * A. Notice Management
 * B. Update Management
 * C. Admin-File Share
 * D. Security Settings
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminDashboardScreen(
    initialTab: AdminDashboardTab = AdminDashboardTab.NOTICE,
    securityState: AdminSecurityState,
    noticeState: AppNoticeState,
    apkDownloadState: ApkUpdateDownloadState,
    sharedFiles: List<AdminSharedFileItem>,
    pickedFileName: String?,
    pickedFileUri: String?,
    onClearPickedFile: () -> Unit,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onTouchSession: () -> Unit,
    onToggleNoticeTestMode: (Boolean) -> Unit,
    onResetNoticeHistory: () -> Unit,
    onSaveNoticeDraft: (RemoteAppNotice) -> Result<RemoteAppNotice>,
    onToggleDraftEnabled: (String) -> Unit,
    onDeleteDraft: (String) -> Unit,
    onCopyNoticeJson: (RemoteAppNotice) -> Unit,
    onExportNoticeJson: (RemoteAppNotice) -> Unit,
    onOpenGoogleDrive: () -> Unit,
    onRefreshLiveNotice: () -> Unit,
    onStartApkUpdateDownload: (noticeId: String, url: String, versionName: String?, versionCode: Int?) -> Unit,
    onCancelApkUpdateDownload: () -> Unit,
    onRetryApkUpdateDownload: () -> Unit,
    onInstallApkUpdate: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onPickAdminFile: () -> Unit,
    onSaveAdminFileItem: (AdminSharedFileItem) -> Result<AdminSharedFileItem>,
    onDeleteAdminFileItem: (String) -> Unit,
    onCopyAdminFileLink: (AdminSharedFileItem) -> Unit,
    onShareAdminFileItem: (AdminSharedFileItem) -> Unit,
    onUpdateKeyword: (currentPwd: String, newKeyword: String) -> AdminAuthResult,
    onUpdatePassword: (currentPwd: String, newPwd: String, confirmPwd: String, len: AdminPasswordLength) -> AdminAuthResult,
    onUpdateSessionTimeout: (AdminSessionTimeout) -> Unit,
    ownerUpdateControlState: OwnerUpdateControlState = OwnerUpdateControlState(),
    onValidateAdminUpdateRelease: (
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
    ) -> ReleaseValidationReport = { _, _, _, _, _, _, _, _, _, _, _ ->
        ReleaseValidationReport(isValid = false, effectiveDeliveryMethod = com.example.update.delta.UpdateDeliveryMethod.FULL_APK_ONLY)
    },
    onBuildAndSaveOwnerUpdateRelease: (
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
    ) -> Result<Pair<SmartUpdateManifest, RemoteAppNotice>> = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ ->
        Result.failure(IllegalStateException("Not configured"))
    },
    onSetOwnerUpdatePublishStatus: (UpdatePublishStatus) -> Unit = {},
    onImportOwnerPatchHistoryJson: (String) -> Result<Int> = { Result.failure(IllegalStateException("Not configured")) },
    onDownloadFullApkFallback: () -> Unit = {},
    appShareState: AppShareState = AppShareState(),
    onSaveAppShareLink: (String) -> Unit = {},
    onClearAppShareLink: () -> Unit = {}
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var previewNotice by remember { mutableStateOf<RemoteAppNotice?>(null) }

    LaunchedEffect(securityState.isAuthenticated) {
        if (!securityState.isAuthenticated) {
            onBack()
        }
    }

    BackHandler {
        onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A14))
            .testTag("admin_dashboard_screen")
    ) {
        // Top Header Bar
        Surface(
            color = Color(0xFF121024),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_dashboard_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeonViolet.copy(alpha = 0.25f))
                            .border(1.dp, CyberCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MS Player Admin",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Owner Control • ${securityState.sessionTimeout.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberCyan
                        )
                    }
                    IconButton(
                        onClick = {
                            onLogout()
                            onBack()
                        },
                        modifier = Modifier.testTag("admin_dashboard_logout_icon")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout", tint = AlertCrimson)
                    }
                }

                // 4 Section Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AdminDashboardTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onTouchSession()
                                activeTab = tab
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (selected) CyberCyan else Color.White.copy(alpha = 0.7f)
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                                selectedLabelColor = CyberCyan,
                                labelColor = Color.White.copy(alpha = 0.8f)
                            ),
                            modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                HorizontalDivider(color = NeonViolet.copy(alpha = 0.3f))
            }
        }

        // Scrollable Active Section Content
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                when (activeTab) {
                    AdminDashboardTab.NOTICE -> {
                        AdminNoticeManagementSection(
                            testModeEnabled = noticeState.testModeEnabled,
                            drafts = noticeState.drafts,
                            latestRemoteNotice = noticeState.latestRemoteNotice,
                            onToggleTestMode = {
                                onTouchSession()
                                onToggleNoticeTestMode(it)
                            },
                            onResetNoticeHistory = {
                                onTouchSession()
                                onResetNoticeHistory()
                            },
                            onSaveDraft = {
                                onTouchSession()
                                onSaveNoticeDraft(it)
                            },
                            onToggleDraftEnabled = {
                                onTouchSession()
                                onToggleDraftEnabled(it)
                            },
                            onDeleteDraft = {
                                onTouchSession()
                                onDeleteDraft(it)
                            },
                            onPreviewNotice = {
                                onTouchSession()
                                previewNotice = it
                            },
                            onCopyNoticeJson = {
                                onTouchSession()
                                onCopyNoticeJson(it)
                            },
                            onExportNoticeJson = {
                                onTouchSession()
                                onExportNoticeJson(it)
                            },
                            onOpenGoogleDrive = {
                                onTouchSession()
                                onOpenGoogleDrive()
                            },
                            onRefreshLiveNotice = {
                                onTouchSession()
                                onRefreshLiveNotice()
                            }
                        )
                    }

                    AdminDashboardTab.UPDATE -> {
                        AdminSmartUpdateSection(
                            ownerState = ownerUpdateControlState,
                            onValidateRelease = { tvName, tvCode, fullUrl, fullSha, fullSize, certSha, fromCode, baseSha, pUrl, pSha, pSize ->
                                onTouchSession()
                                onValidateAdminUpdateRelease(tvName, tvCode, fullUrl, fullSha, fullSize, certSha, fromCode, baseSha, pUrl, pSha, pSize)
                            },
                            onBuildAndSaveRelease = { tvName, tvCode, fullUrl, fullSha, fullSize, certSha, fromCode, fromName, baseSha, pUrl, pSha, pSize, notes, pubStatus ->
                                onTouchSession()
                                onBuildAndSaveOwnerUpdateRelease(tvName, tvCode, fullUrl, fullSha, fullSize, certSha, fromCode, fromName, baseSha, pUrl, pSha, pSize, notes, pubStatus)
                            },
                            onSetPublishStatus = { status ->
                                onTouchSession()
                                onSetOwnerUpdatePublishStatus(status)
                            },
                            onImportPatchHistoryJson = { raw ->
                                onTouchSession()
                                onImportOwnerPatchHistoryJson(raw)
                            },
                            onCopyNoticeJson = {
                                onTouchSession()
                                onCopyNoticeJson(it)
                            },
                            onPreviewUpdateNotice = {
                                onTouchSession()
                                previewNotice = it
                            },
                            onOpenGoogleDrive = {
                                onTouchSession()
                                onOpenGoogleDrive()
                            }
                        )
                    }

                    AdminDashboardTab.FILE_SHARE -> {
                        AdminFileShareSection(
                            items = sharedFiles,
                            pickedFileName = pickedFileName,
                            pickedFileUri = pickedFileUri,
                            onClearPickedFile = onClearPickedFile,
                            onPickFile = {
                                onTouchSession()
                                onPickAdminFile()
                            },
                            onSaveItem = {
                                onTouchSession()
                                onSaveAdminFileItem(it)
                            },
                            onDeleteItem = {
                                onTouchSession()
                                onDeleteAdminFileItem(it)
                            },
                            onCopyLink = {
                                onTouchSession()
                                onCopyAdminFileLink(it)
                            },
                            onShareItem = {
                                onTouchSession()
                                onShareAdminFileItem(it)
                            },
                            appShareState = appShareState,
                            onSaveAppShareLink = { link ->
                                onTouchSession()
                                onSaveAppShareLink(link)
                            },
                            onClearAppShareLink = {
                                onTouchSession()
                                onClearAppShareLink()
                            }
                        )
                    }

                    AdminDashboardTab.SECURITY -> {
                        AdminSecuritySettingsSection(
                            securityState = securityState,
                            onUpdateKeyword = { cur, kw ->
                                onTouchSession()
                                onUpdateKeyword(cur, kw)
                            },
                            onUpdatePassword = { cur, np, cp, len ->
                                onTouchSession()
                                onUpdatePassword(cur, np, cp, len)
                            },
                            onUpdateSessionTimeout = { timeout ->
                                onTouchSession()
                                onUpdateSessionTimeout(timeout)
                            },
                            onLogout = {
                                onLogout()
                                onBack()
                            }
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    // Live Preview of Notice / Update Dialog (safe — never touches live dismissal tracking)
    val activePreview = previewNotice
    if (activePreview != null) {
        AppNoticeDialog(
            notice = activePreview,
            apkDownloadState = apkDownloadState,
            isPreviewMode = true,
            onTemporaryDismiss = { previewNotice = null },
            onAcknowledge = { previewNotice = null },
            onStartApkDownload = {
                val url = activePreview.downloadUrl.orEmpty()
                if (url.isNotBlank()) {
                    onStartApkUpdateDownload(
                        activePreview.noticeId,
                        url,
                        activePreview.latestVersion,
                        activePreview.versionCode
                    )
                }
            },
            onCancelApkDownload = onCancelApkUpdateDownload,
            onRetryApkDownload = onRetryApkUpdateDownload,
            onDownloadFullApkFallback = onDownloadFullApkFallback,
            onInstallApk = onInstallApkUpdate,
            onOpenInstallPermissionSettings = onOpenInstallPermissionSettings
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminFileShareSection(
    items: List<AdminSharedFileItem>,
    pickedFileName: String?,
    pickedFileUri: String?,
    onClearPickedFile: () -> Unit,
    onPickFile: () -> Unit,
    onSaveItem: (AdminSharedFileItem) -> Result<AdminSharedFileItem>,
    onDeleteItem: (String) -> Unit,
    onCopyLink: (AdminSharedFileItem) -> Unit,
    onShareItem: (AdminSharedFileItem) -> Unit,
    appShareState: AppShareState,
    onSaveAppShareLink: (String) -> Unit,
    onClearAppShareLink: () -> Unit
) {
    var appShareLinkDraft by remember(appShareState.shareLink) { mutableStateOf(appShareState.shareLink) }
    var fileName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AdminFileCategory.NOTICE_JSON) }
    var shareLink by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(pickedFileName, pickedFileUri) {
        if (!pickedFileName.isNullOrBlank()) {
            fileName = pickedFileName
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AdminSectionCard(title = "Public App Share Link (Admin-Only)") {
            Text(
                text = if (appShareState.hasPublicShareLink) {
                    "Public Share Link is active. Users see 'Share Download Link' in Share App. Clear the link if you only want users to share MS-Player.apk offline."
                } else {
                    "No public Share Link saved. Users can share MS-Player.apk directly or via Wi-Fi QR without seeing any link option."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            OutlinedTextField(
                value = appShareLinkDraft,
                onValueChange = { appShareLinkDraft = it },
                label = { Text("Public MS-Player.apk Share Link (https://...)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_public_app_share_link_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onSaveAppShareLink(appShareLinkDraft) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_public_app_share_save_btn")
                ) {
                    Text("Save Share Link", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
                OutlinedButton(
                    onClick = {
                        appShareLinkDraft = ""
                        onClearAppShareLink()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_public_app_share_clear_btn")
                ) {
                    Text("Clear", color = AlertCrimson, fontWeight = FontWeight.Bold)
                }
            }
        }

        AdminSectionCard(title = "Admin-File Share Manager") {
            OutlinedButton(
                onClick = onPickFile,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_file_pick_btn")
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (!pickedFileName.isNullOrBlank()) "Selected: $pickedFileName" else "Select Local File (JSON, APK, or Any File)",
                    color = CyberCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text("File Name (e.g. notice.json / MS-Player-v2.8.apk)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_file_name_input")
            )

            Text("Category", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminFileCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_file_cat_${cat.name.lowercase()}")
                    )
                }
            }

            OutlinedTextField(
                value = shareLink,
                onValueChange = { shareLink = it },
                label = { Text("Custom Share Link (https://...)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_file_link_input")
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Optional Notes") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (!feedback.isNullOrBlank()) {
                Text(
                    text = feedback!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) AlertCrimson else SyncEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Button(
                onClick = {
                    val item = AdminSharedFileItem(
                        fileName = fileName,
                        category = category,
                        shareLink = shareLink,
                        localUri = pickedFileUri,
                        notes = notes
                    )
                    onSaveItem(item).onSuccess {
                        fileName = ""
                        shareLink = ""
                        notes = ""
                        onClearPickedFile()
                        feedback = "Saved '${it.fileName}' to Admin-File Share."
                        isError = false
                    }.onFailure { err ->
                        feedback = err.message
                        isError = true
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_file_save_btn")
            ) {
                Text("Save Admin File Entry", fontWeight = FontWeight.Bold)
            }
        }

        AdminSectionCard(title = "Saved Admin Share Files (${items.size})") {
            if (items.isEmpty()) {
                Text(
                    text = "No admin files saved yet. Add Notice JSON, APK Update, or General File links above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f)
                )
            } else {
                items.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.fileName, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(
                                        text = item.category.label,
                                        fontSize = 11.sp,
                                        color = CyberCyan,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Row {
                                    if (item.shareLink.isNotBlank()) {
                                        IconButton(onClick = { onCopyLink(item) }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy link", tint = SyncEmerald)
                                        }
                                    }
                                    IconButton(onClick = { onShareItem(item) }) {
                                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = CyberCyan)
                                    }
                                    IconButton(onClick = { onDeleteItem(item.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = AlertCrimson)
                                    }
                                }
                            }
                            if (item.shareLink.isNotBlank()) {
                                Text(
                                    text = item.shareLink,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminSecuritySettingsSection(
    securityState: AdminSecurityState,
    onUpdateKeyword: (currentPwd: String, newKeyword: String) -> AdminAuthResult,
    onUpdatePassword: (currentPwd: String, newPwd: String, confirmPwd: String, len: AdminPasswordLength) -> AdminAuthResult,
    onUpdateSessionTimeout: (AdminSessionTimeout) -> Unit,
    onLogout: () -> Unit
) {
    var showSecrets by remember { mutableStateOf(false) }

    // Keyword change state
    var kwCurrentPassword by remember { mutableStateOf("") }
    var newKeywordInput by remember { mutableStateOf("") }
    var kwFeedback by remember { mutableStateOf<String?>(null) }
    var kwIsError by remember { mutableStateOf(false) }

    // Password change state
    var pwdCurrentInput by remember { mutableStateOf("") }
    var selectedNewLength by remember(securityState.passwordLength) {
        mutableStateOf(securityState.passwordLength)
    }
    var newPasswordInput by remember { mutableStateOf("") }
    var confirmNewPasswordInput by remember { mutableStateOf("") }
    var pwdFeedback by remember { mutableStateOf<String?>(null) }
    var pwdIsError by remember { mutableStateOf(false) }

    val visualTransform = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Show/Hide Password Toggle + Session Timeout + Logout
        AdminSectionCard(title = "Session & Visibility Controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show / Hide Passwords", style = MaterialTheme.typography.titleSmall, color = Color.White)
                IconButton(
                    onClick = { showSecrets = !showSecrets },
                    modifier = Modifier.testTag("admin_security_toggle_visibility")
                ) {
                    Icon(
                        imageVector = if (showSecrets) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (showSecrets) "Hide" else "Show",
                        tint = CyberCyan
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            Text("Session Timeout", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AdminSessionTimeout.entries.forEach { timeout ->
                    FilterChip(
                        selected = securityState.sessionTimeout == timeout,
                        onClick = { onUpdateSessionTimeout(timeout) },
                        label = { Text(timeout.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_timeout_${timeout.name.lowercase()}")
                    )
                }
            }

            Button(
                onClick = onLogout,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_security_logout_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Logout Admin Session", fontWeight = FontWeight.Bold)
            }
        }

        // Change Hidden Search Trigger Keyword
        AdminSectionCard(title = "Change Admin Search Keyword") {
            Text(
                text = if (securityState.hasCustomKeyword) {
                    "Custom secret keyword is active (stored as salted PBKDF2 hash). Type your new secret keyword below to change what opens Admin Dashboard from Search."
                } else {
                    "Set your own secret search trigger keyword (stored as salted PBKDF2 hash). After saving, only your new keyword will open Admin Login."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.76f)
            )
            OutlinedTextField(
                value = kwCurrentPassword,
                onValueChange = { kwCurrentPassword = it.filter { c -> c.isLetterOrDigit() && c.code < 128 } },
                label = { Text("Current Admin Password") },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = CyberCyan) },
                visualTransformation = visualTransform,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_kw_current_pwd_input")
            )
            OutlinedTextField(
                value = newKeywordInput,
                onValueChange = { newKeywordInput = it },
                label = { Text("New Secret Search Keyword (min 4 chars)") },
                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, tint = NeonViolet) },
                visualTransformation = visualTransform,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_kw_new_input")
            )
            if (!kwFeedback.isNullOrBlank()) {
                Text(
                    text = kwFeedback!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (kwIsError) AlertCrimson else SyncEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Button(
                onClick = {
                    when (val res = onUpdateKeyword(kwCurrentPassword, newKeywordInput)) {
                        is AdminAuthResult.Success -> {
                            kwCurrentPassword = ""
                            newKeywordInput = ""
                            kwFeedback = "Admin Search Keyword updated securely!"
                            kwIsError = false
                        }
                        is AdminAuthResult.Error -> {
                            kwFeedback = res.message
                            kwIsError = true
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_kw_save_btn")
            ) {
                Text("Save Search Keyword", fontWeight = FontWeight.Bold)
            }
        }

        // Change Admin Password & Length (4, 6, 8)
        AdminSectionCard(title = "Change Admin Password & Length") {
            Text("Password Length", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminPasswordLength.entries.forEach { lenOpt ->
                    FilterChip(
                        selected = selectedNewLength == lenOpt,
                        onClick = {
                            selectedNewLength = lenOpt
                            newPasswordInput = newPasswordInput.take(lenOpt.length)
                            confirmNewPasswordInput = confirmNewPasswordInput.take(lenOpt.length)
                        },
                        label = { Text(lenOpt.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_sec_len_${lenOpt.length}")
                    )
                }
            }

            OutlinedTextField(
                value = pwdCurrentInput,
                onValueChange = { pwdCurrentInput = it.filter { c -> c.isLetterOrDigit() && c.code < 128 } },
                label = { Text("Current Admin Password") },
                visualTransformation = visualTransform,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_pwd_current_input")
            )
            OutlinedTextField(
                value = newPasswordInput,
                onValueChange = {
                    newPasswordInput = it.filter { c -> c.isLetterOrDigit() && c.code < 128 }
                        .take(selectedNewLength.length)
                },
                label = { Text("New Password (${selectedNewLength.length} chars, Letters + Numbers)") },
                visualTransformation = visualTransform,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_pwd_new_input")
            )
            OutlinedTextField(
                value = confirmNewPasswordInput,
                onValueChange = {
                    confirmNewPasswordInput = it.filter { c -> c.isLetterOrDigit() && c.code < 128 }
                        .take(selectedNewLength.length)
                },
                label = { Text("Confirm New Password") },
                visualTransformation = visualTransform,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_pwd_confirm_input")
            )

            if (!pwdFeedback.isNullOrBlank()) {
                Text(
                    text = pwdFeedback!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (pwdIsError) AlertCrimson else SyncEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Button(
                onClick = {
                    when (val res = onUpdatePassword(pwdCurrentInput, newPasswordInput, confirmNewPasswordInput, selectedNewLength)) {
                        is AdminAuthResult.Success -> {
                            pwdCurrentInput = ""
                            newPasswordInput = ""
                            confirmNewPasswordInput = ""
                            pwdFeedback = "Admin Password updated (${selectedNewLength.label})!"
                            pwdIsError = false
                        }
                        is AdminAuthResult.Error -> {
                            pwdFeedback = res.message
                            pwdIsError = true
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_pwd_save_btn")
            ) {
                Text("Update Admin Password", fontWeight = FontWeight.Bold)
            }
        }
    }
}
