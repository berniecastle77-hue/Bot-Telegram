package com.example.domain

import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButtonCodec
import com.example.data.local.LogDirection
import com.example.data.local.ParseMode
import com.example.data.repository.BotRepository
import java.util.Calendar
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
 * Manages live long-polling Telegram bot runners inside the app process,
 * notifying [onActiveCountChanged] so BotPollingService keeps polling alive in foreground.
 */
class BotPollingManager(
  private val repository: BotRepository,
  private val onActiveCountChanged: (Int) -> Unit = {},
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val jobs = mutableMapOf<Long, Job>()
  private val captchaTimeouts = java.util.concurrent.ConcurrentHashMap<String, Job>()
  private val groupAdminExecutor = GroupAdminActionExecutor(repository)

  private val _activeBotIds = MutableStateFlow<Set<Long>>(emptySet())
  val activeBotIds: StateFlow<Set<Long>> = _activeBotIds.asStateFlow()

  private fun updateActiveIds(transform: (Set<Long>) -> Set<Long>) {
    val updated = transform(_activeBotIds.value)
    if (updated != _activeBotIds.value) {
      _activeBotIds.value = updated
      onActiveCountChanged(updated.size)
    }
  }

  private fun scheduleAutoDelete(token: String, chatId: Long, messageId: Long, delaySec: Int) {
    if (delaySec <= 0) return
    scope.launch {
      delay(delaySec * 1000L)
      repository.deleteMessage(token, chatId, messageId)
    }
  }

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

        updateActiveIds { it + botId }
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

        // Lightweight background loop for scheduled announcements & automatic night mode
        val schedulerJob =
          scope.launch {
            while (isActive) {
              runCatching {
                val currentBot = repository.getBot(botId) ?: return@runCatching
                val now = System.currentTimeMillis()
                // 1) Due scheduled announcements
                val dueList = repository.getDueScheduledMessages(botId, now)
                for (scheduled in dueList) {
                  val match =
                    ReplyMatch(
                      text = scheduled.messageText,
                      parseMode = ParseMode.fromKey(scheduled.parseMode),
                      buttons = InlineButtonCodec.decode(scheduled.buttonsJson),
                      source = MatchSource.Fallback,
                      sourceLabel = "Programado: ${scheduled.title}",
                    )
                  repository.sendReply(token, scheduled.chatId, match).fold(
                    onSuccess = {
                      repository.markScheduledMessageSent(scheduled, now)
                      repository.log(
                        botId,
                        LogDirection.OUTGOING,
                        "Programado → ${scheduled.title}",
                        scheduled.messageText,
                        "Chat ${scheduled.chatId}",
                      )
                      repository.sendModLog(
                        bot = currentBot,
                        token = token,
                        icon = "🗓",
                        title = "MENSAJE PROGRAMADO ENVIADO",
                        detailHtml =
                          ModLogFormatter.buildDetail(
                            chatLabelHtml = ModLogFormatter.formatChatById(scheduled.chatId),
                            moderatorHtml = "Programador automático",
                            action = "Anuncio enviado: ${scheduled.title}",
                            result = "OK",
                            messageSnippet = scheduled.messageText,
                            botUsername = currentBot.username,
                            hashtags = listOf("programado", "anuncio"),
                          ),
                      )
                    },
                    onFailure = { err ->
                      // Retry next cycle by pushing slightly forward on failure
                      repository.markScheduledMessageSent(scheduled, now)
                      repository.log(
                        botId,
                        LogDirection.ERROR,
                        "Error programado: ${scheduled.title}",
                        err.message ?: "No se pudo enviar el anuncio.",
                        "Chat ${scheduled.chatId}",
                      )
                      repository.sendModLog(
                        bot = currentBot,
                        token = token,
                        icon = "⚠️",
                        title = "ERROR EN PROGRAMADO",
                        detailHtml =
                          ModLogFormatter.buildDetail(
                            chatLabelHtml = ModLogFormatter.formatChatById(scheduled.chatId),
                            moderatorHtml = "Programador automático",
                            action = "Falló anuncio: ${scheduled.title}",
                            result = "Error: ${err.message ?: "no se pudo enviar"}",
                            messageSnippet = scheduled.messageText,
                            botUsername = currentBot.username,
                            hashtags = listOf("programado", "error"),
                          ),
                      )
                    },
                  )
                }

                // 2) Automatic night mode (/lock /unlock)
                if (currentBot.nightModeEnabled && currentBot.nightModeChatId.isNotBlank()) {
                  val chatIds = ContentFilter.parseChatIds(currentBot.nightModeChatId)
                  val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                  val shouldLock =
                    ContentFilter.isNightModeActive(
                      currentHour = hour,
                      startHour = currentBot.nightModeStartHour,
                      endHour = currentBot.nightModeEndHour,
                    )
                  val desiredState = if (shouldLock) "LOCKED" else "UNLOCKED"
                  if (chatIds.isNotEmpty() && desiredState != currentBot.nightModeLastState) {
                    var anySuccess = false
                    chatIds.forEach { targetChatId ->
                      val res = repository.setChatLocked(token, targetChatId, locked = shouldLock)
                      if (res.isSuccess) {
                        anySuccess = true
                        val notice =
                          if (shouldLock) "🌙 <b>Modo nocturno activado</b>\nEl chat queda cerrado hasta las ${currentBot.nightModeEndHour}:00."
                          else "☀️ <b>Modo nocturno finalizado</b>\nTodos los miembros pueden escribir nuevamente."
                        val noticeMatch =
                          ReplyMatch(
                            text = notice,
                            parseMode = ParseMode.HTML,
                            buttons = emptyList(),
                            source = MatchSource.Fallback,
                            sourceLabel = "Modo nocturno",
                          )
                        repository.sendReply(token, targetChatId, noticeMatch)
                        repository.log(
                          botId,
                          LogDirection.SYSTEM,
                          if (shouldLock) "Modo nocturno: bloqueado" else "Modo nocturno: abierto",
                          "Chat $targetChatId actualizado automáticamente.",
                          "Chat $targetChatId",
                        )
                        repository.sendModLog(
                          bot = currentBot,
                          token = token,
                          icon = if (shouldLock) "🌙" else "☀️",
                          title = if (shouldLock) "MODO NOCTURNO · BLOQUEADO" else "MODO NOCTURNO · ABIERTO",
                          detailHtml =
                            ModLogFormatter.buildDetail(
                              chatLabelHtml = ModLogFormatter.formatChatById(targetChatId),
                              moderatorHtml = "Programador automático",
                              action =
                                if (shouldLock) "Chat cerrado hasta las ${currentBot.nightModeEndHour}:00"
                                else "Chat abierto automáticamente",
                              result = "OK",
                              extras = listOf("Horario" to "${currentBot.nightModeStartHour}:00 – ${currentBot.nightModeEndHour}:00"),
                              botUsername = currentBot.username,
                              hashtags = listOf("modonocturno", if (shouldLock) "lock" else "unlock"),
                            ),
                        )
                      } else {
                        repository.log(
                          botId,
                          LogDirection.ERROR,
                          "Error modo nocturno",
                          res.exceptionOrNull()?.message ?: "No se pudieron cambiar permisos.",
                          "Chat $targetChatId",
                        )
                        repository.sendModLog(
                          bot = currentBot,
                          token = token,
                          icon = "⚠️",
                          title = "ERROR MODO NOCTURNO",
                          detailHtml =
                            ModLogFormatter.buildDetail(
                              chatLabelHtml = ModLogFormatter.formatChatById(targetChatId),
                              moderatorHtml = "Programador automático",
                              action = if (shouldLock) "Intento de bloqueo fallido" else "Intento de apertura fallido",
                              result = "Error: ${res.exceptionOrNull()?.message ?: "sin permisos"}",
                              botUsername = currentBot.username,
                              hashtags = listOf("modonocturno", "error"),
                            ),
                        )
                      }
                    }
                    if (anySuccess) {
                      repository.updateNightModeLastState(botId, desiredState)
                    }
                  }
                }
              }
              delay(60_000L)
            }
          }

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
                  val editedMessage = update.editedMessage
                  val callback = update.callbackQuery

                  val onDelete = { cId: Long, mId: Long, sec: Int ->
                    scheduleAutoDelete(token, cId, mId, sec)
                  }

                  // Anti-edit guard: detect links, content locks, or spam added via message edits
                  if (editedMessage != null) {
                    val editedUser = editedMessage.from
                    val editedName =
                      listOfNotNull(editedUser?.firstName, editedUser?.lastName)
                        .joinToString(" ")
                        .ifBlank { editedMessage.chat.title ?: "Usuario" }
                    val editedChatLabel = "Chat ${editedMessage.chat.id} · $editedName"
                    if (editedMessage.hasAnyAttachment) {
                      groupAdminExecutor.recordRecentEvidence(botId, editedMessage)
                    }
                    groupAdminExecutor.recordRecentText(botId, editedMessage)
                    if (groupAdminExecutor.tryHandleGlobalBan(latestBot, token, editedMessage, editedChatLabel)) {
                      continue
                    }
                    if (!editedMessage.text.isNullOrBlank() ||
                      !editedMessage.caption.isNullOrBlank() ||
                      !editedMessage.entities.isNullOrEmpty() ||
                      !editedMessage.captionEntities.isNullOrEmpty()
                    ) {
                      if (groupAdminExecutor.tryHandleAntiLink(latestBot, token, editedMessage, editedChatLabel, onDelete, isEdited = true)) {
                        continue
                      }
                    }
                    if (groupAdminExecutor.tryHandleContentFilter(latestBot, token, editedMessage, editedChatLabel, onDelete, isEdited = true)) {
                      continue
                    }
                    continue
                  }

                  // Handle newly joined members: optional service message cleanup + captcha or /bienvenida
                  val newMembers = message?.newChatMembers
                  if (message != null && !newMembers.isNullOrEmpty()) {
                    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
                    if (latestBot.cleanServiceMessages && isGroup) {
                      repository.deleteMessage(token, message.chat.id, message.messageId)
                    }
                    val remainingMembers = mutableListOf<com.example.data.remote.TgUser>()
                    // Unauthorized bot blocker: kick bots added by non-admins when enabled
                    val addedBots = newMembers.filter { it.isBot }
                    if (latestBot.blockUnauthorizedBots && isGroup && addedBots.isNotEmpty()) {
                      val selfUsername = latestBot.username.removePrefix("@")
                      val adder = message.from
                      val adderIsAdmin =
                        adder != null && repository.isChatAdmin(token, message.chat.id, adder.id)
                      if (!adderIsAdmin) {
                        for (addedBot in addedBots) {
                          if (selfUsername.isNotBlank() && addedBot.username.equals(selfUsername, ignoreCase = true)) {
                            continue
                          }
                          val kickRes = repository.banChatMember(token, message.chat.id, addedBot.id)
                          val botLabel = addedBot.username?.let { "@$it" } ?: addedBot.firstName.ifBlank { "Bot" }
                          repository.log(
                            botId,
                            if (kickRes.isSuccess) LogDirection.OUTGOING else LogDirection.ERROR,
                            if (kickRes.isSuccess) "Bot no autorizado expulsado" else "Error al expulsar bot",
                            "$botLabel añadido por ${adder?.firstName ?: "miembro"}.",
                            "Chat ${message.chat.id}",
                          )
                          repository.sendModLog(
                            bot = latestBot,
                            token = token,
                            icon = "🤖",
                            title = if (kickRes.isSuccess) "BOT NO AUTORIZADO · EXPULSADO" else "BOT NO AUTORIZADO · FALLO",
                            detailHtml =
                              ModLogFormatter.buildDetail(
                                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                                targetUserHtml = ModLogFormatter.formatUser(addedBot),
                                moderatorHtml = adder?.let { "Añadido por ${ModLogFormatter.formatUser(it)}" } ?: "Añadido por miembro",
                                reason = "Solo los administradores pueden añadir bots",
                                action = if (kickRes.isSuccess) "Bot expulsado y bloqueado" else "No se pudo expulsar",
                                result = kickRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                                botUsername = latestBot.username,
                                hashtags = listOf("antibots", "sancion", "seguridad"),
                              ),
                          )
                        }
                      }
                    }
                    if (isGroup && newMembers.any { !it.isBot }) {
                      for (member in newMembers.filter { !it.isBot }) {
                        val gban = repository.getGlobalBan(member.id)
                        if (gban != null) {
                          val memberName = member.firstName.ifBlank { "Usuario" }
                          val banRes = repository.banChatMember(token, message.chat.id, member.id)
                          repository.log(
                            botId,
                            if (banRes.isSuccess) LogDirection.OUTGOING else LogDirection.ERROR,
                            if (banRes.isSuccess) "GBan auto-aplicado (ingreso)" else "GBan: error al bloquear",
                            "$memberName (${member.id}) — ${gban.reason}",
                            "Chat ${message.chat.id} · $memberName",
                          )
                          val recentHistory = groupAdminExecutor.consumeRecentTexts(botId, message.chat.id, member.id)
                          val logMsgId =
                            repository.sendModLog(
                              bot = latestBot,
                              token = token,
                              icon = "🌐",
                              title = if (banRes.isSuccess) "GBAN AUTO-APLICADO" else "GBAN · FALLO AL BLOQUEAR",
                              detailHtml =
                                ModLogFormatter.buildDetail(
                                  chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                                  targetUserHtml = ModLogFormatter.formatUser(member),
                                  moderatorHtml = "Lista negra global (${gban.bannedBy.ifBlank { "Admin" }})",
                                  reason = gban.reason,
                                  action = if (banRes.isSuccess) "Bloqueado automáticamente al ingresar" else "No se pudo bloquear",
                                  result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                                  recentTexts = recentHistory,
                                  botUsername = latestBot.username,
                                  hashtags = listOf("gban", "sancion", "ingreso"),
                                ),
                              buttons =
                                groupAdminExecutor.buildSanctionLogButtons(
                                  chatId = message.chat.id,
                                  userId = member.id,
                                  includeUnban = banRes.isSuccess,
                                  includeResetWarns = false,
                                ),
                            )
                          groupAdminExecutor.sendEvidenceToLog(
                            bot = latestBot,
                            token = token,
                            chatId = message.chat.id,
                            userId = member.id,
                            userLabelHtml = ModLogFormatter.formatUser(member),
                            replyToLogMessageId = logMsgId,
                            primaryMessage = null,
                            includeRecentHistory = true,
                          )
                        } else {
                          remainingMembers.add(member)
                        }
                      }
                    } else {
                      remainingMembers.addAll(newMembers.filter { !it.isBot })
                    }
                    val humanMembers = remainingMembers
                    if (latestBot.raidModeEnabled && isGroup && humanMembers.isNotEmpty()) {
                      for (member in humanMembers) {
                        val memberName = member.firstName.ifBlank { "Usuario" }
                        val banRes = repository.banChatMember(token, message.chat.id, member.id)
                        if (banRes.isSuccess) {
                          repository.unbanChatMember(token, message.chat.id, member.id)
                          repository.log(
                            botId,
                            LogDirection.OUTGOING,
                            "Anti-raid: Expulsión",
                            "$memberName expulsado por modo anti-raid.",
                            "Chat ${message.chat.id} · $memberName",
                          )
                        } else {
                          repository.log(
                            botId,
                            LogDirection.ERROR,
                            "Anti-raid: Error al expulsar",
                            banRes.exceptionOrNull()?.message ?: "Verifica permisos de administrador.",
                            "Chat ${message.chat.id} · $memberName",
                          )
                        }
                        val recentHistory = groupAdminExecutor.consumeRecentTexts(botId, message.chat.id, member.id)
                        val logMsgId =
                          repository.sendModLog(
                            bot = latestBot,
                            token = token,
                            icon = "🚨",
                            title = if (banRes.isSuccess) "ANTI-RAID · EXPULSIÓN" else "ANTI-RAID · FALLO AL EXPULSAR",
                            detailHtml =
                              ModLogFormatter.buildDetail(
                                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                                targetUserHtml = ModLogFormatter.formatUser(member),
                                moderatorHtml = "Sistema automático (anti-raid)",
                                reason = "Ingreso durante modo anti-raid activo",
                                action = if (banRes.isSuccess) "Miembro expulsado automáticamente" else "No se pudo expulsar",
                                result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                                recentTexts = recentHistory,
                                botUsername = latestBot.username,
                                hashtags = if (banRes.isSuccess) listOf("antiraid", "kick", "sancion") else listOf("antiraid", "error"),
                              ),
                            buttons =
                              groupAdminExecutor.buildSanctionLogButtons(
                                chatId = message.chat.id,
                                userId = member.id,
                                includeUnban = banRes.isSuccess,
                                includeResetWarns = false,
                              ),
                          )
                        groupAdminExecutor.sendEvidenceToLog(
                          bot = latestBot,
                          token = token,
                          chatId = message.chat.id,
                          userId = member.id,
                          userLabelHtml = ModLogFormatter.formatUser(member),
                          replyToLogMessageId = logMsgId,
                          primaryMessage = null,
                          includeRecentHistory = true,
                        )
                      }
                    } else if (latestBot.captchaEnabled && isGroup && humanMembers.isNotEmpty()) {
                      for (member in humanMembers) {
                        val memberName = member.firstName.ifBlank { "nuevo miembro" }
                        val chatLabel = "Chat ${message.chat.id} · $memberName"
                        val promptMsgId =
                          groupAdminExecutor.sendCaptchaPrompt(
                            bot = latestBot,
                            token = token,
                            chatId = message.chat.id,
                            userId = member.id,
                            memberName = memberName,
                            groupTitle = message.chat.title ?: "este grupo",
                            chatLabel = chatLabel,
                          )
                        val timeoutSec = latestBot.captchaTimeoutSec
                        if (timeoutSec > 0) {
                          val pendingKey = "$botId:${message.chat.id}:${member.id}"
                          captchaTimeouts.remove(pendingKey)?.cancel()
                          val timeoutJob =
                            scope.launch {
                              delay(timeoutSec * 1000L)
                              val removedJob = captchaTimeouts.remove(pendingKey)
                              if (removedJob == null) return@launch
                              if (promptMsgId != null) {
                                repository.deleteMessage(token, message.chat.id, promptMsgId)
                              }
                              val banRes = repository.banChatMember(token, message.chat.id, member.id)
                              if (banRes.isSuccess) {
                                repository.unbanChatMember(token, message.chat.id, member.id)
                              }
                              repository.log(
                                botId,
                                if (banRes.isSuccess) LogDirection.OUTGOING else LogDirection.ERROR,
                                if (banRes.isSuccess) "Captcha expirado: Expulsión" else "Captcha expirado: Error",
                                "$memberName no completó la verificación en ${DurationParser.formatSeconds(timeoutSec.toLong())}.",
                                chatLabel,
                              )
                              val currentBot = repository.getBot(botId) ?: latestBot
                              repository.sendModLog(
                                bot = currentBot,
                                token = token,
                                icon = "⏳",
                                title = if (banRes.isSuccess) "CAPTCHA EXPIRADO · EXPULSIÓN" else "CAPTCHA EXPIRADO · FALLO",
                                detailHtml =
                                  ModLogFormatter.buildDetail(
                                    chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                                    targetUserHtml = ModLogFormatter.formatUser(member),
                                    moderatorHtml = "Sistema automático (captcha)",
                                    reason = "No pulsó Verificarme en ${DurationParser.formatSeconds(timeoutSec.toLong())}",
                                    action = if (banRes.isSuccess) "Miembro expulsado automáticamente" else "No se pudo expulsar",
                                    result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                                    botUsername = currentBot.username,
                                    hashtags = listOf("captcha", "kick", "sancion"),
                                  ),
                                buttons =
                                  groupAdminExecutor.buildSanctionLogButtons(
                                    chatId = message.chat.id,
                                    userId = member.id,
                                    includeUnban = banRes.isSuccess,
                                    includeResetWarns = false,
                                  ),
                              )
                            }
                          captchaTimeouts[pendingKey] = timeoutJob
                        }
                      }
                    } else if (humanMembers.isNotEmpty()) {
                      val commands = repository.getEnabledCommands(botId)
                      val welcomeCmd = commands.firstOrNull { it.command.equals("bienvenida", ignoreCase = true) }
                      if (welcomeCmd != null) {
                        for (member in humanMembers) {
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
                  }

                  // Handle departing members: optional service message cleanup + /despedida
                  val leftMember = message?.leftChatMember
                  if (message != null && leftMember != null) {
                    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
                    if (latestBot.cleanServiceMessages && isGroup) {
                      repository.deleteMessage(token, message.chat.id, message.messageId)
                    }
                    if (!leftMember.isBot) {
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
                  }

                  // Compute chat label once for moderation guards
                  val messageChatLabel =
                    if (message != null) {
                      val user = message.from
                      val displayName =
                        listOfNotNull(user?.firstName, user?.lastName)
                          .joinToString(" ")
                          .ifBlank { message.chat.title ?: "Usuario" }
                      "Chat ${message.chat.id} · $displayName"
                    } else {
                      ""
                    }

                  // Track recent attachments & text snippets for expulsion evidence
                  if (message != null && message.hasAnyAttachment) {
                    groupAdminExecutor.recordRecentEvidence(botId, message)
                  }
                  if (message != null && message.newChatMembers.isNullOrEmpty() && message.leftChatMember == null) {
                    groupAdminExecutor.recordRecentText(botId, message)
                    if (groupAdminExecutor.tryHandleGlobalBan(latestBot, token, message, messageChatLabel)) {
                      continue
                    }
                  }

                  // Auto-delete disallowed links sent by non-admin members (text or captions) + persistent warn
                  if (message != null &&
                    (!message.text.isNullOrBlank() ||
                      !message.caption.isNullOrBlank() ||
                      !message.entities.isNullOrEmpty() ||
                      !message.captionEntities.isNullOrEmpty())
                  ) {
                    if (groupAdminExecutor.tryHandleAntiLink(latestBot, token, message, messageChatLabel, onDelete)) {
                      continue
                    }
                  }

                  // Content locks (forwards, stickers, GIFs, audio/voice) & banned words
                  if (message != null && message.newChatMembers.isNullOrEmpty() && message.leftChatMember == null) {
                    if (groupAdminExecutor.tryHandleContentFilter(latestBot, token, message, messageChatLabel, onDelete)) {
                      continue
                    }
                  }

                  // Anti-flood guard for rapid consecutive messages in groups
                  if (message != null && message.newChatMembers.isNullOrEmpty() && message.leftChatMember == null) {
                    if (groupAdminExecutor.tryHandleAntiFlood(latestBot, token, message, messageChatLabel, onDelete)) {
                      continue
                    }
                    if (groupAdminExecutor.tryHandleDuplicates(latestBot, token, message, messageChatLabel, onDelete)) {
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

                    repository.log(
                      botId,
                      LogDirection.INCOMING,
                      "Mensaje recibido",
                      message.text,
                      messageChatLabel,
                    )

                    // Execute real Telegram group-admin moderation actions when applicable
                    val handledModeration =
                      groupAdminExecutor.tryExecute(
                        bot = latestBot,
                        token = token,
                        message = message,
                        chatLabel = messageChatLabel,
                        onScheduleDelete = onDelete,
                      )
                    if (handledModeration) {
                      continue
                    }

                    // Resolve #nota quick replies saved via /save
                    if (groupAdminExecutor.tryHandleQuickNote(latestBot, token, message, messageChatLabel)) {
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
                      val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
                      if (latestBot.adminOnlyMode && isGroup) {
                        val senderId = user?.id
                        if (senderId == null || !repository.isChatAdminCached(token, message.chat.id, senderId)) {
                          continue
                        }
                      }
                      val sendRes = repository.sendReply(token, message.chat.id, match)
                      sendRes.fold(
                        onSuccess = {
                          repository.recordMatchUsage(botId, match)
                          repository.log(
                            botId,
                            LogDirection.OUTGOING,
                            match.sourceLabel,
                            match.text,
                            messageChatLabel,
                          )
                        },
                        onFailure = { err ->
                          repository.log(
                            botId,
                            LogDirection.ERROR,
                            "No se pudo responder",
                            err.message ?: "Error al enviar mensaje.",
                            messageChatLabel,
                          )
                        },
                      )
                    }
                  } else if (callback != null) {
                    val dataText = callback.data.orEmpty()
                    val chatId = callback.message?.chat?.id
                    val messageId = callback.message?.messageId

                    // Quick action buttons inside the private log channel card
                    if (dataText.startsWith(GroupAdminActionExecutor.LOG_UNBAN_PREFIX) ||
                      dataText.startsWith(GroupAdminActionExecutor.LOG_RESET_WARNS_PREFIX)
                    ) {
                      val isUnban = dataText.startsWith(GroupAdminActionExecutor.LOG_UNBAN_PREFIX)
                      val prefix =
                        if (isUnban) GroupAdminActionExecutor.LOG_UNBAN_PREFIX
                        else GroupAdminActionExecutor.LOG_RESET_WARNS_PREFIX
                      val payload = dataText.removePrefix(prefix)
                      val targetChatId = payload.substringBefore(':').toLongOrNull()
                      val targetUserId = payload.substringAfter(':').toLongOrNull()
                      if (targetChatId == null || targetUserId == null) {
                        repository.answerCallback(token, callback.id, "Datos de acción inválidos.")
                        continue
                      }
                      val configuredLogChatId = latestBot.logChannelId.trim().toLongOrNull()
                      val fromLogChannel = chatId != null && configuredLogChatId != null && chatId == configuredLogChatId
                      val allowed =
                        fromLogChannel || repository.isChatAdmin(token, targetChatId, callback.from.id)
                      if (!allowed) {
                        repository.answerCallback(token, callback.id, "Solo administradores pueden usar este botón.")
                        continue
                      }
                      if (isUnban) {
                        val unbanRes = repository.unbanChatMember(token, targetChatId, targetUserId)
                        unbanRes.fold(
                          onSuccess = {
                            repository.answerCallback(token, callback.id, "Usuario $targetUserId desbaneado.")
                            repository.log(
                              botId,
                              LogDirection.OUTGOING,
                              "Botón Log → Desbanear",
                              "Usuario $targetUserId desbaneado en chat $targetChatId por ${callback.from.firstName}.",
                              "Chat $targetChatId",
                            )
                          },
                          onFailure = { err ->
                            repository.answerCallback(
                              token,
                              callback.id,
                              "No se pudo desbanear: ${err.message?.take(80) ?: "sin permisos"}",
                            )
                          },
                        )
                      } else {
                        repository.resetWarn(botId, targetChatId, targetUserId)
                        repository.answerCallback(token, callback.id, "Advertencias reiniciadas para $targetUserId.")
                        repository.log(
                          botId,
                          LogDirection.SYSTEM,
                          "Botón Log → Reiniciar warns",
                          "Warns reiniciados para $targetUserId en chat $targetChatId por ${callback.from.firstName}.",
                          "Chat $targetChatId",
                        )
                      }
                      continue
                    }

                    // Handle interactive giveaway participation
                    if (dataText.startsWith(BotRepository.JOIN_GIVEAWAY_PREFIX)) {
                      val giveawayId = dataText.removePrefix(BotRepository.JOIN_GIVEAWAY_PREFIX).toLongOrNull()
                      if (giveawayId != null) {
                        val label =
                          callback.from.username?.let { "@$it" }
                            ?: callback.from.firstName.ifBlank { "Usuario" }
                        val result = repository.joinGiveaway(giveawayId, callback.from.id, label)
                        if (result == null) {
                          repository.answerCallback(token, callback.id, "Este sorteo ya no está disponible.")
                        } else {
                          val (added, total) = result
                          repository.answerCallback(
                            token,
                            callback.id,
                            if (added) "¡Participando! Total: $total" else "Ya estás inscrito/a en el sorteo.",
                          )
                          if (added && chatId != null && messageId != null) {
                            val giveaway = repository.getGiveawayById(giveawayId)
                            if (giveaway != null && giveaway.isActive) {
                              val safePrize = giveaway.prize.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                              val updatedMatch =
                                ReplyMatch(
                                  text =
                                    "🎉 <b>¡Sorteo Activo!</b>\n━━━━━━━━━━━━━━━━━━\n" +
                                      "<blockquote><b>Premio:</b> $safePrize\n<b>Participantes:</b> <code>$total</code></blockquote>\n" +
                                      "<i>Pulsa el botón para entrar en el sorteo.</i>",
                                  parseMode = ParseMode.HTML,
                                  buttons =
                                    listOf(
                                      com.example.data.local.InlineButton(
                                        text = "🎉 Participar ($total)",
                                        callbackData = "${BotRepository.JOIN_GIVEAWAY_PREFIX}$giveawayId",
                                      )
                                    ),
                                  source = MatchSource.Fallback,
                                  sourceLabel = "Sorteo actualizado",
                                )
                              repository.editReply(token, chatId, messageId, updatedMatch)
                            }
                          }
                        }
                      }
                      continue
                    }

                    // Handle captcha verification tap (restricted strictly to the joining user)
                    if (dataText.startsWith(GroupAdminActionExecutor.CAPTCHA_VERIFY_PREFIX)) {
                      val targetUserId =
                        dataText.removePrefix(GroupAdminActionExecutor.CAPTCHA_VERIFY_PREFIX).toLongOrNull()
                      if (targetUserId == null || callback.from.id != targetUserId) {
                        repository.answerCallback(token, callback.id, "Este botón es solo para el nuevo miembro.")
                        continue
                      }
                      if (chatId != null) {
                        captchaTimeouts.remove("$botId:$chatId:$targetUserId")?.cancel()
                        repository.setChatMemberMuted(token, chatId, targetUserId, muted = false, untilEpochSeconds = null)
                        repository.answerCallback(token, callback.id, "¡Verificado!")
                        val verifiedName = callback.from.firstName.ifBlank { "Usuario" }
                          .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        val verifiedMatch =
                          ReplyMatch(
                            text = "✅ ¡<b>$verifiedName</b> verificado/a! Ya puedes escribir en el grupo.",
                            parseMode = ParseMode.HTML,
                            buttons = listOf(GroupAdminPack.CLOSE_BUTTON),
                            source = MatchSource.Fallback,
                            sourceLabel = "Captcha completado",
                          )
                        if (messageId != null) {
                          repository.editReply(token, chatId, messageId, verifiedMatch)
                          if (latestBot.autoDeleteWarningSec > 0) {
                            scheduleAutoDelete(token, chatId, messageId, latestBot.autoDeleteWarningSec)
                          }
                        }
                        repository.log(
                          botId,
                          LogDirection.SYSTEM,
                          "Captcha verificado",
                          "${callback.from.firstName} completó la verificación.",
                          "Chat $chatId",
                        )
                        val chatObj = callback.message?.chat
                        repository.sendModLog(
                          bot = latestBot,
                          token = token,
                          icon = "✅",
                          title = "CAPTCHA VERIFICADO",
                          detailHtml =
                            ModLogFormatter.buildDetail(
                              chatLabelHtml = chatObj?.let { ModLogFormatter.formatChat(it) } ?: ModLogFormatter.formatChatById(chatId),
                              targetUserHtml = ModLogFormatter.formatUser(callback.from),
                              moderatorHtml = "Verificación captcha",
                              action = "Usuario habilitado para escribir",
                              result = "OK",
                              botUsername = latestBot.username,
                              hashtags = listOf("captcha", "verificacion"),
                            ),
                        )
                      }
                      continue
                    }

                    val callbackChatType = callback.message?.chat?.type
                    val callbackIsGroup = callbackChatType == "group" || callbackChatType == "supergroup"
                    if (latestBot.adminOnlyMode && callbackIsGroup && chatId != null) {
                      if (!repository.isChatAdminCached(token, chatId, callback.from.id)) {
                        repository.answerCallback(token, callback.id, "Solo los administradores pueden usar esto.")
                        continue
                      }
                    }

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
          schedulerJob.cancel()
          updateActiveIds { it - botId }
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
    val prefix = "$botId:"
    captchaTimeouts.keys.filter { it.startsWith(prefix) }.forEach { key ->
      captchaTimeouts.remove(key)?.cancel()
    }
    updateActiveIds { it - botId }
    if (!logOnStop) return
    scope.launch {
      repository.setBotRunning(botId, false)
      repository.log(botId, LogDirection.SYSTEM, "Bot detenido", "Se pausó la escucha de mensajes.")
      onStatusMessage("Bot detenido.")
    }
  }

  fun stopAll() {
    val idsToStop = jobs.keys.toList()
    jobs.values.forEach { it.cancel() }
    jobs.clear()
    captchaTimeouts.values.forEach { it.cancel() }
    captchaTimeouts.clear()
    updateActiveIds { emptySet() }
    if (idsToStop.isNotEmpty()) {
      scope.launch {
        idsToStop.forEach { id ->
          repository.setBotRunning(id, false)
          repository.log(id, LogDirection.SYSTEM, "Bot detenido", "Detenido desde la notificación.")
        }
      }
    }
  }
}
