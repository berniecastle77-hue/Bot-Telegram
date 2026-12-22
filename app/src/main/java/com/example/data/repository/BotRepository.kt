package com.example.data.repository

import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotDao
import com.example.data.local.BotEntity
import com.example.data.local.BotLogEntity
import com.example.data.local.InlineButtonCodec
import com.example.data.local.LogDirection
import com.example.data.local.MatchType
import com.example.data.local.ParseMode
import com.example.data.remote.TelegramApiService
import com.example.data.remote.TgBotCommand
import com.example.data.remote.TgInlineKeyboardButton
import com.example.data.remote.TgInlineKeyboardMarkup
import com.example.data.remote.TgSendMessageRequest
import com.example.data.remote.TgSetCommandsRequest
import com.example.data.remote.TgUpdate
import com.example.data.remote.TgUser
import com.example.data.security.TokenCipher
import com.example.domain.BotJsonExporter
import com.example.domain.BotReplyEngine
import com.example.domain.MatchSource
import com.example.domain.ReplyMatch
import kotlinx.coroutines.flow.Flow
import retrofit2.HttpException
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
          name = "Bot de Ejemplo (Local)",
          username = "@demo_local_bot",
          description = "Plantilla local para probar comandos y respuestas en el simulador sin token.",
          fallbackReply =
            "No entendí «{mensaje}». Prueba con /ayuda, /horario o escribe «precio».",
          fallbackEnabled = true,
          defaultParseMode = ParseMode.HTML.name,
          isVerified = false,
          isDemoTemplate = true,
        )
      )

    val demoCommands =
      listOf(
        BotCommandEntity(
          botId = botId,
          command = "start",
          description = "Saludo de bienvenida",
          responseTemplate =
            "¡Hola <b>{nombre}</b>! 👋\nSoy un bot de prueba creado en <b>TeleForge</b>.\n\nUsa /ayuda para ver todo lo que puedo hacer.",
          parseMode = ParseMode.HTML.name,
          buttonsJson =
            InlineButtonCodec.encode(
              listOf(
                com.example.data.local.InlineButton("Ver comandos", callbackData = "cmd_ayuda"),
                com.example.data.local.InlineButton("Sitio Telegram", url = "https://core.telegram.org/bots"),
              )
            ),
          sortOrder = 0,
        ),
        BotCommandEntity(
          botId = botId,
          command = "ayuda",
          description = "Lista de comandos útiles",
          responseTemplate =
            "<b>Comandos disponibles:</b>\n• /start — Bienvenida\n• /horario — Horario de atención\n• /estado — Fecha y hora actual\n• /info &lt;tema&gt; — Consulta rápida",
          parseMode = ParseMode.HTML.name,
          sortOrder = 1,
        ),
        BotCommandEntity(
          botId = botId,
          command = "horario",
          description = "Horario de atención",
          responseTemplate =
            "Atendemos de lunes a viernes de 09:00 a 18:00.\nConsulta realizada el {fecha} a las {hora}.",
          parseMode = ParseMode.PLAIN.name,
          sortOrder = 2,
        ),
        BotCommandEntity(
          botId = botId,
          command = "info",
          description = "Consulta con argumentos",
          responseTemplate = "Consultaste sobre: <b>{args}</b>\nChat ID: <code>{chat_id}</code>",
          parseMode = ParseMode.HTML.name,
          sortOrder = 3,
        ),
      )
    demoCommands.forEach { dao.insertCommand(it) }

    val demoRules =
      listOf(
        AutoReplyEntity(
          botId = botId,
          name = "Saludo automático",
          triggerPattern = "hola, buenas, hey, saludos",
          matchType = MatchType.CONTAINS.name,
          responseTemplate = "¡Hola {nombre}! ¿En qué puedo ayudarte hoy? Prueba /ayuda.",
          parseMode = ParseMode.PLAIN.name,
          priority = 80,
        ),
        AutoReplyEntity(
          botId = botId,
          name = "Consulta de precios",
          triggerPattern = "precio, costo, tarifa, cuanto cuesta",
          matchType = MatchType.CONTAINS.name,
          responseTemplate =
            "Nuestros planes empiezan desde <b>$9/mes</b>.\nEscribe tu correo o pulsa el botón para más detalles.",
          parseMode = ParseMode.HTML.name,
          buttonsJson =
            InlineButtonCodec.encode(
              listOf(com.example.data.local.InlineButton("Hablar con soporte", callbackData = "soporte"))
            ),
          priority = 70,
        ),
        AutoReplyEntity(
          botId = botId,
          name = "Detectar correo (Regex)",
          triggerPattern = "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}",
          matchType = MatchType.REGEX.name,
          responseTemplate =
            "Gracias {nombre}, recibimos tu correo en el mensaje «{mensaje}». Te contactaremos pronto.",
          parseMode = ParseMode.PLAIN.name,
          priority = 60,
        ),
      )
    demoRules.forEach { dao.insertAutoReply(it) }

    log(
      botId = botId,
      direction = LogDirection.SYSTEM,
      title = "Plantilla de ejemplo cargada",
      detail = "Lista para probar en el simulador. Agrega un token real cuando quieras conectarla.",
    )
    botId
  }

  suspend fun deleteBot(bot: BotEntity) {
    dao.deleteBot(bot)
  }

  suspend fun setBotRunning(botId: Long, running: Boolean) {
    dao.setBotRunning(botId, running)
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
    } catch (e: HttpException) {
      val msg = friendlyHttpError(e.code())
      log(bot.id, LogDirection.ERROR, "Error HTTP ${e.code()}", msg)
      Result.failure(IllegalStateException(msg))
    } catch (_: IOException) {
      val msg = "Error de red al conectar con Telegram."
      log(bot.id, LogDirection.ERROR, "Sin conexión", msg)
      Result.failure(IllegalStateException(msg))
    }
  }

  suspend fun deleteWebhookForPolling(botId: Long, token: String): Result<Unit> = runCatching {
    val response = api.deleteWebhook(token, dropPendingUpdates = false)
    if (!response.ok) {
      throw IllegalStateException(response.description ?: "No se pudo preparar el modo polling.")
    }
    log(botId, LogDirection.SYSTEM, "Modo activo listo", "Webhook desactivado para escucha directa (getUpdates).")
  }

  suspend fun fetchUpdates(token: String, offset: Long?): Result<List<TgUpdate>> {
    return try {
      val resp = api.getUpdates(token = token, offset = offset, timeoutSeconds = 20)
      if (resp.ok) {
        Result.success(resp.result.orEmpty())
      } else {
        Result.failure(IllegalStateException(resp.description ?: "Error en getUpdates"))
      }
    } catch (e: HttpException) {
      Result.failure(IllegalStateException(friendlyHttpError(e.code())))
    } catch (e: IOException) {
      Result.failure(e)
    }
  }

  suspend fun sendReply(
    token: String,
    chatId: Long,
    match: ReplyMatch,
  ): Result<Unit> = runCatching {
    val keyboardRows =
      match.buttons
        .filter { BotJsonExporter.validateButton(it) }
        .chunked(2)
        .map { row ->
          row.map { btn ->
            if (btn.url.isNotBlank()) {
              TgInlineKeyboardButton(text = btn.text, url = btn.url)
            } else {
              TgInlineKeyboardButton(text = btn.text, callbackData = btn.callbackData.take(64))
            }
          }
        }
    val markup = if (keyboardRows.isNotEmpty()) TgInlineKeyboardMarkup(keyboardRows) else null

    val req =
      TgSendMessageRequest(
        chatId = chatId,
        text = match.text,
        parseMode = match.parseMode.apiValue,
        replyMarkup = markup,
      )
    val resp = api.sendMessage(token, req)
    if (!resp.ok) {
      throw IllegalStateException(resp.description ?: "Telegram no pudo enviar el mensaje.")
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
    dao.insertLog(
      BotLogEntity(
        botId = botId,
        direction = direction.name,
        title = title,
        detail = detail.take(500),
        chatInfo = chatInfo,
      )
    )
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
