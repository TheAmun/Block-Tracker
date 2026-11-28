package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ExamCountdownState
import com.example.data.model.ImportSummary
import com.example.data.model.SubjectEntity
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@Composable
fun AddEditSubjectDialog(
    existingSubjects: List<SubjectEntity> = emptyList(),
    editingSubject: SubjectEntity? = null,
    defaultColorIndex: Int = 0,
    onDismiss: () -> Unit,
    onConfirm: (name: String, colorIndex: Int) -> Unit
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf(editingSubject?.name.orEmpty()) }
    var colorIndex by remember { mutableIntStateOf(editingSubject?.colorIndex ?: defaultColorIndex) }

    val norm = remember(name) { name.trim().lowercase().replace(Regex("\\s+"), " ") }
    val isDuplicate = remember(norm, existingSubjects, editingSubject) {
        norm.isNotEmpty() && existingSubjects.any {
            it.id != editingSubject?.id &&
                it.name.trim().lowercase().replace(Regex("\\s+"), " ") == norm
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (editingSubject == null) strings.newSubject else strings.renameSubject,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.subjectNameLabel) },
                    placeholder = { Text(strings.subjectNamePlaceholder) },
                    isError = isDuplicate,
                    supportingText = if (isDuplicate) {
                        { Text(strings.subjectDuplicateError) }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subject_name_input")
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = strings.accentColorLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    blockColors.subjectSwatches.forEachIndexed { idx, swatch ->
                        val selected = idx == (colorIndex % blockColors.subjectSwatches.size)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .then(
                                    if (selected) {
                                        Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    } else Modifier
                                )
                                .clickable { colorIndex = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = strings.selectedColorCd,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), colorIndex) },
                enabled = name.trim().isNotEmpty() && !isDuplicate,
                modifier = Modifier.testTag("confirm_subject_button")
            ) {
                Text(if (editingSubject == null) strings.actionAdd else strings.actionSave)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.actionCancel) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamCountdownDialog(
    current: ExamCountdownState,
    onDismiss: () -> Unit,
    onSave: (title: String, examDateMillis: Long?) -> Unit,
    onClearDate: () -> Unit
) {
    val strings = LocalAppStrings.current
    var title by remember { mutableStateOf(current.title) }
    var selectedDateMillis by remember { mutableStateOf(current.examDateMillis) }
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDateMillis ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedDateMillis = datePickerState.selectedDateMillis
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("confirm_date_picker_btn")
                ) {
                    Text(strings.actionSelect)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(strings.actionCancel)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(strings.examCountdownDialogTitle, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(strings.examTitleLabel) },
                    placeholder = { Text(strings.examTitlePlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exam_title_input")
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_exam_date_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditCalendar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.examDateLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = selectedDateMillis?.let { strings.formatUtcDate(it) } ?: strings.tapToChooseDate,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }

                if (selectedDateMillis != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            onClearDate()
                            onDismiss()
                        }
                    ) {
                        Text(strings.clearExamDate, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(title.trim().ifBlank { "Block Exam" }, selectedDateMillis)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_exam_countdown_btn")
            ) {
                Text(strings.actionSave)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.actionCancel) }
        }
    )
}

@Composable
fun ImportResultDialog(
    summary: ImportSummary,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val hasUpdates = summary.updatedLectures > 0 || summary.updatedMaterials > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                text = if (hasUpdates) strings.syncCompleteTitle else strings.importCompleteTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = summary.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                SummaryStatRow(strings.lecturesAddedRow, summary.importedLectures.toString())
                if (summary.updatedLectures > 0) {
                    SummaryStatRow(strings.lecturesUpdatedRow, summary.updatedLectures.toString())
                }
                if (summary.importedMaterials > 0) {
                    SummaryStatRow(strings.materialsAttachedRow, summary.importedMaterials.toString())
                }
                if (summary.updatedMaterials > 0) {
                    SummaryStatRow(strings.materialsUpdatedRow, summary.updatedMaterials.toString())
                }
                SummaryStatRow(strings.newSubjectsCreatedRow, summary.createdSubjects.toString())
                SummaryStatRow(strings.duplicatesSkippedRow, summary.skippedDuplicates.toString())
                if (summary.skippedInvalidRows > 0) {
                    SummaryStatRow(strings.incompleteRowsSkippedRow, summary.skippedInvalidRows.toString())
                }
                if (hasUpdates) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.notesPreservedHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(strings.actionDone) }
        }
    )
}

@Composable
private fun SummaryStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ImportFormatGuideDialog(
    onDismiss: () -> Unit,
    onPickFile: () -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(strings.formatGuideTitle, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.formatGuideIntro,
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Week | Day | Subject | Lecture Name | Material / Link | Type",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Week 1 | Sunday | Anatomy | Skull 1 | skull 1.pptx | Lecture",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Week 2 | Sunday | Parasitology | Helminths PreLab | Prelab.pdf | Lab/PreLab",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Text(
                    text = strings.formatGuideFooter,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onPickFile()
                }
            ) {
                Text(strings.chooseFile)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.actionClose) }
        }
    )
}
