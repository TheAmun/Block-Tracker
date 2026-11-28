package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.importer.SpreadsheetImporter
import com.example.data.local.BlockTrackerDatabase
import com.example.data.local.FileStorageHelper
import com.example.data.local.PreferencesStore
import com.example.data.model.AppLanguage
import com.example.data.model.MaterialType
import com.example.data.model.SessionType
import com.example.data.model.StudyStatus
import com.example.data.repository.BlockTrackerRepository
import com.example.ui.theme.AppStrings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriveEditSyncTest {

    private lateinit var context: Context
    private lateinit var db: BlockTrackerDatabase
    private lateinit var repository: BlockTrackerRepository
    private lateinit var importer: SpreadsheetImporter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BlockTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        importer = SpreadsheetImporter(context)
        repository = BlockTrackerRepository(
            dao = db.blockTrackerDao(),
            prefs = PreferencesStore(context),
            fileStorage = FileStorageHelper(context),
            importer = importer
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `drive sync reflects lecture and material edits without touching personal notes or user materials`() = runBlocking {
        // 1. Initial sync from parent Google Drive CSV
        val initialCsv = """
            Week,Day,Subject,Lecture Name,Type,Material
            1,Sunday,Anatomy,Heart Chambers,Lecture,https://drive.google.com/file/d/old_slides/view
            1,Monday,Physiology,Cardiac Cycle,Lecture,https://drive.google.com/file/d/cycle_v1/view
            2,Tuesday,Pathology,Valvular Disease,Lab,TBD
        """.trimIndent()

        val firstParsed = importer.parseBytes(initialCsv.toByteArray(Charsets.UTF_8), "Block2.csv")
        val firstSummary = repository.importParsedSpreadsheet(firstParsed, "Block2.csv", isDriveSync = true)

        assertEquals(3, firstSummary.importedLectures)
        assertEquals(0, firstSummary.updatedLectures)
        assertEquals(2, firstSummary.importedMaterials)

        // 2. Student adds personal notes, updates study statuses, and attaches personal materials
        val initialLectures = db.blockTrackerDao().getAllLecturesOnce()
        val heartLecture = initialLectures.first { it.name == "Heart Chambers" }
        val cycleLecture = initialLectures.first { it.name == "Cardiac Cycle" }
        val valveLecture = initialLectures.first { it.name == "Valvular Disease" }

        val personalHeartNote = "Professor emphasized papillary muscles & chordae tendineae!\n• [Nov 28, 9:00 AM] Pomodoro #1 — 25 min"
        val personalCycleNote = "Remember Wiggers diagram pressure crossings."
        val personalValveNote = "Aortic stenosis = crescendo-decrescendo systolic murmur."

        repository.updateLectureNotes(heartLecture.id, personalHeartNote)
        repository.setLectureStatus(heartLecture.id, StudyStatus.REVISED)
        repository.setLectureFlagged(heartLecture.id, true)

        repository.updateLectureNotes(cycleLecture.id, personalCycleNote)
        repository.setLectureStatus(cycleLecture.id, StudyStatus.STUDIED)

        repository.updateLectureNotes(valveLecture.id, personalValveNote)

        // Student manually adds a personal text note & personal link to Heart Chambers
        repository.addTextMaterial(
            subjectId = heartLecture.subjectId,
            lectureId = heartLecture.id,
            title = "My Personal Mnemonic",
            body = "Try Pulling My Aorta (Tricuspid, Pulmonary, Mitral, Aortic)"
        )
        repository.addLinkMaterial(
            subjectId = heartLecture.subjectId,
            lectureId = heartLecture.id,
            title = "My Favorite Osmosis Video",
            rawUrl = "https://osmosis.org/learn/heart-chambers"
        )

        // 3. Parent Google Drive file is edited:
        //    - Row 1 ("Heart Chambers"): renamed to "Heart Chambers & Valves", moved to Day="Wednesday", Week=2, Type=Lab,
        //      and its Drive link URL is updated to new_slides_v2.
        //    - Row 2 ("Cardiac Cycle"): moved to Subject="Cardiology", Drive material cleared back to TBD.
        //    - Row 3 ("Valvular Disease"): unchanged lecture metadata, but TBD replaced with an actual Drive link.
        //    - Row 4: brand new lecture added.
        val updatedCsv = """
            Week,Day,Subject,Lecture Name,Type,Material
            2,Wednesday,Anatomy,Heart Chambers & Valves,Lab,https://drive.google.com/file/d/new_slides_v2/view
            1,Monday,Cardiology,Cardiac Cycle,Lecture,TBD
            2,Tuesday,Pathology,Valvular Disease,Lab,https://drive.google.com/file/d/valves_notes/view
            3,Thursday,Pharmacology,Antiarrhythmics,Lecture,https://drive.google.com/file/d/antiarr/view
        """.trimIndent()

        val secondParsed = importer.parseBytes(updatedCsv.toByteArray(Charsets.UTF_8), "Block2.csv")
        val secondSummary = repository.importParsedSpreadsheet(secondParsed, "Block2.csv", isDriveSync = true)

        assertEquals(1, secondSummary.importedLectures) // Antiarrhythmics
        assertEquals(2, secondSummary.updatedLectures) // Heart Chambers & Valves + Cardiac Cycle (subject moved)
        assertTrue(secondSummary.updatedMaterials >= 2) // old_slides updated to new_slides_v2, cycle_v1 removed

        val allSubjects = db.blockTrackerDao().getAllSubjectsOnce().associateBy { it.id }
        val updatedLectures = db.blockTrackerDao().getAllLecturesOnce()
        assertEquals(4, updatedLectures.size)

        // Verify Row 1 updated in place WITHOUT losing notes, status, or personal materials
        val updatedHeart = updatedLectures.first { it.id == heartLecture.id }
        assertEquals("Heart Chambers & Valves", updatedHeart.name)
        assertEquals(2, updatedHeart.week)
        assertEquals("Wednesday", updatedHeart.day)
        assertEquals(SessionType.LAB, updatedHeart.sessionType)
        assertEquals(StudyStatus.REVISED, updatedHeart.studyStatus)
        assertEquals(personalHeartNote, updatedHeart.notes)
        assertTrue(updatedHeart.isFlagged)

        val heartMaterials = db.blockTrackerDao().getAllMaterialsOnce().filter { it.lectureId == heartLecture.id }
        assertEquals(3, heartMaterials.size)
        // Drive material was updated to v2 URL
        assertTrue(heartMaterials.any { it.isSyncedFromDrive && it.content == "https://drive.google.com/file/d/new_slides_v2/view" })
        assertFalse(heartMaterials.any { it.content.contains("old_slides") })
        // Personal materials were completely untouched
        assertTrue(heartMaterials.any { !it.isSyncedFromDrive && it.title == "My Personal Mnemonic" })
        assertTrue(heartMaterials.any { !it.isSyncedFromDrive && it.content == "https://osmosis.org/learn/heart-chambers" })

        // Verify Row 2 moved to Cardiology, Drive link removed (cleared to TBD), personal note & status preserved
        val updatedCycle = updatedLectures.first { it.id == cycleLecture.id }
        assertEquals("Cardiology", allSubjects[updatedCycle.subjectId]?.name)
        assertEquals(StudyStatus.STUDIED, updatedCycle.studyStatus)
        assertEquals(personalCycleNote, updatedCycle.notes)
        val cycleMaterials = db.blockTrackerDao().getAllMaterialsOnce().filter { it.lectureId == cycleLecture.id }
        assertTrue(cycleMaterials.isEmpty())

        // Verify Row 3 gained the new Drive link & kept personal notes
        val updatedValve = updatedLectures.first { it.id == valveLecture.id }
        assertEquals(personalValveNote, updatedValve.notes)
        val valveMaterials = db.blockTrackerDao().getAllMaterialsOnce().filter { it.lectureId == valveLecture.id }
        assertEquals(1, valveMaterials.size)
        assertEquals("https://drive.google.com/file/d/valves_notes/view", valveMaterials.first().content)
        assertTrue(valveMaterials.first().isSyncedFromDrive)
    }

    @Test
    fun `switching language to Arabic translates UI strings without altering stored study material`() = runBlocking {
        // Store English study data
        val subjId = repository.addSubject("Anatomy")
        val lecId = repository.addLecture(
            subjectId = subjId,
            name = "Brachial Plexus",
            week = 1,
            day = "Sunday",
            type = SessionType.LECTURE
        )
        repository.updateLectureNotes(lecId, "Roots, Trunks, Divisions, Cords, Branches")
        repository.addTextMaterial(
            subjectId = subjId,
            lectureId = lecId,
            title = "Nerve Injury Pearl",
            body = "Erb-Duchenne palsy affects C5-C6 (Waiter's tip)."
        )

        // Toggle language to Arabic
        repository.setAppLanguage(AppLanguage.ARABIC)
        val currentLang = repository.appLanguage.first()
        assertEquals(AppLanguage.ARABIC, currentLang)

        val en = AppStrings.forLanguage(AppLanguage.ENGLISH)
        val ar = AppStrings.forLanguage(AppLanguage.ARABIC)

        // UI strings are translated to Arabic and toggle switch shows AR / EN
        assertEquals("AR", AppLanguage.ENGLISH.toggleLabel)
        assertEquals("EN", AppLanguage.ARABIC.toggleLabel)
        assertEquals("Home", en.navHome)
        assertEquals("الرئيسية", ar.navHome)
        assertEquals("المواد", ar.navSubjects)
        assertEquals("التقدم", ar.navProgress)
        assertEquals("الملفات", ar.navMaterial)
        assertEquals("لم تُدرس", ar.statusNotStudied)
        assertEquals("دُرست", ar.statusStudied)
        assertEquals("رُوجعت", ar.statusRevised)

        // Stored study material & notes are completely untouched
        val storedSubject = db.blockTrackerDao().getAllSubjectsOnce().single()
        val storedLecture = db.blockTrackerDao().getLectureByIdOnce(lecId)
        val storedMaterial = db.blockTrackerDao().getAllMaterialsOnce().single()

        assertEquals("Anatomy", storedSubject.name)
        assertNotNull(storedLecture)
        assertEquals("Brachial Plexus", storedLecture!!.name)
        assertEquals("Sunday", storedLecture.day)
        assertEquals("Roots, Trunks, Divisions, Cords, Branches", storedLecture.notes)
        assertEquals("Nerve Injury Pearl", storedMaterial.title)
        assertEquals("Erb-Duchenne palsy affects C5-C6 (Waiter's tip).", storedMaterial.content)
        assertEquals(MaterialType.TEXT, storedMaterial.materialType)

        // Switch back to English cleanly
        repository.setAppLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, repository.appLanguage.first())
    }

    @Test
    fun `migration 1 to 2 preserves existing lectures, notes, and materials`() = runBlocking {
        val dbName = "migration_test_v1_to_v2.db"
        context.deleteDatabase(dbName)

        // Create a genuine v1 database schema manually via SupportSQLiteOpenHelper
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `subjects` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `name` TEXT NOT NULL,
                                `colorIndex` INTEGER NOT NULL,
                                `sortOrder` INTEGER NOT NULL,
                                `createdAt` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `lectures` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `subjectId` INTEGER NOT NULL,
                                `name` TEXT NOT NULL,
                                `week` INTEGER NOT NULL,
                                `day` TEXT NOT NULL,
                                `type` TEXT NOT NULL,
                                `status` TEXT NOT NULL,
                                `notes` TEXT NOT NULL,
                                `createdAt` INTEGER NOT NULL,
                                `updatedAt` INTEGER NOT NULL,
                                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_lectures_subjectId` ON `lectures` (`subjectId`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `materials` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `subjectId` INTEGER NOT NULL,
                                `lectureId` INTEGER,
                                `title` TEXT NOT NULL,
                                `type` TEXT NOT NULL,
                                `content` TEXT NOT NULL,
                                `fileName` TEXT,
                                `createdAt` INTEGER NOT NULL,
                                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                                FOREIGN KEY(`lectureId`) REFERENCES `lectures`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_materials_subjectId` ON `materials` (`subjectId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_materials_lectureId` ON `materials` (`lectureId`)")

                        db.execSQL("INSERT INTO subjects (id, name, colorIndex, sortOrder, createdAt) VALUES (1, 'Biochemistry', 0, 0, 1000)")
                        db.execSQL(
                            "INSERT INTO lectures (id, subjectId, name, week, day, type, status, notes, createdAt, updatedAt) " +
                                "VALUES (10, 1, 'Glycolysis', 1, 'Monday', 'LECTURE', 'REVISED', 'PFK-1 is rate-limiting!', 1000, 1000)"
                        )
                        db.execSQL(
                            "INSERT INTO materials (id, subjectId, lectureId, title, type, content, fileName, createdAt) " +
                                "VALUES (20, 1, 10, 'Pathway Summary', 'TEXT', 'Hexokinase vs Glucokinase', NULL, 1000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()

        // Open with Room v3 + MIGRATION_1_2 + MIGRATION_2_3
        val migratedDb = Room.databaseBuilder(context, BlockTrackerDatabase::class.java, dbName)
            .addMigrations(BlockTrackerDatabase.MIGRATION_1_2, BlockTrackerDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val lectures = migratedDb.blockTrackerDao().getAllLecturesOnce()
            val materials = migratedDb.blockTrackerDao().getAllMaterialsOnce()

            assertEquals(1, lectures.size)
            assertEquals("Glycolysis", lectures.first().name)
            assertEquals("PFK-1 is rate-limiting!", lectures.first().notes)
            assertEquals(StudyStatus.REVISED, lectures.first().studyStatus)
            assertNull(lectures.first().driveRowIndex)
            assertFalse(lectures.first().isFlagged)

            assertEquals(1, materials.size)
            assertEquals("Pathway Summary", materials.first().title)
            assertFalse(materials.first().isSyncedFromDrive)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
