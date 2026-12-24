package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.data.local.AutoReplyEntity
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.ui.MainUiState
import com.example.ui.components.BotSelectorStrip
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.TelegramPreviewText

private enum class RuleFilter(val label: String) {
  ALL("Todas"),
  ACTIVE("Activas"),
  REGEX("Regex"),
}

@Composable
fun AutoRepliesScreen(
  uiState: MainUiState,
  onSelectBot: (Long) -> Unit,
  onCreateBot: () -> Unit,
  onAddRule: () -> Unit,
  onEditRule: (AutoReplyEntity) -> Unit,
  onToggleRule: (AutoReplyEntity) -> Unit,
  onDeleteRule: (AutoReplyEntity) -> Unit,
  contentPadding: PaddingValues,
) {
  val selectedBot = uiState.selectedBot
  var filter by remember { mutableStateOf(RuleFilter.ALL) }

  val filteredRules =
    remember(uiState.selectedAutoReplies, filter) {
      val list =
        when (filter) {
          RuleFilter.ALL -> uiState.selectedAutoReplies
          RuleFilter.ACTIVE -> uiState.selectedAutoReplies.filter { it.isEnabled }
          RuleFilter.REGEX ->
            uiState.selectedAutoReplies.filter { MatchType.fromKey(it.matchType) == MatchType.REGEX }
        }
      list.sortedByDescending { it.priority }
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
        title = "Respuestas automáticas",
        subtitle = "Se evalúan por prioridad cuando el mensaje no es un /comando.",
      )
    }

    if (selectedBot == null) {
      item {
        EmptyArtworkState(
          title = "Primero crea un bot",
          subtitle = "Configura reglas por palabras clave, coincidencia exacta o expresiones regulares.",
          primaryActionLabel = "Crear bot",
          onPrimaryAction = onCreateBot,
          icon = Icons.Rounded.Bolt,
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

    if (uiState.selectedAutoReplies.isNotEmpty()) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RuleFilter.entries.forEach { entry ->
            FilterChip(
              selected = filter == entry,
              onClick = { filter = entry },
              label = { Text(entry.label) },
              modifier = Modifier.height(48.dp),
            )
          }
        }
      }
    }

    if (filteredRules.isEmpty()) {
      item {
        EmptyArtworkState(
          title = if (filter == RuleFilter.ALL) "Sin reglas automáticas" else "Sin reglas en este filtro",
          subtitle =
            "Responde automáticamente cuando alguien escriba «hola», «precio», un correo electrónico o cualquier patrón.",
          primaryActionLabel = "Nueva regla automática",
          onPrimaryAction = onAddRule,
          icon = Icons.Rounded.Bolt,
        )
      }
    } else {
      items(filteredRules, key = { it.id }) { rule ->
        AutoReplyCard(
          rule = rule,
          onEdit = { onEditRule(rule) },
          onToggle = { onToggleRule(rule) },
          onDelete = { onDeleteRule(rule) },
        )
      }
    }
  }
}

@Composable
private fun AutoReplyCard(
  rule: AutoReplyEntity,
  onEdit: () -> Unit,
  onToggle: () -> Unit,
  onDelete: () -> Unit,
) {
  val matchType = MatchType.fromKey(rule.matchType)
  val mediaType = MediaType.fromKey(rule.mediaType)
  val hasMedia = mediaType != MediaType.NONE && rule.mediaSource.isNotBlank()
  val isRegex = matchType == MatchType.REGEX

  Card(
    onClick = onEdit,
    modifier = Modifier.fillMaxWidth().testTag("rule_card_${rule.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = rule.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Switch(checked = rule.isEnabled, onCheckedChange = { onToggle() })
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MonoBadge(
          text = matchType.label,
          containerColor =
            if (isRegex) MaterialTheme.colorScheme.tertiaryContainer
            else MaterialTheme.colorScheme.secondaryContainer,
          contentColor =
            if (isRegex) MaterialTheme.colorScheme.onTertiaryContainer
            else MaterialTheme.colorScheme.onSecondaryContainer,
        )
        MonoBadge(
          text = rule.triggerPattern,
          containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
          contentColor = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f, fill = false),
        )
      }

      TelegramPreviewText(
        text = rule.responseTemplate,
        parseMode = ParseMode.fromKey(rule.parseMode),
        maxLines = 2,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Prioridad ${rule.priority}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (hasMedia) {
            MonoBadge(
              text = mediaType.label,
              containerColor = MaterialTheme.colorScheme.tertiaryContainer,
              contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
          if (rule.hitCount > 0) {
            Text(
              text = "· ${rule.hitCount} envíos",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
        }
        Row {
          IconButton(onClick = onEdit) {
            Icon(
              Icons.Rounded.Edit,
              contentDescription = "Editar ${rule.name}",
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(onClick = onDelete) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar ${rule.name}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }
    }
  }
}
