package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState
import com.example.ui.viewmodel.NavTab

@Composable
fun DashboardScreen(
    uiState: MainUiState,
    onNavigateTab: (NavTab) -> Unit,
    onSelectBatchAndGo: (String, NavTab) -> Unit,
    onConnectOrSync: () -> Unit,
    onOpenSyncSheet: () -> Unit,
    onToggleOfflineFiling: (Boolean) -> Unit,
    onUpdateDataLimitMb: (Int) -> Unit,
    onResetDailyDataUsage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val user = uiState.currentUser ?: return
    val ws = uiState.workspace

    val openIssuesCount = ws.issues.count { it.status != IssueStatus.RESOLVED }
    val verifiedPolesCount = ws.finalInspections.count { it.isComplete && !it.hasDefects }
    val defectPolesCount = ws.finalInspections.count { it.hasDefects }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Welcome Header Banner
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_grid_1796514418950),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xE608273E), Color(0xA60F3D5E))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TechCodeChip(
                                text = user.role.label.uppercase(),
                                containerColor = Color(0xFFF59E0B),
                                contentColor = Color(0xFF0F1D2C)
                            )
                            Text(
                                text = "${user.enabledModules.size} Modules Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                        Column {
                            Text(
                                text = "Welcome, ${user.fullName}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pole Correctness Report System • Command Overview",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }
            }
        }

        // Google Sync Status Strip
        item {
            GoogleSyncBanner(
                isConnected = uiState.isGoogleConnected,
                isSyncing = uiState.isSyncing,
                hasPendingSync = uiState.hasAnyPendingOfflineData,
                lastSyncedAt = ws.lastSyncedAt,
                onConnectOrSync = onConnectOrSync,
                onOpenSyncSheet = onOpenSyncSheet
            )
        }

        // Daily App Data Usage Monitor (for limited mobile data allocations)
        item {
            DailyDataUsageCard(
                usage = uiState.dataUsage,
                networkTransportLabel = uiState.networkTransportLabel,
                isDeviceOnline = uiState.isDeviceOnline,
                onUpdateLimitMb = onUpdateDataLimitMb,
                onResetToday = onResetDailyDataUsage
            )
        }

        // Offline Filing & Pending Sync Queue (shown when offline, in offline filing mode, or items queued)
        if (uiState.offlineFilingMode || !uiState.isDeviceOnline || uiState.hasAnyPendingOfflineData) {
            item {
                OfflineFilingControlCard(
                    offlineFilingMode = uiState.offlineFilingMode,
                    isDeviceOnline = uiState.isDeviceOnline,
                    networkTransportLabel = uiState.networkTransportLabel,
                    isGoogleConnected = uiState.isGoogleConnected,
                    isSyncing = uiState.isSyncing,
                    hasPendingSync = ws.hasPendingSync,
                    pendingPhotoUploadsCount = uiState.pendingPhotoUploadsCount,
                    dailyUsageLabel = "${uiState.dataUsage.totalFormatted} / ${uiState.dataUsage.dailyLimitMb} MB",
                    onToggleOfflineFiling = onToggleOfflineFiling,
                    onManualPushSync = onConnectOrSync
                )
            }
        }

        // 2x2 Engineering KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "Project Sites",
                        value = ws.projects.size.toString(),
                        subtitle = "${ws.batches.size} batches",
                        icon = Icons.Filled.Domain,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Total Poles",
                        value = ws.poles.size.toString(),
                        subtitle = "${ws.fieldUpdates.size} field logs",
                        icon = Icons.Filled.ElectricBolt,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard(
                        title = "Open Issues",
                        value = openIssuesCount.toString(),
                        subtitle = "${ws.issues.size} total logged",
                        icon = Icons.Filled.Warning,
                        accentColor = if (openIssuesCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        title = "Final Verified",
                        value = verifiedPolesCount.toString(),
                        subtitle = if (defectPolesCount > 0) "$defectPolesCount with defects" else "Rev 2022Jan25",
                        icon = Icons.Filled.Verified,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Modular Quick Actions
        item {
            Text("Authorized Modules", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (user.hasModule(AppModule.PWG_PROJECTS)) {
                    QuickActionTile(
                        label = "PWG Setup",
                        icon = Icons.Filled.Engineering,
                        onClick = { onNavigateTab(NavTab.PWG_SETUP) },
                        modifier = Modifier.weight(1f).testTag("dash_action_pwg")
                    )
                }
                if (user.hasModule(AppModule.PCO_FIELD_UPDATES)) {
                    QuickActionTile(
                        label = "Field PCO",
                        icon = Icons.Filled.CameraAlt,
                        onClick = { onNavigateTab(NavTab.PCO_FIELD) },
                        modifier = Modifier.weight(1f).testTag("dash_action_pco")
                    )
                }
                if (user.hasModule(AppModule.ISSUE_MONITORING)) {
                    QuickActionTile(
                        label = "Issues ($openIssuesCount)",
                        icon = Icons.Filled.ReportProblem,
                        onClick = { onNavigateTab(NavTab.ISSUES) },
                        modifier = Modifier.weight(1f).testTag("dash_action_issues")
                    )
                }
                if (user.hasModule(AppModule.FINAL_INSPECTION)) {
                    QuickActionTile(
                        label = "Final Pass",
                        icon = Icons.Filled.FactCheck,
                        onClick = { onNavigateTab(NavTab.FINAL_REPORT) },
                        modifier = Modifier.weight(1f).testTag("dash_action_final")
                    )
                }
                if (user.hasModule(AppModule.POLE_AUDIT)) {
                    QuickActionTile(
                        label = "Pole Audit",
                        icon = Icons.Filled.Rule,
                        onClick = { onNavigateTab(NavTab.POLE_AUDIT) },
                        modifier = Modifier.weight(1f).testTag("dash_action_audit")
                    )
                }
            }
        }

        // Direct Google Workspace Web Shortcuts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        openExternalUrl(context, "https://docs.google.com/spreadsheets/d/${ws.spreadsheetId}/edit")
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_gsheet_web_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open GSheet DB", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        openExternalUrl(context, "https://drive.google.com/drive/folders/${ws.driveFolderId}")
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_gdrive_web_btn")
                ) {
                    Icon(Icons.Filled.FolderShared, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Drive Vault", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (ws.webPortalUrl.isNotBlank() && (user.hasModule(AppModule.PWG_PROJECTS) || user.hasModule(AppModule.ACCOUNT_MANAGEMENT))) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { openExternalUrl(context, ws.webPortalUrl) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_web_portal_btn")
                ) {
                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open PWG & Admin Web Portal")
                }
            }
        }

        // Active Batches Section
        item {
            Text("Project Batches & Meralco Status", style = MaterialTheme.typography.titleMedium)
        }

        if (ws.batches.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Assignment,
                    title = "No Project Batches Yet",
                    subtitle = if (user.hasModule(AppModule.PWG_PROJECTS)) {
                        "Create a Project Site, Batch Number (e.g. PRS-1), and linked PCA Numbers in PWG Setup."
                    } else {
                        "Pull the latest database from Google Sheets or wait for a PWG Engineer to assign a batch."
                    },
                    actionLabel = if (user.hasModule(AppModule.PWG_PROJECTS)) "Open PWG Setup" else "Pull from Sheets",
                    onAction = {
                        if (user.hasModule(AppModule.PWG_PROJECTS)) onNavigateTab(NavTab.PWG_SETUP)
                        else onConnectOrSync()
                    }
                )
            }
        } else {
            items(ws.batches, key = { it.id }) { batch ->
                val project = ws.projects.firstOrNull { it.id == batch.projectId }
                val batchPoles = ws.poles.filter { it.batchId == batch.id }
                val inspected = ws.finalInspections.count { it.batchId == batch.id && it.isComplete }
                val progress = if (batchPoles.isEmpty()) 0f else inspected.toFloat() / batchPoles.size.toFloat()

                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val target = when {
                                user.hasModule(AppModule.PCO_FIELD_UPDATES) -> NavTab.PCO_FIELD
                                user.hasModule(AppModule.PWG_PROJECTS) -> NavTab.PWG_SETUP
                                else -> NavTab.FINAL_REPORT
                            }
                            onSelectBatchAndGo(batch.id, target)
                        },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TechCodeChip(text = batch.batchNumber)
                                Text(
                                    text = project?.siteName ?: batch.siteCode,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(
                                label = if (batch.meralcoStartDate.isNotBlank()) "Meralco: ${batch.meralcoStartDate}" else "Start Untagged",
                                color = if (batch.meralcoStartDate.isNotBlank()) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                containerColor = if (batch.meralcoStartDate.isNotBlank()) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "PCAs: ${batch.pcaNumbers.joinToString(", ").ifBlank { "None linked yet" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = batch.assignmentSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = "${batchPoles.size} poles registered • $inspected final inspections completed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // About & Disclosure Footer Card
        item {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("about_disclosure_card"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "About",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("About Pole Report", style = MaterialTheme.typography.titleSmall)
                        }
                        TechCodeChip(text = "v${BuildConfig.VERSION_NAME}")
                    }
                    Text(
                        text = "Created By: Engr Louie Sarmiento - 2026",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Disclosure: Created Using AI Vibe Coding",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = accentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.heightIn(min = 68.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
