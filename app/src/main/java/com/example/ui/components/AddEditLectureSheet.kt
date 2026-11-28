package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.LectureEntity
import com.example.data.model.LectureItem
import com.example.data.model.SessionType
import com.example.data.model.StudyStatus
import com.example.data.model.SubjectEntity
import com.example.ui.theme.LocalAppStrings

private val QUICK_DAYS = listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditLectureSheet(
    subjects: List<SubjectEntity>,
    existingLectures: List<LectureItem> = emptyList(),
    editingLecture: LectureEntity? = null,
    preselectedSubjectId: Long? = null,
    onDismiss: () -> Unit,
    onSave: (
        subjectId: Long?,
        newSubjectName: String?,
        name: String,
        week: Int,
        day: String,
        type: SessionType,
        status: StudyStatus
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var createNewSubject by remember { mutableStateOf(subjects.isEmpty()) }
    var selectedSubjectId by remember {
        mutableStateOf(editingLecture?.subjectId ?: preselectedSubjectId ?: subjects.firstOrNull()?.id)
    }
    var newSubjectName by remember { mutableStateOf("") }
    var subjectMenuExpanded by remember { mutableStateOf(false) }

    var lectureName by remember { mutableStateOf(editingLecture?.name.orEmpty()) }
    var weekText by remember { mutableStateOf((editingLecture?.week ?: 1).toString()) }
    var dayText by remember { mutableStateOf(editingLecture?.day.orEmpty()) }
    var sessionType by remember { mutableStateOf(editingLecture?.sessionType ?: SessionType.LECTURE) }
    var studyStatus by remember { mutableStateOf(editingLecture?.studyStatus ?: StudyStatus.NOT_STUDIED) }

    val selectedSubjectName = subjects.firstOrNull { it.id == selectedSubjectId }?.name.orEmpty()

    // Real-time duplicate check against existing subjects & lectures
    val normName = remember(lectureName) {
        lectureName.trim().lowercase().replace(Regex("\\s+"), " ")
    }
    val normNewSubject = remember(newSubjectName) {
        newSubjectName.trim().lowercase().replace(Regex("\\s+"), " ")
    }
    val resolvedTargetSubjectId = remember(createNewSubject, selectedSubjectId, normNewSubject, subjects) {
        if (createNewSubject) {
            subjects.firstOrNull {
                it.name.trim().lowercase().replace(Regex("\\s+"), " ") == normNewSubject
            }?.id
        } else {
            selectedSubjectId
        }
    }
    val parsedWeek = weekText.toIntOrNull()?.coerceIn(1, 52) ?: 1
    val isDuplicateLecture = remember(normName, resolvedTargetSubjectId, parsedWeek, existingLectures, editingLecture) {
        normName.isNotEmpty() && resolvedTargetSubjectId != null && existingLectures.any { item ->
            item.lecture.id != editingLecture?.id &&
                item.lecture.subjectId == resolvedTargetSubjectId &&
                item.lecture.week == parsedWeek &&
                item.lecture.name.trim().lowercase().replace(Regex("\\s+"), " ") == normName
        }
    }
    val existingSubjectNote = remember(createNewSubject, normNewSubject, subjects) {
        if (createNewSubject && normNewSubject.isNotEmpty()) {
            subjects.firstOrNull {
                it.name.trim().lowercase().replace(Regex("\\s+"), " ") == normNewSubject
            }?.name
        } else null
    }

    val canSave = !isDuplicateLecture &&
        lectureName.trim().isNotEmpty() &&
        ((createNewSubject && newSubjectName.trim().isNotEmpty()) || (!createNewSubject && selectedSubjectId != null))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = if (editingLecture == null) strings.addLecture else strings.editLecture,
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(16.dp))

            // Subject selection or inline create
            if (subjects.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !createNewSubject,
                        onClick = { createNewSubject = false },
                        label = { Text(strings.existingSubjectChip) }
                    )
                    FilterChip(
                        selected = createNewSubject,
                        onClick = { createNewSubject = true },
                        label = { Text(strings.newSubjectChip) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (createNewSubject || subjects.isEmpty()) {
                OutlinedTextField(
                    value = newSubjectName,
                    onValueChange = { newSubjectName = it },
                    label = { Text(strings.subjectNameLabel) },
                    placeholder = { Text(strings.subjectNamePlaceholder) },
                    supportingText = if (existingSubjectNote != null) {
                        { Text(strings.matchingExistingSubjectHint(existingSubjectNote)) }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lecture_new_subject_input")
                )
            } else {
                ExposedDropdownMenuBox(
                    expanded = subjectMenuExpanded,
                    onExpandedChange = { subjectMenuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedSubjectName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(strings.subjectLabel) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = subjectMenuExpanded) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = subjectMenuExpanded,
                        onDismissRequest = { subjectMenuExpanded = false }
                    ) {
                        subjects.forEach { subj ->
                            DropdownMenuItem(
                                text = { Text(subj.name) },
                                onClick = {
                                    selectedSubjectId = subj.id
                                    subjectMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = lectureName,
                onValueChange = { lectureName = it },
                label = { Text(strings.lectureNameLabel) },
                placeholder = { Text(strings.lectureNamePlaceholder) },
                isError = isDuplicateLecture,
                supportingText = if (isDuplicateLecture) {
                    { Text(strings.duplicateLectureError(parsedWeek)) }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lecture_name_input")
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = weekText,
                    onValueChange = { input ->
                        if (input.length <= 2 && input.all { it.isDigit() }) {
                            weekText = input
                        }
                    },
                    label = { Text(strings.weekLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.4f)
                        .testTag("lecture_week_input")
                )
                OutlinedTextField(
                    value = dayText,
                    onValueChange = { dayText = it },
                    label = { Text(strings.dayLabel) },
                    placeholder = { Text(strings.dayPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.6f)
                        .testTag("lecture_day_input")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QUICK_DAYS.forEach { d ->
                    FilterChip(
                        selected = dayText.equals(d, ignoreCase = true),
                        onClick = { dayText = d },
                        label = { Text(d) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = strings.typeLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SessionType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = sessionType == type,
                        onClick = { sessionType = type },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = SessionType.entries.size),
                        modifier = Modifier.testTag("lecture_type_${type.name.lowercase()}")
                    ) {
                        Text(strings.sessionTypeLabel(type))
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = strings.statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            StatusSelector(
                currentStatus = studyStatus,
                onStatusSelected = { studyStatus = it },
                lectureTagPrefix = "sheet_status"
            )

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(strings.actionCancel)
                }
                Button(
                    onClick = {
                        onSave(
                            if (createNewSubject) null else selectedSubjectId,
                            if (createNewSubject) newSubjectName.trim() else null,
                            lectureName.trim(),
                            weekText.toIntOrNull()?.coerceIn(1, 52) ?: 1,
                            dayText.trim(),
                            sessionType,
                            studyStatus
                        )
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_lecture_button")
                ) {
                    Text(if (editingLecture == null) strings.addLecture else strings.actionSaveChanges)
                }
            }
        }
    }
}
