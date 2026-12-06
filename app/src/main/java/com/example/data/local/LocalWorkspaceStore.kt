package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.WorkspaceData
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

private val Context.pcrsDataStore by preferencesDataStore(name = "pcrs_session_prefs")

data class SavedSession(
    val activeUserId: String = "",
    val appsScriptToken: String = "",
    val googleEmail: String = "",
    val googleDisplayName: String = "",
    val offlineFilingMode: Boolean = false
)

class LocalWorkspaceStore(private val context: Context) {
    private val moshi = Moshi.Builder().build()
    private val workspaceAdapter = moshi.adapter(WorkspaceData::class.java)
    private val cacheFile: File get() = File(context.filesDir, "pcrs_workspace_cache.json")

    private object Keys {
        val ACTIVE_USER_ID = stringPreferencesKey("active_user_id")
        val APPS_SCRIPT_TOKEN = stringPreferencesKey("apps_script_token")
        val GOOGLE_EMAIL = stringPreferencesKey("google_email")
        val GOOGLE_NAME = stringPreferencesKey("google_name")
        val OFFLINE_FILING_MODE = booleanPreferencesKey("offline_filing_mode")
    }

    suspend fun loadWorkspace(): WorkspaceData = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext WorkspaceData()
        runCatching {
            workspaceAdapter.fromJson(cacheFile.readText()) ?: WorkspaceData()
        }.getOrDefault(WorkspaceData())
    }

    suspend fun saveWorkspace(data: WorkspaceData) = withContext(Dispatchers.IO) {
        val tempFile = File(context.filesDir, "pcrs_workspace_cache.tmp")
        tempFile.writeText(workspaceAdapter.toJson(data))
        tempFile.renameTo(cacheFile)
    }

    suspend fun loadSession(): SavedSession {
        val prefs = context.pcrsDataStore.data.first()
        return SavedSession(
            activeUserId = prefs[Keys.ACTIVE_USER_ID].orEmpty(),
            appsScriptToken = prefs[Keys.APPS_SCRIPT_TOKEN].orEmpty(),
            googleEmail = prefs[Keys.GOOGLE_EMAIL].orEmpty(),
            googleDisplayName = prefs[Keys.GOOGLE_NAME].orEmpty(),
            offlineFilingMode = prefs[Keys.OFFLINE_FILING_MODE] ?: false
        )
    }

    suspend fun saveActiveUserId(userId: String) {
        context.pcrsDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_USER_ID] = userId
        }
    }

    suspend fun saveAppsScriptToken(token: String) {
        context.pcrsDataStore.edit { prefs ->
            if (token.isBlank()) prefs.remove(Keys.APPS_SCRIPT_TOKEN)
            else prefs[Keys.APPS_SCRIPT_TOKEN] = token
        }
    }

    suspend fun saveGoogleProfile(email: String, displayName: String) {
        context.pcrsDataStore.edit { prefs ->
            prefs[Keys.GOOGLE_EMAIL] = email
            prefs[Keys.GOOGLE_NAME] = displayName
        }
    }

    suspend fun saveOfflineFilingMode(enabled: Boolean) {
        context.pcrsDataStore.edit { prefs ->
            prefs[Keys.OFFLINE_FILING_MODE] = enabled
        }
    }

    suspend fun clearSession() {
        context.pcrsDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_USER_ID)
            prefs.remove(Keys.APPS_SCRIPT_TOKEN)
        }
    }
}
