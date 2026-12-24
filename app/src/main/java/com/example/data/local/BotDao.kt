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

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertUserWarn(warn: UserWarnEntity)

  @Query("DELETE FROM user_warns WHERE botId = :botId AND chatId = :chatId AND userId = :userId")
  suspend fun deleteUserWarn(botId: Long, chatId: Long, userId: Long)
}
