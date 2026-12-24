package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.ui.MainUiState
import com.example.ui.components.BotSelectorStrip
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.TelegramPreviewText

@Composable
fun CommandsScreen(
  uiState: MainUiState,
  onSelectBot: (Long) -> Unit,
  onCreateBot: () -> Unit,
  onAddCommand: () -> Unit,
  onEditCommand: (BotCommandEntity) -> Unit,
  onToggleCommand: (BotCommandEntity) -> Unit,
  onDeleteCommand: (BotCommandEntity) -> Unit,
  onSyncToTelegram: (BotEntity) -> Unit,
  onInstallAdminPack: (BotEntity) -> Unit,
  contentPadding: PaddingValues,
) {
  val selectedBot = uiState.selectedBot
  var searchQuery by remember { mutableStateOf("") }

  val filteredCommands =
    remember(uiState.selectedCommands, searchQuery) {
      val q = searchQuery.trim()
      if (q.isEmpty()) uiState.selectedCommands
      else {
        uiState.selectedCommands.filter {
          it.command.contains(q, true) ||
            it.description.contains(q, true) ||
            it.responseTemplate.contains(q, true)
        }
      }
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding =
      PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = contentPadding.calculateTopPadding() + 14.dp,
        bottom = contentPadding.calculateBottomPadding() + 96.dp,
      ),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      SectionHeaderRow(
        title = "Comandos personalizados",
        subtitle = "Configura el menú / de tu bot y sincronízalo con Telegram.",
      )
    }

    if (selectedBot == null) {
      item {
        EmptyArtworkState(
          title = "Primero crea un bot",
          subtitle = "Necesitas al menos un bot para añadir comandos como /start, /ayuda o /horario.",
          primaryActionLabel = "Crear bot",
          onPrimaryAction = onCreateBot,
          icon = Icons.Rounded.Terminal,
        )
      }
      return@LazyColumn
    }

    item {
      BotSelectorStrip(
        bots = uiState.bots,
        selectedBotId = selectedBot.id,
        activeBotIds = uiState.activeBotIds,
        onSelectBot = onSelectBot,
      )
    }

    // Real setMyCommands sync card
    item {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Menú nativo de Telegram",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                if (selectedBot.encryptedToken.isBlank())
                  "Agrega un token para publicar los comandos."
                else
                  "${uiState.selectedCommands.count { it.isEnabled }} activos listos para setMyCommands.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Button(
            onClick = { onSyncToTelegram(selectedBot) },
            enabled = !uiState.isSyncingCommands && selectedBot.encryptedToken.isNotBlank(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(48.dp).testTag("sync_commands_button"),
          ) {
            if (uiState.isSyncingCommands) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.CloudUpload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text("Sincronizar")
          }
        }
      }
    }

    // One-tap Group Admin Pack card
    item {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.AdminPanelSettings,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(26.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Pack visual pro (50 comandos)",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Tarjetas HTML, botones y «✅ Listo» + 12 filtros anti-spam. Conserva tus imágenes/videos.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedButton(
            onClick = { onInstallAdminPack(selectedBot) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(48.dp).testTag("install_admin_pack_button"),
          ) {
            Text("Aplicar")
          }
        }
      }
    }

    // Quick-access media shortcuts for /start, /bienvenida, /despedida
    val quickMediaTargets =
      listOf("start", "bienvenida", "despedida").mapNotNull { key ->
        uiState.selectedCommands.firstOrNull { it.command.equals(key, ignoreCase = true) }
      }
    if (quickMediaTargets.isNotEmpty()) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Editar multimedia rápida",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            quickMediaTargets.forEach { cmd ->
              val mType = MediaType.fromKey(cmd.mediaType)
              val hasMedia = mType != MediaType.NONE && cmd.mediaSource.isNotBlank()
              AssistChip(
                onClick = { onEditCommand(cmd) },
                leadingIcon = {
                  Icon(
                    imageVector =
                      when (mType) {
                        MediaType.VIDEO -> Icons.Rounded.Videocam
                        MediaType.ANIMATION -> Icons.Rounded.GifBox
                        else -> Icons.Rounded.Image
                      },
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (hasMedia) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                label = {
                  Text(if (hasMedia) "/${cmd.command} · ${mType.label}" else "/${cmd.command} · Foto/Video")
                },
                modifier = Modifier.height(48.dp).testTag("quick_media_${cmd.command}"),
              )
            }
          }
        }
      }
    }

    if (uiState.selectedCommands.isNotEmpty()) {
      item {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Buscar /comando o texto...") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    if (filteredCommands.isEmpty()) {
      item {
        EmptyArtworkState(
          title = if (searchQuery.isBlank()) "Sin comandos configurados" else "Sin resultados",
          subtitle =
            if (searchQuery.isBlank())
              "Añade comandos personalizados como /horario, /menu o /soporte para responder al instante."
            else "Prueba con otro término de búsqueda.",
          primaryActionLabel = "Nuevo comando",
          onPrimaryAction = onAddCommand,
          icon = Icons.Rounded.Add,
        )
      }
    } else {
      items(filteredCommands, key = { it.id }) { cmd ->
        CommandCard(
          command = cmd,
          onEdit = { onEditCommand(cmd) },
          onToggle = { onToggleCommand(cmd) },
          onDelete = { onDeleteCommand(cmd) },
        )
      }
    }
  }
}

@Composable
private fun CommandCard(
  command: BotCommandEntity,
  onEdit: () -> Unit,
  onToggle: () -> Unit,
  onDelete: () -> Unit,
) {
  val mode = ParseMode.fromKey(command.parseMode)
  val mediaType = MediaType.fromKey(command.mediaType)
  val hasMedia = mediaType != MediaType.NONE && command.mediaSource.isNotBlank()
  val buttonCount = remember(command.buttonsJson) { InlineButtonCodec.decode(command.buttonsJson).size }

  Card(
    onClick = onEdit,
    modifier = Modifier.fillMaxWidth().testTag("command_card_${command.command}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border =
      BorderStroke(
        1.dp,
        if (command.isEnabled) MaterialTheme.colorScheme.outlineVariant
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MonoBadge(
          text = "/${command.command}",
          containerColor =
            if (command.isEnabled) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHighest,
          contentColor =
            if (command.isEnabled) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = command.description,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Switch(checked = command.isEnabled, onCheckedChange = { onToggle() })
      }

      TelegramPreviewText(
        text = command.responseTemplate,
        parseMode = mode,
        maxLines = 2,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          MonoBadge(
            text = mode.label,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (hasMedia) {
            MonoBadge(
              text = mediaType.label,
              containerColor = MaterialTheme.colorScheme.tertiaryContainer,
              contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
          if (buttonCount > 0) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  Icons.Rounded.TouchApp,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "$buttonCount",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
              }
            }
          }
          if (command.usageCount > 0) {
            Text(
              text = "${command.usageCount} usos",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Row {
          IconButton(onClick = onEdit) {
            Icon(
              Icons.Rounded.Edit,
              contentDescription = "Editar /${command.command}",
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(onClick = onDelete) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar /${command.command}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }
    }
  }
}
