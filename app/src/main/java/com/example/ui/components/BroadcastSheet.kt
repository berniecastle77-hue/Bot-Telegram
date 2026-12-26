package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BotEntity
import com.example.domain.ContentFilter
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BroadcastSheet(
  bot: BotEntity,
  knownChatIds: List<Long>,
  onSend: (chatIds: List<Long>, htmlText: String, includeCloseButton: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var chatIdsInput by remember(bot.id) { mutableStateOf(bot.nightModeChatId.ifBlank { knownChatIds.firstOrNull()?.toString().orEmpty() }) }
  var messageText by remember { mutableStateOf("") }
  var includeClose by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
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
          imageVector = Icons.Rounded.Campaign,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Enviar anuncio rápido",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "${bot.name} · broadcast a uno o varios chats",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (knownChatIds.isNotEmpty()) {
        Text(
          text = "Chats recientes (toca para añadir)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        val currentIds = ContentFilter.parseChatIds(chatIdsInput).toSet()
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          knownChatIds.take(8).forEach { id ->
            val selected = id in currentIds
            FilterChip(
              selected = selected,
              onClick = {
                val mutable = currentIds.toMutableSet()
                if (selected) mutable.remove(id) else mutable.add(id)
                chatIdsInput = mutable.joinToString(", ")
                error = null
              },
              label = {
                Text(
                  text = id.toString(),
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                )
              },
              modifier = Modifier.height(48.dp),
            )
          }
        }
      }

      OutlinedTextField(
        value = chatIdsInput,
        onValueChange = { chatIdsInput = it; error = null },
        label = { Text("Chat IDs destino") },
        placeholder = { Text("-1001234567890, -1009876543210") },
        supportingText = { Text("Separados por coma.") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("broadcast_chat_ids_input"),
      )

      OutlinedTextField(
        value = messageText,
        onValueChange = { messageText = it; error = null },
        label = { Text("Mensaje (acepta HTML)") },
        placeholder = { Text("📢 <b>Aviso importante</b>\nMañana actualizamos las reglas.") },
        minLines = 3,
        maxLines = 7,
        modifier = Modifier.fillMaxWidth().testTag("broadcast_message_input"),
      )

      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = includeClose, onCheckedChange = { includeClose = it })
        Text("Incluir botón «✅ Listo»", style = MaterialTheme.typography.bodySmall)
      }

      error?.let {
        Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            val ids = ContentFilter.parseChatIds(chatIdsInput)
            if (ids.isEmpty()) {
              error = "Selecciona o escribe al menos un Chat ID."
              return@Button
            }
            if (messageText.isBlank()) {
              error = "Escribe el texto del anuncio."
              return@Button
            }
            onSend(ids, messageText.trim(), includeClose)
          },
          modifier = Modifier.height(48.dp).testTag("send_broadcast_button"),
        ) {
          Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Enviar ahora")
        }
      }
    }
  }
}
