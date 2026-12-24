package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.BotCommandEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.domain.BotReplyEngine
import com.example.ui.theme.JetBrainsMonoFontFamily

val TemplateVariables =
  listOf("{nombre}", "{usuario}", "{grupo}", "{target}", "{motivo}", "{args}", "{chat_id}", "{fecha}", "{hora}", "{mensaje}")

@Composable
fun VariableChipsRow(
  onInsert: (String) -> Unit,
  variables: List<String> = TemplateVariables,
) {
  Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    variables.forEach { token ->
      AssistChip(
        onClick = { onInsert(token) },
        label = {
          Text(
            text = token,
            style = MaterialTheme.typography.labelSmall,
          )
        },
        modifier = Modifier.height(48.dp),
      )
    }
  }
}

@Composable
fun InlineButtonsEditor(
  buttons: MutableList<InlineButton>,
) {
  var showAddRow by remember { mutableStateOf(false) }
  var btnLabel by remember { mutableStateOf("") }
  var btnTarget by remember { mutableStateOf("") }
  var isUrlType by remember { mutableStateOf(true) }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Botones inline (opcional)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Aparecen debajo del mensaje en Telegram.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        TextButton(
          onClick = { showAddRow = !showAddRow },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(
            imageVector = if (showAddRow) Icons.Rounded.Close else Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (showAddRow) "Cerrar" else "Añadir")
        }
      }

      if (buttons.none { it.callbackData == GroupAdminPack.CLOSE_MESSAGE_CALLBACK }) {
        AssistChip(
          onClick = { buttons.add(GroupAdminPack.CLOSE_BUTTON) },
          label = { Text("Añadir «✅ Listo» (cerrar)") },
          modifier = Modifier.height(48.dp).testTag("add_close_button_chip"),
        )
      }

      if (buttons.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          buttons.forEachIndexed { idx, btn ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = if (btn.url.isNotBlank()) Icons.Rounded.Link else Icons.Rounded.TouchApp,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(btn.text, style = MaterialTheme.typography.labelLarge)
                  Text(
                    text = if (btn.url.isNotBlank()) btn.url else "Acción: ${btn.callbackData}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                  )
                }
                IconButton(onClick = { buttons.removeAt(idx) }) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Quitar botón ${btn.text}",
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }

      if (showAddRow) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = isUrlType,
              onClick = { isUrlType = true },
              label = { Text("Enlace URL") },
              modifier = Modifier.height(48.dp),
            )
            FilterChip(
              selected = !isUrlType,
              onClick = { isUrlType = false },
              label = { Text("Acción / Texto") },
              modifier = Modifier.height(48.dp),
            )
          }
          OutlinedTextField(
            value = btnLabel,
            onValueChange = { btnLabel = it },
            label = { Text("Texto del botón") },
            placeholder = { Text("Ej. Ver catálogo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
          )
          OutlinedTextField(
            value = btnTarget,
            onValueChange = { btnTarget = it },
            label = { Text(if (isUrlType) "URL (https://...)" else "Texto o comando a enviar") },
            placeholder = { Text(if (isUrlType) "https://mi-sitio.com" else "/ayuda") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
          )
          OutlinedButton(
            onClick = {
              val cleanLabel = btnLabel.trim()
              val cleanTarget = btnTarget.trim()
              if (cleanLabel.isNotEmpty() && cleanTarget.isNotEmpty()) {
                val btn =
                  if (isUrlType) {
                    val normalizedUrl =
                      if (cleanTarget.startsWith("http://", true) ||
                        cleanTarget.startsWith("https://", true) ||
                        cleanTarget.startsWith("tg://", true)
                      ) {
                        cleanTarget
                      } else {
                        "https://$cleanTarget"
                      }
                    InlineButton(text = cleanLabel, url = normalizedUrl)
                  } else {
                    InlineButton(text = cleanLabel, callbackData = cleanTarget.take(64))
                  }
                buttons.add(btn)
                btnLabel = ""
                btnTarget = ""
                showAddRow = false
              }
            },
            enabled = btnLabel.isNotBlank() && btnTarget.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
          ) {
            Text("Agregar botón")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandEditorSheet(
  existingCommand: BotCommandEntity?,
  defaultParseMode: ParseMode,
  onSave: (
    command: String,
    description: String,
    responseTemplate: String,
    parseMode: ParseMode,
    buttonsJson: String,
    mediaType: MediaType,
    mediaSource: String,
    isEnabled: Boolean,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var cmdText by remember(existingCommand) { mutableStateOf(existingCommand?.command.orEmpty()) }
  var description by remember(existingCommand) {
    mutableStateOf(existingCommand?.description.orEmpty())
  }
  var response by remember(existingCommand) {
    mutableStateOf(existingCommand?.responseTemplate.orEmpty())
  }
  var parseMode by remember(existingCommand) {
    mutableStateOf(
      existingCommand?.let { ParseMode.fromKey(it.parseMode) } ?: defaultParseMode
    )
  }
  var isEnabled by remember(existingCommand) { mutableStateOf(existingCommand?.isEnabled ?: true) }
  var mediaType by remember(existingCommand) {
    mutableStateOf(MediaType.fromKey(existingCommand?.mediaType))
  }
  var mediaSource by remember(existingCommand) {
    mutableStateOf(existingCommand?.mediaSource.orEmpty())
  }
  val buttons = remember(existingCommand) {
    mutableStateListOf<InlineButton>().apply {
      addAll(InlineButtonCodec.decode(existingCommand?.buttonsJson))
    }
  }

  val normalizedPreview = BotReplyEngine.normalizeCommand(cmdText)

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
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (existingCommand == null) "Nuevo comando" else "Editar /${existingCommand.command}",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
      }

      OutlinedTextField(
        value = cmdText,
        onValueChange = { cmdText = it },
        label = { Text("Comando *") },
        prefix = {
          Text(
            "/",
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.primary,
          )
        },
        placeholder = { Text("horario") },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
        supportingText = {
          Text(
            if (normalizedPreview.isNotEmpty()) "Se guardará como: /$normalizedPreview"
            else "Solo minúsculas, números y guión bajo (máx. 32 caracteres)."
          )
        },
        modifier = Modifier.fillMaxWidth().testTag("command_name_input"),
        shape = RoundedCornerShape(14.dp),
      )

      OutlinedTextField(
        value = description,
        onValueChange = { description = it },
        label = { Text("Descripción en el menú de Telegram *") },
        placeholder = { Text("Muestra el horario de atención") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("command_desc_input"),
        shape = RoundedCornerShape(14.dp),
      )

      OutlinedTextField(
        value = response,
        onValueChange = { response = it },
        label = { Text("Respuesta del bot *") },
        placeholder = { Text("¡Hola {nombre}! Nuestro horario es de 9:00 a 18:00.") },
        minLines = 3,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth().testTag("command_reply_input"),
        shape = RoundedCornerShape(14.dp),
      )

      Text(
        text = "Estilo visual rápido (HTML)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
            "Negrita" to "<b>Texto</b>",
            "Cursiva" to "<i>Texto</i>",
            "Código" to "<code>/cmd</code>",
            "Cita" to "<blockquote>Nota destacada</blockquote>",
            "Separador" to "\n━━━━━━━━━━━━━━━━━━\n",
          )
          .forEach { (label, snippet) ->
            AssistChip(
              onClick = {
                parseMode = ParseMode.HTML
                response +=
                  if (response.isEmpty() || response.endsWith("\n") || snippet.startsWith("\n")) snippet
                  else " $snippet"
              },
              label = { Text(label, style = MaterialTheme.typography.labelMedium) },
              modifier = Modifier.height(48.dp),
            )
          }
      }

      Text(
        text = "Insertar variable dinámica",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      VariableChipsRow(onInsert = { variable -> response += if (response.endsWith(" ") || response.isEmpty()) variable else " $variable" })

      Text(
        text = "Formato",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ParseMode.entries.forEach { mode ->
          FilterChip(
            selected = parseMode == mode,
            onClick = { parseMode = mode },
            label = { Text(mode.label) },
            modifier = Modifier.height(48.dp),
          )
        }
      }

      if (response.isNotBlank() || (mediaType != MediaType.NONE && mediaSource.isNotBlank())) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Vista previa estilo Telegram",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            if (mediaType != MediaType.NONE && mediaSource.isNotBlank()) {
              MediaPreviewBox(mediaType = mediaType, mediaSource = mediaSource)
            }
            if (response.isNotBlank()) {
              TelegramRichText(
                text =
                  response
                    .replace("{nombre}", "Alex")
                    .replace("{usuario}", "@alex")
                    .replace("{grupo}", "Comunidad TeleForge")
                    .replace("{target}", "@usuario")
                    .replace("{motivo}", "Spam")
                    .replace("{args}", "tema"),
                parseMode = parseMode,
              )
            }
          }
        }
      }

      MediaAttachmentEditor(
        mediaType = mediaType,
        mediaSource = mediaSource,
        onMediaChanged = { newType, newSource ->
          mediaType = newType
          mediaSource = newSource
        },
      )

      InlineButtonsEditor(buttons = buttons)

      Spacer(modifier = Modifier.height(4.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.weight(1f).height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            onSave(
              normalizedPreview,
              description,
              response,
              parseMode,
              InlineButtonCodec.encode(buttons),
              mediaType,
              mediaSource,
              isEnabled,
            )
          },
          enabled = normalizedPreview.isNotEmpty() && description.isNotBlank() && response.isNotBlank(),
          modifier = Modifier.weight(1.4f).height(50.dp).testTag("save_command_button"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Text(if (existingCommand == null) "Guardar comando" else "Actualizar")
        }
      }
    }
  }
}
