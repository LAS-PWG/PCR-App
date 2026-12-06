package com.example.data.remote

import com.example.domain.model.*

object GoogleSheetsMapper {

    val USERS_HEADER = listOf(
        "id", "username", "email", "fullName", "role",
        "passwordSalt", "passwordHash", "active", "modulesCsv",
        "assignedSiteIdsCsv", "createdAt"
    )

    val PROJECTS_HEADER = listOf(
        "id", "siteCode", "siteName", "location", "createdBy", "createdAt"
    )

    val BATCHES_HEADER = listOf(
        "id", "projectId", "siteCode", "batchNumber", "pcaNumbersCsv",
        "assignedPcoId", "assignedPcoName", "meralcoStartDate", "status",
        "createdBy", "createdAt", "assignedPeId", "assignedPeName",
        "assignedPco2Id", "assignedPco2Name"
    )

    val POLES_HEADER = listOf(
        "id", "projectId", "batchId", "pcaNumber", "poleNumber",
        "locationLotA", "locationLotB", "poleType", "hasGuying",
        "hasAlleyArm", "hasTransformer", "refImageDriveId", "refImageUrl",
        "refImageLocalPath", "assignedPcoId", "overallStatus", "createdBy", "createdAt"
    )

    val FIELD_UPDATES_HEADER = listOf(
        "id", "poleId", "poleNumber", "batchId", "category", "status",
        "notes", "photoDriveId", "photoUrl", "photoLocalPath",
        "updatedBy", "updatedByRole", "timestamp"
    )

    val ISSUES_HEADER = listOf(
        "id", "poleId", "poleNumber", "batchId", "siteCode", "category",
        "severity", "title", "description", "status", "photoDriveId",
        "photoUrl", "photoLocalPath", "reportedBy", "reportedAt",
        "resolutionNotes", "resolvedBy", "resolvedAt"
    )

    val FINAL_INSPECTIONS_HEADER = listOf(
        "id", "poleId", "poleNumber", "batchId", "siteCode", "pcaNumber",
        "locationLotA", "locationLotB", "unitConstructedA", "unitConstructedB",
        "platePoleNumber", "isCenterBetweenLots", "isOutsidePropertyLine",
        "isVertical", "isAnchorRodCentered", "isAlleyArmParallel",
        "poleErectionDate", "dateInspected", "remarks",
        "photoDriveId", "photoUrl", "photoLocalPath", "inspectedBy", "updatedAt"
    )

    private fun safeCell(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.isNotEmpty() && trimmed[0] in listOf('=', '+', '-', '@')) {
            "'$trimmed"
        } else {
            trimmed
        }
    }

    private fun readCell(row: List<String>, index: Int): String =
        row.getOrNull(index)?.removePrefix("'")?.trim().orEmpty()

    fun usersToRows(users: List<UserAccount>): List<List<String>> =
        listOf(USERS_HEADER) + users.map { u ->
            listOf(
                u.id,
                safeCell(u.username),
                safeCell(u.email),
                safeCell(u.fullName),
                u.role.name,
                u.passwordSalt,
                u.passwordHash,
                u.active.toString(),
                u.enabledModules.joinToString(",") { it.name },
                u.assignedSiteIds.joinToString(","),
                u.createdAt
            )
        }

    fun rowsToUsers(rows: List<List<String>>): List<UserAccount> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val username = readCell(row, 1)
            if (id.isBlank() || username.isBlank()) return@mapNotNull null
            val role = runCatching { AppRole.valueOf(readCell(row, 4)) }.getOrDefault(AppRole.VIEWER)
            val modulesRaw = readCell(row, 8)
            val modules = if (modulesRaw.isBlank()) {
                role.defaultModules().toList()
            } else {
                modulesRaw.split(",").mapNotNull { token ->
                    runCatching { AppModule.valueOf(token.trim()) }.getOrNull()
                }
            }
            val sites = readCell(row, 9).split(",").map { it.trim() }.filter { it.isNotBlank() }
            UserAccount(
                id = id,
                username = username,
                email = readCell(row, 2),
                fullName = readCell(row, 3),
                role = role,
                passwordSalt = readCell(row, 5),
                passwordHash = readCell(row, 6),
                active = readCell(row, 7).ifBlank { "true" }.toBooleanStrictOrNull() ?: true,
                enabledModules = modules,
                assignedSiteIds = sites,
                createdAt = readCell(row, 10)
            )
        }

    fun projectsToRows(projects: List<ProjectSite>): List<List<String>> =
        listOf(PROJECTS_HEADER) + projects.map { p ->
            listOf(p.id, safeCell(p.siteCode), safeCell(p.siteName), safeCell(p.location), safeCell(p.createdBy), p.createdAt)
        }

    fun rowsToProjects(rows: List<List<String>>): List<ProjectSite> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val code = readCell(row, 1)
            if (id.isBlank() || code.isBlank()) return@mapNotNull null
            ProjectSite(
                id = id,
                siteCode = code,
                siteName = readCell(row, 2),
                location = readCell(row, 3),
                createdBy = readCell(row, 4),
                createdAt = readCell(row, 5)
            )
        }

    fun batchesToRows(batches: List<ProjectBatch>): List<List<String>> =
        listOf(BATCHES_HEADER) + batches.map { b ->
            listOf(
                b.id, b.projectId, safeCell(b.siteCode), safeCell(b.batchNumber),
                b.pcaNumbers.joinToString(",") { safeCell(it) },
                b.assignedPcoId, safeCell(b.assignedPcoName), b.meralcoStartDate,
                b.status, safeCell(b.createdBy), b.createdAt,
                b.assignedPeId, safeCell(b.assignedPeName),
                b.assignedPco2Id, safeCell(b.assignedPco2Name)
            )
        }

    fun rowsToBatches(rows: List<List<String>>): List<ProjectBatch> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val batchNo = readCell(row, 3)
            if (id.isBlank() || batchNo.isBlank()) return@mapNotNull null
            ProjectBatch(
                id = id,
                projectId = readCell(row, 1),
                siteCode = readCell(row, 2),
                batchNumber = batchNo,
                pcaNumbers = readCell(row, 4).split(",").map { it.trim() }.filter { it.isNotBlank() },
                assignedPcoId = readCell(row, 5),
                assignedPcoName = readCell(row, 6),
                meralcoStartDate = readCell(row, 7),
                status = readCell(row, 8).ifBlank { "ACTIVE" },
                createdBy = readCell(row, 9),
                createdAt = readCell(row, 10),
                assignedPeId = readCell(row, 11),
                assignedPeName = readCell(row, 12),
                assignedPco2Id = readCell(row, 13),
                assignedPco2Name = readCell(row, 14)
            )
        }

    fun polesToRows(poles: List<PoleSpec>): List<List<String>> =
        listOf(POLES_HEADER) + poles.map { p ->
            listOf(
                p.id, p.projectId, p.batchId, safeCell(p.pcaNumber), safeCell(p.poleNumber),
                safeCell(p.locationLotA), safeCell(p.locationLotB), p.poleType.name,
                p.hasGuying.toString(), p.hasAlleyArm.toString(), p.hasTransformer.toString(),
                p.refImageDriveId, p.refImageUrl, p.refImageLocalPath,
                p.assignedPcoId, p.overallStatus, safeCell(p.createdBy), p.createdAt
            )
        }

    fun rowsToPoles(rows: List<List<String>>): List<PoleSpec> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val poleNo = readCell(row, 4)
            if (id.isBlank() || poleNo.isBlank()) return@mapNotNull null
            PoleSpec(
                id = id,
                projectId = readCell(row, 1),
                batchId = readCell(row, 2),
                pcaNumber = readCell(row, 3),
                poleNumber = poleNo,
                locationLotA = readCell(row, 5),
                locationLotB = readCell(row, 6),
                poleType = runCatching { PoleType.valueOf(readCell(row, 7)) }.getOrDefault(PoleType.PRIMARY),
                hasGuying = readCell(row, 8).toBooleanStrictOrNull() ?: false,
                hasAlleyArm = readCell(row, 9).toBooleanStrictOrNull() ?: false,
                hasTransformer = readCell(row, 10).toBooleanStrictOrNull() ?: false,
                refImageDriveId = readCell(row, 11),
                refImageUrl = readCell(row, 12),
                refImageLocalPath = readCell(row, 13),
                assignedPcoId = readCell(row, 14),
                overallStatus = readCell(row, 15).ifBlank { "PENDING" },
                createdBy = readCell(row, 16),
                createdAt = readCell(row, 17)
            )
        }

    fun fieldUpdatesToRows(updates: List<FieldUpdate>): List<List<String>> =
        listOf(FIELD_UPDATES_HEADER) + updates.map { u ->
            listOf(
                u.id, u.poleId, safeCell(u.poleNumber), u.batchId, u.category.name, u.status.name,
                safeCell(u.notes), u.photoDriveId, u.photoUrl, u.photoLocalPath,
                safeCell(u.updatedBy), safeCell(u.updatedByRole), u.timestamp
            )
        }

    fun rowsToFieldUpdates(rows: List<List<String>>): List<FieldUpdate> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val poleId = readCell(row, 1)
            if (id.isBlank() || poleId.isBlank()) return@mapNotNull null
            FieldUpdate(
                id = id,
                poleId = poleId,
                poleNumber = readCell(row, 2),
                batchId = readCell(row, 3),
                category = runCatching { WorkCategory.valueOf(readCell(row, 4)) }.getOrDefault(WorkCategory.EXCAVATION),
                status = runCatching { WorkStatus.valueOf(readCell(row, 5)) }.getOrDefault(WorkStatus.ONGOING),
                notes = readCell(row, 6),
                photoDriveId = readCell(row, 7),
                photoUrl = readCell(row, 8),
                photoLocalPath = readCell(row, 9),
                updatedBy = readCell(row, 10),
                updatedByRole = readCell(row, 11),
                timestamp = readCell(row, 12)
            )
        }

    fun issuesToRows(issues: List<PoleIssue>): List<List<String>> =
        listOf(ISSUES_HEADER) + issues.map { i ->
            listOf(
                i.id, i.poleId, safeCell(i.poleNumber), i.batchId, safeCell(i.siteCode),
                i.category.name, i.severity.name, safeCell(i.title), safeCell(i.description),
                i.status.name, i.photoDriveId, i.photoUrl, i.photoLocalPath,
                safeCell(i.reportedBy), i.reportedAt, safeCell(i.resolutionNotes),
                safeCell(i.resolvedBy), i.resolvedAt
            )
        }

    fun rowsToIssues(rows: List<List<String>>): List<PoleIssue> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val title = readCell(row, 7)
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            PoleIssue(
                id = id,
                poleId = readCell(row, 1),
                poleNumber = readCell(row, 2),
                batchId = readCell(row, 3),
                siteCode = readCell(row, 4),
                category = runCatching { WorkCategory.valueOf(readCell(row, 5)) }.getOrDefault(WorkCategory.LOCATION_ENCROACHMENT),
                severity = runCatching { IssueSeverity.valueOf(readCell(row, 6)) }.getOrDefault(IssueSeverity.MEDIUM),
                title = title,
                description = readCell(row, 8),
                status = runCatching { IssueStatus.valueOf(readCell(row, 9)) }.getOrDefault(IssueStatus.OPEN),
                photoDriveId = readCell(row, 10),
                photoUrl = readCell(row, 11),
                photoLocalPath = readCell(row, 12),
                reportedBy = readCell(row, 13),
                reportedAt = readCell(row, 14),
                resolutionNotes = readCell(row, 15),
                resolvedBy = readCell(row, 16),
                resolvedAt = readCell(row, 17)
            )
        }

    fun finalInspectionsToRows(records: List<FinalInspectionRecord>): List<List<String>> =
        listOf(FINAL_INSPECTIONS_HEADER) + records.map { r ->
            listOf(
                r.id, r.poleId, safeCell(r.poleNumber), r.batchId, safeCell(r.siteCode),
                safeCell(r.pcaNumber), safeCell(r.locationLotA), safeCell(r.locationLotB),
                safeCell(r.unitConstructedA), safeCell(r.unitConstructedB), safeCell(r.platePoleNumber),
                r.isCenterBetweenLots.code, r.isOutsidePropertyLine.code, r.isVertical.code,
                r.isAnchorRodCentered.code, r.isAlleyArmParallel.code,
                r.poleErectionDate, r.dateInspected, safeCell(r.remarks),
                r.photoDriveId, r.photoUrl, r.photoLocalPath, safeCell(r.inspectedBy), r.updatedAt
            )
        }

    fun rowsToFinalInspections(rows: List<List<String>>): List<FinalInspectionRecord> =
        rows.drop(1).mapNotNull { row ->
            val id = readCell(row, 0)
            val poleId = readCell(row, 1)
            if (id.isBlank() || poleId.isBlank()) return@mapNotNull null
            FinalInspectionRecord(
                id = id,
                poleId = poleId,
                poleNumber = readCell(row, 2),
                batchId = readCell(row, 3),
                siteCode = readCell(row, 4),
                pcaNumber = readCell(row, 5),
                locationLotA = readCell(row, 6),
                locationLotB = readCell(row, 7),
                unitConstructedA = readCell(row, 8),
                unitConstructedB = readCell(row, 9),
                platePoleNumber = readCell(row, 10),
                isCenterBetweenLots = parseCheckMark(readCell(row, 11)),
                isOutsidePropertyLine = parseCheckMark(readCell(row, 12)),
                isVertical = parseCheckMark(readCell(row, 13)),
                isAnchorRodCentered = parseCheckMark(readCell(row, 14)),
                isAlleyArmParallel = parseCheckMark(readCell(row, 15)),
                poleErectionDate = readCell(row, 16),
                dateInspected = readCell(row, 17),
                remarks = readCell(row, 18),
                photoDriveId = readCell(row, 19),
                photoUrl = readCell(row, 20),
                photoLocalPath = readCell(row, 21),
                inspectedBy = readCell(row, 22),
                updatedAt = readCell(row, 23)
            )
        }

    private fun parseCheckMark(code: String): CheckMark = when (code.uppercase()) {
        "Y", "YES" -> CheckMark.YES
        "N", "NO" -> CheckMark.NO
        "N/A", "NA" -> CheckMark.NA
        else -> CheckMark.UNSET
    }

    /**
     * Parses CSV or tab-separated rows for PWG Engineer bulk pole uploads.
     * Columns: PCA Number, Pole Number, Block/Lot A, Block/Lot B, Type (Primary/Secondary/Stub), Guying (Y/N), Alley Arm (Y/N), Transformer (Y/N)
     */
    fun parseBulkPolesCsv(
        rawText: String,
        projectId: String,
        batchId: String,
        defaultPca: String,
        assignedPcoId: String,
        createdBy: String,
        timestamp: String
    ): List<PoleSpec> {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val results = mutableListOf<PoleSpec>()
        for ((index, line) in lines.withIndex()) {
            val delimiter = if (line.contains("\t")) "\t" else ","
            val cols = line.split(delimiter).map { it.trim().trim('"') }
            if (index == 0 && (cols.firstOrNull()?.contains("pca", ignoreCase = true) == true ||
                    cols.getOrNull(1)?.contains("pole", ignoreCase = true) == true)) {
                continue
            }
            if (cols.size < 2) continue
            val pca = cols.getOrNull(0).orEmpty().ifBlank { defaultPca }
            val poleNum = cols.getOrNull(1).orEmpty()
            if (poleNum.isBlank()) continue
            val lotA = cols.getOrNull(2).orEmpty().ifBlank { "TBD" }
            val lotB = cols.getOrNull(3).orEmpty()
            val typeStr = cols.getOrNull(4).orEmpty().uppercase()
            val poleType = when {
                typeStr.startsWith("SEC") -> PoleType.SECONDARY
                typeStr.startsWith("STUB") -> PoleType.STUB
                else -> PoleType.PRIMARY
            }
            val guying = cols.getOrNull(5).orEmpty().let { it.equals("Y", true) || it.equals("YES", true) || it.equals("TRUE", true) || it.contains("WITH", true) && !it.contains("WITHOUT", true) }
            val alley = cols.getOrNull(6).orEmpty().let { it.equals("Y", true) || it.equals("YES", true) || it.equals("TRUE", true) || it.contains("WITH", true) && !it.contains("WITHOUT", true) }
            val transformer = cols.getOrNull(7).orEmpty().let { it.equals("Y", true) || it.equals("YES", true) || it.equals("TRUE", true) || it.contains("WITH", true) && !it.contains("WITHOUT", true) }

            results.add(
                PoleSpec(
                    id = "POLE-${System.currentTimeMillis()}-${index}",
                    projectId = projectId,
                    batchId = batchId,
                    pcaNumber = pca,
                    poleNumber = poleNum,
                    locationLotA = lotA,
                    locationLotB = lotB,
                    poleType = poleType,
                    hasGuying = guying,
                    hasAlleyArm = alley,
                    hasTransformer = transformer,
                    assignedPcoId = assignedPcoId,
                    overallStatus = "PENDING",
                    createdBy = createdBy,
                    createdAt = timestamp
                )
            )
        }
        return results
    }
}
