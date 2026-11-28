package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.importer.GoogleDriveSheetFetcher
import com.example.data.importer.SpreadsheetImporter
import com.example.data.local.BlockTrackerDatabase
import com.example.data.local.FileStorageHelper
import com.example.data.local.PreferencesStore
import com.example.data.model.AppLanguage
import com.example.data.model.DriveSyncConfig
import com.example.data.model.ExamCountdownState
import com.example.data.model.FocusReason
import com.example.data.model.FocusSuggestion
import com.example.data.model.ImportSummary
import com.example.data.model.LectureEntity
import com.example.data.model.LectureItem
import com.example.data.model.LectureSortOption
import com.example.data.model.MaterialItem
import com.example.data.model.MaterialType
import com.example.data.model.OverallProgress
import com.example.data.model.PomodoroPhase
import com.example.data.model.PomodoroUiState
import com.example.data.model.SearchResults
import com.example.data.model.SessionType
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.StudyStatus
import com.example.data.model.SubjectEntity
import com.example.data.model.SubjectSortOption
import com.example.data.model.SubjectWithStats
import com.example.data.model.ThemeMode
import com.example.data.repository.BlockTrackerRepository
import com.example.ui.theme.AppStrings
import com.example.widget.BlockTrackerWidgetUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class BlockTrackerUiState(
    val subjectsWithStats: List<SubjectWithStats> = emptyList(),
    val allLectures: List<LectureItem> = emptyList(),
    val filteredHomeLectures: List<LectureItem> = emptyList(),
    val allMaterials: List<MaterialItem> = emptyList(),
    val filteredMaterials: List<MaterialItem> = emptyList(),
    val overallProgress: OverallProgress = OverallProgress(0, 0, 0, 0),
    val todaysFocus: List<FocusSuggestion> = emptyList(),
    val flaggedLecturesCount: Int = 0,
    val examCountdown: ExamCountdownState = ExamCountdownState(),
    val selectedHomeSubjectId: Long? = null,
    val lectureSortOption: LectureSortOption = LectureSortOption.WEEK,
    val subjectSortOption: SubjectSortOption = SubjectSortOption.CUSTOM,
    val selectedMaterialSubjectId: Long? = null,
    val selectedMaterialType: MaterialType? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val isImporting: Boolean = false,
    val importSummary: ImportSummary? = null,
    val driveSyncConfig: DriveSyncConfig = DriveSyncConfig(),
    val isSyncingDrive: Boolean = false
)

class BlockTrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: BlockTrackerRepository = run {
        val db = BlockTrackerDatabase.getInstance(application)
        BlockTrackerRepository(
            dao = db.blockTrackerDao(),
            prefs = PreferencesStore(application),
            fileStorage = FileStorageHelper(application),
            importer = SpreadsheetImporter(application),
            driveFetcher = GoogleDriveSheetFetcher()
        )
    }

    private val _selectedHomeSubjectId = MutableStateFlow<Long?>(null)
    private val _selectedMaterialSubjectId = MutableStateFlow<Long?>(null)
    private val _selectedMaterialType = MutableStateFlow<MaterialType?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _isImporting = MutableStateFlow(false)
    private val _importSummary = MutableStateFlow<ImportSummary?>(null)
    private val _isSyncingDrive = MutableStateFlow(false)
    private var lastAutoSyncAttemptRealtimeMs: Long = 0L

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _pomodoroState = MutableStateFlow(PomodoroUiState())
    val pomodoroState: StateFlow<PomodoroUiState> = _pomodoroState.asStateFlow()
    private var pomodoroTickerJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                repository.lectures,
                repository.examCountdown,
                repository.appLanguage
            ) { lectures, countdown, language ->
                WidgetRefreshKey(
                    total = lectures.size,
                    studied = lectures.count { it.studyStatus == StudyStatus.STUDIED },
                    revised = lectures.count { it.studyStatus == StudyStatus.REVISED },
                    flagged = lectures.count { it.isFlagged },
                    examTitle = countdown.title,
                    examDateMillis = countdown.examDateMillis,
                    language = language
                )
            }
                .distinctUntilChanged()
                .collect {
                    try {
                        BlockTrackerWidgetUpdater.updateAllWidgets(getApplication())
                    } catch (_: Exception) {
                        // Safe no-op when widget manager is unavailable (e.g. unit tests)
                    }
                }
        }
    }

    private val baseDataFlow = combine(
        repository.subjects,
        repository.lectures,
        repository.materials,
        repository.subjectSort,
        repository.lectureSort
    ) { subjects, lectures, materials, subjectSort, lectureSort ->
        BaseDataBundle(subjects, lectures, materials, subjectSort, lectureSort)
    }

    private val filterFlow = combine(
        _selectedHomeSubjectId,
        _selectedMaterialSubjectId,
        _selectedMaterialType,
        _isImporting,
        _importSummary
    ) { homeSubjectId, matSubjectId, matType, importing, summary ->
        FilterBundle(homeSubjectId, matSubjectId, matType, importing, summary)
    }

    private val prefsFlow = combine(
        repository.examCountdown,
        repository.themeMode,
        repository.appLanguage,
        repository.driveSyncConfig,
        _isSyncingDrive
    ) { exam, theme, language, driveConfig, syncingDrive ->
        PrefsBundle(exam, theme, language, driveConfig, syncingDrive)
    }

    val uiState: StateFlow<BlockTrackerUiState> = combine(
        baseDataFlow,
        filterFlow,
        prefsFlow
    ) { base, filters, prefs ->
        val examCountdown = prefs.examCountdown
        val themeMode = prefs.themeMode
        val subjectById = base.subjects.associateBy { it.id }
        val lectureById = base.lectures.associateBy { it.id }
        val materialCountByLecture = base.materials
            .filter { it.lectureId != null }
            .groupingBy { it.lectureId!! }
            .eachCount()
        val materialCountBySubject = base.materials.groupingBy { it.subjectId }.eachCount()
        val lecturesBySubject = base.lectures.groupBy { it.subjectId }

        val rawSubjectsWithStats = base.subjects.map { subj ->
            val subjLectures = lecturesBySubject[subj.id].orEmpty()
            val studied = subjLectures.count { it.studyStatus == StudyStatus.STUDIED }
            val revised = subjLectures.count { it.studyStatus == StudyStatus.REVISED }
            val flagged = subjLectures.count { it.isFlagged }
            SubjectWithStats(
                subject = subj,
                totalLectures = subjLectures.size,
                studiedCount = studied,
                revisedCount = revised,
                materialCount = materialCountBySubject[subj.id] ?: 0,
                flaggedCount = flagged
            )
        }

        val sortedSubjects = sortSubjects(rawSubjectsWithStats, base.subjectSort)

        val allLectureItems = base.lectures.mapNotNull { lec ->
            val subj = subjectById[lec.subjectId] ?: return@mapNotNull null
            LectureItem(
                lecture = lec,
                subjectName = subj.name,
                subjectColorIndex = subj.colorIndex,
                materialCount = materialCountByLecture[lec.id] ?: 0
            )
        }

        val sortedAllLectures = sortLectures(allLectureItems, base.lectureSort)

        val validHomeSubjectId = filters.homeSubjectId?.takeIf { subjectById.containsKey(it) }
        val filteredHomeLectures = if (validHomeSubjectId == null) {
            sortedAllLectures
        } else {
            sortedAllLectures.filter { it.lecture.subjectId == validHomeSubjectId }
        }

        val allMaterialItems = base.materials.mapNotNull { mat ->
            val subj = subjectById[mat.subjectId] ?: return@mapNotNull null
            val lecName = mat.lectureId?.let { lectureById[it]?.name }
            MaterialItem(
                material = mat,
                subjectName = subj.name,
                subjectColorIndex = subj.colorIndex,
                lectureName = lecName
            )
        }

        val validMatSubjectId = filters.matSubjectId?.takeIf { subjectById.containsKey(it) }
        val filteredMaterials = allMaterialItems.filter { item ->
            val matchesSubject = validMatSubjectId == null || item.material.subjectId == validMatSubjectId
            val matchesType = filters.matType == null || item.material.materialType == filters.matType
            matchesSubject && matchesType
        }

        val studiedTotal = base.lectures.count { it.studyStatus == StudyStatus.STUDIED }
        val revisedTotal = base.lectures.count { it.studyStatus == StudyStatus.REVISED }
        val notStudiedTotal = base.lectures.size - studiedTotal - revisedTotal
        val flaggedTotal = base.lectures.count { it.isFlagged }
        val todaysFocus = computeTodaysFocus(allLectureItems, rawSubjectsWithStats)

        BlockTrackerUiState(
            subjectsWithStats = sortedSubjects,
            allLectures = sortedAllLectures,
            filteredHomeLectures = filteredHomeLectures,
            allMaterials = allMaterialItems,
            filteredMaterials = filteredMaterials,
            overallProgress = OverallProgress(
                total = base.lectures.size,
                notStudied = notStudiedTotal.coerceAtLeast(0),
                studied = studiedTotal,
                revised = revisedTotal
            ),
            todaysFocus = todaysFocus,
            flaggedLecturesCount = flaggedTotal,
            examCountdown = examCountdown,
            selectedHomeSubjectId = validHomeSubjectId,
            lectureSortOption = base.lectureSort,
            subjectSortOption = base.subjectSort,
            selectedMaterialSubjectId = validMatSubjectId,
            selectedMaterialType = filters.matType,
            themeMode = themeMode,
            appLanguage = prefs.appLanguage,
            isImporting = filters.isImporting,
            importSummary = filters.importSummary,
            driveSyncConfig = prefs.driveSyncConfig,
            isSyncingDrive = prefs.isSyncingDrive
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BlockTrackerUiState()
    )

    val searchResults: StateFlow<SearchResults> = combine(
        _searchQuery,
        uiState
    ) { rawQuery, state ->
        val q = rawQuery.trim()
        if (q.isEmpty()) {
            SearchResults(query = "")
        } else {
            val matchedSubjects = state.subjectsWithStats.filter {
                it.subject.name.contains(q, ignoreCase = true)
            }
            val matchedLectures = state.allLectures.filter { item ->
                item.lecture.name.contains(q, ignoreCase = true) ||
                    item.subjectName.contains(q, ignoreCase = true) ||
                    item.lecture.day.contains(q, ignoreCase = true) ||
                    "week ${item.lecture.week}".contains(q, ignoreCase = true) ||
                    item.lecture.sessionType.label.contains(q, ignoreCase = true) ||
                    (item.lecture.isFlagged && (
                        "flagged".contains(q, ignoreCase = true) ||
                            "high-yield".contains(q, ignoreCase = true) ||
                            "مهم".contains(q)
                        ))
            }
            val matchedNotes = state.allLectures.filter { item ->
                item.lecture.notes.isNotBlank() && item.lecture.notes.contains(q, ignoreCase = true)
            }
            val matchedMaterials = state.allMaterials.filter { item ->
                item.material.title.contains(q, ignoreCase = true) ||
                    (item.material.fileName?.contains(q, ignoreCase = true) == true) ||
                    (item.material.materialType == MaterialType.TEXT &&
                        item.material.content.contains(q, ignoreCase = true)) ||
                    item.subjectName.contains(q, ignoreCase = true) ||
                    (item.lectureName?.contains(q, ignoreCase = true) == true)
            }
            SearchResults(
                query = q,
                subjects = matchedSubjects,
                lectures = matchedLectures,
                notesMatches = matchedNotes,
                materials = matchedMaterials
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchResults()
    )

    // ---- Filters & Search ----

    fun selectHomeSubjectFilter(subjectId: Long?) {
        _selectedHomeSubjectId.value = subjectId
    }

    fun selectMaterialSubjectFilter(subjectId: Long?) {
        _selectedMaterialSubjectId.value = subjectId
    }

    fun selectMaterialTypeFilter(type: MaterialType?) {
        _selectedMaterialType.value = type
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearchQuery() {
        _searchQuery.value = ""
    }

    // ---- Import ----

    fun importSpreadsheet(uri: Uri) {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val summary = repository.importSpreadsheet(uri)
                _importSummary.value = summary
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Failed to import spreadsheet.")
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun dismissImportSummary() {
        _importSummary.value = null
    }

    // ---- Google Drive / Sheets Auto-Sync ----

    fun saveAndSyncDriveSheet(
        sheetUrl: String,
        label: String,
        autoSyncEnabled: Boolean,
        intervalHours: Int
    ) {
        viewModelScope.launch {
            try {
                repository.saveDriveSyncConfig(
                    sheetUrl = sheetUrl,
                    label = label,
                    autoSyncEnabled = autoSyncEnabled,
                    intervalHours = intervalHours
                )
                syncDriveInternal(isAutoSync = false)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not save Google Drive link.")
            }
        }
    }

    fun syncDriveNow() {
        if (_isSyncingDrive.value || _isImporting.value) return
        viewModelScope.launch {
            syncDriveInternal(isAutoSync = false)
        }
    }

    fun maybeAutoSyncFromDrive() {
        if (_isSyncingDrive.value || _isImporting.value) return
        if (!isNetworkAvailable()) return

        val nowReal = SystemClock.elapsedRealtime()
        // Prevent rapid back-to-back foreground retries within 60 seconds
        if (lastAutoSyncAttemptRealtimeMs > 0L && nowReal - lastAutoSyncAttemptRealtimeMs < 60_000L) {
            return
        }

        viewModelScope.launch {
            val config = repository.driveSyncConfig.first()
            if (!config.isConnected || !config.autoSyncEnabled) return@launch

            val minIntervalMs = when (config.autoSyncIntervalHours) {
                6 -> 6L * 60L * 60L * 1000L
                24 -> 24L * 60L * 60L * 1000L
                else -> 15L * 60L * 1000L // On app open: 15-minute cooldown
            }
            val lastSync = config.lastSyncMillis
            if (lastSync != null && System.currentTimeMillis() - lastSync < minIntervalMs) {
                return@launch
            }

            lastAutoSyncAttemptRealtimeMs = SystemClock.elapsedRealtime()
            syncDriveInternal(isAutoSync = true)
        }
    }

    fun disconnectDriveSync() {
        viewModelScope.launch {
            repository.disconnectDriveSync()
            _messages.tryEmit(currentStrings().msgDriveDisconnected)
        }
    }

    private suspend fun syncDriveInternal(isAutoSync: Boolean) {
        if (_isSyncingDrive.value) return
        _isSyncingDrive.value = true
        try {
            val summary = repository.syncFromGoogleDrive()
            val s = currentStrings()
            if (isAutoSync) {
                if (summary.hasAnyChanges) {
                    _messages.tryEmit(
                        s.msgAutoSyncedDrive(
                            addedLec = summary.importedLectures,
                            updatedLec = summary.updatedLectures,
                            addedMat = summary.importedMaterials,
                            updatedMat = summary.updatedMaterials
                        )
                    )
                }
            } else {
                if (summary.hasAnyChanges) {
                    _importSummary.value = summary
                } else {
                    _messages.tryEmit(s.msgDriveUpToDate)
                }
            }
        } catch (e: Exception) {
            if (!isAutoSync) {
                _messages.tryEmit(e.message ?: currentStrings().msgDriveSyncFailed)
            }
        } finally {
            _isSyncingDrive.value = false
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ---- Subjects ----

    fun addSubject(name: String, colorIndex: Int? = null) {
        viewModelScope.launch {
            try {
                repository.addSubject(name, colorIndex, allowReuseExisting = false)
                _messages.tryEmit(currentStrings().msgSubjectAdded)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not add subject")
            }
        }
    }

    fun renameSubject(subject: SubjectEntity, newName: String, newColorIndex: Int) {
        viewModelScope.launch {
            try {
                repository.updateSubject(subject, newName, newColorIndex)
                _messages.tryEmit(currentStrings().msgSubjectUpdated)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not rename subject")
            }
        }
    }

    fun deleteSubject(subject: SubjectEntity) {
        viewModelScope.launch {
            repository.deleteSubject(subject)
            _messages.tryEmit(currentStrings().msgDeletedSubject(subject.name))
        }
    }

    fun deleteSubjectsByIds(subjectIds: Set<Long>) {
        if (subjectIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteSubjectsByIds(subjectIds.toList())
            _messages.tryEmit(currentStrings().msgDeletedSubjects(subjectIds.size))
        }
    }

    fun moveSubject(subject: SubjectEntity, moveUp: Boolean) {
        viewModelScope.launch {
            val current = uiState.value.subjectsWithStats.map { it.subject }
            val index = current.indexOfFirst { it.id == subject.id }
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (index >= 0 && targetIndex in current.indices) {
                repository.swapSubjectOrder(current[index], current[targetIndex])
            }
        }
    }

    // ---- Lectures ----

    fun addLecture(
        subjectId: Long?,
        newSubjectName: String?,
        name: String,
        week: Int,
        day: String,
        type: SessionType,
        status: StudyStatus
    ) {
        viewModelScope.launch {
            try {
                val resolvedSubjectId = when {
                    !newSubjectName.isNullOrBlank() ->
                        repository.addSubject(newSubjectName, allowReuseExisting = true)
                    subjectId != null -> subjectId
                    else -> throw IllegalArgumentException("Please select or create a subject.")
                }
                repository.addLecture(
                    subjectId = resolvedSubjectId,
                    name = name,
                    week = week,
                    day = day,
                    type = type,
                    status = status
                )
                _messages.tryEmit(currentStrings().msgLectureAdded)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not add lecture")
            }
        }
    }

    fun updateLecture(
        existing: LectureEntity,
        subjectId: Long?,
        newSubjectName: String?,
        name: String,
        week: Int,
        day: String,
        type: SessionType,
        status: StudyStatus
    ) {
        viewModelScope.launch {
            try {
                val resolvedSubjectId = when {
                    !newSubjectName.isNullOrBlank() ->
                        repository.addSubject(newSubjectName, allowReuseExisting = true)
                    subjectId != null -> subjectId
                    else -> existing.subjectId
                }
                repository.updateLecture(
                    existing = existing,
                    subjectId = resolvedSubjectId,
                    name = name,
                    week = week,
                    day = day,
                    type = type,
                    status = status
                )
                _messages.tryEmit(currentStrings().msgLectureUpdated)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not update lecture")
            }
        }
    }

    fun setLectureStatus(lectureId: Long, status: StudyStatus) {
        viewModelScope.launch {
            repository.setLectureStatus(lectureId, status)
        }
    }

    fun setLectureFlagged(lectureId: Long, isFlagged: Boolean) {
        viewModelScope.launch {
            repository.setLectureFlagged(lectureId, isFlagged)
        }
    }

    fun setLecturesStatusByIds(lectureIds: Set<Long>, status: StudyStatus) {
        if (lectureIds.isEmpty()) return
        viewModelScope.launch {
            repository.setLecturesStatusByIds(lectureIds.toList(), status)
            _messages.tryEmit(currentStrings().msgMarkedLectures(lectureIds.size, status))
        }
    }

    fun moveLecturesToSubject(lectureIds: Set<Long>, targetSubjectId: Long) {
        if (lectureIds.isEmpty()) return
        viewModelScope.launch {
            val (moved, skipped) = repository.moveLecturesToSubject(lectureIds.toList(), targetSubjectId)
            val targetName = uiState.value.subjectsWithStats
                .firstOrNull { it.subject.id == targetSubjectId }
                ?.subject?.name ?: currentStrings().subjectLabel
            _messages.tryEmit(currentStrings().msgMovedLectures(moved, skipped, targetName))
        }
    }

    fun updateLectureNotes(lectureId: Long, notes: String) {
        viewModelScope.launch {
            repository.updateLectureNotes(lectureId, notes)
        }
    }

    fun deleteLecture(lecture: LectureEntity) {
        viewModelScope.launch {
            repository.deleteLecture(lecture)
            _messages.tryEmit(currentStrings().msgLectureDeleted)
        }
    }

    fun deleteLecturesByIds(lectureIds: Set<Long>) {
        if (lectureIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteLecturesByIds(lectureIds.toList())
            _messages.tryEmit(currentStrings().msgDeletedLectures(lectureIds.size))
        }
    }

    // ---- Materials ----

    fun addPdfMaterial(subjectId: Long, lectureId: Long?, title: String, uri: Uri) {
        viewModelScope.launch {
            try {
                repository.addPdfMaterial(subjectId, lectureId, title, uri)
                _messages.tryEmit(currentStrings().msgPdfSaved)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not attach PDF")
            }
        }
    }

    fun addImageMaterial(subjectId: Long, lectureId: Long?, title: String, uri: Uri) {
        viewModelScope.launch {
            try {
                repository.addImageMaterial(subjectId, lectureId, title, uri)
                _messages.tryEmit(currentStrings().msgImageSaved)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not attach image")
            }
        }
    }

    fun addLinkMaterial(subjectId: Long, lectureId: Long?, title: String, url: String) {
        viewModelScope.launch {
            try {
                repository.addLinkMaterial(subjectId, lectureId, title, url)
                _messages.tryEmit(currentStrings().msgLinkSaved)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Invalid link")
            }
        }
    }

    fun addTextMaterial(subjectId: Long, lectureId: Long?, title: String, body: String) {
        viewModelScope.launch {
            try {
                repository.addTextMaterial(subjectId, lectureId, title, body)
                _messages.tryEmit(currentStrings().msgTextMaterialSaved)
            } catch (e: Exception) {
                _messages.tryEmit(e.message ?: "Could not save text item")
            }
        }
    }

    fun updateTextMaterial(material: StudyMaterialEntity, newTitle: String, newBody: String) {
        viewModelScope.launch {
            repository.updateMaterial(
                material.copy(
                    title = newTitle.trim().ifBlank { material.title },
                    content = newBody.trim(),
                    // Protect user's manual edits from being overwritten by future Drive syncs
                    isSyncedFromDrive = false
                )
            )
            _messages.tryEmit(currentStrings().msgMaterialUpdated)
        }
    }

    fun deleteMaterial(material: StudyMaterialEntity) {
        viewModelScope.launch {
            repository.deleteMaterial(material)
            _messages.tryEmit(currentStrings().msgMaterialDeleted)
        }
    }

    fun deleteMaterialsByIds(materialIds: Set<Long>) {
        if (materialIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteMaterialsByIds(materialIds.toList())
            _messages.tryEmit(currentStrings().msgDeletedMaterials(materialIds.size))
        }
    }

    fun openExternalPdf(path: String) {
        val ok = repository.openFileExternally(path, "application/pdf")
        if (!ok) {
            _messages.tryEmit(currentStrings().msgNoPdfApp)
        }
    }

    fun openExternalLink(url: String) {
        val ok = repository.openWebLink(url)
        if (!ok) {
            _messages.tryEmit(currentStrings().msgUnableOpenLink)
        }
    }

    // ---- Preferences ----

    fun setExamCountdown(title: String, examDateMillis: Long?) {
        viewModelScope.launch {
            repository.setExamCountdown(title, examDateMillis)
            _messages.tryEmit(currentStrings().msgExamSaved)
        }
    }

    fun clearExamDate() {
        viewModelScope.launch {
            repository.clearExamDate()
            _messages.tryEmit(currentStrings().msgExamCleared)
        }
    }

    fun setLectureSort(option: LectureSortOption) {
        viewModelScope.launch {
            repository.setLectureSort(option)
        }
    }

    fun setSubjectSort(option: SubjectSortOption) {
        viewModelScope.launch {
            repository.setSubjectSort(option)
        }
    }

    fun cycleThemeMode() {
        val next = uiState.value.themeMode.next()
        viewModelScope.launch {
            repository.setThemeMode(next)
            _messages.tryEmit(currentStrings().msgThemeChanged(next))
        }
    }

    fun toggleAppLanguage() {
        val next = uiState.value.appLanguage.toggle()
        viewModelScope.launch {
            repository.setAppLanguage(next)
            _messages.tryEmit(AppStrings.forLanguage(next).msgLanguageSwitched)
        }
    }

    private fun currentStrings(): AppStrings = AppStrings.forLanguage(uiState.value.appLanguage)

    // ---- Integrated Pomodoro Study Timer ----

    fun bindPomodoroLectureIfIdle(lectureId: Long) {
        _pomodoroState.update { current ->
            if (!current.isRunning && !current.hasStarted) {
                current.copy(targetLectureId = lectureId)
            } else {
                current
            }
        }
    }

    fun selectPomodoroLecture(lectureId: Long?) {
        _pomodoroState.update { it.copy(targetLectureId = lectureId) }
    }

    fun updatePomodoroSessionNote(note: String) {
        _pomodoroState.update { it.copy(sessionNote = note.take(60)) }
    }

    fun setPomodoroPhase(phase: PomodoroPhase) {
        pomodoroTickerJob?.cancel()
        pomodoroTickerJob = null
        _pomodoroState.update { current ->
            val seconds = when (phase) {
                PomodoroPhase.FOCUS -> current.focusDurationMinutes * 60
                PomodoroPhase.SHORT_BREAK -> phase.defaultMinutes * 60
                PomodoroPhase.LONG_BREAK -> phase.defaultMinutes * 60
            }
            current.copy(
                phase = phase,
                totalSeconds = seconds,
                remainingSeconds = seconds,
                isRunning = false
            )
        }
    }

    fun setPomodoroFocusMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(5, 120)
        pomodoroTickerJob?.cancel()
        pomodoroTickerJob = null
        _pomodoroState.update { current ->
            if (current.phase == PomodoroPhase.FOCUS) {
                current.copy(
                    focusDurationMinutes = clamped,
                    totalSeconds = clamped * 60,
                    remainingSeconds = clamped * 60,
                    isRunning = false
                )
            } else {
                current.copy(focusDurationMinutes = clamped)
            }
        }
    }

    fun togglePomodoroStartPause() {
        val current = _pomodoroState.value
        if (current.isRunning) {
            pausePomodoro()
        } else {
            startPomodoro()
        }
    }

    private fun startPomodoro() {
        val stateBeforeStart = _pomodoroState.value
        // Auto-select first available lecture if none is chosen yet
        val autoTargetId = stateBeforeStart.targetLectureId
            ?: uiState.value.filteredHomeLectures.firstOrNull()?.lecture?.id
            ?: uiState.value.allLectures.firstOrNull()?.lecture?.id

        val initialRemaining = if (stateBeforeStart.remainingSeconds <= 0) {
            stateBeforeStart.totalSeconds
        } else {
            stateBeforeStart.remainingSeconds
        }

        _pomodoroState.update {
            it.copy(
                targetLectureId = autoTargetId,
                remainingSeconds = initialRemaining,
                isRunning = true
            )
        }

        pomodoroTickerJob?.cancel()
        val startRealtimeMs = SystemClock.elapsedRealtime()
        pomodoroTickerJob = viewModelScope.launch {
            while (isActive) {
                delay(250L)
                val elapsedSec = ((SystemClock.elapsedRealtime() - startRealtimeMs) / 1000L).toInt()
                val nextRemaining = (initialRemaining - elapsedSec).coerceAtLeast(0)
                if (nextRemaining != _pomodoroState.value.remainingSeconds) {
                    _pomodoroState.update { it.copy(remainingSeconds = nextRemaining) }
                }
                if (nextRemaining <= 0) {
                    onPomodoroTimerFinished()
                    break
                }
            }
        }
    }

    private fun pausePomodoro() {
        pomodoroTickerJob?.cancel()
        pomodoroTickerJob = null
        _pomodoroState.update { it.copy(isRunning = false) }
    }

    fun resetPomodoro() {
        pomodoroTickerJob?.cancel()
        pomodoroTickerJob = null
        _pomodoroState.update { current ->
            current.copy(
                remainingSeconds = current.totalSeconds,
                isRunning = false
            )
        }
    }

    fun finishAndLogPomodoroEarly(pendingNotesForLecture: Pair<Long, String>? = null) {
        val current = _pomodoroState.value
        if (!current.canLogEarly) return
        pomodoroTickerJob?.cancel()
        pomodoroTickerJob = null
        val elapsed = current.elapsedSeconds
        val targetId = current.targetLectureId
        val nextSessionNumber = current.completedFocusSessions + 1
        val noteTag = current.sessionNote

        val nextPhase = if (nextSessionNumber % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
        val nextSeconds = nextPhase.defaultMinutes * 60

        _pomodoroState.update {
            it.copy(
                phase = nextPhase,
                totalSeconds = nextSeconds,
                remainingSeconds = nextSeconds,
                isRunning = false,
                completedFocusSessions = nextSessionNumber,
                sessionNote = ""
            )
        }

        if (targetId != null) {
            viewModelScope.launch {
                if (pendingNotesForLecture != null && pendingNotesForLecture.first == targetId) {
                    repository.updateLectureNotes(targetId, pendingNotesForLecture.second)
                }
                val lectureName = repository.appendStudySessionToLectureNotes(
                    lectureId = targetId,
                    elapsedSeconds = elapsed,
                    sessionNumber = nextSessionNumber,
                    sessionNote = noteTag
                )
                if (lectureName != null) {
                    _messages.tryEmit(currentStrings().msgLoggedFocusEarly(elapsed, lectureName))
                }
            }
        }
    }

    private suspend fun onPomodoroTimerFinished() {
        pomodoroTickerJob = null
        val current = _pomodoroState.value
        val s = currentStrings()
        if (current.phase == PomodoroPhase.FOCUS) {
            val nextSessionNumber = current.completedFocusSessions + 1
            val nextPhase = if (nextSessionNumber % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
            val nextSeconds = nextPhase.defaultMinutes * 60
            val targetId = current.targetLectureId
            val noteTag = current.sessionNote
            val totalFocusSeconds = current.totalSeconds

            _pomodoroState.update {
                it.copy(
                    phase = nextPhase,
                    totalSeconds = nextSeconds,
                    remainingSeconds = nextSeconds,
                    isRunning = false,
                    completedFocusSessions = nextSessionNumber,
                    sessionNote = ""
                )
            }

            if (targetId != null) {
                val lectureName = repository.appendStudySessionToLectureNotes(
                    lectureId = targetId,
                    elapsedSeconds = totalFocusSeconds,
                    sessionNumber = nextSessionNumber,
                    sessionNote = noteTag
                )
                if (lectureName != null) {
                    _messages.tryEmit(s.msgFocusCompleteLogged(totalFocusSeconds / 60, lectureName))
                } else {
                    _messages.tryEmit(s.msgFocusCompleteBreak(nextPhase))
                }
            } else {
                _messages.tryEmit(s.msgFocusCompleteBreak(nextPhase))
            }
        } else {
            val focusSeconds = current.focusDurationMinutes * 60
            _pomodoroState.update {
                it.copy(
                    phase = PomodoroPhase.FOCUS,
                    totalSeconds = focusSeconds,
                    remainingSeconds = focusSeconds,
                    isRunning = false
                )
            }
            _messages.tryEmit(s.msgBreakFinished)
        }
    }

    override fun onCleared() {
        pomodoroTickerJob?.cancel()
        super.onCleared()
    }

    // ---- Helpers ----

    private fun sortSubjects(
        list: List<SubjectWithStats>,
        option: SubjectSortOption
    ): List<SubjectWithStats> = when (option) {
        SubjectSortOption.CUSTOM -> list.sortedWith(
            compareBy<SubjectWithStats> { it.subject.sortOrder }
                .thenBy { it.subject.name.lowercase() }
        )
        SubjectSortOption.NAME -> list.sortedBy { it.subject.name.lowercase() }
        SubjectSortOption.LEAST_DONE -> list.sortedWith(
            compareBy<SubjectWithStats> { it.completionFraction }
                .thenBy { it.revisedFraction }
                .thenBy { it.subject.name.lowercase() }
        )
        SubjectSortOption.MOST_DONE -> list.sortedWith(
            compareByDescending<SubjectWithStats> { it.completionFraction }
                .thenByDescending { it.revisedFraction }
                .thenBy { it.subject.name.lowercase() }
        )
    }

    private fun sortLectures(
        list: List<LectureItem>,
        option: LectureSortOption
    ): List<LectureItem> = when (option) {
        LectureSortOption.SUBJECT -> list.sortedWith(
            compareBy<LectureItem> { it.subjectName.lowercase() }
                .thenBy { it.lecture.week }
                .thenBy { dayRank(it.lecture.day) }
                .thenBy { it.lecture.name.lowercase() }
        )
        LectureSortOption.WEEK -> list.sortedWith(
            compareBy<LectureItem> { it.lecture.week }
                .thenBy { dayRank(it.lecture.day) }
                .thenBy { it.subjectName.lowercase() }
                .thenBy { it.lecture.name.lowercase() }
        )
        LectureSortOption.NAME -> list.sortedWith(
            compareBy<LectureItem> { it.lecture.name.lowercase() }
                .thenBy { it.subjectName.lowercase() }
        )
        LectureSortOption.LEAST_DONE -> list.sortedWith(
            compareBy<LectureItem> { it.lecture.studyStatus.sortRank }
                .thenBy { it.lecture.week }
                .thenBy { dayRank(it.lecture.day) }
                .thenBy { it.lecture.name.lowercase() }
        )
    }

    private fun dayRank(day: String): Int {
        val clean = day.trim().lowercase()
        if (clean.isEmpty()) return 99
        return when {
            clean.startsWith("sat") -> 0
            clean.startsWith("sun") -> 1
            clean.startsWith("mon") -> 2
            clean.startsWith("tue") -> 3
            clean.startsWith("wed") -> 4
            clean.startsWith("thu") -> 5
            clean.startsWith("fri") -> 6
            else -> Regex("\\d+").find(clean)?.value?.toIntOrNull()?.let { 10 + it } ?: 50
        }
    }

    private fun computeTodaysFocus(
        allLectures: List<LectureItem>,
        subjects: List<SubjectWithStats>
    ): List<FocusSuggestion> {
        if (allLectures.isEmpty()) return emptyList()
        val subjectCompletion = subjects.associate { it.subject.id to it.completionFraction }
        val result = mutableListOf<FocusSuggestion>()
        val usedIds = HashSet<Long>()

        fun addFrom(candidates: List<LectureItem>, reason: FocusReason) {
            for (item in candidates) {
                if (result.size >= 3) break
                if (usedIds.add(item.lecture.id)) {
                    result.add(FocusSuggestion(item = item, reason = reason))
                }
            }
        }

        // 1. Flagged & not yet revised (highest priority weak / high-yield topics)
        val flaggedPriority = allLectures
            .filter { it.lecture.isFlagged && it.lecture.studyStatus != StudyStatus.REVISED }
            .sortedWith(
                compareBy<LectureItem> { it.lecture.studyStatus.sortRank }
                    .thenBy { it.lecture.week }
                    .thenBy { dayRank(it.lecture.day) }
                    .thenBy { subjectCompletion[it.lecture.subjectId] ?: 1f }
                    .thenBy { it.lecture.name.lowercase() }
            )
        addFrom(flaggedPriority, FocusReason.FLAGGED)

        // 2. Unstudied lectures — earliest week first, favoring least-completed subjects
        val unstudiedPriority = allLectures
            .filter { it.lecture.studyStatus == StudyStatus.NOT_STUDIED }
            .sortedWith(
                compareBy<LectureItem> { it.lecture.week }
                    .thenBy { subjectCompletion[it.lecture.subjectId] ?: 1f }
                    .thenBy { dayRank(it.lecture.day) }
                    .thenBy { it.lecture.name.lowercase() }
            )
        addFrom(unstudiedPriority, FocusReason.NEXT_UP)

        // 3. Studied lectures ready for revision — oldest updated first (spaced review)
        val revisionPriority = allLectures
            .filter { it.lecture.studyStatus == StudyStatus.STUDIED }
            .sortedWith(
                compareBy<LectureItem> { it.lecture.updatedAt }
                    .thenBy { it.lecture.week }
                    .thenBy { dayRank(it.lecture.day) }
                    .thenBy { it.lecture.name.lowercase() }
            )
        addFrom(revisionPriority, FocusReason.READY_TO_REVISE)

        // 4. If all lectures are revised, surface flagged topics for quick pre-exam review
        if (result.isEmpty()) {
            val flaggedRevised = allLectures
                .filter { it.lecture.isFlagged }
                .sortedWith(
                    compareBy<LectureItem> { it.lecture.week }
                        .thenBy { dayRank(it.lecture.day) }
                        .thenBy { it.lecture.name.lowercase() }
                )
            addFrom(flaggedRevised, FocusReason.FLAGGED)
        }

        return result
    }

    private data class WidgetRefreshKey(
        val total: Int,
        val studied: Int,
        val revised: Int,
        val flagged: Int,
        val examTitle: String,
        val examDateMillis: Long?,
        val language: AppLanguage
    )

    private data class BaseDataBundle(
        val subjects: List<SubjectEntity>,
        val lectures: List<LectureEntity>,
        val materials: List<StudyMaterialEntity>,
        val subjectSort: SubjectSortOption,
        val lectureSort: LectureSortOption
    )

    private data class FilterBundle(
        val homeSubjectId: Long?,
        val matSubjectId: Long?,
        val matType: MaterialType?,
        val isImporting: Boolean,
        val importSummary: ImportSummary?
    )

    private data class PrefsBundle(
        val examCountdown: ExamCountdownState,
        val themeMode: ThemeMode,
        val appLanguage: AppLanguage,
        val driveSyncConfig: DriveSyncConfig,
        val isSyncingDrive: Boolean
    )
}
