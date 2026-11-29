package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.admin.AdminAuthResult
import com.example.admin.AdminPasswordLength
import com.example.admin.AdminSecurityState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import kotlinx.coroutines.delay

/**
 * Hidden Admin Login & First-Time Owner Setup Dialog.
 *
 * CRITICAL SECURITY BEHAVIOR:
 * - Only opened after exact trigger keyword + manual Search button click in GlobalSearchScreen.
 * - ZERO auto-submit or auto-open when typing 4, 6, or 8 characters.
 * - Authentication runs ONLY when the user manually taps the "Search" button below.
 */
@Composable
fun AdminLoginDialog(
    securityState: AdminSecurityState,
    onDismiss: () -> Unit,
    onSetupPassword: (password: String, confirm: String, length: AdminPasswordLength) -> AdminAuthResult,
    onVerifyLogin: (password: String) -> AdminAuthResult,
    onAuthenticated: () -> Unit
) {
    val isSetupMode = !securityState.isPasswordConfigured
    var selectedLength by remember(securityState.passwordLength) {
        mutableStateOf(securityState.passwordLength)
    }
    var passwordInput by remember { mutableStateOf("") }
    var confirmInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var cooldownRemainingSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(securityState.cooldownUntilMs) {
        while (true) {
            val now = System.currentTimeMillis()
            val remain = if (securityState.cooldownUntilMs > now) {
                ((securityState.cooldownUntilMs - now) + 999L) / 1000L
            } else {
                0L
            }
            cooldownRemainingSec = remain
            if (remain <= 0L) break
            delay(1000L)
        }
    }

    val activeLength = if (isSetupMode) selectedLength else securityState.passwordLength
    val keyboardController = LocalSoftwareKeyboardController.current

    val submitAdminAuth: () -> Unit = {
        if (cooldownRemainingSec <= 0L) {
            keyboardController?.hide()
            val result = if (isSetupMode) {
                onSetupPassword(passwordInput, confirmInput, selectedLength)
            } else {
                onVerifyLogin(passwordInput)
            }
            when (result) {
                is AdminAuthResult.Success -> {
                    passwordInput = ""
                    confirmInput = ""
                    errorMessage = null
                    onAuthenticated()
                }
                is AdminAuthResult.Error -> {
                    errorMessage = result.message
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF121024),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(listOf(NeonViolet, CyberCyan)),
                    shape = RoundedCornerShape(24.dp)
                )
                .testTag("admin_login_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeonViolet.copy(alpha = 0.22f))
                                .border(1.dp, CyberCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isSetupMode) "Owner Admin Setup" else "Admin Verification",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (isSetupMode) {
                                    "Create your secret Alphanumeric Password"
                                } else {
                                    "Enter ${activeLength.length}-char Password & tap Search"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = CyberCyan
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("admin_login_close_btn")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f))
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                if (isSetupMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Select Password Length",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AdminPasswordLength.entries.forEach { option ->
                                FilterChip(
                                    selected = selectedLength == option,
                                    onClick = {
                                        selectedLength = option
                                        passwordInput = passwordInput.take(option.length)
                                        confirmInput = confirmInput.take(option.length)
                                        errorMessage = null
                                    },
                                    label = { Text(option.label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                                        selectedLabelColor = CyberCyan
                                    ),
                                    modifier = Modifier.testTag("admin_setup_len_${option.length}")
                                )
                            }
                        }
                    }
                }

                // Password Input (strictly NO auto-submit on reaching length!)
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isLetterOrDigit() && it.code < 128 }
                            .take(activeLength.length)
                        passwordInput = filtered
                        errorMessage = null
                    },
                    label = {
                        Text(
                            text = if (isSetupMode) {
                                "New Admin Password (${activeLength.length} chars, Letters + Numbers)"
                            } else {
                                "Admin Password (${activeLength.length} chars, Letters + Numbers)"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = CyberCyan) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.testTag("admin_login_toggle_visibility")
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                tint = CyberCyan
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (isSetupMode) ImeAction.Next else ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { if (!isSetupMode) submitAdminAuth() },
                        onDone = { if (!isSetupMode) submitAdminAuth() },
                        onGo = { if (!isSetupMode) submitAdminAuth() },
                        onSend = { if (!isSetupMode) submitAdminAuth() }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    supportingText = {
                        Text(
                            text = "${passwordInput.length}/${activeLength.length} • Must contain both Letters & Numbers (e.g. MS2026)",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { keyEvent ->
                            if (!isSetupMode &&
                                keyEvent.type == KeyEventType.KeyUp &&
                                (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                submitAdminAuth()
                                true
                            } else {
                                false
                            }
                        }
                        .testTag("admin_login_password_input")
                )

                if (isSetupMode) {
                    OutlinedTextField(
                        value = confirmInput,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isLetterOrDigit() && it.code < 128 }
                                .take(activeLength.length)
                            confirmInput = filtered
                            errorMessage = null
                        },
                        label = { Text("Confirm Admin Password") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = NeonViolet) },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { submitAdminAuth() },
                            onDone = { submitAdminAuth() },
                            onGo = { submitAdminAuth() },
                            onSend = { submitAdminAuth() }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonViolet,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyUp &&
                                    (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                                ) {
                                    submitAdminAuth()
                                    true
                                } else {
                                    false
                                }
                            }
                            .testTag("admin_setup_confirm_input")
                    )
                }

                if (cooldownRemainingSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AlertCrimson.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AlertCrimson.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = "Login temporarily locked due to wrong attempts. Try again in ${cooldownRemainingSec}s.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AlertCrimson.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AlertCrimson.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Manual Search Submit Button (also triggered by keyboard Search / ✓ button)
                Button(
                    onClick = submitAdminAuth,
                    enabled = cooldownRemainingSec <= 0L,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonViolet,
                        contentColor = Color.White,
                        disabledContainerColor = Color.White.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("admin_login_search_btn")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSetupMode) "Search & Save Admin Password" else "Search",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
