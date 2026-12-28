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
      ScheduledMessageEntity::class,
      BotNoteEntity::class,
      GiveawayEntity::class,
      GlobalBanEntity::class,
    ],
  version = 8,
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

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN blockForwards INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockStickers INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockGifs INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockVoiceAudio INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN bannedWords TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN nightModeEnabled INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN nightModeStartHour INTEGER NOT NULL DEFAULT 23")
          db.execSQL("ALTER TABLE bots ADD COLUMN nightModeEndHour INTEGER NOT NULL DEFAULT 7")
          db.execSQL("ALTER TABLE bots ADD COLUMN nightModeChatId TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN nightModeLastState TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN autoStartOnBoot INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE user_warns ADD COLUMN displayName TEXT NOT NULL DEFAULT ''")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS scheduled_messages (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              botId INTEGER NOT NULL,
              title TEXT NOT NULL,
              chatId INTEGER NOT NULL,
              messageText TEXT NOT NULL,
              parseMode TEXT NOT NULL,
              buttonsJson TEXT NOT NULL,
              intervalHours INTEGER NOT NULL,
              nextRunAt INTEGER NOT NULL,
              lastSentAt INTEGER,
              isEnabled INTEGER NOT NULL,
              FOREIGN KEY(botId) REFERENCES bots(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_messages_botId ON scheduled_messages(botId)")
          db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_messages_nextRunAt ON scheduled_messages(nextRunAt)")
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN logChannelId TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN raidModeEnabled INTEGER NOT NULL DEFAULT 0")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS bot_notes (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              botId INTEGER NOT NULL,
              noteKey TEXT NOT NULL,
              content TEXT NOT NULL,
              parseMode TEXT NOT NULL,
              updatedAt INTEGER NOT NULL,
              FOREIGN KEY(botId) REFERENCES bots(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_bot_notes_botId ON bot_notes(botId)")
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bot_notes_botId_noteKey ON bot_notes(botId, noteKey)")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS giveaways (
              id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              botId INTEGER NOT NULL,
              chatId INTEGER NOT NULL,
              messageId INTEGER NOT NULL,
              prize TEXT NOT NULL,
              participantsJson TEXT NOT NULL,
              isActive INTEGER NOT NULL,
              winnerLabel TEXT NOT NULL,
              createdAt INTEGER NOT NULL,
              FOREIGN KEY(botId) REFERENCES bots(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS index_giveaways_botId ON giveaways(botId)")
        }
      }

    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN adminOnlyMode INTEGER NOT NULL DEFAULT 0")
        }
      }

    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN progressivePunishment INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockExcessiveCaps INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN maxMessageLength INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN maxMentions INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS global_bans (
              userId INTEGER PRIMARY KEY NOT NULL,
              displayName TEXT NOT NULL,
              reason TEXT NOT NULL,
              bannedBy TEXT NOT NULL,
              createdAt INTEGER NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_7_8 =
      object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bots ADD COLUMN captchaTimeoutSec INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockDuplicateMessages INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockUnauthorizedBots INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bots ADD COLUMN trustedUserIds TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bots ADD COLUMN blockSuspiciousText INTEGER NOT NULL DEFAULT 0")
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
              .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
