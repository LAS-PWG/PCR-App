package com.example.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.auth.GoogleAuthHelper
import com.example.data.auth.GoogleAuthOutcome
import com.example.ui.components.GoogleWorkspaceSyncDialog
import com.example.ui.components.openExternalUrl
import com.example.ui.screens.*
import com.example.ui.viewmodel.NavTab
import com.example.ui.viewmodel.PoleReportViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PoleReportApp(
    viewModel: PoleReportViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val snackbarHostState = remember { SnackbarHostState() }
    var showSyncDialog by remember { mutableStateOf(false) }

    val authConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        when (val outcome = GoogleAuthHelper.parseAuthorizationIntent(context, result.data)) {
            is GoogleAuthOutcome.Authorized -> viewModel.onGoogleTokenAcquired(outcome.accessToken)
            is GoogleAuthOutcome.Error -> viewModel.onGoogleAuthError(outcome.message)
            is GoogleAuthOutcome.NeedsConsent -> Unit
        }
    }

    val triggerGoogleAuth: () -> Unit = {
        if (activity != null) {
            GoogleAuthHelper.requestWorkspaceAuthorization(activity) { outcome ->
                when (outcome) {
                    is GoogleAuthOutcome.Authorized -> viewModel.onGoogleTokenAcquired(outcome.accessToken)
                    is GoogleAuthOutcome.NeedsConsent -> {
                        val req = IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build()
                        authConsentLauncher.launch(req)
                    }
                    is GoogleAuthOutcome.Error -> viewModel.onGoogleAuthError(outcome.message)
                }
            }
        } else {
            viewModel.onGoogleAuthError("Activity unavailable for Google OAuth.")
        }
    }

    LaunchedEffect(uiState.snackbarMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.consumeMessages()
        }
    }

    // Persistent Google Workspace sign-in: silently restore OAuth token when device is online
    LaunchedEffect(activity, uiState.isLoading, uiState.isDeviceOnline, uiState.googleEmail) {
        if (activity != null && !uiState.isLoading && uiState.isDeviceOnline && !uiState.isGoogleConnected && uiState.googleEmail.isNotBlank()) {
            GoogleAuthHelper.trySilentWorkspaceAuthorization(activity) { token ->
                viewModel.onSilentGoogleTokenAcquired(token)
            }
        }
    }

    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val currentUser = uiState.currentUser
    if (currentUser == null) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            AuthScreen(
                uiState = uiState,
                onSignIn = viewModel::signInWithCredentials,
                onOpenSyncDialog = { showSyncDialog = true },
                modifier = Modifier.padding(innerPadding)
            )
        }
    } else {
        val tabs = uiState.availableTabs
        val activeTab = if (uiState.selectedTab in tabs) uiState.selectedTab else tabs.firstOrNull() ?: NavTab.DASHBOARD

        // Handle back button to return to Overview tab from secondary module screens
        BackHandler(enabled = activeTab != NavTab.DASHBOARD && NavTab.DASHBOARD in tabs) {
            viewModel.selectTab(NavTab.DASHBOARD)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 680.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = "Pole Correctness Report",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${currentUser.fullName} • ${currentUser.role.shortLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showSyncDialog = true },
                                modifier = Modifier.testTag("topbar_sync_btn")
                            ) {
                                if (uiState.isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = if (uiState.isGoogleConnected) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                        contentDescription = "Google Sheets & Drive sync",
                                        tint = if (uiState.isGoogleConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = { viewModel.signOut() },
                                modifier = Modifier.testTag("topbar_signout_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    if (!useNavRail && tabs.size > 1) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            tabs.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tabLabel(tab)) },
                                    label = {
                                        Text(
                                            text = tabLabel(tab),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail && tabs.size > 1) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            tabs.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tabLabel(tab)) },
                                    label = { Text(tabLabel(tab)) },
                                    modifier = Modifier.testTag("rail_${tab.route}")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (activeTab) {
                            NavTab.DASHBOARD -> DashboardScreen(
                                uiState = uiState,
                                onNavigateTab = viewModel::selectTab,
                                onSelectBatchAndGo = { batchId, tab ->
                                    viewModel.selectBatch(batchId)
                                    viewModel.selectTab(tab)
                                },
                                onConnectOrSync = {
                                    if (uiState.isGoogleConnected) {
                                        if (uiState.hasAnyPendingOfflineData) viewModel.syncPushToSheets()
                                        else viewModel.syncPullFromSheets()
                                    } else {
                                        showSyncDialog = true
                                    }
                                },
                                onOpenSyncSheet = { showSyncDialog = true },
                                onToggleOfflineFiling = viewModel::setOfflineFilingMode,
                                onUpdateDataLimitMb = viewModel::updateDailyDataLimitMb,
                                onResetDailyDataUsage = viewModel::resetDailyDataUsage
                            )

                            NavTab.PWG_SETUP -> PwgProjectsScreen(
                                uiState = uiState,
                                onSelectProject = viewModel::selectProject,
                                onSelectBatch = viewModel::selectBatch,
                                onAddSite = viewModel::addProjectSite,
                                onAddBatch = viewModel::addProjectBatch,
                                onLinkPcas = viewModel::linkPcasToBatch,
                                onUpdateBatchTeam = viewModel::updateBatchTeam,
                                onSavePole = viewModel::addOrUpdatePole,
                                onBulkImportCsv = viewModel::importBulkPolesCsv
                            )

                            NavTab.PCO_FIELD -> PcoFieldScreen(
                                uiState = uiState,
                                onSelectBatch = viewModel::selectBatch,
                                onSelectPole = viewModel::selectPole,
                                onTagMeralcoStart = viewModel::tagMeralcoStartDate,
                                onSubmitFieldUpdate = viewModel::submitFieldUpdateWithPhoto,
                                onReportIssueFromField = viewModel::reportPoleIssue,
                                onToggleOfflineFiling = viewModel::setOfflineFilingMode,
                                onManualPushSync = {
                                    if (uiState.isGoogleConnected) viewModel.syncPushToSheets()
                                    else showSyncDialog = true
                                }
                            )

                            NavTab.ISSUES -> IssuesScreen(
                                uiState = uiState,
                                onReportIssue = viewModel::reportPoleIssue,
                                onUpdateIssueStatus = viewModel::updateIssueStatus
                            )

                            NavTab.FINAL_REPORT -> FinalReportScreen(
                                uiState = uiState,
                                onSelectBatch = viewModel::selectBatch,
                                onSelectPole = viewModel::selectPole,
                                onSaveFinalInspection = viewModel::saveFinalInspection,
                                onExportCsv = { viewModel.exportBatchInspectionCsv(it, isAudit = false) },
                                isAuditMode = false
                            )

                            NavTab.POLE_AUDIT -> FinalReportScreen(
                                uiState = uiState,
                                onSelectBatch = viewModel::selectBatch,
                                onSelectPole = viewModel::selectPole,
                                onSaveFinalInspection = viewModel::savePoleAudit,
                                onExportCsv = { viewModel.exportBatchInspectionCsv(it, isAudit = true) },
                                isAuditMode = true
                            )

                            NavTab.ACCOUNTS -> AccountsScreen(
                                uiState = uiState,
                                onCreateUser = viewModel::createUserAccount,
                                onUpdateUserAccess = viewModel::updateUserAccess,
                                onResetPassword = viewModel::resetUserPassword,
                                onUpdateWorkspaceIds = viewModel::updateWorkspaceIds,
                                onCheckAppUpdate = viewModel::checkForAppUpdate,
                                onOpenSyncSheet = { showSyncDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    uiState.availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdateDialog,
            title = {
                Text(if (update.isUpdateAvailable) "App Update Available (${update.latestTag})" else "App Is Up To Date")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Installed: v${update.currentVersion} • Latest on GitHub: ${update.latestTag}")
                    Text(update.releaseNotes, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                if (update.isUpdateAvailable) {
                    Button(onClick = {
                        openExternalUrl(context, update.downloadUrl)
                        viewModel.dismissUpdateDialog()
                    }) {
                        Text("Download APK")
                    }
                } else {
                    TextButton(onClick = viewModel::dismissUpdateDialog) { Text("OK") }
                }
            },
            dismissButton = {
                if (update.isUpdateAvailable) {
                    TextButton(onClick = viewModel::dismissUpdateDialog) { Text("Later") }
                }
            }
        )
    }

    if (showSyncDialog) {
        GoogleWorkspaceSyncDialog(
            spreadsheetId = uiState.workspace.spreadsheetId,
            driveFolderId = uiState.workspace.driveFolderId,
            isConnected = uiState.isGoogleConnected,
            isAppsScriptConnected = uiState.isAppsScriptConnected,
            isSyncing = uiState.isSyncing,
            googleEmail = uiState.googleEmail,
            lastSyncedAt = uiState.workspace.lastSyncedAt,
            context = context,
            onAuthorizeGoogle = triggerGoogleAuth,
            onPullSheets = { viewModel.syncPullFromSheets() },
            onPushSheets = { viewModel.syncPushToSheets() },
            onDisconnect = viewModel::disconnectGoogle,
            onManualTokenSubmit = viewModel::onGoogleTokenAcquired,
            onDismiss = { showSyncDialog = false }
        )
    }
}

private fun tabLabel(tab: NavTab): String = when (tab) {
    NavTab.DASHBOARD -> "Home"
    NavTab.PWG_SETUP -> "PWG"
    NavTab.PCO_FIELD -> "PCO"
    NavTab.ISSUES -> "Issues"
    NavTab.FINAL_REPORT -> "Final"
    NavTab.POLE_AUDIT -> "Audit"
    NavTab.ACCOUNTS -> "Users"
}

private fun tabIcon(tab: NavTab): ImageVector = when (tab) {
    NavTab.DASHBOARD -> Icons.Filled.Dashboard
    NavTab.PWG_SETUP -> Icons.Filled.Engineering
    NavTab.PCO_FIELD -> Icons.Filled.CameraAlt
    NavTab.ISSUES -> Icons.Filled.ReportProblem
    NavTab.FINAL_REPORT -> Icons.Filled.FactCheck
    NavTab.POLE_AUDIT -> Icons.Filled.Rule
    NavTab.ACCOUNTS -> Icons.Filled.ManageAccounts
}
