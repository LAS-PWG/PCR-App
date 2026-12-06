package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.PhotoWatermarkEngine
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState

@Composable
fun IssuesScreen(
    uiState: MainUiState,
    onReportIssue: (
        pole: PoleSpec,
        batch: ProjectBatch?,
        category: WorkCategory,
        severity: IssueSeverity,
        title: String,
        description: String,
        photoUri: Uri?
    ) -> Unit,
    onUpdateIssueStatus: (issueId: String, newStatus: IssueStatus, resolutionNotes: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val user = uiState.currentUser ?: return
    val ws = uiState.workspace
    val canResolve = user.role == AppRole.ADMIN || user.role == AppRole.PWG_ENGINEER || user.hasModule(AppModule.PWG_PROJECTS)

    var statusFilter by remember { mutableStateOf<IssueStatus?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var resolvingIssue by remember { mutableStateOf<PoleIssue?>(null) }
    var previewPhoto by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    val filteredIssues = remember(ws.issues, statusFilter) {
        ws.issues.filter { statusFilter == null || it.status == statusFilter }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (ws.poles.isNotEmpty() && user.role != AppRole.VIEWER) {
                ExtendedFloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    icon = { Icon(Icons.Filled.ReportProblem, contentDescription = null) },
                    text = { Text("Log Issue") },
                    modifier = Modifier.testTag("issues_log_fab")
                )
            }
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
                    Text("Pole Issue Monitoring", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Separate field issue tracker for PWG Engineers to address encroachment, leaning poles, or installation defects.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            label = { Text("All (${ws.issues.size})") }
                        )
                    }
                    items(IssueStatus.entries) { st ->
                        val count = ws.issues.count { it.status == st }
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text("${st.label} ($count)") }
                        )
                    }
                }
            }

            if (filteredIssues.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.CheckCircle,
                        title = "No Issues in This View",
                        subtitle = if (ws.poles.isEmpty()) {
                            "Register poles in PWG Setup before logging field issues."
                        } else {
                            "All poles look clear! PCO inspectors can log field issues with watermarked photos anytime."
                        }
                    )
                }
            } else {
                items(filteredIssues, key = { it.id }) { issue ->
                    IssueCard(
                        issue = issue,
                        canResolve = canResolve,
                        onAddressClick = { resolvingIssue = issue },
                        onPreviewPhoto = {
                            previewPhoto = Triple(issue.photoLocalPath, issue.photoUrl, "Issue • Pole ${issue.poleNumber}")
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        ReportIssueDialog(
            poles = ws.poles,
            initialPole = ws.poles.firstOrNull { it.id == uiState.selectedPoleId } ?: ws.poles.firstOrNull(),
            canUseCamera = user.hasModule(AppModule.CAMERA_DRIVE_UPLOAD),
            onSubmit = { pole, cat, sev, title, desc, uri ->
                val batch = ws.batches.firstOrNull { it.id == pole.batchId }
                onReportIssue(pole, batch, cat, sev, title, desc, uri)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    resolvingIssue?.let { issue ->
        ResolveIssueDialog(
            issue = issue,
            onConfirm = { newStatus, notes ->
                onUpdateIssueStatus(issue.id, newStatus, notes)
                resolvingIssue = null
            },
            onDismiss = { resolvingIssue = null }
        )
    }

    previewPhoto?.let { (local, url, title) ->
        FullPhotoDialog(localPath = local, driveUrl = url, title = title, context = context, onDismiss = { previewPhoto = null })
    }
}

@Composable
private fun IssueCard(
    issue: PoleIssue,
    canResolve: Boolean,
    onAddressClick: () -> Unit,
    onPreviewPhoto: () -> Unit
) {
    val (statusColor, statusBg) = when (issue.status) {
        IssueStatus.OPEN -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer
        IssueStatus.IN_REVIEW -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.secondaryContainer
        IssueStatus.RESOLVED -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TechCodeChip(text = "POLE ${issue.poleNumber}")
                    TechCodeChip(
                        text = issue.severity.label.uppercase(),
                        containerColor = statusBg,
                        contentColor = statusColor
                    )
                }
                StatusPill(label = issue.status.label, color = statusColor, containerColor = statusBg)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(issue.title, style = MaterialTheme.typography.titleMedium)
                    Text(issue.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (issue.description.isNotBlank()) {
                        Text(issue.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Reported by ${issue.reportedBy} • ${issue.reportedAt}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (issue.photoLocalPath.isNotBlank() || issue.photoUrl.isNotBlank()) {
                    PhotoPreviewThumbnail(
                        localPath = issue.photoLocalPath,
                        driveUrl = issue.photoUrl,
                        caption = "Evidence",
                        onOpenFull = onPreviewPhoto
                    )
                }
            }

            if (issue.resolutionNotes.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("PWG Engineering Action", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(issue.resolutionNotes, style = MaterialTheme.typography.bodySmall)
                        if (issue.resolvedBy.isNotBlank()) {
                            Text("Resolved by ${issue.resolvedBy} • ${issue.resolvedAt}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (canResolve && issue.status != IssueStatus.RESOLVED) {
                Button(
                    onClick = onAddressClick,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("resolve_issue_btn_${issue.id}")
                ) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PWG Action / Resolve Issue")
                }
            }
        }
    }
}

@Composable
fun ReportIssueDialog(
    poles: List<PoleSpec>,
    initialPole: PoleSpec?,
    canUseCamera: Boolean,
    onSubmit: (PoleSpec, WorkCategory, IssueSeverity, String, String, Uri?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedPole by remember { mutableStateOf(initialPole ?: poles.firstOrNull()) }
    var category by remember { mutableStateOf(WorkCategory.LOCATION_ENCROACHMENT) }
    var severity by remember { mutableStateOf(IssueSeverity.HIGH) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var capturedUri by remember { mutableStateOf<Uri?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) capturedUri = pendingCaptureUri
    }
    val launchCam: () -> Unit = {
        val (uri, _) = PhotoWatermarkEngine.createCameraCaptureUri(context)
        pendingCaptureUri = uri
        takePicture.launch(uri)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchCam()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report Pole Issue") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (poles.size > 1) {
                    Text("Pole", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(poles, key = { it.id }) { pole ->
                            FilterChip(
                                selected = selectedPole?.id == pole.id,
                                onClick = { selectedPole = pole },
                                label = { Text(pole.poleNumber) }
                            )
                        }
                    }
                }
                Text("Category", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WorkCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.shortLabel) }
                        )
                    }
                }
                Text("Severity", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IssueSeverity.entries.forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(sev.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Issue Summary") },
                    placeholder = { Text("e.g. Pole encroaching driveway / leaning") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("issue_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Detailed Observation") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (canUseCamera) {
                    FilledTonalButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                launchCam()
                            } else {
                                permLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (capturedUri != null) "Issue Photo Captured ✓" else "Take Watermarked Issue Photo")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    selectedPole?.let { p -> onSubmit(p, category, severity, title, description, capturedUri) }
                },
                modifier = Modifier.testTag("confirm_report_issue_btn")
            ) { Text("Log Issue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ResolveIssueDialog(
    issue: PoleIssue,
    onConfirm: (IssueStatus, String) -> Unit,
    onDismiss: () -> Unit
) {
    var status by remember { mutableStateOf(IssueStatus.RESOLVED) }
    var notes by remember { mutableStateOf(issue.resolutionNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Address Issue • Pole ${issue.poleNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(issue.title, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(IssueStatus.IN_REVIEW, IssueStatus.RESOLVED).forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("PWG Engineering Action / Resolution Notes") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(status, notes) }) { Text("Update Issue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
