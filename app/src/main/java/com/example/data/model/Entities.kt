package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val colorIndex: Int = 0,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "lectures",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["subjectId"])]
)
data class LectureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val subjectId: Long,
    val name: String,
    val week: Int = 1,
    val day: String = "",
    val type: String = SessionType.LECTURE.name,
    val status: String = StudyStatus.NOT_STUDIED.name,
    val notes: String = "",
    val isFlagged: Boolean = false,
    val driveRowIndex: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val sessionType: SessionType get() = SessionType.fromRaw(type)
    val studyStatus: StudyStatus get() = StudyStatus.fromString(status)
}

@Entity(
    tableName = "materials",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = LectureEntity::class,
            parentColumns = ["id"],
            childColumns = ["lectureId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["subjectId"]), Index(value = ["lectureId"])]
)
data class StudyMaterialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val subjectId: Long,
    val lectureId: Long? = null,
    val title: String,
    val type: String,
    val content: String,
    val fileName: String? = null,
    val isSyncedFromDrive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val materialType: MaterialType get() = MaterialType.fromString(type)
}
