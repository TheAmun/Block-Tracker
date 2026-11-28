package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SubjectEntity
import com.example.data.model.SubjectSortOption
import com.example.data.model.SubjectWithStats
import com.example.ui.components.SegmentedProgressBar
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectsScreen(
    subjects: List<SubjectWithStats>,
    sortOption: SubjectSortOption,
    onOpenSearch: () -> Unit,
    onSelectSort: (SubjectSortOption) -> Unit,
    onAddSubjectClick: () -> Unit,
    onSubjectClick: (Long) -> Unit,
    onRenameSubject: (SubjectEntity) -> Unit,
    onDeleteSubject: (SubjectEntity) -> Unit,
    onDeleteSubjectsByIds: (Set<Long>) -> Unit,
    onMoveSubject: (SubjectEntity, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var subjectPendingDelete by remember { mutableStateOf<SubjectEntity?>(null) }

    // Mass selection state
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    val validIds = remember(subjects) { subjects.map { it.subject.id }.toSet() }
    val activeSelectedIds = remember(selectedIds, validIds) { selectedIds.intersect(validIds) }
    val allSelected = subjects.isNotEmpty() && activeSelectedIds.size == subjects.size

    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    subjectPendingDelete?.let { subj ->
        AlertDialog(
            onDismissRequest = { subjectPendingDelete = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text(strings.deleteSubjectTitle(subj.name)) },
            text = {
                Text(strings.deleteSubjectBody(subj.name))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubject(subj)
                        subjectPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.actionDelete)
                }
            },
            dismissButton = {
                TextButton(onClick = { subjectPendingDelete = null }) { Text(strings.actionCancel) }
            }
        )
    }

    if (showBulkDeleteConfirm && activeSelectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(strings.deleteSubjectsQuestion(activeSelectedIds.size))
            },
            text = {
                Text(strings.deleteSubjectsWarning)
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubjectsByIds(activeSelectedIds)
                        showBulkDeleteConfirm = false
                        exitSelection()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(strings.actionDeleteAll)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text(strings.actionCancel) }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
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
                        IconButton(
                            onClick = exitSelection,
                            modifier = Modifier.testTag("subjects_exit_select_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.cancelSelectionCd)
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                selectedIds = if (allSelected) emptySet() else validIds
                            },
                            modifier = Modifier.testTag("subjects_select_all_btn")
                        ) {
                            Icon(
                                Icons.Rounded.SelectAll,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (allSelected) strings.actionNone else strings.actionAll)
                        }
                        IconButton(
                            onClick = { showBulkDeleteConfirm = true },
                            enabled = activeSelectedIds.isNotEmpty(),
                            modifier = Modifier.testTag("subjects_bulk_delete_top_btn")
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = strings.deleteSelectedSubjectsCd,
                                tint = if (activeSelectedIds.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = strings.navSubjects,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        if (subjects.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    selectionMode = true
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.testTag("subjects_mass_select_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Checklist,
                                    contentDescription = strings.selectSubjectsCd
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier.testTag("subjects_sort_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = strings.sortSubjectsCd
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                SubjectSortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(strings.subjectSortLabel(opt)) },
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
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier.testTag("subjects_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = strings.actionSearch
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }

            if (subjects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, blockColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = strings.emptySubjectsTitle,
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = strings.emptySubjectsSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = onAddSubjectClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("empty_add_subject_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.addSubject)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = if (selectionMode) 110.dp else 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "sort_indicator_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.subjectsCount(subjects.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (selectionMode) strings.tapCardsToSelect else strings.orderLabel(sortOption),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    itemsIndexed(
                        items = subjects,
                        key = { _, item -> item.subject.id }
                    ) { index, stat ->
                        val isSelected = stat.subject.id in activeSelectedIds
                        SubjectSummaryCard(
                            stat = stat,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            showReorderArrows = !selectionMode && sortOption == SubjectSortOption.CUSTOM && subjects.size > 1,
                            canMoveUp = index > 0,
                            canMoveDown = index < subjects.lastIndex,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) {
                                        activeSelectedIds - stat.subject.id
                                    } else {
                                        activeSelectedIds + stat.subject.id
                                    }
                                } else {
                                    onSubjectClick(stat.subject.id)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(stat.subject.id)
                                }
                            },
                            onRename = { onRenameSubject(stat.subject) },
                            onDelete = { subjectPendingDelete = stat.subject },
                            onMoveUp = { onMoveSubject(stat.subject, true) },
                            onMoveDown = { onMoveSubject(stat.subject, false) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        // Bottom Mass Delete Bar for Subjects
        AnimatedVisibility(
            visible = selectionMode && activeSelectedIds.isNotEmpty(),
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.selectedCount(activeSelectedIds.size),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp)
                    )
                    Button(
                        onClick = { showBulkDeleteConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("subjects_mass_delete_bar_btn")
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.deleteWithCount(activeSelectedIds.size))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubjectSummaryCard(
    stat: SubjectWithStats,
    selectionMode: Boolean,
    isSelected: Boolean,
    showReorderArrows: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val accent = blockColors.subjectColor(stat.subject.colorIndex)
    var menuExpanded by remember { mutableStateOf(false) }

    val animCompleted by animateFloatAsState(
        targetValue = stat.completionFraction,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "subj_comp_${stat.subject.id}"
    )
    val animRevised by animateFloatAsState(
        targetValue = stat.revisedFraction,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "subj_rev_${stat.subject.id}"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("subject_card_${stat.subject.id}"),
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else blockColors.cardBorder
        ),
        tonalElevation = 0.5.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() },
                        modifier = Modifier
                            .size(24.dp)
                            .padding(end = 6.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stat.subject.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Progress count pill (e.g., 3/11)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${stat.completedCount}/${stat.totalLectures}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }

                if (showReorderArrows) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = strings.moveUpCd,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = strings.moveDownCd,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!selectionMode) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("subject_menu_${stat.subject.id}")
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = strings.subjectOptionsCd,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.renameAndColor) },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.actionDelete, color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            SegmentedProgressBar(
                completedFraction = animCompleted,
                revisedFraction = animRevised,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.subjectLeftCount(stat.notStudiedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = blockColors.notStudied
                    )
                    Text(
                        text = strings.subjectStudiedCount(stat.studiedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = blockColors.studied,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = strings.subjectRevisedCount(stat.revisedCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = blockColors.revised,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (stat.flaggedCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Flag,
                                contentDescription = strings.flaggedBadgeLabel,
                                tint = blockColors.textAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${stat.flaggedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = blockColors.textAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (stat.materialCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AttachFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${stat.materialCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
