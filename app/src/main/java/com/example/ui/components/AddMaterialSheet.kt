package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.LectureItem
import com.example.data.model.MaterialType
import com.example.data.model.SubjectEntity
import com.example.ui.theme.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMaterialSheet(
    subjects: List<SubjectEntity>,
    allLectures: List<LectureItem>,
    lockedSubjectId: Long? = null,
    lockedLectureId: Long? = null,
    onDismiss: () -> Unit,
    onAddPdf: (subjectId: Long, lectureId: Long?, title: String, uri: Uri) -> Unit,
    onAddImage: (subjectId: Long, lectureId: Long?, title: String, uri: Uri) -> Unit,
    onAddLink: (subjectId: Long, lectureId: Long?, title: String, url: String) -> Unit,
    onAddText: (subjectId: Long, lectureId: Long?, title: String, body: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedType by remember { mutableStateOf(MaterialType.PDF) }
    var selectedSubjectId by remember {
        mutableStateOf(lockedSubjectId ?: subjects.firstOrNull()?.id)
    }
    var selectedLectureId by remember { mutableStateOf(lockedLectureId) }

    var subjectMenuExpanded by remember { mutableStateOf(false) }
    var lectureMenuExpanded by remember { mutableStateOf(false) }

    var titleText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var bodyText by remember { mutableStateOf("") }
    var pickedFileUri by remember { mutableStateOf<Uri?>(null) }
    var pickedFileLabel by remember { mutableStateOf<String?>(null) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pickedFileUri = uri
            pickedFileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected PDF"
        }
    }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedFileUri = uri
            pickedFileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected Image"
        }
    }

    val lecturesForSubject = remember(allLectures, selectedSubjectId) {
        if (selectedSubjectId == null) emptyList()
        else allLectures.filter { it.lecture.subjectId == selectedSubjectId }
    }

    val selectedSubjectName = subjects.firstOrNull { it.id == selectedSubjectId }?.name ?: strings.selectSubjectPrompt
    val selectedLectureName = lecturesForSubject.firstOrNull { it.lecture.id == selectedLectureId }?.lecture?.name
        ?: strings.noneSubjectWide

    val canSave = selectedSubjectId != null && when (selectedType) {
        MaterialType.PDF, MaterialType.IMAGE -> pickedFileUri != null
        MaterialType.LINK -> urlText.trim().isNotEmpty()
        MaterialType.TEXT -> titleText.trim().isNotEmpty() || bodyText.trim().isNotEmpty()
    }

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
                text = strings.addStudyMaterialTitle,
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(14.dp))

            // Type picker row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MaterialType.entries.forEach { type ->
                    val icon = when (type) {
                        MaterialType.PDF -> Icons.Rounded.PictureAsPdf
                        MaterialType.IMAGE -> Icons.Rounded.Image
                        MaterialType.LINK -> Icons.Rounded.Link
                        MaterialType.TEXT -> Icons.Rounded.Notes
                    }
                    FilterChip(
                        selected = selectedType == type,
                        onClick = {
                            if (selectedType != type) {
                                selectedType = type
                                pickedFileUri = null
                                pickedFileLabel = null
                            }
                        },
                        label = { Text(strings.materialTypeLabel(type)) },
                        leadingIcon = {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("add_material_type_${type.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Subject & Lecture attachment selectors (shown when opened from Material library)
            if (lockedSubjectId == null) {
                if (subjects.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.addSubjectFirstWarning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                } else {
                    ExposedDropdownMenuBox(
                        expanded = subjectMenuExpanded,
                        onExpandedChange = { subjectMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedSubjectName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(strings.attachToSubjectLabel) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subjectMenuExpanded) },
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
                                        selectedLectureId = null
                                        subjectMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    ExposedDropdownMenuBox(
                        expanded = lectureMenuExpanded,
                        onExpandedChange = { lectureMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedLectureName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(strings.attachToLectureOptionalLabel) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(lectureMenuExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = lectureMenuExpanded,
                            onDismissRequest = { lectureMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.noneSubjectWide) },
                                onClick = {
                                    selectedLectureId = null
                                    lectureMenuExpanded = false
                                }
                            )
                            lecturesForSubject.forEach { lec ->
                                DropdownMenuItem(
                                    text = { Text("${strings.weekShort(lec.lecture.week)} · ${lec.lecture.name}") },
                                    onClick = {
                                        selectedLectureId = lec.lecture.id
                                        lectureMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Common Title field
            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it },
                label = {
                    Text(
                        when (selectedType) {
                            MaterialType.PDF -> strings.titlePdfLabel
                            MaterialType.IMAGE -> strings.titleImageLabel
                            MaterialType.LINK -> strings.titleLinkLabel
                            MaterialType.TEXT -> strings.titleTextLabel
                        }
                    )
                },
                placeholder = {
                    Text(
                        when (selectedType) {
                            MaterialType.PDF -> strings.placeholderPdf
                            MaterialType.IMAGE -> strings.placeholderImage
                            MaterialType.LINK -> strings.placeholderLink
                            MaterialType.TEXT -> strings.placeholderText
                        }
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("material_title_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            when (selectedType) {
                MaterialType.PDF -> {
                    Surface(
                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_pdf_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pickedFileUri == null) strings.choosePdfFile else strings.pdfSelected,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = pickedFileLabel ?: strings.pdfOfflineHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                MaterialType.IMAGE -> {
                    Surface(
                        onClick = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_image_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pickedFileUri == null) strings.pickImageGallery else strings.imageSelected,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = pickedFileLabel ?: strings.imageHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                MaterialType.LINK -> {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text(strings.urlLabel) },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("material_link_input")
                    )
                }
                MaterialType.TEXT -> {
                    OutlinedTextField(
                        value = bodyText,
                        onValueChange = { bodyText = it },
                        label = { Text(strings.contentLabel) },
                        placeholder = { Text(strings.contentPlaceholder) },
                        minLines = 5,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("material_text_input")
                    )
                }
            }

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
                        val subjId = selectedSubjectId ?: return@Button
                        val lecId = if (lockedLectureId != null) lockedLectureId else selectedLectureId
                        when (selectedType) {
                            MaterialType.PDF -> pickedFileUri?.let { onAddPdf(subjId, lecId, titleText, it) }
                            MaterialType.IMAGE -> pickedFileUri?.let { onAddImage(subjId, lecId, titleText, it) }
                            MaterialType.LINK -> onAddLink(subjId, lecId, titleText, urlText)
                            MaterialType.TEXT -> onAddText(subjId, lecId, titleText, bodyText)
                        }
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_material_button")
                ) {
                    Text(strings.saveMaterial)
                }
            }
        }
    }
}
