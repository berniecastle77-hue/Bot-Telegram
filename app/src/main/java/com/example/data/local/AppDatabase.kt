package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [BotEntity::class, BotCommandEntity::class, AutoReplyEntity::class, BotLogEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun botDao(): BotDao

  companion object {
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE bot_commands ADD COLUMN mediaType TEXT NOT NULL DEFAULT 'NONE'"
          )
          db.execSQL(
            "ALTER TABLE bot_commands ADD COLUMN mediaSource TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE auto_replies ADD COLUMN mediaType TEXT NOT NULL DEFAULT 'NONE'"
          )
          db.execSQL(
            "ALTER TABLE auto_replies ADD COLUMN mediaSource TEXT NOT NULL DEFAULT ''"
          )
        }
      }

    @Volatile private var instance: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "teleforge_local.db",
              )
              .addMigrations(MIGRATION_1_2)
              .build()
              .also { instance = it }
        }
    }
  }
}
