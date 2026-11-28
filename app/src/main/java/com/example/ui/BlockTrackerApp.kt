package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LectureEntity
import com.example.data.model.MainTab
import com.example.data.model.MaterialItem
import com.example.data.model.MaterialType
import com.example.data.model.SubjectEntity
import com.example.ui.components.AddEditLectureSheet
import com.example.ui.components.AddEditSubjectDialog
import com.example.ui.components.AddMaterialSheet
import com.example.ui.components.DriveSyncConfigSheet
import com.example.ui.components.ExamCountdownDialog
import com.example.ui.components.ImportFormatGuideDialog
import com.example.ui.components.ImportResultDialog
import com.example.ui.components.InAppImageViewerDialog
import com.example.ui.components.InAppPdfViewerDialog
import com.example.ui.components.TextMaterialViewerDialog
import com.example.ui.screens.GlobalSearchScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LectureDetailScreen
import com.example.ui.screens.MaterialLibraryScreen
import com.example.ui.screens.ProgressDashboardScreen
import com.example.ui.screens.SubjectDetailScreen
import com.example.ui.screens.SubjectsScreen
import com.example.ui.theme.LocalAppStrings
import com.example.ui.viewmodel.BlockTrackerViewModel

@Composable
fun BlockTrackerApp(viewModel: BlockTrackerViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pomodoroState by viewModel.pomodoroState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Navigation state
    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var openSubjectId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openLectureId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }

    // Sheet & Dialog states
    var showAddLectureSheet by remember { mutableStateOf(false) }
    var preselectedSubjectForLecture by remember { mutableStateOf<Long?>(null) }
    var editingLecture by remember { mutableStateOf<LectureEntity?>(null) }

    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }

    var showAddMaterialSheet by remember { mutableStateOf(false) }
    var materialSheetLockedSubjectId by remember { mutableStateOf<Long?>(null) }
    var materialSheetLockedLectureId by remember { mutableStateOf<Long?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.maybeAutoSyncFromDrive()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showExamDialog by remember { mutableStateOf(false) }
    var showImportGuideDialog by remember { mutableStateOf(false) }
    var showDriveSyncSheet by remember { mutableStateOf(false) }

    // Active material viewer state
    var viewingMaterial by remember { mutableStateOf<MaterialItem?>(null) }

    // Excel (.xlsx, .xls), OpenDocument (.ods), and CSV SAF document picker
    val spreadsheetPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importSpreadsheet(uri)
        }
    }

    val launchExcelPicker = {
        spreadsheetPickerLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "application/vnd.oasis.opendocument.spreadsheet",
                "text/csv",
                "text/comma-separated-values",
                "application/csv",
                "text/plain",
                "*/*"
            )
        )
    }

    val openMaterialItem: (MaterialItem) -> Unit = { matItem ->
        when (matItem.material.materialType) {
            MaterialType.LINK -> viewModel.openExternalLink(matItem.material.content)
            MaterialType.PDF, MaterialType.IMAGE, MaterialType.TEXT -> viewingMaterial = matItem
        }
    }

    // Active Material Viewers
    viewingMaterial?.let { activeItem ->
        val latest = uiState.allMaterials.firstOrNull { it.material.id == activeItem.material.id } ?: activeItem
        when (latest.material.materialType) {
            MaterialType.PDF -> InAppPdfViewerDialog(
                item = latest,
                onDismiss = { viewingMaterial = null },
                onOpenExternally = { path -> viewModel.openExternalPdf(path) }
            )
            MaterialType.IMAGE -> InAppImageViewerDialog(
                item = latest,
                onDismiss = { viewingMaterial = null }
            )
            MaterialType.TEXT -> TextMaterialViewerDialog(
                item = latest,
                onDismiss = { viewingMaterial = null },
                onSaveEdit = { newTitle, newBody ->
                    viewModel.updateTextMaterial(latest.material, newTitle, newBody)
                }
            )
            MaterialType.LINK -> viewingMaterial = null
        }
    }

    // Dialogs & Bottom Sheets
    if (showAddLectureSheet || editingLecture != null) {
        AddEditLectureSheet(
            subjects = uiState.subjectsWithStats.map { it.subject },
            existingLectures = uiState.allLectures,
            editingLecture = editingLecture,
            preselectedSubjectId = preselectedSubjectForLecture,
            onDismiss = {
                showAddLectureSheet = false
                editingLecture = null
                preselectedSubjectForLecture = null
            },
            onSave = { subjectId, newSubjName, name, week, day, type, status ->
                val target = editingLecture
                if (target == null) {
                    viewModel.addLecture(subjectId, newSubjName, name, week, day, type, status)
                } else {
                    viewModel.updateLecture(target, subjectId, newSubjName, name, week, day, type, status)
                }
                showAddLectureSheet = false
                editingLecture = null
                preselectedSubjectForLecture = null
            }
        )
    }

    if (showAddSubjectDialog || editingSubject != null) {
        AddEditSubjectDialog(
            existingSubjects = uiState.subjectsWithStats.map { it.subject },
            editingSubject = editingSubject,
            defaultColorIndex = uiState.subjectsWithStats.size % 8,
            onDismiss = {
                showAddSubjectDialog = false
                editingSubject = null
            },
            onConfirm = { name, colorIndex ->
                val target = editingSubject
                if (target == null) {
                    viewModel.addSubject(name, colorIndex)
                } else {
                    viewModel.renameSubject(target, name, colorIndex)
                }
                showAddSubjectDialog = false
                editingSubject = null
            }
        )
    }

    if (showAddMaterialSheet) {
        AddMaterialSheet(
            subjects = uiState.subjectsWithStats.map { it.subject },
            allLectures = uiState.allLectures,
            lockedSubjectId = materialSheetLockedSubjectId,
            lockedLectureId = materialSheetLockedLectureId,
            onDismiss = {
                showAddMaterialSheet = false
                materialSheetLockedSubjectId = null
                materialSheetLockedLectureId = null
            },
            onAddPdf = { subjId, lecId, title, uri ->
                viewModel.addPdfMaterial(subjId, lecId, title, uri)
                showAddMaterialSheet = false
            },
            onAddImage = { subjId, lecId, title, uri ->
                viewModel.addImageMaterial(subjId, lecId, title, uri)
                showAddMaterialSheet = false
            },
            onAddLink = { subjId, lecId, title, url ->
                viewModel.addLinkMaterial(subjId, lecId, title, url)
                showAddMaterialSheet = false
            },
            onAddText = { subjId, lecId, title, body ->
                viewModel.addTextMaterial(subjId, lecId, title, body)
                showAddMaterialSheet = false
            }
        )
    }

    if (showExamDialog) {
        ExamCountdownDialog(
            current = uiState.examCountdown,
            onDismiss = { showExamDialog = false },
            onSave = { title, millis -> viewModel.setExamCountdown(title, millis) },
            onClearDate = { viewModel.clearExamDate() }
        )
    }

    uiState.importSummary?.let { summary ->
        ImportResultDialog(
            summary = summary,
            onDismiss = { viewModel.dismissImportSummary() }
        )
    }

    if (showImportGuideDialog) {
        ImportFormatGuideDialog(
            onDismiss = { showImportGuideDialog = false },
            onPickFile = launchExcelPicker
        )
    }

    if (showDriveSyncSheet) {
        DriveSyncConfigSheet(
            currentConfig = uiState.driveSyncConfig,
            isSyncing = uiState.isSyncingDrive,
            onDismiss = { showDriveSyncSheet = false },
            onSaveAndSync = { url, label, autoEnabled, intervalHours ->
                showDriveSyncSheet = false
                viewModel.saveAndSyncDriveSheet(
                    sheetUrl = url,
                    label = label,
                    autoSyncEnabled = autoEnabled,
                    intervalHours = intervalHours
                )
            },
            onDisconnect = {
                showDriveSyncSheet = false
                viewModel.disconnectDriveSync()
            }
        )
    }

    // Full-screen Global Search overlay
    if (isSearchOpen) {
        GlobalSearchScreen(
            query = searchQuery,
            results = searchResults,
            onQueryChange = viewModel::updateSearchQuery,
            onClearQuery = viewModel::clearSearchQuery,
            onClose = {
                isSearchOpen = false
                viewModel.clearSearchQuery()
            },
            onSelectSubject = { subjectId ->
                isSearchOpen = false
                viewModel.clearSearchQuery()
                openLectureId = null
                openSubjectId = subjectId
            },
            onSelectLecture = { lectureId ->
                isSearchOpen = false
                viewModel.clearSearchQuery()
                openLectureId = lectureId
            },
            onSelectMaterial = { matItem ->
                openMaterialItem(matItem)
            }
        )
        return
    }

    // Detail screens (Lecture Detail takes priority over Subject Detail)
    val activeLecture = openLectureId?.let { id ->
        uiState.allLectures.firstOrNull { it.lecture.id == id }
    }
    if (activeLecture != null) {
        LaunchedEffect(activeLecture.lecture.id) {
            viewModel.bindPomodoroLectureIfIdle(activeLecture.lecture.id)
        }
        val attachedMaterials = remember(uiState.allMaterials, activeLecture.lecture.id) {
            uiState.allMaterials.filter { it.material.lectureId == activeLecture.lecture.id }
        }
        LectureDetailScreen(
            lectureItem = activeLecture,
            materials = attachedMaterials,
            allLectures = uiState.allLectures,
            pomodoroState = pomodoroState,
            snackbarHostState = snackbarHostState,
            onBack = { openLectureId = null },
            onOpenSearch = { isSearchOpen = true },
            onStatusChange = { status -> viewModel.setLectureStatus(activeLecture.lecture.id, status) },
            onToggleFlag = { flagged -> viewModel.setLectureFlagged(activeLecture.lecture.id, flagged) },
            onSaveNotes = { notes -> viewModel.updateLectureNotes(activeLecture.lecture.id, notes) },
            onEditLecture = { lec -> editingLecture = lec },
            onDeleteLecture = { lec -> viewModel.deleteLecture(lec) },
            onAddMaterialClick = {
                materialSheetLockedSubjectId = activeLecture.lecture.subjectId
                materialSheetLockedLectureId = activeLecture.lecture.id
                showAddMaterialSheet = true
            },
            onOpenMaterial = openMaterialItem,
            onDeleteMaterial = { mat -> viewModel.deleteMaterial(mat) },
            onTogglePomodoro = viewModel::togglePomodoroStartPause,
            onResetPomodoro = viewModel::resetPomodoro,
            onSelectPomodoroPhase = viewModel::setPomodoroPhase,
            onSelectPomodoroMinutes = viewModel::setPomodoroFocusMinutes,
            onSelectPomodoroLecture = viewModel::selectPomodoroLecture,
            onPomodoroNoteChange = viewModel::updatePomodoroSessionNote,
            onFinishAndLogPomodoroEarly = { pending -> viewModel.finishAndLogPomodoroEarly(pending) }
        )
        return
    }

    val activeSubject = openSubjectId?.let { id ->
        uiState.subjectsWithStats.firstOrNull { it.subject.id == id }
    }
    if (activeSubject != null) {
        val subjectLectures = remember(uiState.allLectures, activeSubject.subject.id) {
            uiState.allLectures.filter { it.lecture.subjectId == activeSubject.subject.id }
        }
        SubjectDetailScreen(
            subjectStats = activeSubject,
            allSubjects = uiState.subjectsWithStats.map { it.subject },
            lectures = subjectLectures,
            sortOption = uiState.lectureSortOption,
            onBack = { openSubjectId = null },
            onOpenSearch = { isSearchOpen = true },
            onRenameSubject = { subj -> editingSubject = subj },
            onSelectSort = viewModel::setLectureSort,
            onAddLecture = {
                preselectedSubjectForLecture = activeSubject.subject.id
                showAddLectureSheet = true
            },
            onLectureClick = { id -> openLectureId = id },
            onStatusChange = viewModel::setLectureStatus,
            onToggleFlag = viewModel::setLectureFlagged,
            onBulkStatusChange = viewModel::setLecturesStatusByIds,
            onBulkMoveLectures = viewModel::moveLecturesToSubject,
            onBulkDeleteLectures = viewModel::deleteLecturesByIds
        )
        return
    }

    // Adaptive Main Shell (Bottom NavigationBar on phones, NavigationRail on tablets/landscape)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Box(
                modifier = contentModifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tab_transition",
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                ) { tab ->
                    when (tab) {
                        MainTab.HOME -> HomeScreen(
                            uiState = uiState,
                            pomodoroState = pomodoroState,
                            onOpenSearch = { isSearchOpen = true },
                            onOpenProgressDashboard = { currentTab = MainTab.PROGRESS },
                            onCycleTheme = viewModel::cycleThemeMode,
                            onToggleLanguage = viewModel::toggleAppLanguage,
                            onEditExamDate = { showExamDialog = true },
                            onImportExcelClick = launchExcelPicker,
                            onShowImportGuide = { showImportGuideDialog = true },
                            onOpenDriveSync = { showDriveSyncSheet = true },
                            onSyncDriveNow = viewModel::syncDriveNow,
                            onAddLectureClick = {
                                preselectedSubjectForLecture = null
                                showAddLectureSheet = true
                            },
                            onLectureClick = { id -> openLectureId = id },
                            onTogglePomodoro = viewModel::togglePomodoroStartPause,
                            onResetPomodoro = viewModel::resetPomodoro,
                            onSelectPomodoroPhase = viewModel::setPomodoroPhase,
                            onSelectPomodoroMinutes = viewModel::setPomodoroFocusMinutes,
                            onSelectPomodoroLecture = viewModel::selectPomodoroLecture,
                            onPomodoroNoteChange = viewModel::updatePomodoroSessionNote,
                            onFinishAndLogPomodoroEarly = { viewModel.finishAndLogPomodoroEarly() }
                        )

                        MainTab.SUBJECTS -> SubjectsScreen(
                            subjects = uiState.subjectsWithStats,
                            sortOption = uiState.subjectSortOption,
                            onOpenSearch = { isSearchOpen = true },
                            onSelectSort = viewModel::setSubjectSort,
                            onAddSubjectClick = { showAddSubjectDialog = true },
                            onSubjectClick = { id -> openSubjectId = id },
                            onRenameSubject = { subj -> editingSubject = subj },
                            onDeleteSubject = viewModel::deleteSubject,
                            onDeleteSubjectsByIds = viewModel::deleteSubjectsByIds,
                            onMoveSubject = viewModel::moveSubject
                        )

                        MainTab.PROGRESS -> ProgressDashboardScreen(
                            uiState = uiState,
                            onOpenSearch = { isSearchOpen = true },
                            onEditExamDate = { showExamDialog = true },
                            onSubjectClick = { id -> openSubjectId = id }
                        )

                        MainTab.MATERIAL -> MaterialLibraryScreen(
                            subjects = uiState.subjectsWithStats,
                            allMaterialsCount = uiState.allMaterials.size,
                            filteredMaterials = uiState.filteredMaterials,
                            selectedSubjectId = uiState.selectedMaterialSubjectId,
                            selectedType = uiState.selectedMaterialType,
                            onOpenSearch = { isSearchOpen = true },
                            onSelectSubject = viewModel::selectMaterialSubjectFilter,
                            onSelectType = viewModel::selectMaterialTypeFilter,
                            onAddMaterialClick = {
                                materialSheetLockedSubjectId = null
                                materialSheetLockedLectureId = null
                                showAddMaterialSheet = true
                            },
                            onOpenMaterial = openMaterialItem,
                            onDeleteMaterial = viewModel::deleteMaterial,
                            onDeleteMaterialsByIds = viewModel::deleteMaterialsByIds
                        )
                    }
                }
            }
        }

        val currentFab: @Composable () -> Unit = {
            when (currentTab) {
                MainTab.HOME -> {
                    FloatingActionButton(
                        onClick = {
                            preselectedSubjectForLecture = null
                            showAddLectureSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("fab_add_lecture")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = strings.addLecture)
                    }
                }
                MainTab.SUBJECTS -> {
                    FloatingActionButton(
                        onClick = { showAddSubjectDialog = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("fab_add_subject")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = strings.addSubject)
                    }
                }
                MainTab.PROGRESS -> Unit
                MainTab.MATERIAL -> {
                    FloatingActionButton(
                        onClick = {
                            materialSheetLockedSubjectId = null
                            materialSheetLockedLectureId = null
                            showAddMaterialSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("fab_add_material")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = strings.addMaterial)
                    }
                }
            }
        }

        if (useNavRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(modifier = Modifier.weight(0.2f))
                    MainTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        val icon = tabIcon(tab, selected)
                        val label = strings.tabLabel(tab)
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = currentFab,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { innerPadding ->
                    mainContent(Modifier.padding(innerPadding))
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = currentFab,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val icon = tabIcon(tab, selected)
                            val label = strings.tabLabel(tab)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                mainContent(Modifier.padding(innerPadding))
            }
        }
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    MainTab.SUBJECTS -> if (selected) Icons.Rounded.School else Icons.Outlined.School
    MainTab.PROGRESS -> if (selected) Icons.Rounded.Insights else Icons.Outlined.Insights
    MainTab.MATERIAL -> if (selected) Icons.Rounded.FolderCopy else Icons.Outlined.FolderCopy
}
