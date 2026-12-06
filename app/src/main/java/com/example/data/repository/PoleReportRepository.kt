package com.example.data.repository

import android.content.Context
import com.example.data.local.LocalWorkspaceStore
import com.example.data.local.PhotoWatermarkEngine
import com.example.data.local.SavedSession
import com.example.data.remote.*
import com.example.domain.model.WorkspaceConfig
import com.example.domain.model.WorkspaceData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DrivePhotoUploadResult(
    val driveFileId: String,
    val webViewLink: String
)

class PoleReportRepository(
    private val context: Context,
    private val localStore: LocalWorkspaceStore = LocalWorkspaceStore(context),
    private val networkClient: GoogleWorkspaceNetworkClient = GoogleWorkspaceNetworkClient()
) {
    suspend fun loadLocalWorkspace(): WorkspaceData = localStore.loadWorkspace()

    suspend fun saveLocalWorkspace(data: WorkspaceData) = localStore.saveWorkspace(data)

    suspend fun loadSession(): SavedSession = localStore.loadSession()

    suspend fun saveActiveUserId(userId: String) = localStore.saveActiveUserId(userId)

    suspend fun saveGoogleProfile(email: String, displayName: String) =
        localStore.saveGoogleProfile(email, displayName)

    suspend fun clearSession() = localStore.clearSession()

    suspend fun fetchGoogleUserInfo(accessToken: String): Result<GoogleUserInfo> =
        withContext(Dispatchers.IO) {
            try {
                val resp = networkClient.userInfoService.getUserInfo("Bearer $accessToken")
                val body = resp.body()
                if (resp.isSuccessful && body != null) {
                    Result.success(body)
                } else {
                    Result.failure(IllegalStateException("Could not load Google profile (${resp.code()})"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun ensureSpreadsheetTabs(
        accessToken: String,
        spreadsheetId: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val auth = "Bearer $accessToken"
            val metaResp = networkClient.sheetsService.getSpreadsheetMetadata(auth, spreadsheetId)
            if (!metaResp.isSuccessful) {
                val err = metaResp.errorBody()?.string().orEmpty().take(180)
                return@withContext Result.failure(
                    IllegalStateException("Sheets access failed (${metaResp.code()}): $err")
                )
            }
            val meta = metaResp.body()
            val existingTitles = meta?.sheets?.mapNotNull { it.properties?.title }?.toSet().orEmpty()
            val missingTabs = WorkspaceConfig.ALL_TABS.filter { it !in existingTitles }

            if (missingTabs.isNotEmpty()) {
                val addRequests = missingTabs.map { title ->
                    SheetUpdateRequest(addSheet = AddSheetRequest(AddSheetProperties(title)))
                }
                val batchResp = networkClient.sheetsService.batchUpdateSpreadsheet(
                    bearerToken = auth,
                    spreadsheetId = spreadsheetId,
                    request = BatchUpdateSpreadsheetRequest(addRequests)
                )
                if (!batchResp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Failed creating worksheet tabs (${batchResp.code()})")
                    )
                }
            }
            Result.success(meta?.properties?.title ?: "Google Sheet Connected")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pullFromGoogleSheets(
        accessToken: String,
        currentLocal: WorkspaceData
    ): Result<WorkspaceData> = withContext(Dispatchers.IO) {
        try {
            val initResult = ensureSpreadsheetTabs(accessToken, currentLocal.spreadsheetId)
            if (initResult.isFailure) return@withContext Result.failure(initResult.exceptionOrNull()!!)

            val auth = "Bearer $accessToken"
            val ranges = WorkspaceConfig.ALL_TABS.map { "$it!A:Z" }
            val resp = networkClient.sheetsService.batchGetValues(auth, currentLocal.spreadsheetId, ranges)
            if (!resp.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException("Failed reading Google Sheets (${resp.code()})")
                )
            }
            val valueRanges = resp.body()?.valueRanges.orEmpty()
            val byTab = mutableMapOf<String, List<List<String>>>()
            valueRanges.forEachIndexed { idx, vr ->
                val tabName = WorkspaceConfig.ALL_TABS.getOrNull(idx) ?: return@forEachIndexed
                byTab[tabName] = vr.values.orEmpty()
            }

            val remoteUsers = GoogleSheetsMapper.rowsToUsers(byTab[WorkspaceConfig.TAB_USERS].orEmpty())
            val remoteProjects = GoogleSheetsMapper.rowsToProjects(byTab[WorkspaceConfig.TAB_PROJECTS].orEmpty())
            val remoteBatches = GoogleSheetsMapper.rowsToBatches(byTab[WorkspaceConfig.TAB_BATCHES].orEmpty())
            val remotePoles = GoogleSheetsMapper.rowsToPoles(byTab[WorkspaceConfig.TAB_POLES].orEmpty())
            val remoteUpdates = GoogleSheetsMapper.rowsToFieldUpdates(byTab[WorkspaceConfig.TAB_FIELD_UPDATES].orEmpty())
            val remoteIssues = GoogleSheetsMapper.rowsToIssues(byTab[WorkspaceConfig.TAB_ISSUES].orEmpty())
            val remoteFinal = GoogleSheetsMapper.rowsToFinalInspections(byTab[WorkspaceConfig.TAB_FINAL_INSPECTIONS].orEmpty())

            // If remote sheet is brand-new/empty while local already has bootstrap admin, push local up
            val remoteEmpty = remoteUsers.isEmpty() && remoteProjects.isEmpty() && remotePoles.isEmpty()
            val merged = if (remoteEmpty && currentLocal.users.isNotEmpty()) {
                val pushRes = pushAllToGoogleSheets(accessToken, currentLocal)
                if (pushRes.isFailure) return@withContext Result.failure(pushRes.exceptionOrNull()!!)
                currentLocal.copy(
                    lastSyncedAt = PhotoWatermarkEngine.nowFormatted(),
                    hasPendingSync = false
                )
            } else {
                currentLocal.copy(
                    users = if (remoteUsers.isNotEmpty()) remoteUsers else currentLocal.users,
                    projects = remoteProjects,
                    batches = remoteBatches,
                    poles = remotePoles,
                    fieldUpdates = remoteUpdates,
                    issues = remoteIssues,
                    finalInspections = remoteFinal,
                    lastSyncedAt = PhotoWatermarkEngine.nowFormatted(),
                    hasPendingSync = false
                )
            }
            localStore.saveWorkspace(merged)
            Result.success(merged)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushAllToGoogleSheets(
        accessToken: String,
        workspace: WorkspaceData
    ): Result<WorkspaceData> = withContext(Dispatchers.IO) {
        try {
            val initResult = ensureSpreadsheetTabs(accessToken, workspace.spreadsheetId)
            if (initResult.isFailure) return@withContext Result.failure(initResult.exceptionOrNull()!!)

            val auth = "Bearer $accessToken"
            val clearRanges = WorkspaceConfig.ALL_TABS.map { "$it!A:Z" }
            networkClient.sheetsService.batchClearValues(
                bearerToken = auth,
                spreadsheetId = workspace.spreadsheetId,
                request = ClearValuesRequest(clearRanges)
            )

            val valueRanges = listOf(
                ValueRangeDto("${WorkspaceConfig.TAB_USERS}!A1", "ROWS", GoogleSheetsMapper.usersToRows(workspace.users)),
                ValueRangeDto("${WorkspaceConfig.TAB_PROJECTS}!A1", "ROWS", GoogleSheetsMapper.projectsToRows(workspace.projects)),
                ValueRangeDto("${WorkspaceConfig.TAB_BATCHES}!A1", "ROWS", GoogleSheetsMapper.batchesToRows(workspace.batches)),
                ValueRangeDto("${WorkspaceConfig.TAB_POLES}!A1", "ROWS", GoogleSheetsMapper.polesToRows(workspace.poles)),
                ValueRangeDto("${WorkspaceConfig.TAB_FIELD_UPDATES}!A1", "ROWS", GoogleSheetsMapper.fieldUpdatesToRows(workspace.fieldUpdates)),
                ValueRangeDto("${WorkspaceConfig.TAB_ISSUES}!A1", "ROWS", GoogleSheetsMapper.issuesToRows(workspace.issues)),
                ValueRangeDto("${WorkspaceConfig.TAB_FINAL_INSPECTIONS}!A1", "ROWS", GoogleSheetsMapper.finalInspectionsToRows(workspace.finalInspections))
            )

            val updateResp = networkClient.sheetsService.batchUpdateValues(
                bearerToken = auth,
                spreadsheetId = workspace.spreadsheetId,
                request = BatchUpdateValuesRequest(valueInputOption = "RAW", data = valueRanges)
            )
            if (!updateResp.isSuccessful) {
                val err = updateResp.errorBody()?.string().orEmpty().take(180)
                return@withContext Result.failure(
                    IllegalStateException("Google Sheets sync failed (${updateResp.code()}): $err")
                )
            }
            val updated = workspace.copy(
                lastSyncedAt = PhotoWatermarkEngine.nowFormatted(),
                hasPendingSync = false
            )
            localStore.saveWorkspace(updated)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadPhotoToGoogleDrive(
        accessToken: String,
        folderId: String,
        file: File
    ): Result<DrivePhotoUploadResult> = withContext(Dispatchers.IO) {
        val upload = networkClient.uploadImageToDrive(
            accessToken = accessToken,
            folderId = folderId,
            fileName = file.name,
            imageFile = file
        )
        upload.map { dto ->
            val id = dto.id.orEmpty()
            val link = dto.webViewLink.orEmpty().ifBlank {
                if (id.isNotBlank()) "https://drive.google.com/file/d/$id/view" else ""
            }
            DrivePhotoUploadResult(driveFileId = id, webViewLink = link)
        }
    }
}
