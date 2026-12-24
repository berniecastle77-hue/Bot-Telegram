package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities =
    [
      BotEntity::class,
      BotCommandEntity::class,
      AutoReplyEntity::class,
      BotLogEntity::class,
      UserWarnEntity::class,
    ],
  version = 3,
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

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN antiLinkEnabled INTEGER NOT NULL DEFAULT 1")
          db.execSQL("ALTER TABLE bots ADD COLUMN antiLinkWarnLimit INTEGER NOT NULL DEFAULT 3")
          db.execSQL("ALTER TABLE bots ADD COLUMN antiLinkAction TEXT NOT NULL DEFAULT 'KICK'")
          db.execSQL("ALTER TABLE bots ADD COLUMN allowedDomains TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN captchaEnabled INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN antiFloodEnabled INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN antiFloodLimit INTEGER NOT NULL DEFAULT 5")
          db.execSQL("ALTER TABLE bots ADD COLUMN cleanServiceMessages INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN autoDeleteWarningSec INTEGER NOT NULL DEFAULT 0")

          db.execSQL("ALTER TABLE bot_commands ADD COLUMN cachedFileId TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bot_commands ADD COLUMN cachedForSource TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE auto_replies ADD COLUMN cachedFileId TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE auto_replies ADD COLUMN cachedForSource TEXT NOT NULL DEFAULT ''")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS user_warns (
              botId INTEGER NOT NULL,
              chatId INTEGER NOT NULL,
              userId INTEGER NOT NULL,
              count INTEGER NOT NULL,
              lastReason TEXT NOT NULL,
              updatedAt INTEGER NOT NULL,
              PRIMARY KEY(botId, chatId, userId),
              FOREIGN KEY(botId) REFERENCES bots(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_user_warns_botId ON user_warns(botId)")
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
              .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
              .build()
              .also { instance = it }
        }
    }
  }
}
