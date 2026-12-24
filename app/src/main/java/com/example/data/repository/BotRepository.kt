package com.example.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotDao
import com.example.data.local.BotEntity
import com.example.data.local.BotLogEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButtonCodec
import com.example.data.local.LogDirection
import com.example.data.local.MatchType
import com.example.data.local.MediaStorage
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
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
import com.example.data.remote.TgSendMessageRequest
import com.example.data.remote.TgSendPhotoRequest
import com.example.data.remote.TgSendVideoRequest
import com.example.data.remote.TgSetCommandsRequest
import com.example.data.remote.TgUnbanChatMemberRequest
import com.example.data.remote.TgUnpinMessageRequest
import com.example.data.remote.TgUpdate
import com.example.data.remote.TgUser
import com.example.data.security.TokenCipher
import com.example.domain.BotJsonExporter
import com.example.domain.BotReplyEngine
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

  suspend fun incrementWarn(botId: Long, chatId: Long, userId: Long, reason: String): Int {
    val current = dao.getUserWarn(botId, chatId, userId)?.count ?: 0
    val next = current + 1
    if (dao.getBotById(botId) != null) {
      try {
        dao.upsertUserWarn(
          UserWarnEntity(
            botId = botId,
            chatId = chatId,
            userId = userId,
            count = next,
            lastReason = reason.take(180),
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

  suspend fun isChatAdmin(token: String, chatId: Long, userId: Long): Boolean {
    return try {
      val resp = api.getChatMember(token, chatId, userId)
      val status = resp.result?.status
      resp.ok && (status == "creator" || status == "administrator")
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Exception) {
      false
    }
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

  suspend fun banChatMember(token: String, chatId: Long, userId: Long): Result<Unit> =
    safeTgCall(token) {
      val resp = api.banChatMember(token, TgBanChatMemberRequest(chatId = chatId, userId = userId))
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
    log(
      botId,
      LogDirection.SYSTEM,
      "Configuración importada",
      "Se añadieron $cmdCount comandos y ${parsed.autoReplies.size} reglas automáticas.",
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
}
