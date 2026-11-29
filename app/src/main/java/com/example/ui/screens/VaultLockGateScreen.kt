package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.i18n.LocalAppStrings
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.WarmAmber
import com.example.vault.VaultCredentialValidator
import com.example.vault.VaultLockMethod
import com.example.vault.VaultManager
import com.example.vault.VaultUiState
import kotlin.math.hypot

/**
 * First-time Setup & Locked Authentication Gate for MS Player Private Lock Folder.
 * Supports all 4 required real authentication methods:
 * - A. Number PIN Lock (6–16 digits)
 * - B. 3x3 Interactive Touch Pattern Lock
 * - C. Fingerprint / BiometricPrompt Unlock (with PIN/Pattern/Password fallback)
 * - D. Alphabet Password Lock (A-Z, a-z, optional numbers)
 */
@Composable
fun VaultLockGateScreen(
    vaultState: VaultUiState,
    vaultManager: VaultManager,
    onSetupVault: (VaultLockMethod, String, Boolean, (Result<Unit>) -> Unit) -> Unit,
    onAuthenticate: (String, (Result<Unit>) -> Unit) -> Unit,
    onResetVaultConfirmed: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity

    var errorText by remember { mutableStateOf<String?>(null) }
    var showRecoveryPolicyDialog by remember { mutableStateOf(false) }

    // Trigger BiometricPrompt automatically once if enabled & hardware available when locked
    var didAutoPromptBiometric by remember(vaultState.isConfigured, vaultState.isUnlocked) { mutableStateOf(false) }
    LaunchedEffect(vaultState.isConfigured, vaultState.isUnlocked, vaultState.fingerprintEnabled) {
        if (vaultState.isConfigured && !vaultState.isUnlocked && vaultState.fingerprintEnabled &&
            vaultState.isBiometricHardwareAvailable && !didAutoPromptBiometric && fragmentActivity != null
        ) {
            didAutoPromptBiometric = true
            vaultManager.authenticateWithBiometric(
                activity = fragmentActivity,
                title = strings.vaultTitle,
                subtitle = "Verify your fingerprint to unlock Private Lock Folder",
                negativeButtonText = "Use Passcode"
            ) { ok, err ->
                if (!ok && !err.isNullOrBlank()) {
                    errorText = err
                }
            }
        }
    }

    if (!vaultState.isConfigured) {
        VaultSetupFlow(
            isBiometricAvailable = vaultState.isBiometricHardwareAvailable,
            errorText = errorText,
            onClearError = { errorText = null },
            onCompleteSetup = { method, secret, enableFp ->
                onSetupVault(method, secret, enableFp) { res ->
                    res.onFailure { errorText = it.localizedMessage ?: "Setup failed" }
                }
            }
        )
    } else {
        VaultUnlockFlow(
            vaultState = vaultState,
            errorText = errorText,
            onClearError = { errorText = null },
            onSubmitSecret = { secret ->
                onAuthenticate(secret) { res ->
                    res.onFailure { errorText = it.localizedMessage ?: "Incorrect credential" }
                }
            },
            onTriggerFingerprint = {
                if (fragmentActivity != null) {
                    vaultManager.authenticateWithBiometric(
                        activity = fragmentActivity,
                        title = strings.vaultTitle,
                        subtitle = "Verify your fingerprint to unlock Private Lock Folder",
                        negativeButtonText = "Use Passcode"
                    ) { ok, err ->
                        if (!ok && !err.isNullOrBlank()) {
                            errorText = err
                        }
                    }
                }
            },
            onOpenRecoveryPolicy = { showRecoveryPolicyDialog = true }
        )
    }

    if (showRecoveryPolicyDialog) {
        VaultRecoveryPolicyDialog(
            onDismiss = { showRecoveryPolicyDialog = false },
            onConfirmFullReset = {
                showRecoveryPolicyDialog = false
                onResetVaultConfirmed()
            }
        )
    }
}

@Composable
private fun VaultSetupFlow(
    isBiometricAvailable: Boolean,
    errorText: String?,
    onClearError: () -> Unit,
    onCompleteSetup: (VaultLockMethod, String, Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedMethod by remember { mutableStateOf(VaultLockMethod.PIN) }
    var firstSecret by remember { mutableStateOf("") }
    var confirmSecret by remember { mutableStateOf("") }
    var isConfirmStep by remember { mutableStateOf(false) }
    var enableFingerprint by remember { mutableStateOf(isBiometricAvailable) }
    var localError by remember { mutableStateOf<String?>(null) }

    val displayError = localError ?: errorText

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Vault Shield Header
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
        }

        Text(
            text = strings.vaultSetupTitle,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        // Data Safety / Uninstall Warning Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = WarmAmber.copy(alpha = 0.14f),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, WarmAmber.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = WarmAmber, modifier = Modifier.size(20.dp))
                Text(
                    text = strings.vaultUninstallWarning,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Security Method Selector (PIN 6-16 | Pattern | Alphabet Password)
        if (!isConfirmStep) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    VaultLockMethod.PIN to strings.vaultPinMethod,
                    VaultLockMethod.PATTERN to strings.vaultPatternMethod,
                    VaultLockMethod.ALPHABET_PASSWORD to strings.vaultPasswordMethod
                ).forEach { (method, label) ->
                    FilterChip(
                        selected = selectedMethod == method,
                        onClick = {
                            selectedMethod = method
                            firstSecret = ""
                            confirmSecret = ""
                            localError = null
                            onClearError()
                        },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vault_method_${method.code}")
                    )
                }
            }
        }

        Text(
            text = if (isConfirmStep) {
                "Confirm your ${selectedMethod.name.lowercase().replace('_', ' ')}"
            } else {
                when (selectedMethod) {
                    VaultLockMethod.PIN -> "Create a 6 to 16 digit PIN"
                    VaultLockMethod.PATTERN -> "Draw a pattern connecting at least 4 dots"
                    VaultLockMethod.ALPHABET_PASSWORD -> "Create an alphabet password (A–Z / a–z, optional 0–9, min 6 chars)"
                }
            },
            style = MaterialTheme.typography.titleSmall,
            color = CyberCyan,
            textAlign = TextAlign.Center
        )

        if (displayError != null) {
            Text(
                text = displayError,
                color = AlertCrimson,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }

        // Credential Input Area
        when (selectedMethod) {
            VaultLockMethod.PIN -> {
                val value = if (isConfirmStep) confirmSecret else firstSecret
                PinKeypadInput(
                    pin = value,
                    submitLabel = if (isConfirmStep) "Save Lock" else "Next",
                    onPinChange = { next ->
                        localError = null
                        onClearError()
                        if (isConfirmStep) confirmSecret = next else firstSecret = next
                    },
                    onSubmit = {
                        if (!isConfirmStep) {
                            val err = VaultCredentialValidator.validatePin(firstSecret)
                            if (err != null) {
                                localError = err
                            } else {
                                isConfirmStep = true
                            }
                        } else {
                            if (confirmSecret != firstSecret) {
                                localError = "PINs do not match. Please try again."
                                confirmSecret = ""
                            } else {
                                onCompleteSetup(VaultLockMethod.PIN, firstSecret, enableFingerprint)
                            }
                        }
                    }
                )
            }

            VaultLockMethod.PATTERN -> {
                PatternLockPad(
                    onPatternCompleted = { nodes ->
                        localError = null
                        onClearError()
                        val err = VaultCredentialValidator.validatePattern(nodes)
                        if (err != null) {
                            localError = err
                        } else {
                            val encoded = VaultCredentialValidator.encodePattern(nodes)
                            if (!isConfirmStep) {
                                firstSecret = encoded
                                isConfirmStep = true
                            } else if (encoded != firstSecret) {
                                localError = "Patterns did not match. Draw again."
                            } else {
                                onCompleteSetup(VaultLockMethod.PATTERN, encoded, enableFingerprint)
                            }
                        }
                    }
                )
            }

            VaultLockMethod.ALPHABET_PASSWORD -> {
                val value = if (isConfirmStep) confirmSecret else firstSecret
                AlphabetPasswordInput(
                    password = value,
                    submitLabel = if (isConfirmStep) "Save Lock" else "Next",
                    onPasswordChange = { next ->
                        localError = null
                        onClearError()
                        if (isConfirmStep) confirmSecret = next else firstSecret = next
                    },
                    onSubmit = {
                        if (!isConfirmStep) {
                            val err = VaultCredentialValidator.validateAlphabetPassword(firstSecret)
                            if (err != null) {
                                localError = err
                            } else {
                                isConfirmStep = true
                            }
                        } else {
                            if (confirmSecret != firstSecret) {
                                localError = "Passwords do not match."
                                confirmSecret = ""
                            } else {
                                onCompleteSetup(VaultLockMethod.ALPHABET_PASSWORD, firstSecret, enableFingerprint)
                            }
                        }
                    }
                )
            }
        }

        if (isConfirmStep) {
            TextButton(onClick = {
                isConfirmStep = false
                firstSecret = ""
                confirmSecret = ""
                localError = null
            }) {
                Text("Start Over", color = CyberCyan)
            }
        }

        if (isBiometricAvailable) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(26.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.vaultFingerprintLabel, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Unlock quickly with fingerprint (passcode remains your fallback).",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enableFingerprint,
                        onCheckedChange = { enableFingerprint = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = NeonViolet, checkedThumbColor = Color.White),
                        modifier = Modifier.testTag("vault_setup_fp_switch")
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultUnlockFlow(
    vaultState: VaultUiState,
    errorText: String?,
    onClearError: () -> Unit,
    onSubmitSecret: (String) -> Unit,
    onTriggerFingerprint: () -> Unit,
    onOpenRecoveryPolicy: () -> Unit
) {
    val strings = LocalAppStrings.current
    var inputSecret by remember(vaultState.lockMethod) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple)))
                .border(2.dp, CyberCyan.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = strings.vaultTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = strings.vaultSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (errorText != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AlertCrimson.copy(alpha = 0.16f),
                modifier = Modifier.border(0.8.dp, AlertCrimson, RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = errorText,
                    color = AlertCrimson,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        when (vaultState.lockMethod) {
            VaultLockMethod.PIN -> {
                PinKeypadInput(
                    pin = inputSecret,
                    submitLabel = strings.vaultUnlockButton,
                    onPinChange = {
                        onClearError()
                        inputSecret = it
                    },
                    onSubmit = {
                        val attempt = inputSecret
                        inputSecret = ""
                        onSubmitSecret(attempt)
                    }
                )
            }

            VaultLockMethod.PATTERN -> {
                Text("Draw your unlock pattern", fontSize = 12.sp, color = CyberCyan)
                PatternLockPad(
                    onPatternCompleted = { nodes ->
                        onClearError()
                        onSubmitSecret(VaultCredentialValidator.encodePattern(nodes))
                    }
                )
            }

            VaultLockMethod.ALPHABET_PASSWORD -> {
                AlphabetPasswordInput(
                    password = inputSecret,
                    submitLabel = strings.vaultUnlockButton,
                    onPasswordChange = {
                        onClearError()
                        inputSecret = it
                    },
                    onSubmit = {
                        val attempt = inputSecret
                        inputSecret = ""
                        onSubmitSecret(attempt)
                    }
                )
            }
        }

        if (vaultState.fingerprintEnabled && vaultState.isBiometricHardwareAvailable) {
            OutlinedButton(
                onClick = onTriggerFingerprint,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_fingerprint_btn")
            ) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.vaultFingerprintLabel, color = CyberCyan, fontWeight = FontWeight.Bold)
            }
        }

        TextButton(
            onClick = onOpenRecoveryPolicy,
            modifier = Modifier.testTag("vault_forgot_policy_btn")
        ) {
            Text(strings.vaultForgotPolicy, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PinKeypadInput(
    pin: String,
    submitLabel: String,
    onPinChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Masked PIN display + length indicator (6–16 digits)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonViolet.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (pin.isEmpty()) "• • • • • •" else "● ".repeat(pin.length).trim(),
                    fontFamily = MonoFontFamily,
                    fontSize = 20.sp,
                    color = if (pin.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else CyberCyan,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${pin.length} / 6–16 digits",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("C", "0", "DEL")
        )
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { key ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(64.dp)
                            .border(1.dp, NeonViolet.copy(alpha = 0.35f), CircleShape)
                            .clip(CircleShape)
                            .clickable {
                                when (key) {
                                    "C" -> onPinChange("")
                                    "DEL" -> if (pin.isNotEmpty()) onPinChange(pin.dropLast(1))
                                    else -> if (pin.length < 16) onPinChange(pin + key)
                                }
                            }
                            .testTag("pin_key_$key")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (key == "DEL") {
                                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", tint = CyberCyan)
                            } else {
                                Text(
                                    text = key,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onSubmit,
            enabled = pin.length in 6..16,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("pin_submit_btn")
        ) {
            Text(submitLabel, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AlphabetPasswordInput(
    password: String,
    submitLabel: String,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = password,
            onValueChange = { next ->
                val filtered = next.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }.take(64)
                onPasswordChange(filtered)
            },
            label = { Text("Password (A–Z, a–z, optional 0–9)") },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = "Toggle password visibility"
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vault_password_input")
        )

        Button(
            onClick = onSubmit,
            enabled = password.length >= 6,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("vault_password_submit_btn")
        ) {
            Text(submitLabel, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Real Android-style interactive 3x3 Pattern Lock Pad with touch dragging,
 * intermediate dot interpolation (e.g. 0->2 automatically connects 1), and neon glow trail.
 */
@Composable
fun PatternLockPad(
    onPatternCompleted: (List<Int>) -> Unit
) {
    var selectedNodes by remember { mutableStateOf<List<Int>>(emptyList()) }
    var dragPoint by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = Modifier
            .size(260.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF120F24))
            .border(1.2.dp, NeonViolet.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            .pointerInput(Unit) {
                val centers = List(9) { idx ->
                    val r = idx / 3
                    val c = idx % 3
                    val stepX = size.width / 3f
                    val stepY = size.height / 3f
                    Offset(stepX * (c + 0.5f), stepY * (r + 0.5f))
                }
                val hitRadius = (size.width / 6f) * 0.72f

                fun tryAddNode(pos: Offset) {
                    val hitIdx = centers.indexOfFirst { center ->
                        hypot(pos.x - center.x, pos.y - center.y) <= hitRadius
                    }
                    if (hitIdx >= 0 && hitIdx !in selectedNodes) {
                        val last = selectedNodes.lastOrNull()
                        val toAdd = mutableListOf<Int>()
                        if (last != null) {
                            val mid = intermediatePatternNode(last, hitIdx)
                            if (mid != null && mid !in selectedNodes) {
                                toAdd.add(mid)
                            }
                        }
                        toAdd.add(hitIdx)
                        selectedNodes = selectedNodes + toAdd
                    }
                }

                detectDragGestures(
                    onDragStart = { start ->
                        selectedNodes = emptyList()
                        dragPoint = start
                        tryAddNode(start)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragPoint = change.position
                        tryAddNode(change.position)
                    },
                    onDragEnd = {
                        dragPoint = null
                        if (selectedNodes.isNotEmpty()) {
                            val finished = selectedNodes
                            selectedNodes = emptyList()
                            onPatternCompleted(finished)
                        }
                    },
                    onDragCancel = {
                        dragPoint = null
                        selectedNodes = emptyList()
                    }
                )
            }
            .testTag("vault_pattern_pad")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centers = List(9) { idx ->
                val r = idx / 3
                val c = idx % 3
                val stepX = size.width / 3f
                val stepY = size.height / 3f
                Offset(stepX * (c + 0.5f), stepY * (r + 0.5f))
            }

            // Draw connecting lines
            for (i in 0 until selectedNodes.size - 1) {
                val a = centers[selectedNodes[i]]
                val b = centers[selectedNodes[i + 1]]
                drawLine(
                    color = CyberCyan,
                    start = a,
                    end = b,
                    strokeWidth = 9f,
                    cap = StrokeCap.Round
                )
            }
            // Active drag line
            val curDrag = dragPoint
            if (selectedNodes.isNotEmpty() && curDrag != null) {
                drawLine(
                    color = NeonViolet.copy(alpha = 0.8f),
                    start = centers[selectedNodes.last()],
                    end = curDrag,
                    strokeWidth = 7f,
                    cap = StrokeCap.Round
                )
            }

            // Draw 9 dots
            centers.forEachIndexed { idx, center ->
                val isSelected = idx in selectedNodes
                if (isSelected) {
                    drawCircle(
                        color = NeonViolet.copy(alpha = 0.28f),
                        radius = 34f,
                        center = center
                    )
                }
                drawCircle(
                    color = if (isSelected) CyberCyan else Color.White.copy(alpha = 0.45f),
                    radius = if (isSelected) 15f else 11f,
                    center = center
                )
            }
        }
    }
}

private fun intermediatePatternNode(a: Int, b: Int): Int? {
    val r1 = a / 3
    val c1 = a % 3
    val r2 = b / 3
    val c2 = b % 3
    if ((r1 + r2) % 2 == 0 && (c1 + c2) % 2 == 0) {
        val midR = (r1 + r2) / 2
        val midC = (c1 + c2) / 2
        val mid = midR * 3 + midC
        if (mid != a && mid != b) return mid
    }
    return null
}

@Composable
private fun VaultRecoveryPolicyDialog(
    onDismiss: () -> Unit,
    onConfirmFullReset: () -> Unit
) {
    var confirmResetStep by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151229),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Password Recovery & Data Safety Policy", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "• Your Lock Folder videos are encrypted locally using Android Keystore AES-256-GCM and your credential is hashed with PBKDF2.\n" +
                        "• Because MS Player stores NO cloud backdoor and NEVER saves your plaintext password, a forgotten PIN/Pattern/Password cannot be recovered.\n" +
                        "• Uninstalling MS Player or clearing app storage permanently erases encrypted vault files.\n" +
                        "• If you permanently forgot your passcode, you may choose to reset Lock Folder below (this erases encrypted vault files only with your explicit confirmation).",
                    fontSize = 12.5.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
                if (confirmResetStep == 1) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AlertCrimson.copy(alpha = 0.18f),
                        modifier = Modifier.border(1.dp, AlertCrimson, RoundedCornerShape(10.dp))
                    ) {
                        Text(
                            text = "WARNING: Tap 'Erase & Reset Vault' to permanently delete all encrypted files inside Lock Folder and create a new lock.",
                            fontSize = 12.sp,
                            color = AlertCrimson,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (confirmResetStep == 0) {
                TextButton(onClick = { confirmResetStep = 1 }) {
                    Text("Reset Vault...", color = AlertCrimson)
                }
            } else {
                Button(
                    onClick = onConfirmFullReset,
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson)
                ) {
                    Text("Erase & Reset Vault")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CyberCyan)
            }
        }
    )
}
