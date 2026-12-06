package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.PhotoWatermarkEngine
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState

@Composable
fun FinalReportScreen(
    uiState: MainUiState,
    onSelectBatch: (String?) -> Unit,
    onSelectPole: (String?) -> Unit,
    onSaveFinalInspection: (
        pole: PoleSpec,
        batch: ProjectBatch?,
        unitA: String,
        unitB: String,
        platePoleNo: String,
        centerLots: CheckMark,
        outsideProp: CheckMark,
        vertical: CheckMark,
        anchorRod: CheckMark,
        alleyArm: CheckMark,
        erectionDate: String,
        inspectedDate: String,
        remarks: String,
        photoUri: Uri?
    ) -> Unit,
    onExportCsv: (batchId: String?) -> Pair<Uri, java.io.File>?,
    isAuditMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val user = uiState.currentUser ?: return
    val ws = uiState.workspace
    val isReadOnly = if (isAuditMode) !user.hasModule(AppModule.POLE_AUDIT) else user.role == AppRole.VIEWER
    val recordsSource = if (isAuditMode) ws.poleAudits else ws.finalInspections
    val reportTitle = if (isAuditMode) "PWG Pole Audit" else "Pole Inspection Report"

    val selectedBatch = ws.batches.firstOrNull { it.id == uiState.selectedBatchId } ?: ws.batches.firstOrNull()
    val project = selectedBatch?.let { b -> ws.projects.firstOrNull { it.id == b.projectId } }
    val batchPoles = remember(ws.poles, selectedBatch) {
        if (selectedBatch == null) emptyList() else ws.poles.filter { it.batchId == selectedBatch.id }
    }
    val currentIndex = remember(batchPoles, uiState.selectedPoleId) {
        val idx = batchPoles.indexOfFirst { it.id == uiState.selectedPoleId }
        if (idx >= 0) idx else 0
    }
    val currentPole = batchPoles.getOrNull(currentIndex)
    val existingRecord = remember(recordsSource, currentPole?.id) {
        currentPole?.let { p -> recordsSource.firstOrNull { it.poleId == p.id } }
    }

    // Form state bound to currentPole
    var unitA by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.unitConstructedA.orEmpty()) }
    var unitB by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.unitConstructedB.orEmpty()) }
    var plateNo by remember(currentPole?.id, existingRecord?.updatedAt) {
        mutableStateOf(existingRecord?.platePoleNumber?.ifBlank { currentPole?.poleNumber.orEmpty() } ?: currentPole?.poleNumber.orEmpty())
    }
    var checkB by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.isCenterBetweenLots ?: CheckMark.UNSET) }
    var checkC by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.isOutsidePropertyLine ?: CheckMark.UNSET) }
    var checkD by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.isVertical ?: CheckMark.UNSET) }
    var checkE by remember(currentPole?.id, existingRecord?.updatedAt) {
        mutableStateOf(
            existingRecord?.isAnchorRodCentered ?: if (currentPole?.hasGuying == false) CheckMark.NA else CheckMark.UNSET
        )
    }
    var checkF by remember(currentPole?.id, existingRecord?.updatedAt) {
        mutableStateOf(
            existingRecord?.isAlleyArmParallel ?: if (currentPole?.hasAlleyArm == false) CheckMark.NA else CheckMark.UNSET
        )
    }
    var erectionDate by remember(currentPole?.id, existingRecord?.updatedAt) {
        mutableStateOf(existingRecord?.poleErectionDate.orEmpty())
    }
    var inspectedDate by remember(currentPole?.id, existingRecord?.updatedAt) {
        mutableStateOf(existingRecord?.dateInspected?.ifBlank { PhotoWatermarkEngine.todayDateFormatted() } ?: PhotoWatermarkEngine.todayDateFormatted())
    }
    var remarks by remember(currentPole?.id, existingRecord?.updatedAt) { mutableStateOf(existingRecord?.remarks.orEmpty()) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var capturedPhotoUri by remember(currentPole?.id) { mutableStateOf<Uri?>(null) }
    var previewPhoto by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var showSummarySheet by remember { mutableStateOf(false) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) capturedPhotoUri = pendingCaptureUri
    }
    val launchCam: () -> Unit = {
        val (uri, _) = PhotoWatermarkEngine.createCameraCaptureUri(context)
        pendingCaptureUri = uri
        takePicture.launch(uri)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchCam()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Official Report Header (Matches Rev: 2022Jan25 sample sheet)
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(reportTitle, style = MaterialTheme.typography.headlineSmall)
                            Text(
                                text = stringResource(R.string.report_revision) + if (isAuditMode) " • PWG Audit" else "",
                                style = MaterialTheme.typography.labelSmall,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val exported = onExportCsv(selectedBatch?.id)
                                if (exported != null) {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_STREAM, exported.first)
                                        putExtra(Intent.EXTRA_SUBJECT, "$reportTitle ${selectedBatch?.batchNumber.orEmpty()}")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export $reportTitle"))
                                }
                            },
                            enabled = batchPoles.isNotEmpty(),
                            modifier = Modifier.heightIn(min = 44.dp).testTag(if (isAuditMode) "export_pole_audit_btn" else "export_final_report_btn")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                    }

                    Text(
                        text = stringResource(R.string.certification_statement),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (ws.batches.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(ws.batches) { _, b ->
                                FilterChip(
                                    selected = selectedBatch?.id == b.id,
                                    onClick = { onSelectBatch(b.id) },
                                    label = { Text("${b.batchNumber} (${b.siteCode})") }
                                )
                            }
                        }
                    }

                    if (selectedBatch != null) {
                        val completedCount = batchPoles.count { pole ->
                            recordsSource.any { it.poleId == pole.id && it.isComplete }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Project: ${project?.siteName ?: selectedBatch.siteCode} • Batch: ${selectedBatch.batchNumber}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            TextButton(onClick = { showSummarySheet = !showSummarySheet }) {
                                Text(if (showSummarySheet) "Hide Table" else "Table ($completedCount/${batchPoles.size})")
                            }
                        }
                    }
                }
            }
        }

        // Batch Summary Table Preview (Toggleable)
        if (showSummarySheet && batchPoles.isNotEmpty()) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (isAuditMode) "Batch Pole Audit Summary (A–H)" else "Batch Inspection Summary (A–H)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        batchPoles.forEachIndexed { idx, p ->
                            val rec = recordsSource.firstOrNull { it.poleId == p.id }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${idx + 1}. ${p.poleNumber} (${p.locationSummary})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(
                                    text = if (rec != null) {
                                        "B:${rec.isCenterBetweenLots.code.ifBlank { "-" }} C:${rec.isOutsidePropertyLine.code.ifBlank { "-" }} D:${rec.isVertical.code.ifBlank { "-" }} E:${rec.isAnchorRodCentered.code.ifBlank { "-" }} F:${rec.isAlleyArmParallel.code.ifBlank { "-" }}"
                                    } else "Pending",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (rec?.hasDefects == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }

        if (currentPole == null || selectedBatch == null) {
            item {
                EmptyStateCard(
                    icon = if (isAuditMode) Icons.Filled.Rule else Icons.Filled.FactCheck,
                    title = if (isAuditMode) "No Poles Ready for PWG Audit" else "No Poles Ready for Final Inspection",
                    subtitle = "Select a batch with registered poles to begin completing the Rev 2022Jan25 per-pole checklist."
                )
            }
        } else {
            // Per-Pole Fast Stepper Bar
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (currentIndex > 0) onSelectPole(batchPoles[currentIndex - 1].id)
                            },
                            enabled = currentIndex > 0
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous Pole")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Pole ${currentIndex + 1} of ${batchPoles.size} • ${currentPole.poleNumber}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "A-B/L: ${currentPole.locationLotA}  |  B-B/L: ${currentPole.locationLotB.ifBlank { "—" }}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        IconButton(
                            onClick = {
                                if (currentIndex < batchPoles.lastIndex) onSelectPole(batchPoles[currentIndex + 1].id)
                            },
                            enabled = currentIndex < batchPoles.lastIndex
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next Pole")
                        }
                    }
                }
            }

            // Pole Number & Unit Constructed Section
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Unit Constructed & Metal Plate", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = unitA,
                                onValueChange = { unitA = it },
                                enabled = !isReadOnly,
                                label = { Text("Unit Constructed A") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = unitB,
                                onValueChange = { unitB = it },
                                enabled = !isReadOnly,
                                label = { Text("Unit Constructed B") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = plateNo,
                            onValueChange = { plateNo = it },
                            enabled = !isReadOnly,
                            label = { Text("A • Pole Number on Metal Plate") },
                            supportingText = { Text("The pole number stamped on the metal plate mounted on the pole.") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("final_plate_number_input")
                        )
                    }
                }
            }

            // Checklist Items B through F (Exact Instructions from Sample Sheet!)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InspectionYesNoCard(
                        code = "B",
                        title = "Is Pole Centered Between Lots?",
                        instruction = "The Pole should be centered between the two units along the property line.",
                        value = checkB,
                        allowNa = false,
                        enabled = !isReadOnly,
                        onSelect = { checkB = it }
                    )
                    InspectionYesNoCard(
                        code = "C",
                        title = "Is Pole Outside Property Line?",
                        instruction = "The Pole should be in the designated planting strip outside the front property line.",
                        value = checkC,
                        allowNa = false,
                        enabled = !isReadOnly,
                        onSelect = { checkC = it }
                    )
                    InspectionYesNoCard(
                        code = "D",
                        title = "Is Pole Vertical?",
                        instruction = "Walk around the pole and check if it is leaning.",
                        value = checkD,
                        allowNa = false,
                        enabled = !isReadOnly,
                        onSelect = { checkD = it }
                    )
                    InspectionYesNoCard(
                        code = "E",
                        title = "Is Anchor Rod Centered Between Lots?",
                        instruction = "Anchor rod where cable support is attached: should be between properties along the property line at the base of the concrete.",
                        value = checkE,
                        allowNa = true,
                        enabled = !isReadOnly,
                        onSelect = { checkE = it }
                    )
                    InspectionYesNoCard(
                        code = "F",
                        title = "Is Alley Arm Parallel with Pole & Anchor Rod?",
                        instruction = "Alley Arm (metal arm at top of pole): stand on the anchor rod, face the pole, then look at the alley arm. It should be in line/parallel.",
                        value = checkF,
                        allowNa = true,
                        enabled = !isReadOnly,
                        onSelect = { checkF = it }
                    )
                }
            }

            // G, H Dates, Remarks, Final Watermarked Photo & Save
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Dates (G & H), Remarks & Final Photo", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = erectionDate,
                                onValueChange = { erectionDate = it },
                                enabled = !isReadOnly,
                                label = { Text("G • Erection Date") },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = inspectedDate,
                                onValueChange = { inspectedDate = it },
                                enabled = !isReadOnly,
                                label = { Text(if (isAuditMode) "H • Date Audited" else "H • Date Inspected") },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            enabled = !isReadOnly,
                            label = { Text("Remarks") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (existingRecord != null && (existingRecord.photoLocalPath.isNotBlank() || existingRecord.photoUrl.isNotBlank())) {
                            val cap = if (isAuditMode) "Audit Photo" else "Final Pass"
                            PhotoPreviewThumbnail(
                                localPath = existingRecord.photoLocalPath,
                                driveUrl = existingRecord.photoUrl,
                                caption = cap,
                                onOpenFull = {
                                    previewPhoto = Triple(existingRecord.photoLocalPath, existingRecord.photoUrl, "$cap • Pole ${currentPole.poleNumber}")
                                }
                            )
                        }

                        if (!isReadOnly && user.hasModule(AppModule.CAMERA_DRIVE_UPLOAD)) {
                            FilledTonalButton(
                                onClick = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                        launchCam()
                                    } else {
                                        permLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("final_capture_photo_btn")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (capturedPhotoUri != null) {
                                        if (isAuditMode) "Audit Photo Captured ✓" else "Final Photo Captured ✓"
                                    } else {
                                        if (isAuditMode) "Capture Audit Watermarked Photo" else "Capture Final Pass Watermarked Photo"
                                    }
                                )
                            }
                        }

                        if (!isReadOnly) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        onSaveFinalInspection(
                                            currentPole, selectedBatch, unitA, unitB, plateNo,
                                            checkB, checkC, checkD, checkE, checkF,
                                            erectionDate, inspectedDate, remarks, capturedPhotoUri
                                        )
                                        capturedPhotoUri = null
                                    },
                                    enabled = !uiState.isUploadingPhoto,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("save_final_pole_btn")
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isAuditMode) "Save Audit" else "Save Pole")
                                }

                                if (currentIndex < batchPoles.lastIndex) {
                                    FilledTonalButton(
                                        onClick = {
                                            onSaveFinalInspection(
                                                currentPole, selectedBatch, unitA, unitB, plateNo,
                                                checkB, checkC, checkD, checkE, checkF,
                                                erectionDate, inspectedDate, remarks, capturedPhotoUri
                                            )
                                            capturedPhotoUri = null
                                            onSelectPole(batchPoles[currentIndex + 1].id)
                                        },
                                        enabled = !uiState.isUploadingPhoto,
                                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("save_next_final_pole_btn")
                                    ) {
                                        Text("Save & Next")
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewPhoto?.let { (local, url, title) ->
        FullPhotoDialog(localPath = local, driveUrl = url, title = title, context = context, onDismiss = { previewPhoto = null })
    }
}

@Composable
private fun InspectionYesNoCard(
    code: String,
    title: String,
    instruction: String,
    value: CheckMark,
    allowNa: Boolean,
    enabled: Boolean,
    onSelect: (CheckMark) -> Unit
) {
    val borderColor = when (value) {
        CheckMark.YES -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
        CheckMark.NO -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TechCodeChip(text = code)
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = instruction,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = if (allowNa) listOf(CheckMark.YES, CheckMark.NO, CheckMark.NA) else listOf(CheckMark.YES, CheckMark.NO)
                options.forEach { opt ->
                    FilterChip(
                        selected = value == opt,
                        enabled = enabled,
                        onClick = { onSelect(opt) },
                        label = { Text(opt.label) },
                        modifier = Modifier.heightIn(min = 42.dp).testTag("check_${code.lowercase()}_${opt.name.lowercase()}")
                    )
                }
            }
        }
    }
}
