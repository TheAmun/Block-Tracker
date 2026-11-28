package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.LectureItem
import com.example.data.model.LectureSortOption
import com.example.data.model.StudyStatus
import com.example.data.model.SubjectEntity
import com.example.data.model.SubjectWithStats
import com.example.ui.components.LectureCard
import com.example.ui.components.LectureMassActionBar
import com.example.ui.components.MoveLecturesToSubjectDialog
import com.example.ui.components.SegmentedProgressBar
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectDetailScreen(
    subjectStats: SubjectWithStats,
    allSubjects: List<SubjectEntity>,
    lectures: List<LectureItem>,
    sortOption: LectureSortOption,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onRenameSubject: (SubjectEntity) -> Unit,
    onSelectSort: (LectureSortOption) -> Unit,
    onAddLecture: () -> Unit,
    onLectureClick: (Long) -> Unit,
    onStatusChange: (Long, StudyStatus) -> Unit,
    onToggleFlag: (Long, Boolean) -> Unit,
    onBulkStatusChange: (Set<Long>, StudyStatus) -> Unit,
    onBulkMoveLectures: (Set<Long>, Long) -> Unit,
    onBulkDeleteLectures: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val accent = blockColors.subjectColor(subjectStats.subject.colorIndex)
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var flaggedOnly by remember { mutableStateOf(false) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }

    val flaggedCount = remember(lectures) { lectures.count { it.lecture.isFlagged } }
    val displayedLectures = remember(lectures, flaggedOnly) {
        if (flaggedOnly) lectures.filter { it.lecture.isFlagged } else lectures
    }

    val validIds = remember(displayedLectures) { displayedLectures.map { it.lecture.id }.toSet() }
    val activeSelectedIds = remember(selectedIds, validIds) { selectedIds.intersect(validIds) }
    val allSelected = validIds.isNotEmpty() && activeSelectedIds.size == validIds.size

    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler {
        if (selectionMode) exitSelection() else onBack()
    }

    if (showBulkDeleteConfirm && activeSelectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(strings.deleteLecturesQuestion(activeSelectedIds.size))
            },
            text = { Text(strings.attachedMaterialsRemainIn(subjectStats.subject.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onBulkDeleteLectures(activeSelectedIds)
                        showBulkDeleteConfirm = false
                        exitSelection()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.actionDelete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text(strings.actionCancel) }
            }
        )
    }

    if (showMoveDialog && activeSelectedIds.isNotEmpty()) {
        MoveLecturesToSubjectDialog(
            selectedCount = activeSelectedIds.size,
            subjects = allSubjects.filter { it.id != subjectStats.subject.id },
            onDismiss = { showMoveDialog = false },
            onSelectSubject = { targetId ->
                onBulkMoveLectures(activeSelectedIds, targetId)
                showMoveDialog = false
                exitSelection()
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = strings.selectedCount(activeSelectedIds.size),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = exitSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.cancelSelectionCd)
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { selectedIds = if (allSelected) emptySet() else validIds }
                        ) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (allSelected) strings.actionNone else strings.actionAll)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            } else {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = subjectStats.subject.name,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings.actionBack
                            )
                        }
                    },
                    actions = {
                        if (lectures.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    selectionMode = true
                                    selectedIds = emptySet()
                                }
                            ) {
                                Icon(Icons.Outlined.Checklist, contentDescription = strings.selectLecturesCd)
                            }
                        }
                        IconButton(onClick = { onRenameSubject(subjectStats.subject) }) {
                            Icon(Icons.Outlined.Edit, contentDescription = strings.renameSubject)
                        }
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier.testTag("subject_detail_search_button")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = strings.actionSearch)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = onAddLecture,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("subject_detail_add_lecture_fab")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = strings.addLecture)
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = if (selectionMode) 156.dp else 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "subject_progress_header") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, blockColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.subjectProgressTitle,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${subjectStats.completedCount}/${subjectStats.totalLectures}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            SegmentedProgressBar(
                                completedFraction = subjectStats.completionFraction,
                                revisedFraction = subjectStats.revisedFraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(9.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.statusCountRow(StudyStatus.NOT_STUDIED, subjectStats.notStudiedCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = blockColors.notStudied
                                )
                                Text(
                                    text = strings.statusCountRow(StudyStatus.STUDIED, subjectStats.studiedCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = blockColors.studied,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = strings.statusCountRow(StudyStatus.REVISED, subjectStats.revisedCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = blockColors.revised,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                item(key = "sort_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = strings.lecturesCount(displayedLectures.size),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (flaggedCount > 0 || flaggedOnly) {
                                FilterChip(
                                    selected = flaggedOnly,
                                    onClick = { flaggedOnly = !flaggedOnly },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (flaggedOnly) Icons.Rounded.Flag else Icons.Outlined.Flag,
                                            contentDescription = null,
                                            tint = if (flaggedOnly) blockColors.textAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = strings.flaggedChipCount(flaggedCount),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (flaggedOnly) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = blockColors.textAccent.copy(alpha = 0.16f),
                                        selectedLabelColor = blockColors.textAccent
                                    ),
                                    modifier = Modifier.testTag("subject_flagged_filter_chip")
                                )
                            }
                        }
                        Box {
                            Surface(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, blockColors.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Sort,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = strings.lectureSortLabel(sortOption),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                LectureSortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(strings.sortByLabel(opt)) },
                                        trailingIcon = {
                                            if (opt == sortOption) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            onSelectSort(opt)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (displayedLectures.isEmpty()) {
                    item(key = "empty_subject_lectures") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, blockColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (flaggedOnly) {
                                        strings.noFlaggedLecturesInSubject
                                    } else {
                                        strings.noLecturesInSubjectName(subjectStats.subject.name)
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                if (flaggedOnly) {
                                    OutlinedButton(
                                        onClick = { flaggedOnly = false },
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text(strings.actionShowAll)
                                    }
                                } else {
                                    Button(onClick = onAddLecture, shape = RoundedCornerShape(14.dp)) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.addLecture)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(displayedLectures, key = { it.lecture.id }) { item ->
                        val isSelected = item.lecture.id in activeSelectedIds
                        LectureCard(
                            item = item,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) {
                                        activeSelectedIds - item.lecture.id
                                    } else {
                                        activeSelectedIds + item.lecture.id
                                    }
                                } else {
                                    onLectureClick(item.lecture.id)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(item.lecture.id)
                                }
                            },
                            onStatusChange = { status -> onStatusChange(item.lecture.id, status) },
                            onToggleFlag = { onToggleFlag(item.lecture.id, !item.lecture.isFlagged) },
                            showSubjectBadge = false,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = selectionMode && activeSelectedIds.isNotEmpty(),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                LectureMassActionBar(
                    selectedCount = activeSelectedIds.size,
                    canMoveToSubject = allSubjects.size > 1,
                    onSetStatus = { status ->
                        onBulkStatusChange(activeSelectedIds, status)
                        exitSelection()
                    },
                    onMoveClick = { showMoveDialog = true },
                    onDeleteClick = { showBulkDeleteConfirm = true }
                )
            }
        }
    }
}
