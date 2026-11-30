package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.DownloadedVideoEntity
import com.example.data.TransferHistoryEntity
import com.example.data.VideoRecordEntity
import com.example.i18n.LocalAppStrings
import com.example.music.AudioTrack
import com.example.transfer.ActiveTransferSession
import com.example.transfer.DiscoveredMsPeer
import com.example.transfer.DuplicateConflictPrompt
import com.example.transfer.DuplicateFilePolicy
import com.example.transfer.FileTransferStatus
import com.example.transfer.MsFileTransferManager
import com.example.transfer.QrCodeUtils
import com.example.transfer.QrFrameAnalyzer
import com.example.transfer.RadioHardwareStatus
import com.example.transfer.ResumableTransferInfo
import com.example.transfer.TransferDirection
import com.example.transfer.TransferFileProgressItem
import com.example.transfer.TransferItemDescriptor
import com.example.transfer.TransferProtocol
import com.example.transfer.TransferStage
import com.example.transfer.TransferTransport
import com.example.transfer.TransferUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import java.util.Locale
import java.util.concurrent.Executors

/**
 * High-Speed Offline File Transfer Screen — SHAREit-Style MS Player-to-MS Player.
 * Supports multi-file Video + Music/Audio transfers, Select All, QR & Nearby pairing,
 * real MB/s speed, byte-offset Resume, Duplicate Replace/Skip/Rename, background lock
 * survival via TransferForegroundService, and a dedicated Transfer Complete view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileTransferScreen(
    transferState: TransferUiState,
    transferManager: MsFileTransferManager,
    transferHistory: List<TransferHistoryEntity>,
    localVideos: List<VideoRecordEntity>,
    audioTracks: List<AudioTrack>,
    downloadedVideos: List<DownloadedVideoEntity>,
    onBack: (() -> Unit)? = null,
    onOpenGlobalSearch: () -> Unit,
    onClearHistory: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Send, 1 = Receive, 2 = History
    val selectedFiles = remember { mutableStateListOf<TransferItemDescriptor>() }
    var showFilePickerSheet by remember { mutableStateOf(false) }
    var showQrScannerOverlay by remember { mutableStateOf(false) }
    var showManualConnectDialog by remember { mutableStateOf(false) }
    var peerAwaitingToken by remember { mutableStateOf<DiscoveredMsPeer?>(null) }
    var tokenInput by remember { mutableStateOf("") }
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf(TransferProtocol.DEFAULT_TCP_PORT.toString()) }
    var manualToken by remember { mutableStateOf("") }
    var qrErrorMsg by remember { mutableStateOf<String?>(null) }
    var radioStatus by remember { mutableStateOf(transferManager.readRadioHardwareStatus()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                radioStatus = transferManager.readRadioHardwareStatus()
                transferManager.refreshLocalNetworkInfo()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openWifiQuickPanel() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
    }

    fun openHotspotSettings() {
        val tetherIntent = Intent().apply {
            setClassName("com.android.settings", "com.android.settings.TetherSettings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(tetherIntent) }
            .onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
    }

    fun openBluetoothSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    var pendingPostPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val action = pendingPostPermissionAction
        pendingPostPermissionAction = null
        radioStatus = transferManager.readRadioHardwareStatus()
        action?.invoke()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScannerOverlay = true
        } else {
            qrErrorMsg = "Camera permission is needed only to scan the receiver's MS Player QR code."
        }
    }

    fun runWithTransportPermissions(transport: TransferTransport, block: () -> Unit) {
        val needed = buildList {
            when (transport) {
                TransferTransport.WIFI_DIRECT -> {
                    if (!transferManager.hasWifiDirectPermission()) {
                        addAll(transferManager.requiredWifiDirectPermissions())
                    }
                }
                TransferTransport.BLUETOOTH -> {
                    if (!transferManager.hasBluetoothPermission()) {
                        addAll(transferManager.requiredBluetoothPermissions())
                    }
                }
                TransferTransport.LOCAL_WIFI, TransferTransport.HOTSPOT -> Unit
            }
        }
        if (needed.isEmpty()) {
            block()
        } else {
            pendingPostPermissionAction = block
            runCatching { multiPermLauncher.launch(needed.toTypedArray()) }
                .onFailure { block() }
        }
    }

    fun launchQrScanner() {
        qrErrorMsg = null
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            showQrScannerOverlay = true
        } else {
            runCatching { cameraPermLauncher.launch(Manifest.permission.CAMERA) }
        }
    }

    if (showQrScannerOverlay) {
        BackHandler { showQrScannerOverlay = false }
        QrPairingScannerOverlay(
            onClose = { showQrScannerOverlay = false },
            onQrDetected = { rawQr ->
                showQrScannerOverlay = false
                if (selectedFiles.isEmpty()) {
                    qrErrorMsg = "Select at least one video or audio file first, then scan the receiver's QR code."
                } else {
                    val result = transferManager.sendFilesToPairedQr(rawQr, selectedFiles.toList())
                    result.onFailure { err ->
                        qrErrorMsg = err.message ?: "Invalid MS Player QR code."
                    }
                }
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("transfer_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(NeonViolet.copy(alpha = 0.22f))
                            .border(1.dp, MsPrimaryGradient, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = CyberCyan)
                    }
                }
                Column {
                    Text(
                        text = strings.fileTransferTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = strings.fileTransferSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberCyan
                    )
                }
            }

            IconButton(
                onClick = onOpenGlobalSearch,
                modifier = Modifier.testTag("transfer_global_search_btn")
            ) {
                Icon(Icons.Outlined.Search, contentDescription = strings.globalSearchTitle, tint = CyberCyan)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Clean Send / Receive / History Navigation Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(strings.transferSendTab) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("transfer_tab_send")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(strings.transferReceiveTab) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("transfer_tab_receive")
            )
            FilterChip(
                selected = activeTab == 2,
                onClick = { activeTab = 2 },
                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("${strings.transferHistoryTab} (${transferHistory.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("transfer_tab_history")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        val notice = qrErrorMsg ?: transferState.diagnosticNotice
        if (notice != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AlertCrimson.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AlertCrimson.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = AlertCrimson, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(notice, style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            qrErrorMsg = null
                            transferManager.clearDiagnosticNotice()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Dedicated Transfer Complete View or Active Transfer Dashboard
        val session = transferState.activeSession
        if (session.stage == TransferStage.COMPLETED) {
            TransferCompleteDashboard(
                session = session,
                onDone = {
                    transferManager.resetCompletedSession()
                    selectedFiles.clear()
                },
                onOpenHistory = {
                    transferManager.resetCompletedSession()
                    activeTab = 2
                }
            )
            return@Column
        }

        if (session.stage != TransferStage.IDLE) {
            ActiveTransferDashboardCard(
                session = session,
                resumableTransfer = transferState.resumableTransfer,
                onPauseResume = { transferManager.togglePauseResumeTransfer() },
                onCancel = { transferManager.cancelActiveTransfer() },
                onResumeInterrupted = { transferManager.resumeInterruptedTransfer() },
                onDismiss = { transferManager.resetCompletedSession() }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        when (activeTab) {
            0 -> {
                // SEND TAB
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        TransferTutorialCard(isReceiveTab = false)
                    }
                    item {
                        CleanConnectionMethodCard(
                            selectedTransport = transferState.selectedTransport,
                            radioStatus = radioStatus,
                            onSelectTransport = { transferManager.selectTransport(it) },
                            onOpenSettingsForTransport = { transport ->
                                when (transport) {
                                    TransferTransport.HOTSPOT -> openHotspotSettings()
                                    TransferTransport.BLUETOOTH -> openBluetoothSettings()
                                    TransferTransport.WIFI_DIRECT, TransferTransport.LOCAL_WIFI -> openWifiQuickPanel()
                                }
                            }
                        )
                    }

                    // Step 1: Select Videos & Music
                    item {
                        val totalSize = selectedFiles.sumOf { it.sizeBytes }
                        val videoCount = selectedFiles.count { !TransferProtocol.isAudioMedia(it.fileName, it.mimeType) }
                        val audioCount = selectedFiles.size - videoCount

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "1. Select Videos & Music",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (selectedFiles.isEmpty()) {
                                                "MP4, MKV, AVI, MOV • MP3, WAV, M4A, AAC, FLAC"
                                            } else {
                                                "$videoCount video, $audioCount audio • ${formatFileSize(totalSize)}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CyberCyan
                                        )
                                    }
                                    Button(
                                        onClick = { showFilePickerSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                        modifier = Modifier.testTag("transfer_pick_files_btn")
                                    ) {
                                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (selectedFiles.isEmpty()) "Select" else "Edit (${selectedFiles.size})")
                                    }
                                }

                                if (selectedFiles.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    selectedFiles.take(5).forEach { file ->
                                        val isAudio = TransferProtocol.isAudioMedia(file.fileName, file.mimeType)
                                        val ext = TransferProtocol.extractExtension(file.fileName).uppercase(Locale.US).ifBlank { if (isAudio) "AUDIO" else "VIDEO" }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (isAudio) Icons.Filled.AudioFile else Icons.Filled.VideoFile,
                                                contentDescription = null,
                                                tint = if (isAudio) SyncEmerald else CyberCyan,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = file.fileName,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = ext,
                                                    fontSize = 10.sp,
                                                    fontFamily = MonoFontFamily,
                                                    color = CyberCyan,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = formatFileSize(file.sizeBytes),
                                                fontFamily = MonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            IconButton(
                                                onClick = { selectedFiles.remove(file) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Filled.Close, contentDescription = "Remove file", modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (selectedFiles.size > 5) {
                                            Text(
                                                text = "+ ${selectedFiles.size - 5} more file(s) ready",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CyberCyan
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.width(1.dp))
                                        }
                                        TextButton(
                                            onClick = { selectedFiles.clear() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Clear Selection", color = AlertCrimson, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Step 2: Pair & Connect to Receiver
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "2. Connect to Receiver (MS Player Only)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            if (selectedFiles.isEmpty()) {
                                                qrErrorMsg = "Select at least one video or audio file first."
                                            } else {
                                                launchQrScanner()
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("transfer_scan_qr_btn")
                                    ) {
                                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Scan QR", fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            if (transferState.isDiscoveringPeers) {
                                                transferManager.stopPeerDiscovery()
                                            } else {
                                                runWithTransportPermissions(transferState.selectedTransport) {
                                                    transferManager.startPeerDiscovery()
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("transfer_discover_peers_btn")
                                    ) {
                                        if (transferState.isDiscoveringPeers) {
                                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = CyberCyan)
                                        } else {
                                            Icon(Icons.Filled.Radar, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (transferState.isDiscoveringPeers) "Scanning..." else "Find Nearby")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { showManualConnectDialog = true }) {
                                        Text("Enter IP & Pairing Code Manually", color = CyberCyan, fontSize = 12.sp)
                                    }
                                }

                                if (transferState.discoveredPeers.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Text(
                                        text = "Nearby MS Player Devices (${transferState.discoveredPeers.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyberCyan
                                    )
                                    transferState.discoveredPeers.forEach { peer ->
                                        val needsP2pLinkFirst =
                                            peer.transport == TransferTransport.WIFI_DIRECT &&
                                                peer.hostAddress.isBlank() &&
                                                !peer.wifiP2pDeviceAddress.isNullOrBlank()
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    if (needsP2pLinkFirst) {
                                                        transferManager.connectWifiDirectPeer(
                                                            deviceAddress = peer.wifiP2pDeviceAddress!!,
                                                            deviceName = peer.deviceName
                                                        )
                                                    } else if (selectedFiles.isEmpty()) {
                                                        qrErrorMsg = "Select at least one video or audio file first."
                                                    } else if (!peer.pairingToken.isNullOrBlank()) {
                                                        transferManager.sendFilesToPeer(peer, selectedFiles.toList(), peer.pairingToken)
                                                    } else {
                                                        peerAwaitingToken = peer
                                                        tokenInput = ""
                                                    }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = when (peer.transport) {
                                                        TransferTransport.BLUETOOTH -> Icons.Filled.Bluetooth
                                                        TransferTransport.HOTSPOT -> Icons.Filled.WifiTethering
                                                        TransferTransport.LOCAL_WIFI -> Icons.Filled.Router
                                                        TransferTransport.WIFI_DIRECT -> Icons.Filled.VerifiedUser
                                                    },
                                                    contentDescription = null,
                                                    tint = if (peer.transport == TransferTransport.BLUETOOTH) ElectricBlue else SyncEmerald
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(peer.deviceName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        text = "${peer.transport.displayName} • ${peer.hostAddress.ifBlank { peer.bluetoothAddress ?: "Tap to link Wi-Fi Direct" }}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = if (needsP2pLinkFirst) "Connect" else "Send",
                                                    color = CyberCyan,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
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

            1 -> {
                // RECEIVE TAB
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        TransferTutorialCard(isReceiveTab = true)
                    }
                    item {
                        CleanConnectionMethodCard(
                            selectedTransport = transferState.selectedTransport,
                            radioStatus = radioStatus,
                            onSelectTransport = { transferManager.selectTransport(it) },
                            onOpenSettingsForTransport = { transport ->
                                when (transport) {
                                    TransferTransport.HOTSPOT -> openHotspotSettings()
                                    TransferTransport.BLUETOOTH -> openBluetoothSettings()
                                    TransferTransport.WIFI_DIRECT, TransferTransport.LOCAL_WIFI -> openWifiQuickPanel()
                                }
                            }
                        )
                    }

                    // Duplicate file handling preference card
                    item {
                        DuplicatePolicySelectorCard(
                            selectedPolicy = transferState.duplicatePolicy,
                            onSelectPolicy = { transferManager.setDuplicatePolicy(it) }
                        )
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(22.dp))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = if (transferState.isReceivingServerActive) "Ready to Receive Files" else "Start Receiving Session",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Videos save to Movies/MS Player Received and Music saves to Music/MS Player Received with full SHA-256 verification.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                if (transferState.isReceivingServerActive) {
                                    val qrBmp = remember(transferState.pairingQrContent) {
                                        QrCodeUtils.generateQrBitmap(transferState.pairingQrContent, 480)
                                    }
                                    if (qrBmp != null) {
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = Color.White,
                                            modifier = Modifier.padding(4.dp)
                                        ) {
                                            Image(
                                                bitmap = qrBmp.asImageBitmap(),
                                                contentDescription = "MS Player Receiver QR Code",
                                                modifier = Modifier
                                                    .size(210.dp)
                                                    .padding(12.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text("PAIRING CODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = transferState.pairingToken,
                                                fontFamily = MonoFontFamily,
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                letterSpacing = 4.sp,
                                                color = CyberCyan
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = "IP: ${transferState.localIpAddress.ifBlank { "Connect Wi-Fi / Hotspot" }} • Port: ${transferState.activePort}",
                                                    fontFamily = MonoFontFamily,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                IconButton(
                                                    onClick = {
                                                        radioStatus = transferManager.readRadioHardwareStatus()
                                                        transferManager.refreshLocalNetworkInfo()
                                                    },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("transfer_refresh_ip_btn")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Refresh,
                                                        contentDescription = "Refresh local IP and QR code",
                                                        tint = CyberCyan,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { transferManager.stopReceivingMode() },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("transfer_stop_receive_btn")
                                    ) {
                                        Text("Stop Receiving")
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.QrCode2,
                                        contentDescription = null,
                                        tint = CyberCyan.copy(alpha = 0.7f),
                                        modifier = Modifier.size(64.dp)
                                    )
                                    Button(
                                        onClick = {
                                            runWithTransportPermissions(transferState.selectedTransport) {
                                                transferManager.startReceivingMode()
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("transfer_start_receive_btn")
                                    ) {
                                        Text("Start Receiver & Show QR Code", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                // HISTORY TAB
                if (transferHistory.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.History,
                        title = "No Transfer History",
                        body = "Sent and received video and music files appear here with measured speed and SHA-256 verification status."
                    )
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onClearHistory) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = AlertCrimson, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear History", color = AlertCrimson)
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(transferHistory, key = { it.id }) { item ->
                                val isAudio = TransferProtocol.isAudioMedia(item.fileName, "")
                                val isSent = item.direction.equals("SENT", ignoreCase = true) || item.direction.equals("SEND", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isSent) NeonViolet.copy(alpha = 0.22f)
                                                    else SyncEmerald.copy(alpha = 0.22f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isAudio) Icons.Filled.AudioFile else if (isSent) Icons.AutoMirrored.Filled.Send else Icons.Filled.Download,
                                                contentDescription = null,
                                                tint = if (isSent) CyberCyan else SyncEmerald,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${item.direction} • ${item.peerName} • ${formatFileSize(item.fileSizeBytes)} • ${
                                                    String.format(Locale.US, "%.2f MB/s", item.averageSpeedMbps)
                                                }",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (item.verifiedSha256) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = "SHA-256 Verified", tint = SyncEmerald, modifier = Modifier.size(20.dp))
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

    // Receiver Security Approval Gate
    val incoming = transferState.incomingRequest
    if (incoming != null) {
        AlertDialog(
            onDismissRequest = { transferManager.respondToIncomingRequest(false) },
            title = { Text("Incoming MS Player Transfer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${incoming.senderDeviceName} wants to send ${incoming.files.size} file(s) (${formatFileSize(incoming.totalBytes)}) via ${incoming.transport.displayName}.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    incoming.files.take(4).forEach { f ->
                        val isAudio = TransferProtocol.isAudioMedia(f.fileName, f.mimeType)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = if (isAudio) Icons.Filled.AudioFile else Icons.Filled.VideoFile,
                                contentDescription = null,
                                tint = if (isAudio) SyncEmerald else CyberCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${f.fileName} (${formatFileSize(f.sizeBytes)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyberCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (incoming.files.size > 4) {
                        Text("+ ${incoming.files.size - 4} more file(s)", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { transferManager.respondToIncomingRequest(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black)
                ) {
                    Text("Accept", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { transferManager.respondToIncomingRequest(false) }) {
                    Text("Decline", color = AlertCrimson)
                }
            }
        )
    }

    // Duplicate File Conflict Dialog (Replace / Skip / Rename)
    val conflict = transferState.duplicateConflictPrompt
    if (conflict != null) {
        DuplicateConflictDialog(
            prompt = conflict,
            onReplace = { transferManager.resolveDuplicateConflict(DuplicateFilePolicy.REPLACE) },
            onSkip = { transferManager.resolveDuplicateConflict(DuplicateFilePolicy.SKIP) },
            onRename = { transferManager.resolveDuplicateConflict(DuplicateFilePolicy.RENAME) }
        )
    }

    // Pairing Token Dialog
    val awaitingPeer = peerAwaitingToken
    if (awaitingPeer != null) {
        AlertDialog(
            onDismissRequest = { peerAwaitingToken = null },
            title = { Text("Pair with ${awaitingPeer.deviceName}", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it.uppercase(Locale.US).take(8) },
                    label = { Text("6-Char Pairing Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val p = awaitingPeer
                        peerAwaitingToken = null
                        transferManager.sendFilesToPeer(p, selectedFiles.toList(), tokenInput)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                ) {
                    Text("Connect & Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { peerAwaitingToken = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Manual IP + Port + Token Dialog
    if (showManualConnectDialog) {
        AlertDialog(
            onDismissRequest = { showManualConnectDialog = false },
            title = { Text("Connect by Local IP", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualHost,
                        onValueChange = { manualHost = it.trim() },
                        label = { Text("Receiver IP (e.g. 192.168.43.1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it.uppercase(Locale.US).take(8) },
                        label = { Text("6-Char Pairing Code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val port = manualPort.toIntOrNull() ?: TransferProtocol.DEFAULT_TCP_PORT
                        val peer = DiscoveredMsPeer(
                            id = "manual_${manualHost}_$port",
                            deviceName = "MS Player ($manualHost)",
                            hostAddress = manualHost,
                            port = port,
                            transport = transferState.selectedTransport,
                            pairingToken = manualToken
                        )
                        showManualConnectDialog = false
                        transferManager.sendFilesToPeer(peer, selectedFiles.toList(), manualToken)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualConnectDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Enhanced Multi-Media File Picker Bottom Sheet (Videos, Music/Audio, Downloads + Select All + Search)
    if (showFilePickerSheet) {
        var pickerCategory by remember { mutableIntStateOf(0) } // 0 = Videos, 1 = Music, 2 = Downloads
        var searchQuery by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { showFilePickerSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Select Videos & Music", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${selectedFiles.size} selected • ${formatFileSize(selectedFiles.sumOf { it.sizeBytes })}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberCyan
                        )
                    }
                    Button(
                        onClick = { showFilePickerSheet = false },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                    ) {
                        Text("Done")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = pickerCategory == 0,
                        onClick = { pickerCategory = 0 },
                        leadingIcon = { Icon(Icons.Filled.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Videos (${localVideos.size})") }
                    )
                    FilterChip(
                        selected = pickerCategory == 1,
                        onClick = { pickerCategory = 1 },
                        leadingIcon = { Icon(Icons.Filled.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Music (${audioTracks.size})") }
                    )
                    FilterChip(
                        selected = pickerCategory == 2,
                        onClick = { pickerCategory = 2 },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Downloads (${downloadedVideos.size})") }
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search file name or format (mp4, mkv, mp3, flac)...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )

                val allCategoryCandidates: List<TransferItemDescriptor> = remember(pickerCategory, localVideos, audioTracks, downloadedVideos) {
                    when (pickerCategory) {
                        0 -> localVideos.map {
                            val mime = it.mimeType.ifBlank { "video/mp4" }
                            TransferItemDescriptor(
                                uri = it.uri,
                                fileName = TransferProtocol.resolveSafeMediaFileName(it.title, mime),
                                sizeBytes = it.sizeBytes,
                                mimeType = mime
                            )
                        }
                        1 -> audioTracks.map {
                            val mime = it.mimeType.ifBlank { "audio/mpeg" }
                            TransferItemDescriptor(
                                uri = it.uri,
                                fileName = TransferProtocol.resolveSafeMediaFileName(it.title, mime),
                                sizeBytes = it.sizeBytes,
                                mimeType = mime
                            )
                        }
                        else -> downloadedVideos.map {
                            val mime = it.mimeType.ifBlank { "video/mp4" }
                            TransferItemDescriptor(
                                uri = it.localUri,
                                fileName = TransferProtocol.resolveSafeMediaFileName(it.title, mime),
                                sizeBytes = it.sizeBytes,
                                mimeType = mime
                            )
                        }
                    }
                }

                val candidates = remember(allCategoryCandidates, searchQuery) {
                    val q = searchQuery.trim().lowercase(Locale.US)
                    if (q.isEmpty()) allCategoryCandidates
                    else allCategoryCandidates.filter {
                        it.fileName.lowercase(Locale.US).contains(q) ||
                            it.mimeType.lowercase(Locale.US).contains(q)
                    }
                }

                val allVisibleSelected = candidates.isNotEmpty() && candidates.all { c -> selectedFiles.any { it.uri == c.uri } }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (allVisibleSelected) {
                                val uris = candidates.map { it.uri }.toSet()
                                selectedFiles.removeAll { it.uri in uris }
                            } else {
                                val existingUris = selectedFiles.map { it.uri }.toSet()
                                candidates.filterNot { it.uri in existingUris }.forEach { selectedFiles.add(it) }
                            }
                        },
                        enabled = candidates.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("transfer_select_all_btn")
                    ) {
                        Icon(Icons.Filled.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (allVisibleSelected) "Deselect All (${candidates.size})" else "Select All (${candidates.size})")
                    }

                    if (selectedFiles.isNotEmpty()) {
                        TextButton(onClick = { selectedFiles.clear() }) {
                            Text("Clear All", color = AlertCrimson)
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(candidates, key = { it.uri }) { item ->
                        val isSelected = selectedFiles.any { it.uri == item.uri }
                        val isAudio = TransferProtocol.isAudioMedia(item.fileName, item.mimeType)
                        val ext = TransferProtocol.extractExtension(item.fileName).uppercase(Locale.US)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) NeonViolet.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isSelected) selectedFiles.removeAll { it.uri == item.uri }
                                    else selectedFiles.add(item)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = if (isSelected) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Icon(
                                    imageVector = if (isAudio) Icons.Filled.AudioFile else Icons.Filled.VideoFile,
                                    contentDescription = null,
                                    tint = if (isAudio) SyncEmerald else CyberCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${ext.ifBlank { if (isAudio) "AUDIO" else "VIDEO" }} • ${formatFileSize(item.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

/**
 * Clean, uncluttered 2x2 Offline Connection Card — replaces the previous duplicate two-row chip+pill clutter.
 */
@Composable
private fun CleanConnectionMethodCard(
    selectedTransport: TransferTransport,
    radioStatus: RadioHardwareStatus,
    onSelectTransport: (TransferTransport) -> Unit,
    onOpenSettingsForTransport: (TransferTransport) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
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
                Text(
                    text = "Offline Connection",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selectedTransport.isHighSpeed) SyncEmerald.copy(alpha = 0.16f) else ElectricBlue.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (selectedTransport.isHighSpeed) "ZERO DATA • HIGH SPEED" else "BLUETOOTH FALLBACK",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selectedTransport.isHighSpeed) SyncEmerald else CyberCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Clean 2x2 Grid — full labels with zero truncation
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TransportOptionTile(
                        transport = TransferTransport.WIFI_DIRECT,
                        title = "Wi-Fi Direct",
                        icon = Icons.Filled.Wifi,
                        isSelected = selectedTransport == TransferTransport.WIFI_DIRECT,
                        isRadioReady = radioStatus.wifiEnabled,
                        onSelect = { onSelectTransport(TransferTransport.WIFI_DIRECT) },
                        onOpenSettings = { onOpenSettingsForTransport(TransferTransport.WIFI_DIRECT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transfer_mode_${TransferTransport.WIFI_DIRECT.code}")
                    )
                    TransportOptionTile(
                        transport = TransferTransport.LOCAL_WIFI,
                        title = "Local Wi-Fi",
                        icon = Icons.Filled.Router,
                        isSelected = selectedTransport == TransferTransport.LOCAL_WIFI,
                        isRadioReady = radioStatus.wifiEnabled,
                        onSelect = { onSelectTransport(TransferTransport.LOCAL_WIFI) },
                        onOpenSettings = { onOpenSettingsForTransport(TransferTransport.LOCAL_WIFI) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transfer_mode_${TransferTransport.LOCAL_WIFI.code}")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TransportOptionTile(
                        transport = TransferTransport.HOTSPOT,
                        title = "Hotspot",
                        icon = Icons.Filled.WifiTethering,
                        isSelected = selectedTransport == TransferTransport.HOTSPOT,
                        isRadioReady = radioStatus.hotspotLikelyActive,
                        onSelect = { onSelectTransport(TransferTransport.HOTSPOT) },
                        onOpenSettings = { onOpenSettingsForTransport(TransferTransport.HOTSPOT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transfer_mode_${TransferTransport.HOTSPOT.code}")
                    )
                    TransportOptionTile(
                        transport = TransferTransport.BLUETOOTH,
                        title = "Bluetooth",
                        icon = Icons.Filled.Bluetooth,
                        isSelected = selectedTransport == TransferTransport.BLUETOOTH,
                        isRadioReady = radioStatus.bluetoothEnabled,
                        onSelect = { onSelectTransport(TransferTransport.BLUETOOTH) },
                        onOpenSettings = { onOpenSettingsForTransport(TransferTransport.BLUETOOTH) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transfer_mode_${TransferTransport.BLUETOOTH.code}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedTransport.speedNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { onOpenSettingsForTransport(selectedTransport) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("Radio Settings", color = CyberCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun TransportOptionTile(
    transport: TransferTransport,
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    isRadioReady: Boolean,
    onSelect: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) NeonViolet.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceContainer
    val borderColor = if (isSelected) CyberCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = modifier
            .height(54.dp)
            .border(width = if (isSelected) 1.5.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isRadioReady) "Ready" else "Tap if needed",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (isRadioReady) SyncEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isRadioReady) SyncEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    .clickable(onClick = onOpenSettings)
            )
        }
    }
}

@Composable
private fun DuplicatePolicySelectorCard(
    selectedPolicy: DuplicateFilePolicy,
    onSelectPolicy: (DuplicateFilePolicy) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "If Received File Already Exists",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = CyberCyan
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DuplicateFilePolicy.entries.forEach { policy ->
                    FilterChip(
                        selected = selectedPolicy == policy,
                        onClick = { onSelectPolicy(policy) },
                        label = { Text(policy.label, fontSize = 11.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateConflictDialog(
    prompt: DuplicateConflictPrompt,
    onReplace: () -> Unit,
    onSkip: () -> Unit,
    onRename: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("Duplicate File Found", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "\"${prompt.fileName}\" already exists in ${if (prompt.isAudio) "Music/MS Player Received" else "Movies/MS Player Received"}.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Existing: ${formatFileSize(prompt.existingSizeBytes)} • Incoming: ${formatFileSize(prompt.incomingSizeBytes)}",
                    fontFamily = MonoFontFamily,
                    fontSize = 12.sp,
                    color = CyberCyan
                )
                Text(
                    text = "Rename will save as \"${prompt.suggestedRename}\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onSkip) {
                    Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onRename) {
                    Text("Rename")
                }
                Button(
                    onClick = onReplace,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                ) {
                    Text("Replace")
                }
            }
        }
    )
}

@Composable
private fun ActiveTransferDashboardCard(
    session: ActiveTransferSession,
    resumableTransfer: ResumableTransferInfo?,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    onResumeInterrupted: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF191138), Color(0xFF0E1B33), Color(0xFF0A0A14))
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${if (session.direction == TransferDirection.SEND) "Sending to" else "Receiving from"} ${session.peerName.ifBlank { "MS Player" }}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = session.statusMessage.ifBlank { session.currentFileName },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (session.stage == TransferStage.FAILED || session.stage == TransferStage.REJECTED) AlertCrimson else CyberCyan,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row {
                    if (session.stage == TransferStage.TRANSFERRING || session.stage == TransferStage.PAUSED) {
                        IconButton(onClick = onPauseResume) {
                            Icon(
                                imageVector = if (session.stage == TransferStage.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = "Pause or resume",
                                tint = CyberCyan
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel transfer", tint = AlertCrimson)
                        }
                    } else if (session.stage == TransferStage.WAITING_FOR_APPROVAL || session.stage == TransferStage.VERIFYING) {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel transfer", tint = AlertCrimson)
                        }
                    } else {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = Color.White)
                        }
                    }
                }
            }

            LinearProgressIndicator(
                progress = { session.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = when (session.stage) {
                    TransferStage.FAILED, TransferStage.REJECTED -> AlertCrimson
                    else -> CyberCyan
                },
                trackColor = Color.White.copy(alpha = 0.16f)
            )

            // Metrics Grid: Speed, Transferred/Total Size, %, ETA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricMiniBlock(label = "SPEED", value = TransferProtocol.formatSpeedMbps(session.speedBytesPerSec))
                MetricMiniBlock(
                    label = "SIZE",
                    value = "${formatFileSize(session.transferredBytes)} / ${formatFileSize(session.totalBytes)}"
                )
                MetricMiniBlock(label = "PROGRESS", value = "${session.progressPercent}%")
                MetricMiniBlock(label = "ETA", value = TransferProtocol.formatEta(session.etaSeconds))
            }

            if (session.stage == TransferStage.FAILED && resumableTransfer != null) {
                Button(
                    onClick = onResumeInterrupted,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("transfer_resume_btn")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Resume Transfer (${resumableTransfer.remainingFiles.size} file left)", fontWeight = FontWeight.Bold)
                }
            }

            if (session.fileItems.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    session.fileItems.take(5).forEach { file ->
                        TransferPerFileRow(file)
                    }
                    if (session.fileItems.size > 5) {
                        Text(
                            text = "+ ${session.fileItems.size - 5} more file(s) in queue",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferCompleteDashboard(
    session: ActiveTransferSession,
    onDone: () -> Unit,
    onOpenHistory: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_complete_card"),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.4.dp, SyncEmerald.copy(alpha = 0.75f), RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0E2A22), Color(0xFF0F162A), Color(0xFF0A0A14))
                            )
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(SyncEmerald.copy(alpha = 0.18f))
                            .border(1.5.dp, SyncEmerald, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = "Transfer Complete",
                            tint = SyncEmerald,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Text(
                        text = "Transfer Complete",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )

                    Text(
                        text = "${if (session.direction == TransferDirection.SEND) "Sent to" else "Received from"} ${session.peerName} via ${session.transport.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyberCyan,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MetricMiniBlock(label = "VERIFIED", value = "${session.verifiedCount}/${session.totalFiles}")
                        MetricMiniBlock(label = "TOTAL SIZE", value = formatFileSize(session.totalBytes))
                        MetricMiniBlock(label = "AVG SPEED", value = TransferProtocol.formatSpeedMbps(session.averageSpeedBytesPerSec))
                        MetricMiniBlock(label = "TIME", value = TransferProtocol.formatEta(session.elapsedSeconds))
                    }

                    if (session.direction == TransferDirection.RECEIVE && session.savedFolderSummary.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Saved to: ${session.savedFolderSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    if (session.skippedCount > 0 || session.resumedCount > 0) {
                        Text(
                            text = buildList {
                                if (session.resumedCount > 0) add("${session.resumedCount} resumed")
                                if (session.skippedCount > 0) add("${session.skippedCount} duplicate skipped")
                            }.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberCyan
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenHistory,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("View History")
                        }
                        Button(
                            onClick = onDone,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("transfer_done_btn")
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (session.fileItems.isNotEmpty()) {
            item {
                Text(
                    text = "Transferred Files (${session.fileItems.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan
                )
            }
            items(session.fileItems, key = { it.id }) { file ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        TransferPerFileRow(file)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniBlock(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.6f),
            letterSpacing = 0.8.sp
        )
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun TransferPerFileRow(item: TransferFileProgressItem) {
    val statusColor = when (item.status) {
        FileTransferStatus.COMPLETED -> SyncEmerald
        FileTransferStatus.TRANSFERRING, FileTransferStatus.VERIFYING -> CyberCyan
        FileTransferStatus.SKIPPED -> Color(0xFFFFC107)
        FileTransferStatus.FAILED, FileTransferStatus.CANCELLED -> AlertCrimson
        else -> Color.White.copy(alpha = 0.65f)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (item.isAudio) Icons.Filled.AudioFile else Icons.Filled.VideoFile,
                contentDescription = null,
                tint = if (item.isAudio) SyncEmerald else CyberCyan,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = item.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = item.statusDetail.ifBlank { item.status.label },
                fontSize = 10.sp,
                fontFamily = MonoFontFamily,
                color = statusColor
            )
        }
        if (item.status == FileTransferStatus.TRANSFERRING || item.status == FileTransferStatus.VERIFYING) {
            LinearProgressIndicator(
                progress = { item.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = CyberCyan,
                trackColor = Color.White.copy(alpha = 0.14f)
            )
        }
    }
}

@Composable
private fun QrPairingScannerOverlay(
    onClose: () -> Unit,
    onQrDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    runCatching {
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { imageAnalysis ->
                                imageAnalysis.setAnalyzer(
                                    analysisExecutor,
                                    QrFrameAnalyzer { qrText ->
                                        ContextCompat.getMainExecutor(ctx).execute {
                                            onQrDetected(qrText)
                                        }
                                    }
                                )
                            }
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(250.dp)
                .border(2.5.dp, CyberCyan, RoundedCornerShape(22.dp))
        )

        Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 44.dp, start = 20.dp, end = 20.dp)
        ) {
            Text(
                text = "Point camera at the receiver's MS Player QR code to pair & start high-speed transfer.",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.65f))
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Close scanner", tint = Color.White)
        }
    }
}

@Composable
private fun TransferTutorialCard(isReceiveTab: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CyberCyan.copy(alpha = 0.08f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CyberCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded }
            .testTag(if (isReceiveTab) "transfer_receive_tutorial_card" else "transfer_send_tutorial_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = "How to share files",
                    tint = CyberCyan,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isReceiveTab) "How to Receive Videos & Music" else "How to Send Videos & Music",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan
                    )
                    Text(
                        text = if (expanded) "Tap to hide step-by-step guide" else "Tap to view step-by-step tutorial",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse tutorial" else "Expand tutorial",
                    tint = CyberCyan
                )
            }

            if (expanded) {
                HorizontalDivider(color = CyberCyan.copy(alpha = 0.25f))
                val steps = if (isReceiveTab) {
                    listOf(
                        "1. Open MS Player on both phones and turn on Wi-Fi (or Hotspot) / Bluetooth.",
                        "2. Choose the same Connection Method (Hotspot, Wi-Fi Direct, Local Wi-Fi, or Bluetooth).",
                        "3. Tap 'Start Receiving' below to show your QR Code and 6-digit Pairing Code.",
                        "4. Ask the sender to open Send tab -> select videos/audio -> tap 'Scan QR' or 'Find Nearby'.",
                        "5. Keep both phones nearby until done. Files save automatically to Movies/MS Player Received or Music/MS Player Received."
                    )
                } else {
                    listOf(
                        "1. Ask the receiver to open File Transfer -> Receive tab and tap 'Start Receiving'.",
                        "2. Select your Connection Method (Hotspot or Wi-Fi Direct is fastest for large 4K videos; zero mobile MB used).",
                        "3. Tap 'Select' under Step 1 to pick any videos or music tracks you want to send.",
                        "4. Tap 'Scan QR' (recommended) and point your camera at the receiver's QR Code, or tap 'Find Nearby'.",
                        "5. Transfer starts automatically with live speed, pause/resume support, and SHA-256 verification."
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    steps.forEach { step ->
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}
