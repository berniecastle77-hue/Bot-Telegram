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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoNotDisturb
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.AutoReplyEntity
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.domain.BotReplyEngine
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoReplyEditorSheet(
  existingRule: AutoReplyEntity?,
  defaultParseMode: ParseMode,
  onSave: (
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
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember(existingRule) { mutableStateOf(existingRule?.name.orEmpty()) }
  var pattern by remember(existingRule) { mutableStateOf(existingRule?.triggerPattern.orEmpty()) }
  var matchType by remember(existingRule) {
    mutableStateOf(MatchType.fromKey(existingRule?.matchType))
  }
  var response by remember(existingRule) { mutableStateOf(existingRule?.responseTemplate.orEmpty()) }
  var parseMode by remember(existingRule) {
    mutableStateOf(existingRule?.let { ParseMode.fromKey(it.parseMode) } ?: defaultParseMode)
  }
  var caseSensitive by remember(existingRule) { mutableStateOf(existingRule?.caseSensitive ?: false) }
  var priority by remember(existingRule) {
    mutableFloatStateOf((existingRule?.priority ?: 50).toFloat())
  }
  var isEnabled by remember(existingRule) { mutableStateOf(existingRule?.isEnabled ?: true) }
  var mediaType by remember(existingRule) {
    mutableStateOf(MediaType.fromKey(existingRule?.mediaType))
  }
  var mediaSource by remember(existingRule) {
    mutableStateOf(existingRule?.mediaSource.orEmpty())
  }
  var testInput by remember { mutableStateOf("") }
  val buttons = remember(existingRule) {
    mutableStateListOf<InlineButton>().apply {
      addAll(InlineButtonCodec.decode(existingRule?.buttonsJson))
    }
  }

  val regexError =
    if (matchType == MatchType.REGEX && pattern.isNotBlank()) {
      BotReplyEngine.validateRegex(pattern)
    } else {
      null
    }

  val testMatched =
    if (testInput.isNotBlank() && pattern.isNotBlank() && regexError == null) {
      BotReplyEngine.matchesRule(testInput, pattern, matchType, caseSensitive)
    } else {
      null
    }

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
          text = if (existingRule == null) "Nueva respuesta automática" else "Editar regla",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
      }

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Nombre de la regla *") },
        placeholder = { Text("Ej. Consulta de precios") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("rule_name_input"),
        shape = RoundedCornerShape(14.dp),
      )

      Text(
        text = "Tipo de coincidencia",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MatchType.entries.forEach { type ->
          FilterChip(
            selected = matchType == type,
            onClick = { matchType = type },
            label = { Text(type.label) },
            modifier = Modifier.height(48.dp),
          )
        }
      }

      OutlinedTextField(
        value = pattern,
        onValueChange = { pattern = it },
        label = {
          Text(
            if (matchType == MatchType.REGEX) "Expresión regular *"
            else "Palabras clave (separadas por coma) *"
          )
        },
        placeholder = {
          Text(
            if (matchType == MatchType.REGEX) "^pedido\\s+#?\\d+"
            else "precio, tarifa, costo"
          )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
        isError = regexError != null,
        supportingText = { Text(regexError ?: matchType.hint) },
        modifier = Modifier.fillMaxWidth().testTag("rule_pattern_input"),
        shape = RoundedCornerShape(14.dp),
      )

      // Live rule matcher test box
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Probador rápido de coincidencia",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          OutlinedTextField(
            value = testInput,
            onValueChange = { testInput = it },
            placeholder = { Text("Escribe un mensaje de prueba...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
          )
          if (testMatched != null) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector =
                  if (testMatched) Icons.Rounded.CheckCircle else Icons.Rounded.DoNotDisturb,
                contentDescription = null,
                tint =
                  if (testMatched) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text =
                  if (testMatched) "¡Coincide! Esta regla responderá al mensaje."
                  else "No coincide con el mensaje de prueba.",
                style = MaterialTheme.typography.bodySmall,
                color =
                  if (testMatched) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      OutlinedTextField(
        value = response,
        onValueChange = { response = it },
        label = { Text("Respuesta automática *") },
        placeholder = { Text("Hola {nombre}, nuestros precios empiezan desde $9.") },
        minLines = 3,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth().testTag("rule_reply_input"),
        shape = RoundedCornerShape(14.dp),
      )

      VariableChipsRow(onInsert = { variable -> response += if (response.endsWith(" ") || response.isEmpty()) variable else " $variable" })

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

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Distinguir mayúsculas", style = MaterialTheme.typography.titleMedium)
            Switch(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Prioridad de evaluación", style = MaterialTheme.typography.bodyMedium)
            MonoBadge(text = "${priority.toInt()} / 100")
          }
          Slider(
            value = priority,
            onValueChange = { priority = it },
            valueRange = 1f..100f,
          )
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
              name,
              pattern,
              matchType.name,
              response,
              parseMode,
              InlineButtonCodec.encode(buttons),
              mediaType,
              mediaSource,
              caseSensitive,
              priority.toInt(),
              isEnabled,
            )
          },
          enabled =
            name.isNotBlank() && pattern.isNotBlank() && response.isNotBlank() && regexError == null,
          modifier = Modifier.weight(1.4f).height(50.dp).testTag("save_rule_button"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Text(if (existingRule == null) "Crear regla" else "Actualizar")
        }
      }
    }
  }
}
