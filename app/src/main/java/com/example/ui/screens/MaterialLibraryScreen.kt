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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.example.data.model.MaterialItem
import com.example.data.model.MaterialType
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.SubjectWithStats
import com.example.ui.components.MaterialCard
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialLibraryScreen(
    subjects: List<SubjectWithStats>,
    allMaterialsCount: Int,
    filteredMaterials: List<MaterialItem>,
    selectedSubjectId: Long?,
    selectedType: MaterialType?,
    onOpenSearch: () -> Unit,
    onSelectSubject: (Long?) -> Unit,
    onSelectType: (MaterialType?) -> Unit,
    onAddMaterialClick: () -> Unit,
    onOpenMaterial: (MaterialItem) -> Unit,
    onDeleteMaterial: (StudyMaterialEntity) -> Unit,
    onDeleteMaterialsByIds: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    val visibleIds = remember(filteredMaterials) { filteredMaterials.map { it.material.id }.toSet() }
    val activeSelectedIds = remember(selectedIds, visibleIds) { selectedIds.intersect(visibleIds) }
    val allSelected = visibleIds.isNotEmpty() && activeSelectedIds.size == visibleIds.size

    val exitSelection = {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = selectionMode) {
        exitSelection()
    }

    if (showBulkDeleteConfirm && activeSelectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(strings.deleteMaterialsQuestion(activeSelectedIds.size))
            },
            text = { Text(strings.deleteMaterialsWarning) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMaterialsByIds(activeSelectedIds)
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
                        IconButton(onClick = exitSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.cancelSelectionCd)
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { selectedIds = if (allSelected) emptySet() else visibleIds }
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
                        Text(
                            text = strings.navMaterial,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        if (filteredMaterials.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    selectionMode = true
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.testTag("materials_mass_select_button")
                            ) {
                                Icon(Icons.Outlined.Checklist, contentDescription = strings.selectMaterialsCd)
                            }
                        }
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier.testTag("material_search_button")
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
                // Type Filter Chips (All, PDF, Image, Link, Text)
                item(key = "type_filter_row") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = "type_all") {
                            FilterChip(
                                selected = selectedType == null,
                                onClick = { onSelectType(null) },
                                label = { Text(strings.allTypes) },
                                shape = RoundedCornerShape(999.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("material_type_filter_all")
                            )
                        }
                        items(MaterialType.entries, key = { "type_${it.name}" }) { type ->
                            val icon = when (type) {
                                MaterialType.PDF -> Icons.Rounded.PictureAsPdf
                                MaterialType.IMAGE -> Icons.Rounded.Image
                                MaterialType.LINK -> Icons.Rounded.Link
                                MaterialType.TEXT -> Icons.Rounded.Notes
                            }
                            FilterChip(
                                selected = selectedType == type,
                                onClick = { onSelectType(if (selectedType == type) null else type) },
                                leadingIcon = {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                label = { Text(strings.materialTypeLabel(type)) },
                                shape = RoundedCornerShape(999.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("material_type_filter_${type.name.lowercase()}")
                            )
                        }
                    }
                }

                // Subject Filter Chips
                if (subjects.isNotEmpty()) {
                    item(key = "subject_filter_row") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "mat_subj_all") {
                                FilterChip(
                                    selected = selectedSubjectId == null,
                                    onClick = { onSelectSubject(null) },
                                    label = { Text(strings.allSubjects) },
                                    shape = RoundedCornerShape(999.dp)
                                )
                            }
                            items(subjects, key = { "mat_subj_${it.subject.id}" }) { stat ->
                                val dotColor = blockColors.subjectColor(stat.subject.colorIndex)
                                FilterChip(
                                    selected = selectedSubjectId == stat.subject.id,
                                    onClick = {
                                        onSelectSubject(if (selectedSubjectId == stat.subject.id) null else stat.subject.id)
                                    },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                    },
                                    label = { Text("${stat.subject.name} (${stat.materialCount})") },
                                    shape = RoundedCornerShape(999.dp)
                                )
                            }
                        }
                    }
                }

                if (filteredMaterials.isNotEmpty()) {
                    item(key = "count_label") {
                        Text(
                            text = strings.itemsCount(filteredMaterials.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    items(filteredMaterials, key = { it.material.id }) { item ->
                        val isSelected = item.material.id in activeSelectedIds
                        MaterialCard(
                            item = item,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) {
                                        activeSelectedIds - item.material.id
                                    } else {
                                        activeSelectedIds + item.material.id
                                    }
                                } else {
                                    onOpenMaterial(item)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(item.material.id)
                                }
                            },
                            onDeleteClick = { onDeleteMaterial(item.material) },
                            showContextBadges = true,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            modifier = Modifier.animateItem()
                        )
                    }
                } else {
                    item(key = "empty_materials") {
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
                                        imageVector = Icons.Rounded.FolderCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                if (allMaterialsCount == 0) {
                                    Text(
                                        text = strings.emptyMaterialsTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = strings.emptyMaterialsSubtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Button(
                                        onClick = onAddMaterialClick,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("empty_add_material_btn")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.addMaterial)
                                    }
                                } else {
                                    Text(
                                        text = strings.noMaterialsMatchFilters,
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                onSelectSubject(null)
                                                onSelectType(null)
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(strings.actionResetFilters)
                                        }
                                        Button(onClick = onAddMaterialClick, shape = RoundedCornerShape(12.dp)) {
                                            Text(strings.addMaterial)
                                        }
                                    }
                                }
                            }
                        }
                    }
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
                        )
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
