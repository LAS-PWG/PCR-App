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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.PhotoWatermarkEngine
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState

@Composable
fun PcoFieldScreen(
    uiState: MainUiState,
    onSelectBatch: (String?) -> Unit,
    onSelectPole: (String?) -> Unit,
    onTagMeralcoStart: (batchId: String, dateStr: String) -> Unit,
    onSubmitFieldUpdate: (
        pole: PoleSpec,
        batch: ProjectBatch?,
        category: WorkCategory,
        status: WorkStatus,
        notes: String,
        photoUri: Uri?
    ) -> Unit,
    onReportIssueFromField: (
        pole: PoleSpec,
        batch: ProjectBatch?,
        category: WorkCategory,
        severity: IssueSeverity,
        title: String,
        description: String,
        photoUri: Uri?
    ) -> Unit,
    onToggleOfflineFiling: (Boolean) -> Unit,
    onManualPushSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val user = uiState.currentUser ?: return
    val ws = uiState.workspace

    var showOnlyAssigned by remember { mutableStateOf(user.role == AppRole.PCO_INSPECTOR) }
    val availableBatches = remember(ws.batches, showOnlyAssigned, user.id) {
        if (showOnlyAssigned) {
            val assigned = ws.batches.filter { it.assignedPcoId == user.id }
            assigned.ifEmpty { ws.batches }
        } else ws.batches
    }
    val selectedBatch = availableBatches.firstOrNull { it.id == uiState.selectedBatchId } ?: availableBatches.firstOrNull()
    val polesInBatch = remember(ws.poles, selectedBatch) {
        if (selectedBatch == null) emptyList() else ws.poles.filter { it.batchId == selectedBatch.id }
    }
    val selectedPole = polesInBatch.firstOrNull { it.id == uiState.selectedPoleId } ?: polesInBatch.firstOrNull()
    val poleUpdates = remember(ws.fieldUpdates, selectedPole) {
        if (selectedPole == null) emptyList() else ws.fieldUpdates.filter { it.poleId == selectedPole.id }.reversed()
    }

    var showStartDateDialog by remember { mutableStateOf(false) }
    var updatingCategory by remember { mutableStateOf<WorkCategory?>(null) }
    var showQuickIssueDialog by remember { mutableStateOf(false) }
    var previewPhoto by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PCO Field Inspector", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Meralco Start Tagging • Multi-Stage Pole Updates • Watermarked Drive Photos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (user.role == AppRole.PCO_INSPECTOR) {
                    FilterChip(
                        selected = showOnlyAssigned,
                        onClick = { showOnlyAssigned = !showOnlyAssigned },
                        label = { Text(if (showOnlyAssigned) "My Assigned" else "All Batches") }
                    )
                }
            }
        }

        // Online / Offline Filing Mode & Pending Sync Queue (Default = Online)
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
                onManualPushSync = onManualPushSync
            )
        }

        // Batch Picker
        if (availableBatches.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Engineering,
                    title = "No Batches Assigned",
                    subtitle = "Pull updates from Google Sheets or ask a PWG Engineer to create and assign a Project Batch."
                )
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableBatches, key = { it.id }) { batch ->
                        FilterChip(
                            selected = selectedBatch?.id == batch.id,
                            onClick = { onSelectBatch(batch.id) },
                            label = { Text("${batch.batchNumber} (${batch.siteCode})") }
                        )
                    }
                }
            }
        }

        // Meralco First Day Banner (Requirement 2a)
        if (selectedBatch != null) {
            item {
                val hasDate = selectedBatch.meralcoStartDate.isNotBlank()
                Surface(
                    color = if (hasDate) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (hasDate) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.EventAvailable, contentDescription = null)
                            Column {
                                Text("Meralco Actual First Day", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (hasDate) "Started: ${selectedBatch.meralcoStartDate}" else "Not yet tagged — tap to record Day 1",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { showStartDateDialog = true },
                            modifier = Modifier.heightIn(min = 44.dp).testTag("tag_meralco_start_btn")
                        ) {
                            Text(if (hasDate) "Edit Date" else "Tag Day 1")
                        }
                    }
                }
            }

            // Pole Picker Row
            item {
                Text("Select Pole (${polesInBatch.size})", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                if (polesInBatch.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.ElectricBolt,
                        title = "No Poles in ${selectedBatch.batchNumber}",
                        subtitle = "PWG Engineers need to upload poles for this batch first."
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(polesInBatch, key = { it.id }) { pole ->
                            FilterChip(
                                selected = selectedPole?.id == pole.id,
                                onClick = { onSelectPole(pole.id) },
                                label = { Text("${pole.poleNumber} • ${pole.locationLotA}") }
                            )
                        }
                    }
                }
            }
        }

        // Selected Pole Specs + Quick Issue Button
        if (selectedPole != null && selectedBatch != null) {
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TechCodeChip(text = "POLE ${selectedPole.poleNumber}")
                                    TechCodeChip(
                                        text = selectedPole.pcaNumber,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Text("Location: ${selectedPole.locationSummary}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${selectedPole.poleType.label} • Guying: ${if (selectedPole.hasGuying) "Yes" else "No"} • Alley Arm: ${if (selectedPole.hasAlleyArm) "Yes" else "No"} • Xfmr: ${if (selectedPole.hasTransformer) "Yes" else "No"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selectedPole.refImageLocalPath.isNotBlank() || selectedPole.refImageUrl.isNotBlank()) {
                                PhotoPreviewThumbnail(
                                    localPath = selectedPole.refImageLocalPath,
                                    driveUrl = selectedPole.refImageUrl,
                                    caption = "PWG Ref",
                                    onOpenFull = {
                                        previewPhoto = Triple(selectedPole.refImageLocalPath, selectedPole.refImageUrl, "PWG Reference • Pole ${selectedPole.poleNumber}")
                                    }
                                )
                            }
                        }

                        if (user.hasModule(AppModule.ISSUE_MONITORING)) {
                            OutlinedButton(
                                onClick = { showQuickIssueDialog = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("pco_log_issue_btn")
                            ) {
                                Icon(Icons.Filled.ReportProblem, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Report Field Issue on Pole ${selectedPole.poleNumber}")
                            }
                        }
                    }
                }
            }

            // 7 Work Checklist Categories (Requirement 2c)
            item {
                Text("Construction Progress Checklist (Tap to Log Update)", style = MaterialTheme.typography.titleSmall)
            }

            items(WorkCategory.entries, key = { it.name }) { category ->
                val updatesForCat = poleUpdates.filter { it.category == category }
                val latest = updatesForCat.firstOrNull()
                val status = latest?.status ?: WorkStatus.NOT_STARTED
                val (statusColor, statusBg) = when (status) {
                    WorkStatus.DONE -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
                    WorkStatus.ONGOING -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.secondaryContainer
                    WorkStatus.NOT_STARTED -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
                }

                OutlinedCard(
                    onClick = { updatingCategory = category },
                    modifier = Modifier.fillMaxWidth().testTag("work_cat_${category.name.lowercase()}"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(category.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (latest != null) {
                                    "${updatesForCat.size} update(s) • Last: ${latest.timestamp}"
                                } else {
                                    "No field updates logged yet"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(label = status.label, color = statusColor, containerColor = statusBg)
                            Icon(Icons.Filled.AddAPhoto, contentDescription = "Log update", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // Multi-Update History Timeline (Requirement 2b)
            item {
                Text("Pole Update Timeline (${poleUpdates.size})", style = MaterialTheme.typography.titleSmall)
            }

            if (poleUpdates.isEmpty()) {
                item {
                    Text(
                        "Every progress update and watermarked field photo for Pole ${selectedPole.poleNumber} will appear here chronologically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(poleUpdates, key = { it.id }) { entry ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TechCodeChip(text = entry.category.shortLabel)
                                    Text(entry.status.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                if (entry.notes.isNotBlank()) {
                                    Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    text = "${entry.updatedBy} • ${entry.timestamp}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (entry.photoDriveId.isNotBlank()) {
                                    Text(
                                        text = "Uploaded to Google Drive ✓",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                            if (entry.photoLocalPath.isNotBlank() || entry.photoUrl.isNotBlank()) {
                                PhotoPreviewThumbnail(
                                    localPath = entry.photoLocalPath,
                                    driveUrl = entry.photoUrl,
                                    caption = "Stamped",
                                    onOpenFull = {
                                        previewPhoto = Triple(entry.photoLocalPath, entry.photoUrl, "${entry.category.label} • ${entry.timestamp}")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Meralco Start Date Dialog
    if (showStartDateDialog && selectedBatch != null) {
        var dateInput by remember {
            mutableStateOf(selectedBatch.meralcoStartDate.ifBlank { PhotoWatermarkEngine.todayDateFormatted() })
        }
        AlertDialog(
            onDismissRequest = { showStartDateDialog = false },
            title = { Text("Tag Meralco First Day • ${selectedBatch.batchNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Record the actual date Meralco crews started on site.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = dateInput,
                        onValueChange = { dateInput = it },
                        label = { Text("Start Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("meralco_date_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onTagMeralcoStart(selectedBatch.id, dateInput)
                        showStartDateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_meralco_date_btn")
                ) { Text("Save Start Date") }
            },
            dismissButton = { TextButton(onClick = { showStartDateDialog = false }) { Text("Cancel") } }
        )
    }

    // Log Field Update + Camera Watermark Modal
    updatingCategory?.let { cat ->
        if (selectedPole != null && selectedBatch != null) {
            LogFieldUpdateDialog(
                pole = selectedPole,
                category = cat,
                canUseCamera = user.hasModule(AppModule.CAMERA_DRIVE_UPLOAD),
                isUploading = uiState.isUploadingPhoto,
                onSubmit = { status, notes, photoUri ->
                    onSubmitFieldUpdate(selectedPole, selectedBatch, cat, status, notes, photoUri)
                    updatingCategory = null
                },
                onDismiss = { updatingCategory = null }
            )
        }
    }

    // Quick Report Issue Modal
    if (showQuickIssueDialog && selectedPole != null && selectedBatch != null) {
        ReportIssueDialog(
            poles = listOf(selectedPole),
            initialPole = selectedPole,
            canUseCamera = user.hasModule(AppModule.CAMERA_DRIVE_UPLOAD),
            onSubmit = { _, cat, sev, title, desc, uri ->
                onReportIssueFromField(selectedPole, selectedBatch, cat, sev, title, desc, uri)
                showQuickIssueDialog = false
            },
            onDismiss = { showQuickIssueDialog = false }
        )
    }

    previewPhoto?.let { (local, url, title) ->
        FullPhotoDialog(localPath = local, driveUrl = url, title = title, context = context, onDismiss = { previewPhoto = null })
    }
}

@Composable
private fun LogFieldUpdateDialog(
    pole: PoleSpec,
    category: WorkCategory,
    canUseCamera: Boolean,
    isUploading: Boolean,
    onSubmit: (WorkStatus, String, Uri?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var status by remember { mutableStateOf(WorkStatus.ONGOING) }
    var notes by remember { mutableStateOf("") }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var capturedUri by remember { mutableStateOf<Uri?>(null) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success) {
                capturedUri = pendingCaptureUri
                permissionMessage = null
            }
        }
    )

    val launchCamera: () -> Unit = {
        val (uri, _) = PhotoWatermarkEngine.createCameraCaptureUri(context)
        pendingCaptureUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) launchCamera()
            else permissionMessage = "Camera permission is required to capture timestamped field photos."
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${category.label} • Pole ${pole.poleNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Progress Status", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(WorkStatus.ONGOING, WorkStatus.DONE).forEach { st ->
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
                    label = { Text("Field Remarks / Observations") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("field_update_notes_input")
                )

                if (canUseCamera) {
                    FilledTonalButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (granted) launchCamera()
                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("take_watermarked_photo_btn")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (capturedUri != null) "Retake Watermarked Photo ✓" else "Take Watermarked Field Photo")
                    }
                    Text(
                        "Photo is automatically stamped with Pole No., Batch, PCA, Location, Inspector & Date/Time, then uploaded to Google Drive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                permissionMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(status, notes, capturedUri) },
                enabled = !isUploading,
                modifier = Modifier.testTag("confirm_field_update_btn")
            ) {
                if (isUploading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Save Update")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
