package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.LectureEntity
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.SubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockTrackerDao {

    // Subjects
    @Query("SELECT * FROM subjects ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAllSubjectsOnce(): List<SubjectEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM subjects")
    suspend fun getMaxSubjectSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Update
    suspend fun updateSubjects(subjects: List<SubjectEntity>)

    @Delete
    suspend fun deleteSubject(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id IN (:ids)")
    suspend fun deleteSubjectsByIds(ids: List<Long>)

    // Lectures
    @Query("SELECT * FROM lectures ORDER BY week ASC, id ASC")
    fun observeLectures(): Flow<List<LectureEntity>>

    @Query("SELECT * FROM lectures")
    suspend fun getAllLecturesOnce(): List<LectureEntity>

    @Query("SELECT * FROM lectures WHERE id = :id LIMIT 1")
    fun observeLectureById(id: Long): Flow<LectureEntity?>

    @Query("SELECT * FROM lectures WHERE id = :id LIMIT 1")
    suspend fun getLectureByIdOnce(id: Long): LectureEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLecture(lecture: LectureEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLectures(lectures: List<LectureEntity>): List<Long>

    @Update
    suspend fun updateLecture(lecture: LectureEntity)

    @Update
    suspend fun updateLectures(lectures: List<LectureEntity>)

    @Query("UPDATE lectures SET status = :status, updatedAt = :updatedAt WHERE id = :lectureId")
    suspend fun updateLectureStatus(lectureId: Long, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE lectures SET status = :status, updatedAt = :updatedAt WHERE id IN (:lectureIds)")
    suspend fun updateLecturesStatusByIds(
        lectureIds: List<Long>,
        status: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE lectures SET subjectId = :subjectId, updatedAt = :updatedAt WHERE id IN (:lectureIds)")
    suspend fun updateLecturesSubjectByIds(
        lectureIds: List<Long>,
        subjectId: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE lectures SET notes = :notes, updatedAt = :updatedAt WHERE id = :lectureId")
    suspend fun updateLectureNotes(lectureId: Long, notes: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE lectures SET isFlagged = :isFlagged, updatedAt = :updatedAt WHERE id = :lectureId")
    suspend fun updateLectureFlagged(lectureId: Long, isFlagged: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Delete
    suspend fun deleteLecture(lecture: LectureEntity)

    @Query("DELETE FROM lectures WHERE id IN (:ids)")
    suspend fun deleteLecturesByIds(ids: List<Long>)

    // Study Materials
    @Query("SELECT * FROM materials ORDER BY createdAt DESC")
    fun observeMaterials(): Flow<List<StudyMaterialEntity>>

    @Query("SELECT * FROM materials")
    suspend fun getAllMaterialsOnce(): List<StudyMaterialEntity>

    @Query("SELECT * FROM materials WHERE lectureId = :lectureId ORDER BY createdAt DESC")
    fun observeMaterialsForLecture(lectureId: Long): Flow<List<StudyMaterialEntity>>

    @Query("SELECT * FROM materials WHERE subjectId = :subjectId")
    suspend fun getMaterialsBySubjectOnce(subjectId: Long): List<StudyMaterialEntity>

    @Query("SELECT * FROM materials WHERE subjectId IN (:subjectIds)")
    suspend fun getMaterialsBySubjectIdsOnce(subjectIds: List<Long>): List<StudyMaterialEntity>

    @Query("SELECT * FROM materials WHERE id IN (:ids)")
    suspend fun getMaterialsByIdsOnce(ids: List<Long>): List<StudyMaterialEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMaterial(material: StudyMaterialEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMaterials(materials: List<StudyMaterialEntity>): List<Long>

    @Update
    suspend fun updateMaterial(material: StudyMaterialEntity)

    @Update
    suspend fun updateMaterials(materials: List<StudyMaterialEntity>)

    @Delete
    suspend fun deleteMaterial(material: StudyMaterialEntity)

    @Query("DELETE FROM materials WHERE id IN (:ids)")
    suspend fun deleteMaterialsByIds(ids: List<Long>)
}
