package com.example.domain

import com.example.data.local.BotEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButton
import com.example.data.local.LogDirection
import com.example.data.local.ParseMode
import com.example.data.local.WarnAction
import com.example.data.remote.TgMessage
import com.example.data.repository.BotRepository
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles real Telegram group-administration commands and automatic moderation guards:
 * - Anti-link detection with domain whitelist
 * - Anti-flood sliding window detection
 * - Persistent Room-backed warns with configurable limit and punishment (kick / mute / ban)
 * - New-member captcha verification prompt
 */
class GroupAdminActionExecutor(private val repository: BotRepository) {
  private val floodWindows = ConcurrentHashMap<String, ArrayDeque<Long>>()
  private val recentDuplicates = ConcurrentHashMap<String, ArrayDeque<Pair<Long, String>>>()
  private val recentEvidence = ConcurrentHashMap<String, ArrayDeque<ModLogFormatter.LogEvidence>>()
  private val recentTexts = ConcurrentHashMap<String, ArrayDeque<Pair<Long, String>>>()
  private val loggedEvidenceIds = ConcurrentHashMap<String, Long>()

  private suspend fun isExempt(
    bot: BotEntity,
    token: String,
    chatId: Long,
    userId: Long,
  ): Boolean {
    if (userId in ContentFilter.parseUserIds(bot.trustedUserIds)) return true
    return repository.isChatAdmin(token, chatId, userId)
  }

  /**
   * Stores up to 5 recent text snippets per member in memory so expulsions include context.
   */
  fun recordRecentText(botId: Long, message: TgMessage) {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return
    val sender = message.from ?: return
    if (sender.isBot) return
    val snippet = ModLogFormatter.extractSnippet(message, maxLength = 180) ?: return
    val key = "${botId}:${message.chat.id}:${sender.id}"
    if (recentTexts.size > MAX_TRACKED_USERS && !recentTexts.containsKey(key)) {
      val oldestKey = recentTexts.keys.firstOrNull()
      if (oldestKey != null) recentTexts.remove(oldestKey)
    }
    val deque = recentTexts.getOrPut(key) { ArrayDeque() }
    val now = System.currentTimeMillis()
    synchronized(deque) {
      deque.addLast(now to snippet)
      while (deque.size > MAX_EVIDENCE_PER_USER) {
        deque.removeFirst()
      }
    }
  }

  fun consumeRecentTexts(botId: Long, chatId: Long, userId: Long): List<String> {
    val key = "$botId:$chatId:$userId"
    val deque = recentTexts.remove(key) ?: return emptyList()
    val cutoff = System.currentTimeMillis() - EVIDENCE_TTL_MS
    return synchronized(deque) {
      deque.filter { it.first >= cutoff }.map { it.second }
    }
  }

  /**
   * Auto-enforces global bans when a globally banned user posts in any group managed by any bot.
   */
  suspend fun tryHandleGlobalBan(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
  ): Boolean {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false
    val sender = message.from ?: return false
    if (sender.isBot) return false
    val gban = repository.getGlobalBan(sender.id) ?: return false

    val chatId = message.chat.id
    if (repository.isChatAdmin(token, chatId, sender.id)) return false

    repository.deleteMessage(token, chatId, message.messageId)
    val banRes = repository.banChatMember(token, chatId, sender.id)
    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel = escapeHtml(formatUserLabel(sender.username, sender.firstName))
    val safeReason = escapeHtml(gban.reason.ifBlank { "Ban global" })
    if (banRes.isSuccess) {
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = "🌐 <b>Ban Global aplicado</b>\n<b>$userLabel</b> fue bloqueado automáticamente en <b>$groupTitle</b>.\nMotivo: $safeReason",
        chatLabel = chatLabel,
        logTitle = "GBan auto-aplicado",
        includeCloseButton = true,
      )
    }
    val history = consumeRecentTexts(bot.id, chatId, sender.id)
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🌐",
        title = if (banRes.isSuccess) "GBAN AUTO-APLICADO" else "GBAN · FALLO AL BLOQUEAR",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = ModLogFormatter.formatUser(sender),
            moderatorHtml = "Lista negra global (${gban.bannedBy.ifBlank { "Admin" }})",
            reason = gban.reason,
            action = if (banRes.isSuccess) "Mensaje eliminado y usuario bloqueado" else "No se pudo bloquear",
            result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
            messageId = message.messageId,
            messageSnippet = ModLogFormatter.extractSnippet(message),
            recentTexts = history,
            contentType = ModLogFormatter.describeMedia(message),
            botUsername = bot.username,
            hashtags = listOf("gban", "sancion", "seguridad"),
          ),
        buttons = buildSanctionLogButtons(chatId, sender.id, includeUnban = banRes.isSuccess, includeResetWarns = false),
      )
    sendEvidenceToLog(
      bot = bot,
      token = token,
      chatId = chatId,
      userId = sender.id,
      userLabelHtml = ModLogFormatter.formatUser(sender),
      replyToLogMessageId = logMsgId,
      primaryMessage = message,
      includeRecentHistory = true,
    )
    return true
  }

  /**
   * Stores metadata (file_id only) for up to 5 recent attachments sent by a group member
   * so if they are later expelled/banned, their stickers/files/photos/videos can be forwarded to the log.
   */
  fun recordRecentEvidence(botId: Long, message: TgMessage) {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return
    val sender = message.from ?: return
    if (sender.isBot) return
    val evidence = ModLogFormatter.extractEvidence(message) ?: return

    val key = "${botId}:${message.chat.id}:${sender.id}"
    if (recentEvidence.size > MAX_TRACKED_USERS && !recentEvidence.containsKey(key)) {
      val oldestKey = recentEvidence.keys.firstOrNull()
      if (oldestKey != null) recentEvidence.remove(oldestKey)
    }
    val deque = recentEvidence.getOrPut(key) { ArrayDeque() }
    synchronized(deque) {
      if (deque.none { it.messageId == evidence.messageId }) {
        deque.addLast(evidence)
        while (deque.size > MAX_EVIDENCE_PER_USER) {
          deque.removeFirst()
        }
      }
    }
  }

  private fun markEvidenceLogged(botId: Long, chatId: Long, messageId: Long) {
    val key = "$botId:$chatId:$messageId"
    if (loggedEvidenceIds.size > MAX_LOGGED_IDS) {
      val cutoff = System.currentTimeMillis() - EVIDENCE_TTL_MS
      loggedEvidenceIds.entries.removeIf { it.value < cutoff }
    }
    loggedEvidenceIds[key] = System.currentTimeMillis()
  }

  private fun wasEvidenceLogged(botId: Long, chatId: Long, messageId: Long): Boolean =
    loggedEvidenceIds.containsKey("$botId:$chatId:$messageId")

  /**
   * Sends the offending message's attachment (if any) and, when [includeRecentHistory] is true
   * (on expulsion/ban/kick), also sends any other recent unlogged files/stickers/photos/videos
   * from that user to the log channel, threaded under [replyToLogMessageId].
   */
  suspend fun sendEvidenceToLog(
    bot: BotEntity,
    token: String,
    chatId: Long,
    userId: Long,
    userLabelHtml: String,
    replyToLogMessageId: Long?,
    primaryMessage: TgMessage? = null,
    includeRecentHistory: Boolean = false,
  ) {
    if (bot.logChannelId.trim().toLongOrNull() == null) return
    val toSend = LinkedHashMap<Long, ModLogFormatter.LogEvidence>()
    if (primaryMessage != null) {
      ModLogFormatter.extractEvidence(primaryMessage)?.let { ev ->
        toSend[ev.messageId] = ev
      }
    }
    if (includeRecentHistory) {
      val key = "${bot.id}:$chatId:$userId"
      val deque = recentEvidence.remove(key)
      if (deque != null) {
        val cutoff = System.currentTimeMillis() - EVIDENCE_TTL_MS
        val recentList = synchronized(deque) { deque.toList() }
        for (ev in recentList) {
          if (ev.recordedAt >= cutoff && !wasEvidenceLogged(bot.id, chatId, ev.messageId)) {
            toSend.putIfAbsent(ev.messageId, ev)
          }
        }
      }
    }
    if (toSend.isEmpty()) return

    val total = toSend.size
    toSend.values.take(MAX_EVIDENCE_PER_USER).forEachIndexed { idx, ev ->
      val prefix =
        if (includeRecentHistory && total > 1) "📎 <b>Evidencia ${idx + 1}/$total</b> · ${ev.kind.label}"
        else "📎 <b>Evidencia</b> · ${ev.kind.label}"
      val labelHtml = "$prefix\n<b>Usuario:</b> $userLabelHtml"
      repository.sendEvidenceToLog(
        bot = bot,
        token = token,
        evidence = ev,
        labelHtml = labelHtml,
        replyToLogMessageId = replyToLogMessageId,
      )
      markEvidenceLogged(bot.id, chatId, ev.messageId)
    }
  }

  private val moderationCommands =
    setOf(
      "ban", "tempban", "unban", "kick", "mute", "unmute", "warn", "warns", "resetwarns",
      "gban", "ungban", "pin", "unpin", "del", "purge", "info", "report", "lock", "unlock",
      "raid", "save", "delnote", "notes", "miembros", "admins",
    )

  /**
   * Automatically detects disallowed links in group/supergroup messages (text or media captions),
   * skips group admins/bots, deletes the offending message, increments persistent warn count,
   * and applies the configured threshold action (kick / mute / ban).
   */
  suspend fun tryHandleAntiLink(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
    isEdited: Boolean = false,
  ): Boolean {
    if (!bot.antiLinkEnabled) return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    val blockedLinks = LinkDetector.findDisallowedLinks(message, bot.allowedDomains)
    if (blockedLinks.isEmpty()) return false

    val chatId = message.chat.id
    if (isExempt(bot, token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel = escapeHtml(formatUserLabel(sender.username, sender.firstName))
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje${if (isEdited) " editado" else ""} con enlace eliminado automáticamente.</i>"
      else "⚠️ <i>No pude borrar el mensaje (verifica que el bot tenga permiso de eliminar mensajes).</i>"

    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val reasonText = if (isEdited) "Enlace añadido al editar mensaje" else "Envío de enlace"
    val count = repository.incrementWarn(bot.id, chatId, sender.id, reasonText, rawLabel)
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val progressiveMuted =
      if (count < warnLimit && bot.progressivePunishment && count == warnLimit - 1) {
        val until = (System.currentTimeMillis() / 1000L) + PROGRESSIVE_MUTE_SECONDS
        repository.setChatMemberMuted(token, chatId, sender.id, muted = true, untilEpochSeconds = until).isSuccess
      } else {
        false
      }
    val noticeText =
      if (count >= warnLimit) {
        "🚫 <b>Enlace Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
      } else {
        val progNote = if (progressiveMuted) "\n🔇 <i>Silenciado 10 min por castigo progresivo.</i>" else ""
        "🚫 <b>${if (isEdited) "Enlace Editado Bloqueado" else "Enlace No Permitido"}</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> $reasonText</blockquote>$progNote\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Anti-link: ${action.label} ($warnLimit/$warnLimit)"
          else "Anti-link: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    val baseActionDesc = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit)
    val actionDesc = if (progressiveMuted) "$baseActionDesc · Mute 10 min (progresivo)" else baseActionDesc
    val resultDesc = buildGuardLogResult(deleteRes, actionResult)
    val isExpulsion = count >= warnLimit && (action == WarnAction.KICK || action == WarnAction.BAN)
    val history = if (isExpulsion) consumeRecentTexts(bot.id, chatId, sender.id) else emptyList()
    val tags =
      buildList {
        add("antilink")
        if (isEdited) add("editado")
        if (count >= warnLimit) {
          add("sancion")
          add(action.name)
        } else {
          add("warn")
        }
      }
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🚫",
        title =
          when {
            count >= warnLimit -> "ANTI-LINK${if (isEdited) " (EDITADO)" else ""} · ${action.label.uppercase(Locale.ROOT)}"
            else -> "ANTI-LINK${if (isEdited) " (EDITADO)" else ""} · WARN $count/$warnLimit"
          },
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = ModLogFormatter.formatUser(sender),
            moderatorHtml = "Sistema automático",
            reason = reasonText,
            warnProgress = "$count/$warnLimit",
            action = actionDesc,
            result = resultDesc,
            contentType = ModLogFormatter.describeMedia(message),
            detectedLinks = blockedLinks,
            messageId = message.messageId,
            messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
            messageSnippet = ModLogFormatter.extractSnippet(message),
            recentTexts = history,
            botUsername = bot.username,
            hashtags = tags,
          ),
        buttons =
          buildSanctionLogButtons(
            chatId = chatId,
            userId = sender.id,
            includeUnban = isExpulsion,
            includeResetWarns = count < warnLimit,
          ),
      )
    sendEvidenceToLog(
      bot = bot,
      token = token,
      chatId = chatId,
      userId = sender.id,
      userLabelHtml = ModLogFormatter.formatUser(sender),
      replyToLogMessageId = logMsgId,
      primaryMessage = message,
      includeRecentHistory = isExpulsion,
    )
    return true
  }

  /**
   * Blocks forwarded messages, stickers, GIFs, voice/audio, and banned words when enabled on [bot].
   * Deletes the offending message, increments persistent warn, and applies the threshold action.
   */
  suspend fun tryHandleContentFilter(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
    isEdited: Boolean = false,
  ): Boolean {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    val baseReason = ContentFilter.detectBlockedContent(message, bot) ?: return false
    val reason = if (isEdited) "$baseReason (al editar)" else baseReason
    val chatId = message.chat.id
    if (isExempt(bot, token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val userLabel = escapeHtml(rawLabel)
    val safeReason = escapeHtml(reason)
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje${if (isEdited) " editado" else ""} eliminado automáticamente.</i>"
      else "⚠️ <i>No pude borrar el mensaje (revisa permisos de eliminar mensajes).</i>"

    val count = repository.incrementWarn(bot.id, chatId, sender.id, reason, rawLabel)
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val progressiveMuted =
      if (count < warnLimit && bot.progressivePunishment && count == warnLimit - 1) {
        val until = (System.currentTimeMillis() / 1000L) + PROGRESSIVE_MUTE_SECONDS
        repository.setChatMemberMuted(token, chatId, sender.id, muted = true, untilEpochSeconds = until).isSuccess
      } else {
        false
      }
    val noticeText =
      if (count >= warnLimit) {
        "🛡 <b>Contenido Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
      } else {
        val progNote = if (progressiveMuted) "\n🔇 <i>Silenciado 10 min por castigo progresivo.</i>" else ""
        "🛡 <b>Contenido No Permitido</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> $safeReason</blockquote>$progNote\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Filtro contenido: ${action.label} ($warnLimit/$warnLimit)"
          else "Filtro contenido: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    val isExpulsion = count >= warnLimit && (action == WarnAction.KICK || action == WarnAction.BAN)
    val history = if (isExpulsion) consumeRecentTexts(bot.id, chatId, sender.id) else emptyList()
    val baseActionDesc = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit)
    val actionDesc = if (progressiveMuted) "$baseActionDesc · Mute 10 min (progresivo)" else baseActionDesc
    val tags =
      buildList {
        add("filtro")
        if (isEdited) add("editado")
        if (count >= warnLimit) {
          add("sancion")
          add(action.name)
        } else {
          add("warn")
        }
      }
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🛡",
        title =
          if (count >= warnLimit) "FILTRO${if (isEdited) " (EDITADO)" else ""} · ${action.label.uppercase(Locale.ROOT)}"
          else "FILTRO${if (isEdited) " (EDITADO)" else ""} · WARN $count/$warnLimit",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = ModLogFormatter.formatUser(sender),
            moderatorHtml = "Sistema automático",
            reason = reason,
            warnProgress = "$count/$warnLimit",
            action = actionDesc,
            result = buildGuardLogResult(deleteRes, actionResult),
            contentType = ModLogFormatter.describeMedia(message),
            messageId = message.messageId,
            messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
            messageSnippet = ModLogFormatter.extractSnippet(message),
            recentTexts = history,
            botUsername = bot.username,
            hashtags = tags,
          ),
        buttons =
          buildSanctionLogButtons(
            chatId = chatId,
            userId = sender.id,
            includeUnban = isExpulsion,
            includeResetWarns = count < warnLimit,
          ),
      )
    sendEvidenceToLog(
      bot = bot,
      token = token,
      chatId = chatId,
      userId = sender.id,
      userLabelHtml = ModLogFormatter.formatUser(sender),
      replyToLogMessageId = logMsgId,
      primaryMessage = message,
      includeRecentHistory = isExpulsion,
    )
    return true
  }

  /**
   * Resolves #nota shortcuts saved via /save.
   */
  suspend fun tryHandleQuickNote(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
  ): Boolean {
    val raw = message.text?.trim().orEmpty()
    if (!raw.startsWith("#") || raw.length < 2) return false
    val key = raw.substring(1).substringBefore(' ')
    val note = repository.getNoteByKey(bot.id, key) ?: return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (bot.adminOnlyMode && isGroup) {
      val senderId = message.from?.id ?: return true
      if (!repository.isChatAdminCached(token, message.chat.id, senderId)) {
        return true
      }
    }
    sendText(
      botId = bot.id,
      token = token,
      chatId = message.chat.id,
      text = note.content,
      chatLabel = chatLabel,
      logTitle = "Nota #${note.noteKey}",
      replyToId = message.messageId,
      includeCloseButton = true,
    )
    return true
  }

  /**
   * Detects rapid message flooding in a 5-second sliding window per user/chat.
   * When exceeded, clears window, deletes the offending message, increments persistent warn,
   * and applies the bot's configured punishment action on threshold.
   */
  suspend fun tryHandleAntiFlood(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    if (!bot.antiFloodEnabled) return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    val chatId = message.chat.id
    val key = "${bot.id}:$chatId:${sender.id}"
    val now = System.currentTimeMillis()
    val limit = bot.antiFloodLimit.coerceIn(3, 15)

    val queue = floodWindows.getOrPut(key) { ArrayDeque() }
    val exceeded =
      synchronized(queue) {
        while (queue.isNotEmpty() && now - queue.first() > FLOOD_WINDOW_MS) {
          queue.removeFirst()
        }
        queue.addLast(now)
        if (queue.size > limit) {
          queue.clear()
          true
        } else {
          false
        }
      }

    if (!exceeded) return false
    if (isExempt(bot, token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel = escapeHtml(formatUserLabel(sender.username, sender.firstName))
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje por flood eliminado.</i>"
      else "⚠️ <i>No pude borrar el mensaje (revisa permisos de administrador).</i>"

    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val count = repository.incrementWarn(bot.id, chatId, sender.id, "Flood / spam rápido", rawLabel)
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val noticeText =
      if (count >= warnLimit) {
        "🌊 <b>Anti-Flood Activado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
      } else {
        "🌊 <b>Demasiados Mensajes Seguidos</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> Más de $limit msgs en 5 segundos</blockquote>\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Anti-flood: ${action.label} ($warnLimit/$warnLimit)"
          else "Anti-flood: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    val isExpulsion = count >= warnLimit && (action == WarnAction.KICK || action == WarnAction.BAN)
    val history = if (isExpulsion) consumeRecentTexts(bot.id, chatId, sender.id) else emptyList()
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🌊",
        title = if (count >= warnLimit) "ANTI-FLOOD · ${action.label.uppercase(Locale.ROOT)}" else "ANTI-FLOOD · WARN $count/$warnLimit",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = ModLogFormatter.formatUser(sender),
            moderatorHtml = "Sistema automático",
            reason = "Flood / spam rápido (> $limit msgs en 5 s)",
            warnProgress = "$count/$warnLimit",
            action = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit),
            result = buildGuardLogResult(deleteRes, actionResult),
            contentType = ModLogFormatter.describeMedia(message),
            messageId = message.messageId,
            messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
            messageSnippet = ModLogFormatter.extractSnippet(message),
            recentTexts = history,
            botUsername = bot.username,
            hashtags = if (count >= warnLimit) listOf("antiflood", "sancion", action.name) else listOf("antiflood", "warn"),
          ),
        buttons =
          buildSanctionLogButtons(
            chatId = chatId,
            userId = sender.id,
            includeUnban = isExpulsion,
            includeResetWarns = count < warnLimit,
          ),
      )
    sendEvidenceToLog(
      bot = bot,
      token = token,
      chatId = chatId,
      userId = sender.id,
      userLabelHtml = ModLogFormatter.formatUser(sender),
      replyToLogMessageId = logMsgId,
      primaryMessage = message,
      includeRecentHistory = isExpulsion,
    )
    return true
  }

  /**
   * Detects when a non-exempt member sends the exact same normalized message 3+ times within 60s.
   */
  suspend fun tryHandleDuplicates(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    if (!bot.blockDuplicateMessages) return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false
    val sender = message.from ?: return false
    if (sender.isBot) return false

    val rawContent = listOfNotNull(message.text, message.caption).joinToString(" ").trim()
    if (rawContent.startsWith("/")) return false
    val normalized = ContentFilter.normalizeForDuplicateCheck(rawContent)
    if (normalized.length < 4) return false

    val chatId = message.chat.id
    val key = "${bot.id}:$chatId:${sender.id}"
    val now = System.currentTimeMillis()
    if (recentDuplicates.size > MAX_TRACKED_USERS && !recentDuplicates.containsKey(key)) {
      val oldestKey = recentDuplicates.keys.firstOrNull()
      if (oldestKey != null) recentDuplicates.remove(oldestKey)
    }
    val deque = recentDuplicates.getOrPut(key) { ArrayDeque() }
    val repeatedCount =
      synchronized(deque) {
        while (deque.isNotEmpty() && now - deque.first().first > DUPLICATE_WINDOW_MS) {
          deque.removeFirst()
        }
        val priorMatches = deque.count { it.second == normalized }
        deque.addLast(now to normalized)
        while (deque.size > MAX_DUPLICATE_HISTORY) {
          deque.removeFirst()
        }
        priorMatches
      }

    if (repeatedCount < DUPLICATE_TRIGGER_COUNT) return false
    if (isExempt(bot, token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val userLabel = escapeHtml(rawLabel)
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje duplicado eliminado.</i>"
      else "⚠️ <i>No pude borrar el mensaje (revisa permisos de administrador).</i>"

    val count = repository.incrementWarn(bot.id, chatId, sender.id, "Mensajes duplicados repetidos", rawLabel)
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val progressiveMuted =
      if (count < warnLimit && bot.progressivePunishment && count == warnLimit - 1) {
        val until = (System.currentTimeMillis() / 1000L) + PROGRESSIVE_MUTE_SECONDS
        repository.setChatMemberMuted(token, chatId, sender.id, muted = true, untilEpochSeconds = until).isSuccess
      } else {
        false
      }
    val noticeText =
      if (count >= warnLimit) {
        "♻️ <b>Mensajes Duplicados · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
      } else {
        val progNote = if (progressiveMuted) "\n🔇 <i>Silenciado 10 min por castigo progresivo.</i>" else ""
        "♻️ <b>Mensaje Duplicado</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> Mismo texto repetido varias veces</blockquote>$progNote\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }
    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Anti-duplicados: ${action.label} ($warnLimit/$warnLimit)"
          else "Anti-duplicados: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    val isExpulsion = count >= warnLimit && (action == WarnAction.KICK || action == WarnAction.BAN)
    val history = if (isExpulsion) consumeRecentTexts(bot.id, chatId, sender.id) else emptyList()
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "♻️",
        title = if (count >= warnLimit) "ANTI-DUPLICADOS · ${action.label.uppercase(Locale.ROOT)}" else "ANTI-DUPLICADOS · WARN $count/$warnLimit",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = ModLogFormatter.formatUser(sender),
            moderatorHtml = "Sistema automático",
            reason = "Mensaje duplicado repetido (${repeatedCount + 1} veces / 60 s)",
            warnProgress = "$count/$warnLimit",
            action =
              buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit) +
                if (progressiveMuted) " · Mute 10 min (progresivo)" else "",
            result = buildGuardLogResult(deleteRes, actionResult),
            messageId = message.messageId,
            messageSnippet = ModLogFormatter.extractSnippet(message),
            recentTexts = history,
            botUsername = bot.username,
            hashtags = if (count >= warnLimit) listOf("duplicados", "sancion", action.name) else listOf("duplicados", "warn"),
          ),
        buttons =
          buildSanctionLogButtons(
            chatId = chatId,
            userId = sender.id,
            includeUnban = isExpulsion,
            includeResetWarns = count < warnLimit,
          ),
      )
    sendEvidenceToLog(
      bot = bot,
      token = token,
      chatId = chatId,
      userId = sender.id,
      userLabelHtml = ModLogFormatter.formatUser(sender),
      replyToLogMessageId = logMsgId,
      primaryMessage = message,
      includeRecentHistory = isExpulsion,
    )
    return true
  }

  /**
   * Mutes a newly joined member and posts an inline verification button restricted to that user ID.
   */
  suspend fun sendCaptchaPrompt(
    bot: BotEntity,
    token: String,
    chatId: Long,
    userId: Long,
    memberName: String,
    groupTitle: String,
    chatLabel: String,
  ): Long? {
    repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = null)
    val safeName = escapeHtml(memberName.ifBlank { "nuevo miembro" })
    val safeGroup = escapeHtml(groupTitle.ifBlank { "este grupo" })
    val timeoutNote =
      if (bot.captchaTimeoutSec > 0) {
        val label = DurationParser.formatSeconds(bot.captchaTimeoutSec.toLong())
        "\n<i>⏳ Tienes $label o serás expulsado/a automáticamente.</i>"
      } else {
        ""
      }
    val text =
      "🛡 <b>Verificación de Seguridad</b>\n━━━━━━━━━━━━━━━━━━\n" +
        "¡Hola <b>$safeName</b>! Bienvenido/a a <b>$safeGroup</b>.\n\n" +
        "<blockquote>Para confirmar que eres humano y poder escribir, pulsa el botón de abajo.</blockquote>$timeoutNote"
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons =
          listOf(
            InlineButton(
              text = "✅ Verificarme",
              callbackData = "$CAPTCHA_VERIFY_PREFIX$userId",
            )
          ),
        source = MatchSource.Fallback,
        sourceLabel = "Captcha enviado",
      )
    return repository.sendReply(token, chatId, match).fold(
      onSuccess = { msgId ->
        repository.log(bot.id, LogDirection.OUTGOING, "Captcha enviado", "Esperando verificación de $memberName.", chatLabel)
        msgId
      },
      onFailure = { err ->
        repository.log(bot.id, LogDirection.ERROR, "Error captcha", err.message ?: "No se pudo enviar captcha.", chatLabel)
        null
      },
    )
  }

  suspend fun tryExecute(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    val rawText = message.text?.trim().orEmpty()
    if (!rawText.startsWith("/")) return false

    val firstSpace = rawText.indexOfFirst { it.isWhitespace() }
    val rawCmdToken = if (firstSpace == -1) rawText.substring(1) else rawText.substring(1, firstSpace)
    val args = if (firstSpace == -1) "" else rawText.substring(firstSpace + 1).trim()
    val atIdx = rawCmdToken.indexOf('@')
    val cmd = (if (atIdx == -1) rawCmdToken else rawCmdToken.substring(0, atIdx)).lowercase(Locale.ROOT)
    val targetBot = if (atIdx == -1) "" else rawCmdToken.substring(atIdx + 1)

    if (targetBot.isNotEmpty() && bot.username.isNotBlank() &&
      !targetBot.equals(bot.username.removePrefix("@"), ignoreCase = true)
    ) {
      return false
    }

    if (cmd !in moderationCommands) return false

    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val chatId = message.chat.id
    val senderId = message.from?.id ?: return false
    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    // Allow /report from any non-bot group member so users can alert admins in the log channel
    if (cmd == "report") {
      return handleReport(bot, token, message, args, chatId, chatLabel, onScheduleDelete)
    }

    // When adminOnlyMode is enabled, silently ignore all group commands from non-admins
    val isAdmin =
      if (bot.adminOnlyMode) {
        val allowed = repository.isChatAdminCached(token, chatId, senderId)
        if (!allowed) return true
        true
      } else {
        null
      }

    // Informational group commands (available to all members unless adminOnlyMode is on)
    when (cmd) {
      "miembros" -> {
        val countRes = repository.getChatMemberCount(token, chatId)
        val text =
          countRes.fold(
            onSuccess = { n -> "👥 <b>$groupTitle</b> tiene actualmente <b>$n</b> miembros." },
            onFailure = { err -> "⚠️ No pude consultar los miembros: ${escapeHtml(err.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /miembros", message.messageId)
        return true
      }
      "admins" -> {
        val adminsRes = repository.getChatAdministrators(token, chatId)
        val text =
          adminsRes.fold(
            onSuccess = { admins ->
              val lines =
                admins.filter { !it.user.isBot }.joinToString("\n") { member ->
                  val crown = if (member.status == "creator") "👑" else "🛡"
                  val label = escapeHtml(formatUserLabel(member.user.username, member.user.firstName.ifBlank { "Admin" }))
                  "$crown $label"
                }
              "<b>Administradores de $groupTitle</b>\n\n" +
                lines.ifBlank { "No hay administradores visibles." }
            },
            onFailure = { err -> "⚠️ No pude obtener los admins: ${escapeHtml(err.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /admins", message.messageId)
        return true
      }
      "notes" -> {
        val notes = repository.getNotesForBot(bot.id)
        val text =
          if (notes.isEmpty()) {
            "📝 No hay notas guardadas todavía.\n<i>Los admins pueden guardar una respondiendo a un mensaje con <code>/save nombre</code>.</i>"
          } else {
            val list = notes.joinToString("\n") { "• <code>#${escapeHtml(it.noteKey)}</code>" }
            "📝 <b>Notas guardadas (${notes.size})</b>\n━━━━━━━━━━━━━━━━━━\n$list\n\n<i>Escribe <code>#nombre</code> para verla.</i>"
          }
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /notes", message.messageId, includeCloseButton = true)
        return true
      }
    }

    // Verify caller is a group admin/creator before executing moderation actions
    val callerIsAdmin = isAdmin ?: repository.isChatAdmin(token, chatId, senderId)
    if (!callerIsAdmin) {
      sendText(
        bot.id,
        token,
        chatId,
        "🔒 Solo los administradores del grupo pueden usar <code>/$cmd</code>.",
        chatLabel,
        "Permiso denegado /$cmd",
        message.messageId,
      )
      return true
    }

    val replied = message.replyToMessage
    val targetUser = replied?.from
    val targetName =
      escapeHtml(
        targetUser?.let { formatUserLabel(it.username, it.firstName) }
          ?: args.substringBefore(' ').ifBlank { "usuario" }
      )

    val moderatorHtml = message.from?.let { ModLogFormatter.formatUser(it) } ?: "Administrador"
    val targetUserHtml =
      targetUser?.let { ModLogFormatter.formatUser(it) }
        ?: args.substringBefore(' ').toLongOrNull()?.let { ModLogFormatter.formatUserById(it) }

    when (cmd) {
      "ban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/ban ID</code>.", chatLabel, "Ayuda /ban", message.messageId)
          return true
        }
        val rawReason = args.ifBlank { "Incumplimiento de normas" }
        val reason = escapeHtml(rawReason)
        val res = repository.banChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "🔨 <b>$targetName</b> ha sido bloqueado de <b>$groupTitle</b>.\nMotivo: $reason" },
            onFailure = { "⚠️ No se pudo bloquear: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /ban", message.messageId)
        val history = consumeRecentTexts(bot.id, chatId, userId)
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🔨",
            title = "BAN MANUAL (/ban)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
                moderatorHtml = moderatorHtml,
                reason = rawReason,
                action = "Bloqueo permanente (/ban)",
                result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                messageId = replied?.messageId ?: message.messageId,
                messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                recentTexts = history,
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = listOf("ban", "sancion", "moderacion"),
              ),
            buttons = buildSanctionLogButtons(chatId, userId, includeUnban = res.isSuccess, includeResetWarns = false),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = true,
        )
        return true
      }
      "tempban" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario con <code>/tempban 2h</code> o <code>/tempban 7d motivo</code>.", chatLabel, "Ayuda /tempban", message.messageId)
          return true
        }
        val durationToken = args.substringBefore(' ')
        val parsed = DurationParser.parse(durationToken)
        if (parsed == null) {
          sendText(bot.id, token, chatId, "Indica una duración válida: <code>30m</code>, <code>2h</code>, <code>7d</code> (ej. <code>/tempban 24h spam</code>).", chatLabel, "Ayuda /tempban", message.messageId)
          return true
        }
        val rawReason = args.substringAfter(' ', missingDelimiterValue = "").trim().ifBlank { "Incumplimiento temporal" }
        val until = (System.currentTimeMillis() / 1000L) + parsed.seconds
        val res = repository.banChatMember(token, chatId, userId, untilEpochSeconds = until)
        val reply =
          res.fold(
            onSuccess = { "⏳ <b>$targetName</b> bloqueado temporalmente (${parsed.label}).\nMotivo: ${escapeHtml(rawReason)}" },
            onFailure = { "⚠️ No se pudo aplicar el ban temporal: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /tempban", message.messageId)
        val history = consumeRecentTexts(bot.id, chatId, userId)
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "⏳",
            title = "BAN TEMPORAL (/tempban)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
                moderatorHtml = moderatorHtml,
                reason = rawReason,
                action = "Bloqueo temporal (${parsed.label})",
                result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                extras = listOf("Duración" to parsed.label),
                messageId = replied?.messageId ?: message.messageId,
                messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                recentTexts = history,
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = listOf("tempban", "sancion", "moderacion"),
              ),
            buttons = buildSanctionLogButtons(chatId, userId, includeUnban = res.isSuccess, includeResetWarns = false),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = true,
        )
        return true
      }
      "gban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/gban ID motivo</code>.", chatLabel, "Ayuda /gban", message.messageId)
          return true
        }
        val rawReason =
          if (targetUser != null) args.ifBlank { "Ban global" }
          else args.substringAfter(' ', missingDelimiterValue = "").trim().ifBlank { "Ban global" }
        val rawTargetLabel = targetUser?.let { formatUserLabel(it.username, it.firstName) } ?: "ID $userId"
        val adminLabel = message.from?.let { formatUserLabel(it.username, it.firstName) } ?: "Admin"
        repository.addGlobalBan(userId, rawTargetLabel, rawReason, adminLabel)
        val banRes = repository.banChatMember(token, chatId, userId)
        val reply =
          "🌐 <b>$targetName</b> añadido a la lista negra global (GBan).\nMotivo: ${escapeHtml(rawReason)}\n" +
            if (banRes.isSuccess) "<i>También fue bloqueado de este grupo.</i>"
            else "<i>(Registrado globalmente; no pude bloquearlo aquí: ${escapeHtml(banRes.exceptionOrNull()?.message ?: "sin permisos")})</i>"
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /gban", message.messageId)
        val history = consumeRecentTexts(bot.id, chatId, userId)
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🌐",
            title = "BAN GLOBAL (/gban)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
                moderatorHtml = moderatorHtml,
                reason = rawReason,
                action = "Añadido a GBan + bloqueo en este grupo",
                result = banRes.fold(onSuccess = { "OK" }, onFailure = { "GBan OK / local error: ${it.message ?: "sin permisos"}" }),
                messageId = replied?.messageId ?: message.messageId,
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                recentTexts = history,
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = listOf("gban", "sancion", "moderacion"),
              ),
            buttons = buildSanctionLogButtons(chatId, userId, includeUnban = banRes.isSuccess, includeResetWarns = false),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = true,
        )
        return true
      }
      "ungban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Usa <code>/ungban ID_DEL_USUARIO</code> o responde a su mensaje.", chatLabel, "Ayuda /ungban", message.messageId)
          return true
        }
        val removed = repository.removeGlobalBan(userId)
        repository.unbanChatMember(token, chatId, userId)
        val reply =
          if (removed) "✅ Usuario <code>$userId</code> eliminado de la lista negra global (GBan)."
          else "Ese usuario no estaba en la lista global (se intentó desbloquear en este grupo)."
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /ungban", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "✅",
          title = "GBAN RETIRADO (/ungban)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Eliminado de la lista negra global",
              result = if (removed) "OK" else "No existía en GBan",
              botUsername = bot.username,
              hashtags = listOf("ungban", "moderacion"),
            ),
        )
        return true
      }
      "unban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Usa <code>/unban ID_DEL_USUARIO</code> o responde a su mensaje.", chatLabel, "Ayuda /unban", message.messageId)
          return true
        }
        val res = repository.unbanChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "✅ Usuario <code>$userId</code> desbloqueado en <b>$groupTitle</b>." },
            onFailure = { "⚠️ No se pudo desbloquear: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unban", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "✅",
          title = "DESBLOQUEO (/unban)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Usuario desbloqueado (/unban)",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, message.messageId),
              botUsername = bot.username,
              hashtags = listOf("unban", "moderacion"),
            ),
        )
        return true
      }
      "kick" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/kick ID</code>.", chatLabel, "Ayuda /kick", message.messageId)
          return true
        }
        val banRes = repository.banChatMember(token, chatId, userId)
        val reply =
          if (banRes.isSuccess) {
            repository.unbanChatMember(token, chatId, userId)
            "🚪 <b>$targetName</b> fue expulsado de <b>$groupTitle</b> (puede volver a unirse)."
          } else {
            "⚠️ No se pudo expulsar: ${escapeHtml(banRes.exceptionOrNull()?.message ?: "")}"
          }
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /kick", message.messageId)
        val history = consumeRecentTexts(bot.id, chatId, userId)
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🚪",
            title = "EXPULSIÓN (/kick)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
                moderatorHtml = moderatorHtml,
                reason = args.takeIf { it.isNotBlank() && it.toLongOrNull() == null },
                action = "Expulsión temporal (puede reingresar)",
                result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                messageId = replied?.messageId ?: message.messageId,
                messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                recentTexts = history,
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = listOf("kick", "sancion", "moderacion"),
              ),
            buttons = buildSanctionLogButtons(chatId, userId, includeUnban = banRes.isSuccess, includeResetWarns = false),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = true,
        )
        return true
      }
      "mute" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para silenciarlo (ej. <code>/mute 30m</code>, <code>/mute 2h</code> o <code>/mute 1d</code>).", chatLabel, "Ayuda /mute", message.messageId)
          return true
        }
        val firstArg = args.substringBefore(' ')
        val parsed = DurationParser.parse(firstArg)
        val rawReason =
          if (parsed != null) args.substringAfter(' ', missingDelimiterValue = "").trim().ifBlank { null }
          else args.ifBlank { null }
        val until = parsed?.let { (System.currentTimeMillis() / 1000L) + it.seconds }
        val res = repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = until)
        val durationLabel = parsed?.label ?: "indefinido"
        val reply =
          res.fold(
            onSuccess = {
              val reasonLine = rawReason?.let { "\nMotivo: ${escapeHtml(it)}" }.orEmpty()
              "🔇 <b>$targetName</b> fue silenciado ($durationLabel).$reasonLine"
            },
            onFailure = { "⚠️ No se pudo silenciar: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /mute", message.messageId)
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🔇",
            title = "SILENCIO (/mute)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
                moderatorHtml = moderatorHtml,
                reason = rawReason,
                action = "Usuario silenciado ($durationLabel)",
                result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                extras = listOf("Duración" to durationLabel),
                messageId = replied?.messageId ?: message.messageId,
                messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = listOf("mute", "sancion", "moderacion"),
              ),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = false,
        )
        return true
      }
      "unmute" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para quitarle el silencio.", chatLabel, "Ayuda /unmute", message.messageId)
          return true
        }
        val res = repository.setChatMemberMuted(token, chatId, userId, muted = false, untilEpochSeconds = null)
        val reply =
          res.fold(
            onSuccess = { "🔊 <b>$targetName</b> ya puede volver a escribir." },
            onFailure = { "⚠️ No se pudo quitar el silencio: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unmute", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔊",
          title = "SILENCIO RETIRADO (/unmute)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Permisos de escritura restaurados",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              botUsername = bot.username,
              hashtags = listOf("unmute", "moderacion"),
            ),
        )
        return true
      }
      "warn" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para advertirlo.", chatLabel, "Ayuda /warn", message.messageId)
          return true
        }
        val reason = args.ifBlank { "Incumplimiento de normas" }
        val safeReason = escapeHtml(reason)
        val rawTargetLabel =
          targetUser?.let { formatUserLabel(it.username, it.firstName) } ?: args.substringBefore(' ').ifBlank { "usuario" }
        val count = repository.incrementWarn(bot.id, chatId, userId, reason, rawTargetLabel)
        val actionResult = if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, userId, action) else null
        val reply =
          if (count >= warnLimit) {
            "⚠️ <b>$targetName</b> alcanzó <b>$warnLimit/$warnLimit</b> advertencias.\nMotivo: $safeReason\n${buildActionSummary(targetName, groupTitle, warnLimit, action, actionResult!!)}"
          } else {
            "⚠️ <b>Advertencia $count/$warnLimit</b> para <b>$targetName</b>.\nMotivo: $safeReason\n<i>Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
          }
        val sentId =
          sendText(bot.id, token, chatId, reply, chatLabel, "Acción /warn", message.messageId, includeCloseButton = true)
        if (sentId != null && bot.autoDeleteWarningSec > 0) {
          onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
        }
        val isExpulsion = count >= warnLimit && (action == WarnAction.KICK || action == WarnAction.BAN)
        val history = if (isExpulsion) consumeRecentTexts(bot.id, chatId, userId) else emptyList()
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "⚠️",
            title = if (count >= warnLimit) "WARN · ${action.label.uppercase(Locale.ROOT)}" else "ADVERTENCIA ($count/$warnLimit)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId, rawTargetLabel),
                moderatorHtml = moderatorHtml,
                reason = reason,
                warnProgress = "$count/$warnLimit",
                action =
                  if (count >= warnLimit) "Límite alcanzado · ${action.label}"
                  else "Advertencia manual registrada",
                result = actionResult?.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }) ?: "OK",
                messageId = replied?.messageId ?: message.messageId,
                messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
                messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
                recentTexts = history,
                contentType = replied?.let { ModLogFormatter.describeMedia(it) },
                botUsername = bot.username,
                hashtags = if (count >= warnLimit) listOf("warn", "sancion", action.name) else listOf("warn", "moderacion"),
              ),
            buttons =
              buildSanctionLogButtons(
                chatId = chatId,
                userId = userId,
                includeUnban = isExpulsion,
                includeResetWarns = count < warnLimit,
              ),
          )
        sendEvidenceToLog(
          bot = bot,
          token = token,
          chatId = chatId,
          userId = userId,
          userLabelHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId, rawTargetLabel),
          replyToLogMessageId = logMsgId,
          primaryMessage = replied,
          includeRecentHistory = isExpulsion,
        )
        return true
      }
      "warns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para consultar sus advertencias.", chatLabel, "Ayuda /warns", message.messageId)
          return true
        }
        val count = repository.getWarnCount(bot.id, chatId, userId)
        sendText(bot.id, token, chatId, "📋 <b>$targetName</b> tiene <b>$count/$warnLimit</b> advertencias.", chatLabel, "Consulta /warns", message.messageId)
        return true
      }
      "resetwarns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para limpiar sus advertencias.", chatLabel, "Ayuda /resetwarns", message.messageId)
          return true
        }
        repository.resetWarn(bot.id, chatId, userId)
        sendText(bot.id, token, chatId, "🧹 Advertencias de <b>$targetName</b> reiniciadas a 0.", chatLabel, "Acción /resetwarns", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🧹",
          title = "ADVERTENCIAS REINICIADAS",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              warnProgress = "0/$warnLimit",
              action = "Contador reiniciado (/resetwarns)",
              result = "OK",
              messageId = message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, message.messageId),
              botUsername = bot.username,
              hashtags = listOf("resetwarns", "moderacion"),
            ),
        )
        return true
      }
      "pin" -> {
        if (replied == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje que deseas fijar con <code>/pin</code>.", chatLabel, "Ayuda /pin", message.messageId)
          return true
        }
        val res = repository.pinChatMessage(token, chatId, replied.messageId)
        val reply =
          res.fold(
            onSuccess = { "📌 Mensaje fijado correctamente." },
            onFailure = { "⚠️ No se pudo fijar el mensaje: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /pin", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "📌",
          title = "MENSAJE FIJADO (/pin)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = replied.from?.let { ModLogFormatter.formatUser(it) },
              moderatorHtml = moderatorHtml,
              action = "Mensaje fijado en el grupo",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              contentType = ModLogFormatter.describeMedia(replied),
              messageId = replied.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied.messageId),
              messageSnippet = ModLogFormatter.extractSnippet(replied),
              botUsername = bot.username,
              hashtags = listOf("pin", "moderacion"),
            ),
        )
        return true
      }
      "unpin" -> {
        val res = repository.unpinChatMessage(token, chatId, replied?.messageId)
        val reply =
          res.fold(
            onSuccess = { "📍 Mensaje desfijado." },
            onFailure = { "⚠️ No se pudo desfijar: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unpin", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "📍",
          title = "MENSAJE DESFIJADO (/unpin)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action = if (replied != null) "Mensaje #${replied.messageId} desfijado" else "Último mensaje fijado retirado",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId,
              messageLink = replied?.let { ModLogFormatter.formatMessageLink(message.chat, it.messageId) },
              botUsername = bot.username,
              hashtags = listOf("unpin", "moderacion"),
            ),
        )
        return true
      }
      "del" -> {
        if (replied == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje que deseas eliminar con <code>/del</code>.", chatLabel, "Ayuda /del", message.messageId)
          return true
        }
        val delTarget = repository.deleteMessage(token, chatId, replied.messageId)
        if (delTarget.isSuccess) {
          repository.deleteMessage(token, chatId, message.messageId)
          repository.log(bot.id, LogDirection.OUTGOING, "Acción /del", "Mensaje #${replied.messageId} eliminado.", chatLabel)
        } else {
          sendText(bot.id, token, chatId, "⚠️ No se pudo borrar: ${escapeHtml(delTarget.exceptionOrNull()?.message ?: "")}", chatLabel, "Error /del", message.messageId)
        }
        val logMsgId =
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🗑",
            title = "MENSAJE ELIMINADO (/del)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                targetUserHtml = replied.from?.let { ModLogFormatter.formatUser(it) },
                moderatorHtml = moderatorHtml,
                action = "Eliminación manual de mensaje",
                result = delTarget.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
                contentType = ModLogFormatter.describeMedia(replied),
                messageId = replied.messageId,
                messageSnippet = ModLogFormatter.extractSnippet(replied),
                botUsername = bot.username,
                hashtags = listOf("del", "moderacion"),
              ),
          )
        val repliedUser = replied.from
        if (repliedUser != null) {
          sendEvidenceToLog(
            bot = bot,
            token = token,
            chatId = chatId,
            userId = repliedUser.id,
            userLabelHtml = ModLogFormatter.formatUser(repliedUser),
            replyToLogMessageId = logMsgId,
            primaryMessage = replied,
            includeRecentHistory = false,
          )
        }
        return true
      }
      "lock" -> {
        val res = repository.setChatLocked(token, chatId, locked = true)
        val reply =
          res.fold(
            onSuccess = {
              repository.updateNightModeLastState(bot.id, "LOCKED")
              "🔒 <b>Chat bloqueado</b>\nSolo los administradores pueden escribir ahora. Usa <code>/unlock</code> para abrirlo."
            },
            onFailure = { "⚠️ No se pudo bloquear el chat: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /lock", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔒",
          title = "CHAT BLOQUEADO (/lock)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action = "Solo administradores pueden escribir",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              botUsername = bot.username,
              hashtags = listOf("lock", "moderacion"),
            ),
        )
        return true
      }
      "unlock" -> return handleUnlock(bot, token, message, chatId, chatLabel, moderatorHtml)
      "raid" -> return handleRaid(bot, token, message, args, chatId, chatLabel, moderatorHtml)
      "save" -> return handleSaveNote(bot, token, message, args, replied, chatId, chatLabel, moderatorHtml)
      "delnote" -> return handleDeleteNote(bot, token, message, args, chatId, chatLabel, moderatorHtml)
      "info" -> return handleInfo(bot, token, message, targetUser, chatId, chatLabel, warnLimit)
      "purge" -> return handlePurge(bot, token, message, replied, args, chatId, chatLabel, moderatorHtml, onScheduleDelete)
    }
    return false
  }

  private suspend fun handleReport(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    args: String,
    chatId: Long,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit,
  ): Boolean {
    val reported = message.replyToMessage
    if (reported == null) {
      sendText(
        bot.id,
        token,
        chatId,
        "Responde al mensaje que quieras reportar usando <code>/report motivo opcional</code>.",
        chatLabel,
        "Ayuda /report",
        message.messageId,
      )
      return true
    }
    val reporterHtml = message.from?.let { ModLogFormatter.formatUser(it) } ?: "Miembro"
    val reportedUser = reported.from
    val reportedHtml = reportedUser?.let { ModLogFormatter.formatUser(it) } ?: "Desconocido"
    val reasonText = args.ifBlank { "Sin motivo especificado" }
    val confirmId =
      sendText(
        bot.id,
        token,
        chatId,
        "✅ <b>Reporte enviado</b> a los administradores.",
        chatLabel,
        "Acción /report",
        message.messageId,
      )
    if (confirmId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, confirmId, bot.autoDeleteWarningSec)
    }
    val logMsgId =
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🚩",
        title = "REPORTE DE MIEMBRO (/report)",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            targetUserHtml = reportedHtml,
            moderatorHtml = "Reportado por $reporterHtml",
            reason = reasonText,
            action = "Revisión solicitada a administradores",
            result = "Pendiente",
            contentType = ModLogFormatter.describeMedia(reported),
            messageId = reported.messageId,
            messageLink = ModLogFormatter.formatMessageLink(message.chat, reported.messageId),
            messageSnippet = ModLogFormatter.extractSnippet(reported),
            botUsername = bot.username,
            hashtags = listOf("reporte", "moderacion"),
          ),
      )
    if (reportedUser != null) {
      sendEvidenceToLog(
        bot = bot,
        token = token,
        chatId = chatId,
        userId = reportedUser.id,
        userLabelHtml = reportedHtml,
        replyToLogMessageId = logMsgId,
        primaryMessage = reported,
        includeRecentHistory = false,
      )
    }
    return true
  }

  private suspend fun handleUnlock(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatId: Long,
    chatLabel: String,
    moderatorHtml: String,
  ): Boolean {
    val res = repository.setChatLocked(token, chatId, locked = false)
    val reply =
      res.fold(
        onSuccess = {
          repository.updateNightModeLastState(bot.id, "UNLOCKED")
          "🔓 <b>Chat desbloqueado</b>\nTodos los miembros pueden volver a escribir."
        },
        onFailure = { "⚠️ No se pudo desbloquear el chat: ${escapeHtml(it.message ?: "")}" },
      )
    sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unlock", message.messageId)
    repository.sendModLog(
      bot = bot,
      token = token,
      icon = "🔓",
      title = "CHAT DESBLOQUEADO (/unlock)",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          moderatorHtml = moderatorHtml,
          action = "Todos los miembros pueden escribir",
          result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
          botUsername = bot.username,
          hashtags = listOf("unlock", "moderacion"),
        ),
    )
    return true
  }

  private suspend fun handleRaid(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    args: String,
    chatId: Long,
    chatLabel: String,
    moderatorHtml: String,
  ): Boolean {
    val mode = args.lowercase(Locale.ROOT)
    val nextEnabled =
      when (mode) {
        "on", "activar", "1" -> true
        "off", "desactivar", "0" -> false
        else -> {
          val stateText = if (bot.raidModeEnabled) "ACTIVO 🔴" else "apagado"
          sendText(
            bot.id,
            token,
            chatId,
            "🛡 Modo anti-raid: <b>$stateText</b>\nUsa <code>/raid on</code> o <code>/raid off</code>.",
            chatLabel,
            "Consulta /raid",
            message.messageId,
          )
          return true
        }
      }
    repository.setRaidModeEnabled(bot.id, nextEnabled)
    val reply =
      if (nextEnabled) "🚨 <b>Modo anti-raid ACTIVADO</b>\nTodo nuevo miembro será expulsado automáticamente hasta usar <code>/raid off</code>."
      else "✅ <b>Modo anti-raid desactivado</b>\nEl ingreso al grupo vuelve a la normalidad."
    sendText(bot.id, token, chatId, reply, chatLabel, "Acción /raid $mode", message.messageId)
    repository.sendModLog(
      bot = bot,
      token = token,
      icon = if (nextEnabled) "🚨" else "✅",
      title = if (nextEnabled) "ANTI-RAID ACTIVADO" else "ANTI-RAID DESACTIVADO",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          moderatorHtml = moderatorHtml,
          action =
            if (nextEnabled) "Expulsión automática de nuevos miembros habilitada"
            else "Ingreso normal restaurado",
          result = "OK",
          botUsername = bot.username,
          hashtags = if (nextEnabled) listOf("antiraid", "alerta") else listOf("antiraid"),
        ),
    )
    return true
  }

  private suspend fun handleSaveNote(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    args: String,
    replied: TgMessage?,
    chatId: Long,
    chatLabel: String,
    moderatorHtml: String,
  ): Boolean {
    val noteName = args.substringBefore(' ').trim()
    val inlineBody = args.substringAfter(' ', missingDelimiterValue = "").trim()
    val content = inlineBody.ifBlank { replied?.text ?: replied?.caption ?: "" }
    if (noteName.isBlank() || content.isBlank()) {
      sendText(
        bot.id,
        token,
        chatId,
        "Usa <code>/save nombre texto</code> o responde a un mensaje con <code>/save nombre</code>.",
        chatLabel,
        "Ayuda /save",
        message.messageId,
      )
      return true
    }
    val res = repository.saveNote(bot.id, noteName, content)
    val reply =
      res.fold(
        onSuccess = { key -> "✅ Nota <code>#$key</code> guardada. Escribe <code>#$key</code> para mostrarla." },
        onFailure = { "⚠️ ${escapeHtml(it.message ?: "No se pudo guardar.")}" },
      )
    sendText(bot.id, token, chatId, reply, chatLabel, "Acción /save", message.messageId)
    res.onSuccess { key ->
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "📝",
        title = "NOTA GUARDADA (#$key)",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            moderatorHtml = moderatorHtml,
            action = "Nota #$key creada/actualizada",
            result = "OK",
            messageSnippet = content,
            botUsername = bot.username,
            hashtags = listOf("notas", "save"),
          ),
      )
    }
    return true
  }

  private suspend fun handleDeleteNote(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    args: String,
    chatId: Long,
    chatLabel: String,
    moderatorHtml: String,
  ): Boolean {
    val noteName = args.substringBefore(' ').trim()
    if (noteName.isBlank()) {
      sendText(bot.id, token, chatId, "Usa <code>/delnote nombre</code>.", chatLabel, "Ayuda /delnote", message.messageId)
      return true
    }
    val deleted = repository.deleteNoteByKey(bot.id, noteName)
    val cleanKey = noteName.removePrefix("#")
    val reply =
      if (deleted) "🗑 Nota <code>#${escapeHtml(cleanKey)}</code> eliminada."
      else "No existe ninguna nota llamada <code>#${escapeHtml(cleanKey)}</code>."
    sendText(bot.id, token, chatId, reply, chatLabel, "Acción /delnote", message.messageId)
    if (deleted) {
      repository.sendModLog(
        bot = bot,
        token = token,
        icon = "🗑",
        title = "NOTA ELIMINADA (#$cleanKey)",
        detailHtml =
          ModLogFormatter.buildDetail(
            chatLabelHtml = ModLogFormatter.formatChat(message.chat),
            moderatorHtml = moderatorHtml,
            action = "Nota #$cleanKey eliminada",
            result = "OK",
            botUsername = bot.username,
            hashtags = listOf("notas", "delnote"),
          ),
      )
    }
    return true
  }

  private suspend fun handleInfo(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    targetUser: com.example.data.remote.TgUser?,
    chatId: Long,
    chatLabel: String,
    warnLimit: Int,
  ): Boolean {
    val user = targetUser ?: message.from
    if (user == null) {
      sendText(bot.id, token, chatId, "Responde a un mensaje con <code>/info</code> para ver su ficha.", chatLabel, "Ayuda /info", message.messageId)
      return true
    }
    val fullName = escapeHtml(listOfNotNull(user.firstName, user.lastName).joinToString(" ").ifBlank { "Sin nombre" })
    val handle = user.username?.let { "@${escapeHtml(it)}" } ?: "Sin usuario"
    val warnCount = repository.getWarnCount(bot.id, chatId, user.id)
    val isTrusted = user.id in ContentFilter.parseUserIds(bot.trustedUserIds)
    val isGbanned = repository.isGloballyBanned(user.id)
    val card =
      "👤 <b>Ficha de Usuario</b>\n━━━━━━━━━━━━━━━━━━\n" +
        "<blockquote><b>Nombre:</b> $fullName\n" +
        "<b>Usuario:</b> $handle\n" +
        "<b>ID:</b> <code>${user.id}</code>\n" +
        "<b>Bot:</b> ${if (user.isBot) "Sí" else "No"}\n" +
        "<b>Confiable (lista blanca):</b> ${if (isTrusted) "Sí ✅" else "No"}\n" +
        "<b>GBan global:</b> ${if (isGbanned) "Sí 🌐" else "No"}\n" +
        "<b>Advertencias aquí:</b> <code>$warnCount/$warnLimit</code></blockquote>"
    sendText(bot.id, token, chatId, card, chatLabel, "Comando /info", message.messageId, includeCloseButton = true)
    return true
  }

  private suspend fun handlePurge(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    replied: TgMessage?,
    args: String,
    chatId: Long,
    chatLabel: String,
    moderatorHtml: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit,
  ): Boolean {
    val startId: Long
    val endId = message.messageId
    val requestedCount = args.toIntOrNull()
    if (replied != null) {
      startId = replied.messageId
    } else if (requestedCount != null && requestedCount > 0) {
      val clamped = requestedCount.coerceAtMost(50)
      startId = (endId - clamped).coerceAtLeast(1L)
    } else {
      sendText(
        bot.id,
        token,
        chatId,
        "Responde al mensaje inicial con <code>/purge</code> o usa <code>/purge 10</code> (máx. 50).",
        chatLabel,
        "Ayuda /purge",
        message.messageId,
      )
      return true
    }
    val firstToDelete = startId.coerceAtLeast(endId - 50L)
    var deleted = 0
    for (mid in firstToDelete..endId) {
      if (repository.deleteMessage(token, chatId, mid).isSuccess) {
        deleted++
      }
    }
    val confirmId =
      sendText(
        bot.id,
        token,
        chatId,
        "🧹 Se eliminaron <b>$deleted</b> mensajes.",
        chatLabel,
        "Acción /purge",
        includeCloseButton = true,
      )
    if (confirmId != null) {
      onScheduleDelete(chatId, confirmId, if (bot.autoDeleteWarningSec > 0) bot.autoDeleteWarningSec else 8)
    }
    repository.sendModLog(
      bot = bot,
      token = token,
      icon = "🧹",
      title = "PURGA DE MENSAJES (/purge)",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          moderatorHtml = moderatorHtml,
          action = "Eliminados $deleted mensajes (IDs $firstToDelete–$endId)",
          result = "OK",
          botUsername = bot.username,
          hashtags = listOf("purge", "limpieza", "moderacion"),
        ),
    )
    return true
  }

  private suspend fun applyThresholdAction(
    botId: Long,
    token: String,
    chatId: Long,
    userId: Long,
    action: WarnAction,
  ): Result<Unit> {
    val result =
      when (action) {
        WarnAction.KICK -> {
          val banRes = repository.banChatMember(token, chatId, userId)
          if (banRes.isSuccess) {
            repository.unbanChatMember(token, chatId, userId)
          }
          banRes
        }
        WarnAction.MUTE -> {
          val until = (System.currentTimeMillis() / 1000L) + 3600L
          repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = until)
        }
        WarnAction.BAN -> repository.banChatMember(token, chatId, userId)
      }
    if (result.isSuccess) {
      repository.resetWarn(botId, chatId, userId)
    }
    return result
  }

  private fun buildActionSummary(
    userLabel: String,
    groupTitle: String,
    warnLimit: Int,
    action: WarnAction,
    result: Result<Unit>,
  ): String {
    if (result.isFailure) {
      val reason = escapeHtml(result.exceptionOrNull()?.message ?: "sin permisos")
      return "⚠️ Alcanzó $warnLimit/$warnLimit advertencias, pero no pude aplicar <b>${action.label}</b>: $reason."
    }
    return when (action) {
      WarnAction.KICK -> "🚪 <b>$userLabel</b> fue <b>expulsado/a</b> de <b>$groupTitle</b>."
      WarnAction.MUTE -> "🔇 <b>$userLabel</b> fue <b>silenciado/a 1 hora</b> en <b>$groupTitle</b>."
      WarnAction.BAN -> "🔨 <b>$userLabel</b> fue <b>baneado/a</b> de <b>$groupTitle</b>."
    }
  }

  private suspend fun sendText(
    botId: Long,
    token: String,
    chatId: Long,
    text: String,
    chatLabel: String,
    logTitle: String,
    replyToId: Long? = null,
    includeCloseButton: Boolean = false,
  ): Long? {
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons = if (includeCloseButton) listOf(GroupAdminPack.CLOSE_BUTTON) else emptyList(),
        source = MatchSource.Fallback,
        sourceLabel = logTitle,
      )
    return repository.sendReply(token, chatId, match, replyToId).fold(
      onSuccess = { msgId ->
        repository.log(botId, LogDirection.OUTGOING, logTitle, text, chatLabel)
        msgId
      },
      onFailure = { err ->
        repository.log(botId, LogDirection.ERROR, "Error $logTitle", err.message ?: "No se pudo enviar.", chatLabel)
        null
      },
    )
  }

  private fun buildGuardLogAction(
    deleteRes: Result<Unit>,
    action: WarnAction,
    actionResult: Result<Unit>?,
    reachedLimit: Boolean,
  ): String {
    val deletePart = if (deleteRes.isSuccess) "Mensaje eliminado" else "No se pudo borrar el mensaje"
    val warnPart =
      if (reachedLimit) {
        if (actionResult?.isSuccess == true) "Límite alcanzado · ${action.label}"
        else "Límite alcanzado · falló ${action.label}"
      } else {
        "Advertencia aplicada"
      }
    return "$deletePart · $warnPart"
  }

  private fun buildGuardLogResult(
    deleteRes: Result<Unit>,
    actionResult: Result<Unit>?,
  ): String {
    val issues = mutableListOf<String>()
    if (deleteRes.isFailure) {
      issues.add("borrado: ${deleteRes.exceptionOrNull()?.message ?: "sin permisos"}")
    }
    if (actionResult != null && actionResult.isFailure) {
      issues.add("sanción: ${actionResult.exceptionOrNull()?.message ?: "sin permisos"}")
    }
    return if (issues.isEmpty()) "OK" else "Parcial (${issues.joinToString("; ")})"
  }

  fun buildSanctionLogButtons(
    chatId: Long,
    userId: Long,
    includeUnban: Boolean,
    includeResetWarns: Boolean,
  ): List<InlineButton> = buildList {
    if (includeUnban) {
      add(InlineButton(text = "🔓 Desbanear", callbackData = "$LOG_UNBAN_PREFIX$chatId:$userId"))
    }
    if (includeResetWarns) {
      add(InlineButton(text = "🧹 Reiniciar warns", callbackData = "$LOG_RESET_WARNS_PREFIX$chatId:$userId"))
    }
  }

  private fun formatUserLabel(username: String?, firstName: String): String =
    username?.let { "@$it" } ?: firstName.ifBlank { "Usuario" }

  private fun escapeHtml(raw: String): String = ModLogFormatter.escapeHtml(raw)

  companion object {
    const val CAPTCHA_VERIFY_PREFIX = "tf_verify:"
    const val LOG_UNBAN_PREFIX = "tf_log_unban:"
    const val LOG_RESET_WARNS_PREFIX = "tf_log_resetw:"
    private const val PROGRESSIVE_MUTE_SECONDS = 600L // 10 min
    private const val FLOOD_WINDOW_MS = 5_000L
    private const val DUPLICATE_WINDOW_MS = 60_000L
    private const val DUPLICATE_TRIGGER_COUNT = 2
    private const val MAX_DUPLICATE_HISTORY = 10
    private const val MAX_EVIDENCE_PER_USER = 5
    private const val MAX_TRACKED_USERS = 200
    private const val MAX_LOGGED_IDS = 1_000
    private const val EVIDENCE_TTL_MS = 60L * 60L * 1000L // 1 hour
  }
}
