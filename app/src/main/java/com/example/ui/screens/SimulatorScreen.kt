package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.GiveawayCodec
import com.example.data.local.BotLogEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.LogDirection
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.ui.MainUiState
import com.example.ui.SimMessage
import com.example.ui.components.BotSelectorStrip
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MediaPreviewBox
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.TelegramRichText
import com.example.ui.theme.LocalTeleForgeColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SimulatorScreen(
  uiState: MainUiState,
  simMessagesByBot: Map<Long, List<SimMessage>>,
  onSelectBot: (Long) -> Unit,
  onCreateBot: () -> Unit,
  onSendSimulated: (String) -> Unit,
  onInlineButtonClick: (Long, String) -> Unit,
  onDismissMessage: (Long) -> Unit,
  onClearSimulator: () -> Unit,
  onClearLogs: () -> Unit,
  onNotify: (String) -> Unit = {},
  contentPadding: PaddingValues,
) {
  val selectedBot = uiState.selectedBot
  var subTab by remember { mutableIntStateOf(0) }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .padding(
          top = contentPadding.calculateTopPadding() + 14.dp,
          bottom = contentPadding.calculateBottomPadding(),
        ),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SectionHeaderRow(
        title = "Pruebas y actividad",
        subtitle = "Simula chats reales o revisa los mensajes de Telegram.",
        action = {
          if (selectedBot != null) {
            IconButton(
              onClick = { if (subTab == 0) onClearSimulator() else onClearLogs() },
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = if (subTab == 0) "Limpiar chat" else "Limpiar registro",
              )
            }
          }
        },
      )

      if (selectedBot == null) {
        EmptyArtworkState(
          title = "Sin bot para probar",
          subtitle = "Crea un bot primero para usar el simulador de Telegram y ver los registros.",
          primaryActionLabel = "Crear bot",
          onPrimaryAction = onCreateBot,
          icon = Icons.Rounded.Forum,
        )
        return
      }

      BotSelectorStrip(
        bots = uiState.bots,
        selectedBotId = selectedBot.id,
        activeBotIds = uiState.activeBotIds,
        onSelectBot = onSelectBot,
      )

      TabRow(
        selectedTabIndex = subTab,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)),
      ) {
        Tab(
          selected = subTab == 0,
          onClick = { subTab = 0 },
          text = { Text("Simulador") },
          icon = { Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        Tab(
          selected = subTab == 1,
          onClick = { subTab = 1 },
          text = { Text("Actividad (${uiState.selectedLogs.size})") },
          icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
      }
    }

    if (selectedBot != null) {
      Spacer(modifier = Modifier.height(8.dp))

      if (subTab == 0) {
        val messages = simMessagesByBot[selectedBot.id].orEmpty()
        ChatSimulatorPane(
          botName = selectedBot.name,
          commands = uiState.selectedCommands.filter { it.isEnabled }.map { "/${it.command}" },
          messages = messages,
          onSend = onSendSimulated,
          onInlineButtonClick = onInlineButtonClick,
          onDismissMessage = onDismissMessage,
          modifier = Modifier.weight(1f),
        )
      } else {
        LogsPane(
          logs = uiState.selectedLogs,
          onNotify = onNotify,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun ChatSimulatorPane(
  botName: String,
  commands: List<String>,
  messages: List<SimMessage>,
  onSend: (String) -> Unit,
  onInlineButtonClick: (Long, String) -> Unit,
  onDismissMessage: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  var draft by remember { mutableStateOf("") }
  val listState = rememberLazyListState()
  val extColors = LocalTeleForgeColors.current
  val uriHandler = LocalUriHandler.current

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.size - 1)
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (messages.isEmpty()) {
        item {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier.padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = "Vista previa de chat con $botName",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Envía un /comando o un texto cualquiera para comprobar qué regla responderá y cómo lucen los botones inline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(messages, key = { it.id }) { msg ->
          val alignEnd = msg.isFromUser
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
          ) {
            Surface(
              shape =
                RoundedCornerShape(
                  topStart = 18.dp,
                  topEnd = 18.dp,
                  bottomStart = if (alignEnd) 18.dp else 4.dp,
                  bottomEnd = if (alignEnd) 4.dp else 18.dp,
                ),
              color = if (alignEnd) extColors.outgoingBubble else extColors.incomingBubble,
              border =
                if (!alignEnd) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                else null,
              modifier = Modifier.widthIn(max = 300.dp),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (!alignEnd && msg.mediaType != MediaType.NONE && msg.mediaSource.isNotBlank()) {
                  MediaPreviewBox(
                    mediaType = msg.mediaType,
                    mediaSource = msg.mediaSource,
                  )
                }
                TelegramRichText(
                  text = msg.text,
                  parseMode = if (alignEnd) ParseMode.PLAIN else msg.parseMode,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                  modifier = Modifier.align(Alignment.End),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = msg.timestampLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            // Inline keyboard preview buttons (rows of 2, plus optional full-width close button)
            if (!alignEnd && msg.buttons.isNotEmpty()) {
              val regularButtons =
                msg.buttons.filter { it.callbackData != GroupAdminPack.CLOSE_MESSAGE_CALLBACK }.take(6)
              val closeButtons =
                msg.buttons.filter { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK }.take(1)
              Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(top = 5.dp).widthIn(max = 300.dp),
              ) {
                regularButtons.chunked(2).forEach { rowButtons ->
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    rowButtons.forEach { btn ->
                      Surface(
                        onClick = {
                          if (btn.url.isNotBlank()) {
                            runCatching { uriHandler.openUri(btn.url) }
                          } else {
                            onInlineButtonClick(msg.id, btn.callbackData.ifBlank { btn.text })
                          }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f).height(48.dp),
                      ) {
                        Row(
                          horizontalArrangement = Arrangement.Center,
                          verticalAlignment = Alignment.CenterVertically,
                          modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                          Text(
                            text = btn.text,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                          )
                          if (btn.url.isNotBlank()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                              Icons.Rounded.OpenInNew,
                              contentDescription = null,
                              tint = MaterialTheme.colorScheme.primary,
                              modifier = Modifier.size(13.dp),
                            )
                          }
                        }
                      }
                    }
                  }
                }
                closeButtons.forEach { btn ->
                  Surface(
                    onClick = { onDismissMessage(msg.id) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sim_close_button"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = btn.text,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                      )
                    }
                  }
                }
              }
            }

            if (!alignEnd && !msg.matchedBy.isNullOrBlank()) {
              Spacer(modifier = Modifier.height(3.dp))
              Text(
                text = "→ ${msg.matchedBy}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(start = 6.dp),
              )
            }
          }
        }
      }
    }

    // Quick command chips
    if (commands.isNotEmpty()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        commands.take(8).forEach { cmd ->
          AssistChip(
            onClick = { onSend(cmd) },
            label = { Text(cmd, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.height(48.dp),
          )
        }
      }
    }

    // Composer row
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          placeholder = { Text("Escribe /start o un mensaje...") },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          modifier = Modifier.weight(1f).testTag("simulator_input"),
        )
        Surface(
          onClick = {
            if (draft.isNotBlank()) {
              onSend(draft)
              draft = ""
            }
          },
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(48.dp).testTag("simulator_send_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Send,
              contentDescription = "Enviar mensaje de prueba",
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LogsPane(
  logs: List<BotLogEntity>,
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedFilter by remember { mutableStateOf<String>("ALL") }
  var searchQuery by remember { mutableStateOf("") }
  val clipboardManager = LocalClipboardManager.current

  val filtered =
    remember(logs, selectedFilter, searchQuery) {
      val q = searchQuery.trim().lowercase(Locale.ROOT)
      logs.filter { log ->
        val matchesTab =
          when (selectedFilter) {
            "ALL" -> true
            "SANCTIONS" -> {
              val t = log.title.lowercase(Locale.ROOT)
              t.contains("anti-") || t.contains("filtro") || t.contains("warn") ||
                t.contains("ban") || t.contains("expuls") || t.contains("kick") || t.contains("mute")
            }
            else -> log.direction.equals(selectedFilter, ignoreCase = true)
          }
        val matchesQuery =
          q.isEmpty() ||
            log.title.lowercase(Locale.ROOT).contains(q) ||
            log.detail.lowercase(Locale.ROOT).contains(q) ||
            log.chatInfo.lowercase(Locale.ROOT).contains(q)
        matchesTab && matchesQuery
      }
    }
  val timeFormat = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale("es", "ES")) }

  Column(modifier = modifier.fillMaxWidth()) {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("Buscar por texto, usuario o Chat ID...") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .testTag("logs_search_input"),
    )

    Row(
      modifier =
        Modifier.fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = selectedFilter == "ALL",
        onClick = { selectedFilter = "ALL" },
        label = { Text("Todos") },
        modifier = Modifier.height(48.dp),
      )
      FilterChip(
        selected = selectedFilter == "SANCTIONS",
        onClick = { selectedFilter = "SANCTIONS" },
        label = { Text("Sanciones") },
        modifier = Modifier.height(48.dp).testTag("logs_filter_sanctions"),
      )
      LogDirection.entries.forEach { dir ->
        FilterChip(
          selected = selectedFilter == dir.name,
          onClick = { selectedFilter = dir.name },
          label = { Text(dir.label) },
          modifier = Modifier.height(48.dp),
        )
      }
    }

    if (filtered.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = if (searchQuery.isNotBlank()) "Sin resultados para «$searchQuery»." else "No hay eventos registrados todavía.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(filtered, key = { it.id }) { log ->
          val dir = LogDirection.fromKey(log.direction)
          val chatId = GiveawayCodec.extractChatId(log.chatInfo)
          val (badgeBg, badgeFg) =
            when (dir) {
              LogDirection.INCOMING ->
                MaterialTheme.colorScheme.primaryContainer to
                  MaterialTheme.colorScheme.onPrimaryContainer
              LogDirection.OUTGOING ->
                MaterialTheme.colorScheme.secondaryContainer to
                  MaterialTheme.colorScheme.onSecondaryContainer
              LogDirection.ERROR ->
                MaterialTheme.colorScheme.errorContainer to
                  MaterialTheme.colorScheme.onErrorContainer
              LogDirection.SYSTEM ->
                MaterialTheme.colorScheme.surfaceContainerHighest to
                  MaterialTheme.colorScheme.onSurfaceVariant
            }

          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                MonoBadge(text = dir.label, containerColor = badgeBg, contentColor = badgeFg)
                Text(
                  text = timeFormat.format(Date(log.timestamp)),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = log.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = log.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (log.chatInfo.isNotBlank()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = log.chatInfo,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                  )
                  if (chatId != null) {
                    AssistChip(
                      onClick = {
                        clipboardManager.setText(AnnotatedString(chatId.toString()))
                        onNotify("Chat ID $chatId copiado.")
                      },
                      leadingIcon = {
                        Icon(
                          Icons.Rounded.ContentCopy,
                          contentDescription = null,
                          modifier = Modifier.size(14.dp),
                        )
                      },
                      label = { Text("Copiar ID", style = MaterialTheme.typography.labelSmall) },
                      modifier = Modifier.height(48.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
