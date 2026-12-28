package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.BotLogEntity
import com.example.data.local.BotNoteEntity
import com.example.data.local.GiveawayEntity
import com.example.data.local.GlobalBanEntity
import com.example.data.local.InlineButton
import com.example.data.local.GroupAdminPack
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.data.local.ScheduledMessageEntity
import com.example.data.local.UserWarnEntity
import com.example.data.local.WarnAction
import com.example.data.remote.TgUser
import com.example.data.repository.BotRepository
import com.example.data.security.TokenCipher
import com.example.domain.BotJsonExporter
import com.example.domain.BotPollingManager
import com.example.domain.BotReplyEngine
import com.example.domain.ContentFilter
import com.example.domain.GiveawayCodec
import com.example.domain.IncomingContext
import com.example.domain.LinkDetector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SimMessage(
  val id: Long,
  val isFromUser: Boolean,
  val text: String,
  val timestampLabel: String,
  val matchedBy: String? = null,
  val parseMode: ParseMode = ParseMode.PLAIN,
  val buttons: List<InlineButton> = emptyList(),
  val mediaType: MediaType = MediaType.NONE,
  val mediaSource: String = "",
)

data class MainUiState(
  val bots: List<BotEntity> = emptyList(),
  val selectedBotId: Long? = null,
  val allCommands: List<BotCommandEntity> = emptyList(),
  val allAutoReplies: List<AutoReplyEntity> = emptyList(),
  val allLogs: List<BotLogEntity> = emptyList(),
  val allWarns: List<UserWarnEntity> = emptyList(),
  val allScheduledMessages: List<ScheduledMessageEntity> = emptyList(),
  val allNotes: List<BotNoteEntity> = emptyList(),
  val allGiveaways: List<GiveawayEntity> = emptyList(),
  val allGlobalBans: List<GlobalBanEntity> = emptyList(),
  val activeBotIds: Set<Long> = emptySet(),
  val isSyncingCommands: Boolean = false,
  val isVerifyingToken: Boolean = false,
  val verifiedPreviewUser: TgUser? = null,
  val verifyMessage: String? = null,
  val verifyIsError: Boolean = false,
) {
  val selectedBot: BotEntity?
    get() = bots.firstOrNull { it.id == selectedBotId } ?: bots.firstOrNull()

  val selectedCommands: List<BotCommandEntity>
    get() = selectedBot?.let { b -> allCommands.filter { it.botId == b.id } } ?: emptyList()

  val selectedAutoReplies: List<AutoReplyEntity>
    get() = selectedBot?.let { b -> allAutoReplies.filter { it.botId == b.id } } ?: emptyList()

  val selectedLogs: List<BotLogEntity>
    get() = selectedBot?.let { b -> allLogs.filter { it.botId == b.id } } ?: emptyList()

  val totalActiveBots: Int
    get() = activeBotIds.size

  val totalCommands: Int
    get() = allCommands.size

  val totalAutoReplies: Int
    get() = allAutoReplies.size
}

private data class LocalTransientState(
  val selectedBotId: Long? = null,
  val isSyncingCommands: Boolean = false,
  val isVerifyingToken: Boolean = false,
  val verifiedPreviewUser: TgUser? = null,
  val verifyMessage: String? = null,
  val verifyIsError: Boolean = false,
)

class BotViewModel(
  private val repository: BotRepository,
  private val pollingManager: BotPollingManager,
) : ViewModel() {

  private val transient = MutableStateFlow(LocalTransientState())
  private val _darkTheme = MutableStateFlow(true)
  val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  private val _simMessagesByBot = MutableStateFlow<Map<Long, List<SimMessage>>>(emptyMap())
  val simMessagesByBot: StateFlow<Map<Long, List<SimMessage>>> = _simMessagesByBot.asStateFlow()

  private val simWarnsByBot = mutableMapOf<Long, Int>()
  private var nextSimId = 1L

  private val extraDataFlow =
    combine(
      repository.allWarnsFlow,
      repository.allScheduledMessagesFlow,
      repository.allNotesFlow,
      repository.allGiveawaysFlow,
      repository.allGlobalBansFlow,
    ) { warns, scheduled, notes, giveaways, globalBans ->
      ExtraUiData(warns, scheduled, notes, giveaways, globalBans)
    }

  val uiState: StateFlow<MainUiState> =
    combine(
        repository.botsFlow,
        repository.allCommandsFlow,
        repository.allAutoRepliesFlow,
        repository.allLogsFlow,
        extraDataFlow,
        pollingManager.activeBotIds,
        transient,
      ) { args ->
        @Suppress("UNCHECKED_CAST")
        val bots = args[0] as List<BotEntity>
        @Suppress("UNCHECKED_CAST")
        val commands = args[1] as List<BotCommandEntity>
        @Suppress("UNCHECKED_CAST")
        val replies = args[2] as List<AutoReplyEntity>
        @Suppress("UNCHECKED_CAST")
        val logs = args[3] as List<BotLogEntity>
        val extra = args[4] as ExtraUiData
        @Suppress("UNCHECKED_CAST")
        val activeIds = args[5] as Set<Long>
        val local = args[6] as LocalTransientState

        val resolvedSelected =
          if (local.selectedBotId != null && bots.any { it.id == local.selectedBotId }) {
            local.selectedBotId
          } else {
            bots.firstOrNull()?.id
          }

        MainUiState(
          bots = bots,
          selectedBotId = resolvedSelected,
          allCommands = commands,
          allAutoReplies = replies,
          allLogs = logs,
          allWarns = extra.warns,
          allScheduledMessages = extra.scheduled,
          allNotes = extra.notes,
          allGiveaways = extra.giveaways,
          allGlobalBans = extra.globalBans,
          activeBotIds = activeIds,
          isSyncingCommands = local.isSyncingCommands,
          isVerifyingToken = local.isVerifyingToken,
          verifiedPreviewUser = local.verifiedPreviewUser,
          verifyMessage = local.verifyMessage,
          verifyIsError = local.verifyIsError,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(),
      )

  private data class ExtraUiData(
    val warns: List<UserWarnEntity>,
    val scheduled: List<ScheduledMessageEntity>,
    val notes: List<BotNoteEntity>,
    val giveaways: List<GiveawayEntity>,
    val globalBans: List<GlobalBanEntity>,
  )

  fun toggleTheme() {
    _darkTheme.value = !_darkTheme.value
  }

  fun selectBot(botId: Long) {
    transient.value = transient.value.copy(selectedBotId = botId)
  }

  fun clearVerifyStatus() {
    transient.value =
      transient.value.copy(
        isVerifyingToken = false,
        verifiedPreviewUser = null,
        verifyMessage = null,
        verifyIsError = false,
      )
  }

  fun getMaskedToken(bot: BotEntity): String {
    val plain = repository.decryptToken(bot)
    return TokenCipher.mask(plain)
  }

  fun hasToken(bot: BotEntity): Boolean = bot.encryptedToken.isNotBlank()

  fun verifyToken(plainToken: String) {
    viewModelScope.launch {
      transient.value =
        transient.value.copy(isVerifyingToken = true, verifyMessage = null, verifyIsError = false)
      repository.verifyTokenWithTelegram(plainToken).fold(
        onSuccess = { user ->
          val handle = user.username?.let { "@$it" } ?: user.firstName
          transient.value =
            transient.value.copy(
              isVerifyingToken = false,
              verifiedPreviewUser = user,
              verifyMessage = "Conectado con $handle (ID ${user.id})",
              verifyIsError = false,
            )
        },
        onFailure = { err ->
          transient.value =
            transient.value.copy(
              isVerifyingToken = false,
              verifiedPreviewUser = null,
              verifyMessage = err.message ?: "No se pudo verificar el token.",
              verifyIsError = true,
            )
        },
      )
    }
  }

  fun saveBot(
    existing: BotEntity?,
    name: String,
    plainToken: String,
    description: String,
    fallbackReply: String,
    fallbackEnabled: Boolean,
    defaultParseMode: ParseMode,
    onSuccess: () -> Unit,
  ) {
    viewModelScope.launch {
      val verified = transient.value.verifiedPreviewUser
      repository
        .saveBot(
          existing = existing,
          name = name,
          plainTokenInput = plainToken,
          description = description,
          fallbackReply = fallbackReply,
          fallbackEnabled = fallbackEnabled,
          defaultParseMode = defaultParseMode,
          verifiedUser = verified,
        )
        .fold(
          onSuccess = { savedId ->
            transient.value =
              transient.value.copy(
                selectedBotId = savedId,
                verifiedPreviewUser = null,
                verifyMessage = null,
              )
            _messages.tryEmit(if (existing == null) "Bot creado correctamente." else "Bot actualizado.")
            onSuccess()
          },
          onFailure = { err ->
            _messages.tryEmit(err.message ?: "No se pudo guardar el bot.")
          },
        )
    }
  }

  fun loadDemoTemplate() {
    viewModelScope.launch {
      repository.createDemoTemplateBot().fold(
        onSuccess = { id ->
          transient.value = transient.value.copy(selectedBotId = id)
          _messages.tryEmit("Plantilla de admin de grupos cargada. Pruébala en el simulador.")
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "Error al crear plantilla.")
        },
      )
    }
  }

  fun installGroupAdminPack(bot: BotEntity) {
    viewModelScope.launch {
      repository.installGroupAdminPack(bot.id).fold(
        onSuccess = { (cmds, rules) ->
          _messages.tryEmit("Pack visual aplicado: $cmds comandos y $rules reglas actualizadas.")
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "No se pudo instalar el pack de administración.")
        },
      )
    }
  }

  fun toggleBotRunning(bot: BotEntity) {
    val currentlyActive = uiState.value.activeBotIds.contains(bot.id)
    if (currentlyActive) {
      pollingManager.stopBot(bot.id) { msg -> _messages.tryEmit(msg) }
    } else {
      if (!hasToken(bot)) {
        _messages.tryEmit("Añade un token de @BotFather para iniciar el bot en Telegram.")
        return
      }
      pollingManager.startBot(bot.id) { msg -> _messages.tryEmit(msg) }
    }
  }

  fun deleteBot(bot: BotEntity) {
    viewModelScope.launch {
      pollingManager.stopBot(bot.id, logOnStop = false)
      repository.deleteBot(bot)
      _messages.tryEmit("Bot «${bot.name}» eliminado.")
    }
  }

  fun updateBotModeration(updated: BotEntity, onSuccess: () -> Unit = {}) {
    viewModelScope.launch {
      repository.updateBotModeration(updated)
      _messages.tryEmit("Configuración de seguridad guardada para «${updated.name}».")
      onSuccess()
    }
  }

  fun testLogChannel(bot: BotEntity, rawChatId: String, onResult: (Result<String>) -> Unit) {
    viewModelScope.launch {
      val result = repository.testLogChannel(bot, rawChatId)
      onResult(result)
    }
  }

  fun addGlobalBan(userId: Long, displayName: String, reason: String) {
    viewModelScope.launch {
      repository.addGlobalBan(userId, displayName, reason, bannedBy = "App")
      _messages.tryEmit("Usuario $userId añadido a la lista negra global (GBan).")
    }
  }

  fun removeGlobalBan(userId: Long) {
    viewModelScope.launch {
      val removed = repository.removeGlobalBan(userId)
      if (removed) {
        _messages.tryEmit("Usuario $userId eliminado de la lista negra global.")
      }
    }
  }

  fun pardonWarn(warn: UserWarnEntity) {
    viewModelScope.launch {
      repository.resetWarn(warn.botId, warn.chatId, warn.userId)
      _messages.tryEmit("Advertencias reiniciadas para ${warn.displayName.ifBlank { "ID ${warn.userId}" }}.")
    }
  }

  fun clearAllWarns(botId: Long) {
    viewModelScope.launch {
      repository.clearAllWarns(botId)
      _messages.tryEmit("Se limpiaron todas las advertencias de este bot.")
    }
  }

  fun saveScheduledMessage(existing: ScheduledMessageEntity?, message: ScheduledMessageEntity) {
    viewModelScope.launch {
      repository.saveScheduledMessage(existing, message).fold(
        onSuccess = {
          _messages.tryEmit(if (existing == null) "Mensaje programado." else "Programación actualizada.")
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "No se pudo programar el mensaje.")
        },
      )
    }
  }

  fun toggleScheduledMessage(message: ScheduledMessageEntity) {
    viewModelScope.launch {
      repository.toggleScheduledMessage(message.id, !message.isEnabled)
    }
  }

  fun deleteScheduledMessage(message: ScheduledMessageEntity) {
    viewModelScope.launch {
      repository.deleteScheduledMessage(message)
      _messages.tryEmit("Anuncio «${message.title}» eliminado.")
    }
  }

  fun sendScheduledNow(bot: BotEntity, message: ScheduledMessageEntity) {
    viewModelScope.launch {
      repository.sendScheduledMessageNow(bot, message).fold(
        onSuccess = { _messages.tryEmit("Anuncio «${message.title}» enviado al chat ${message.chatId}.") },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo enviar el anuncio.") },
      )
    }
  }

  fun knownChatIdsFor(botId: Long): List<Long> =
    uiState.value.allLogs
      .filter { it.botId == botId }
      .mapNotNull { GiveawayCodec.extractChatId(it.chatInfo) }
      .distinct()

  fun saveNote(botId: Long, key: String, content: String) {
    viewModelScope.launch {
      repository.saveNote(botId, key, content).fold(
        onSuccess = { savedKey -> _messages.tryEmit("Nota #$savedKey guardada.") },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo guardar la nota.") },
      )
    }
  }

  fun deleteNote(note: BotNoteEntity) {
    viewModelScope.launch {
      repository.deleteNote(note)
      _messages.tryEmit("Nota #${note.noteKey} eliminada.")
    }
  }

  fun sendPoll(
    bot: BotEntity,
    chatId: Long,
    question: String,
    options: List<String>,
    anonymous: Boolean,
    multiple: Boolean,
  ) {
    viewModelScope.launch {
      repository.sendPoll(bot, chatId, question, options, anonymous, multiple).fold(
        onSuccess = { _messages.tryEmit("Encuesta enviada al chat $chatId.") },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo enviar la encuesta.") },
      )
    }
  }

  fun createGiveaway(bot: BotEntity, chatId: Long, prize: String) {
    viewModelScope.launch {
      repository.createGiveaway(bot, chatId, prize).fold(
        onSuccess = { _messages.tryEmit("Sorteo lanzado en el chat $chatId.") },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo crear el sorteo.") },
      )
    }
  }

  fun pickGiveawayWinner(bot: BotEntity, giveaway: GiveawayEntity) {
    viewModelScope.launch {
      repository.pickGiveawayWinner(bot, giveaway).fold(
        onSuccess = { winner -> _messages.tryEmit("Ganador/a seleccionado/a: $winner") },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo elegir ganador.") },
      )
    }
  }

  fun deleteGiveaway(giveaway: GiveawayEntity) {
    viewModelScope.launch {
      repository.deleteGiveaway(giveaway)
      _messages.tryEmit("Sorteo eliminado.")
    }
  }

  fun sendBroadcast(
    bot: BotEntity,
    chatIds: List<Long>,
    htmlText: String,
    includeCloseButton: Boolean,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      repository.sendBroadcast(bot, chatIds, htmlText, includeCloseButton).fold(
        onSuccess = { (sent, total) ->
          _messages.tryEmit("Anuncio enviado a $sent de $total chats.")
          onDone()
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "No se pudo enviar el anuncio.")
        },
      )
    }
  }

  fun saveCommand(
    existing: BotCommandEntity?,
    botId: Long,
    command: String,
    description: String,
    responseTemplate: String,
    parseMode: ParseMode,
    buttonsJson: String,
    mediaType: MediaType,
    mediaSource: String,
    isEnabled: Boolean,
    onSuccess: () -> Unit,
  ) {
    viewModelScope.launch {
      val normalizedMediaSrc = if (mediaType == MediaType.NONE) "" else mediaSource.trim()
      val keepCache =
        existing != null &&
          existing.mediaType == mediaType.name &&
          existing.mediaSource == normalizedMediaSrc &&
          existing.cachedForSource == normalizedMediaSrc
      val entity =
        BotCommandEntity(
          id = existing?.id ?: 0,
          botId = botId,
          command = command,
          description = description,
          responseTemplate = responseTemplate,
          parseMode = parseMode.name,
          buttonsJson = buttonsJson,
          mediaType = mediaType.name,
          mediaSource = normalizedMediaSrc,
          cachedFileId = if (keepCache) existing?.cachedFileId.orEmpty() else "",
          cachedForSource = if (keepCache) existing?.cachedForSource.orEmpty() else "",
          isEnabled = isEnabled,
          usageCount = existing?.usageCount ?: 0,
          sortOrder = existing?.sortOrder ?: uiState.value.selectedCommands.size,
        )
      repository.saveCommand(existing, entity).fold(
        onSuccess = {
          _messages.tryEmit(
            if (existing == null) "Comando añadido." else "Comando actualizado."
          )
          onSuccess()
        },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo guardar el comando.") },
      )
    }
  }

  fun toggleCommand(command: BotCommandEntity) {
    viewModelScope.launch { repository.toggleCommand(command.id, !command.isEnabled) }
  }

  fun deleteCommand(command: BotCommandEntity) {
    viewModelScope.launch {
      repository.deleteCommand(command)
      _messages.tryEmit("Comando /${command.command} eliminado.")
    }
  }

  fun syncCommandsToTelegram(bot: BotEntity) {
    viewModelScope.launch {
      transient.value = transient.value.copy(isSyncingCommands = true)
      repository.syncCommandsToTelegram(bot).fold(
        onSuccess = { count ->
          _messages.tryEmit("$count comandos sincronizados en el menú de Telegram.")
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "Error al sincronizar comandos.")
        },
      )
      transient.value = transient.value.copy(isSyncingCommands = false)
    }
  }

  fun saveAutoReply(
    existing: AutoReplyEntity?,
    botId: Long,
    name: String,
    triggerPattern: String,
    matchType: String,
    responseTemplate: String,
    parseMode: ParseMode,
    buttonsJson: String,
    mediaType: MediaType,
    mediaSource: String,
    caseSensitive: Boolean,
    priority: Int,
    isEnabled: Boolean,
    onSuccess: () -> Unit,
  ) {
    viewModelScope.launch {
      val normalizedMediaSrc = if (mediaType == MediaType.NONE) "" else mediaSource.trim()
      val keepCache =
        existing != null &&
          existing.mediaType == mediaType.name &&
          existing.mediaSource == normalizedMediaSrc &&
          existing.cachedForSource == normalizedMediaSrc
      val entity =
        AutoReplyEntity(
          id = existing?.id ?: 0,
          botId = botId,
          name = name,
          triggerPattern = triggerPattern,
          matchType = matchType,
          responseTemplate = responseTemplate,
          parseMode = parseMode.name,
          buttonsJson = buttonsJson,
          mediaType = mediaType.name,
          mediaSource = normalizedMediaSrc,
          cachedFileId = if (keepCache) existing?.cachedFileId.orEmpty() else "",
          cachedForSource = if (keepCache) existing?.cachedForSource.orEmpty() else "",
          caseSensitive = caseSensitive,
          priority = priority,
          isEnabled = isEnabled,
          hitCount = existing?.hitCount ?: 0,
        )
      repository.saveAutoReply(existing, entity).fold(
        onSuccess = {
          _messages.tryEmit(
            if (existing == null) "Respuesta automática creada." else "Regla actualizada."
          )
          onSuccess()
        },
        onFailure = { err -> _messages.tryEmit(err.message ?: "No se pudo guardar la regla.") },
      )
    }
  }

  fun toggleAutoReply(rule: AutoReplyEntity) {
    viewModelScope.launch { repository.toggleAutoReply(rule.id, !rule.isEnabled) }
  }

  fun deleteAutoReply(rule: AutoReplyEntity) {
    viewModelScope.launch {
      repository.deleteAutoReply(rule)
      _messages.tryEmit("Regla «${rule.name}» eliminada.")
    }
  }

  fun sendSimulatedMessage(rawText: String, displayUserName: String = "Alex") {
    val bot = uiState.value.selectedBot ?: return
    val text = rawText.trim()
    if (text.isEmpty()) return

    val timeStr = SimpleDateFormat("HH:mm", Locale("es", "ES")).format(Date())

    // Mirror real anti-link moderation in simulator respecting per-bot toggle, whitelist, limit and action
    if (bot.antiLinkEnabled && LinkDetector.containsDisallowedLink(text, bot.allowedDomains)) {
      val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
      val action = WarnAction.fromKey(bot.antiLinkAction)
      val safeUser = displayUserName.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val safeBotName = bot.name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val count = (simWarnsByBot[bot.id] ?: 0) + 1
      simWarnsByBot[bot.id] = count
      val noticeText =
        if (count >= warnLimit) {
          simWarnsByBot.remove(bot.id)
          val actionVerb =
            when (action) {
              WarnAction.KICK -> "expulsado/a"
              WarnAction.MUTE -> "silenciado/a 1 hora"
              WarnAction.BAN -> "baneado/a"
            }
          "🚫 <b>Enlace Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
            "🗑 <i>Mensaje con enlace eliminado (simulación).</i>\n" +
            "<blockquote><b>$safeUser</b> fue <b>$actionVerb</b> de <b>Comunidad $safeBotName</b> por enviar enlaces reiteradamente.</blockquote>"
        } else {
          "🚫 <b>Enlace No Permitido</b>\n━━━━━━━━━━━━━━━━━━\n" +
            "🗑 <i>Mensaje con enlace eliminado (simulación).</i>\n" +
            "<blockquote><b>Usuario:</b> $safeUser\n" +
            "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
            "<b>Motivo:</b> Envío de enlace</blockquote>\n" +
            "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
        }
      val warningBubble =
        SimMessage(
          id = nextSimId++,
          isFromUser = false,
          text = noticeText,
          timestampLabel = timeStr,
          matchedBy =
            if (count >= warnLimit) "Anti-link · ${action.label} ($warnLimit/$warnLimit)"
            else "Anti-link · Warn ($count/$warnLimit)",
          parseMode = ParseMode.HTML,
          buttons = listOf(GroupAdminPack.CLOSE_BUTTON),
        )
      val currentMap = _simMessagesByBot.value.toMutableMap()
      currentMap[bot.id] = currentMap[bot.id].orEmpty() + warningBubble
      _simMessagesByBot.value = currentMap
      return
    }

    // Mirror banned word filter in simulator
    val bannedWord = ContentFilter.findBannedWord(text, bot.bannedWords)
    if (bannedWord != null) {
      val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
      val action = WarnAction.fromKey(bot.antiLinkAction)
      val safeUser = displayUserName.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val safeWord = bannedWord.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      val count = (simWarnsByBot[bot.id] ?: 0) + 1
      simWarnsByBot[bot.id] = count
      val noticeText =
        if (count >= warnLimit) {
          simWarnsByBot.remove(bot.id)
          "🛡 <b>Contenido Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
            "🗑 <i>Mensaje con palabra prohibida eliminado (simulación).</i>\n" +
            "<blockquote><b>$safeUser</b> alcanzó el límite: <b>${action.label}</b>.</blockquote>"
        } else {
          "🛡 <b>Palabra Prohibida</b>\n━━━━━━━━━━━━━━━━━━\n" +
            "🗑 <i>Mensaje eliminado (simulación).</i>\n" +
            "<blockquote><b>Usuario:</b> $safeUser\n" +
            "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
            "<b>Motivo:</b> «$safeWord»</blockquote>\n" +
            "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
        }
      val warningBubble =
        SimMessage(
          id = nextSimId++,
          isFromUser = false,
          text = noticeText,
          timestampLabel = timeStr,
          matchedBy = "Filtro palabras · Warn ($count/$warnLimit)",
          parseMode = ParseMode.HTML,
          buttons = listOf(GroupAdminPack.CLOSE_BUTTON),
        )
      val currentMap = _simMessagesByBot.value.toMutableMap()
      currentMap[bot.id] = currentMap[bot.id].orEmpty() + warningBubble
      _simMessagesByBot.value = currentMap
      return
    }

    if (text.startsWith("/resetwarns", ignoreCase = true)) {
      simWarnsByBot.remove(bot.id)
    }

    val userMsg =
      SimMessage(
        id = nextSimId++,
        isFromUser = true,
        text = text,
        timestampLabel = timeStr,
      )

    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = uiState.value.selectedCommands,
        autoReplies = uiState.value.selectedAutoReplies,
        context =
          IncomingContext(
            text = text,
            userName = displayUserName,
            usernameHandle = "@${displayUserName.lowercase(Locale.ROOT)}",
            chatId = -1001928374L,
            botUsername = bot.username,
            groupTitle = "Comunidad ${bot.name}",
            targetName = "@usuario_ejemplo",
          ),
      )

    val newEntries = buildList {
      add(userMsg)
      if (match != null) {
        add(
          SimMessage(
            id = nextSimId++,
            isFromUser = false,
            text = match.text,
            timestampLabel = timeStr,
            matchedBy = match.sourceLabel,
            parseMode = match.parseMode,
            buttons = match.buttons,
            mediaType = match.mediaType,
            mediaSource = match.mediaSource,
          )
        )
      } else {
        add(
          SimMessage(
            id = nextSimId++,
            isFromUser = false,
            text = "Sin coincidencia. Configura un comando, una regla automática o una respuesta de respaldo.",
            timestampLabel = timeStr,
            matchedBy = "Sin respuesta activa",
          )
        )
      }
    }

    val currentMap = _simMessagesByBot.value.toMutableMap()
    val updatedList = currentMap[bot.id].orEmpty() + newEntries
    currentMap[bot.id] = updatedList
    _simMessagesByBot.value = currentMap
  }

  fun editSimMessage(messageId: Long, callbackData: String, displayUserName: String = "Alex") {
    val bot = uiState.value.selectedBot ?: return
    val text = callbackData.trim()
    if (text.isEmpty()) return

    val match =
      BotReplyEngine.evaluate(
        bot = bot,
        commands = uiState.value.selectedCommands,
        autoReplies = uiState.value.selectedAutoReplies,
        context =
          IncomingContext(
            text = text,
            userName = displayUserName,
            usernameHandle = "@${displayUserName.lowercase(Locale.ROOT)}",
            chatId = -1001928374L,
            botUsername = bot.username,
            groupTitle = "Comunidad ${bot.name}",
            targetName = "@usuario_ejemplo",
          ),
      ) ?: return

    val timeStr = SimpleDateFormat("HH:mm", Locale("es", "ES")).format(Date())
    val currentMap = _simMessagesByBot.value.toMutableMap()
    val updatedList =
      currentMap[bot.id].orEmpty().map { msg ->
        if (msg.id == messageId && !msg.isFromUser) {
          msg.copy(
            text = match.text,
            timestampLabel = timeStr,
            matchedBy = "Editado en sitio → ${match.sourceLabel}",
            parseMode = match.parseMode,
            buttons = match.buttons,
            mediaType = match.mediaType,
            mediaSource = match.mediaSource,
          )
        } else {
          msg
        }
      }
    currentMap[bot.id] = updatedList
    _simMessagesByBot.value = currentMap
  }

  fun dismissSimMessage(messageId: Long) {
    val bot = uiState.value.selectedBot ?: return
    val currentMap = _simMessagesByBot.value.toMutableMap()
    val filtered = currentMap[bot.id].orEmpty().filterNot { it.id == messageId }
    currentMap[bot.id] = filtered
    _simMessagesByBot.value = currentMap
  }

  fun clearSimulatorChat() {
    val bot = uiState.value.selectedBot ?: return
    simWarnsByBot.remove(bot.id)
    val currentMap = _simMessagesByBot.value.toMutableMap()
    currentMap.remove(bot.id)
    _simMessagesByBot.value = currentMap
  }

  fun clearLogs() {
    val bot = uiState.value.selectedBot ?: return
    viewModelScope.launch {
      repository.clearLogs(bot.id)
      _messages.tryEmit("Registro de actividad limpiado.")
    }
  }

  fun buildExportJson(bot: BotEntity): String {
    val cmds = uiState.value.allCommands.filter { it.botId == bot.id }
    val rules = uiState.value.allAutoReplies.filter { it.botId == bot.id }
    return BotJsonExporter.export(bot, cmds, rules)
  }

  fun importConfigJson(botId: Long, rawJson: String, onSuccess: () -> Unit) {
    viewModelScope.launch {
      repository.importJsonConfig(botId, rawJson).fold(
        onSuccess = { (cmds, rules) ->
          _messages.tryEmit("Importación completada: $cmds comandos, $rules reglas y ajustes aplicados.")
          onSuccess()
        },
        onFailure = { err ->
          _messages.tryEmit(err.message ?: "El JSON no es válido.")
        },
      )
    }
  }

  // Polling lifecycle is owned by the process-level AppContainer + BotPollingService
  // so bots keep listening when the Activity is rotated or minimized.

  class Factory(
    private val repository: BotRepository,
    private val pollingManager: BotPollingManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return BotViewModel(repository, pollingManager) as T
    }
  }
}
