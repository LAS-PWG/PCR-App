package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.MainUiState

@Composable
fun PwgProjectsScreen(
    uiState: MainUiState,
    onSelectProject: (String?) -> Unit,
    onSelectBatch: (String?) -> Unit,
    onAddSite: (code: String, name: String, location: String) -> Unit,
    onAddBatch: (projectId: String, suffix: String, peId: String, pco1Id: String, pco2Id: String) -> Unit,
    onLinkPcas: (batchId: String, pcasRaw: String) -> Unit,
    onUpdateBatchTeam: (batchId: String, peId: String, pco1Id: String, pco2Id: String) -> Unit,
    onSavePole: (
        existingId: String?,
        projectId: String,
        batchId: String,
        pca: String,
        poleNo: String,
        lotA: String,
        lotB: String,
        type: PoleType,
        guying: Boolean,
        alleyArm: Boolean,
        transformer: Boolean,
        imageUri: Uri?
    ) -> Unit,
    onBulkImportCsv: (batchId: String, csvText: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ws = uiState.workspace
    val peUsers = remember(ws.users) {
        ws.users.filter { it.active && (it.role.isSiteEngineerRole() || it.role == AppRole.ADMIN) }
    }
    val pcoUsers = remember(ws.users) {
        ws.users.filter { it.active && (it.role == AppRole.PCO_INSPECTOR || it.hasModule(AppModule.PCO_FIELD_UPDATES)) }
    }

    val selectedProject = ws.projects.firstOrNull { it.id == uiState.selectedProjectId } ?: ws.projects.firstOrNull()
    val batchesForSite = remember(ws.batches, selectedProject) {
        if (selectedProject == null) ws.batches else ws.batches.filter { it.projectId == selectedProject.id }
    }
    val selectedBatch = batchesForSite.firstOrNull { it.id == uiState.selectedBatchId } ?: batchesForSite.firstOrNull()

    var selectedPcaFilter by remember(selectedBatch?.id) { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var showAddSiteDialog by remember { mutableStateOf(false) }
    var showAddBatchDialog by remember { mutableStateOf(false) }
    var linkingPcaBatch by remember { mutableStateOf<ProjectBatch?>(null) }
    var editingBatchTeam by remember { mutableStateOf<ProjectBatch?>(null) }
    var showPoleDialog by remember { mutableStateOf(false) }
    var editingPole by remember { mutableStateOf<PoleSpec?>(null) }
    var showCsvDialog by remember { mutableStateOf(false) }
    var previewPhoto by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    val visiblePoles = remember(ws.poles, selectedBatch, selectedPcaFilter, searchQuery) {
        ws.poles.filter { p ->
            (selectedBatch == null || p.batchId == selectedBatch.id) &&
                (selectedPcaFilter == null || p.pcaNumber.equals(selectedPcaFilter, ignoreCase = true)) &&
                (searchQuery.isBlank() ||
                    p.poleNumber.contains(searchQuery, true) ||
                    p.locationSummary.contains(searchQuery, true) ||
                    p.pcaNumber.contains(searchQuery, true))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (selectedBatch != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingPole = null
                        showPoleDialog = true
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add Pole") },
                    modifier = Modifier.testTag("pwg_add_pole_fab")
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
            // Header + Web Sheet / CSV Actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PWG Engineering Registry", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Project Sites • Batches • Multi-PCA Pole Lists",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = {
                                openExternalUrl(context, "https://docs.google.com/spreadsheets/d/${ws.spreadsheetId}/edit")
                            },
                            modifier = Modifier.testTag("pwg_open_web_sheet_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open Google Sheet on Web")
                        }
                        if (selectedBatch != null) {
                            FilledTonalButton(
                                onClick = { showCsvDialog = true },
                                modifier = Modifier.heightIn(min = 44.dp).testTag("pwg_bulk_csv_btn")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("CSV Import")
                            }
                        }
                    }
                }
            }

            // 1. Project Sites Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1. Project Site", style = MaterialTheme.typography.titleSmall)
                    TextButton(
                        onClick = { showAddSiteDialog = true },
                        modifier = Modifier.testTag("pwg_new_site_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Site")
                    }
                }

                if (ws.projects.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.DomainAdd,
                        title = "Add Your First Project Site",
                        subtitle = "Define a Project Site code (e.g. PRS or TPT) to organize batches, PCAs, and poles.",
                        actionLabel = "Create Project Site",
                        onAction = { showAddSiteDialog = true }
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ws.projects, key = { it.id }) { site ->
                            FilterChip(
                                selected = selectedProject?.id == site.id,
                                onClick = { onSelectProject(site.id) },
                                label = { Text("${site.siteCode} • ${site.siteName}") },
                                leadingIcon = if (selectedProject?.id == site.id) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }
                    }
                }
            }

            // 2. Batch Selector + Multi-PCA Chips
            if (selectedProject != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("2. Batch & Linked PCAs (${selectedProject.siteCode})", style = MaterialTheme.typography.titleSmall)
                        TextButton(
                            onClick = { showAddBatchDialog = true },
                            modifier = Modifier.testTag("pwg_new_batch_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Batch")
                        }
                    }

                    if (batchesForSite.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Layers,
                            title = "No Batches in ${selectedProject.siteCode}",
                            subtitle = "Create a batch (e.g. ${selectedProject.siteCode}-1 or ${selectedProject.siteCode}-1.1) and link one or more PCA numbers.",
                            actionLabel = "Create Batch",
                            onAction = { showAddBatchDialog = true }
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(batchesForSite, key = { it.id }) { batch ->
                                FilterChip(
                                    selected = selectedBatch?.id == batch.id,
                                    onClick = { onSelectBatch(batch.id) },
                                    label = { Text(batch.batchNumber) }
                                )
                            }
                        }
                    }
                }
            }

            // Selected Batch Summary Card (PCAs + PCO assignment)
            if (selectedBatch != null) {
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Batch ${selectedBatch.batchNumber}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    selectedBatch.assignmentSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { linkingPcaBatch = selectedBatch },
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("pwg_link_pca_btn")
                                ) {
                                    Icon(Icons.Filled.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Link PCA")
                                }
                                OutlinedButton(
                                    onClick = { editingBatchTeam = selectedBatch },
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("pwg_edit_team_btn")
                                ) {
                                    Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit Team")
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedPcaFilter == null,
                                        onClick = { selectedPcaFilter = null },
                                        label = { Text("All PCAs (${selectedBatch.pcaNumbers.size})") }
                                    )
                                }
                                items(selectedBatch.pcaNumbers) { pca ->
                                    FilterChip(
                                        selected = selectedPcaFilter == pca,
                                        onClick = { selectedPcaFilter = if (selectedPcaFilter == pca) null else pca },
                                        label = { Text(pca) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search pole number, Block/Lot, or PCA...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // 3. Pole List
                item {
                    Text(
                        "3. Poles in ${selectedBatch.batchNumber} (${visiblePoles.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                if (visiblePoles.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.ElectricBolt,
                            title = "No Poles Registered Yet",
                            subtitle = "Tap Add Pole or use CSV Import to add PCA pole details and reference photos.",
                            actionLabel = "Add First Pole",
                            onAction = {
                                editingPole = null
                                showPoleDialog = true
                            }
                        )
                    }
                } else {
                    items(visiblePoles, key = { it.id }) { pole ->
                        PoleSpecCard(
                            pole = pole,
                            onEdit = {
                                editingPole = pole
                                showPoleDialog = true
                            },
                            onPreviewPhoto = {
                                previewPhoto = Triple(pole.refImageLocalPath, pole.refImageUrl, "Ref Photo • Pole ${pole.poleNumber}")
                            }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddSiteDialog) {
        AddProjectSiteDialog(
            onConfirm = { code, name, loc ->
                onAddSite(code, name, loc)
                showAddSiteDialog = false
            },
            onDismiss = { showAddSiteDialog = false }
        )
    }

    if (showAddBatchDialog && selectedProject != null) {
        AddBatchDialog(
            site = selectedProject,
            peUsers = peUsers,
            pcoUsers = pcoUsers,
            onConfirm = { suffix, peId, pco1Id, pco2Id ->
                onAddBatch(selectedProject.id, suffix, peId, pco1Id, pco2Id)
                showAddBatchDialog = false
            },
            onDismiss = { showAddBatchDialog = false }
        )
    }

    linkingPcaBatch?.let { batch ->
        LinkPcaDialog(
            batch = batch,
            onConfirm = { newPcas ->
                onLinkPcas(batch.id, newPcas)
                linkingPcaBatch = null
            },
            onDismiss = { linkingPcaBatch = null }
        )
    }

    editingBatchTeam?.let { batch ->
        EditBatchTeamDialog(
            batch = batch,
            peUsers = peUsers,
            pcoUsers = pcoUsers,
            onConfirm = { peId, pco1Id, pco2Id ->
                onUpdateBatchTeam(batch.id, peId, pco1Id, pco2Id)
                editingBatchTeam = null
            },
            onDismiss = { editingBatchTeam = null }
        )
    }

    if (showPoleDialog && selectedProject != null && selectedBatch != null) {
        AddEditPoleDialog(
            existing = editingPole,
            batch = selectedBatch,
            onConfirm = { pca, poleNo, lotA, lotB, type, guying, alley, transformer, uri ->
                onSavePole(
                    editingPole?.id,
                    selectedProject.id,
                    selectedBatch.id,
                    pca,
                    poleNo,
                    lotA,
                    lotB,
                    type,
                    guying,
                    alley,
                    transformer,
                    uri
                )
                showPoleDialog = false
                editingPole = null
            },
            onDismiss = {
                showPoleDialog = false
                editingPole = null
            }
        )
    }

    if (showCsvDialog && selectedBatch != null) {
        BulkCsvImportDialog(
            batchNumber = selectedBatch.batchNumber,
            onImport = { csv ->
                onBulkImportCsv(selectedBatch.id, csv)
                showCsvDialog = false
            },
            onDismiss = { showCsvDialog = false }
        )
    }

    previewPhoto?.let { (local, url, title) ->
        FullPhotoDialog(
            localPath = local,
            driveUrl = url,
            title = title,
            context = context,
            onDismiss = { previewPhoto = null }
        )
    }
}

@Composable
private fun PoleSpecCard(
    pole: PoleSpec,
    onEdit: () -> Unit,
    onPreviewPhoto: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TechCodeChip(text = "POLE ${pole.poleNumber}")
                    TechCodeChip(
                        text = pole.pcaNumber,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    text = "Location: ${pole.locationSummary}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "${pole.poleType.label} • ${if (pole.hasGuying) "With Guying" else "No Guying"} • ${if (pole.hasAlleyArm) "With Alley Arm" else "No Alley Arm"} • ${if (pole.hasTransformer) "With Transformer" else "No Transformer"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = pole.overallStatus,
                        color = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                    TextButton(onClick = onEdit, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit Spec")
                    }
                }
            }
            if (pole.refImageLocalPath.isNotBlank() || pole.refImageUrl.isNotBlank()) {
                PhotoPreviewThumbnail(
                    localPath = pole.refImageLocalPath,
                    driveUrl = pole.refImageUrl,
                    caption = "Ref Photo",
                    onOpenFull = onPreviewPhoto
                )
            }
        }
    }
}

@Composable
private fun AddProjectSiteDialog(
    onConfirm: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Project Site") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Site Code (e.g. PRS, TPT)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("site_code_input")
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Site Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("site_name_input")
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Municipality / Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(code, name, location) },
                modifier = Modifier.testTag("confirm_new_site_btn")
            ) { Text("Create Site") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddBatchDialog(
    site: ProjectSite,
    peUsers: List<UserAccount>,
    pcoUsers: List<UserAccount>,
    onConfirm: (suffix: String, peId: String, pco1Id: String, pco2Id: String) -> Unit,
    onDismiss: () -> Unit
) {
    var suffix by remember { mutableStateOf("1") }
    var selectedPeId by remember { mutableStateOf(peUsers.firstOrNull()?.id.orEmpty()) }
    var selectedPco1Id by remember { mutableStateOf(pcoUsers.firstOrNull()?.id.orEmpty()) }
    var selectedPco2Id by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Batch for ${site.siteCode}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = suffix,
                    onValueChange = { suffix = it },
                    label = { Text("Batch Suffix (Preview: ${site.siteCode}-${suffix.trim()})") },
                    placeholder = { Text("e.g. 1 or 1.1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("batch_suffix_input")
                )
                Text(
                    "PCAs are linked separately after creating the batch so new PCAs can be added anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("1. Required PE (Project / Site Engineer)", style = MaterialTheme.typography.labelLarge)
                if (peUsers.isEmpty()) {
                    Text("No PE / SPE / PWG Engineer accounts found yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        peUsers.forEach { pe ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { selectedPeId = pe.id }
                            ) {
                                RadioButton(selected = selectedPeId == pe.id, onClick = { selectedPeId = pe.id })
                                Text("${pe.fullName} (${pe.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                Text("2. Required PCO (Primary PCO 1)", style = MaterialTheme.typography.labelLarge)
                if (pcoUsers.isEmpty()) {
                    Text("No PCO accounts yet. Create PCO accounts in Users tab.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        pcoUsers.forEach { pco ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedPco1Id = pco.id
                                    if (selectedPco2Id == pco.id) selectedPco2Id = ""
                                }
                            ) {
                                RadioButton(
                                    selected = selectedPco1Id == pco.id,
                                    onClick = {
                                        selectedPco1Id = pco.id
                                        if (selectedPco2Id == pco.id) selectedPco2Id = ""
                                    }
                                )
                                Text("${pco.fullName} (${pco.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                Text("3. Additional PCO (Optional PCO 2)", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selectedPco2Id = "" }
                    ) {
                        RadioButton(selected = selectedPco2Id.isBlank(), onClick = { selectedPco2Id = "" })
                        Text("None (Optional)", style = MaterialTheme.typography.bodyMedium)
                    }
                    pcoUsers.filter { it.id != selectedPco1Id }.forEach { pco ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { selectedPco2Id = pco.id }
                        ) {
                            RadioButton(selected = selectedPco2Id == pco.id, onClick = { selectedPco2Id = pco.id })
                            Text("${pco.fullName} (${pco.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(suffix, selectedPeId, selectedPco1Id, selectedPco2Id) },
                modifier = Modifier.testTag("confirm_new_batch_btn")
            ) { Text("Create Batch") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LinkPcaDialog(
    batch: ProjectBatch,
    onConfirm: (newPcasRaw: String) -> Unit,
    onDismiss: () -> Unit
) {
    var newPcas by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link PCA(s) to ${batch.batchNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (batch.pcaNumbers.isEmpty()) {
                        "Currently linked PCAs: None"
                    } else {
                        "Currently linked PCAs: ${batch.pcaNumbers.joinToString(", ")}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = newPcas,
                    onValueChange = { newPcas = it },
                    label = { Text("New PCA Number(s) to Append") },
                    placeholder = { Text("e.g. PCA-2026-003, PCA-2026-004") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("link_pca_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(newPcas) },
                modifier = Modifier.testTag("confirm_link_pca_btn")
            ) { Text("Link PCA(s)") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EditBatchTeamDialog(
    batch: ProjectBatch,
    peUsers: List<UserAccount>,
    pcoUsers: List<UserAccount>,
    onConfirm: (peId: String, pco1Id: String, pco2Id: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPeId by remember { mutableStateOf(batch.assignedPeId) }
    var selectedPco1Id by remember { mutableStateOf(batch.assignedPcoId) }
    var selectedPco2Id by remember { mutableStateOf(batch.assignedPco2Id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Team • ${batch.batchNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("1. Required PE", style = MaterialTheme.typography.labelLarge)
                peUsers.forEach { pe ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selectedPeId = pe.id }
                    ) {
                        RadioButton(selected = selectedPeId == pe.id, onClick = { selectedPeId = pe.id })
                        Text("${pe.fullName} (${pe.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("2. Required PCO (PCO 1)", style = MaterialTheme.typography.labelLarge)
                pcoUsers.forEach { pco ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedPco1Id = pco.id
                            if (selectedPco2Id == pco.id) selectedPco2Id = ""
                        }
                    ) {
                        RadioButton(
                            selected = selectedPco1Id == pco.id,
                            onClick = {
                                selectedPco1Id = pco.id
                                if (selectedPco2Id == pco.id) selectedPco2Id = ""
                            }
                        )
                        Text("${pco.fullName} (${pco.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("3. Additional PCO (Optional PCO 2)", style = MaterialTheme.typography.labelLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { selectedPco2Id = "" }
                ) {
                    RadioButton(selected = selectedPco2Id.isBlank(), onClick = { selectedPco2Id = "" })
                    Text("None (Optional)", style = MaterialTheme.typography.bodyMedium)
                }
                pcoUsers.filter { it.id != selectedPco1Id }.forEach { pco ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selectedPco2Id = pco.id }
                    ) {
                        RadioButton(selected = selectedPco2Id == pco.id, onClick = { selectedPco2Id = pco.id })
                        Text("${pco.fullName} (${pco.role.shortLabel})", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(selectedPeId, selectedPco1Id, selectedPco2Id) }) { Text("Save Team") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddEditPoleDialog(
    existing: PoleSpec?,
    batch: ProjectBatch,
    onConfirm: (String, String, String, String, PoleType, Boolean, Boolean, Boolean, Uri?) -> Unit,
    onDismiss: () -> Unit
) {
    var pcaNumber by remember { mutableStateOf(existing?.pcaNumber ?: batch.pcaNumbers.firstOrNull().orEmpty()) }
    var poleNumber by remember { mutableStateOf(existing?.poleNumber.orEmpty()) }
    var lotA by remember { mutableStateOf(existing?.locationLotA.orEmpty()) }
    var lotB by remember { mutableStateOf(existing?.locationLotB.orEmpty()) }
    var poleType by remember { mutableStateOf(existing?.poleType ?: PoleType.PRIMARY) }
    var hasGuying by remember { mutableStateOf(existing?.hasGuying ?: false) }
    var hasAlleyArm by remember { mutableStateOf(existing?.hasAlleyArm ?: false) }
    var hasTransformer by remember { mutableStateOf(existing?.hasTransformer ?: false) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }

    // Compliant Zero-Permission Android Photo Picker
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) pickedUri = uri }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Pole to ${batch.batchNumber}" else "Edit Pole ${existing.poleNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (batch.pcaNumbers.size > 1) {
                    Text("Select PCA Number", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(batch.pcaNumbers) { pca ->
                            FilterChip(
                                selected = pcaNumber == pca,
                                onClick = { pcaNumber = pca },
                                label = { Text(pca) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = pcaNumber,
                    onValueChange = { pcaNumber = it },
                    label = { Text("PCA Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pole_pca_input")
                )
                OutlinedTextField(
                    value = poleNumber,
                    onValueChange = { poleNumber = it },
                    label = { Text("Pole Number (as reflected in PCA)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pole_number_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lotA,
                        onValueChange = { lotA = it },
                        label = { Text("Block & Lot A") },
                        placeholder = { Text("B12 L04") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("pole_lota_input")
                    )
                    OutlinedTextField(
                        value = lotB,
                        onValueChange = { lotB = it },
                        label = { Text("Block & Lot B (opt)") },
                        placeholder = { Text("B12 L05") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Pole Type", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PoleType.entries.forEach { t ->
                        FilterChip(
                            selected = poleType == t,
                            onClick = { poleType = t },
                            label = { Text(t.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Support: With Guying", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hasGuying, onCheckedChange = { hasGuying = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Accessory: With Alley Arm", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hasAlleyArm, onCheckedChange = { hasAlleyArm = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Transformer: With Transformer", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hasTransformer, onCheckedChange = { hasTransformer = it })
                }

                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (pickedUri != null) "Pole Screenshot Selected ✓" else "Upload Pole Image / Screenshot")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(pcaNumber, poleNumber, lotA, lotB, poleType, hasGuying, hasAlleyArm, hasTransformer, pickedUri)
                },
                modifier = Modifier.testTag("confirm_save_pole_btn")
            ) { Text("Save Pole") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BulkCsvImportDialog(
    batchNumber: String,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var csvText by remember { mutableStateOf("") }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()?.let { csvText = it }
            }
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk Upload Poles • $batchNumber") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Paste CSV/Excel rows or pick a .csv file.\nRequired headers: PCA,PoleNo,LotA,LotB,Type,Guying,AlleyArm,Transformer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Required Headers", "PCA,PoleNo,LotA,LotB,Type,Guying,AlleyArm,Transformer"))
                            Toast.makeText(context, "Required headers copied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("copy_required_headers_btn")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy Headers", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { fileLauncher.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel")) },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Choose CSV", maxLines = 1)
                    }
                }
                OutlinedTextField(
                    value = csvText,
                    onValueChange = { csvText = it },
                    label = { Text("CSV / Tab-Separated Rows") },
                    placeholder = { Text("PCA-001, P-01, B1 L2, B1 L3, Primary, Y, Y, N") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onImport(csvText) }) { Text("Import Poles") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
