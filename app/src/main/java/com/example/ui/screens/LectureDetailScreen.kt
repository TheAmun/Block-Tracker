package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.LectureEntity
import com.example.data.model.LectureItem
import com.example.data.model.MaterialItem
import com.example.data.model.PomodoroPhase
import com.example.data.model.PomodoroUiState
import com.example.data.model.SessionType
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.StudyStatus
import com.example.ui.components.MaterialCard
import com.example.ui.components.PomodoroTimerCard
import com.example.ui.components.StatusSelector
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LectureDetailScreen(
    lectureItem: LectureItem,
    materials: List<MaterialItem>,
    allLectures: List<LectureItem>,
    pomodoroState: PomodoroUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onStatusChange: (StudyStatus) -> Unit,
    onToggleFlag: (Boolean) -> Unit,
    onSaveNotes: (String) -> Unit,
    onEditLecture: (LectureEntity) -> Unit,
    onDeleteLecture: (LectureEntity) -> Unit,
    onAddMaterialClick: () -> Unit,
    onOpenMaterial: (MaterialItem) -> Unit,
    onDeleteMaterial: (StudyMaterialEntity) -> Unit,
    onTogglePomodoro: () -> Unit,
    onResetPomodoro: () -> Unit,
    onSelectPomodoroPhase: (PomodoroPhase) -> Unit,
    onSelectPomodoroMinutes: (Int) -> Unit,
    onSelectPomodoroLecture: (Long?) -> Unit,
    onPomodoroNoteChange: (String) -> Unit,
    onFinishAndLogPomodoroEarly: (Pair<Long, String>?) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val lecture = lectureItem.lecture
    val subjectColor = blockColors.subjectColor(lectureItem.subjectColorIndex)

    var notesText by remember(lecture.id) { mutableStateOf(lecture.notes) }
    var lastSavedNotes by remember(lecture.id) { mutableStateOf(lecture.notes) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Keep synced when database notes update (e.g. Pomodoro session logged directly to notes)
    LaunchedEffect(lecture.notes) {
        if (lecture.notes != lastSavedNotes) {
            if (notesText == lastSavedNotes) {
                notesText = lecture.notes
            } else if (lecture.notes.startsWith(notesText.trimEnd())) {
                notesText = lecture.notes
            }
            lastSavedNotes = lecture.notes
        }
    }

    // Debounced auto-save for notes
    LaunchedEffect(notesText) {
        if (notesText != lastSavedNotes) {
            delay(450)
            onSaveNotes(notesText)
            lastSavedNotes = notesText
        }
    }

    // Ensure pending edits save immediately when leaving screen
    DisposableEffect(lecture.id) {
        onDispose {
            if (notesText != lastSavedNotes) {
                onSaveNotes(notesText)
            }
        }
    }

    val handleBack = {
        if (notesText != lastSavedNotes) {
            onSaveNotes(notesText)
            lastSavedNotes = notesText
        }
        onBack()
    }

    BackHandler(onBack = handleBack)

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.deleteLectureTitle) },
            text = {
                Text(strings.deleteLectureBody(lecture.name, lectureItem.subjectName))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteLecture(lecture)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.actionDelete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(strings.actionCancel) }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = lectureItem.subjectName,
                        style = MaterialTheme.typography.titleMedium,
                        color = subjectColor,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.actionBack
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onToggleFlag(!lecture.isFlagged) },
                        modifier = Modifier.testTag("detail_flag_lecture_button")
                    ) {
                        Icon(
                            imageVector = if (lecture.isFlagged) Icons.Rounded.Flag else Icons.Outlined.Flag,
                            contentDescription = if (lecture.isFlagged) {
                                strings.unflagLectureCd
                            } else {
                                strings.flagLectureCd
                            },
                            tint = if (lecture.isFlagged) {
                                blockColors.textAccent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(
                        onClick = { onEditLecture(lecture) },
                        modifier = Modifier.testTag("edit_lecture_button")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = strings.editLectureCd)
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_lecture_button")
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = strings.deleteLectureCd)
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("lecture_detail_search_button")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = strings.actionSearch)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header & Status Card
            item(key = "lecture_header_card") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, blockColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(subjectColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(subjectColor)
                                )
                                Text(
                                    text = lectureItem.subjectName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subjectColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            val schedule = buildString {
                                append(strings.weekFull(lecture.week))
                                if (lecture.day.isNotBlank()) append(" · ${lecture.day}")
                            }
                            Text(
                                text = schedule,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (lecture.sessionType == SessionType.LAB) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Science,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = strings.typeLab,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (lecture.isFlagged) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(blockColors.textAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Flag,
                                        contentDescription = null,
                                        tint = blockColors.textAccent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = strings.flaggedBadgeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = blockColors.textAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = lecture.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        StatusSelector(
                            currentStatus = lecture.studyStatus,
                            onStatusSelected = onStatusChange,
                            lectureTagPrefix = "detail_status"
                        )
                    }
                }
            }

            // Integrated Pomodoro Study Timer bound to this lecture
            item(key = "lecture_pomodoro_timer") {
                PomodoroTimerCard(
                    state = pomodoroState,
                    allLectures = allLectures,
                    lockedLecture = lectureItem,
                    collapsible = true,
                    initiallyExpanded = pomodoroState.isRunning || pomodoroState.hasStarted,
                    onToggleStartPause = {
                        if (notesText != lastSavedNotes) {
                            onSaveNotes(notesText)
                            lastSavedNotes = notesText
                        }
                        if (!pomodoroState.isRunning && !pomodoroState.hasStarted) {
                            onSelectPomodoroLecture(lecture.id)
                        }
                        onTogglePomodoro()
                    },
                    onReset = onResetPomodoro,
                    onSelectPhase = onSelectPomodoroPhase,
                    onSelectFocusMinutes = onSelectPomodoroMinutes,
                    onSelectTargetLecture = onSelectPomodoroLecture,
                    onSessionNoteChange = onPomodoroNoteChange,
                    onFinishAndLogEarly = {
                        val pending = if (notesText != lastSavedNotes) {
                            lastSavedNotes = notesText
                            lecture.id to notesText
                        } else null
                        onFinishAndLogPomodoroEarly(pending)
                    }
                )
            }

            // Notes Section
            item(key = "notes_card") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, blockColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.notesTitle,
                                style = MaterialTheme.typography.titleMedium
                            )
                            val isSaved = notesText == lastSavedNotes
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isSaved && notesText.isNotBlank()) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = blockColors.revised,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = if (isSaved) strings.savedOffline else strings.savingEllipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = notesText,
                            onValueChange = { notesText = it },
                            placeholder = {
                                Text(strings.notesPlaceholder)
                            },
                            minLines = 5,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                                unfocusedBorderColor = blockColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lecture_notes_input")
                        )
                    }
                }
            }

            // Study Materials Header
            item(key = "materials_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.studyMaterialsHeader(materials.size),
                        style = MaterialTheme.typography.titleMedium
                    )
                    FilledTonalButton(
                        onClick = onAddMaterialClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("lecture_add_material_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.addMaterial)
                    }
                }
            }

            if (materials.isEmpty()) {
                item(key = "empty_lecture_materials") {
                    Surface(
                        onClick = onAddMaterialClick,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, blockColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = strings.noMaterialsAttachedTitle,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.noMaterialsAttachedSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(materials, key = { it.material.id }) { matItem ->
                    MaterialCard(
                        item = matItem,
                        onClick = { onOpenMaterial(matItem) },
                        onDeleteClick = { onDeleteMaterial(matItem.material) },
                        showContextBadges = false,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}
