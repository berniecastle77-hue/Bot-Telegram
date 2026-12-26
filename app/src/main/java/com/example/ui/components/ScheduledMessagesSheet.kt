package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BotEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButtonCodec
import com.example.data.local.ParseMode
import com.example.data.local.ScheduledMessageEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduledMessagesSheet(
  bot: BotEntity,
  messages: List<ScheduledMessageEntity>,
  onSave: (ScheduledMessageEntity?, ScheduledMessageEntity) -> Unit,
  onToggle: (ScheduledMessageEntity) -> Unit,
  onSendNow: (ScheduledMessageEntity) -> Unit,
  onDelete: (ScheduledMessageEntity) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showForm by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<ScheduledMessageEntity?>(null) }

  var title by remember { mutableStateOf("") }
  var chatIdText by remember { mutableStateOf(bot.nightModeChatId.substringBefore(',').trim()) }
  var body by remember { mutableStateOf("") }
  var intervalHours by remember { mutableIntStateOf(12) }
  var includeClose by remember { mutableStateOf(true) }
  var formError by remember { mutableStateOf<String?>(null) }

  val timeFmt = SimpleDateFormat("dd MMM · HH:mm", Locale("es", "ES"))

  fun openNew() {
    editing = null
    title = ""
    chatIdText = bot.nightModeChatId.substringBefore(',').trim()
    body = ""
    intervalHours = 12
    includeClose = true
    formError = null
    showForm = true
  }

  fun openEdit(item: ScheduledMessageEntity) {
    editing = item
    title = item.title
    chatIdText = item.chatId.toString()
    body = item.messageText
    intervalHours = item.intervalHours
    includeClose = InlineButtonCodec.decode(item.buttonsJson).any { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK }
    formError = null
    showForm = true
  }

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
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Schedule,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Mensajes programados",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "${bot.name} · se envían mientras el bot esté activo",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (!showForm) {
          OutlinedButton(
            onClick = { openNew() },
            modifier = Modifier.height(48.dp).testTag("add_scheduled_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Nuevo")
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (showForm) {
        Column(
          modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = title,
            onValueChange = { title = it; formError = null },
            label = { Text("Título interno") },
            placeholder = { Text("Recordatorio de reglas") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("scheduled_title_input"),
          )
          OutlinedTextField(
            value = chatIdText,
            onValueChange = { chatIdText = it; formError = null },
            label = { Text("Chat ID del grupo") },
            placeholder = { Text("-1001234567890") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("Puedes verlo en el registro del bot o usando /id en el grupo.") },
            modifier = Modifier.fillMaxWidth().testTag("scheduled_chat_input"),
          )
          OutlinedTextField(
            value = body,
            onValueChange = { body = it; formError = null },
            label = { Text("Mensaje (acepta HTML)") },
            placeholder = { Text("📌 Recuerda leer las <b>reglas</b> antes de escribir.") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth().testTag("scheduled_body_input"),
          )
          Text(
            text = "Frecuencia de envío",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            listOf(1 to "1 h", 6 to "6 h", 12 to "12 h", 24 to "24 h", 48 to "48 h", 168 to "7 días").forEach { (h, label) ->
              FilterChip(
                selected = intervalHours == h,
                onClick = { intervalHours = h },
                label = { Text(label) },
                modifier = Modifier.height(48.dp),
              )
            }
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Checkbox(checked = includeClose, onCheckedChange = { includeClose = it })
            Text(
              text = "Agregar botón «✅ Listo» para cerrar el anuncio",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          formError?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          ) {
            TextButton(onClick = { showForm = false }, modifier = Modifier.height(48.dp)) {
              Text("Volver")
            }
            Button(
              onClick = {
                val parsedChatId = chatIdText.trim().toLongOrNull()
                if (title.isBlank()) {
                  formError = "Escribe un título."
                  return@Button
                }
                if (parsedChatId == null || parsedChatId == 0L) {
                  formError = "Chat ID inválido (ejemplo: -1001234567890)."
                  return@Button
                }
                if (body.isBlank()) {
                  formError = "Escribe el contenido del mensaje."
                  return@Button
                }
                val buttons = if (includeClose) listOf(GroupAdminPack.CLOSE_BUTTON) else emptyList()
                val entity =
                  ScheduledMessageEntity(
                    id = editing?.id ?: 0L,
                    botId = bot.id,
                    title = title.trim(),
                    chatId = parsedChatId,
                    messageText = body.trim(),
                    parseMode = ParseMode.HTML.name,
                    buttonsJson = InlineButtonCodec.encode(buttons),
                    intervalHours = intervalHours,
                    nextRunAt = editing?.nextRunAt ?: (System.currentTimeMillis() + intervalHours * 3_600_000L),
                    lastSentAt = editing?.lastSentAt,
                    isEnabled = editing?.isEnabled ?: true,
                  )
                onSave(editing, entity)
                showForm = false
              },
              modifier = Modifier.height(48.dp).testTag("save_scheduled_button"),
            ) {
              Text(if (editing == null) "Programar" else "Guardar")
            }
          }
        }
      } else if (messages.isEmpty()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(38.dp),
          )
          Text(
            text = "Sin anuncios programados",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Programa recordatorios de reglas o avisos periódicos para tus grupos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(messages, key = { it.id }) { item ->
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceContainer,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = item.title,
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Chat ${item.chatId} · cada ${item.intervalHours} h",
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = item.isEnabled,
                    onCheckedChange = { onToggle(item) },
                  )
                }
                Text(
                  text = item.messageText,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Próximo: ${timeFmt.format(Date(item.nextRunAt))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Row {
                    IconButton(onClick = { onSendNow(item) }) {
                      Icon(
                        Icons.Rounded.Send,
                        contentDescription = "Enviar ahora",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    IconButton(onClick = { openEdit(item) }) {
                      Icon(Icons.Rounded.Edit, contentDescription = "Editar", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDelete(item) }) {
                      Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      if (!showForm) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
            Text("Cerrar")
          }
        }
      }
    }
  }
}
