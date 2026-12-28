package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BotDao {
  @Query("SELECT * FROM bots ORDER BY createdAt DESC")
  fun observeAllBots(): Flow<List<BotEntity>>

  @Query("SELECT * FROM bots WHERE id = :botId")
  suspend fun getBotById(botId: Long): BotEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBot(bot: BotEntity): Long

  @Update
  suspend fun updateBot(bot: BotEntity)

  @Delete
  suspend fun deleteBot(bot: BotEntity)

  @Query("UPDATE bots SET isRunning = :running WHERE id = :botId")
  suspend fun setBotRunning(botId: Long, running: Boolean)

  @Query("UPDATE bots SET lastUpdateId = :updateId WHERE id = :botId")
  suspend fun updateLastUpdateId(botId: Long, updateId: Long)

  @Query("UPDATE bots SET totalMessagesHandled = totalMessagesHandled + 1 WHERE id = :botId")
  suspend fun incrementBotMessages(botId: Long)

  // Commands
  @Query("SELECT * FROM bot_commands ORDER BY botId ASC, sortOrder ASC, command ASC")
  fun observeAllCommands(): Flow<List<BotCommandEntity>>

  @Query("SELECT * FROM bot_commands WHERE botId = :botId ORDER BY sortOrder ASC, command ASC")
  fun observeCommandsForBot(botId: Long): Flow<List<BotCommandEntity>>

  @Query("SELECT * FROM bot_commands WHERE botId = :botId ORDER BY sortOrder ASC, command ASC")
  suspend fun getAllCommandsForBot(botId: Long): List<BotCommandEntity>

  @Query("SELECT * FROM bot_commands WHERE botId = :botId AND isEnabled = 1 ORDER BY sortOrder ASC, command ASC")
  suspend fun getEnabledCommandsForBot(botId: Long): List<BotCommandEntity>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertCommand(command: BotCommandEntity): Long

  @Update
  suspend fun updateCommand(command: BotCommandEntity)

  @Delete
  suspend fun deleteCommand(command: BotCommandEntity)

  @Query("UPDATE bot_commands SET isEnabled = :enabled, updatedAt = :now WHERE id = :id")
  suspend fun setCommandEnabled(id: Long, enabled: Boolean, now: Long = System.currentTimeMillis())

  @Query("UPDATE bot_commands SET usageCount = usageCount + 1 WHERE id = :id")
  suspend fun incrementCommandUsage(id: Long)

  // Auto-replies
  @Query("SELECT * FROM auto_replies ORDER BY botId ASC, priority DESC, updatedAt DESC")
  fun observeAllAutoReplies(): Flow<List<AutoReplyEntity>>

  @Query("SELECT * FROM auto_replies WHERE botId = :botId ORDER BY priority DESC, updatedAt DESC")
  fun observeAutoRepliesForBot(botId: Long): Flow<List<AutoReplyEntity>>

  @Query("SELECT * FROM auto_replies WHERE botId = :botId ORDER BY priority DESC, updatedAt DESC")
  suspend fun getAllAutoRepliesForBot(botId: Long): List<AutoReplyEntity>

  @Query("SELECT * FROM auto_replies WHERE botId = :botId AND isEnabled = 1 ORDER BY priority DESC, updatedAt DESC")
  suspend fun getEnabledAutoRepliesForBot(botId: Long): List<AutoReplyEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAutoReply(rule: AutoReplyEntity): Long

  @Update
  suspend fun updateAutoReply(rule: AutoReplyEntity)

  @Delete
  suspend fun deleteAutoReply(rule: AutoReplyEntity)

  @Query("UPDATE auto_replies SET isEnabled = :enabled, updatedAt = :now WHERE id = :id")
  suspend fun setAutoReplyEnabled(id: Long, enabled: Boolean, now: Long = System.currentTimeMillis())

  @Query("UPDATE auto_replies SET hitCount = hitCount + 1 WHERE id = :id")
  suspend fun incrementAutoReplyHit(id: Long)

  // Logs
  @Query("SELECT * FROM bot_logs WHERE botId = :botId ORDER BY timestamp DESC LIMIT 200")
  fun observeLogsForBot(botId: Long): Flow<List<BotLogEntity>>

  @Query("SELECT * FROM bot_logs ORDER BY timestamp DESC LIMIT 250")
  fun observeAllLogs(): Flow<List<BotLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertLog(log: BotLogEntity)

  @Query("DELETE FROM bot_logs WHERE botId = :botId")
  suspend fun clearLogsForBot(botId: Long)

  // Cached Telegram file_id updates
  @Query("UPDATE bot_commands SET cachedFileId = :fileId, cachedForSource = :source WHERE id = :id")
  suspend fun updateCommandCachedFileId(id: Long, fileId: String, source: String)

  @Query("UPDATE auto_replies SET cachedFileId = :fileId, cachedForSource = :source WHERE id = :id")
  suspend fun updateAutoReplyCachedFileId(id: Long, fileId: String, source: String)

  // Persistent user warns
  @Query("SELECT * FROM user_warns WHERE botId = :botId AND chatId = :chatId AND userId = :userId")
  suspend fun getUserWarn(botId: Long, chatId: Long, userId: Long): UserWarnEntity?

  @Query("SELECT * FROM user_warns WHERE count > 0 ORDER BY updatedAt DESC")
  fun observeAllWarns(): Flow<List<UserWarnEntity>>

  @Query("SELECT * FROM user_warns WHERE botId = :botId AND count > 0 ORDER BY updatedAt DESC")
  fun observeWarnsForBot(botId: Long): Flow<List<UserWarnEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertUserWarn(warn: UserWarnEntity)

  @Query("DELETE FROM user_warns WHERE botId = :botId AND chatId = :chatId AND userId = :userId")
  suspend fun deleteUserWarn(botId: Long, chatId: Long, userId: Long)

  @Query("DELETE FROM user_warns WHERE botId = :botId")
  suspend fun clearWarnsForBot(botId: Long)

  // Night mode & boot auto-start
  @Query("UPDATE bots SET nightModeLastState = :state WHERE id = :botId")
  suspend fun updateNightModeLastState(botId: Long, state: String)

  @Query("SELECT * FROM bots WHERE isRunning = 1 AND autoStartOnBoot = 1")
  suspend fun getAutoStartBots(): List<BotEntity>

  // Scheduled messages
  @Query("SELECT * FROM scheduled_messages ORDER BY botId ASC, nextRunAt ASC")
  fun observeAllScheduledMessages(): Flow<List<ScheduledMessageEntity>>

  @Query("SELECT * FROM scheduled_messages WHERE botId = :botId AND isEnabled = 1 AND nextRunAt <= :now ORDER BY nextRunAt ASC")
  suspend fun getDueScheduledMessages(botId: Long, now: Long): List<ScheduledMessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertScheduledMessage(message: ScheduledMessageEntity): Long

  @Update
  suspend fun updateScheduledMessage(message: ScheduledMessageEntity)

  @Delete
  suspend fun deleteScheduledMessage(message: ScheduledMessageEntity)

  @Query("UPDATE scheduled_messages SET isEnabled = :enabled WHERE id = :id")
  suspend fun setScheduledMessageEnabled(id: Long, enabled: Boolean)

  @Query("UPDATE scheduled_messages SET lastSentAt = :sentAt, nextRunAt = :nextRunAt WHERE id = :id")
  suspend fun markScheduledMessageSent(id: Long, sentAt: Long, nextRunAt: Long)

  // Raid mode
  @Query("UPDATE bots SET raidModeEnabled = :enabled WHERE id = :botId")
  suspend fun setRaidModeEnabled(botId: Long, enabled: Boolean)

  // Quick notes (/save, #note)
  @Query("SELECT * FROM bot_notes ORDER BY botId ASC, noteKey ASC")
  fun observeAllNotes(): Flow<List<BotNoteEntity>>

  @Query("SELECT * FROM bot_notes WHERE botId = :botId ORDER BY noteKey ASC")
  suspend fun getNotesForBot(botId: Long): List<BotNoteEntity>

  @Query("SELECT * FROM bot_notes WHERE botId = :botId AND noteKey = :key LIMIT 1")
  suspend fun getNoteByKey(botId: Long, key: String): BotNoteEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertNote(note: BotNoteEntity): Long

  @Delete
  suspend fun deleteNote(note: BotNoteEntity)

  @Query("DELETE FROM bot_notes WHERE botId = :botId AND noteKey = :key")
  suspend fun deleteNoteByKey(botId: Long, key: String): Int

  // Giveaways
  @Query("SELECT * FROM giveaways ORDER BY createdAt DESC")
  fun observeAllGiveaways(): Flow<List<GiveawayEntity>>

  @Query("SELECT * FROM giveaways WHERE id = :id LIMIT 1")
  suspend fun getGiveawayById(id: Long): GiveawayEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertGiveaway(giveaway: GiveawayEntity): Long

  @Update
  suspend fun updateGiveaway(giveaway: GiveawayEntity)

  @Delete
  suspend fun deleteGiveaway(giveaway: GiveawayEntity)

  // Global bans (GBan shared across all bots/groups)
  @Query("SELECT * FROM global_bans ORDER BY createdAt DESC")
  fun observeAllGlobalBans(): Flow<List<GlobalBanEntity>>

  @Query("SELECT userId FROM global_bans")
  suspend fun getAllGlobalBanIds(): List<Long>

  @Query("SELECT * FROM global_bans WHERE userId = :userId LIMIT 1")
  suspend fun getGlobalBan(userId: Long): GlobalBanEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertGlobalBan(ban: GlobalBanEntity)

  @Query("DELETE FROM global_bans WHERE userId = :userId")
  suspend fun deleteGlobalBanById(userId: Long): Int
}
