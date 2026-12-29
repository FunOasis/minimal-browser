package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.Scoring
import com.example.core.ToastTone
import com.example.core.VaultCredential
import com.example.data.VaultStatus
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors
import kotlinx.coroutines.launch

@Composable
fun VaultView(
    status: VaultStatus,
    credentials: List<VaultCredential>,
    neverSaveHosts: List<String>,
    onBack: () -> Unit,
    onSetup: suspend (String) -> Boolean,
    onUnlock: suspend (String) -> Boolean,
    onLock: () -> Unit,
    onResetVault: () -> Unit,
    onRemoveNeverSaveHost: (String) -> Unit,
    onSave: suspend (String, String, String, VaultCredential?) -> Unit,
    onRemove: suspend (String, String) -> Unit,
    onClearAll: suspend () -> Unit,
    onNotify: (String, ToastTone) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var masterInput by remember { mutableStateOf("") }
    var masterConfirm by remember { mutableStateOf("") }
    var showMaster by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authBusy by remember { mutableStateOf(false) }

    var editingCred by remember { mutableStateOf<VaultCredential?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editHost by remember { mutableStateOf("") }
    var editUser by remember { mutableStateOf("") }
    var editPass by remember { mutableStateOf("") }
    var showEditPass by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<VaultCredential?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    val filtered = remember(credentials, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) credentials else credentials.filter {
            it.host.lowercase().contains(q) || it.username.lowercase().contains(q)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MbColors.AccentBorder,
        unfocusedBorderColor = MbColors.GlassBorder,
        focusedTextColor = MbColors.TextPrimary,
        unfocusedTextColor = MbColors.TextPrimary,
        focusedPlaceholderColor = MbColors.TextTertiary,
        unfocusedPlaceholderColor = MbColors.TextTertiary,
        cursorColor = MbColors.Accent
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MbColors.Black)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIconButton(onClick = onBack, tag = "vault_back_button") {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = stringResource(R.string.label_vault),
                color = MbColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (status == VaultStatus.UNLOCKED) {
                if (credentials.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text("Clear all", color = MbColors.Danger, fontSize = 13.sp)
                    }
                }
                GlassIconButton(onClick = {
                    query = ""
                    onLock()
                }, tag = "vault_lock_button") {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = stringResource(R.string.cd_lock_vault),
                        modifier = Modifier.size(17.dp)
                    )
                }
                GlassIconButton(onClick = {
                    editingCred = null
                    editHost = ""
                    editUser = ""
                    editPass = ""
                    showEditPass = false
                    showEditor = true
                }, tag = "vault_add_button") {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_add_credential),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = MbColors.Divider)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = if (status == VaultStatus.UNLOCKED) Alignment.TopCenter else Alignment.Center
        ) {
            when (status) {
                VaultStatus.SETUP -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MbColors.PopupBg,
                        border = BorderStroke(1.dp, MbColors.GlassBorder),
                        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MbColors.AccentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Shield, contentDescription = null, tint = MbColors.Accent, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Create master passphrase", color = MbColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text("AES-256-GCM · Key stays in memory only", color = MbColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Choose a passphrase to encrypt passwords stored on this device. It cannot be recovered if forgotten.",
                                color = MbColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedTextField(
                                value = masterInput,
                                onValueChange = { masterInput = it; authError = null },
                                placeholder = { Text("Master passphrase (min 8 chars)") },
                                singleLine = true,
                                visualTransformation = if (showMaster) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showMaster = !showMaster }) {
                                        Icon(
                                            if (showMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = stringResource(R.string.cd_toggle_password),
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                colors = fieldColors,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("vault_setup_pass_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = masterConfirm,
                                onValueChange = { masterConfirm = it; authError = null },
                                placeholder = { Text("Confirm passphrase") },
                                singleLine = true,
                                visualTransformation = if (showMaster) VisualTransformation.None else PasswordVisualTransformation(),
                                colors = fieldColors,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("vault_setup_confirm_input")
                            )
                            if (authError != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(authError!!, color = MbColors.Danger, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(18.dp))
                            Button(
                                onClick = {
                                    when {
                                        masterInput.length < 8 -> authError = "Passphrase must be at least 8 characters."
                                        masterInput != masterConfirm -> authError = "Passphrases do not match."
                                        else -> {
                                            authBusy = true
                                            scope.launch {
                                                val ok = onSetup(masterInput)
                                                authBusy = false
                                                if (ok) {
                                                    masterInput = ""
                                                    masterConfirm = ""
                                                    showMaster = false
                                                    onNotify("Vault created", ToastTone.SUCCESS)
                                                } else {
                                                    authError = "Could not initialize the vault."
                                                }
                                            }
                                        }
                                    }
                                },
                                enabled = !authBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_create_button")
                            ) {
                                Text(if (authBusy) "Encrypting…" else "Create Vault", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                VaultStatus.LOCKED -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MbColors.PopupBg,
                        border = BorderStroke(1.dp, MbColors.GlassBorder),
                        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MbColors.AccentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MbColors.Accent, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Vault is locked", color = MbColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Enter your master passphrase to unlock", color = MbColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            OutlinedTextField(
                                value = masterInput,
                                onValueChange = { masterInput = it; authError = null },
                                placeholder = { Text("Master passphrase") },
                                singleLine = true,
                                visualTransformation = if (showMaster) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showMaster = !showMaster }) {
                                        Icon(
                                            if (showMaster) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = stringResource(R.string.cd_toggle_password),
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                colors = fieldColors,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("vault_unlock_pass_input")
                            )
                            if (authError != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(authError!!, color = MbColors.Danger, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    if (masterInput.isEmpty()) {
                                        authError = "Enter your master passphrase."
                                    } else {
                                        authBusy = true
                                        scope.launch {
                                            val ok = onUnlock(masterInput)
                                            authBusy = false
                                            if (ok) {
                                                masterInput = ""
                                                showMaster = false
                                                onNotify("Vault unlocked", ToastTone.SUCCESS)
                                            } else {
                                                authError = "Incorrect passphrase. Saved passwords remain intact."
                                            }
                                        }
                                    }
                                },
                                enabled = !authBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_unlock_button")
                            ) {
                                Text(if (authBusy) "Unlocking…" else "Unlock Vault", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = { confirmReset = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Forgot passphrase? Reset vault", color = MbColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }

                VaultStatus.UNLOCKED -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                    ) {
                        SearchPill(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = "Search saved passwords",
                            tag = "vault_search_input"
                        )
                        Spacer(Modifier.height(12.dp))

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (filtered.isEmpty()) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp)) {
                                        EmptyState(
                                            icon = Icons.Filled.Key,
                                            title = if (credentials.isEmpty()) "No saved passwords" else "No matches",
                                            subtitle = if (credentials.isEmpty()) "Encrypted locally with your master passphrase." else null
                                        )
                                    }
                                }
                            } else {
                                items(filtered, key = { "${it.host}|${it.username}" }) { cred ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MbColors.RowBg,
                                        border = BorderStroke(1.dp, MbColors.RowBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    editingCred = cred
                                                    editHost = cred.host
                                                    editUser = cred.username
                                                    editPass = cred.password
                                                    showEditPass = false
                                                    showEditor = true
                                                }
                                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MbColors.AccentSoft),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Filled.Key, contentDescription = null, tint = MbColors.Accent, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(cred.host, color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(cred.username, color = MbColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            IconButton(onClick = { deleteTarget = cred }) {
                                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_remove), tint = MbColors.TextSecondary, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            if (neverSaveHosts.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(16.dp))
                                    HorizontalDivider(color = MbColors.Divider)
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        "NEVER ASK TO SAVE",
                                        color = MbColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                                items(neverSaveHosts, key = { it }) { site ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MbColors.RowBg,
                                        border = BorderStroke(1.dp, MbColors.RowBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(site, color = Color(0xFFD4D4D4), fontSize = 13.sp, fontFamily = JetBrainsMonoFontFamily, modifier = Modifier.weight(1f))
                                            IconButton(onClick = {
                                                onRemoveNeverSaveHost(site)
                                                onNotify("Removed $site", ToastTone.DEFAULT)
                                            }) {
                                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_remove), tint = MbColors.TextSecondary, modifier = Modifier.size(16.dp))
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
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = MbColors.PopupBg,
            title = { Text(if (editingCred == null) "Add password" else "Edit password", color = MbColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editHost,
                        onValueChange = { editHost = it },
                        placeholder = { Text("Site (example.com)") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editUser,
                        onValueChange = { editUser = it },
                        placeholder = { Text("Username or email") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editPass,
                        onValueChange = { editPass = it },
                        placeholder = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showEditPass) VisualTransformation.None else PasswordVisualTransformation(),
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showEditPass = !showEditPass }
                    ) {
                        Checkbox(
                            checked = showEditPass,
                            onCheckedChange = { showEditPass = it },
                            colors = CheckboxDefaults.colors(checkedColor = MbColors.Accent)
                        )
                        Text("Show password", color = MbColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanHost = Scoring.normalizeHostInput(editHost)
                    val u = editUser.trim()
                    if (cleanHost.isEmpty() || !cleanHost.contains('.') || u.isEmpty() || editPass.isEmpty()) {
                        onNotify("Enter valid site, username, and password", ToastTone.DANGER)
                    } else {
                        val prev = editingCred
                        showEditor = false
                        scope.launch {
                            onSave(cleanHost, u, editPass, prev)
                            onNotify("Password saved", ToastTone.SUCCESS)
                        }
                    }
                }) {
                    Text("Save", color = MbColors.Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MbColors.PopupBg,
            title = { Text("Remove credential?", color = MbColors.TextPrimary) },
            text = { Text("${target.username} @ ${target.host}", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        onRemove(target.host, target.username)
                        onNotify("Credential removed", ToastTone.DEFAULT)
                    }
                }) {
                    Text("Remove", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = MbColors.PopupBg,
            title = { Text("Clear saved passwords?", color = MbColors.TextPrimary) },
            text = { Text("All saved passwords will be removed. This cannot be undone.", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { onClearAll() }
                }) {
                    Text("Clear", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = MbColors.PopupBg,
            title = { Text("Reset password vault?", color = MbColors.TextPrimary) },
            text = { Text("This permanently erases all saved passwords on this device so you can set a new master passphrase.", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    masterInput = ""
                    masterConfirm = ""
                    authError = null
                    onResetVault()
                    onNotify("Vault reset", ToastTone.DEFAULT)
                }) {
                    Text("Erase & Reset", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}
