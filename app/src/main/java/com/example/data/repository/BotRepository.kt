package com.example.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotDao
import com.example.data.local.BotEntity
import com.example.data.local.BotLogEntity
import com.example.data.local.BotNoteEntity
import com.example.data.local.GiveawayEntity
import com.example.data.local.GlobalBanEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.LogDirection
import com.example.data.local.MatchType
import com.example.data.local.MediaStorage
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.data.local.ScheduledMessageEntity
import com.example.data.local.UserWarnEntity
import com.example.data.local.WarnAction
import com.example.data.remote.TelegramApiService
import com.example.data.remote.TgBanChatMemberRequest
import com.example.data.remote.TgBotCommand
import com.example.data.remote.TgChatPermissions
import com.example.data.remote.TgDeleteMessageRequest
import com.example.data.remote.TgEditMessageTextRequest
import com.example.data.remote.TgInlineKeyboardButton
import com.example.data.remote.TgInlineKeyboardMarkup
import com.example.data.remote.TgPinMessageRequest
import com.example.data.remote.TgRestrictChatMemberRequest
import com.example.data.remote.TgSendAnimationRequest
import com.example.data.remote.TgSendAudioRequest
import com.example.data.remote.TgSendDocumentRequest
import com.example.data.remote.TgSendMessageRequest
import com.example.data.remote.TgSendPhotoRequest
import com.example.data.remote.TgSendPollRequest
import com.example.data.remote.TgSendStickerRequest
import com.example.data.remote.TgSendVideoNoteRequest
import com.example.data.remote.TgSendVideoRequest
import com.example.data.remote.TgSendVoiceRequest
import com.example.data.remote.TgSetChatPermissionsRequest
import com.example.data.remote.TgSetCommandsRequest
import com.example.data.remote.TgUnbanChatMemberRequest
import com.example.data.remote.TgUnpinMessageRequest
import com.example.data.remote.TgUpdate
import com.example.data.remote.TgUser
import com.example.data.security.TokenCipher
import com.example.domain.BotJsonExporter
import com.example.domain.BotReplyEngine
import com.example.domain.GiveawayCodec
import com.example.domain.GiveawayParticipant
import com.example.domain.MatchSource
import com.example.domain.ReplyMatch
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

class BotRepository(
  private val dao: BotDao,
  private val api: TelegramApiService,
) {
  val botsFlow: Flow<List<BotEntity>> = dao.observeAllBots()
  val allCommandsFlow: Flow<List<BotCommandEntity>> = dao.observeAllCommands()
  val allAutoRepliesFlow: Flow<List<AutoReplyEntity>> = dao.observeAllAutoReplies()
  val allLogsFlow: Flow<List<BotLogEntity>> = dao.observeAllLogs()
  val allWarnsFlow: Flow<List<UserWarnEntity>> = dao.observeAllWarns()
  val allScheduledMessagesFlow: Flow<List<ScheduledMessageEntity>> = dao.observeAllScheduledMessages()
  val allNotesFlow: Flow<List<BotNoteEntity>> = dao.observeAllNotes()
  val allGiveawaysFlow: Flow<List<GiveawayEntity>> = dao.observeAllGiveaways()
  val allGlobalBansFlow: Flow<List<GlobalBanEntity>> = dao.observeAllGlobalBans()

  @Volatile private var globalBanCacheLoaded = false
  private val globalBanIdCache = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

  fun decryptToken(bot: BotEntity): String = TokenCipher.decrypt(bot.encryptedToken)

  suspend fun getBot(botId: Long): BotEntity? = dao.getBotById(botId)

  suspend fun getEnabledCommands(botId: Long): List<BotCommandEntity> =
    dao.getEnabledCommandsForBot(botId)

  suspend fun getEnabledAutoReplies(botId: Long): List<AutoReplyEntity> =
    dao.getEnabledAutoRepliesForBot(botId)

  suspend fun verifyTokenWithTelegram(plainToken: String): Result<TgUser> {
    val clean = plainToken.trim()
    if (!BotReplyEngine.isValidBotToken(clean)) {
      return Result.failure(
        IllegalArgumentException(
          "El formato del token no es válido. Usa el formato 123456789:ABCdef... de @BotFather."
        )
      )
    }
    return try {
      val response = api.getMe(clean)
      if (response.ok && response.result != null) {
        Result.success(response.result)
      } else {
        Result.failure(
          IllegalStateException(response.description ?: "Telegram rechazó el token proporcionado.")
        )
      }
    } catch (e: HttpException) {
      Result.failure(IllegalStateException(friendlyHttpError(e.code())))
    } catch (_: IOException) {
      Result.failure(IllegalStateException("Sin conexión con api.telegram.org. Revisa tu internet."))
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun saveBot(
    existing: BotEntity?,
    name: String,
    plainTokenInput: String,
    description: String,
    fallbackReply: String,
    fallbackEnabled: Boolean,
    defaultParseMode: ParseMode,
    verifiedUser: TgUser?,
  ): Result<Long> = runCatching {
    val cleanName = name.trim()
    require(cleanName.isNotEmpty()) { "El nombre del bot es obligatorio." }

    val cleanToken = plainTokenInput.trim()
    val encryptedToken =
      when {
        cleanToken.isNotEmpty() -> {
          require(BotReplyEngine.isValidBotToken(cleanToken)) {
            "Formato de token inválido. Debe parecerse a 123456789:ABC..."
          }
          TokenCipher.encrypt(cleanToken)
        }
        existing != null -> existing.encryptedToken
        else -> ""
      }

    val username =
      verifiedUser?.username?.let { "@$it" }
        ?: existing?.username
        ?: ""

    val entity =
      if (existing == null) {
        BotEntity(
          name = cleanName,
          username = username,
          telegramBotId = verifiedUser?.id,
          encryptedToken = encryptedToken,
          description = description.trim(),
          fallbackReply = fallbackReply.trim(),
          fallbackEnabled = fallbackEnabled,
          defaultParseMode = defaultParseMode.name,
          isVerified = verifiedUser != null,
          isDemoTemplate = false,
        )
      } else {
        val tokenChanged = cleanToken.isNotEmpty() && cleanToken != decryptToken(existing)
        existing.copy(
          name = cleanName,
          username = if (tokenChanged && verifiedUser == null) "" else username,
          telegramBotId = verifiedUser?.id ?: if (tokenChanged) null else existing.telegramBotId,
          encryptedToken = encryptedToken,
          description = description.trim(),
          fallbackReply = fallbackReply.trim(),
          fallbackEnabled = fallbackEnabled,
          defaultParseMode = defaultParseMode.name,
          isVerified = if (verifiedUser != null) true else if (tokenChanged) false else existing.isVerified,
          isDemoTemplate = if (cleanToken.isNotEmpty()) false else existing.isDemoTemplate,
        )
      }

    val botId =
      if (existing == null) {
        val id = dao.insertBot(entity)
        // Provide a clean /start command scaffold if creating a brand-new bot.
        dao.insertCommand(
          BotCommandEntity(
            botId = id,
            command = "start",
            description = "Mensaje de bienvenida",
            responseTemplate =
              "¡Hola {nombre}! Soy $cleanName.\n\nEscribe /ayuda para conocer los comandos disponibles.",
            parseMode = ParseMode.PLAIN.name,
            sortOrder = 0,
          )
        )
        log(
          botId = id,
          direction = LogDirection.SYSTEM,
          title = "Bot creado",
          detail =
            if (verifiedUser != null) "Conectado con @${verifiedUser.username ?: verifiedUser.firstName}"
            else "Guardado en modo borrador local (sin token)",
        )
        id
      } else {
        dao.updateBot(entity)
        log(
          botId = existing.id,
          direction = LogDirection.SYSTEM,
          title = "Configuración actualizada",
          detail = "Se guardaron los cambios de $cleanName",
        )
        existing.id
      }

    botId
  }

  suspend fun createDemoTemplateBot(): Result<Long> = runCatching {
    val botId =
      dao.insertBot(
        BotEntity(
          name = "Admin de Grupo (Demo Local)",
          username = "@admin_demo_bot",
          description = "Plantilla local con comandos de administración de grupos y filtros anti-spam.",
          fallbackReply =
            "No entendí «{mensaje}». Prueba con /ayuda, /reglas, /ban o escribe un enlace t.me/+abc.",
          fallbackEnabled = true,
          defaultParseMode = ParseMode.HTML.name,
          isVerified = false,
          isDemoTemplate = true,
        )
      )

    GroupAdminPack.buildCommands(botId).forEach { dao.insertCommand(it) }
    GroupAdminPack.buildAutoReplies(botId).forEach { dao.insertAutoReply(it) }

    log(
      botId = botId,
      direction = LogDirection.SYSTEM,
      title = "Pack visual de administración cargado",
      detail = "50 comandos con tarjetas HTML y 12 filtros anti-spam listos para probar en el simulador.",
    )
    botId
  }

  suspend fun installGroupAdminPack(botId: Long): Result<Pair<Int, Int>> = runCatching {
    val existingCommands = dao.getAllCommandsForBot(botId).associateBy { it.command.lowercase() }
    var addedOrUpdatedCommands = 0
    GroupAdminPack.buildCommands(botId).forEach { cmd ->
      val current = existingCommands[cmd.command.lowercase()]
      if (current == null) {
        dao.insertCommand(cmd)
        addedOrUpdatedCommands++
      } else {
        dao.updateCommand(
          cmd.copy(
            id = current.id,
            isEnabled = current.isEnabled,
            usageCount = current.usageCount,
            mediaType = current.mediaType,
            mediaSource = current.mediaSource,
            cachedFileId = current.cachedFileId,
            cachedForSource = current.cachedForSource,
            updatedAt = System.currentTimeMillis(),
          )
        )
        addedOrUpdatedCommands++
      }
    }
    var addedOrUpdatedRules = 0
    val existingRules = dao.getAllAutoRepliesForBot(botId).associateBy { it.name.lowercase() }
    GroupAdminPack.buildAutoReplies(botId).forEach { rule ->
      val current = existingRules[rule.name.lowercase()]
      if (current == null) {
        dao.insertAutoReply(rule)
        addedOrUpdatedRules++
      } else {
        dao.updateAutoReply(
          rule.copy(
            id = current.id,
            isEnabled = current.isEnabled,
            hitCount = current.hitCount,
            mediaType = current.mediaType,
            mediaSource = current.mediaSource,
            cachedFileId = current.cachedFileId,
            cachedForSource = current.cachedForSource,
            updatedAt = System.currentTimeMillis(),
          )
        )
        addedOrUpdatedRules++
      }
    }
    log(
      botId = botId,
      direction = LogDirection.SYSTEM,
      title = "Pack visual de administración aplicado",
      detail = "Se actualizaron $addedOrUpdatedCommands comandos y $addedOrUpdatedRules reglas anti-spam.",
    )
    addedOrUpdatedCommands to addedOrUpdatedRules
  }

  suspend fun deleteBot(bot: BotEntity) {
    dao.deleteBot(bot)
  }

  suspend fun setBotRunning(botId: Long, running: Boolean) {
    dao.setBotRunning(botId, running)
  }

  suspend fun updateBotModeration(bot: BotEntity) {
    dao.updateBot(bot)
    log(
      botId = bot.id,
      direction = LogDirection.SYSTEM,
      title = "Seguridad actualizada",
      detail =
        "Anti-link: ${if (bot.antiLinkEnabled) "ON (${bot.antiLinkWarnLimit} warns → ${WarnAction.fromKey(bot.antiLinkAction).label})" else "OFF"} · " +
          "Captcha: ${if (bot.captchaEnabled) "ON" else "OFF"} · " +
          "Anti-flood: ${if (bot.antiFloodEnabled) "ON" else "OFF"}",
    )
  }

  suspend fun getWarnCount(botId: Long, chatId: Long, userId: Long): Int =
    dao.getUserWarn(botId, chatId, userId)?.count ?: 0

  suspend fun incrementWarn(
    botId: Long,
    chatId: Long,
    userId: Long,
    reason: String,
    displayName: String = "",
  ): Int {
    val existing = dao.getUserWarn(botId, chatId, userId)
    val next = (existing?.count ?: 0) + 1
    if (dao.getBotById(botId) != null) {
      try {
        dao.upsertUserWarn(
          UserWarnEntity(
            botId = botId,
            chatId = chatId,
            userId = userId,
            count = next,
            lastReason = reason.take(180),
            displayName = displayName.ifBlank { existing?.displayName.orEmpty() }.take(80),
            updatedAt = System.currentTimeMillis(),
          )
        )
      } catch (_: SQLiteConstraintException) {
        // Bot deleted concurrently
      }
    }
    return next
  }

  suspend fun resetWarn(botId: Long, chatId: Long, userId: Long) {
    dao.deleteUserWarn(botId, chatId, userId)
  }

  suspend fun clearAllWarns(botId: Long) {
    dao.clearWarnsForBot(botId)
    log(botId, LogDirection.SYSTEM, "Advertencias limpiadas", "Se reiniciaron todas las advertencias activas desde la app.")
  }

  suspend fun updateNightModeLastState(botId: Long, state: String) {
    dao.updateNightModeLastState(botId, state)
  }

  suspend fun getAutoStartBots(): List<BotEntity> = dao.getAutoStartBots()

  // Scheduled messages
  suspend fun getDueScheduledMessages(botId: Long, now: Long): List<ScheduledMessageEntity> =
    dao.getDueScheduledMessages(botId, now)

  suspend fun saveScheduledMessage(
    existing: ScheduledMessageEntity?,
    message: ScheduledMessageEntity,
  ): Result<Long> = runCatching {
    require(message.title.isNotBlank()) { "Asigna un título al mensaje programado." }
    require(message.messageText.isNotBlank()) { "Escribe el texto del mensaje." }
    require(message.chatId != 0L) { "Introduce un Chat ID válido (ej. -1001234567890)." }
    val safeInterval = message.intervalHours.coerceIn(1, 168)
    val nextRun =
      if (existing != null && existing.intervalHours == safeInterval) existing.nextRunAt
      else System.currentTimeMillis() + safeInterval * 3_600_000L
    val normalized =
      message.copy(
        title = message.title.trim(),
        messageText = message.messageText.trim(),
        intervalHours = safeInterval,
        nextRunAt = nextRun,
      )
    if (existing == null) dao.insertScheduledMessage(normalized)
    else {
      dao.updateScheduledMessage(normalized.copy(id = existing.id))
      existing.id
    }
  }

  suspend fun toggleScheduledMessage(id: Long, enabled: Boolean) =
    dao.setScheduledMessageEnabled(id, enabled)

  suspend fun deleteScheduledMessage(message: ScheduledMessageEntity) =
    dao.deleteScheduledMessage(message)

  suspend fun markScheduledMessageSent(message: ScheduledMessageEntity, now: Long) {
    val nextRun = now + message.intervalHours.coerceIn(1, 168) * 3_600_000L
    dao.markScheduledMessageSent(message.id, now, nextRun)
  }

  suspend fun sendScheduledMessageNow(bot: BotEntity, message: ScheduledMessageEntity): Result<Unit> {
    val token = decryptToken(bot)
    if (token.isBlank()) {
      return Result.failure(IllegalStateException("Agrega un token válido antes de enviar el mensaje."))
    }
    val match =
      ReplyMatch(
        text = message.messageText,
        parseMode = ParseMode.fromKey(message.parseMode),
        buttons = InlineButtonCodec.decode(message.buttonsJson),
        source = MatchSource.Fallback,
        sourceLabel = "Programado: ${message.title}",
      )
    return sendReply(token, message.chatId, match).map {
      markScheduledMessageSent(message, System.currentTimeMillis())
      log(
        bot.id,
        LogDirection.OUTGOING,
        "Programado → ${message.title}",
        message.messageText,
        "Chat ${message.chatId}",
      )
    }
  }

  suspend fun setRaidModeEnabled(botId: Long, enabled: Boolean) {
    dao.setRaidModeEnabled(botId, enabled)
  }

  /**
   * Forwards a compact moderation log card to the bot's configured private admin log channel (if set).
   * Returns the sent log message ID so offending media/evidence can be threaded as a reply.
   */
  suspend fun sendModLog(
    bot: BotEntity,
    token: String,
    title: String,
    detailHtml: String,
    icon: String = "📋",
    buttons: List<InlineButton> = emptyList(),
  ): Long? {
    val logChatId = bot.logChannelId.trim().toLongOrNull() ?: return null
    val safeTitle = com.example.domain.ModLogFormatter.escapeHtml(title)
    val header = if (icon.isBlank()) "<b>$safeTitle</b>" else "$icon <b>$safeTitle</b>"
    val rawText = "$header\n━━━━━━━━━━━━━━━━━━\n$detailHtml"
    val text = if (rawText.length > 4000) rawText.take(3999) + "…" else rawText
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons = buttons,
        source = MatchSource.Fallback,
        sourceLabel = "Log channel",
      )
    return runCatching { sendReply(token, logChatId, match).getOrNull() }.getOrNull()
  }

  /**
   * Sends a one-tap test card to verify the configured log channel ID and bot posting permissions.
   */
  suspend fun testLogChannel(bot: BotEntity, rawChatId: String): Result<String> = runCatching {
    val targetChatId = rawChatId.trim().toLongOrNull()
      ?: throw IllegalArgumentException("Ingresa un Chat ID numérico válido (ej. -1001234567890).")
    val token = decryptToken(bot)
    require(token.isNotBlank()) { "Agrega un token válido de @BotFather antes de probar el canal." }
    val detail =
      com.example.domain.ModLogFormatter.buildDetail(
        chatLabelHtml = com.example.domain.ModLogFormatter.formatChatById(targetChatId, "Canal de prueba"),
        moderatorHtml = "Prueba desde la app",
        action = "Verificación de conexión del canal de logs",
        result = "OK",
        botUsername = bot.username,
        hashtags = listOf("prueba", "logs"),
      )
    val text = "✅ <b>PRUEBA DE CANAL DE LOGS</b>\n━━━━━━━━━━━━━━━━━━\n$detail"
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons = listOf(GroupAdminPack.CLOSE_BUTTON),
        source = MatchSource.Fallback,
        sourceLabel = "Prueba de log",
      )
    sendReply(token, targetChatId, match).getOrThrow()
    "Mensaje de prueba enviado al canal $targetChatId."
  }

  // Global bans (GBan shared across all bots/groups)
  private suspend fun ensureGlobalBanCache() {
    if (!globalBanCacheLoaded) {
      val ids = dao.getAllGlobalBanIds()
      globalBanIdCache.clear()
      globalBanIdCache.addAll(ids)
      globalBanCacheLoaded = true
    }
  }

  suspend fun isGloballyBanned(userId: Long): Boolean {
    ensureGlobalBanCache()
    return globalBanIdCache.contains(userId)
  }

  suspend fun getGlobalBan(userId: Long): GlobalBanEntity? {
    if (!isGloballyBanned(userId)) return null
    return dao.getGlobalBan(userId)
  }

  suspend fun addGlobalBan(
    userId: Long,
    displayName: String = "",
    reason: String = "Ban global",
    bannedBy: String = "Admin",
  ) {
    dao.upsertGlobalBan(
      GlobalBanEntity(
        userId = userId,
        displayName = displayName.trim().take(120),
        reason = reason.trim().ifBlank { "Ban global" }.take(300),
        bannedBy = bannedBy.trim().take(120),
        createdAt = System.currentTimeMillis(),
      )
    )
    globalBanIdCache.add(userId)
    globalBanCacheLoaded = true
  }

  suspend fun removeGlobalBan(userId: Long): Boolean {
    val deleted = dao.deleteGlobalBanById(userId) > 0
    globalBanIdCache.remove(userId)
    return deleted
  }

  /**
   * Sends a captured file/sticker/photo/video/GIF/audio/voice/video_note to the private log channel
   * using its Telegram file_id, threaded under the corresponding moderation log card when possible.
   */
  suspend fun sendEvidenceToLog(
    bot: BotEntity,
    token: String,
    evidence: com.example.domain.ModLogFormatter.LogEvidence,
    labelHtml: String,
    replyToLogMessageId: Long? = null,
  ) {
    val logChatId = bot.logChannelId.trim().toLongOrNull() ?: return
    val caption =
      if (evidence.kind.supportsCaption) {
        val base = buildString {
          append(labelHtml)
          if (!evidence.fileName.isNullOrBlank()) {
            append("\n<b>Archivo:</b> <code>")
            append(com.example.domain.ModLogFormatter.escapeHtml(evidence.fileName))
            append("</code>")
          }
          if (!evidence.captionSnippet.isNullOrBlank()) {
            append("\n<blockquote>")
            append(com.example.domain.ModLogFormatter.escapeHtml(evidence.captionSnippet))
            append("</blockquote>")
          }
        }
        if (base.length > 1000) base.take(999) + "…" else base
      } else {
        null
      }

    runCatching {
      val parseMode = if (caption != null) "HTML" else null
      when (evidence.kind) {
        com.example.domain.ModLogFormatter.EvidenceKind.PHOTO ->
          api.sendPhoto(
            token,
            TgSendPhotoRequest(
              chatId = logChatId,
              photo = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.VIDEO ->
          api.sendVideo(
            token,
            TgSendVideoRequest(
              chatId = logChatId,
              video = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.ANIMATION ->
          api.sendAnimation(
            token,
            TgSendAnimationRequest(
              chatId = logChatId,
              animation = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.STICKER ->
          api.sendSticker(
            token,
            TgSendStickerRequest(
              chatId = logChatId,
              sticker = evidence.fileId,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.DOCUMENT ->
          api.sendDocument(
            token,
            TgSendDocumentRequest(
              chatId = logChatId,
              document = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.VOICE ->
          api.sendVoice(
            token,
            TgSendVoiceRequest(
              chatId = logChatId,
              voice = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.AUDIO ->
          api.sendAudio(
            token,
            TgSendAudioRequest(
              chatId = logChatId,
              audio = evidence.fileId,
              caption = caption,
              parseMode = parseMode,
              replyToMessageId = replyToLogMessageId,
            ),
          )
        com.example.domain.ModLogFormatter.EvidenceKind.VIDEO_NOTE ->
          api.sendVideoNote(
            token,
            TgSendVideoNoteRequest(
              chatId = logChatId,
              videoNote = evidence.fileId,
              replyToMessageId = replyToLogMessageId,
            ),
          )
      }
    }
  }

  // Quick notes (/save, #note)
  suspend fun getNotesForBot(botId: Long): List<BotNoteEntity> = dao.getNotesForBot(botId)

  suspend fun getNoteByKey(botId: Long, rawKey: String): BotNoteEntity? {
    val key = GiveawayCodec.normalizeNoteKey(rawKey)
    if (key.isEmpty()) return null
    return dao.getNoteByKey(botId, key)
  }

  suspend fun saveNote(botId: Long, rawKey: String, content: String): Result<String> = runCatching {
    val key = GiveawayCodec.normalizeNoteKey(rawKey)
    require(key.isNotEmpty()) { "Nombre de nota inválido." }
    require(content.isNotBlank()) { "El contenido de la nota no puede estar vacío." }
    dao.upsertNote(
      BotNoteEntity(
        botId = botId,
        noteKey = key,
        content = content.trim().take(3000),
        parseMode = ParseMode.HTML.name,
        updatedAt = System.currentTimeMillis(),
      )
    )
    key
  }

  suspend fun deleteNote(note: BotNoteEntity) = dao.deleteNote(note)

  suspend fun deleteNoteByKey(botId: Long, rawKey: String): Boolean {
    val key = GiveawayCodec.normalizeNoteKey(rawKey)
    if (key.isEmpty()) return false
    return dao.deleteNoteByKey(botId, key) > 0
  }

  // Polls
  suspend fun sendPoll(
    bot: BotEntity,
    chatId: Long,
    question: String,
    options: List<String>,
    isAnonymous: Boolean,
    allowsMultipleAnswers: Boolean,
  ): Result<Unit> {
    val token = decryptToken(bot)
    if (token.isBlank()) {
      return Result.failure(IllegalStateException("Agrega un token válido antes de enviar encuestas."))
    }
    val cleanOptions = options.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
    if (question.isBlank() || cleanOptions.size < 2) {
      return Result.failure(IllegalArgumentException("Escribe una pregunta y al menos 2 opciones."))
    }
    return safeTgCall(token) {
      val resp =
        api.sendPoll(
          token,
          TgSendPollRequest(
            chatId = chatId,
            question = question.trim().take(300),
            options = cleanOptions.map { it.take(100) },
            isAnonymous = isAnonymous,
            allowsMultipleAnswers = allowsMultipleAnswers,
          ),
        )
      if (!resp.ok) throw IllegalStateException(resp.description ?: "Telegram no pudo crear la encuesta.")
      log(bot.id, LogDirection.OUTGOING, "Encuesta enviada", question.trim(), "Chat $chatId")
    }
  }

  // Giveaways
  suspend fun createGiveaway(bot: BotEntity, chatId: Long, prize: String): Result<Long> {
    val token = decryptToken(bot)
    if (token.isBlank()) {
      return Result.failure(IllegalStateException("Agrega un token válido antes de lanzar un sorteo."))
    }
    val cleanPrize = prize.trim()
    if (cleanPrize.isEmpty()) {
      return Result.failure(IllegalArgumentException("Indica el premio del sorteo."))
    }
    val giveawayId =
      dao.insertGiveaway(
        GiveawayEntity(
          botId = bot.id,
          chatId = chatId,
          prize = cleanPrize,
        )
      )
    val safePrize = cleanPrize.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val match =
      ReplyMatch(
        text =
          "🎉 <b>¡Sorteo Activo!</b>\n━━━━━━━━━━━━━━━━━━\n" +
            "<blockquote><b>Premio:</b> $safePrize\n<b>Participantes:</b> <code>0</code></blockquote>\n" +
            "<i>Pulsa el botón para entrar en el sorteo.</i>",
        parseMode = ParseMode.HTML,
        buttons =
          listOf(
            InlineButton(
              text = "🎉 Participar (0)",
              callbackData = "${JOIN_GIVEAWAY_PREFIX}$giveawayId",
            )
          ),
        source = MatchSource.Fallback,
        sourceLabel = "Sorteo creado",
      )
    val sentRes = sendReply(token, chatId, match)
    return sentRes.fold(
      onSuccess = { msgId ->
        val created = dao.getGiveawayById(giveawayId)
        if (created != null && msgId != null) {
          dao.updateGiveaway(created.copy(messageId = msgId))
        }
        log(bot.id, LogDirection.OUTGOING, "Sorteo iniciado", cleanPrize, "Chat $chatId")
        Result.success(giveawayId)
      },
      onFailure = { err ->
        dao.getGiveawayById(giveawayId)?.let { dao.deleteGiveaway(it) }
        Result.failure(err)
      },
    )
  }

  /**
   * Adds a user to an active giveaway. Returns Pair(addedNew, totalParticipants).
   */
  suspend fun joinGiveaway(giveawayId: Long, userId: Long, label: String): Pair<Boolean, Int>? {
    val g = dao.getGiveawayById(giveawayId) ?: return null
    if (!g.isActive) return false to GiveawayCodec.decode(g.participantsJson).size
    val current = GiveawayCodec.decode(g.participantsJson).toMutableList()
    if (current.any { it.userId == userId }) {
      return false to current.size
    }
    current.add(GiveawayParticipant(userId, label))
    dao.updateGiveaway(g.copy(participantsJson = GiveawayCodec.encode(current)))
    return true to current.size
  }

  suspend fun getGiveawayById(id: Long): GiveawayEntity? = dao.getGiveawayById(id)

  suspend fun pickGiveawayWinner(bot: BotEntity, giveaway: GiveawayEntity): Result<String> {
    val participants = GiveawayCodec.decode(giveaway.participantsJson)
    if (participants.isEmpty()) {
      return Result.failure(IllegalStateException("Todavía no hay participantes inscritos en este sorteo."))
    }
    val winner = participants.random()
    val updated = giveaway.copy(isActive = false, winnerLabel = winner.label)
    dao.updateGiveaway(updated)

    val token = decryptToken(bot)
    if (token.isNotBlank()) {
      val safePrize = giveaway.prize.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val safeWinner = winner.label.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val match =
        ReplyMatch(
          text =
            "🏆 <b>¡Sorteo Finalizado!</b>\n━━━━━━━━━━━━━━━━━━\n" +
              "<blockquote><b>Premio:</b> $safePrize\n" +
              "<b>Participantes:</b> <code>${participants.size}</code>\n" +
              "<b>Ganador/a:</b> <b>$safeWinner</b></blockquote>",
          parseMode = ParseMode.HTML,
          buttons = listOf(GroupAdminPack.CLOSE_BUTTON),
          source = MatchSource.Fallback,
          sourceLabel = "Ganador de sorteo",
        )
      if (giveaway.messageId > 0L) {
        editReply(token, giveaway.chatId, giveaway.messageId, match).onFailure {
          sendReply(token, giveaway.chatId, match)
        }
      } else {
        sendReply(token, giveaway.chatId, match)
      }
      log(bot.id, LogDirection.OUTGOING, "Sorteo finalizado", "Ganador/a: ${winner.label} (${giveaway.prize})", "Chat ${giveaway.chatId}")
    }
    return Result.success(winner.label)
  }

  suspend fun deleteGiveaway(giveaway: GiveawayEntity) = dao.deleteGiveaway(giveaway)

  // Broadcast
  suspend fun sendBroadcast(
    bot: BotEntity,
    chatIds: List<Long>,
    htmlText: String,
    includeCloseButton: Boolean,
  ): Result<Pair<Int, Int>> {
    val token = decryptToken(bot)
    if (token.isBlank()) {
      return Result.failure(IllegalStateException("Agrega un token válido antes de enviar anuncios."))
    }
    if (chatIds.isEmpty()) {
      return Result.failure(IllegalArgumentException("Selecciona o introduce al menos un Chat ID."))
    }
    if (htmlText.isBlank()) {
      return Result.failure(IllegalArgumentException("Escribe el mensaje del anuncio."))
    }
    val match =
      ReplyMatch(
        text = htmlText.trim(),
        parseMode = ParseMode.HTML,
        buttons = if (includeCloseButton) listOf(GroupAdminPack.CLOSE_BUTTON) else emptyList(),
        source = MatchSource.Fallback,
        sourceLabel = "Broadcast",
      )
    var sent = 0
    chatIds.forEach { targetId ->
      val res = sendReply(token, targetId, match)
      if (res.isSuccess) sent++
    }
    log(
      bot.id,
      if (sent > 0) LogDirection.OUTGOING else LogDirection.ERROR,
      "Anuncio masivo ($sent/${chatIds.size})",
      htmlText.trim().take(200),
    )
    return Result.success(sent to chatIds.size)
  }

  suspend fun saveCommand(existing: BotCommandEntity?, command: BotCommandEntity): Result<Unit> =
    runCatching {
      val cleanCmd = BotReplyEngine.normalizeCommand(command.command)
      require(cleanCmd.isNotEmpty()) {
        "El comando debe contener letras, números o guión bajo (a-z, 0-9, _)."
      }
      require(command.description.isNotBlank()) { "La descripción es obligatoria para Telegram." }
      require(command.responseTemplate.isNotBlank()) { "El mensaje de respuesta es obligatorio." }

      val normalized =
        command.copy(
          command = cleanCmd,
          description = command.description.trim().take(256),
          responseTemplate = command.responseTemplate.trim(),
          updatedAt = System.currentTimeMillis(),
        )
      if (existing == null) {
        try {
          dao.insertCommand(normalized)
        } catch (_: Exception) {
          throw IllegalArgumentException("Ya existe el comando /$cleanCmd en este bot.")
        }
      } else {
        dao.updateCommand(normalized.copy(id = existing.id))
      }
    }

  suspend fun toggleCommand(id: Long, enabled: Boolean) = dao.setCommandEnabled(id, enabled)

  suspend fun deleteCommand(command: BotCommandEntity) = dao.deleteCommand(command)

  suspend fun saveAutoReply(existing: AutoReplyEntity?, rule: AutoReplyEntity): Result<Unit> =
    runCatching {
      require(rule.name.isNotBlank()) { "Asigna un nombre descriptivo a la regla." }
      require(rule.triggerPattern.isNotBlank()) { "Define al menos una palabra clave o patrón." }
      require(rule.responseTemplate.isNotBlank()) { "El mensaje de respuesta es obligatorio." }
      if (MatchType.fromKey(rule.matchType) == MatchType.REGEX) {
        val regexError = BotReplyEngine.validateRegex(rule.triggerPattern)
        require(regexError == null) { regexError ?: "Expresión regular inválida." }
      }
      val normalized =
        rule.copy(
          name = rule.name.trim(),
          triggerPattern = rule.triggerPattern.trim(),
          responseTemplate = rule.responseTemplate.trim(),
          priority = rule.priority.coerceIn(1, 100),
          updatedAt = System.currentTimeMillis(),
        )
      if (existing == null) {
        dao.insertAutoReply(normalized)
      } else {
        dao.updateAutoReply(normalized.copy(id = existing.id))
      }
    }

  suspend fun toggleAutoReply(id: Long, enabled: Boolean) = dao.setAutoReplyEnabled(id, enabled)

  suspend fun deleteAutoReply(rule: AutoReplyEntity) = dao.deleteAutoReply(rule)

  suspend fun recordMatchUsage(botId: Long, match: ReplyMatch) {
    dao.incrementBotMessages(botId)
    when (val src = match.source) {
      is MatchSource.Command -> dao.incrementCommandUsage(src.entity.id)
      is MatchSource.AutoReply -> dao.incrementAutoReplyHit(src.entity.id)
      MatchSource.Fallback -> Unit
    }
  }

  suspend fun syncCommandsToTelegram(bot: BotEntity): Result<Int> {
    val token = decryptToken(bot)
    if (token.isBlank()) {
      return Result.failure(
        IllegalStateException("Agrega primero un token válido de @BotFather para sincronizar.")
      )
    }
    val enabled = dao.getEnabledCommandsForBot(bot.id)
    val payload =
      TgSetCommandsRequest(
        commands =
          enabled.take(100).map {
            TgBotCommand(
              command = BotReplyEngine.normalizeCommand(it.command),
              description = it.description.trim().take(256).ifBlank { "Comando /${it.command}" },
            )
          }
      )
    return try {
      val response = api.setMyCommands(token, payload)
      if (response.ok) {
        dao.updateBot(bot.copy(lastSyncAt = System.currentTimeMillis(), isVerified = true))
        log(
          bot.id,
          LogDirection.SYSTEM,
          "Comandos sincronizados",
          "Se enviaron ${payload.commands.size} comandos a Telegram (setMyCommands).",
        )
        Result.success(payload.commands.size)
      } else {
        val msg = response.description ?: "No se pudieron sincronizar los comandos."
        log(bot.id, LogDirection.ERROR, "Error de sincronización", msg)
        Result.failure(IllegalStateException(msg))
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: HttpException) {
      val msg = friendlyHttpError(e.code())
      log(bot.id, LogDirection.ERROR, "Error HTTP ${e.code()}", msg)
      Result.failure(IllegalStateException(msg))
    } catch (_: IOException) {
      val msg = "Error de red al conectar con Telegram."
      log(bot.id, LogDirection.ERROR, "Sin conexión", msg)
      Result.failure(IllegalStateException(msg))
    } catch (e: Exception) {
      val msg = redactToken(e.message ?: "Error inesperado al sincronizar comandos.", token)
      log(bot.id, LogDirection.ERROR, "Error de sincronización", msg)
      Result.failure(IllegalStateException(msg))
    }
  }

  suspend fun deleteWebhookForPolling(botId: Long, token: String): Result<Unit> =
    try {
      val response = api.deleteWebhook(token, dropPendingUpdates = false)
      if (!response.ok) {
        throw IllegalStateException(response.description ?: "No se pudo preparar el modo polling.")
      }
      log(botId, LogDirection.SYSTEM, "Modo activo listo", "Webhook desactivado para escucha directa (getUpdates).")
      Result.success(Unit)
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      val msg = redactToken(e.message ?: "No se pudo preparar el modo polling.", token)
      log(botId, LogDirection.ERROR, "Error al preparar polling", msg)
      Result.failure(IllegalStateException(msg))
    }

  suspend fun fetchUpdates(token: String, offset: Long?): Result<List<TgUpdate>> {
    return try {
      val resp = api.getUpdates(token = token, offset = offset, timeoutSeconds = 20)
      if (resp.ok) {
        Result.success(resp.result.orEmpty())
      } else {
        Result.failure(IllegalStateException(resp.description ?: "Error en getUpdates"))
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: HttpException) {
      Result.failure(IllegalStateException(friendlyHttpError(e.code())))
    } catch (e: IOException) {
      Result.failure(IOException(redactToken(e.message ?: "Error de red en getUpdates.", token)))
    } catch (e: Exception) {
      Result.failure(IllegalStateException(redactToken(e.message ?: "Error inesperado en getUpdates.", token)))
    }
  }

  private fun redactToken(message: String, token: String): String {
    if (token.isBlank()) return message
    return message.replace(token, "[TOKEN]")
  }

  private fun buildInlineKeyboard(match: ReplyMatch): TgInlineKeyboardMarkup? {
    val validButtons = match.buttons.filter { BotJsonExporter.validateButton(it) }
    val regularButtons = validButtons.filter { it.callbackData != GroupAdminPack.CLOSE_MESSAGE_CALLBACK }
    val closeButtons = validButtons.filter { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK }

    val toTgButton: (com.example.data.local.InlineButton) -> TgInlineKeyboardButton = { btn ->
      if (btn.url.isNotBlank()) {
        TgInlineKeyboardButton(text = btn.text, url = btn.url)
      } else {
        TgInlineKeyboardButton(text = btn.text, callbackData = btn.callbackData.take(64))
      }
    }

    val keyboardRows =
      buildList {
        regularButtons.chunked(2).forEach { row -> add(row.map(toTgButton)) }
        closeButtons.take(1).forEach { closeBtn -> add(listOf(toTgButton(closeBtn))) }
      }
    return if (keyboardRows.isNotEmpty()) TgInlineKeyboardMarkup(keyboardRows) else null
  }

  private val markupJsonAdapter by lazy {
    Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(TgInlineKeyboardMarkup::class.java)
  }

  suspend fun sendReply(
    token: String,
    chatId: Long,
    match: ReplyMatch,
    replyToMessageId: Long? = null,
  ): Result<Long?> =
    safeTgCall(token) {
      val markup = buildInlineKeyboard(match)
      if (!match.hasMedia) {
        val req =
          TgSendMessageRequest(
            chatId = chatId,
            text = match.text,
            parseMode = match.parseMode.apiValue,
            replyMarkup = markup,
            replyToMessageId = replyToMessageId,
          )
        val resp = api.sendMessage(token, req)
        if (!resp.ok) {
          throw IllegalStateException(resp.description ?: "Telegram no pudo enviar el mensaje.")
        }
        return@safeTgCall resp.result?.messageId
      }

      // Telegram captions support up to 1024 chars; send overflow text in a follow-up message.
      val fitsAsCaption = match.text.length <= 1024
      val caption = if (fitsAsCaption) match.text else null
      val captionMode = if (fitsAsCaption) match.parseMode.apiValue else null
      val mediaMarkup = if (fitsAsCaption) markup else null
      val mediaSrc = match.mediaSource.trim()
      val hasCached = match.cachedFileId.isNotBlank()

      var resp =
        if (hasCached) {
          try {
            sendMediaByRef(
              token = token,
              chatId = chatId,
              mediaType = match.mediaType,
              ref = match.cachedFileId,
              caption = caption,
              parseMode = captionMode,
              markup = mediaMarkup,
              replyToMessageId = replyToMessageId,
            )
          } catch (ce: CancellationException) {
            throw ce
          } catch (_: Exception) {
            // Clear stale file_id and fall back to source upload below
            clearCachedFileId(match.source)
            null
          }
        } else {
          null
        }

      if (resp == null || (!resp.ok && hasCached)) {
        if (hasCached && resp != null) {
          clearCachedFileId(match.source)
        }
        resp =
          if (MediaStorage.isLocalFile(mediaSrc)) {
            val file = File(mediaSrc)
            val textPlain = "text/plain".toMediaType()
            val chatIdPart = chatId.toString().toRequestBody(textPlain)
            val captionPart = caption?.toRequestBody(textPlain)
            val parseModePart = captionMode?.toRequestBody(textPlain)
            val markupPart =
              mediaMarkup?.let { markupJsonAdapter.toJson(it).toRequestBody("application/json".toMediaType()) }
            val replyToPart = replyToMessageId?.toString()?.toRequestBody(textPlain)
            val fileMediaType = MediaStorage.mimeTypeFor(file, match.mediaType).toMediaType()
            val fileBody = file.asRequestBody(fileMediaType)

            when (match.mediaType) {
              MediaType.PHOTO ->
                api.sendPhotoMultipart(
                  token = token,
                  chatId = chatIdPart,
                  photo = MultipartBody.Part.createFormData("photo", file.name, fileBody),
                  caption = captionPart,
                  parseMode = parseModePart,
                  replyMarkup = markupPart,
                  replyToMessageId = replyToPart,
                )
              MediaType.VIDEO ->
                api.sendVideoMultipart(
                  token = token,
                  chatId = chatIdPart,
                  video = MultipartBody.Part.createFormData("video", file.name, fileBody),
                  caption = captionPart,
                  parseMode = parseModePart,
                  replyMarkup = markupPart,
                  replyToMessageId = replyToPart,
                )
              MediaType.ANIMATION ->
                api.sendAnimationMultipart(
                  token = token,
                  chatId = chatIdPart,
                  animation = MultipartBody.Part.createFormData("animation", file.name, fileBody),
                  caption = captionPart,
                  parseMode = parseModePart,
                  replyMarkup = markupPart,
                  replyToMessageId = replyToPart,
                )
              MediaType.NONE -> throw IllegalStateException("Tipo multimedia inválido.")
            }
          } else {
            sendMediaByRef(
              token = token,
              chatId = chatId,
              mediaType = match.mediaType,
              ref = mediaSrc,
              caption = caption,
              parseMode = captionMode,
              markup = mediaMarkup,
              replyToMessageId = replyToMessageId,
            )
          }
      }

      if (!resp.ok) {
        throw IllegalStateException(resp.description ?: "Telegram no pudo enviar el archivo multimedia.")
      }

      // Cache Telegram's returned file_id so future replies send instantaneously without re-uploading!
      if (MediaStorage.isLocalFile(mediaSrc)) {
        val uploadedFileId =
          when (match.mediaType) {
            MediaType.PHOTO -> resp.result?.photo?.lastOrNull()?.fileId
            MediaType.VIDEO -> resp.result?.video?.fileId
            MediaType.ANIMATION -> resp.result?.animation?.fileId
            MediaType.NONE -> null
          }.orEmpty()
        if (uploadedFileId.isNotBlank()) {
          saveCachedFileId(match.source, uploadedFileId, mediaSrc)
        }
      }

      var finalMessageId = resp.result?.messageId
      if (!fitsAsCaption) {
        val textResp =
          api.sendMessage(
            token,
            TgSendMessageRequest(
              chatId = chatId,
              text = match.text,
              parseMode = match.parseMode.apiValue,
              replyMarkup = markup,
            ),
          )
        if (!textResp.ok) {
          throw IllegalStateException(textResp.description ?: "No se pudo enviar el texto complementario.")
        }
        finalMessageId = textResp.result?.messageId
      }
      finalMessageId
    }

  private suspend fun sendMediaByRef(
    token: String,
    chatId: Long,
    mediaType: MediaType,
    ref: String,
    caption: String?,
    parseMode: String?,
    markup: TgInlineKeyboardMarkup?,
    replyToMessageId: Long?,
  ) =
    when (mediaType) {
      MediaType.PHOTO ->
        api.sendPhoto(token, TgSendPhotoRequest(chatId, ref, caption, parseMode, markup, replyToMessageId))
      MediaType.VIDEO ->
        api.sendVideo(token, TgSendVideoRequest(chatId, ref, caption, parseMode, markup, replyToMessageId))
      MediaType.ANIMATION ->
        api.sendAnimation(token, TgSendAnimationRequest(chatId, ref, caption, parseMode, markup, replyToMessageId))
      MediaType.NONE -> throw IllegalStateException("Tipo multimedia inválido.")
    }

  private suspend fun saveCachedFileId(source: MatchSource, fileId: String, mediaSrc: String) {
    when (source) {
      is MatchSource.Command -> dao.updateCommandCachedFileId(source.entity.id, fileId, mediaSrc)
      is MatchSource.AutoReply -> dao.updateAutoReplyCachedFileId(source.entity.id, fileId, mediaSrc)
      MatchSource.Fallback -> Unit
    }
  }

  private suspend fun clearCachedFileId(source: MatchSource) {
    when (source) {
      is MatchSource.Command -> dao.updateCommandCachedFileId(source.entity.id, "", "")
      is MatchSource.AutoReply -> dao.updateAutoReplyCachedFileId(source.entity.id, "", "")
      MatchSource.Fallback -> Unit
    }
  }

  /**
   * Edits an existing bot message in place. Returns Result.success(true) when edited,
   * Result.success(false) when Telegram reports "message is not modified", or failure otherwise.
   */
  suspend fun editReply(
    token: String,
    chatId: Long,
    messageId: Long,
    match: ReplyMatch,
  ): Result<Boolean> =
    try {
      val req =
        TgEditMessageTextRequest(
          chatId = chatId,
          messageId = messageId,
          text = match.text,
          parseMode = match.parseMode.apiValue,
          replyMarkup = buildInlineKeyboard(match),
        )
      val resp = api.editMessageText(token, req)
      when {
        resp.ok -> Result.success(true)
        resp.description?.contains("message is not modified", ignoreCase = true) == true ->
          Result.success(false)
        else ->
          Result.failure(
            IllegalStateException(resp.description ?: "Telegram no pudo editar el mensaje.")
          )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: HttpException) {
      val errorBody = runCatching { e.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
      if (errorBody.contains("message is not modified", ignoreCase = true)) {
        Result.success(false)
      } else {
        Result.failure(IllegalStateException(friendlyHttpError(e.code())))
      }
    } catch (e: Exception) {
      Result.failure(IllegalStateException(redactToken(e.message ?: "Error al editar mensaje.", token)))
    }

  private val adminCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Boolean, Long>>()

  suspend fun isChatAdmin(token: String, chatId: Long, userId: Long): Boolean {
    return try {
      val resp = api.getChatMember(token, chatId, userId)
      val status = resp.result?.status
      val isAdmin = resp.ok && (status == "creator" || status == "administrator")
      adminCache["$chatId:$userId"] = isAdmin to System.currentTimeMillis()
      isAdmin
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Exception) {
      false
    }
  }

  /**
   * Cached admin check (20s TTL) to avoid hitting Telegram rate limits on frequent group messages.
   */
  suspend fun isChatAdminCached(token: String, chatId: Long, userId: Long): Boolean {
    val key = "$chatId:$userId"
    val cached = adminCache[key]
    val now = System.currentTimeMillis()
    if (cached != null && now - cached.second < 20_000L) {
      return cached.first
    }
    return isChatAdmin(token, chatId, userId)
  }

  suspend fun getChatMemberCount(token: String, chatId: Long): Result<Int> =
    safeTgCall(token) {
      val resp = api.getChatMemberCount(token, chatId)
      if (resp.ok && resp.result != null) resp.result
      else throw IllegalStateException(resp.description ?: "No se pudo consultar el conteo.")
    }

  suspend fun getChatAdministrators(token: String, chatId: Long) =
    safeTgCall(token) {
      val resp = api.getChatAdministrators(token, chatId)
      if (resp.ok && resp.result != null) resp.result
      else throw IllegalStateException(resp.description ?: "No se pudieron obtener administradores.")
    }

  suspend fun banChatMember(
    token: String,
    chatId: Long,
    userId: Long,
    untilEpochSeconds: Long? = null,
  ): Result<Unit> =
    safeTgCall(token) {
      val resp =
        api.banChatMember(
          token,
          TgBanChatMemberRequest(
            chatId = chatId,
            userId = userId,
            untilDate = untilEpochSeconds,
          ),
        )
      if (!resp.ok) throw IllegalStateException(resp.description ?: "Telegram rechazó el bloqueo.")
    }

  suspend fun unbanChatMember(token: String, chatId: Long, userId: Long): Result<Unit> =
    safeTgCall(token) {
      val resp =
        api.unbanChatMember(
          token,
          TgUnbanChatMemberRequest(chatId = chatId, userId = userId, onlyIfBanned = false),
        )
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudo desbloquear.")
    }

  suspend fun setChatMemberMuted(
    token: String,
    chatId: Long,
    userId: Long,
    muted: Boolean,
    untilEpochSeconds: Long?,
  ): Result<Unit> =
    safeTgCall(token) {
      val resp =
        api.restrictChatMember(
          token,
          TgRestrictChatMemberRequest(
            chatId = chatId,
            userId = userId,
            permissions = TgChatPermissions(canSendMessages = !muted),
            untilDate = untilEpochSeconds,
          ),
        )
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudo modificar permisos.")
    }

  suspend fun setChatLocked(token: String, chatId: Long, locked: Boolean): Result<Unit> =
    safeTgCall(token) {
      val resp =
        api.setChatPermissions(
          token,
          TgSetChatPermissionsRequest(
            chatId = chatId,
            permissions = TgChatPermissions(canSendMessages = !locked),
          ),
        )
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudieron cambiar permisos del grupo.")
    }

  suspend fun pinChatMessage(token: String, chatId: Long, messageId: Long): Result<Unit> =
    safeTgCall(token) {
      val resp = api.pinChatMessage(token, TgPinMessageRequest(chatId = chatId, messageId = messageId))
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudo fijar el mensaje.")
    }

  suspend fun unpinChatMessage(token: String, chatId: Long, messageId: Long?): Result<Unit> =
    safeTgCall(token) {
      val resp = api.unpinChatMessage(token, TgUnpinMessageRequest(chatId = chatId, messageId = messageId))
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudo desfijar el mensaje.")
    }

  suspend fun deleteMessage(token: String, chatId: Long, messageId: Long): Result<Unit> =
    safeTgCall(token) {
      val resp = api.deleteMessage(token, TgDeleteMessageRequest(chatId = chatId, messageId = messageId))
      if (!resp.ok) throw IllegalStateException(resp.description ?: "No se pudo borrar el mensaje.")
    }

  private suspend fun <T> safeTgCall(token: String, block: suspend () -> T): Result<T> {
    return try {
      Result.success(block())
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: HttpException) {
      Result.failure(IllegalStateException(friendlyHttpError(e.code())))
    } catch (e: Exception) {
      Result.failure(IllegalStateException(redactToken(e.message ?: "Error de Telegram.", token)))
    }
  }

  suspend fun answerCallback(token: String, callbackId: String, text: String? = null) {
    runCatching {
      api.answerCallbackQuery(token, com.example.data.remote.TgAnswerCallbackRequest(callbackId, text))
    }
  }

  suspend fun updateLastUpdateId(botId: Long, updateId: Long) {
    dao.updateLastUpdateId(botId, updateId)
  }

  suspend fun importJsonConfig(botId: Long, rawJson: String): Result<Pair<Int, Int>> = runCatching {
    val parsed = BotJsonExporter.parse(botId, rawJson).getOrThrow()
    var cmdCount = 0
    parsed.commands.forEach { cmd ->
      try {
        dao.insertCommand(cmd)
        cmdCount++
      } catch (_: Exception) {
        // Skip duplicate commands cleanly
      }
    }
    parsed.autoReplies.forEach { dao.insertAutoReply(it) }
    parsed.security?.let { sec ->
      val currentBot = dao.getBotById(botId)
      if (currentBot != null) {
        dao.updateBot(
          currentBot.copy(
            antiLinkEnabled = sec.antiLinkEnabled,
            antiLinkWarnLimit = sec.antiLinkWarnLimit,
            antiLinkAction = sec.antiLinkAction,
            allowedDomains = sec.allowedDomains,
            captchaEnabled = sec.captchaEnabled,
            antiFloodEnabled = sec.antiFloodEnabled,
            antiFloodLimit = sec.antiFloodLimit,
            cleanServiceMessages = sec.cleanServiceMessages,
            autoDeleteWarningSec = sec.autoDeleteWarningSec,
            blockForwards = sec.blockForwards,
            blockStickers = sec.blockStickers,
            blockGifs = sec.blockGifs,
            blockVoiceAudio = sec.blockVoiceAudio,
            bannedWords = sec.bannedWords,
            nightModeEnabled = sec.nightModeEnabled,
            nightModeStartHour = sec.nightModeStartHour,
            nightModeEndHour = sec.nightModeEndHour,
            nightModeChatId = sec.nightModeChatId,
            autoStartOnBoot = sec.autoStartOnBoot,
            logChannelId = sec.logChannelId,
            raidModeEnabled = sec.raidModeEnabled,
            adminOnlyMode = sec.adminOnlyMode,
            progressivePunishment = sec.progressivePunishment,
            blockExcessiveCaps = sec.blockExcessiveCaps,
            maxMessageLength = sec.maxMessageLength,
            maxMentions = sec.maxMentions,
            captchaTimeoutSec = sec.captchaTimeoutSec,
            blockDuplicateMessages = sec.blockDuplicateMessages,
            blockUnauthorizedBots = sec.blockUnauthorizedBots,
            trustedUserIds = sec.trustedUserIds,
            blockSuspiciousText = sec.blockSuspiciousText,
          )
        )
      }
    }
    val securityNote = if (parsed.security != null) " + ajustes de seguridad" else ""
    log(
      botId,
      LogDirection.SYSTEM,
      "Configuración importada",
      "Se añadieron $cmdCount comandos y ${parsed.autoReplies.size} reglas automáticas$securityNote.",
    )
    cmdCount to parsed.autoReplies.size
  }

  suspend fun log(
    botId: Long,
    direction: LogDirection,
    title: String,
    detail: String,
    chatInfo: String = "",
  ) {
    if (dao.getBotById(botId) == null) return
    try {
      dao.insertLog(
        BotLogEntity(
          botId = botId,
          direction = direction.name,
          title = title,
          detail = detail.take(500),
          chatInfo = chatInfo,
        )
      )
    } catch (_: SQLiteConstraintException) {
      // Bot was deleted concurrently by another coroutine; skip orphan log cleanly.
    }
  }

  suspend fun clearLogs(botId: Long) = dao.clearLogsForBot(botId)

  private fun friendlyHttpError(code: Int): String =
    when (code) {
      401 -> "Token inválido o revocado (HTTP 401). Verifica el token en @BotFather."
      404 -> "Bot no encontrado en Telegram (HTTP 404). Revisa el token."
      409 -> "Conflicto: otro proceso o webhook está usando este bot (HTTP 409)."
      429 -> "Límite de peticiones de Telegram alcanzado (HTTP 429). Reintenta en unos segundos."
      else -> "Error HTTP $code de la API de Telegram."
    }

  companion object {
    const val JOIN_GIVEAWAY_PREFIX = "tf_join_giveaway:"
  }
}
