package com.example.data.model

data class SubjectWithStats(
    val subject: SubjectEntity,
    val totalLectures: Int,
    val studiedCount: Int,
    val revisedCount: Int,
    val materialCount: Int,
    val flaggedCount: Int = 0
) {
    val notStudiedCount: Int get() = (totalLectures - studiedCount - revisedCount).coerceAtLeast(0)
    val completedCount: Int get() = studiedCount + revisedCount
    val completionFraction: Float
        get() = if (totalLectures == 0) 0f else completedCount.toFloat() / totalLectures.toFloat()
    val revisedFraction: Float
        get() = if (totalLectures == 0) 0f else revisedCount.toFloat() / totalLectures.toFloat()
}

data class LectureItem(
    val lecture: LectureEntity,
    val subjectName: String,
    val subjectColorIndex: Int,
    val materialCount: Int
)

enum class FocusReason {
    FLAGGED,
    NEXT_UP,
    READY_TO_REVISE
}

data class FocusSuggestion(
    val item: LectureItem,
    val reason: FocusReason
)

data class MaterialItem(
    val material: StudyMaterialEntity,
    val subjectName: String,
    val subjectColorIndex: Int,
    val lectureName: String?
)

data class OverallProgress(
    val total: Int,
    val notStudied: Int,
    val studied: Int,
    val revised: Int
) {
    val completed: Int get() = studied + revised
    val completedFraction: Float get() = if (total == 0) 0f else completed.toFloat() / total.toFloat()
    val revisedFraction: Float get() = if (total == 0) 0f else revised.toFloat() / total.toFloat()
    val studiedFraction: Float get() = if (total == 0) 0f else studied.toFloat() / total.toFloat()
}

data class ExamCountdownState(
    val title: String = "Block Exam",
    val examDateMillis: Long? = null
)

data class DriveSyncConfig(
    val sheetUrl: String = "",
    val sheetLabel: String = "",
    val autoSyncEnabled: Boolean = true,
    val autoSyncIntervalHours: Int = 0, // 0 = Every app open (15m cooldown), 6 = Every 6h, 24 = Daily
    val lastSyncMillis: Long? = null,
    val lastSyncSummary: String = "",
    val lastSyncError: String? = null
) {
    val isConnected: Boolean get() = sheetUrl.isNotBlank()
    val displayLabel: String get() = sheetLabel.ifBlank { "Google Drive Sheet" }
}

data class ImportSummary(
    val importedLectures: Int,
    val updatedLectures: Int = 0,
    val importedMaterials: Int = 0,
    val updatedMaterials: Int = 0,
    val skippedDuplicates: Int,
    val createdSubjects: Int,
    val skippedInvalidRows: Int,
    val fileName: String
) {
    val hasAnyChanges: Boolean
        get() = importedLectures > 0 || updatedLectures > 0 || importedMaterials > 0 || updatedMaterials > 0
}

data class SearchResults(
    val query: String = "",
    val subjects: List<SubjectWithStats> = emptyList(),
    val lectures: List<LectureItem> = emptyList(),
    val notesMatches: List<LectureItem> = emptyList(),
    val materials: List<MaterialItem> = emptyList()
) {
    val totalCount: Int get() = subjects.size + lectures.size + notesMatches.size + materials.size
    val isEmpty: Boolean get() = totalCount == 0
}
