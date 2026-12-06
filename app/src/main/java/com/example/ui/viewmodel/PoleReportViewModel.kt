package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DailyDataUsageState
import com.example.data.local.NetworkStatusMonitor
import com.example.data.local.PhotoWatermarkEngine
import com.example.data.local.WatermarkDetails
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateInfo
import com.example.data.remote.GoogleSheetsMapper
import com.example.data.repository.DrivePhotoUploadResult
import com.example.data.repository.PoleReportRepository
import com.example.domain.model.*
import com.example.security.PasswordHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class NavTab(val route: String, val module: AppModule) {
    DASHBOARD("dashboard", AppModule.DASHBOARD),
    PWG_SETUP("pwg_setup", AppModule.PWG_PROJECTS),
    PCO_FIELD("pco_field", AppModule.PCO_FIELD_UPDATES),
    ISSUES("issues", AppModule.ISSUE_MONITORING),
    FINAL_REPORT("final_report", AppModule.FINAL_INSPECTION),
    POLE_AUDIT("pole_audit", AppModule.POLE_AUDIT),
    ACCOUNTS("accounts", AppModule.ACCOUNT_MANAGEMENT)
}

data class MainUiState(
    val isLoading: Boolean = true,
    val isSigningIn: Boolean = false,
    val isSyncing: Boolean = false,
    val isUploadingPhoto: Boolean = false,
    val workspace: WorkspaceData = WorkspaceData(),
    val currentUser: UserAccount? = null,
    val selectedTab: NavTab = NavTab.DASHBOARD,
    val isGoogleConnected: Boolean = false,
    val isAppsScriptConnected: Boolean = false,
    val googleEmail: String = "",
    val googleDisplayName: String = "",
    val isDeviceOnline: Boolean = true,
    val networkTransportLabel: String = "Online",
    val offlineFilingMode: Boolean = false,
    val dataUsage: DailyDataUsageState = DailyDataUsageState(),
    val syncStatusMessage: String = "",
    val snackbarMessage: String? = null,
    val errorMessage: String? = null,
    val selectedProjectId: String? = null,
    val selectedBatchId: String? = null,
    val selectedPoleId: String? = null,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null
) {
    val needsFirstRunSetup: Boolean
        get() = false

    val availableTabs: List<NavTab>
        get() {
            val user = currentUser ?: return emptyList()
            return NavTab.entries.filter { user.hasModule(it.module) }
        }

    val pendingPhotoUploadsCount: Int
        get() {
            val p = workspace.poles.count { it.refImageLocalPath.isNotBlank() && it.refImageDriveId.isBlank() }
            val u = workspace.fieldUpdates.count { it.photoLocalPath.isNotBlank() && it.photoDriveId.isBlank() }
            val i = workspace.issues.count { it.photoLocalPath.isNotBlank() && it.photoDriveId.isBlank() }
            val f = workspace.finalInspections.count { it.photoLocalPath.isNotBlank() && it.photoDriveId.isBlank() }
            val a = workspace.poleAudits.count { it.photoLocalPath.isNotBlank() && it.photoDriveId.isBlank() }
            return p + u + i + f + a
        }

    val hasAnyPendingOfflineData: Boolean
        get() = workspace.hasPendingSync || pendingPhotoUploadsCount > 0
}

class PoleReportViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PoleReportRepository(application.applicationContext)
    private val networkMonitor = NetworkStatusMonitor(application.applicationContext)

    // Live Apps Script HMAC session token (persisted in private DataStore for 30-day field sessions)
    private var appsScriptToken: String? = null

    // Optional Google OAuth access token (kept in memory only)
    private var googleAccessToken: String? = null

    private fun hasActiveCloudSync(): Boolean =
        !appsScriptToken.isNullOrBlank() || !googleAccessToken.isNullOrBlank()

    private fun activeAppsScriptUrl(): String =
        _uiState.value.workspace.appsScriptApiUrl.trim().ifBlank { WorkspaceConfig.DEFAULT_APPS_SCRIPT_API_URL }

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        loadInitialState()
        observeDataUsage()
        observeConnectivity()
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.unregister()
    }

    private fun observeDataUsage() {
        viewModelScope.launch {
            repository.dataUsageTracker.usage.collect { usage ->
                _uiState.update { it.copy(dataUsage = usage) }
            }
        }
    }

    private fun observeConnectivity() {
        viewModelScope.launch {
            var wasOffline = false
            networkMonitor.status.collect { net ->
                _uiState.update {
                    it.copy(
                        isDeviceOnline = net.isOnline,
                        networkTransportLabel = net.transportLabel
                    )
                }
                if (wasOffline && net.isOnline) {
                    val state = _uiState.value
                    // When internet returns and user is in default Online Mode with pending items, auto-sync
                    if (!state.offlineFilingMode && state.hasAnyPendingOfflineData && hasActiveCloudSync()) {
                        syncPushToSheets(silent = false)
                    } else if (state.hasAnyPendingOfflineData) {
                        _uiState.update {
                            it.copy(snackbarMessage = "Internet restored (${net.transportLabel}). Tap Sync to push pending offline entries.")
                        }
                    }
                }
                wasOffline = !net.isOnline
            }
        }
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val loaded = repository.loadLocalWorkspace()
            val normalizedPortalUrl = when {
                loaded.webPortalUrl.isBlank() || loaded.webPortalUrl.contains("script.google.com") ->
                    WorkspaceConfig.DEFAULT_WEB_PORTAL_URL
                else -> loaded.webPortalUrl
            }
            val workspace = loaded.copy(
                appsScriptApiUrl = loaded.appsScriptApiUrl.ifBlank { WorkspaceConfig.DEFAULT_APPS_SCRIPT_API_URL },
                webPortalUrl = normalizedPortalUrl,
                githubRepo = loaded.githubRepo.ifBlank { "las-pwg/PCR-App" }
            )
            val session = repository.loadSession()
            val savedToken = session.appsScriptToken.trim()
            if (savedToken.isNotBlank()) {
                appsScriptToken = savedToken
            }
            val activeUser = workspace.users.firstOrNull { it.id == session.activeUserId && it.active }
            val defaultTab = activeUser?.let { firstAllowedTab(it) } ?: NavTab.DASHBOARD
            val net = networkMonitor.readCurrentStatus()
            val liveApiReady = activeUser != null && !appsScriptToken.isNullOrBlank()

            _uiState.update {
                it.copy(
                    isLoading = false,
                    workspace = workspace,
                    currentUser = activeUser,
                    selectedTab = defaultTab,
                    isGoogleConnected = liveApiReady,
                    isAppsScriptConnected = liveApiReady,
                    googleEmail = session.googleEmail.ifBlank { activeUser?.email.orEmpty() },
                    googleDisplayName = session.googleDisplayName.ifBlank { activeUser?.fullName.orEmpty() },
                    offlineFilingMode = session.offlineFilingMode,
                    isDeviceOnline = net.isOnline,
                    networkTransportLabel = net.transportLabel,
                    syncStatusMessage = if (liveApiReady) "Connected to Google Sheets & Drive" else "",
                    selectedProjectId = workspace.projects.firstOrNull()?.id,
                    selectedBatchId = workspace.batches.firstOrNull()?.id,
                    selectedPoleId = workspace.poles.firstOrNull()?.id
                )
            }

            // Automatically sync on startup if signed in and online
            if (liveApiReady && net.isOnline) {
                val stateNow = _uiState.value
                if (stateNow.hasAnyPendingOfflineData && !stateNow.offlineFilingMode) {
                    syncPushToSheets(silent = true)
                } else {
                    syncPullFromSheets(silent = true)
                }
            }
        }
    }

    fun setOfflineFilingMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveOfflineFilingMode(enabled)
            _uiState.update {
                it.copy(
                    offlineFilingMode = enabled,
                    snackbarMessage = if (enabled) {
                        "Offline Filing Mode ON — entries & photos save locally until you tap Sync."
                    } else {
                        "Online Mode restored (default) — new updates sync automatically when connected."
                    }
                )
            }
            val state = _uiState.value
            if (!enabled && state.isDeviceOnline && state.hasAnyPendingOfflineData && hasActiveCloudSync()) {
                syncPushToSheets(silent = false)
            }
        }
    }

    fun updateDailyDataLimitMb(limitMb: Int) {
        viewModelScope.launch {
            repository.dataUsageTracker.updateDailyLimitMb(limitMb)
            _uiState.update { it.copy(snackbarMessage = "Daily data limit set to $limitMb MB") }
        }
    }

    fun resetDailyDataUsage() {
        viewModelScope.launch {
            repository.dataUsageTracker.resetTodayUsage()
            _uiState.update { it.copy(snackbarMessage = "Today's data usage counter reset") }
        }
    }

    fun refreshDataUsageStats() {
        viewModelScope.launch {
            repository.dataUsageTracker.refreshFromSystemStats()
        }
    }

    private fun firstAllowedTab(user: UserAccount): NavTab =
        NavTab.entries.firstOrNull { user.hasModule(it.module) } ?: NavTab.DASHBOARD

    fun consumeMessages() {
        _uiState.update { it.copy(snackbarMessage = null, errorMessage = null) }
    }

    fun selectTab(tab: NavTab) {
        val user = _uiState.value.currentUser ?: return
        if (!user.hasModule(tab.module)) {
            _uiState.update { it.copy(errorMessage = "Access denied: ${tab.module.label} is disabled for your account.") }
            return
        }
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectProject(projectId: String?) {
        val batchesForProject = _uiState.value.workspace.batches.filter { projectId == null || it.projectId == projectId }
        val firstBatch = batchesForProject.firstOrNull()?.id
        val firstPole = _uiState.value.workspace.poles.firstOrNull { firstBatch == null || it.batchId == firstBatch }?.id
        _uiState.update {
            it.copy(
                selectedProjectId = projectId,
                selectedBatchId = firstBatch,
                selectedPoleId = firstPole
            )
        }
    }

    fun selectBatch(batchId: String?) {
        val firstPole = _uiState.value.workspace.poles.firstOrNull { batchId == null || it.batchId == batchId }?.id
        _uiState.update { it.copy(selectedBatchId = batchId, selectedPoleId = firstPole) }
    }

    fun selectPole(poleId: String?) {
        _uiState.update { it.copy(selectedPoleId = poleId) }
    }

    // ==================== AUTH & FIRST-RUN BOOTSTRAP ====================

    fun completeFirstRunAdminSetup(
        fullName: String,
        username: String,
        email: String,
        password: String
    ) {
        val cleanName = fullName.trim()
        val cleanUser = username.trim().lowercase()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.isBlank() || cleanUser.length < 3 || password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Enter a full name, username (3+ chars), and password (6+ chars).") }
            return
        }
        viewModelScope.launch {
            val (salt, hash) = withContext(Dispatchers.Default) {
                PasswordHasher.hashPassword(password.toCharArray())
            }
            val admin = UserAccount(
                id = "USR-ADMIN-${System.currentTimeMillis()}",
                username = cleanUser,
                email = cleanEmail,
                fullName = cleanName,
                role = AppRole.ADMIN,
                passwordSalt = salt,
                passwordHash = hash,
                active = true,
                enabledModules = AppModule.entries.toList(),
                createdAt = PhotoWatermarkEngine.nowFormatted()
            )
            val updated = _uiState.value.workspace.copy(
                users = listOf(admin),
                hasPendingSync = true
            )
            repository.saveLocalWorkspace(updated)
            repository.saveActiveUserId(admin.id)
            _uiState.update {
                it.copy(
                    workspace = updated,
                    currentUser = admin,
                    selectedTab = NavTab.DASHBOARD,
                    snackbarMessage = "Admin account created. Connect Google OAuth to sync with your Sheet."
                )
            }
            autoSyncIfConnected(updated)
        }
    }

    fun signInWithCredentials(identifier: String, password: String) {
        val cleanId = identifier.trim().lowercase()
        if (cleanId.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter username/email and password.") }
            return
        }
        viewModelScope.launch {
            val isOnline = _uiState.value.isDeviceOnline
            if (isOnline) {
                _uiState.update {
                    it.copy(
                        isSigningIn = true,
                        isSyncing = true,
                        syncStatusMessage = "Signing in & connecting to Google Sheets..."
                    )
                }
                val liveResult = repository.loginViaAppsScript(
                    apiUrl = activeAppsScriptUrl(),
                    identifier = cleanId,
                    password = password,
                    currentLocal = _uiState.value.workspace
                )
                liveResult.onSuccess { authRes ->
                    appsScriptToken = authRes.token
                    val ws = authRes.workspace
                    _uiState.update { state ->
                        state.copy(
                            isSigningIn = false,
                            isSyncing = false,
                            isGoogleConnected = true,
                            isAppsScriptConnected = true,
                            googleEmail = authRes.user.email.ifBlank { state.googleEmail },
                            googleDisplayName = authRes.user.fullName,
                            workspace = ws,
                            currentUser = authRes.user,
                            selectedTab = firstAllowedTab(authRes.user),
                            selectedProjectId = state.selectedProjectId ?: ws.projects.firstOrNull()?.id,
                            selectedBatchId = state.selectedBatchId ?: ws.batches.firstOrNull()?.id,
                            selectedPoleId = state.selectedPoleId ?: ws.poles.firstOrNull()?.id,
                            syncStatusMessage = "Connected to Google Sheets & Drive (${ws.lastSyncedAt})",
                            snackbarMessage = "Signed in as ${authRes.user.fullName} (${authRes.user.role.shortLabel}) • Live Sheet synced"
                        )
                    }
                    return@launch
                }.onFailure { err ->
                    val errMsg = err.localizedMessage ?: "Sign-in failed."
                    val isExplicitAuthRejection = errMsg.contains("password", ignoreCase = true) ||
                        errMsg.contains("not found", ignoreCase = true) ||
                        errMsg.contains("deactivated", ignoreCase = true) ||
                        errMsg.contains("restricted", ignoreCase = true)
                    if (isExplicitAuthRejection) {
                        _uiState.update {
                            it.copy(isSigningIn = false, isSyncing = false, errorMessage = errMsg)
                        }
                        return@launch
                    }
                    // Transient network failure: attempt local offline fallback if cached on this phone
                    val offlineUser = verifyLocalCachedCredentials(cleanId, password)
                    if (offlineUser != null) {
                        repository.saveActiveUserId(offlineUser.id)
                        _uiState.update {
                            it.copy(
                                isSigningIn = false,
                                isSyncing = false,
                                currentUser = offlineUser,
                                selectedTab = firstAllowedTab(offlineUser),
                                snackbarMessage = "Cloud unreachable — signed in using local offline cache"
                            )
                        }
                        return@launch
                    }
                    _uiState.update {
                        it.copy(isSigningIn = false, isSyncing = false, errorMessage = errMsg)
                    }
                    return@launch
                }
            }

            // Offline sign-in using previously cached verifier on this device
            val cachedUser = verifyLocalCachedCredentials(cleanId, password)
            if (cachedUser == null) {
                val msg = if (_uiState.value.workspace.users.isEmpty()) {
                    "Device is offline. Connect to the internet to sign in with your Google Sheet account."
                } else {
                    "Offline sign-in failed. Check your credentials or connect online to sync."
                }
                _uiState.update { it.copy(errorMessage = msg) }
                return@launch
            }
            repository.saveActiveUserId(cachedUser.id)
            _uiState.update {
                it.copy(
                    currentUser = cachedUser,
                    selectedTab = firstAllowedTab(cachedUser),
                    snackbarMessage = "Signed in offline as ${cachedUser.fullName} (${cachedUser.role.shortLabel})"
                )
            }
        }
    }

    private suspend fun verifyLocalCachedCredentials(cleanId: String, password: String): UserAccount? {
        val user = _uiState.value.workspace.users.firstOrNull {
            it.active && (
                it.username.equals(cleanId, ignoreCase = true) ||
                    (it.email.isNotBlank() && it.email.equals(cleanId, ignoreCase = true))
                )
        } ?: return null
        if (user.passwordSalt.isBlank() || user.passwordHash.isBlank()) return null
        val valid = withContext(Dispatchers.Default) {
            PasswordHasher.verifyPassword(password.toCharArray(), user.passwordSalt, user.passwordHash)
        }
        return if (valid) user else null
    }

    fun signOut() {
        viewModelScope.launch {
            appsScriptToken = null
            googleAccessToken = null
            repository.clearSession()
            _uiState.update {
                it.copy(
                    currentUser = null,
                    isGoogleConnected = false,
                    isAppsScriptConnected = false,
                    selectedTab = NavTab.DASHBOARD,
                    syncStatusMessage = "",
                    snackbarMessage = "Signed out."
                )
            }
        }
    }

    // ==================== GOOGLE OAUTH & SHEETS/DRIVE SYNC ====================

    fun onSilentGoogleTokenAcquired(token: String) {
        if (googleAccessToken != null || token.isBlank()) return
        googleAccessToken = token.trim()
        _uiState.update {
            it.copy(
                isGoogleConnected = true,
                syncStatusMessage = "Google session restored automatically"
            )
        }
        val state = _uiState.value
        if (state.isDeviceOnline && !state.offlineFilingMode && state.hasAnyPendingOfflineData) {
            syncPushToSheets(silent = true)
        }
    }

    fun onGoogleTokenAcquired(token: String) {
        googleAccessToken = token.trim()
        viewModelScope.launch {
            val currentState = _uiState.value
            if (!currentState.isDeviceOnline) {
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        isGoogleConnected = true,
                        snackbarMessage = "Google token ready. Waiting for internet connection to sync."
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(isSyncing = true, syncStatusMessage = "Connecting to Google Sheets & Drive...") }
            val profileResult = repository.fetchGoogleUserInfo(googleAccessToken!!)
            val email = profileResult.getOrNull()?.email.orEmpty()
            val name = profileResult.getOrNull()?.name.orEmpty()
            if (email.isNotBlank()) {
                repository.saveGoogleProfile(email, name)
            }

            // If device has pending offline edits/photos, push them first so offline work is never overwritten!
            if (currentState.hasAnyPendingOfflineData) {
                val pushRes = repository.syncPendingPhotosAndPush(googleAccessToken!!, currentState.workspace)
                pushRes.onSuccess { outcome ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            isGoogleConnected = true,
                            googleEmail = email.ifBlank { state.googleEmail },
                            googleDisplayName = name.ifBlank { state.googleDisplayName },
                            workspace = outcome.workspace,
                            syncStatusMessage = "Connected & pushed ${outcome.photosUploaded} photo(s) at ${outcome.workspace.lastSyncedAt}",
                            snackbarMessage = "Connected & synced offline queue (${outcome.photosUploaded} photo(s) uploaded)"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            isGoogleConnected = true,
                            errorMessage = err.localizedMessage ?: "Failed syncing offline queue."
                        )
                    }
                }
                return@launch
            }

            val pullResult = repository.pullFromGoogleSheets(googleAccessToken!!, _uiState.value.workspace)
            pullResult.onSuccess { syncedWorkspace ->
                var signedInUser = _uiState.value.currentUser
                // If user is on login screen and their Google email matches an active system account, sign them in automatically
                if (signedInUser == null && email.isNotBlank()) {
                    signedInUser = syncedWorkspace.users.firstOrNull {
                        it.active && it.email.equals(email, ignoreCase = true)
                    }
                    signedInUser?.let { repository.saveActiveUserId(it.id) }
                } else if (signedInUser != null) {
                    signedInUser = syncedWorkspace.users.firstOrNull { it.id == signedInUser.id && it.active } ?: signedInUser
                }

                _uiState.update { state ->
                    state.copy(
                        isSyncing = false,
                        isGoogleConnected = true,
                        googleEmail = email.ifBlank { state.googleEmail },
                        googleDisplayName = name.ifBlank { state.googleDisplayName },
                        workspace = syncedWorkspace,
                        currentUser = signedInUser,
                        selectedTab = signedInUser?.let { firstAllowedTab(it) } ?: state.selectedTab,
                        syncStatusMessage = "Connected & synced at ${syncedWorkspace.lastSyncedAt}",
                        snackbarMessage = "Connected to Google Sheets & Drive"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        isGoogleConnected = false,
                        errorMessage = err.localizedMessage ?: "Google Sheets sync failed."
                    )
                }
            }
        }
    }

    fun onGoogleAuthError(message: String) {
        _uiState.update { it.copy(isSyncing = false, errorMessage = message) }
    }

    fun disconnectGoogle() {
        googleAccessToken = null
        val keepAppsScript = !appsScriptToken.isNullOrBlank()
        _uiState.update {
            it.copy(
                isGoogleConnected = keepAppsScript,
                syncStatusMessage = if (keepAppsScript) "Connected via Live Sheet API" else "Disconnected",
                snackbarMessage = "Google OAuth session cleared"
            )
        }
    }

    fun syncPullFromSheets(silent: Boolean = false) {
        if (!_uiState.value.isDeviceOnline) {
            if (!silent) {
                _uiState.update { it.copy(errorMessage = "Device is offline. Reconnect to internet to pull from Google Sheets.") }
            }
            return
        }
        val scriptToken = appsScriptToken
        val oauthToken = googleAccessToken
        if (scriptToken.isNullOrBlank() && oauthToken.isNullOrBlank()) {
            if (!silent) {
                _uiState.update { it.copy(errorMessage = "Sign in online to connect with Google Sheets & Drive.") }
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, syncStatusMessage = "Pulling latest rows from Google Sheets...") }
            val result = if (!scriptToken.isNullOrBlank()) {
                repository.pullViaAppsScript(activeAppsScriptUrl(), scriptToken, _uiState.value.workspace)
            } else {
                repository.pullFromGoogleSheets(oauthToken!!, _uiState.value.workspace)
            }
            result.onSuccess { updated ->
                val refreshedUser = _uiState.value.currentUser?.let { cur ->
                    updated.users.firstOrNull { it.id == cur.id } ?: cur
                }
                _uiState.update { state ->
                    state.copy(
                        isSyncing = false,
                        isGoogleConnected = true,
                        workspace = updated,
                        currentUser = refreshedUser,
                        selectedProjectId = state.selectedProjectId ?: updated.projects.firstOrNull()?.id,
                        selectedBatchId = state.selectedBatchId ?: updated.batches.firstOrNull()?.id,
                        selectedPoleId = state.selectedPoleId ?: updated.poles.firstOrNull()?.id,
                        syncStatusMessage = "Synced at ${updated.lastSyncedAt}",
                        snackbarMessage = if (silent) state.snackbarMessage else "Pulled ${updated.poles.size} poles & ${updated.issues.size} issues from Google Sheets"
                    )
                }
            }.onFailure { err ->
                handleCloudSyncError(err, silent = silent, fallbackPrefix = "Pull failed")
            }
        }
    }

    fun syncPushToSheets(silent: Boolean = false) {
        if (!_uiState.value.isDeviceOnline) {
            if (!silent) {
                _uiState.update { it.copy(errorMessage = "No internet connection. Your entries & photos stay safely queued locally.") }
            }
            return
        }
        val scriptToken = appsScriptToken
        val oauthToken = googleAccessToken
        if (scriptToken.isNullOrBlank() && oauthToken.isNullOrBlank()) {
            if (!silent) {
                _uiState.update { it.copy(errorMessage = "Sign in online to push pending data to Google Sheets & Drive.") }
            }
            return
        }
        viewModelScope.launch {
            val pendingPhotos = _uiState.value.pendingPhotoUploadsCount
            _uiState.update {
                it.copy(
                    isSyncing = true,
                    syncStatusMessage = if (pendingPhotos > 0) {
                        "Uploading $pendingPhotos queued photo(s) & syncing Sheets..."
                    } else {
                        "Syncing updates with Google Sheets..."
                    }
                )
            }
            val result = if (!scriptToken.isNullOrBlank()) {
                repository.syncPendingPhotosAndPushViaAppsScript(activeAppsScriptUrl(), scriptToken, _uiState.value.workspace)
            } else {
                repository.syncPendingPhotosAndPush(oauthToken!!, _uiState.value.workspace)
            }
            result.onSuccess { outcome ->
                val photoSummary = when {
                    outcome.photosUploaded > 0 && outcome.photosFailed > 0 ->
                        "${outcome.photosUploaded} photo(s) uploaded, ${outcome.photosFailed} still queued"
                    outcome.photosUploaded > 0 ->
                        "${outcome.photosUploaded} queued photo(s) uploaded to Drive & Sheet synced"
                    else ->
                        "All tables synced with Google Sheets"
                }
                val refreshedUser = _uiState.value.currentUser?.let { cur ->
                    outcome.workspace.users.firstOrNull { it.id == cur.id } ?: cur
                }
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        isGoogleConnected = true,
                        workspace = outcome.workspace,
                        currentUser = refreshedUser,
                        syncStatusMessage = "Synced at ${outcome.workspace.lastSyncedAt}",
                        snackbarMessage = if (silent) it.snackbarMessage else photoSummary
                    )
                }
            }.onFailure { err ->
                handleCloudSyncError(err, silent = silent, fallbackPrefix = "Sync failed — data kept safely offline.")
            }
        }
    }

    private fun handleCloudSyncError(err: Throwable, silent: Boolean, fallbackPrefix: String) {
        val msg = err.localizedMessage ?: fallbackPrefix
        val isExpired = msg.contains("Session expired", ignoreCase = true) ||
            msg.contains("Invalid session", ignoreCase = true) ||
            msg.contains("Unauthorized", ignoreCase = true)
        if (isExpired) {
            appsScriptToken = null
            viewModelScope.launch { repository.saveAppsScriptToken("") }
        }
        _uiState.update {
            it.copy(
                isSyncing = false,
                isGoogleConnected = if (isExpired) !googleAccessToken.isNullOrBlank() else it.isGoogleConnected,
                isAppsScriptConnected = if (isExpired) false else it.isAppsScriptConnected,
                errorMessage = if (silent) it.errorMessage else msg
            )
        }
    }

    fun updateWorkspaceIds(
        spreadsheetId: String,
        driveFolderId: String,
        webPortalUrl: String = WorkspaceConfig.DEFAULT_WEB_PORTAL_URL,
        githubRepo: String = ""
    ) {
        if (!requireModule(AppModule.ACCOUNT_MANAGEMENT)) return
        val cleanSheet = spreadsheetId.trim()
        val cleanDrive = driveFolderId.trim()
        val cleanPortal = webPortalUrl.trim()
        val cleanRepo = githubRepo.trim()
        if (cleanSheet.length < 15 || cleanDrive.length < 15) {
            _uiState.update { it.copy(errorMessage = "Enter valid Google Sheet ID and Drive Folder ID.") }
            return
        }
        if (cleanPortal.isNotBlank() && !cleanPortal.startsWith("https://")) {
            _uiState.update { it.copy(errorMessage = "Web Portal URL must start with https://") }
            return
        }
        if (cleanRepo.isNotBlank() && !AppUpdateChecker.isValidRepoSlug(cleanRepo)) {
            _uiState.update { it.copy(errorMessage = "GitHub repository must be formatted as owner/repo.") }
            return
        }
        mutateWorkspace("Updated Cloud Endpoints, Portal URL & GitHub Repo") { ws ->
            ws.copy(
                spreadsheetId = cleanSheet,
                driveFolderId = cleanDrive,
                webPortalUrl = cleanPortal,
                githubRepo = cleanRepo
            )
        }
    }

    fun checkForAppUpdate() {
        val repo = _uiState.value.workspace.githubRepo.trim()
        if (repo.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Set your GitHub repository (owner/repo) in Accounts first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true) }
            val result = AppUpdateChecker.checkLatestGitHubRelease(repo)
            result.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        availableUpdate = info,
                        snackbarMessage = if (info.isUpdateAvailable) {
                            "Update ${info.latestTag} is available on GitHub!"
                        } else {
                            "You are on the latest version (v${info.currentVersion})."
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        errorMessage = err.localizedMessage ?: "Failed checking GitHub Releases."
                    )
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    // ==================== PWG ENGINEER: PROJECTS, BATCHES, PCAs, POLES ====================

    fun addProjectSite(siteCode: String, siteName: String, location: String) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val code = siteCode.trim().uppercase()
        val name = siteName.trim()
        if (code.isBlank() || name.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Site Code and Site Name are required.") }
            return
        }
        val user = _uiState.value.currentUser!!
        val project = ProjectSite(
            id = "SITE-${System.currentTimeMillis()}",
            siteCode = code,
            siteName = name,
            location = location.trim(),
            createdBy = user.fullName,
            createdAt = PhotoWatermarkEngine.nowFormatted()
        )
        mutateWorkspace("Project Site $code created") { ws ->
            ws.copy(projects = ws.projects + project)
        }
        _uiState.update { it.copy(selectedProjectId = project.id) }
    }

    fun addProjectBatch(
        projectId: String,
        batchSuffix: String,
        assignedPeId: String,
        assignedPcoId: String,
        assignedPco2Id: String
    ) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val wsNow = _uiState.value.workspace
        val project = wsNow.projects.firstOrNull { it.id == projectId }
        if (project == null) {
            _uiState.update { it.copy(errorMessage = "Select a Project Site first.") }
            return
        }
        val cleanSuffix = batchSuffix.trim()
        if (cleanSuffix.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a Batch number (e.g. 1 or 1.1).") }
            return
        }
        val batchNumber = if (cleanSuffix.startsWith("${project.siteCode}-", ignoreCase = true)) {
            cleanSuffix.uppercase()
        } else {
            "${project.siteCode}-$cleanSuffix".uppercase()
        }
        val activeUsers = wsNow.users.filter { it.active }
        val pe = activeUsers.firstOrNull { it.id == assignedPeId }
        val pco1 = activeUsers.firstOrNull { it.id == assignedPcoId }
        val pco2 = activeUsers.firstOrNull { it.id == assignedPco2Id && assignedPco2Id.isNotBlank() }

        val hasEligiblePe = activeUsers.any { it.role.isSiteEngineerRole() || it.role == AppRole.ADMIN }
        val hasEligiblePco = activeUsers.any { it.role == AppRole.PCO_INSPECTOR || it.hasModule(AppModule.PCO_FIELD_UPDATES) }
        if (hasEligiblePe && pe == null) {
            _uiState.update { it.copy(errorMessage = "Assign 1 required PE (Project / Site Engineer) for this batch.") }
            return
        }
        if (hasEligiblePco && pco1 == null) {
            _uiState.update { it.copy(errorMessage = "Assign 1 required PCO (PCO 1) for this batch.") }
            return
        }
        if (pco2 != null && pco1 != null && pco2.id == pco1.id) {
            _uiState.update { it.copy(errorMessage = "Optional PCO 2 must be different from required PCO 1.") }
            return
        }

        val user = _uiState.value.currentUser!!
        val batch = ProjectBatch(
            id = "BATCH-${System.currentTimeMillis()}",
            projectId = project.id,
            siteCode = project.siteCode,
            batchNumber = batchNumber,
            pcaNumbers = emptyList(),
            assignedPeId = pe?.id.orEmpty(),
            assignedPeName = pe?.fullName.orEmpty(),
            assignedPcoId = pco1?.id.orEmpty(),
            assignedPcoName = pco1?.fullName.orEmpty(),
            assignedPco2Id = pco2?.id.orEmpty(),
            assignedPco2Name = pco2?.fullName.orEmpty(),
            meralcoStartDate = "",
            status = "ACTIVE",
            createdBy = user.fullName,
            createdAt = PhotoWatermarkEngine.nowFormatted()
        )
        mutateWorkspace("Batch $batchNumber created. Link PCAs anytime via '+ Link PCA'.") { ws ->
            ws.copy(batches = ws.batches + batch)
        }
        _uiState.update { it.copy(selectedBatchId = batch.id) }
    }

    fun linkPcasToBatch(batchId: String, newPcasRaw: String) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val newPcas = newPcasRaw.split(",", "\n", ";")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .distinct()
        if (newPcas.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter at least one PCA Number to link.") }
            return
        }
        val batch = _uiState.value.workspace.batches.firstOrNull { it.id == batchId }
        if (batch == null) {
            _uiState.update { it.copy(errorMessage = "Select an existing Batch first.") }
            return
        }
        val merged = (batch.pcaNumbers + newPcas).distinct()
        val addedCount = merged.size - batch.pcaNumbers.size
        mutateWorkspace(
            if (addedCount > 0) "Linked $addedCount new PCA(s) to ${batch.batchNumber}"
            else "PCA(s) already linked to ${batch.batchNumber}"
        ) { ws ->
            ws.copy(
                batches = ws.batches.map { b ->
                    if (b.id == batchId) b.copy(pcaNumbers = (b.pcaNumbers + newPcas).distinct()) else b
                }
            )
        }
    }

    fun updateBatchTeam(
        batchId: String,
        assignedPeId: String,
        assignedPcoId: String,
        assignedPco2Id: String
    ) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val activeUsers = _uiState.value.workspace.users.filter { it.active }
        val pe = activeUsers.firstOrNull { it.id == assignedPeId }
        val pco1 = activeUsers.firstOrNull { it.id == assignedPcoId }
        val pco2 = activeUsers.firstOrNull { it.id == assignedPco2Id && assignedPco2Id.isNotBlank() }

        val hasEligiblePe = activeUsers.any { it.role.isSiteEngineerRole() || it.role == AppRole.ADMIN }
        val hasEligiblePco = activeUsers.any { it.role == AppRole.PCO_INSPECTOR || it.hasModule(AppModule.PCO_FIELD_UPDATES) }
        if (hasEligiblePe && pe == null) {
            _uiState.update { it.copy(errorMessage = "Select 1 required PE.") }
            return
        }
        if (hasEligiblePco && pco1 == null) {
            _uiState.update { it.copy(errorMessage = "Select 1 required PCO (PCO 1).") }
            return
        }
        if (pco2 != null && pco1 != null && pco2.id == pco1.id) {
            _uiState.update { it.copy(errorMessage = "Optional PCO 2 must be different from required PCO 1.") }
            return
        }

        mutateWorkspace("Batch team updated") { ws ->
            ws.copy(
                batches = ws.batches.map { b ->
                    if (b.id == batchId) {
                        b.copy(
                            assignedPeId = pe?.id.orEmpty(),
                            assignedPeName = pe?.fullName.orEmpty(),
                            assignedPcoId = pco1?.id.orEmpty(),
                            assignedPcoName = pco1?.fullName.orEmpty(),
                            assignedPco2Id = pco2?.id.orEmpty(),
                            assignedPco2Name = pco2?.fullName.orEmpty()
                        )
                    } else b
                },
                poles = ws.poles.map { p ->
                    if (p.batchId == batchId && pco1 != null) p.copy(assignedPcoId = pco1.id) else p
                }
            )
        }
    }

    fun addOrUpdatePole(
        existingPoleId: String?,
        projectId: String,
        batchId: String,
        pcaNumber: String,
        poleNumber: String,
        locationLotA: String,
        locationLotB: String,
        poleType: PoleType,
        hasGuying: Boolean,
        hasAlleyArm: Boolean,
        hasTransformer: Boolean,
        pickedImageUri: Uri?
    ) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val cleanPoleNo = poleNumber.trim().uppercase()
        val cleanPca = pcaNumber.trim().uppercase()
        val cleanLotA = locationLotA.trim()
        if (cleanPoleNo.isBlank() || cleanPca.isBlank() || cleanLotA.isBlank()) {
            _uiState.update { it.copy(errorMessage = "PCA Number, Pole Number, and Block/Lot Location are required.") }
            return
        }
        val batch = _uiState.value.workspace.batches.firstOrNull { it.id == batchId }
        val user = _uiState.value.currentUser!!

        viewModelScope.launch {
            var localPath = ""
            var driveId = ""
            var driveUrl = ""

            if (pickedImageUri != null) {
                _uiState.update { it.copy(isUploadingPhoto = true) }
                val copied = withContext(Dispatchers.IO) {
                    PhotoWatermarkEngine.copyPickedImageToAppStorage(
                        getApplication(),
                        pickedImageUri,
                        "PWG_REF_${cleanPoleNo}"
                    )
                }
                if (copied != null) {
                    localPath = copied.absolutePath
                    uploadPhotoIfOnline(copied)?.onSuccess { res ->
                        driveId = res.driveFileId
                        driveUrl = res.webViewLink
                    }
                }
                _uiState.update { it.copy(isUploadingPhoto = false) }
            }

            mutateWorkspace(if (existingPoleId == null) "Pole $cleanPoleNo added" else "Pole $cleanPoleNo updated") { ws ->
                val updatedPoles = if (existingPoleId == null) {
                    ws.poles + PoleSpec(
                        id = "POLE-${System.currentTimeMillis()}",
                        projectId = projectId,
                        batchId = batchId,
                        pcaNumber = cleanPca,
                        poleNumber = cleanPoleNo,
                        locationLotA = cleanLotA,
                        locationLotB = locationLotB.trim(),
                        poleType = poleType,
                        hasGuying = hasGuying,
                        hasAlleyArm = hasAlleyArm,
                        hasTransformer = hasTransformer,
                        refImageDriveId = driveId,
                        refImageUrl = driveUrl,
                        refImageLocalPath = localPath,
                        assignedPcoId = batch?.assignedPcoId.orEmpty(),
                        overallStatus = "PENDING",
                        createdBy = user.fullName,
                        createdAt = PhotoWatermarkEngine.nowFormatted()
                    )
                } else {
                    ws.poles.map { existing ->
                        if (existing.id == existingPoleId) {
                            existing.copy(
                                pcaNumber = cleanPca,
                                poleNumber = cleanPoleNo,
                                locationLotA = cleanLotA,
                                locationLotB = locationLotB.trim(),
                                poleType = poleType,
                                hasGuying = hasGuying,
                                hasAlleyArm = hasAlleyArm,
                                hasTransformer = hasTransformer,
                                refImageDriveId = driveId.ifBlank { existing.refImageDriveId },
                                refImageUrl = driveUrl.ifBlank { existing.refImageUrl },
                                refImageLocalPath = localPath.ifBlank { existing.refImageLocalPath }
                            )
                        } else existing
                    }
                }
                ws.copy(poles = updatedPoles)
            }
        }
    }

    fun importBulkPolesCsv(batchId: String, csvText: String) {
        if (!requireModule(AppModule.PWG_PROJECTS)) return
        val batch = _uiState.value.workspace.batches.firstOrNull { it.id == batchId }
        if (batch == null) {
            _uiState.update { it.copy(errorMessage = "Select a Batch to import poles into.") }
            return
        }
        val user = _uiState.value.currentUser!!
        val parsed = GoogleSheetsMapper.parseBulkPolesCsv(
            rawText = csvText,
            projectId = batch.projectId,
            batchId = batch.id,
            defaultPca = batch.pcaNumbers.firstOrNull().orEmpty(),
            assignedPcoId = batch.assignedPcoId,
            createdBy = user.fullName,
            timestamp = PhotoWatermarkEngine.nowFormatted()
        )
        if (parsed.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "No valid pole rows found. Format: PCA, PoleNo, Block/Lot A, Block/Lot B, Type, Guying(Y/N), AlleyArm(Y/N), Transformer(Y/N)") }
            return
        }
        val newPcas = parsed.map { it.pcaNumber }.filter { it.isNotBlank() }
        mutateWorkspace("Imported ${parsed.size} poles into ${batch.batchNumber}") { ws ->
            ws.copy(
                batches = ws.batches.map { b ->
                    if (b.id == batch.id) b.copy(pcaNumbers = (b.pcaNumbers + newPcas).distinct()) else b
                },
                poles = ws.poles + parsed
            )
        }
    }

    // ==================== PCO INSPECTOR: MERALCO START DATE & PROGRESS UPDATES ====================

    fun tagMeralcoStartDate(batchId: String, dateString: String) {
        if (!requireModule(AppModule.PCO_FIELD_UPDATES)) return
        val cleanDate = dateString.trim()
        if (cleanDate.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter Meralco start date (YYYY-MM-DD).") }
            return
        }
        mutateWorkspace("Meralco start date tagged: $cleanDate") { ws ->
            ws.copy(
                batches = ws.batches.map { b ->
                    if (b.id == batchId) b.copy(meralcoStartDate = cleanDate, status = "ONGOING") else b
                }
            )
        }
    }

    fun submitFieldUpdateWithPhoto(
        pole: PoleSpec,
        batch: ProjectBatch?,
        category: WorkCategory,
        status: WorkStatus,
        notes: String,
        capturedPhotoUri: Uri?
    ) {
        if (!requireModule(AppModule.PCO_FIELD_UPDATES)) return
        val user = _uiState.value.currentUser!!
        if (capturedPhotoUri != null && !user.hasModule(AppModule.CAMERA_DRIVE_UPLOAD)) {
            _uiState.update { it.copy(errorMessage = "Camera & Drive Upload module is disabled for your account.") }
            return
        }
        viewModelScope.launch {
            var localPath = ""
            var driveId = ""
            var driveUrl = ""
            var uploadNote = ""

            if (capturedPhotoUri != null) {
                _uiState.update { it.copy(isUploadingPhoto = true) }
                val stampedFile = withContext(Dispatchers.IO) {
                    PhotoWatermarkEngine.createWatermarkedPhoto(
                        context = getApplication(),
                        sourceUri = capturedPhotoUri,
                        details = WatermarkDetails(
                            poleNumber = pole.poleNumber,
                            siteCode = batch?.siteCode ?: "SITE",
                            batchNumber = batch?.batchNumber ?: "BATCH",
                            pcaNumber = pole.pcaNumber,
                            locationLabel = pole.locationSummary,
                            tagTitle = category.label,
                            statusLabel = status.label,
                            inspectorName = user.fullName
                        )
                    )
                }
                if (stampedFile != null) {
                    localPath = stampedFile.absolutePath
                    val up = uploadPhotoIfOnline(stampedFile)
                    if (up != null) {
                        up.onSuccess { res ->
                            driveId = res.driveFileId
                            driveUrl = res.webViewLink
                            uploadNote = " • Watermarked photo uploaded to Drive"
                        }.onFailure {
                            uploadNote = " • Photo queued locally for sync"
                        }
                    } else if (_uiState.value.offlineFilingMode) {
                        uploadNote = " • Saved in Offline Filing queue"
                    } else if (!_uiState.value.isDeviceOnline) {
                        uploadNote = " • No internet — queued locally for sync"
                    } else {
                        uploadNote = " • Watermarked photo saved locally (Sign in online to sync)"
                    }
                }
                _uiState.update { it.copy(isUploadingPhoto = false) }
            }

            val updateEntry = FieldUpdate(
                id = "UPD-${System.currentTimeMillis()}",
                poleId = pole.id,
                poleNumber = pole.poleNumber,
                batchId = pole.batchId,
                category = category,
                status = status,
                notes = notes.trim(),
                photoDriveId = driveId,
                photoUrl = driveUrl,
                photoLocalPath = localPath,
                updatedBy = user.fullName,
                updatedByRole = user.role.shortLabel,
                timestamp = PhotoWatermarkEngine.nowFormatted()
            )

            mutateWorkspace("${category.shortLabel} marked ${status.label}$uploadNote") { ws ->
                val allUpdates = ws.fieldUpdates + updateEntry
                val poleUpdates = allUpdates.filter { it.poleId == pole.id }
                val latestByCat = WorkCategory.entries.associateWith { cat ->
                    poleUpdates.lastOrNull { it.category == cat }?.status ?: WorkStatus.NOT_STARTED
                }
                val computedOverall = when {
                    latestByCat.values.all { it == WorkStatus.DONE } -> "DONE"
                    latestByCat.values.any { it == WorkStatus.ONGOING || it == WorkStatus.DONE } -> "ONGOING"
                    else -> "PENDING"
                }
                ws.copy(
                    fieldUpdates = allUpdates,
                    poles = ws.poles.map { p -> if (p.id == pole.id) p.copy(overallStatus = computedOverall) else p }
                )
            }
        }
    }

    // ==================== ISSUE MONITORING & PWG RESOLUTION ====================

    fun reportPoleIssue(
        pole: PoleSpec,
        batch: ProjectBatch?,
        category: WorkCategory,
        severity: IssueSeverity,
        title: String,
        description: String,
        capturedPhotoUri: Uri?
    ) {
        if (!requireModule(AppModule.ISSUE_MONITORING)) return
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a brief issue title.") }
            return
        }
        val user = _uiState.value.currentUser!!
        viewModelScope.launch {
            var localPath = ""
            var driveId = ""
            var driveUrl = ""

            if (capturedPhotoUri != null) {
                _uiState.update { it.copy(isUploadingPhoto = true) }
                val stamped = withContext(Dispatchers.IO) {
                    PhotoWatermarkEngine.createWatermarkedPhoto(
                        context = getApplication(),
                        sourceUri = capturedPhotoUri,
                        details = WatermarkDetails(
                            poleNumber = pole.poleNumber,
                            siteCode = batch?.siteCode ?: "SITE",
                            batchNumber = batch?.batchNumber ?: "BATCH",
                            pcaNumber = pole.pcaNumber,
                            locationLabel = pole.locationSummary,
                            tagTitle = "ISSUE: ${category.shortLabel}",
                            statusLabel = severity.label,
                            inspectorName = user.fullName
                        )
                    )
                }
                if (stamped != null) {
                    localPath = stamped.absolutePath
                    uploadPhotoIfOnline(stamped)?.onSuccess { res ->
                        driveId = res.driveFileId
                        driveUrl = res.webViewLink
                    }
                }
                _uiState.update { it.copy(isUploadingPhoto = false) }
            }

            val issue = PoleIssue(
                id = "ISS-${System.currentTimeMillis()}",
                poleId = pole.id,
                poleNumber = pole.poleNumber,
                batchId = pole.batchId,
                siteCode = batch?.siteCode.orEmpty(),
                category = category,
                severity = severity,
                title = cleanTitle,
                description = description.trim(),
                status = IssueStatus.OPEN,
                photoDriveId = driveId,
                photoUrl = driveUrl,
                photoLocalPath = localPath,
                reportedBy = user.fullName,
                reportedAt = PhotoWatermarkEngine.nowFormatted()
            )
            mutateWorkspace("Issue logged for Pole ${pole.poleNumber}") { ws ->
                ws.copy(issues = listOf(issue) + ws.issues)
            }
        }
    }

    fun updateIssueStatus(issueId: String, newStatus: IssueStatus, resolutionNotes: String) {
        if (!requireModule(AppModule.ISSUE_MONITORING)) return
        val user = _uiState.value.currentUser!!
        val now = PhotoWatermarkEngine.nowFormatted()
        mutateWorkspace("Issue marked ${newStatus.label}") { ws ->
            ws.copy(
                issues = ws.issues.map { item ->
                    if (item.id == issueId) {
                        item.copy(
                            status = newStatus,
                            resolutionNotes = resolutionNotes.trim().ifBlank { item.resolutionNotes },
                            resolvedBy = if (newStatus == IssueStatus.RESOLVED) user.fullName else item.resolvedBy,
                            resolvedAt = if (newStatus == IssueStatus.RESOLVED) now else item.resolvedAt
                        )
                    } else item
                }
            )
        }
    }

    // ==================== FINAL POLE INSPECTION REPORT (REV: 2022Jan25) ====================

    fun saveFinalInspection(
        pole: PoleSpec,
        batch: ProjectBatch?,
        unitConstructedA: String,
        unitConstructedB: String,
        platePoleNumber: String,
        isCenterBetweenLots: CheckMark,
        isOutsidePropertyLine: CheckMark,
        isVertical: CheckMark,
        isAnchorRodCentered: CheckMark,
        isAlleyArmParallel: CheckMark,
        poleErectionDate: String,
        dateInspected: String,
        remarks: String,
        capturedPhotoUri: Uri?
    ) {
        if (!requireModule(AppModule.FINAL_INSPECTION)) return
        val user = _uiState.value.currentUser!!

        viewModelScope.launch {
            val existing = _uiState.value.workspace.finalInspections.firstOrNull { it.poleId == pole.id }
            var localPath = existing?.photoLocalPath.orEmpty()
            var driveId = existing?.photoDriveId.orEmpty()
            var driveUrl = existing?.photoUrl.orEmpty()

            if (capturedPhotoUri != null) {
                _uiState.update { it.copy(isUploadingPhoto = true) }
                val stamped = withContext(Dispatchers.IO) {
                    PhotoWatermarkEngine.createWatermarkedPhoto(
                        context = getApplication(),
                        sourceUri = capturedPhotoUri,
                        details = WatermarkDetails(
                            poleNumber = platePoleNumber.ifBlank { pole.poleNumber },
                            siteCode = batch?.siteCode ?: "SITE",
                            batchNumber = batch?.batchNumber ?: "BATCH",
                            pcaNumber = pole.pcaNumber,
                            locationLabel = pole.locationSummary,
                            tagTitle = "FINAL PASS REPORT",
                            statusLabel = "INSPECTED",
                            inspectorName = user.fullName
                        )
                    )
                }
                if (stamped != null) {
                    localPath = stamped.absolutePath
                    uploadPhotoIfOnline(stamped)?.onSuccess { res ->
                        driveId = res.driveFileId
                        driveUrl = res.webViewLink
                    }
                }
                _uiState.update { it.copy(isUploadingPhoto = false) }
            }

            val record = FinalInspectionRecord(
                id = existing?.id ?: "FIN-${System.currentTimeMillis()}",
                poleId = pole.id,
                poleNumber = pole.poleNumber,
                batchId = pole.batchId,
                siteCode = batch?.siteCode.orEmpty(),
                pcaNumber = pole.pcaNumber,
                locationLotA = pole.locationLotA,
                locationLotB = pole.locationLotB,
                unitConstructedA = unitConstructedA.trim(),
                unitConstructedB = unitConstructedB.trim(),
                platePoleNumber = platePoleNumber.trim().ifBlank { pole.poleNumber },
                isCenterBetweenLots = isCenterBetweenLots,
                isOutsidePropertyLine = isOutsidePropertyLine,
                isVertical = isVertical,
                isAnchorRodCentered = isAnchorRodCentered,
                isAlleyArmParallel = isAlleyArmParallel,
                poleErectionDate = poleErectionDate.trim(),
                dateInspected = dateInspected.trim().ifBlank { PhotoWatermarkEngine.todayDateFormatted() },
                remarks = remarks.trim(),
                photoDriveId = driveId,
                photoUrl = driveUrl,
                photoLocalPath = localPath,
                inspectedBy = user.fullName,
                updatedAt = PhotoWatermarkEngine.nowFormatted()
            )

            mutateWorkspace("Final inspection saved for Pole ${pole.poleNumber}") { ws ->
                val filtered = ws.finalInspections.filterNot { it.poleId == pole.id }
                val nextStatus = if (record.isComplete && !record.hasDefects) "VERIFIED" else if (record.hasDefects) "DEFECT_FLAGGED" else pole.overallStatus
                ws.copy(
                    finalInspections = filtered + record,
                    poles = ws.poles.map { p -> if (p.id == pole.id) p.copy(overallStatus = nextStatus) else p }
                )
            }
        }
    }

    // ==================== PWG POLE AUDIT (SAME FORMAT AS FINAL REPORT) ====================

    fun savePoleAudit(
        pole: PoleSpec,
        batch: ProjectBatch?,
        unitConstructedA: String,
        unitConstructedB: String,
        platePoleNumber: String,
        isCenterBetweenLots: CheckMark,
        isOutsidePropertyLine: CheckMark,
        isVertical: CheckMark,
        isAnchorRodCentered: CheckMark,
        isAlleyArmParallel: CheckMark,
        poleErectionDate: String,
        dateInspected: String,
        remarks: String,
        capturedPhotoUri: Uri?
    ) {
        if (!requireModule(AppModule.POLE_AUDIT)) return
        val user = _uiState.value.currentUser!!

        viewModelScope.launch {
            val existing = _uiState.value.workspace.poleAudits.firstOrNull { it.poleId == pole.id }
            var localPath = existing?.photoLocalPath.orEmpty()
            var driveId = existing?.photoDriveId.orEmpty()
            var driveUrl = existing?.photoUrl.orEmpty()

            if (capturedPhotoUri != null) {
                _uiState.update { it.copy(isUploadingPhoto = true) }
                val stamped = withContext(Dispatchers.IO) {
                    PhotoWatermarkEngine.createWatermarkedPhoto(
                        context = getApplication(),
                        sourceUri = capturedPhotoUri,
                        details = WatermarkDetails(
                            poleNumber = platePoleNumber.ifBlank { pole.poleNumber },
                            siteCode = batch?.siteCode ?: "SITE",
                            batchNumber = batch?.batchNumber ?: "BATCH",
                            pcaNumber = pole.pcaNumber,
                            locationLabel = pole.locationSummary,
                            tagTitle = "PWG POLE AUDIT",
                            statusLabel = "AUDITED",
                            inspectorName = user.fullName
                        )
                    )
                }
                if (stamped != null) {
                    localPath = stamped.absolutePath
                    uploadPhotoIfOnline(stamped)?.onSuccess { res ->
                        driveId = res.driveFileId
                        driveUrl = res.webViewLink
                    }
                }
                _uiState.update { it.copy(isUploadingPhoto = false) }
            }

            val record = FinalInspectionRecord(
                id = existing?.id ?: "AUD-${System.currentTimeMillis()}",
                poleId = pole.id,
                poleNumber = pole.poleNumber,
                batchId = pole.batchId,
                siteCode = batch?.siteCode.orEmpty(),
                pcaNumber = pole.pcaNumber,
                locationLotA = pole.locationLotA,
                locationLotB = pole.locationLotB,
                unitConstructedA = unitConstructedA.trim(),
                unitConstructedB = unitConstructedB.trim(),
                platePoleNumber = platePoleNumber.trim().ifBlank { pole.poleNumber },
                isCenterBetweenLots = isCenterBetweenLots,
                isOutsidePropertyLine = isOutsidePropertyLine,
                isVertical = isVertical,
                isAnchorRodCentered = isAnchorRodCentered,
                isAlleyArmParallel = isAlleyArmParallel,
                poleErectionDate = poleErectionDate.trim(),
                dateInspected = dateInspected.trim().ifBlank { PhotoWatermarkEngine.todayDateFormatted() },
                remarks = remarks.trim(),
                photoDriveId = driveId,
                photoUrl = driveUrl,
                photoLocalPath = localPath,
                inspectedBy = user.fullName,
                updatedAt = PhotoWatermarkEngine.nowFormatted()
            )

            mutateWorkspace("PWG Pole Audit saved for Pole ${pole.poleNumber}") { ws ->
                val filtered = ws.poleAudits.filterNot { it.poleId == pole.id }
                ws.copy(poleAudits = filtered + record)
            }
        }
    }

    fun exportBatchInspectionCsv(batchId: String?, isAudit: Boolean = false): Pair<Uri, File>? {
        val ws = _uiState.value.workspace
        val batch = ws.batches.firstOrNull { it.id == batchId }
        val project = batch?.let { b -> ws.projects.firstOrNull { it.id == b.projectId } }
        val polesForBatch = ws.poles.filter { batchId == null || it.batchId == batchId }
        val sourceList = if (isAudit) ws.poleAudits else ws.finalInspections
        val records = polesForBatch.map { pole ->
            sourceList.firstOrNull { it.poleId == pole.id } ?: FinalInspectionRecord(
                id = "",
                poleId = pole.id,
                poleNumber = pole.poleNumber,
                batchId = pole.batchId,
                siteCode = batch?.siteCode.orEmpty(),
                pcaNumber = pole.pcaNumber,
                locationLotA = pole.locationLotA,
                locationLotB = pole.locationLotB,
                platePoleNumber = pole.poleNumber
            )
        }
        return PhotoWatermarkEngine.exportFinalInspectionReportCsv(
            context = getApplication(),
            project = project,
            batch = batch,
            records = records,
            reportTitle = if (isAudit) "PWG Pole Audit Report" else "Pole Inspection Report",
            filePrefix = if (isAudit) "PWG_Pole_Audit" else "Pole_Inspection_Report"
        )
    }

    // ==================== ACCOUNT MANAGEMENT & MODULAR ACCESS ====================

    fun createUserAccount(
        fullName: String,
        username: String,
        email: String,
        password: String,
        role: AppRole,
        enabledModules: Set<AppModule>
    ) {
        if (!requireModule(AppModule.ACCOUNT_MANAGEMENT)) return
        val cleanName = fullName.trim()
        val cleanUser = username.trim().lowercase()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.isBlank() || cleanUser.length < 3 || password.length < 6) {
            _uiState.update { it.copy(errorMessage = "Provide full name, username (3+ chars), and password (6+ chars).") }
            return
        }
        if (_uiState.value.workspace.users.any { it.username.equals(cleanUser, ignoreCase = true) }) {
            _uiState.update { it.copy(errorMessage = "Username '$cleanUser' already exists.") }
            return
        }
        viewModelScope.launch {
            val (salt, hash) = withContext(Dispatchers.Default) {
                PasswordHasher.hashPassword(password.toCharArray())
            }
            val newUser = UserAccount(
                id = "USR-${System.currentTimeMillis()}",
                username = cleanUser,
                email = cleanEmail,
                fullName = cleanName,
                role = role,
                passwordSalt = salt,
                passwordHash = hash,
                active = true,
                enabledModules = enabledModules.toList(),
                createdAt = PhotoWatermarkEngine.nowFormatted()
            )
            mutateWorkspace("Account created for $cleanName (${role.shortLabel})") { ws ->
                ws.copy(users = ws.users + newUser)
            }
        }
    }

    fun updateUserAccess(
        userId: String,
        role: AppRole,
        active: Boolean,
        enabledModules: Set<AppModule>
    ) {
        if (!requireModule(AppModule.ACCOUNT_MANAGEMENT)) return
        val current = _uiState.value.currentUser
        if (current?.id == userId && !active) {
            _uiState.update { it.copy(errorMessage = "You cannot deactivate your own active Admin session.") }
            return
        }
        mutateWorkspace("Updated access level & module permissions") { ws ->
            ws.copy(
                users = ws.users.map { u ->
                    if (u.id == userId) {
                        u.copy(role = role, active = active, enabledModules = enabledModules.toList())
                    } else u
                }
            )
        }
    }

    fun resetUserPassword(userId: String, newPassword: String) {
        if (!requireModule(AppModule.ACCOUNT_MANAGEMENT)) return
        if (newPassword.length < 6) {
            _uiState.update { it.copy(errorMessage = "New password must be at least 6 characters.") }
            return
        }
        viewModelScope.launch {
            val (salt, hash) = withContext(Dispatchers.Default) {
                PasswordHasher.hashPassword(newPassword.toCharArray())
            }
            mutateWorkspace("Password updated securely") { ws ->
                ws.copy(
                    users = ws.users.map { u ->
                        if (u.id == userId) u.copy(passwordSalt = salt, passwordHash = hash) else u
                    }
                )
            }
        }
    }

    // ==================== INTERNAL HELPERS ====================

    private fun requireModule(module: AppModule): Boolean {
        val user = _uiState.value.currentUser
        if (user == null || !user.hasModule(module)) {
            _uiState.update { it.copy(errorMessage = "Permission required: ${module.label}") }
            return false
        }
        return true
    }

    private fun mutateWorkspace(
        successMessage: String,
        transform: (WorkspaceData) -> WorkspaceData
    ) {
        viewModelScope.launch {
            val updated = transform(_uiState.value.workspace).copy(hasPendingSync = true)
            repository.saveLocalWorkspace(updated)
            val refreshedUser = _uiState.value.currentUser?.let { cur ->
                updated.users.firstOrNull { it.id == cur.id } ?: cur
            }
            _uiState.update {
                it.copy(
                    workspace = updated,
                    currentUser = refreshedUser,
                    snackbarMessage = successMessage
                )
            }
            autoSyncIfConnected(updated)
        }
    }

    private fun shouldSyncOnlineNow(): Boolean =
        !_uiState.value.offlineFilingMode && _uiState.value.isDeviceOnline

    private suspend fun uploadPhotoIfOnline(file: File): Result<DrivePhotoUploadResult>? {
        if (!shouldSyncOnlineNow()) return null
        val scriptToken = appsScriptToken
        if (!scriptToken.isNullOrBlank()) {
            return repository.uploadPhotoViaAppsScript(activeAppsScriptUrl(), scriptToken, file)
        }
        val oauthToken = googleAccessToken
        if (!oauthToken.isNullOrBlank()) {
            return repository.uploadPhotoToGoogleDrive(oauthToken, _uiState.value.workspace.driveFolderId, file)
        }
        return null
    }

    private fun autoSyncIfConnected(workspace: WorkspaceData) {
        val scriptToken = appsScriptToken
        val oauthToken = googleAccessToken
        if ((scriptToken.isNullOrBlank() && oauthToken.isNullOrBlank()) || !shouldSyncOnlineNow()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val res = if (!scriptToken.isNullOrBlank()) {
                repository.syncPendingPhotosAndPushViaAppsScript(activeAppsScriptUrl(), scriptToken, workspace)
            } else {
                repository.syncPendingPhotosAndPush(oauthToken!!, workspace)
            }
            res.onSuccess { outcome ->
                val refreshedUser = _uiState.value.currentUser?.let { cur ->
                    outcome.workspace.users.firstOrNull { it.id == cur.id } ?: cur
                }
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        isGoogleConnected = true,
                        workspace = outcome.workspace,
                        currentUser = refreshedUser,
                        syncStatusMessage = "Synced at ${outcome.workspace.lastSyncedAt}"
                    )
                }
            }.onFailure { err ->
                handleCloudSyncError(err, silent = true, fallbackPrefix = "Auto-sync failed")
            }
        }
    }
}
