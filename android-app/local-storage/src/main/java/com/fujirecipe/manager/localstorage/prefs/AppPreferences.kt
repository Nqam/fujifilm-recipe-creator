package com.fujirecipe.manager.localstorage.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "fuji_recipe_prefs")

data class UserSettingsState(
    val themeMode: String = "DARK", // DARK, LIGHT, SYSTEM
    val githubOwner: String = "Nqam",
    val githubRepo: String = "fujifilm-recipe-creator",
    val githubBranch: String = "main",
    val syncedLibraryVersion: Int = 1,
    val lastSyncDate: String = "2026-11-27",
    val availableLibraryUpdatesCount: Int = 0,
    val allowNonZeroClarityOnTransfer: Boolean = true,
    val autoBackupSlotBeforeWrite: Boolean = true,
    val useSimulatedXm5WhenNoUsb: Boolean = false,
    val detailedCameraSlotsPreview: Boolean = false,
    val splitPreviewInLibrary: Boolean = true,
    val lastShutterCount: Int? = null,
    val lastShutterCountUpdatedAt: Long = 0L
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_BRANCH = stringPreferencesKey("github_branch")
        val SYNCED_LIB_VERSION = intPreferencesKey("synced_lib_version")
        val LAST_SYNC_DATE = stringPreferencesKey("last_sync_date")
        val AVAILABLE_UPDATES = intPreferencesKey("available_updates")
        val ALLOW_CLARITY = booleanPreferencesKey("allow_clarity")
        val AUTO_BACKUP_SLOT = booleanPreferencesKey("auto_backup_slot")
        val SIMULATED_XM5 = booleanPreferencesKey("simulated_xm5")
        val DETAILED_CAMERA_SLOTS = booleanPreferencesKey("detailed_camera_slots")
        val SPLIT_PREVIEW_IN_LIBRARY = booleanPreferencesKey("split_preview_in_library")
        val LAST_SHUTTER_COUNT = intPreferencesKey("last_shutter_count")
        val LAST_SHUTTER_UPDATED_AT = longPreferencesKey("last_shutter_updated_at")
    }

    val settingsFlow: Flow<UserSettingsState> = context.dataStore.data.map { prefs ->
        val storedRepo = prefs[Keys.GITHUB_REPO]
        val migratedRepo = if (storedRepo.isNullOrBlank() || storedRepo == "fuji-recipe-manager") {
            "fujifilm-recipe-creator"
        } else {
            storedRepo
        }
        UserSettingsState(
            themeMode = prefs[Keys.THEME_MODE] ?: "DARK",
            githubOwner = prefs[Keys.GITHUB_OWNER] ?: "Nqam",
            githubRepo = migratedRepo,
            githubBranch = prefs[Keys.GITHUB_BRANCH] ?: "main",
            syncedLibraryVersion = prefs[Keys.SYNCED_LIB_VERSION] ?: 1,
            lastSyncDate = prefs[Keys.LAST_SYNC_DATE] ?: "2026-11-27",
            availableLibraryUpdatesCount = prefs[Keys.AVAILABLE_UPDATES] ?: 0,
            allowNonZeroClarityOnTransfer = prefs[Keys.ALLOW_CLARITY] ?: true,
            autoBackupSlotBeforeWrite = prefs[Keys.AUTO_BACKUP_SLOT] ?: true,
            useSimulatedXm5WhenNoUsb = prefs[Keys.SIMULATED_XM5] ?: false,
            detailedCameraSlotsPreview = prefs[Keys.DETAILED_CAMERA_SLOTS] ?: false,
            splitPreviewInLibrary = prefs[Keys.SPLIT_PREVIEW_IN_LIBRARY] ?: true,
            lastShutterCount = prefs[Keys.LAST_SHUTTER_COUNT],
            lastShutterCountUpdatedAt = prefs[Keys.LAST_SHUTTER_UPDATED_AT] ?: 0L
        )
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setGitHubRepository(owner: String, repo: String, branch: String) {
        context.dataStore.edit {
            it[Keys.GITHUB_OWNER] = owner.trim()
            it[Keys.GITHUB_REPO] = repo.trim()
            it[Keys.GITHUB_BRANCH] = branch.trim().ifEmpty { "main" }
        }
    }

    suspend fun updateLibrarySyncStatus(version: Int, date: String, pendingUpdates: Int) {
        context.dataStore.edit {
            it[Keys.SYNCED_LIB_VERSION] = version
            it[Keys.LAST_SYNC_DATE] = date
            it[Keys.AVAILABLE_UPDATES] = pendingUpdates
        }
    }

    suspend fun setAvailableLibraryUpdates(count: Int) {
        context.dataStore.edit { it[Keys.AVAILABLE_UPDATES] = count }
    }

    suspend fun setAllowNonZeroClarity(allow: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_CLARITY] = allow }
    }

    suspend fun setAutoBackupSlotBeforeWrite(enable: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP_SLOT] = enable }
    }

    suspend fun setUseSimulatedXm5(enable: Boolean) {
        context.dataStore.edit { it[Keys.SIMULATED_XM5] = enable }
    }

    suspend fun setDetailedCameraSlotsPreview(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DETAILED_CAMERA_SLOTS] = enabled }
    }

    suspend fun setSplitPreviewInLibrary(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPLIT_PREVIEW_IN_LIBRARY] = enabled }
    }

    suspend fun updateShutterCount(count: Int, updatedAtMillis: Long) {
        context.dataStore.edit {
            it[Keys.LAST_SHUTTER_COUNT] = count
            it[Keys.LAST_SHUTTER_UPDATED_AT] = updatedAtMillis
        }
    }
}
