package com.example.data.repository

import android.content.Context
import com.example.data.local.DailyDataUsageTracker
import com.example.data.local.LocalWorkspaceStore
import com.example.data.local.PhotoWatermarkEngine
import com.example.data.local.SavedSession
import com.example.data.remote.*
import com.example.domain.model.UserAccount
import com.example.domain.model.WorkspaceConfig
import com.example.domain.model.WorkspaceData
import com.example.security.PasswordHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DrivePhotoUploadResult(
    val driveFileId: String,
    val webViewLink: String
)

data class PendingSyncOutcome(
    val workspace: WorkspaceData,
    val photosUploaded: Int,
    val photosFailed: Int
)

data class AppsScriptLoginResult(
    val token: String,
    val user: UserAccount,
    val workspace: WorkspaceData
)

class PoleReportRepository(
    private val context: Context,
    val dataUsageTracker: DailyDataUsageTracker = DailyDataUsageTracker(context),
    private val localStore: LocalWorkspaceStore = LocalWorkspaceStore(context),
    private val networkClient: GoogleWorkspaceNetworkClient = GoogleWorkspaceNetworkClient { tx, rx, isPhoto, isSync ->
        dataUsageTracker.recordApiTransfer(tx, rx, isPhotoUpload = isPhoto, isSyncCall = isSync)
    }
) {
    private val appsScriptClient = AppsScriptApiClient(networkClient.okHttpClient)

    suspend fun loadLocalWorkspace(): WorkspaceData = localStore.loadWorkspace()

    suspend fun saveLocalWorkspace(data: WorkspaceData) = localStore.saveWorkspace(data)

    suspend fun loadSession(): SavedSession = localStore.loadSession()

    suspend fun saveActiveUserId(userId: String) = localStore.saveActiveUserId(userId)

    suspend fun saveAppsScriptToken(token: String) = localStore.saveAppsScriptToken(token)

    suspend fun saveGoogleProfile(email: String, displayName: String) =
        localStore.saveGoogleProfile(email, displayName)

    suspend fun saveOfflineFilingMode(enabled: Boolean) =
        localStore.saveOfflineFilingMode(enabled)

    suspend fun clearSession() = localStore.clearSession()

    // ==================== LIVE APPS SCRIPT API (GOOGLE SHEET + DRIVE) ====================

    suspend fun loginViaAppsScript(
        apiUrl: String,
        identifier: String,
        password: String,
        currentLocal: WorkspaceData
    ): Result<AppsScriptLoginResult> = withContext(Dispatchers.IO) {
        val authRes = appsScriptClient.login(apiUrl, identifier, password)
        if (authRes.isFailure) {
            return@withContext Result.failure(authRes.exceptionOrNull()!!)
        }
        val auth = authRes.getOrThrow()

        // Cache PBKDF2 offline verifier strictly for this authenticated user so offline re-login works if needed
        val (offlineSalt, offlineHash) = PasswordHasher.hashPassword(password.toCharArray())
        val authUserWithOfflineVerifier = auth.user.copy(
            passwordSalt = offlineSalt,
            passwordHash = offlineHash
        )

        val wsRes = appsScriptClient.getWorkspace(apiUrl, auth.token, currentLocal)
        val fetchedWorkspace = wsRes.getOrElse {
            // Even if workspace fetch fails transiently, preserve the signed-in user locally
            currentLocal.copy(
                users = (currentLocal.users.filterNot { it.id == authUserWithOfflineVerifier.id } + authUserWithOfflineVerifier),
                lastSyncedAt = PhotoWatermarkEngine.nowFormatted()
            )
        }
        val mergedUsers = fetchedWorkspace.users.map { u ->
            if (u.id == authUserWithOfflineVerifier.id) {
                u.copy(passwordSalt = offlineSalt, passwordHash = offlineHash)
            } else u
        }.let { list ->
            if (list.any { it.id == authUserWithOfflineVerifier.id }) list else list + authUserWithOfflineVerifier
        }
        val finalWorkspace = fetchedWorkspace.copy(users = mergedUsers)
        val signedInUser = finalWorkspace.users.firstOrNull { it.id == auth.user.id } ?: authUserWithOfflineVerifier

        localStore.saveWorkspace(finalWorkspace)
        localStore.saveActiveUserId(signedInUser.id)
        localStore.saveAppsScriptToken(auth.token)

        Result.success(
            AppsScriptLoginResult(
                token = auth.token,
                user = signedInUser,
                workspace = finalWorkspace
            )
        )
    }

    suspend fun pullViaAppsScript(
        apiUrl: String,
        token: String,
        currentLocal: WorkspaceData
    ): Result<WorkspaceData> = withContext(Dispatchers.IO) {
        val res = appsScriptClient.getWorkspace(apiUrl, token, currentLocal)
        res.onSuccess { synced ->
            localStore.saveWorkspace(synced)
        }
        res
    }

    suspend fun uploadPhotoViaAppsScript(
        apiUrl: String,
        token: String,
        file: File
    ): Result<DrivePhotoUploadResult> = withContext(Dispatchers.IO) {
        appsScriptClient.uploadPhoto(apiUrl, token, file)
    }

    suspend fun syncPendingPhotosAndPushViaAppsScript(
        apiUrl: String,
        token: String,
        workspace: WorkspaceData
    ): Result<PendingSyncOutcome> = withContext(Dispatchers.IO) {
        var current = workspace
        var uploaded = 0
        var failed = 0

        suspend fun uploadIfLocalPending(localPath: String, existingDriveId: String): DrivePhotoUploadResult? {
            if (existingDriveId.isNotBlank() || localPath.isBlank()) return null
            val file = File(localPath)
            if (!file.exists()) return null
            val res = appsScriptClient.uploadPhoto(apiUrl, token, file)
            return res.fold(
                onSuccess = {
                    uploaded++
                    it
                },
                onFailure = {
                    failed++
                    null
                }
            )
        }

        val updatedPoles = current.poles.map { pole ->
            val res = uploadIfLocalPending(pole.refImageLocalPath, pole.refImageDriveId)
            if (res != null) pole.copy(refImageDriveId = res.driveFileId, refImageUrl = res.webViewLink) else pole
        }
        val updatedFieldUpdates = current.fieldUpdates.map { upd ->
            val res = uploadIfLocalPending(upd.photoLocalPath, upd.photoDriveId)
            if (res != null) upd.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else upd
        }
        val updatedIssues = current.issues.map { iss ->
            val res = uploadIfLocalPending(iss.photoLocalPath, iss.photoDriveId)
            if (res != null) iss.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else iss
        }
        val updatedFinal = current.finalInspections.map { fin ->
            val res = uploadIfLocalPending(fin.photoLocalPath, fin.photoDriveId)
            if (res != null) fin.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else fin
        }
        val updatedAudits = current.poleAudits.map { aud ->
            val res = uploadIfLocalPending(aud.photoLocalPath, aud.photoDriveId)
            if (res != null) aud.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else aud
        }

        current = current.copy(
            poles = updatedPoles,
            fieldUpdates = updatedFieldUpdates,
            issues = updatedIssues,
            finalInspections = updatedFinal,
            poleAudits = updatedAudits
        )
        localStore.saveWorkspace(current)

        val pushResult = appsScriptClient.syncWorkspace(apiUrl, token, current)
        pushResult.map { syncedWorkspace ->
            val finalWs = if (failed > 0) syncedWorkspace.copy(hasPendingSync = true) else syncedWorkspace
            localStore.saveWorkspace(finalWs)
            PendingSyncOutcome(
                workspace = finalWs,
                photosUploaded = uploaded,
                photosFailed = failed
            )
        }
    }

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
            val remoteAudits = GoogleSheetsMapper.rowsToFinalInspections(byTab[WorkspaceConfig.TAB_POLE_AUDITS].orEmpty())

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
                    poleAudits = remoteAudits,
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
                ValueRangeDto("${WorkspaceConfig.TAB_FINAL_INSPECTIONS}!A1", "ROWS", GoogleSheetsMapper.finalInspectionsToRows(workspace.finalInspections)),
                ValueRangeDto("${WorkspaceConfig.TAB_POLE_AUDITS}!A1", "ROWS", GoogleSheetsMapper.finalInspectionsToRows(workspace.poleAudits))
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

    suspend fun syncPendingPhotosAndPush(
        accessToken: String,
        workspace: WorkspaceData
    ): Result<PendingSyncOutcome> = withContext(Dispatchers.IO) {
        var current = workspace
        var uploaded = 0
        var failed = 0

        suspend fun uploadIfLocalPending(localPath: String, existingDriveId: String): DrivePhotoUploadResult? {
            if (existingDriveId.isNotBlank() || localPath.isBlank()) return null
            val file = File(localPath)
            if (!file.exists()) return null
            val res = uploadPhotoToGoogleDrive(accessToken, current.driveFolderId, file)
            return res.fold(
                onSuccess = {
                    uploaded++
                    it
                },
                onFailure = {
                    failed++
                    null
                }
            )
        }

        val updatedPoles = current.poles.map { pole ->
            val res = uploadIfLocalPending(pole.refImageLocalPath, pole.refImageDriveId)
            if (res != null) pole.copy(refImageDriveId = res.driveFileId, refImageUrl = res.webViewLink) else pole
        }
        val updatedFieldUpdates = current.fieldUpdates.map { upd ->
            val res = uploadIfLocalPending(upd.photoLocalPath, upd.photoDriveId)
            if (res != null) upd.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else upd
        }
        val updatedIssues = current.issues.map { iss ->
            val res = uploadIfLocalPending(iss.photoLocalPath, iss.photoDriveId)
            if (res != null) iss.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else iss
        }
        val updatedFinal = current.finalInspections.map { fin ->
            val res = uploadIfLocalPending(fin.photoLocalPath, fin.photoDriveId)
            if (res != null) fin.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else fin
        }
        val updatedAudits = current.poleAudits.map { aud ->
            val res = uploadIfLocalPending(aud.photoLocalPath, aud.photoDriveId)
            if (res != null) aud.copy(photoDriveId = res.driveFileId, photoUrl = res.webViewLink) else aud
        }

        current = current.copy(
            poles = updatedPoles,
            fieldUpdates = updatedFieldUpdates,
            issues = updatedIssues,
            finalInspections = updatedFinal,
            poleAudits = updatedAudits
        )
        localStore.saveWorkspace(current)

        val pushResult = pushAllToGoogleSheets(accessToken, current)
        pushResult.map { syncedWorkspace ->
            val finalWs = if (failed > 0) syncedWorkspace.copy(hasPendingSync = true) else syncedWorkspace
            if (failed > 0) localStore.saveWorkspace(finalWs)
            PendingSyncOutcome(
                workspace = finalWs,
                photosUploaded = uploaded,
                photosFailed = failed
            )
        }
    }
}
