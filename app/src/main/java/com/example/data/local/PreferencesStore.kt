package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.DriveSyncConfig
import com.example.data.model.ExamCountdownState
import com.example.data.model.LectureSortOption
import com.example.data.model.SubjectSortOption
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.blockTrackerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "block_tracker_prefs"
)

class PreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.blockTrackerDataStore

    private object Keys {
        val EXAM_DATE_MILLIS = longPreferencesKey("exam_date_millis")
        val EXAM_TITLE = stringPreferencesKey("exam_title")
        val LECTURE_SORT = stringPreferencesKey("lecture_sort")
        val SUBJECT_SORT = stringPreferencesKey("subject_sort")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")

        val DRIVE_SHEET_URL = stringPreferencesKey("drive_sheet_url")
        val DRIVE_SHEET_LABEL = stringPreferencesKey("drive_sheet_label")
        val DRIVE_AUTO_SYNC_ENABLED = booleanPreferencesKey("drive_auto_sync_enabled")
        val DRIVE_AUTO_SYNC_INTERVAL_HOURS = intPreferencesKey("drive_auto_sync_interval_hours")
        val DRIVE_LAST_SYNC_MILLIS = longPreferencesKey("drive_last_sync_millis")
        val DRIVE_LAST_SYNC_SUMMARY = stringPreferencesKey("drive_last_sync_summary")
        val DRIVE_LAST_SYNC_ERROR = stringPreferencesKey("drive_last_sync_error")
    }

    val examCountdown: Flow<ExamCountdownState> = dataStore.data.map { prefs ->
        ExamCountdownState(
            title = prefs[Keys.EXAM_TITLE]?.takeIf { it.isNotBlank() } ?: "Block Exam",
            examDateMillis = prefs[Keys.EXAM_DATE_MILLIS]
        )
    }

    val lectureSort: Flow<LectureSortOption> = dataStore.data.map { prefs ->
        LectureSortOption.fromString(prefs[Keys.LECTURE_SORT])
    }

    val subjectSort: Flow<SubjectSortOption> = dataStore.data.map { prefs ->
        SubjectSortOption.fromString(prefs[Keys.SUBJECT_SORT])
    }

    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        ThemeMode.fromString(prefs[Keys.THEME_MODE])
    }

    val appLanguage: Flow<AppLanguage> = dataStore.data.map { prefs ->
        AppLanguage.fromString(prefs[Keys.APP_LANGUAGE])
    }

    val driveSyncConfig: Flow<DriveSyncConfig> = dataStore.data.map { prefs ->
        DriveSyncConfig(
            sheetUrl = prefs[Keys.DRIVE_SHEET_URL].orEmpty(),
            sheetLabel = prefs[Keys.DRIVE_SHEET_LABEL].orEmpty(),
            autoSyncEnabled = prefs[Keys.DRIVE_AUTO_SYNC_ENABLED] ?: true,
            autoSyncIntervalHours = prefs[Keys.DRIVE_AUTO_SYNC_INTERVAL_HOURS] ?: 0,
            lastSyncMillis = prefs[Keys.DRIVE_LAST_SYNC_MILLIS],
            lastSyncSummary = prefs[Keys.DRIVE_LAST_SYNC_SUMMARY].orEmpty(),
            lastSyncError = prefs[Keys.DRIVE_LAST_SYNC_ERROR]
        )
    }

    suspend fun setExamCountdown(title: String, examDateMillis: Long?) {
        dataStore.edit { prefs ->
            val cleanTitle = title.trim().ifBlank { "Block Exam" }
            prefs[Keys.EXAM_TITLE] = cleanTitle
            if (examDateMillis != null) {
                prefs[Keys.EXAM_DATE_MILLIS] = examDateMillis
            } else {
                prefs.remove(Keys.EXAM_DATE_MILLIS)
            }
        }
    }

    suspend fun clearExamDate() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.EXAM_DATE_MILLIS)
        }
    }

    suspend fun setLectureSort(option: LectureSortOption) {
        dataStore.edit { prefs ->
            prefs[Keys.LECTURE_SORT] = option.name
        }
    }

    suspend fun setSubjectSort(option: SubjectSortOption) {
        dataStore.edit { prefs ->
            prefs[Keys.SUBJECT_SORT] = option.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        dataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.name
        }
    }

    suspend fun saveDriveSyncConfig(
        sheetUrl: String,
        sheetLabel: String,
        autoSyncEnabled: Boolean,
        intervalHours: Int
    ) {
        dataStore.edit { prefs ->
            val previousUrl = prefs[Keys.DRIVE_SHEET_URL].orEmpty()
            prefs[Keys.DRIVE_SHEET_URL] = sheetUrl.trim()
            prefs[Keys.DRIVE_SHEET_LABEL] = sheetLabel.trim()
            prefs[Keys.DRIVE_AUTO_SYNC_ENABLED] = autoSyncEnabled
            prefs[Keys.DRIVE_AUTO_SYNC_INTERVAL_HOURS] = intervalHours
            prefs.remove(Keys.DRIVE_LAST_SYNC_ERROR)
            if (previousUrl != sheetUrl.trim()) {
                prefs.remove(Keys.DRIVE_LAST_SYNC_MILLIS)
                prefs.remove(Keys.DRIVE_LAST_SYNC_SUMMARY)
            }
        }
    }

    suspend fun recordDriveSyncSuccess(
        syncedAtMillis: Long,
        summaryText: String,
        inferredLabel: String?
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.DRIVE_LAST_SYNC_MILLIS] = syncedAtMillis
            prefs[Keys.DRIVE_LAST_SYNC_SUMMARY] = summaryText
            prefs.remove(Keys.DRIVE_LAST_SYNC_ERROR)
            if (prefs[Keys.DRIVE_SHEET_LABEL].isNullOrBlank() && !inferredLabel.isNullOrBlank()) {
                prefs[Keys.DRIVE_SHEET_LABEL] = inferredLabel
            }
        }
    }

    suspend fun recordDriveSyncError(errorMessage: String) {
        dataStore.edit { prefs ->
            prefs[Keys.DRIVE_LAST_SYNC_ERROR] = errorMessage
        }
    }

    suspend fun clearDriveSyncConfig() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.DRIVE_SHEET_URL)
            prefs.remove(Keys.DRIVE_SHEET_LABEL)
            prefs.remove(Keys.DRIVE_AUTO_SYNC_ENABLED)
            prefs.remove(Keys.DRIVE_AUTO_SYNC_INTERVAL_HOURS)
            prefs.remove(Keys.DRIVE_LAST_SYNC_MILLIS)
            prefs.remove(Keys.DRIVE_LAST_SYNC_SUMMARY)
            prefs.remove(Keys.DRIVE_LAST_SYNC_ERROR)
        }
    }
}
