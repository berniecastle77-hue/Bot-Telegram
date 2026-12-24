package com.example.domain

import com.example.data.local.GroupAdminPack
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
  private val groupAdminExecutor = GroupAdminActionExecutor(repository)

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

                  // Welcome newly joined members automatically using /bienvenida if configured
                  val newMembers = message?.newChatMembers
                  if (message != null && !newMembers.isNullOrEmpty()) {
                    val commands = repository.getEnabledCommands(botId)
                    val welcomeCmd = commands.firstOrNull { it.command.equals("bienvenida", ignoreCase = true) }
                    if (welcomeCmd != null) {
                      for (member in newMembers.filter { !it.isBot }) {
                        val memberName = member.firstName.ifBlank { "nuevo miembro" }
                        val handle = member.username?.let { "@$it" } ?: "@id_${member.id}"
                        val match =
                          BotReplyEngine.evaluate(
                            bot = latestBot,
                            commands = listOf(welcomeCmd),
                            autoReplies = emptyList(),
                            context =
                              IncomingContext(
                                text = "/bienvenida",
                                userName = memberName,
                                usernameHandle = handle,
                                chatId = message.chat.id,
                                botUsername = latestBot.username,
                                groupTitle = message.chat.title ?: "este grupo",
                              ),
                          )
                        if (match != null) {
                          repository.sendReply(token, message.chat.id, match)
                        }
                      }
                    }
                  }

                  // Farewell departing members automatically using /despedida if configured
                  val leftMember = message?.leftChatMember
                  if (message != null && leftMember != null && !leftMember.isBot) {
                    val commands = repository.getEnabledCommands(botId)
                    val farewellCmd = commands.firstOrNull { it.command.equals("despedida", ignoreCase = true) }
                    if (farewellCmd != null) {
                      val memberName = leftMember.firstName.ifBlank { "miembro" }
                      val handle = leftMember.username?.let { "@$it" } ?: "@id_${leftMember.id}"
                      val match =
                        BotReplyEngine.evaluate(
                          bot = latestBot,
                          commands = listOf(farewellCmd),
                          autoReplies = emptyList(),
                          context =
                            IncomingContext(
                              text = "/despedida",
                              userName = memberName,
                              usernameHandle = handle,
                              chatId = message.chat.id,
                              botUsername = latestBot.username,
                              groupTitle = message.chat.title ?: "este grupo",
                            ),
                        )
                      if (match != null) {
                        repository.sendReply(token, message.chat.id, match)
                      }
                    }
                  }

                  // Auto-delete any link sent by non-admin members (text or media captions) + warn / kick at 3/3
                  if (message != null && (!message.text.isNullOrBlank() || !message.caption.isNullOrBlank() || !message.entities.isNullOrEmpty() || !message.captionEntities.isNullOrEmpty())) {
                    val user = message.from
                    val displayName =
                      listOfNotNull(user?.firstName, user?.lastName)
                        .joinToString(" ")
                        .ifBlank { message.chat.title ?: "Usuario" }
                    val chatLabel = "Chat ${message.chat.id} · $displayName"
                    if (groupAdminExecutor.tryHandleAntiLink(latestBot, token, message, chatLabel)) {
                      continue
                    }
                  }

                  if (message != null && !message.text.isNullOrBlank()) {
                    val user = message.from
                    val displayName =
                      listOfNotNull(user?.firstName, user?.lastName)
                        .joinToString(" ")
                        .ifBlank { message.chat.title ?: "Usuario" }
                    val handle = user?.username?.let { "@$it" } ?: "@id_${user?.id ?: 0}"
                    val groupTitle = message.chat.title ?: "este grupo"
                    val chatLabel = "Chat ${message.chat.id} · $displayName"

                    repository.log(
                      botId,
                      LogDirection.INCOMING,
                      "Mensaje recibido",
                      message.text,
                      chatLabel,
                    )

                    // Execute real Telegram group-admin moderation actions when applicable
                    val handledModeration =
                      groupAdminExecutor.tryExecute(
                        bot = latestBot,
                        token = token,
                        message = message,
                        chatLabel = chatLabel,
                      )
                    if (handledModeration) {
                      continue
                    }

                    val targetName =
                      message.replyToMessage?.from?.let {
                        it.username?.let { u -> "@$u" } ?: it.firstName
                      }.orEmpty()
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
                            groupTitle = groupTitle,
                            targetName = targetName,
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
                    val messageId = callback.message?.messageId
                    if (dataText == GroupAdminPack.CLOSE_MESSAGE_CALLBACK) {
                      repository.answerCallback(token, callback.id, "Cerrado")
                      if (chatId != null && messageId != null) {
                        repository.deleteMessage(token, chatId, messageId).fold(
                          onSuccess = {
                            repository.log(
                              botId,
                              LogDirection.SYSTEM,
                              "Mensaje cerrado (Listo)",
                              "Se eliminó la ventana #$messageId al pulsar Listo.",
                              "Chat $chatId",
                            )
                          },
                          onFailure = { err ->
                            repository.log(
                              botId,
                              LogDirection.ERROR,
                              "No se pudo cerrar el mensaje",
                              err.message ?: "Verifica que el bot pueda eliminar mensajes.",
                              "Chat $chatId",
                            )
                          },
                        )
                      }
                      continue
                    }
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
                        val chatInfo = "Chat $chatId · $displayName"
                        val currentHasMedia = callback.message?.hasMedia == true
                        val canEditInPlace = messageId != null && !currentHasMedia && !match.hasMedia
                        if (canEditInPlace) {
                          repository.editReply(token, chatId, messageId, match).fold(
                            onSuccess = { edited ->
                              if (edited) {
                                repository.recordMatchUsage(botId, match)
                                repository.log(
                                  botId,
                                  LogDirection.OUTGOING,
                                  "Editado → ${match.sourceLabel}",
                                  match.text,
                                  chatInfo,
                                )
                              }
                            },
                            onFailure = {
                              repository.sendReply(token, chatId, match).onSuccess {
                                repository.recordMatchUsage(botId, match)
                                repository.log(
                                  botId,
                                  LogDirection.OUTGOING,
                                  "Botón → ${match.sourceLabel}",
                                  match.text,
                                  chatInfo,
                                )
                              }
                            },
                          )
                        } else {
                          if (messageId != null && (currentHasMedia || match.hasMedia)) {
                            repository.deleteMessage(token, chatId, messageId)
                          }
                          repository.sendReply(token, chatId, match).onSuccess {
                            repository.recordMatchUsage(botId, match)
                            repository.log(
                              botId,
                              LogDirection.OUTGOING,
                              "Botón → ${match.sourceLabel}",
                              match.text,
                              chatInfo,
                            )
                          }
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

  fun stopBot(
    botId: Long,
    logOnStop: Boolean = true,
    onStatusMessage: (String) -> Unit = {},
  ) {
    val job = jobs.remove(botId)
    job?.cancel()
    _activeBotIds.value = _activeBotIds.value - botId
    if (!logOnStop) return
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
