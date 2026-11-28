package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.LectureEntity
import com.example.data.model.StudyMaterialEntity
import com.example.data.model.SubjectEntity

@Database(
    entities = [
        SubjectEntity::class,
        LectureEntity::class,
        StudyMaterialEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class BlockTrackerDatabase : RoomDatabase() {
    abstract fun blockTrackerDao(): BlockTrackerDao

    companion object {
        @Volatile
        private var INSTANCE: BlockTrackerDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lectures ADD COLUMN driveRowIndex INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE materials ADD COLUMN isSyncedFromDrive INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lectures ADD COLUMN isFlagged INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): BlockTrackerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BlockTrackerDatabase::class.java,
                    "block_tracker.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
