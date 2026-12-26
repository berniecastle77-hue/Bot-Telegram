package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BotEntity
import com.example.data.local.GiveawayEntity
import com.example.domain.GiveawayCodec
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GiveawaysAndPollsSheet(
  bot: BotEntity,
  knownChatIds: List<Long>,
  giveaways: List<GiveawayEntity>,
  onSendPoll: (chatId: Long, question: String, options: List<String>, anonymous: Boolean, multiple: Boolean) -> Unit,
  onCreateGiveaway: (chatId: Long, prize: String) -> Unit,
  onPickWinner: (GiveawayEntity) -> Unit,
  onDeleteGiveaway: (GiveawayEntity) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var tab by remember { mutableIntStateOf(0) }

  // Shared chat ID
  val defaultChat = remember(bot.id, knownChatIds) {
    bot.nightModeChatId.substringBefore(',').trim().ifBlank { knownChatIds.firstOrNull()?.toString().orEmpty() }
  }
  var chatIdText by remember(bot.id) { mutableStateOf(defaultChat) }

  // Poll form state
  var question by remember { mutableStateOf("") }
  val options = remember { mutableStateListOf("", "") }
  var isAnonymous by remember { mutableStateOf(true) }
  var allowMultiple by remember { mutableStateOf(false) }
  var pollError by remember { mutableStateOf<String?>(null) }

  // Giveaway form state
  var prize by remember { mutableStateOf("") }
  var giveawayError by remember { mutableStateOf<String?>(null) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .navigationBarsPadding()
          .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = if (tab == 0) Icons.Rounded.Poll else Icons.Rounded.CardGiftcard,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Encuestas y sorteos",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = bot.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      TabRow(
        selectedTabIndex = tab,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)),
      ) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Encuesta") })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Sorteos (${giveaways.size})") })
      }

      OutlinedTextField(
        value = chatIdText,
        onValueChange = { chatIdText = it; pollError = null; giveawayError = null },
        label = { Text("Chat ID del grupo") },
        placeholder = { Text("-1001234567890") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().testTag("poll_chat_id_input"),
      )

      if (knownChatIds.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          knownChatIds.take(6).forEach { id ->
            AssistChip(
              onClick = { chatIdText = id.toString() },
              label = { Text(id.toString(), style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily)) },
              modifier = Modifier.height(48.dp),
            )
          }
        }
      }

      if (tab == 0) {
        Column(
          modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = question,
            onValueChange = { question = it; pollError = null },
            label = { Text("Pregunta") },
            placeholder = { Text("¿Qué tema prefieren esta semana?") },
            singleLine = false,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth().testTag("poll_question_input"),
          )
          options.forEachIndexed { idx, value ->
            OutlinedTextField(
              value = value,
              onValueChange = { options[idx] = it; pollError = null },
              label = { Text("Opción ${idx + 1}") },
              singleLine = true,
              trailingIcon = {
                if (options.size > 2) {
                  IconButton(onClick = { options.removeAt(idx) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar opción", modifier = Modifier.size(18.dp))
                  }
                }
              },
              modifier = Modifier.fillMaxWidth(),
            )
          }
          if (options.size < 6) {
            TextButton(onClick = { options.add("") }, modifier = Modifier.height(48.dp)) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Añadir opción")
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = isAnonymous, onCheckedChange = { isAnonymous = it })
            Text("Encuesta anónima", style = MaterialTheme.typography.bodySmall)
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = allowMultiple, onCheckedChange = { allowMultiple = it })
            Text("Permitir varias respuestas", style = MaterialTheme.typography.bodySmall)
          }
          pollError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
              onClick = {
                val chatId = chatIdText.trim().toLongOrNull()
                if (chatId == null || chatId == 0L) {
                  pollError = "Introduce un Chat ID válido."
                  return@Button
                }
                val cleanOpts = options.map { it.trim() }.filter { it.isNotEmpty() }
                if (question.isBlank() || cleanOpts.size < 2) {
                  pollError = "Escribe la pregunta y al menos 2 opciones."
                  return@Button
                }
                onSendPoll(chatId, question.trim(), cleanOpts, isAnonymous, allowMultiple)
                question = ""
                options.clear()
                options.add("")
                options.add("")
              },
              modifier = Modifier.height(48.dp).testTag("send_poll_button"),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Enviar encuesta")
            }
          }
        }
      } else {
        OutlinedTextField(
          value = prize,
          onValueChange = { prize = it; giveawayError = null },
          label = { Text("Premio del nuevo sorteo") },
          placeholder = { Text("1 mes VIP / Tarjeta regalo") },
          singleLine = true,
          trailingIcon = {
            IconButton(
              onClick = {
                val chatId = chatIdText.trim().toLongOrNull()
                if (chatId == null || chatId == 0L) {
                  giveawayError = "Introduce un Chat ID válido."
                  return@IconButton
                }
                if (prize.isBlank()) {
                  giveawayError = "Escribe el premio."
                  return@IconButton
                }
                onCreateGiveaway(chatId, prize.trim())
                prize = ""
              },
              modifier = Modifier.testTag("launch_giveaway_button"),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = "Lanzar sorteo", tint = MaterialTheme.colorScheme.primary)
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("giveaway_prize_input"),
        )
        giveawayError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (giveaways.isEmpty()) {
          Text(
            text = "Aún no hay sorteos lanzados. Al crear uno, el bot enviará un botón «Participar» al grupo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(giveaways, key = { it.id }) { g ->
              val count = GiveawayCodec.decode(g.participantsJson).size
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(
                      text = g.prize,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    MonoBadge(
                      text = if (g.isActive) "$count part." else "Cerrado",
                      containerColor = if (g.isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                      contentColor = if (g.isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (g.winnerLabel.isNotBlank()) {
                    Text(
                      text = "🏆 Ganador/a: ${g.winnerLabel}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.secondary,
                    )
                  }
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                      text = "Chat ${g.chatId}",
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row {
                      if (g.isActive) {
                        TextButton(onClick = { onPickWinner(g) }, modifier = Modifier.height(48.dp)) {
                          Icon(Icons.Rounded.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                          Spacer(modifier = Modifier.width(4.dp))
                          Text("Elegir ganador")
                        }
                      }
                      IconButton(onClick = { onDeleteGiveaway(g) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
          Text("Cerrar")
        }
      }
    }
  }
}
