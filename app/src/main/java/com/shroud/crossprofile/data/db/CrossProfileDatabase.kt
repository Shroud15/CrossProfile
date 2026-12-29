package com.shroud.crossprofile.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [IdentificationEntity::class],
    version = 3,
    exportSchema = true
)
abstract class CrossProfileDatabase : RoomDatabase() {
    abstract fun identificationDao(): IdentificationDao

    companion object {
        @Volatile
        private var instance: CrossProfileDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE identifications ADD COLUMN thumbnailPath TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE identifications ADD COLUMN pipelineSnapshotJson TEXT")
            }
        }

        fun getInstance(context: Context): CrossProfileDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CrossProfileDatabase::class.java,
                    "crossprofile.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
