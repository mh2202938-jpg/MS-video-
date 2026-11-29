package com.example.ui.screens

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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.notice.AppNoticeManager
import com.example.notice.NoticeApkUpdateDownloader
import com.example.notice.NoticeRepeatMode
import com.example.notice.NoticeType
import com.example.notice.RemoteAppNotice
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald

private val REPEAT_COUNT_PRESETS = listOf(1, 2, 3, 5, 10)
private val INTERVAL_PRESETS: List<Pair<String, Long>> = listOf(
    "0m" to 0L,
    "1h" to 60L,
    "6h" to 360L,
    "12h" to 720L,
    "24h" to 1440L,
    "2d" to 2880L,
    "3d" to 4320L
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminNoticeManagementSection(
    testModeEnabled: Boolean,
    drafts: List<RemoteAppNotice>,
    latestRemoteNotice: RemoteAppNotice?,
    onToggleTestMode: (Boolean) -> Unit,
    onResetNoticeHistory: () -> Unit,
    onSaveDraft: (RemoteAppNotice) -> Result<RemoteAppNotice>,
    onToggleDraftEnabled: (String) -> Unit,
    onDeleteDraft: (String) -> Unit,
    onPreviewNotice: (RemoteAppNotice) -> Unit,
    onCopyNoticeJson: (RemoteAppNotice) -> Unit,
    onExportNoticeJson: (RemoteAppNotice) -> Unit,
    onOpenGoogleDrive: () -> Unit,
    onRefreshLiveNotice: () -> Unit
) {
    var noticeId by remember { mutableStateOf("notice_${System.currentTimeMillis() % 10000}") }
    var enabled by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var noticeType by remember { mutableStateOf(NoticeType.ANNOUNCEMENT) }
    var repeatMode by remember { mutableStateOf(NoticeRepeatMode.FIXED) }
    var maxRepeatCount by remember { mutableIntStateOf(3) }
    var intervalMinutes by remember { mutableLongStateOf(24L * 60L) }
    var useCustomInterval by remember { mutableStateOf(false) }
    var customIntervalHoursText by remember { mutableStateOf("4") }
    var buttonText by remember { mutableStateOf("OK") }
    var latestVersion by remember { mutableStateOf("") }
    var versionCodeText by remember { mutableStateOf("") }
    var downloadUrl by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    fun loadIntoForm(n: RemoteAppNotice) {
        noticeId = n.noticeId
        enabled = n.enabled
        title = n.title
        message = n.message
        noticeType = n.resolvedType
        repeatMode = n.repeatMode
        maxRepeatCount = if (n.maxRepeatCount > 0) n.maxRepeatCount else 3
        intervalMinutes = n.repeatIntervalMinutes.coerceAtLeast(0L)
        val matchesPreset = INTERVAL_PRESETS.any { it.second == intervalMinutes }
        useCustomInterval = !matchesPreset
        if (!matchesPreset) {
            val hrs = (intervalMinutes / 60.0)
            customIntervalHoursText = if (intervalMinutes % 60L == 0L) "${intervalMinutes / 60L}" else String.format("%.1f", hrs)
        }
        buttonText = n.buttonText
        latestVersion = n.latestVersion.orEmpty()
        versionCodeText = n.versionCode?.toString().orEmpty()
        downloadUrl = n.downloadUrl.orEmpty()
        feedbackMessage = "Loaded '${n.noticeId}' into editor."
        isErrorFeedback = false
    }

    fun buildCurrentNotice(): Result<RemoteAppNotice> {
        val cleanUrl = downloadUrl.trim()
        if (cleanUrl.isNotEmpty()) {
            val urlErr = NoticeApkUpdateDownloader.validateApkDownloadUrl(cleanUrl)
            if (urlErr != null) return Result.failure(IllegalArgumentException(urlErr))
        }
        val finalIntervalMinutes = if (useCustomInterval) {
            val parsedHours = customIntervalHoursText.trim().toDoubleOrNull()
            if (parsedHours == null || parsedHours < 0.0) {
                return Result.failure(IllegalArgumentException("Enter a valid custom interval in hours (e.g. 0, 0.5, 4, 36)."))
            }
            (parsedHours * 60.0).toLong().coerceAtLeast(0L)
        } else {
            intervalMinutes
        }
        val parsedVCode = versionCodeText.trim().toIntOrNull()
        val candidate = RemoteAppNotice(
            noticeId = noticeId.trim(),
            enabled = enabled,
            title = title.trim(),
            message = message.trim(),
            type = noticeType.wireValue,
            publishedAt = AppNoticeManager.todayIsoDate(),
            buttonText = buttonText.trim().ifEmpty { if (cleanUrl.isNotEmpty()) "Download Update" else "OK" },
            latestVersion = latestVersion.trim().takeIf { it.isNotEmpty() },
            versionCode = parsedVCode,
            downloadUrl = cleanUrl.takeIf { it.isNotEmpty() },
            repeatMode = repeatMode,
            maxRepeatCount = if (repeatMode == NoticeRepeatMode.FIXED) maxRepeatCount else -1,
            repeatIntervalMinutes = finalIntervalMinutes
        )
        if (candidate.noticeId.isEmpty()) return Result.failure(IllegalArgumentException("Notice ID is required."))
        if (candidate.title.isEmpty()) return Result.failure(IllegalArgumentException("Notice Title is required."))
        if (candidate.message.isEmpty()) return Result.failure(IllegalArgumentException("Notice Message is required."))
        return Result.success(candidate)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Notice Test Mode ON/OFF Toggle Card
        AdminSectionCard(title = "Notice Test Mode") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (testModeEnabled) NeonViolet.copy(alpha = 0.28f) else SyncEmerald.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (testModeEnabled) "TEST MODE ON" else "PRODUCTION MODE (OFF)",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MonoFontFamily,
                            color = if (testModeEnabled) CyberCyan else SyncEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = if (testModeEnabled) {
                            "Active: repeatMode = \"unlimited\" notices appear on every app launch & foreground transition, repeatIntervalMinutes = 0 is supported, and legacy seen_notice_ids are bypassed without repeating within the same session."
                        } else {
                            "Off: Standard Repeat Count, Repeat Interval (>=1m), and acknowledgment rules are active."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = testModeEnabled,
                    onCheckedChange = onToggleTestMode,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = CyberCyan
                    ),
                    modifier = Modifier.testTag("admin_notice_test_mode_switch")
                )
            }
            OutlinedButton(
                onClick = {
                    onResetNoticeHistory()
                    feedbackMessage = "Cleared local notice history & legacy seen IDs."
                    isErrorFeedback = false
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("admin_reset_notice_history_btn")
            ) {
                Text("Reset Local Notice History", color = CyberCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Honest Google Drive Publishing Workflow Card
        AdminSectionCard(title = "Google Drive Feed (Viewer-Only Mode)") {
            Text(
                text = "Feed ID: ${AppNoticeManager.DEFAULT_NOTICE_FILE_ID}",
                fontFamily = MonoFontFamily,
                fontSize = 11.5.sp,
                color = CyberCyan
            )
            Text(
                text = "Your Google Drive notice.json is Viewer-only (free, no backend). Generate/copy or export notice.json below, then open Google Drive to replace the file content so all MS Player users receive it.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenGoogleDrive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_open_gdrive_btn")
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyberCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Google Drive", color = CyberCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onRefreshLiveNotice,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("admin_refresh_live_notice_btn")
                ) {
                    Text("Fetch Live", color = Color.White, fontSize = 12.sp)
                }
            }
            if (latestRemoteNotice != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.05f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live on Drive: ${latestRemoteNotice.noticeId} (${if (latestRemoteNotice.enabled) "ON" else "OFF"})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (latestRemoteNotice.enabled) SyncEmerald else AlertCrimson
                            )
                            Text(
                                text = latestRemoteNotice.title,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { loadIntoForm(latestRemoteNotice) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Load", fontSize = 11.sp, color = CyberCyan)
                        }
                    }
                }
            }
        }

        // Notice Composer / Editor
        AdminSectionCard(title = "Create / Edit Notice") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notice Enabled", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SyncEmerald),
                    modifier = Modifier.testTag("admin_notice_enabled_switch")
                )
            }

            OutlinedTextField(
                value = noticeId,
                onValueChange = { noticeId = it },
                label = { Text("Notice ID (new ID = fresh notice for all users)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_notice_id_input")
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Notice Title") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_notice_title_input")
            )

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Notice Message") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_notice_message_input")
            )

            // Notice Type Selector
            Text("Notice Type", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NoticeType.entries.forEach { t ->
                    FilterChip(
                        selected = noticeType == t,
                        onClick = {
                            noticeType = t
                            when (t) {
                                NoticeType.ANNOUNCEMENT -> {
                                    repeatMode = NoticeRepeatMode.FIXED
                                    maxRepeatCount = 3
                                    intervalMinutes = 24L * 60L
                                    useCustomInterval = false
                                    if (buttonText == "Download Update") buttonText = "OK"
                                }
                                NoticeType.IMPORTANT -> {
                                    repeatMode = NoticeRepeatMode.UNTIL_ACKNOWLEDGED
                                }
                                NoticeType.UPDATE -> {
                                    repeatMode = NoticeRepeatMode.FIXED
                                    maxRepeatCount = 5
                                    if (buttonText == "OK" || buttonText.isBlank()) buttonText = "Download Update"
                                    if (versionCodeText.isBlank()) versionCodeText = (BuildConfig.VERSION_CODE + 1).toString()
                                }
                            }
                        },
                        label = { Text(t.displayLabel, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_notice_type_${t.wireValue}")
                    )
                }
            }

            // Repeat Count Control
            Text("Repeat Count", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                REPEAT_COUNT_PRESETS.forEach { count ->
                    val selected = repeatMode == NoticeRepeatMode.FIXED && maxRepeatCount == count
                    FilterChip(
                        selected = selected,
                        onClick = {
                            repeatMode = NoticeRepeatMode.FIXED
                            maxRepeatCount = count
                        },
                        label = { Text("${count}x", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_repeat_count_$count")
                    )
                }
                FilterChip(
                    selected = repeatMode == NoticeRepeatMode.UNLIMITED,
                    onClick = { repeatMode = NoticeRepeatMode.UNLIMITED },
                    label = { Text("Unlimited", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                        selectedLabelColor = CyberCyan
                    ),
                    modifier = Modifier.testTag("admin_repeat_unlimited")
                )
                FilterChip(
                    selected = repeatMode == NoticeRepeatMode.UNTIL_ACKNOWLEDGED,
                    onClick = { repeatMode = NoticeRepeatMode.UNTIL_ACKNOWLEDGED },
                    label = { Text("Until Acknowledged", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AlertCrimson.copy(alpha = 0.35f),
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.testTag("admin_repeat_until_ack")
                )
            }

            // Repeat Interval Control
            Text("Repeat Interval", style = MaterialTheme.typography.labelLarge, color = CyberCyan)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                INTERVAL_PRESETS.forEach { (label, mins) ->
                    val selected = !useCustomInterval && intervalMinutes == mins
                    FilterChip(
                        selected = selected,
                        onClick = {
                            useCustomInterval = false
                            intervalMinutes = mins
                        },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyberCyan.copy(alpha = 0.25f),
                            selectedLabelColor = CyberCyan
                        ),
                        modifier = Modifier.testTag("admin_interval_$label")
                    )
                }
                FilterChip(
                    selected = useCustomInterval,
                    onClick = { useCustomInterval = true },
                    label = { Text("Custom", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyberCyan.copy(alpha = 0.25f),
                        selectedLabelColor = CyberCyan
                    ),
                    modifier = Modifier.testTag("admin_interval_custom")
                )
            }

            if (useCustomInterval) {
                OutlinedTextField(
                    value = customIntervalHoursText,
                    onValueChange = { customIntervalHoursText = it },
                    label = { Text("Custom Interval (Hours, e.g. 0.5, 4, 48)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_custom_interval_input")
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            // Optional APK Update Fields
            Text("Optional APK Download Update Fields", style = MaterialTheme.typography.labelLarge, color = SyncEmerald)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = latestVersion,
                    onValueChange = { latestVersion = it },
                    label = { Text("Latest Version") },
                    placeholder = { Text("e.g. 2.8") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = versionCodeText,
                    onValueChange = { versionCodeText = it.filter(Char::isDigit) },
                    label = { Text("Version Code") },
                    placeholder = { Text("${BuildConfig.VERSION_CODE + 1}") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = downloadUrl,
                onValueChange = { downloadUrl = it },
                label = { Text("APK Download URL (Direct or Google Drive link)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_notice_download_url_input")
            )
            OutlinedTextField(
                value = buttonText,
                onValueChange = { buttonText = it },
                label = { Text("Primary Button Text (e.g. OK / Download Update)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (!feedbackMessage.isNullOrBlank()) {
                Text(
                    text = feedbackMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isErrorFeedback) AlertCrimson else SyncEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Action Buttons: Save Draft, Live Preview, Copy JSON, Export JSON
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        buildCurrentNotice().onSuccess { built ->
                            onSaveDraft(built).onSuccess {
                                feedbackMessage = "Saved '${built.noticeId}' to Admin Notice Drafts."
                                isErrorFeedback = false
                            }.onFailure { err ->
                                feedbackMessage = err.message
                                isErrorFeedback = true
                            }
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            isErrorFeedback = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_save_notice_btn")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Draft", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        buildCurrentNotice().onSuccess { built ->
                            feedbackMessage = null
                            onPreviewNotice(built)
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            isErrorFeedback = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_preview_notice_btn")
                ) {
                    Icon(Icons.Filled.Preview, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Live Preview", color = CyberCyan, fontWeight = FontWeight.Bold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        buildCurrentNotice().onSuccess { built ->
                            onCopyNoticeJson(built)
                            feedbackMessage = "Copied notice.json! Paste it into Google Drive to publish."
                            isErrorFeedback = false
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            isErrorFeedback = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_copy_notice_json_btn")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy JSON", color = SyncEmerald, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }

                OutlinedButton(
                    onClick = {
                        buildCurrentNotice().onSuccess { built ->
                            onExportNoticeJson(built)
                            feedbackMessage = "Choose where to save notice.json, then upload to Google Drive."
                            isErrorFeedback = false
                        }.onFailure { err ->
                            feedbackMessage = err.message
                            isErrorFeedback = true
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("admin_export_notice_json_btn")
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSON", color = CyberCyan, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }
            }
        }

        // Saved Notice Drafts List
        AdminSectionCard(title = "Saved Notice Drafts (${drafts.size})") {
            if (drafts.isEmpty()) {
                Text(
                    text = "No saved drafts yet. Create a notice above and tap Save Draft.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f)
                )
            } else {
                drafts.forEach { draft ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                0.8.dp,
                                if (draft.enabled) CyberCyan.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(14.dp)
                            )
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
                                    Text(
                                        text = draft.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${draft.noticeId} • ${draft.resolvedType.displayLabel} • ${draft.repeatMode.displayLabel}",
                                        fontSize = 11.sp,
                                        fontFamily = MonoFontFamily,
                                        color = CyberCyan
                                    )
                                }
                                Switch(
                                    checked = draft.enabled,
                                    onCheckedChange = { onToggleDraftEnabled(draft.noticeId) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SyncEmerald)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                IconButton(onClick = { loadIntoForm(draft) }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = CyberCyan)
                                }
                                IconButton(onClick = { onPreviewNotice(draft) }) {
                                    Icon(Icons.Filled.Preview, contentDescription = "Preview", tint = NeonViolet)
                                }
                                IconButton(onClick = { onCopyNoticeJson(draft) }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy JSON", tint = SyncEmerald)
                                }
                                IconButton(onClick = { onDeleteDraft(draft.noticeId) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = AlertCrimson)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF141226),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, NeonViolet.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Transparent)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CyberCyan
            )
            content()
        }
    }
}
