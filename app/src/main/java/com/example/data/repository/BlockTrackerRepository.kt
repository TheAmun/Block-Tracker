package com.example.data.repository

import android.net.Uri
import com.example.data.importer.GoogleDriveSheetFetcher
import com.example.data.importer.ImportedLectureRow
import com.example.data.importer.ImportedMaterial
import com.example.data.importer.ParsedSpreadsheet
import com.example.data.importer.SpreadsheetImporter
import com.example.data.local.BlockTrackerDao
import com.example.data.local.FileStorageHelper
import com.example.data.local.PreferencesStore
import com.example.data.model.AppLanguage
import com.example.data.model.DriveSyncConfig
import com.example.data.model.ExamCountdownState
import com.example.data.model.ImportSummary
import com.example.data.model.LectureEntity
import com.example.data.model.LectureSortOption
import com.example.data.model.MaterialType
import com.example.data.model.SessionType
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.StudyStatus
import com.example.data.model.SubjectEntity
import com.example.data.model.SubjectSortOption
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class DuplicateEntryException(message: String) : IllegalStateException(message)

class BlockTrackerRepository(
    private val dao: BlockTrackerDao,
    private val prefs: PreferencesStore,
    private val fileStorage: FileStorageHelper,
    private val importer: SpreadsheetImporter,
    private val driveFetcher: GoogleDriveSheetFetcher = GoogleDriveSheetFetcher()
) {
    val subjects: Flow<List<SubjectEntity>> = dao.observeSubjects()
    val lectures: Flow<List<LectureEntity>> = dao.observeLectures()
    val materials: Flow<List<StudyMaterialEntity>> = dao.observeMaterials()

    val examCountdown: Flow<ExamCountdownState> = prefs.examCountdown
    val lectureSort: Flow<LectureSortOption> = prefs.lectureSort
    val subjectSort: Flow<SubjectSortOption> = prefs.subjectSort
    val themeMode: Flow<ThemeMode> = prefs.themeMode
    val appLanguage: Flow<AppLanguage> = prefs.appLanguage
    val driveSyncConfig: Flow<DriveSyncConfig> = prefs.driveSyncConfig

    fun observeLectureById(id: Long): Flow<LectureEntity?> = dao.observeLectureById(id)
    fun observeMaterialsForLecture(lectureId: Long): Flow<List<StudyMaterialEntity>> =
        dao.observeMaterialsForLecture(lectureId)

    // ---- Subjects (strict duplicate checks + bulk delete) ----

    suspend fun addSubject(name: String, colorIndex: Int? = null, allowReuseExisting: Boolean = false): Long {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Subject name cannot be empty." }
        val existing = dao.getAllSubjectsOnce()
        val match = existing.firstOrNull { normalize(it.name) == normalize(clean) }
        if (match != null) {
            if (allowReuseExisting) return match.id
            throw DuplicateEntryException("Subject \"${match.name}\" already exists.")
        }

        val nextOrder = dao.getMaxSubjectSortOrder() + 1
        val chosenColor = colorIndex ?: (existing.size % 8)
        return dao.insertSubject(
            SubjectEntity(
                name = clean,
                colorIndex = chosenColor,
                sortOrder = nextOrder
            )
        )
    }

    suspend fun updateSubject(subject: SubjectEntity, newName: String, newColorIndex: Int) {
        val clean = newName.trim()
        require(clean.isNotEmpty()) { "Subject name cannot be empty." }
        val existing = dao.getAllSubjectsOnce()
        val conflict = existing.firstOrNull {
            it.id != subject.id && normalize(it.name) == normalize(clean)
        }
        if (conflict != null) {
            throw DuplicateEntryException("Subject \"${conflict.name}\" already exists.")
        }
        dao.updateSubject(subject.copy(name = clean, colorIndex = newColorIndex))
    }

    suspend fun deleteSubject(subject: SubjectEntity) {
        val attachedMaterials = dao.getMaterialsBySubjectOnce(subject.id)
        dao.deleteSubject(subject)
        cleanupMaterialFiles(attachedMaterials)
    }

    suspend fun deleteSubjectsByIds(subjectIds: List<Long>) {
        if (subjectIds.isEmpty()) return
        val attachedMaterials = dao.getMaterialsBySubjectIdsOnce(subjectIds)
        dao.deleteSubjectsByIds(subjectIds)
        cleanupMaterialFiles(attachedMaterials)
    }

    suspend fun swapSubjectOrder(first: SubjectEntity, second: SubjectEntity) {
        val all = dao.getAllSubjectsOnce().toMutableList()
        val idxA = all.indexOfFirst { it.id == first.id }
        val idxB = all.indexOfFirst { it.id == second.id }
        if (idxA < 0 || idxB < 0) return
        val tmp = all[idxA]
        all[idxA] = all[idxB]
        all[idxB] = tmp
        val reindexed = all.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        dao.updateSubjects(reindexed)
    }

    // ---- Lectures (strict duplicate checks + bulk operations) ----

    suspend fun addLecture(
        subjectId: Long,
        name: String,
        week: Int,
        day: String,
        type: SessionType,
        status: StudyStatus = StudyStatus.NOT_STUDIED
    ): Long {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Lecture name cannot be empty." }
        val clampedWeek = week.coerceIn(1, 52)
        val existing = dao.getAllLecturesOnce()
        val duplicate = existing.firstOrNull {
            it.subjectId == subjectId &&
                it.week == clampedWeek &&
                normalize(it.name) == normalize(clean)
        }
        if (duplicate != null) {
            throw DuplicateEntryException("\"$clean\" already exists in this subject for Week $clampedWeek.")
        }
        return dao.insertLecture(
            LectureEntity(
                subjectId = subjectId,
                name = clean,
                week = week.coerceIn(1, 52),
                day = day.trim(),
                type = type.name,
                status = status.name
            )
        )
    }

    suspend fun updateLecture(
        existing: LectureEntity,
        subjectId: Long,
        name: String,
        week: Int,
        day: String,
        type: SessionType,
        status: StudyStatus
    ) {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Lecture name cannot be empty." }
        val clampedWeek = week.coerceIn(1, 52)
        val all = dao.getAllLecturesOnce()
        val duplicate = all.firstOrNull {
            it.id != existing.id &&
                it.subjectId == subjectId &&
                it.week == clampedWeek &&
                normalize(it.name) == normalize(clean)
        }
        if (duplicate != null) {
            throw DuplicateEntryException("\"$clean\" already exists in this subject for Week $clampedWeek.")
        }
        dao.updateLecture(
            existing.copy(
                subjectId = subjectId,
                name = clean,
                week = week.coerceIn(1, 52),
                day = day.trim(),
                type = type.name,
                status = status.name,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setLectureStatus(lectureId: Long, status: StudyStatus) {
        dao.updateLectureStatus(lectureId = lectureId, status = status.name)
    }

    suspend fun setLecturesStatusByIds(lectureIds: List<Long>, status: StudyStatus) {
        if (lectureIds.isEmpty()) return
        dao.updateLecturesStatusByIds(lectureIds = lectureIds, status = status.name)
    }

    suspend fun moveLecturesToSubject(lectureIds: List<Long>, targetSubjectId: Long): Pair<Int, Int> {
        if (lectureIds.isEmpty()) return 0 to 0
        val all = dao.getAllLecturesOnce()
        val existingTargetKeys = all
            .filter { it.subjectId == targetSubjectId }
            .map { "${normalize(it.name)}||${it.week}" }
            .toMutableSet()

        val movableIds = mutableListOf<Long>()
        var skippedDuplicates = 0

        for (lec in all.filter { it.id in lectureIds }) {
            if (lec.subjectId == targetSubjectId) continue
            val key = "${normalize(lec.name)}||${lec.week}"
            if (key in existingTargetKeys) {
                skippedDuplicates++
            } else {
                existingTargetKeys.add(key)
                movableIds.add(lec.id)
            }
        }

        if (movableIds.isNotEmpty()) {
            dao.updateLecturesSubjectByIds(movableIds, targetSubjectId)
        }
        return movableIds.size to skippedDuplicates
    }

    suspend fun updateLectureNotes(lectureId: Long, notes: String) {
        dao.updateLectureNotes(lectureId = lectureId, notes = notes)
    }

    suspend fun setLectureFlagged(lectureId: Long, isFlagged: Boolean) {
        dao.updateLectureFlagged(lectureId = lectureId, isFlagged = isFlagged)
    }

    suspend fun appendStudySessionToLectureNotes(
        lectureId: Long,
        elapsedSeconds: Int,
        sessionNumber: Int,
        sessionNote: String
    ): String? {
        val lecture = dao.getLectureByIdOnce(lectureId) ?: return null
        val timestamp = java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.getDefault())
            .format(java.util.Date())
        val durationText = if (elapsedSeconds >= 60) {
            val mins = (elapsedSeconds + 30) / 60
            "$mins min"
        } else {
            "${elapsedSeconds.coerceAtLeast(1)} sec"
        }
        val cleanTag = sessionNote.trim()
        val entry = buildString {
            append("• [")
            append(timestamp)
            append("] Pomodoro #")
            append(sessionNumber)
            append(" — ")
            append(durationText)
            if (cleanTag.isNotEmpty()) {
                append(" (")
                append(cleanTag)
                append(")")
            }
        }
        val existingNotes = lecture.notes.trimEnd()
        val updatedNotes = if (existingNotes.isBlank()) {
            entry
        } else {
            "$existingNotes\n$entry"
        }
        dao.updateLectureNotes(lectureId = lectureId, notes = updatedNotes)
        return lecture.name
    }

    suspend fun deleteLecture(lecture: LectureEntity) {
        dao.deleteLecture(lecture)
    }

    suspend fun deleteLecturesByIds(lectureIds: List<Long>) {
        if (lectureIds.isEmpty()) return
        dao.deleteLecturesByIds(lectureIds)
    }

    // ---- Study Materials (duplicate checks + bulk delete) ----

    suspend fun addPdfMaterial(
        subjectId: Long,
        lectureId: Long?,
        title: String,
        uri: Uri
    ): Long {
        val previewName = fileStorage.getDisplayName(uri, "document.pdf")
        val finalTitle = title.trim().ifBlank { previewName.substringBeforeLast('.') }.ifBlank { "PDF Document" }
        val existing = dao.getAllMaterialsOnce()
        if (existing.any {
                it.subjectId == subjectId &&
                    it.lectureId == lectureId &&
                    it.materialType == MaterialType.PDF &&
                    (normalize(it.title) == normalize(finalTitle) ||
                        (it.fileName != null && normalize(it.fileName) == normalize(previewName)))
            }
        ) {
            throw DuplicateEntryException("PDF \"$finalTitle\" is already attached here.")
        }

        val stored = fileStorage.copyUriToInternalStorage(uri, subFolder = "pdfs", defaultExtension = "pdf")
        return dao.insertMaterial(
            StudyMaterialEntity(
                subjectId = subjectId,
                lectureId = lectureId,
                title = finalTitle,
                type = MaterialType.PDF.name,
                content = stored.absolutePath,
                fileName = stored.displayName
            )
        )
    }

    suspend fun addImageMaterial(
        subjectId: Long,
        lectureId: Long?,
        title: String,
        uri: Uri
    ): Long {
        val previewName = fileStorage.getDisplayName(uri, "image.jpg")
        val finalTitle = title.trim().ifBlank { previewName.substringBeforeLast('.') }.ifBlank { "Study Image" }
        val existing = dao.getAllMaterialsOnce()
        if (existing.any {
                it.subjectId == subjectId &&
                    it.lectureId == lectureId &&
                    it.materialType == MaterialType.IMAGE &&
                    normalize(it.title) == normalize(finalTitle) &&
                    it.fileName != null && normalize(it.fileName) == normalize(previewName)
            }
        ) {
            throw DuplicateEntryException("Image \"$finalTitle\" is already attached here.")
        }

        val stored = fileStorage.copyUriToInternalStorage(uri, subFolder = "images", defaultExtension = "jpg")
        return dao.insertMaterial(
            StudyMaterialEntity(
                subjectId = subjectId,
                lectureId = lectureId,
                title = finalTitle,
                type = MaterialType.IMAGE.name,
                content = stored.absolutePath,
                fileName = stored.displayName
            )
        )
    }

    suspend fun addLinkMaterial(
        subjectId: Long,
        lectureId: Long?,
        title: String,
        rawUrl: String
    ): Long {
        val validated = fileStorage.normalizeAndValidateUrl(rawUrl)
            ?: throw IllegalArgumentException("Please enter a valid web link (e.g. https://example.com).")
        val finalTitle = title.trim().ifBlank { Uri.parse(validated).host ?: validated }
        val existing = dao.getAllMaterialsOnce()
        if (existing.any {
                it.subjectId == subjectId &&
                    it.lectureId == lectureId &&
                    it.materialType == MaterialType.LINK &&
                    (normalize(it.content) == normalize(validated) || normalize(it.title) == normalize(finalTitle))
            }
        ) {
            throw DuplicateEntryException("This link is already saved here.")
        }
        return dao.insertMaterial(
            StudyMaterialEntity(
                subjectId = subjectId,
                lectureId = lectureId,
                title = finalTitle,
                type = MaterialType.LINK.name,
                content = validated
            )
        )
    }

    suspend fun addTextMaterial(
        subjectId: Long,
        lectureId: Long?,
        title: String,
        body: String
    ): Long {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        require(cleanTitle.isNotEmpty() || cleanBody.isNotEmpty()) { "Enter a title or note content." }
        val finalTitle = cleanTitle.ifBlank { cleanBody.take(40) }
        val existing = dao.getAllMaterialsOnce()
        if (existing.any {
                it.subjectId == subjectId &&
                    it.lectureId == lectureId &&
                    it.materialType == MaterialType.TEXT &&
                    normalize(it.title) == normalize(finalTitle) &&
                    normalize(it.content) == normalize(cleanBody)
            }
        ) {
            throw DuplicateEntryException("This text item already exists here.")
        }
        return dao.insertMaterial(
            StudyMaterialEntity(
                subjectId = subjectId,
                lectureId = lectureId,
                title = finalTitle,
                type = MaterialType.TEXT.name,
                content = cleanBody
            )
        )
    }

    suspend fun updateMaterial(material: StudyMaterialEntity) {
        dao.updateMaterial(material)
    }

    suspend fun deleteMaterial(material: StudyMaterialEntity) {
        dao.deleteMaterial(material)
        cleanupMaterialFiles(listOf(material))
    }

    suspend fun deleteMaterialsByIds(materialIds: List<Long>) {
        if (materialIds.isEmpty()) return
        val targets = dao.getMaterialsByIdsOnce(materialIds)
        dao.deleteMaterialsByIds(materialIds)
        cleanupMaterialFiles(targets)
    }

    private suspend fun cleanupMaterialFiles(materials: List<StudyMaterialEntity>) {
        materials.forEach { mat ->
            if (mat.materialType == MaterialType.PDF || mat.materialType == MaterialType.IMAGE) {
                fileStorage.deleteLocalFile(mat.content)
            }
        }
    }

    fun openFileExternally(path: String, mimeType: String): Boolean =
        fileStorage.openFileExternally(path, mimeType)

    fun openWebLink(url: String): Boolean = fileStorage.openWebLink(url)

    // ---- Excel / CSV Import with Duplicate Prevention ----

    suspend fun importSpreadsheet(uri: Uri): ImportSummary {
        val fileName = fileStorage.getDisplayName(uri, "schedule.xlsx")
        val parsed = importer.parseUri(uri, fileName)
        return importParsedSpreadsheet(parsed, fileName, isDriveSync = false)
    }

    internal suspend fun importParsedSpreadsheet(
        parsed: ParsedSpreadsheet,
        fileName: String,
        isDriveSync: Boolean = false
    ): ImportSummary {
        val existingSubjects = dao.getAllSubjectsOnce().toMutableList()
        val subjectMap = existingSubjects.associateBy { normalize(it.name) }.toMutableMap()
        val subjectIdToNormName = existingSubjects.associate { it.id to normalize(it.name) }.toMutableMap()

        var createdSubjects = 0
        var nextSortOrder = (existingSubjects.maxOfOrNull { it.sortOrder } ?: -1) + 1
        var colorCursor = existingSubjects.size

        suspend fun getOrCreateSubject(rawSubjectName: String): SubjectEntity {
            val clean = rawSubjectName.trim()
            val subjNorm = normalize(clean)
            return subjectMap[subjNorm] ?: run {
                val assignedColor = colorCursor % 8
                val assignedOrder = nextSortOrder
                val newId = dao.insertSubject(
                    SubjectEntity(
                        name = clean,
                        colorIndex = assignedColor,
                        sortOrder = assignedOrder
                    )
                )
                colorCursor++
                nextSortOrder++
                createdSubjects++
                val created = SubjectEntity(
                    id = newId,
                    name = clean,
                    colorIndex = assignedColor,
                    sortOrder = assignedOrder
                )
                subjectMap[subjNorm] = created
                subjectIdToNormName[newId] = subjNorm
                created
            }
        }

        val existingLectures = dao.getAllLecturesOnce()
        val existingMaterials = dao.getAllMaterialsOnce()

        if (!isDriveSync) {
            // Standard local file import: strict duplicate prevention + attach new materials
            val existingByKey = HashMap<String, LectureEntity>(existingLectures.size + parsed.rows.size)
            for (lec in existingLectures) {
                val subjNorm = subjectIdToNormName[lec.subjectId] ?: continue
                existingByKey[lectureDedupKey(subjNorm, normalize(lec.name), lec.week, normalize(lec.day))] = lec
            }

            val existingMaterialKeys = HashSet<String>(existingMaterials.size + parsed.rows.size)
            for (mat in existingMaterials) {
                existingMaterialKeys.add(
                    materialDedupKey(
                        subjectId = mat.subjectId,
                        lectureId = mat.lectureId,
                        type = mat.materialType,
                        title = normalize(mat.title),
                        content = normalize(mat.content)
                    )
                )
                if (mat.materialType == MaterialType.LINK) {
                    existingMaterialKeys.add(
                        linkContentDedupKey(mat.subjectId, mat.lectureId, normalize(mat.content))
                    )
                }
            }

            var skippedDuplicates = 0
            val toInsertLectures = mutableListOf<LectureEntity>()
            val pendingNewLectureMaterials = mutableListOf<MutableList<ImportedMaterial>>()
            val pendingIndexByKey = HashMap<String, Int>()
            val toInsertMaterials = mutableListOf<StudyMaterialEntity>()

            fun queueMaterialsIfNew(
                subjectId: Long,
                lectureId: Long,
                materials: List<ImportedMaterial>
            ) {
                for (mat in materials) {
                    val normTitle = normalize(mat.title)
                    val normContent = normalize(mat.content)
                    val fullKey = materialDedupKey(subjectId, lectureId, mat.type, normTitle, normContent)
                    val linkKey = if (mat.type == MaterialType.LINK) {
                        linkContentDedupKey(subjectId, lectureId, normContent)
                    } else null

                    if (fullKey in existingMaterialKeys || (linkKey != null && linkKey in existingMaterialKeys)) {
                        continue
                    }
                    existingMaterialKeys.add(fullKey)
                    if (linkKey != null) existingMaterialKeys.add(linkKey)

                    toInsertMaterials.add(
                        StudyMaterialEntity(
                            subjectId = subjectId,
                            lectureId = lectureId,
                            title = mat.title.trim(),
                            type = mat.type.name,
                            content = mat.content.trim(),
                            isSyncedFromDrive = false
                        )
                    )
                }
            }

            for (row in parsed.rows) {
                val subjNorm = normalize(row.subject)
                val lecNorm = normalize(row.lectureName)
                val dayNorm = normalize(row.day)
                val dedupKey = lectureDedupKey(subjNorm, lecNorm, row.week, dayNorm)

                val existingLecture = existingByKey[dedupKey]
                if (existingLecture != null) {
                    skippedDuplicates++
                    if (row.materials.isNotEmpty()) {
                        if (existingLecture.id > 0L) {
                            queueMaterialsIfNew(existingLecture.subjectId, existingLecture.id, row.materials)
                        } else {
                            pendingIndexByKey[dedupKey]?.let { idx ->
                                pendingNewLectureMaterials[idx].addAll(row.materials)
                            }
                        }
                    }
                    continue
                }

                val subjectEntity = getOrCreateSubject(row.subject)
                val newLecture = LectureEntity(
                    subjectId = subjectEntity.id,
                    name = row.lectureName.trim(),
                    week = row.week,
                    day = row.day.trim(),
                    type = row.type.name,
                    status = StudyStatus.NOT_STUDIED.name
                )
                existingByKey[dedupKey] = newLecture
                pendingIndexByKey[dedupKey] = toInsertLectures.size
                toInsertLectures.add(newLecture)
                pendingNewLectureMaterials.add(row.materials.toMutableList())
            }

            if (toInsertLectures.isNotEmpty()) {
                val insertedIds = dao.insertLectures(toInsertLectures)
                insertedIds.forEachIndexed { idx, lectureId ->
                    val lec = toInsertLectures[idx]
                    val mats = pendingNewLectureMaterials[idx]
                    if (mats.isNotEmpty()) {
                        queueMaterialsIfNew(lec.subjectId, lectureId, mats)
                    }
                }
            }

            if (toInsertMaterials.isNotEmpty()) {
                dao.insertMaterials(toInsertMaterials)
            }

            return ImportSummary(
                importedLectures = toInsertLectures.size,
                updatedLectures = 0,
                importedMaterials = toInsertMaterials.size,
                updatedMaterials = 0,
                skippedDuplicates = skippedDuplicates,
                createdSubjects = createdSubjects,
                skippedInvalidRows = parsed.skippedInvalidRows,
                fileName = fileName
            )
        }

        // ---- Parent Google Drive Sync Mode ----
        // Reflects edits to lectures (name, subject, week, day, type) and Drive-sourced materials
        // WITHOUT ever overwriting personal notes (lecture.notes), study statuses (lecture.status),
        // or user-added materials (isSyncedFromDrive == false).

        val now = System.currentTimeMillis()

        // Deduplicate rows within the incoming spreadsheet itself (merging materials if repeated)
        val mergedRows = mutableListOf<ImportedLectureRow>()
        val seenIncomingIdx = HashMap<String, Int>(parsed.rows.size)
        var skippedInFileDuplicates = 0
        for (row in parsed.rows) {
            val key = lectureDedupKey(
                normalize(row.subject),
                normalize(row.lectureName),
                row.week,
                normalize(row.day)
            )
            val prevIdx = seenIncomingIdx[key]
            if (prevIdx != null) {
                skippedInFileDuplicates++
                if (row.materials.isNotEmpty()) {
                    val prev = mergedRows[prevIdx]
                    mergedRows[prevIdx] = prev.copy(materials = prev.materials + row.materials)
                }
            } else {
                seenIncomingIdx[key] = mergedRows.size
                mergedRows.add(row)
            }
        }

        val unclaimedLectures = existingLectures.associateBy { it.id }.toMutableMap()
        val matchedPairs = mutableListOf<Pair<ImportedLectureRow, LectureEntity>>()
        val unmatchedAfterPass1 = mutableListOf<ImportedLectureRow>()

        // Pass 1: Exact match on (subject, lectureName, week, day)
        val exactLookup = HashMap<String, MutableList<LectureEntity>>()
        for (lec in existingLectures) {
            val subjNorm = subjectIdToNormName[lec.subjectId] ?: continue
            val key = lectureDedupKey(subjNorm, normalize(lec.name), lec.week, normalize(lec.day))
            exactLookup.getOrPut(key) { mutableListOf() }.add(lec)
        }

        for (row in mergedRows) {
            val key = lectureDedupKey(
                normalize(row.subject),
                normalize(row.lectureName),
                row.week,
                normalize(row.day)
            )
            val candidates = exactLookup[key]
            val match = candidates?.firstOrNull { it.id in unclaimedLectures }
            if (match != null) {
                unclaimedLectures.remove(match.id)
                matchedPairs.add(row to match)
            } else {
                unmatchedAfterPass1.add(row)
            }
        }

        // Pass 2: Match edited lectures while preserving notes & study status
        val stillUnmatchedAfter2A = mutableListOf<ImportedLectureRow>()

        // Pass 2A: Same (subject, lectureName) — lecture moved to a new week/day or type changed
        for (row in unmatchedAfterPass1) {
            val rowSubjNorm = normalize(row.subject)
            val rowLecNorm = normalize(row.lectureName)
            val match = unclaimedLectures.values.firstOrNull { lec ->
                subjectIdToNormName[lec.subjectId] == rowSubjNorm &&
                    normalize(lec.name) == rowLecNorm
            }
            if (match != null) {
                unclaimedLectures.remove(match.id)
                matchedPairs.add(row to match)
            } else {
                stillUnmatchedAfter2A.add(row)
            }
        }

        // Pass 2B: Same driveRowIndex — lecture renamed or moved to another subject on the same row
        val stillUnmatchedAfter2B = mutableListOf<ImportedLectureRow>()
        for (row in stillUnmatchedAfter2A) {
            val match = if (row.rowIndex > 0) {
                unclaimedLectures.values.firstOrNull { it.driveRowIndex == row.rowIndex }
            } else null
            if (match != null) {
                unclaimedLectures.remove(match.id)
                matchedPairs.add(row to match)
            } else {
                stillUnmatchedAfter2B.add(row)
            }
        }

        // Pass 2C: Unique (subject, week, day) slot fallback for lectures imported prior to driveRowIndex
        val remainingSlotCounts = stillUnmatchedAfter2B.groupingBy { row ->
            "${normalize(row.subject)}||w${row.week}||${normalize(row.day)}"
        }.eachCount()

        val brandNewRows = mutableListOf<ImportedLectureRow>()
        for (row in stillUnmatchedAfter2B) {
            val slotKey = "${normalize(row.subject)}||w${row.week}||${normalize(row.day)}"
            val slotMatches = if (row.day.isNotBlank() && remainingSlotCounts[slotKey] == 1) {
                unclaimedLectures.values.filter { lec ->
                    lec.driveRowIndex == null &&
                        subjectIdToNormName[lec.subjectId] == normalize(row.subject) &&
                        lec.week == row.week &&
                        normalize(lec.day) == normalize(row.day)
                }
            } else emptyList()

            if (slotMatches.size == 1) {
                val match = slotMatches.first()
                unclaimedLectures.remove(match.id)
                matchedPairs.add(row to match)
            } else {
                brandNewRows.add(row)
            }
        }

        // Reconcile matched lectures + their Drive-sourced materials
        val materialsByLecture = existingMaterials
            .filter { it.lectureId != null }
            .groupBy { it.lectureId!! }

        val lecturesToUpdate = mutableListOf<LectureEntity>()
        val materialsToUpdate = mutableListOf<StudyMaterialEntity>()
        val materialsToInsert = mutableListOf<StudyMaterialEntity>()
        val materialIdsToDelete = mutableListOf<Long>()

        var updatedLecturesCount = 0
        var unchangedMatchedLectures = 0
        var updatedMaterialsCount = 0

        for ((row, existing) in matchedPairs) {
            val targetSubject = getOrCreateSubject(row.subject)
            val cleanName = row.lectureName.trim()
            val cleanDay = row.day.trim()
            val cleanType = row.type.name
            val resolvedRowIndex = row.rowIndex.takeIf { it > 0 } ?: existing.driveRowIndex

            val visibleChanged = existing.subjectId != targetSubject.id ||
                existing.name != cleanName ||
                existing.week != row.week ||
                existing.day != cleanDay ||
                existing.type != cleanType

            val needsMetadataSave = visibleChanged || existing.driveRowIndex != resolvedRowIndex

            if (needsMetadataSave) {
                // Explicitly preserve personal notes, study status, and high-yield flag!
                lecturesToUpdate.add(
                    existing.copy(
                        subjectId = targetSubject.id,
                        name = cleanName,
                        week = row.week,
                        day = cleanDay,
                        type = cleanType,
                        status = existing.status,
                        notes = existing.notes,
                        isFlagged = existing.isFlagged,
                        driveRowIndex = resolvedRowIndex,
                        updatedAt = if (visibleChanged) now else existing.updatedAt
                    )
                )
            }
            if (visibleChanged) {
                updatedLecturesCount++
            } else {
                unchangedMatchedLectures++
            }

            // Reconcile materials for this lecture
            val lecMaterials = materialsByLecture[existing.id].orEmpty()
            val userMaterials = lecMaterials.filter { !it.isSyncedFromDrive }
            val driveMaterials = lecMaterials.filter { it.isSyncedFromDrive }

            // Deduplicate incoming materials for this row
            val incomingMaterials = buildList {
                val seenKeys = HashSet<String>()
                for (mat in row.materials) {
                    val normTitle = normalize(mat.title)
                    val normContent = normalize(mat.content)
                    val key = "${mat.type.name}||$normTitle||$normContent"
                    val linkKey = if (mat.type == MaterialType.LINK) "LINK||$normContent" else null
                    if (key in seenKeys || (linkKey != null && linkKey in seenKeys)) continue
                    seenKeys.add(key)
                    if (linkKey != null) seenKeys.add(linkKey)
                    add(mat)
                }
            }

            val claimedIncomingIndices = HashSet<Int>()
            val remainingDriveMaterials = driveMaterials.toMutableList()

            // Keep user-added materials completely safe (only sync their subjectId if lecture moved subject,
            // and avoid duplicating if the exact same item already exists from pre-v2 import).
            for (userMat in userMaterials) {
                val matchedIncomingIdx = incomingMaterials.indexOfFirst { incoming ->
                    val sameType = userMat.materialType == incoming.type
                    val sameContent = normalize(userMat.content) == normalize(incoming.content)
                    val sameTitle = normalize(userMat.title) == normalize(incoming.title)
                    val isUnlinkedTextPlaceholderForLink =
                        userMat.materialType == MaterialType.TEXT &&
                            incoming.type == MaterialType.LINK &&
                            sameTitle &&
                            normalize(userMat.content) == normalize(userMat.title)
                    (sameType && sameTitle && sameContent) ||
                        (userMat.materialType == MaterialType.LINK && incoming.type == MaterialType.LINK && sameContent) ||
                        isUnlinkedTextPlaceholderForLink
                }
                if (matchedIncomingIdx >= 0) {
                    claimedIncomingIndices.add(matchedIncomingIdx)
                    val incoming = incomingMaterials[matchedIncomingIdx]
                    val changed = userMat.title != incoming.title.trim() ||
                        userMat.type != incoming.type.name ||
                        userMat.content != incoming.content.trim()
                    // Upgrade pre-v2 sheet-matched material to Drive-managed so future edits in Drive update it
                    materialsToUpdate.add(
                        userMat.copy(
                            subjectId = targetSubject.id,
                            title = incoming.title.trim(),
                            type = incoming.type.name,
                            content = incoming.content.trim(),
                            isSyncedFromDrive = true
                        )
                    )
                    if (changed) updatedMaterialsCount++
                } else if (userMat.subjectId != targetSubject.id) {
                    // Lecture moved to a different subject; keep user's personal material attached to same lecture
                    materialsToUpdate.add(userMat.copy(subjectId = targetSubject.id))
                }
            }

            // Match existing Drive-managed materials against unclaimed incoming materials (exact match first)
            val unmatchedDrive = mutableListOf<StudyMaterialEntity>()
            for (driveMat in remainingDriveMaterials) {
                val exactIdx = incomingMaterials.indices.firstOrNull { idx ->
                    if (idx in claimedIncomingIndices) return@firstOrNull false
                    val inc = incomingMaterials[idx]
                    driveMat.materialType == inc.type &&
                        normalize(driveMat.title) == normalize(inc.title) &&
                        normalize(driveMat.content) == normalize(inc.content)
                }
                if (exactIdx != null) {
                    claimedIncomingIndices.add(exactIdx)
                    val inc = incomingMaterials[exactIdx]
                    if (driveMat.subjectId != targetSubject.id ||
                        driveMat.title != inc.title.trim() ||
                        driveMat.content != inc.content.trim()
                    ) {
                        materialsToUpdate.add(
                            driveMat.copy(
                                subjectId = targetSubject.id,
                                title = inc.title.trim(),
                                content = inc.content.trim()
                            )
                        )
                    }
                } else {
                    unmatchedDrive.add(driveMat)
                }
            }

            // Match remaining Drive-managed materials by same LINK URL (title edited in Drive)
            val stillUnmatchedDrive = mutableListOf<StudyMaterialEntity>()
            for (driveMat in unmatchedDrive) {
                val sameUrlIdx = if (driveMat.materialType == MaterialType.LINK) {
                    incomingMaterials.indices.firstOrNull { idx ->
                        if (idx in claimedIncomingIndices) return@firstOrNull false
                        val inc = incomingMaterials[idx]
                        inc.type == MaterialType.LINK &&
                            normalize(driveMat.content) == normalize(inc.content)
                    }
                } else null

                if (sameUrlIdx != null) {
                    claimedIncomingIndices.add(sameUrlIdx)
                    val inc = incomingMaterials[sameUrlIdx]
                    materialsToUpdate.add(
                        driveMat.copy(
                            subjectId = targetSubject.id,
                            title = inc.title.trim(),
                            content = inc.content.trim()
                        )
                    )
                    updatedMaterialsCount++
                } else {
                    stillUnmatchedDrive.add(driveMat)
                }
            }

            // Pair remaining changed Drive-managed materials 1-to-1 with remaining new incoming materials (edit in place)
            val remainingIncoming = incomingMaterials.indices
                .filter { it !in claimedIncomingIndices }
                .map { incomingMaterials[it] }
                .toMutableList()

            for (driveMat in stillUnmatchedDrive) {
                if (remainingIncoming.isNotEmpty()) {
                    // Prefer matching type if available, else take first
                    val pickIdx = remainingIncoming.indexOfFirst { it.type == driveMat.materialType }
                        .takeIf { it >= 0 } ?: 0
                    val replacement = remainingIncoming.removeAt(pickIdx)
                    materialsToUpdate.add(
                        driveMat.copy(
                            subjectId = targetSubject.id,
                            title = replacement.title.trim(),
                            type = replacement.type.name,
                            content = replacement.content.trim(),
                            isSyncedFromDrive = true
                        )
                    )
                    updatedMaterialsCount++
                } else {
                    // Drive material was removed or cleared back to TBD in the parent file
                    materialIdsToDelete.add(driveMat.id)
                    updatedMaterialsCount++
                }
            }

            // Insert any brand-new incoming materials from Drive
            for (newMat in remainingIncoming) {
                materialsToInsert.add(
                    StudyMaterialEntity(
                        subjectId = targetSubject.id,
                        lectureId = existing.id,
                        title = newMat.title.trim(),
                        type = newMat.type.name,
                        content = newMat.content.trim(),
                        isSyncedFromDrive = true
                    )
                )
            }
        }

        // Pass 3: Insert brand-new lectures from Drive
        val newLecturesToInsert = mutableListOf<LectureEntity>()
        val newLectureMaterialsList = mutableListOf<List<ImportedMaterial>>()
        for (row in brandNewRows) {
            val subjectEntity = getOrCreateSubject(row.subject)
            newLecturesToInsert.add(
                LectureEntity(
                    subjectId = subjectEntity.id,
                    name = row.lectureName.trim(),
                    week = row.week,
                    day = row.day.trim(),
                    type = row.type.name,
                    status = StudyStatus.NOT_STUDIED.name,
                    notes = "",
                    driveRowIndex = row.rowIndex.takeIf { it > 0 }
                )
            )
            newLectureMaterialsList.add(row.materials)
        }

        if (lecturesToUpdate.isNotEmpty()) {
            dao.updateLectures(lecturesToUpdate)
        }
        if (materialsToUpdate.isNotEmpty()) {
            dao.updateMaterials(materialsToUpdate)
        }
        if (materialIdsToDelete.isNotEmpty()) {
            dao.deleteMaterialsByIds(materialIdsToDelete)
        }
        if (newLecturesToInsert.isNotEmpty()) {
            val insertedIds = dao.insertLectures(newLecturesToInsert)
            insertedIds.forEachIndexed { idx, lectureId ->
                val lec = newLecturesToInsert[idx]
                val seenKeys = HashSet<String>()
                for (mat in newLectureMaterialsList[idx]) {
                    val key = "${mat.type.name}||${normalize(mat.title)}||${normalize(mat.content)}"
                    if (seenKeys.add(key)) {
                        materialsToInsert.add(
                            StudyMaterialEntity(
                                subjectId = lec.subjectId,
                                lectureId = lectureId,
                                title = mat.title.trim(),
                                type = mat.type.name,
                                content = mat.content.trim(),
                                isSyncedFromDrive = true
                            )
                        )
                    }
                }
            }
        }
        if (materialsToInsert.isNotEmpty()) {
            dao.insertMaterials(materialsToInsert)
        }

        return ImportSummary(
            importedLectures = newLecturesToInsert.size,
            updatedLectures = updatedLecturesCount,
            importedMaterials = materialsToInsert.size,
            updatedMaterials = updatedMaterialsCount,
            skippedDuplicates = unchangedMatchedLectures + skippedInFileDuplicates,
            createdSubjects = createdSubjects,
            skippedInvalidRows = parsed.skippedInvalidRows,
            fileName = fileName
        )
    }

    // ---- Google Drive / Sheets Auto-Sync ----

    suspend fun saveDriveSyncConfig(
        sheetUrl: String,
        label: String,
        autoSyncEnabled: Boolean,
        intervalHours: Int
    ) {
        GoogleDriveSheetFetcher.resolveShareUrl(sheetUrl)
        prefs.saveDriveSyncConfig(
            sheetUrl = sheetUrl,
            sheetLabel = label,
            autoSyncEnabled = autoSyncEnabled,
            intervalHours = intervalHours
        )
    }

    suspend fun disconnectDriveSync() {
        prefs.clearDriveSyncConfig()
    }

    suspend fun syncFromGoogleDrive(): ImportSummary {
        val config = prefs.driveSyncConfig.first()
        if (!config.isConnected) {
            throw IllegalStateException("No Google Drive sheet is connected yet.")
        }
        return try {
            val (downloaded, parsed) = driveFetcher.fetchAndParseSpreadsheet(
                rawShareUrl = config.sheetUrl,
                parse = { file -> importer.parseBytes(file.bytes, file.fileName) },
                hasHyperlinks = { sheet ->
                    sheet.rows.any { row -> row.materials.any { it.type == MaterialType.LINK } }
                },
                needsSupplement = { sheet ->
                    sheet.rows.any { row -> row.materials.any { it.type == MaterialType.TEXT } }
                },
                merge = { primary, supplement ->
                    importer.mergeParsedSpreadsheets(primary, supplement)
                }
            )
            val summary = importParsedSpreadsheet(parsed, downloaded.fileName, isDriveSync = true)
            val parts = buildList {
                if (summary.importedLectures > 0) add("+${summary.importedLectures} lectures")
                if (summary.updatedLectures > 0) add("~${summary.updatedLectures} lectures updated")
                if (summary.importedMaterials > 0) add("+${summary.importedMaterials} materials")
                if (summary.updatedMaterials > 0) add("~${summary.updatedMaterials} materials updated")
            }
            val summaryText = if (parts.isEmpty()) "Up to date" else parts.joinToString(", ")
            val inferredLabel = downloaded.fileName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim()
                .takeIf { it.isNotBlank() && !it.equals("Google Sheet", ignoreCase = true) && !it.equals("Drive Sheet", ignoreCase = true) }

            prefs.recordDriveSyncSuccess(
                syncedAtMillis = System.currentTimeMillis(),
                summaryText = summaryText,
                inferredLabel = inferredLabel
            )
            summary
        } catch (e: Exception) {
            prefs.recordDriveSyncError(e.message ?: "Could not sync from Google Drive.")
            throw e
        }
    }

    // ---- Preferences ----

    suspend fun setExamCountdown(title: String, examDateMillis: Long?) =
        prefs.setExamCountdown(title, examDateMillis)

    suspend fun clearExamDate() = prefs.clearExamDate()
    suspend fun setLectureSort(option: LectureSortOption) = prefs.setLectureSort(option)
    suspend fun setSubjectSort(option: SubjectSortOption) = prefs.setSubjectSort(option)
    suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)
    suspend fun setAppLanguage(language: AppLanguage) = prefs.setAppLanguage(language)

    fun normalize(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun lectureDedupKey(
        normalizedSubject: String,
        normalizedLecture: String,
        week: Int,
        normalizedDay: String
    ): String = "$normalizedSubject||$normalizedLecture||w$week||$normalizedDay"

    private fun materialDedupKey(
        subjectId: Long,
        lectureId: Long?,
        type: MaterialType,
        title: String,
        content: String
    ): String = "$subjectId||${lectureId ?: -1L}||${type.name}||$title||$content"

    private fun linkContentDedupKey(
        subjectId: Long,
        lectureId: Long?,
        content: String
    ): String = "$subjectId||${lectureId ?: -1L}||LINK_URL||$content"
}
