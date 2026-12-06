package com.example.domain.model

import com.squareup.moshi.JsonClass

object WorkspaceConfig {
    const val DEFAULT_SPREADSHEET_ID = "1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY"
    const val DEFAULT_DRIVE_FOLDER_ID = "1UmQ3YZKjNz3AzH501sryAqtP7VsUVsA4"
    const val DEFAULT_APPS_SCRIPT_API_URL = "https://script.google.com/macros/s/AKfycbwK0yBhXR1h6BAMHEu8stk75g1JVggzZ8t7lYOkBIFJXizsmZ0H7kSSjy47Sj22PxiIYA/exec"
    const val DEFAULT_WEB_PORTAL_URL = "https://las-pwg.github.io/PCR-App/"

    const val TAB_USERS = "Users"
    const val TAB_PROJECTS = "Projects"
    const val TAB_BATCHES = "Batches"
    const val TAB_POLES = "Poles"
    const val TAB_FIELD_UPDATES = "FieldUpdates"
    const val TAB_ISSUES = "Issues"
    const val TAB_FINAL_INSPECTIONS = "FinalInspections"
    const val TAB_POLE_AUDITS = "PoleAudits"

    val ALL_TABS = listOf(
        TAB_USERS,
        TAB_PROJECTS,
        TAB_BATCHES,
        TAB_POLES,
        TAB_FIELD_UPDATES,
        TAB_ISSUES,
        TAB_FINAL_INSPECTIONS,
        TAB_POLE_AUDITS
    )
}

enum class AppRole(val label: String, val shortLabel: String) {
    ADMIN("System Administrator", "Admin"),
    PWG_ENGINEER("PWG Engineer", "PWG Engr"),
    SPE("Senior Project Engineer (SPE)", "SPE"),
    PE("Project Engineer (PE)", "PE"),
    PCO_INSPECTOR("Pole Correction Officer", "PCO"),
    VIEWER("Read-Only Auditor", "Viewer");

    fun isSiteEngineerRole(): Boolean =
        this == PWG_ENGINEER || this == SPE || this == PE

    fun defaultModules(): Set<AppModule> = when (this) {
        ADMIN -> AppModule.entries.toSet()
        PWG_ENGINEER, SPE, PE -> setOf(
            AppModule.DASHBOARD,
            AppModule.PWG_PROJECTS,
            AppModule.ISSUE_MONITORING,
            AppModule.FINAL_INSPECTION,
            AppModule.POLE_AUDIT
        )
        PCO_INSPECTOR -> setOf(
            AppModule.DASHBOARD,
            AppModule.PCO_FIELD_UPDATES,
            AppModule.CAMERA_DRIVE_UPLOAD,
            AppModule.ISSUE_MONITORING,
            AppModule.FINAL_INSPECTION
        )
        VIEWER -> setOf(
            AppModule.DASHBOARD,
            AppModule.ISSUE_MONITORING,
            AppModule.FINAL_INSPECTION
        )
    }
}

enum class AppModule(val label: String, val description: String) {
    DASHBOARD("Command Overview", "Live KPIs, batch progress, and Google Sync controls"),
    PWG_PROJECTS("PWG Project & PCA Setup", "Create/edit sites, batches, link PCAs, poles, reference images, and CSV bulk import"),
    PCO_FIELD_UPDATES("PCO Field Inspection", "Tag Meralco start dates and log multi-stage pole construction progress"),
    CAMERA_DRIVE_UPLOAD("Camera & Drive Upload", "Capture timestamped watermarked photos and upload to Google Drive"),
    ISSUE_MONITORING("Issue Monitoring", "Log field issues, track severity, and record PWG engineering resolutions"),
    FINAL_INSPECTION("Final Inspection Report", "Complete Rev 2022Jan25 per-pole checklists (A–H) and export reports"),
    POLE_AUDIT("PWG Pole Audit", "Conduct independent PWG pole audits using the Rev 2022Jan25 format"),
    ACCOUNT_MANAGEMENT("Accounts & Access Control", "Manage users, access levels, and per-user modular permissions")
}

@JsonClass(generateAdapter = true)
data class UserAccount(
    val id: String,
    val username: String,
    val email: String,
    val fullName: String,
    val role: AppRole,
    val passwordSalt: String,
    val passwordHash: String,
    val active: Boolean = true,
    val enabledModules: List<AppModule> = role.defaultModules().toList(),
    val assignedSiteIds: List<String> = emptyList(),
    val createdAt: String = ""
) {
    fun hasModule(module: AppModule): Boolean =
        active && (role == AppRole.ADMIN || enabledModules.contains(module))
}

@JsonClass(generateAdapter = true)
data class ProjectSite(
    val id: String,
    val siteCode: String,
    val siteName: String,
    val location: String,
    val createdBy: String,
    val createdAt: String
)

@JsonClass(generateAdapter = true)
data class ProjectBatch(
    val id: String,
    val projectId: String,
    val siteCode: String,
    val batchNumber: String,
    val pcaNumbers: List<String> = emptyList(),
    val assignedPcoId: String = "",
    val assignedPcoName: String = "",
    val assignedPeId: String = "",
    val assignedPeName: String = "",
    val assignedPco2Id: String = "",
    val assignedPco2Name: String = "",
    val meralcoStartDate: String = "",
    val status: String = "ACTIVE",
    val createdBy: String = "",
    val createdAt: String = ""
) {
    fun isUserAssigned(userId: String): Boolean =
        userId.isNotBlank() && (assignedPeId == userId || assignedPcoId == userId || assignedPco2Id == userId)

    val assignmentSummary: String
        get() = buildList {
            if (assignedPeName.isNotBlank()) add("PE: $assignedPeName")
            if (assignedPcoName.isNotBlank()) add("PCO 1: $assignedPcoName")
            if (assignedPco2Name.isNotBlank()) add("PCO 2: $assignedPco2Name")
        }.joinToString(" • ").ifBlank { "Unassigned" }
}

enum class PoleType(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    STUB("Stub")
}

@JsonClass(generateAdapter = true)
data class PoleSpec(
    val id: String,
    val projectId: String,
    val batchId: String,
    val pcaNumber: String,
    val poleNumber: String,
    val locationLotA: String,
    val locationLotB: String = "",
    val poleType: PoleType = PoleType.PRIMARY,
    val hasGuying: Boolean = false,
    val hasAlleyArm: Boolean = false,
    val hasTransformer: Boolean = false,
    val refImageDriveId: String = "",
    val refImageUrl: String = "",
    val refImageLocalPath: String = "",
    val assignedPcoId: String = "",
    val overallStatus: String = "PENDING",
    val createdBy: String = "",
    val createdAt: String = ""
) {
    val locationSummary: String
        get() = if (locationLotB.isBlank()) locationLotA else "$locationLotA / $locationLotB"
}

enum class WorkCategory(val label: String, val shortLabel: String) {
    EXCAVATION("Excavation", "Excavation"),
    POLE_ERECTION("Pole Erection", "Erection"),
    GUYING_INSTALLATION("Guying Installation", "Guying"),
    TRANSFORMER_INSTALLATION("Transformer Installation", "Transformer"),
    ALLEY_ARM_INSTALLATION("Alley Arm Installation", "Alley Arm"),
    CABLING_INSTALLATION("Cabling Installation", "Cabling"),
    LOCATION_ENCROACHMENT("Location & Encroachment", "Loc/Encroach")
}

enum class WorkStatus(val label: String) {
    NOT_STARTED("Not Started"),
    ONGOING("Ongoing"),
    DONE("Done")
}

@JsonClass(generateAdapter = true)
data class FieldUpdate(
    val id: String,
    val poleId: String,
    val poleNumber: String,
    val batchId: String,
    val category: WorkCategory,
    val status: WorkStatus,
    val notes: String,
    val photoDriveId: String = "",
    val photoUrl: String = "",
    val photoLocalPath: String = "",
    val updatedBy: String,
    val updatedByRole: String,
    val timestamp: String
)

enum class IssueSeverity(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    CRITICAL("Critical")
}

enum class IssueStatus(val label: String) {
    OPEN("Open"),
    IN_REVIEW("In Review"),
    RESOLVED("Resolved")
}

@JsonClass(generateAdapter = true)
data class PoleIssue(
    val id: String,
    val poleId: String,
    val poleNumber: String,
    val batchId: String,
    val siteCode: String,
    val category: WorkCategory,
    val severity: IssueSeverity,
    val title: String,
    val description: String,
    val status: IssueStatus = IssueStatus.OPEN,
    val photoDriveId: String = "",
    val photoUrl: String = "",
    val photoLocalPath: String = "",
    val reportedBy: String,
    val reportedAt: String,
    val resolutionNotes: String = "",
    val resolvedBy: String = "",
    val resolvedAt: String = ""
)

enum class CheckMark(val code: String, val label: String) {
    UNSET("", "—"),
    YES("Y", "Yes (Y)"),
    NO("N", "No (N)"),
    NA("N/A", "N/A")
}

@JsonClass(generateAdapter = true)
data class FinalInspectionRecord(
    val id: String,
    val poleId: String,
    val poleNumber: String,
    val batchId: String,
    val siteCode: String,
    val pcaNumber: String,
    val locationLotA: String,
    val locationLotB: String,
    val unitConstructedA: String = "",
    val unitConstructedB: String = "",
    val platePoleNumber: String = "",
    val isCenterBetweenLots: CheckMark = CheckMark.UNSET,
    val isOutsidePropertyLine: CheckMark = CheckMark.UNSET,
    val isVertical: CheckMark = CheckMark.UNSET,
    val isAnchorRodCentered: CheckMark = CheckMark.UNSET,
    val isAlleyArmParallel: CheckMark = CheckMark.UNSET,
    val poleErectionDate: String = "",
    val dateInspected: String = "",
    val remarks: String = "",
    val photoDriveId: String = "",
    val photoUrl: String = "",
    val photoLocalPath: String = "",
    val inspectedBy: String = "",
    val updatedAt: String = ""
) {
    val isComplete: Boolean
        get() = platePoleNumber.isNotBlank() &&
            isCenterBetweenLots != CheckMark.UNSET &&
            isOutsidePropertyLine != CheckMark.UNSET &&
            isVertical != CheckMark.UNSET &&
            dateInspected.isNotBlank()

    val hasDefects: Boolean
        get() = listOf(
            isCenterBetweenLots,
            isOutsidePropertyLine,
            isVertical,
            isAnchorRodCentered,
            isAlleyArmParallel
        ).any { it == CheckMark.NO }
}

@JsonClass(generateAdapter = true)
data class WorkspaceData(
    val spreadsheetId: String = WorkspaceConfig.DEFAULT_SPREADSHEET_ID,
    val driveFolderId: String = WorkspaceConfig.DEFAULT_DRIVE_FOLDER_ID,
    val appsScriptApiUrl: String = WorkspaceConfig.DEFAULT_APPS_SCRIPT_API_URL,
    val webPortalUrl: String = WorkspaceConfig.DEFAULT_WEB_PORTAL_URL,
    val githubRepo: String = "las-pwg/PCR-App",
    val users: List<UserAccount> = emptyList(),
    val projects: List<ProjectSite> = emptyList(),
    val batches: List<ProjectBatch> = emptyList(),
    val poles: List<PoleSpec> = emptyList(),
    val fieldUpdates: List<FieldUpdate> = emptyList(),
    val issues: List<PoleIssue> = emptyList(),
    val finalInspections: List<FinalInspectionRecord> = emptyList(),
    val poleAudits: List<FinalInspectionRecord> = emptyList(),
    val lastSyncedAt: String = "",
    val hasPendingSync: Boolean = false
)
