package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState

@Composable
fun AccountsScreen(
    uiState: MainUiState,
    onCreateUser: (fullName: String, username: String, email: String, password: String, role: AppRole, modules: Set<AppModule>) -> Unit,
    onUpdateUserAccess: (userId: String, role: AppRole, active: Boolean, modules: Set<AppModule>) -> Unit,
    onResetPassword: (userId: String, newPassword: String) -> Unit,
    onUpdateWorkspaceIds: (sheetId: String, driveFolderId: String, webPortalUrl: String, githubRepo: String) -> Unit,
    onCheckAppUpdate: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ws = uiState.workspace
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UserAccount?>(null) }
    var resetPasswordUser by remember { mutableStateOf<UserAccount?>(null) }
    var sheetIdInput by remember(ws.spreadsheetId) { mutableStateOf(ws.spreadsheetId) }
    var driveIdInput by remember(ws.driveFolderId) { mutableStateOf(ws.driveFolderId) }
    var portalUrlInput by remember(ws.webPortalUrl) { mutableStateOf(ws.webPortalUrl) }
    var githubRepoInput by remember(ws.githubRepo) { mutableStateOf(ws.githubRepo) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text("New Account") },
                modifier = Modifier.testTag("accounts_add_user_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Accounts & Modular Access", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Manage PWG Engineers, SPE, PE, PCO Site Inspectors (PCO 1 & 2), Access Levels, and per-user feature modules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Role Summary Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val pwgCount = ws.users.count { it.role.isSiteEngineerRole() && it.active }
                    val pcoCount = ws.users.count { it.role == AppRole.PCO_INSPECTOR && it.active }
                    val adminCount = ws.users.count { it.role == AppRole.ADMIN && it.active }
                    TechCodeChip(text = "Admins: $adminCount")
                    TechCodeChip(
                        text = "PWG/SPE/PE: $pwgCount",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    TechCodeChip(
                        text = "PCOs: $pcoCount",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            items(ws.users, key = { it.id }) { account ->
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(
                        1.dp,
                        if (account.active) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(account.fullName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "@${account.username}${if (account.email.isNotBlank()) " • ${account.email}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = if (account.active) account.role.shortLabel else "Deactivated",
                                color = if (account.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                containerColor = if (account.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                            )
                        }

                        Text(
                            text = "Enabled Modules (${account.enabledModules.size}): ${account.enabledModules.joinToString(", ") { it.label }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { editingUser = account },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("edit_user_access_${account.username}")
                            ) {
                                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Role & Modules")
                            }
                            OutlinedButton(
                                onClick = { resetPasswordUser = account },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset PW")
                            }
                        }
                    }
                }
            }

            // Google Sheet & Drive Endpoint Settings
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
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
                            Text("Google Sheets & Drive Endpoints", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onOpenSyncSheet) { Text("Sync Controls") }
                        }
                        OutlinedTextField(
                            value = sheetIdInput,
                            onValueChange = { sheetIdInput = it },
                            label = { Text("Google Spreadsheet ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = driveIdInput,
                            onValueChange = { driveIdInput = it },
                            label = { Text("Google Drive Storage Folder ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = portalUrlInput,
                            onValueChange = { portalUrlInput = it },
                            label = { Text("PWG & Admin Web Portal URL (Apps Script / GitHub Pages)") },
                            placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = githubRepoInput,
                            onValueChange = { githubRepoInput = it },
                            label = { Text("GitHub Repo for APK Updates (owner/repo)") },
                            placeholder = { Text("username/pole-report") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onUpdateWorkspaceIds(sheetIdInput, driveIdInput, portalUrlInput, githubRepoInput) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("Save Endpoints, Portal & GitHub Repo")
                        }
                        OutlinedButton(
                            onClick = onCheckAppUpdate,
                            enabled = !uiState.isCheckingUpdate,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("check_github_update_btn")
                        ) {
                            if (uiState.isCheckingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Check GitHub Releases for APK Update")
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateUserDialog(
            onConfirm = { name, user, email, pw, role, mods ->
                onCreateUser(name, user, email, pw, role, mods)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingUser?.let { acc ->
        EditUserAccessDialog(
            account = acc,
            onConfirm = { role, active, mods ->
                onUpdateUserAccess(acc.id, role, active, mods)
                editingUser = null
            },
            onDismiss = { editingUser = null }
        )
    }

    resetPasswordUser?.let { acc ->
        var newPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resetPasswordUser = null },
            title = { Text("Reset Password • ${acc.fullName}") },
            text = {
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = { Text("New Password (6+ chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onResetPassword(acc.id, newPw)
                    resetPasswordUser = null
                }) { Text("Update Password") }
            },
            dismissButton = { TextButton(onClick = { resetPasswordUser = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CreateUserDialog(
    onConfirm: (String, String, String, String, AppRole, Set<AppModule>) -> Unit,
    onDismiss: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(AppRole.PCO_INSPECTOR) }
    var selectedModules by remember { mutableStateOf(role.defaultModules()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create System Account") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name (e.g. PCO 1 - Juan Cruz)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_user_fullname")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_user_username")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Google Email (optional for auto-match)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (6+ characters)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_user_password")
                )

                Text("Access Level (Role)", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppRole.entries.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = {
                                role = r
                                selectedModules = r.defaultModules()
                            },
                            label = { Text(r.label) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text("Modular Feature Access", style = MaterialTheme.typography.labelLarge)
                AppModule.entries.forEach { mod ->
                    val checked = selectedModules.contains(mod) || role == AppRole.ADMIN
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mod.label, style = MaterialTheme.typography.bodyMedium)
                            Text(mod.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Checkbox(
                            checked = checked,
                            enabled = role != AppRole.ADMIN,
                            onCheckedChange = { isChecked ->
                                selectedModules = if (isChecked) selectedModules + mod else selectedModules - mod
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(fullName, username, email, password, role, selectedModules) },
                modifier = Modifier.testTag("confirm_create_user_btn")
            ) { Text("Create Account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditUserAccessDialog(
    account: UserAccount,
    onConfirm: (AppRole, Boolean, Set<AppModule>) -> Unit,
    onDismiss: () -> Unit
) {
    var role by remember { mutableStateOf(account.role) }
    var active by remember { mutableStateOf(account.active) }
    var modules by remember { mutableStateOf(account.enabledModules.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Access Control • ${account.fullName}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Account Active", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = active, onCheckedChange = { active = it })
                }

                Text("Access Level", style = MaterialTheme.typography.labelLarge)
                AppRole.entries.forEach { r ->
                    FilterChip(
                        selected = role == r,
                        onClick = {
                            role = r
                            modules = r.defaultModules()
                        },
                        label = { Text(r.label) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Modular Permissions", style = MaterialTheme.typography.labelLarge)
                AppModule.entries.forEach { mod ->
                    val enabled = modules.contains(mod) || role == AppRole.ADMIN
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(mod.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = enabled,
                            enabled = role != AppRole.ADMIN,
                            onCheckedChange = { on ->
                                modules = if (on) modules + mod else modules - mod
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(role, active, modules) }) { Text("Save Access") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
