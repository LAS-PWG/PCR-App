package com.example.data.remote

import android.util.Base64
import com.example.data.local.PhotoWatermarkEngine
import com.example.data.repository.DrivePhotoUploadResult
import com.example.domain.model.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AppsScriptAuthResponse(
    val token: String,
    val user: UserAccount
)

class AppsScriptApiClient(
    private val okHttpClient: OkHttpClient
) {
    private val textPlainMediaType = "text/plain; charset=utf-8".toMediaType()

    private fun postAction(
        apiUrl: String,
        action: String,
        token: String = "",
        payload: JSONObject = JSONObject()
    ): Result<JSONObject> {
        val cleanUrl = apiUrl.trim().ifBlank { WorkspaceConfig.DEFAULT_APPS_SCRIPT_API_URL }
        if (!cleanUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Apps Script API URL must use https://"))
        }
        return try {
            val envelope = JSONObject().apply {
                put("action", action)
                if (token.isNotBlank()) put("token", token)
                put("payload", payload)
            }
            val request = Request.Builder()
                .url(cleanUrl)
                .post(envelope.toString().toRequestBody(textPlainMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    return Result.failure(
                        IllegalStateException("Cloud API error (${response.code}): ${rawBody.take(180)}")
                    )
                }
                if (!rawBody.startsWith("{")) {
                    return Result.failure(
                        IllegalStateException("Cloud API returned non-JSON response. Ensure Apps Script is deployed for 'Anyone'.")
                    )
                }
                val json = JSONObject(rawBody)
                if (!json.optBoolean("ok", false)) {
                    val err = json.optString("error", "Cloud sync error")
                    return Result.failure(IllegalStateException(err))
                }
                val data = json.optJSONObject("data") ?: JSONObject()
                Result.success(data)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun login(
        apiUrl: String,
        identifier: String,
        password: String
    ): Result<AppsScriptAuthResponse> {
        val payload = JSONObject().apply {
            put("identifier", identifier.trim())
            put("password", password)
            put("client", "android")
        }
        return postAction(apiUrl, "login", payload = payload).mapCatching { data ->
            val token = data.optString("token", "")
            val userObj = data.optJSONObject("user")
                ?: throw IllegalStateException("Invalid login response from Cloud API.")
            if (token.isBlank()) throw IllegalStateException("Session token missing from Cloud API.")
            AppsScriptAuthResponse(
                token = token,
                user = parseUser(userObj)
            )
        }
    }

    fun getWorkspace(
        apiUrl: String,
        token: String,
        currentLocal: WorkspaceData
    ): Result<WorkspaceData> {
        return postAction(apiUrl, "getWorkspace", token = token).map { data ->
            parseWorkspace(data, currentLocal)
        }
    }

    fun uploadPhoto(
        apiUrl: String,
        token: String,
        imageFile: File
    ): Result<DrivePhotoUploadResult> {
        if (!imageFile.exists()) {
            return Result.failure(IllegalArgumentException("Local photo file not found."))
        }
        val bytes = imageFile.readBytes()
        val mime = when {
            imageFile.name.endsWith(".png", ignoreCase = true) -> "image/png"
            imageFile.name.endsWith(".webp", ignoreCase = true) -> "image/webp"
            else -> "image/jpeg"
        }
        val payload = JSONObject().apply {
            put("fileName", imageFile.name)
            put("mimeType", mime)
            put("imageBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
        return postAction(apiUrl, "uploadPhoto", token = token, payload = payload).mapCatching { data ->
            val fileId = data.optString("driveFileId", "")
            val link = data.optString("webViewLink", "").ifBlank {
                if (fileId.isNotBlank()) "https://drive.google.com/file/d/$fileId/view" else ""
            }
            if (fileId.isBlank()) throw IllegalStateException("Google Drive upload returned empty file ID.")
            DrivePhotoUploadResult(driveFileId = fileId, webViewLink = link)
        }
    }

    fun syncWorkspace(
        apiUrl: String,
        token: String,
        workspace: WorkspaceData
    ): Result<WorkspaceData> {
        val payload = serializeWorkspaceForSync(workspace)
        return postAction(apiUrl, "syncWorkspace", token = token, payload = payload).map { data ->
            parseWorkspace(data, workspace)
        }
    }

    // ==================== JSON PARSING (APPS SCRIPT -> DOMAIN) ====================

    private fun parseWorkspace(data: JSONObject, currentLocal: WorkspaceData): WorkspaceData {
        val localUsersById = currentLocal.users.associateBy { it.id }

        val remoteUsers = parseArray(data.optJSONArray("users")) { obj ->
            val parsed = parseUser(obj)
            val prev = localUsersById[parsed.id]
            // Preserve local offline PBKDF2 verifier if cached on this device
            if (prev != null && prev.passwordHash.isNotBlank()) {
                parsed.copy(passwordSalt = prev.passwordSalt, passwordHash = prev.passwordHash)
            } else parsed
        }

        val projects = parseArray(data.optJSONArray("projects")) { obj ->
            ProjectSite(
                id = obj.optString("id"),
                siteCode = obj.optString("siteCode"),
                siteName = obj.optString("siteName"),
                location = obj.optString("location"),
                createdBy = obj.optString("createdBy"),
                createdAt = obj.optString("createdAt")
            )
        }

        val batches = parseArray(data.optJSONArray("batches")) { obj ->
            val pcaList = mutableListOf<String>()
            val pcaArr = obj.optJSONArray("pcaNumbers")
            if (pcaArr != null) {
                for (i in 0 until pcaArr.length()) {
                    val v = pcaArr.optString(i).trim()
                    if (v.isNotBlank()) pcaList.add(v)
                }
            } else {
                obj.optString("pcaNumbersCsv").split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .forEach { pcaList.add(it) }
            }
            ProjectBatch(
                id = obj.optString("id"),
                projectId = obj.optString("projectId"),
                siteCode = obj.optString("siteCode"),
                batchNumber = obj.optString("batchNumber"),
                pcaNumbers = pcaList.distinct(),
                assignedPcoId = obj.optString("assignedPcoId"),
                assignedPcoName = obj.optString("assignedPcoName"),
                assignedPeId = obj.optString("assignedPeId"),
                assignedPeName = obj.optString("assignedPeName"),
                assignedPco2Id = obj.optString("assignedPco2Id"),
                assignedPco2Name = obj.optString("assignedPco2Name"),
                meralcoStartDate = obj.optString("meralcoStartDate"),
                status = obj.optString("status", "ACTIVE").ifBlank { "ACTIVE" },
                createdBy = obj.optString("createdBy"),
                createdAt = obj.optString("createdAt")
            )
        }

        val poles = parseArray(data.optJSONArray("poles")) { obj ->
            PoleSpec(
                id = obj.optString("id"),
                projectId = obj.optString("projectId"),
                batchId = obj.optString("batchId"),
                pcaNumber = obj.optString("pcaNumber"),
                poleNumber = obj.optString("poleNumber"),
                locationLotA = obj.optString("locationLotA"),
                locationLotB = obj.optString("locationLotB"),
                poleType = runCatching { PoleType.valueOf(obj.optString("poleType", "PRIMARY")) }
                    .getOrDefault(PoleType.PRIMARY),
                hasGuying = parseBool(obj.opt("hasGuying")),
                hasAlleyArm = parseBool(obj.opt("hasAlleyArm")),
                hasTransformer = parseBool(obj.opt("hasTransformer")),
                refImageDriveId = obj.optString("refImageDriveId"),
                refImageUrl = obj.optString("refImageUrl"),
                refImageLocalPath = obj.optString("refImageLocalPath"),
                assignedPcoId = obj.optString("assignedPcoId"),
                overallStatus = obj.optString("overallStatus", "PENDING").ifBlank { "PENDING" },
                createdBy = obj.optString("createdBy"),
                createdAt = obj.optString("createdAt")
            )
        }

        val fieldUpdates = parseArray(data.optJSONArray("fieldUpdates")) { obj ->
            FieldUpdate(
                id = obj.optString("id"),
                poleId = obj.optString("poleId"),
                poleNumber = obj.optString("poleNumber"),
                batchId = obj.optString("batchId"),
                category = runCatching { WorkCategory.valueOf(obj.optString("category", "EXCAVATION")) }
                    .getOrDefault(WorkCategory.EXCAVATION),
                status = runCatching { WorkStatus.valueOf(obj.optString("status", "ONGOING")) }
                    .getOrDefault(WorkStatus.ONGOING),
                notes = obj.optString("notes"),
                photoDriveId = obj.optString("photoDriveId"),
                photoUrl = obj.optString("photoUrl"),
                photoLocalPath = obj.optString("photoLocalPath"),
                updatedBy = obj.optString("updatedBy"),
                updatedByRole = obj.optString("updatedByRole"),
                timestamp = obj.optString("timestamp")
            )
        }

        val issues = parseArray(data.optJSONArray("issues")) { obj ->
            PoleIssue(
                id = obj.optString("id"),
                poleId = obj.optString("poleId"),
                poleNumber = obj.optString("poleNumber"),
                batchId = obj.optString("batchId"),
                siteCode = obj.optString("siteCode"),
                category = runCatching { WorkCategory.valueOf(obj.optString("category", "EXCAVATION")) }
                    .getOrDefault(WorkCategory.EXCAVATION),
                severity = runCatching { IssueSeverity.valueOf(obj.optString("severity", "MEDIUM")) }
                    .getOrDefault(IssueSeverity.MEDIUM),
                title = obj.optString("title"),
                description = obj.optString("description"),
                status = runCatching { IssueStatus.valueOf(obj.optString("status", "OPEN")) }
                    .getOrDefault(IssueStatus.OPEN),
                photoDriveId = obj.optString("photoDriveId"),
                photoUrl = obj.optString("photoUrl"),
                photoLocalPath = obj.optString("photoLocalPath"),
                reportedBy = obj.optString("reportedBy"),
                reportedAt = obj.optString("reportedAt"),
                resolutionNotes = obj.optString("resolutionNotes"),
                resolvedBy = obj.optString("resolvedBy"),
                resolvedAt = obj.optString("resolvedAt")
            )
        }

        val finalInspections = parseArray(data.optJSONArray("finalInspections"), ::parseInspectionRecord)
        val poleAudits = parseArray(data.optJSONArray("poleAudits"), ::parseInspectionRecord)

        return currentLocal.copy(
            spreadsheetId = data.optString("spreadsheetId").ifBlank { currentLocal.spreadsheetId },
            driveFolderId = data.optString("driveFolderId").ifBlank { currentLocal.driveFolderId },
            users = if (remoteUsers.isNotEmpty()) remoteUsers else currentLocal.users,
            projects = projects,
            batches = batches,
            poles = poles,
            fieldUpdates = fieldUpdates,
            issues = issues,
            finalInspections = finalInspections,
            poleAudits = poleAudits,
            lastSyncedAt = PhotoWatermarkEngine.nowFormatted(),
            hasPendingSync = false
        )
    }

    private fun parseUser(obj: JSONObject): UserAccount {
        val role = runCatching { AppRole.valueOf(obj.optString("role", "PCO_INSPECTOR")) }
            .getOrDefault(AppRole.PCO_INSPECTOR)
        val modules = mutableListOf<AppModule>()
        val modArr = obj.optJSONArray("modules")
        if (modArr != null) {
            for (i in 0 until modArr.length()) {
                runCatching { AppModule.valueOf(modArr.optString(i).trim()) }
                    .getOrNull()?.let { modules.add(it) }
            }
        } else {
            obj.optString("modulesCsv").split(",")
                .mapNotNull { runCatching { AppModule.valueOf(it.trim()) }.getOrNull() }
                .forEach { modules.add(it) }
        }
        return UserAccount(
            id = obj.optString("id"),
            username = obj.optString("username"),
            email = obj.optString("email"),
            fullName = obj.optString("fullName"),
            role = role,
            passwordSalt = "",
            passwordHash = "",
            active = parseBool(obj.opt("active"), default = true),
            enabledModules = if (modules.isNotEmpty()) modules else role.defaultModules().toList(),
            createdAt = obj.optString("createdAt")
        )
    }

    private fun parseInspectionRecord(obj: JSONObject): FinalInspectionRecord = FinalInspectionRecord(
        id = obj.optString("id"),
        poleId = obj.optString("poleId"),
        poleNumber = obj.optString("poleNumber"),
        batchId = obj.optString("batchId"),
        siteCode = obj.optString("siteCode"),
        pcaNumber = obj.optString("pcaNumber"),
        locationLotA = obj.optString("locationLotA"),
        locationLotB = obj.optString("locationLotB"),
        unitConstructedA = obj.optString("unitConstructedA"),
        unitConstructedB = obj.optString("unitConstructedB"),
        platePoleNumber = obj.optString("platePoleNumber"),
        isCenterBetweenLots = parseCheckMark(obj.optString("isCenterBetweenLots")),
        isOutsidePropertyLine = parseCheckMark(obj.optString("isOutsidePropertyLine")),
        isVertical = parseCheckMark(obj.optString("isVertical")),
        isAnchorRodCentered = parseCheckMark(obj.optString("isAnchorRodCentered")),
        isAlleyArmParallel = parseCheckMark(obj.optString("isAlleyArmParallel")),
        poleErectionDate = obj.optString("poleErectionDate"),
        dateInspected = obj.optString("dateInspected"),
        remarks = obj.optString("remarks"),
        photoDriveId = obj.optString("photoDriveId"),
        photoUrl = obj.optString("photoUrl"),
        photoLocalPath = obj.optString("photoLocalPath"),
        inspectedBy = obj.optString("inspectedBy"),
        updatedAt = obj.optString("updatedAt")
    )

    private fun parseCheckMark(raw: String): CheckMark = when (raw.trim().uppercase()) {
        "Y", "YES" -> CheckMark.YES
        "N", "NO" -> CheckMark.NO
        "N/A", "NA" -> CheckMark.NA
        else -> CheckMark.UNSET
    }

    private fun parseBool(raw: Any?, default: Boolean = false): Boolean = when (raw) {
        is Boolean -> raw
        is String -> raw.equals("true", ignoreCase = true) || raw.equals("yes", ignoreCase = true) || raw == "1"
        is Number -> raw.toInt() != 0
        else -> default
    }

    private inline fun <T> parseArray(arr: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        val list = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optString("id").isNotBlank()) {
                list.add(mapper(item))
            }
        }
        return list
    }

    // ==================== JSON SERIALIZATION (DOMAIN -> APPS SCRIPT) ====================

    private fun serializeWorkspaceForSync(ws: WorkspaceData): JSONObject = JSONObject().apply {
        put("users", JSONArray().apply {
            ws.users.forEach { u ->
                put(JSONObject().apply {
                    put("id", u.id)
                    put("username", u.username)
                    put("email", u.email)
                    put("fullName", u.fullName)
                    put("role", u.role.name)
                    if (u.passwordSalt.isNotBlank() && u.passwordHash.isNotBlank()) {
                        put("passwordSalt", u.passwordSalt)
                        put("passwordHash", u.passwordHash)
                    }
                    put("active", u.active)
                    put("modulesCsv", u.enabledModules.joinToString(",") { it.name })
                    put("createdAt", u.createdAt)
                })
            }
        })
        put("projects", JSONArray().apply {
            ws.projects.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("siteCode", p.siteCode)
                    put("siteName", p.siteName)
                    put("location", p.location)
                    put("createdBy", p.createdBy)
                    put("createdAt", p.createdAt)
                })
            }
        })
        put("batches", JSONArray().apply {
            ws.batches.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("projectId", b.projectId)
                    put("siteCode", b.siteCode)
                    put("batchNumber", b.batchNumber)
                    put("pcaNumbersCsv", b.pcaNumbers.joinToString(","))
                    put("assignedPcoId", b.assignedPcoId)
                    put("assignedPcoName", b.assignedPcoName)
                    put("assignedPeId", b.assignedPeId)
                    put("assignedPeName", b.assignedPeName)
                    put("assignedPco2Id", b.assignedPco2Id)
                    put("assignedPco2Name", b.assignedPco2Name)
                    put("meralcoStartDate", b.meralcoStartDate)
                    put("status", b.status)
                    put("createdBy", b.createdBy)
                    put("createdAt", b.createdAt)
                })
            }
        })
        put("poles", JSONArray().apply {
            ws.poles.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("projectId", p.projectId)
                    put("batchId", p.batchId)
                    put("pcaNumber", p.pcaNumber)
                    put("poleNumber", p.poleNumber)
                    put("locationLotA", p.locationLotA)
                    put("locationLotB", p.locationLotB)
                    put("poleType", p.poleType.name)
                    put("hasGuying", p.hasGuying)
                    put("hasAlleyArm", p.hasAlleyArm)
                    put("hasTransformer", p.hasTransformer)
                    put("refImageDriveId", p.refImageDriveId)
                    put("refImageUrl", p.refImageUrl)
                    put("refImageLocalPath", p.refImageLocalPath)
                    put("assignedPcoId", p.assignedPcoId)
                    put("overallStatus", p.overallStatus)
                    put("createdBy", p.createdBy)
                    put("createdAt", p.createdAt)
                })
            }
        })
        put("fieldUpdates", JSONArray().apply {
            ws.fieldUpdates.forEach { u ->
                put(JSONObject().apply {
                    put("id", u.id)
                    put("poleId", u.poleId)
                    put("poleNumber", u.poleNumber)
                    put("batchId", u.batchId)
                    put("category", u.category.name)
                    put("status", u.status.name)
                    put("notes", u.notes)
                    put("photoDriveId", u.photoDriveId)
                    put("photoUrl", u.photoUrl)
                    put("photoLocalPath", u.photoLocalPath)
                    put("updatedBy", u.updatedBy)
                    put("updatedByRole", u.updatedByRole)
                    put("timestamp", u.timestamp)
                })
            }
        })
        put("issues", JSONArray().apply {
            ws.issues.forEach { i ->
                put(JSONObject().apply {
                    put("id", i.id)
                    put("poleId", i.poleId)
                    put("poleNumber", i.poleNumber)
                    put("batchId", i.batchId)
                    put("siteCode", i.siteCode)
                    put("category", i.category.name)
                    put("severity", i.severity.name)
                    put("title", i.title)
                    put("description", i.description)
                    put("status", i.status.name)
                    put("photoDriveId", i.photoDriveId)
                    put("photoUrl", i.photoUrl)
                    put("photoLocalPath", i.photoLocalPath)
                    put("reportedBy", i.reportedBy)
                    put("reportedAt", i.reportedAt)
                    put("resolutionNotes", i.resolutionNotes)
                    put("resolvedBy", i.resolvedBy)
                    put("resolvedAt", i.resolvedAt)
                })
            }
        })
        put("finalInspections", serializeInspections(ws.finalInspections))
        put("poleAudits", serializeInspections(ws.poleAudits))
    }

    private fun serializeInspections(items: List<FinalInspectionRecord>): JSONArray = JSONArray().apply {
        items.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id)
                put("poleId", r.poleId)
                put("poleNumber", r.poleNumber)
                put("batchId", r.batchId)
                put("siteCode", r.siteCode)
                put("pcaNumber", r.pcaNumber)
                put("locationLotA", r.locationLotA)
                put("locationLotB", r.locationLotB)
                put("unitConstructedA", r.unitConstructedA)
                put("unitConstructedB", r.unitConstructedB)
                put("platePoleNumber", r.platePoleNumber)
                put("isCenterBetweenLots", r.isCenterBetweenLots.code)
                put("isOutsidePropertyLine", r.isOutsidePropertyLine.code)
                put("isVertical", r.isVertical.code)
                put("isAnchorRodCentered", r.isAnchorRodCentered.code)
                put("isAlleyArmParallel", r.isAlleyArmParallel.code)
                put("poleErectionDate", r.poleErectionDate)
                put("dateInspected", r.dateInspected)
                put("remarks", r.remarks)
                put("photoDriveId", r.photoDriveId)
                put("photoUrl", r.photoUrl)
                put("photoLocalPath", r.photoLocalPath)
                put("inspectedBy", r.inspectedBy)
                put("updatedAt", r.updatedAt)
            })
        }
    }
}
