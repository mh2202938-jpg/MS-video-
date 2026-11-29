package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.VideoRecordEntity
import com.example.i18n.LocalAppStrings
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.ui.theme.WarmAmber
import com.example.vault.VaultCredentialValidator
import com.example.vault.VaultItem
import com.example.vault.VaultLockMethod
import com.example.vault.VaultManager
import com.example.vault.VaultUiState

/**
 * Authenticated Private Lock Folder / Encrypted Vault Screen.
 * Features:
 * - Search private videos
 * - In-memory decrypted thumbnails (zero public cache!)
 * - Multi-select to Restore to Normal Storage or Permanently Delete
 * - Add Videos picker (real move: copy+encrypt -> verify -> delete original!)
 * - Change Password / Change Lock Method / Enable or Disable Fingerprint / Lock Now
 * - Live Encryption & Verification Progress Dialog
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    vaultState: VaultUiState,
    vaultManager: VaultManager,
    deviceLocalVideos: List<VideoRecordEntity>,
    onSetupVault: (VaultLockMethod, String, Boolean, (Result<Unit>) -> Unit) -> Unit,
    onAuthenticate: (String, (Result<Unit>) -> Unit) -> Unit,
    onChangeVaultLock: (String, VaultLockMethod, String, (Result<Unit>) -> Unit) -> Unit,
    onToggleFingerprint: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onResetVaultConfirmed: () -> Unit,
    onPlayVaultVideo: (VaultItem) -> Unit,
    onMoveLocalVideosIntoVault: (List<VideoRecordEntity>) -> Unit,
    onCancelVaultOperation: () -> Unit = {},
    onRestoreVaultItems: (List<VaultItem>) -> Unit,
    onDeleteVaultItems: (List<VaultItem>) -> Unit,
    onBack: (() -> Unit)? = null
) {
    // Always enforce Lock Gate unless authenticated in this live session!
    if (!vaultState.isConfigured || !vaultState.isUnlocked) {
        VaultLockGateScreen(
            vaultState = vaultState,
            vaultManager = vaultManager,
            onSetupVault = onSetupVault,
            onAuthenticate = onAuthenticate,
            onResetVaultConfirmed = onResetVaultConfirmed
        )
        return
    }

    val strings = LocalAppStrings.current
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAddFromDeviceSheet by remember { mutableStateOf(false) }
    var showChangeLockDialog by remember { mutableStateOf(false) }
    var showSafetyInfoDialog by remember { mutableStateOf(false) }
    var pendingDeleteItems by remember { mutableStateOf<List<VaultItem>?>(null) }

    val filteredItems = remember(vaultState.items, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) vaultState.items else vaultState.items.filter { it.title.lowercase().contains(q) }
    }
    val selectionMode = selectedIds.isNotEmpty()

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = { showAddFromDeviceSheet = true },
                    containerColor = NeonViolet,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("vault_add_videos_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = strings.vaultMoveToLockFolder)
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.height(10.dp))

                // Top Header Bar (or Multi-Select Action Bar)
                if (selectionMode) {
                    val chosen = vaultState.items.filter { it.id in selectedIds }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = NeonViolet.copy(alpha = 0.22f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NeonViolet, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { selectedIds = emptySet() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel selection", tint = Color.White)
                            }
                            Text(
                                text = "${chosen.size} selected",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onRestoreVaultItems(chosen)
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.testTag("vault_bulk_restore_btn")
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Restore", color = SyncEmerald, fontSize = 12.sp)
                            }
                            IconButton(
                                onClick = { pendingDeleteItems = chosen },
                                modifier = Modifier.testTag("vault_bulk_delete_btn")
                            ) {
                                Icon(Icons.Filled.DeleteForever, contentDescription = strings.vaultDeletePrivate, tint = AlertCrimson)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onBack != null) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("vault_back_button")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.vaultTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${vaultState.items.size} encrypted • AES-256-GCM",
                                fontSize = 11.sp,
                                color = SyncEmerald
                            )
                        }
                        IconButton(
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch) searchQuery = ""
                            },
                            modifier = Modifier.testTag("vault_search_toggle")
                        ) {
                            Icon(
                                imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = "Search Vault"
                            )
                        }
                        IconButton(
                            onClick = onLockNow,
                            modifier = Modifier.testTag("vault_lock_now_btn")
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = strings.vaultLockNow, tint = CyberCyan)
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("vault_settings_menu")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Vault Security Settings")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(strings.vaultChangePasscode) },
                                    leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showChangeLockDialog = true
                                    }
                                )
                                if (vaultState.isBiometricHardwareAvailable) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (vaultState.fingerprintEnabled) "Disable Fingerprint" else "Enable Fingerprint"
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Fingerprint, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onToggleFingerprint(!vaultState.fingerprintEnabled)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Data Safety & Backup Warning") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showSafetyInfoDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.vaultLockNow) },
                                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onLockNow()
                                    }
                                )
                            }
                        }
                    }
                }

                if (showSearch) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(strings.vaultSearchPlaceholder) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_search_input")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (filteredItems.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.Shield,
                        title = strings.vaultEmptyTitle,
                        body = strings.vaultEmptyBody,
                        actionLabel = strings.vaultMoveToLockFolder,
                        onAction = { showAddFromDeviceSheet = true }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            val isSelected = item.id in selectedIds
                            VaultVideoRowCard(
                                item = item,
                                vaultManager = vaultManager,
                                isSelected = isSelected,
                                onClick = {
                                    if (selectionMode) {
                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    } else {
                                        onPlayVaultVideo(item)
                                    }
                                },
                                onToggleSelect = {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                },
                                onRestore = { onRestoreVaultItems(listOf(item)) },
                                onDelete = { pendingDeleteItems = listOf(item) }
                            )
                        }
                    }
                }
            }

            // Live Encryption / Verification / Restore Progress Overlay
            if (vaultState.operationProgress.isActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF16122B),
                        modifier = Modifier
                            .padding(24.dp)
                            .border(1.2.dp, NeonViolet, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = CyberCyan)
                            Text(
                                text = vaultState.operationProgress.stageLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Do not close MS Player until verification completes.",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 11.5.sp
                            )
                            if (vaultState.operationProgress.canCancel) {
                                OutlinedButton(
                                    onClick = onCancelVaultOperation,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                                    border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.8f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("vault_screen_cancel_move_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel Move", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel Move", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Device Videos into Vault Picker Sheet
    if (showAddFromDeviceSheet) {
        val addSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var pickedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
        val eligibleVideos = remember(deviceLocalVideos) {
            deviceLocalVideos.filter { !it.isOnline && !VaultItem.isVaultUri(it.uri) }
        }

        ModalBottomSheet(
            onDismissRequest = { showAddFromDeviceSheet = false },
            sheetState = addSheetState,
            containerColor = Color(0xFF0E0C1D),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.vaultMoveToLockFolder,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Selected videos will be encrypted, integrity-verified, and REMOVED from Gallery & File Manager.",
                    fontSize = 12.sp,
                    color = CyberCyan
                )

                if (eligibleVideos.isEmpty()) {
                    Text(
                        text = "No local device videos available. Allow video storage permission on the Videos tab first.",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(eligibleVideos, key = { it.uri }) { video ->
                            val checked = video.uri in pickedUris
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (checked) NeonViolet.copy(alpha = 0.24f) else Color(0xFF17142C),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        0.8.dp,
                                        if (checked) NeonViolet else Color.White.copy(alpha = 0.12f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        pickedUris = if (checked) pickedUris - video.uri else pickedUris + video.uri
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                        contentDescription = null,
                                        tint = if (checked) CyberCyan else Color.White.copy(alpha = 0.55f)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = video.title,
                                            color = Color.White,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatFileSize(video.sizeBytes)} • ${video.folderName}",
                                            fontSize = 11.sp,
                                            color = Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val toMove = eligibleVideos.filter { it.uri in pickedUris }
                        showAddFromDeviceSheet = false
                        if (toMove.isNotEmpty()) {
                            onMoveLocalVideosIntoVault(toMove)
                        }
                    },
                    enabled = pickedUris.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("vault_confirm_move_btn")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Encrypt & Move (${pickedUris.size})", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Explicit Permanent Delete Confirmation Dialog (NEVER deletes without user permission!)
    pendingDeleteItems?.let { itemsToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItems = null },
            containerColor = Color(0xFF151229),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Delete ${itemsToDelete.size} Private Video(s)?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This permanently deletes the encrypted file(s) from Lock Folder and cannot be undone. To keep the video in Gallery instead, use Restore.",
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVaultItems(itemsToDelete)
                        selectedIds = selectedIds - itemsToDelete.map { it.id }.toSet()
                        pendingDeleteItems = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson)
                ) {
                    Text(strings.vaultDeletePrivate)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItems = null }) {
                    Text("Cancel", color = CyberCyan)
                }
            }
        )
    }

    // Change Password / Lock Method Dialog
    if (showChangeLockDialog) {
        ChangeVaultLockDialog(
            currentMethod = vaultState.lockMethod,
            onDismiss = { showChangeLockDialog = false },
            onSave = { currentSecret, newMethod, newSecret, cb ->
                onChangeVaultLock(currentSecret, newMethod, newSecret) { res ->
                    cb(res)
                    if (res.isSuccess) showChangeLockDialog = false
                }
            }
        )
    }

    // Data Safety Info Dialog
    if (showSafetyInfoDialog) {
        AlertDialog(
            onDismissRequest = { showSafetyInfoDialog = false },
            containerColor = Color(0xFF151229),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Lock Folder Data Safety", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = strings.vaultUninstallWarning + "\n\n" +
                        "• Encryption: Android Keystore AES-256-GCM.\n" +
                        "• Hidden from Gallery, File Manager, Media Scanner, Recent History & Recent Apps preview.",
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showSafetyInfoDialog = false }) {
                    Text("Got It", color = CyberCyan)
                }
            }
        )
    }
}

@Composable
private fun VaultVideoRowCard(
    item: VaultItem,
    vaultManager: VaultManager,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    val decryptedThumb by produceState(initialValue = null as android.graphics.Bitmap?, key1 = item.id) {
        value = vaultManager.loadDecryptedThumbnail(item.id)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) NeonViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (isSelected) NeonViolet else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("vault_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFF15102A))
            ) {
                val bmp = decryptedThumb
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = NeonViolet, modifier = Modifier.size(26.dp))
                    }
                }
                if (item.durationMs > 0L) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = SubtitleSyncEngine.formatTimestamp(item.durationMs),
                            color = Color.White,
                            fontFamily = MonoFontFamily,
                            fontSize = 9.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatFileSize(item.sizeBytes)} • Encrypted",
                    fontSize = 11.sp,
                    color = SyncEmerald
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleSelect) {
                    Icon(
                        imageVector = if (isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        contentDescription = "Select",
                        tint = if (isSelected) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onRestore, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Restore, contentDescription = "Restore", tint = CyberCyan, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = "Delete", tint = AlertCrimson, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeVaultLockDialog(
    currentMethod: VaultLockMethod,
    onDismiss: () -> Unit,
    onSave: (String, VaultLockMethod, String, (Result<Unit>) -> Unit) -> Unit
) {
    var currentInput by remember { mutableStateOf("") }
    var newMethod by remember { mutableStateOf(currentMethod) }
    var newSecret by remember { mutableStateOf("") }
    var errText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151229),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Change Lock Method / Password", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (currentMethod == VaultLockMethod.PATTERN) {
                        "Current pattern (dot indices 0-8, e.g. 0-1-2-5):"
                    } else {
                        "Enter current ${currentMethod.code}:"
                    },
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.78f)
                )
                OutlinedTextField(
                    value = currentInput,
                    onValueChange = { currentInput = it; errText = null },
                    singleLine = true,
                    placeholder = { Text("Current credential") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("New Lock Method:", fontSize = 12.sp, color = CyberCyan)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VaultLockMethod.entries.forEach { method ->
                        FilterChip(
                            selected = newMethod == method,
                            onClick = { newMethod = method; newSecret = ""; errText = null },
                            label = { Text(method.code, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonViolet,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                if (newMethod == VaultLockMethod.PATTERN) {
                    Text(
                        text = if (newSecret.isEmpty()) "Draw your new pattern below:" else "New pattern captured!",
                        fontSize = 12.sp,
                        color = if (newSecret.isEmpty()) WarmAmber else SyncEmerald
                    )
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PatternLockPad(
                            onPatternCompleted = { nodes ->
                                val err = VaultCredentialValidator.validatePattern(nodes)
                                if (err != null) {
                                    errText = err
                                } else {
                                    newSecret = VaultCredentialValidator.encodePattern(nodes)
                                    errText = null
                                }
                            }
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = newSecret,
                        onValueChange = { next ->
                            errText = null
                            newSecret = if (newMethod == VaultLockMethod.PIN) {
                                next.filter { it.isDigit() }.take(16)
                            } else {
                                next.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }.take(64)
                            }
                        },
                        singleLine = true,
                        label = {
                            Text(
                                if (newMethod == VaultLockMethod.PIN) "New 6–16 digit PIN" else "New Alphabet Password"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errText != null) {
                    Text(errText!!, color = AlertCrimson, fontSize = 11.5.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(currentInput, newMethod, newSecret) { res ->
                        res.onFailure { errText = it.localizedMessage ?: "Failed to update lock" }
                    }
                },
                enabled = currentInput.isNotBlank() && newSecret.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = CyberCyan) }
        }
    )
}
