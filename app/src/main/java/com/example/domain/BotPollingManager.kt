package com.example.domain

import com.example.data.local.LogDirection
import com.example.data.repository.BotRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Manages live long-polling Telegram bot runners inside the app process.
 */
class BotPollingManager(private val repository: BotRepository) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val jobs = mutableMapOf<Long, Job>()

  private val _activeBotIds = MutableStateFlow<Set<Long>>(emptySet())
  val activeBotIds: StateFlow<Set<Long>> = _activeBotIds.asStateFlow()

  fun startBot(botId: Long, onStatusMessage: (String) -> Unit = {}) {
    if (jobs[botId]?.isActive == true) return

    val job =
      scope.launch {
        val bot = repository.getBot(botId)
        if (bot == null) {
          onStatusMessage("No se encontró el bot.")
          return@launch
        }
        val token = repository.decryptToken(bot)
        if (token.isBlank()) {
          onStatusMessage("Agrega un token válido de @BotFather antes de iniciar el bot.")
          repository.setBotRunning(botId, false)
          return@launch
        }

        _activeBotIds.value = _activeBotIds.value + botId
        repository.setBotRunning(botId, true)
        repository.log(
          botId,
          LogDirection.SYSTEM,
          "Bot iniciado",
          "Escuchando mensajes entrantes de Telegram mediante long-polling.",
        )
        onStatusMessage("${bot.name} está activo y escuchando mensajes.")

        // Ensure webhook is cleared so getUpdates receives messages.
        repository.deleteWebhookForPolling(botId, token)

        var offset: Long? = if (bot.lastUpdateId > 0) bot.lastUpdateId + 1 else null
        var backoffMs = 1500L

        try {
          while (isActive) {
            val latestBot = repository.getBot(botId) ?: break
            val result = repository.fetchUpdates(token, offset)
            result.fold(
              onSuccess = { updates ->
                backoffMs = 1500L
                for (update in updates) {
                  offset = update.updateId + 1
                  repository.updateLastUpdateId(botId, update.updateId)

                  val message = update.message
                  val callback = update.callbackQuery

                  if (message != null && !message.text.isNullOrBlank()) {
                    val user = message.from
                    val displayName =
                      listOfNotNull(user?.firstName, user?.lastName)
                        .joinToString(" ")
                        .ifBlank { message.chat.title ?: "Usuario" }
                    val handle = user?.username?.let { "@$it" } ?: "@id_${user?.id ?: 0}"
                    val chatLabel = "Chat ${message.chat.id} · $displayName"

                    repository.log(
                      botId,
                      LogDirection.INCOMING,
                      "Mensaje recibido",
                      message.text,
                      chatLabel,
                    )

                    val commands = repository.getEnabledCommands(botId)
                    val rules = repository.getEnabledAutoReplies(botId)
                    val match =
                      BotReplyEngine.evaluate(
                        bot = latestBot,
                        commands = commands,
                        autoReplies = rules,
                        context =
                          IncomingContext(
                            text = message.text,
                            userName = displayName,
                            usernameHandle = handle,
                            chatId = message.chat.id,
                            botUsername = latestBot.username,
                          ),
                      )

                    if (match != null) {
                      val sendRes = repository.sendReply(token, message.chat.id, match)
                      sendRes.fold(
                        onSuccess = {
                          repository.recordMatchUsage(botId, match)
                          repository.log(
                            botId,
                            LogDirection.OUTGOING,
                            match.sourceLabel,
                            match.text,
                            chatLabel,
                          )
                        },
                        onFailure = { err ->
                          repository.log(
                            botId,
                            LogDirection.ERROR,
                            "No se pudo responder",
                            err.message ?: "Error al enviar mensaje.",
                            chatLabel,
                          )
                        },
                      )
                    }
                  } else if (callback != null) {
                    val dataText = callback.data.orEmpty()
                    val chatId = callback.message?.chat?.id
                    repository.answerCallback(token, callback.id)
                    if (chatId != null && dataText.isNotBlank()) {
                      val commands = repository.getEnabledCommands(botId)
                      val rules = repository.getEnabledAutoReplies(botId)
                      val displayName = callback.from.firstName.ifBlank { "Usuario" }
                      val handle = callback.from.username?.let { "@$it" } ?: "@id_${callback.from.id}"
                      val match =
                        BotReplyEngine.evaluate(
                          bot = latestBot,
                          commands = commands,
                          autoReplies = rules,
                          context =
                            IncomingContext(
                              text = dataText,
                              userName = displayName,
                              usernameHandle = handle,
                              chatId = chatId,
                              botUsername = latestBot.username,
                            ),
                        )
                      if (match != null) {
                        repository.sendReply(token, chatId, match).onSuccess {
                          repository.recordMatchUsage(botId, match)
                          repository.log(
                            botId,
                            LogDirection.OUTGOING,
                            "Botón → ${match.sourceLabel}",
                            match.text,
                            "Chat $chatId · $displayName",
                          )
                        }
                      }
                    }
                  }
                }
              },
              onFailure = { err ->
                repository.log(
                  botId,
                  LogDirection.ERROR,
                  "Reintentando conexión",
                  err.message ?: "Error temporal de red.",
                )
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
              },
            )
          }
        } catch (ce: CancellationException) {
          throw ce
        } finally {
          _activeBotIds.value = _activeBotIds.value - botId
          jobs.remove(botId)
        }
      }
    jobs[botId] = job
  }

  fun stopBot(botId: Long, onStatusMessage: (String) -> Unit = {}) {
    val job = jobs.remove(botId)
    job?.cancel()
    _activeBotIds.value = _activeBotIds.value - botId
    scope.launch {
      repository.setBotRunning(botId, false)
      repository.log(botId, LogDirection.SYSTEM, "Bot detenido", "Se pausó la escucha de mensajes.")
      onStatusMessage("Bot detenido.")
    }
  }

  fun stopAll() {
    jobs.values.forEach { it.cancel() }
    jobs.clear()
    _activeBotIds.value = emptySet()
  }
}
