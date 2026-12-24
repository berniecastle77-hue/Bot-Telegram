package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BotEntity
import com.example.data.local.WarnAction

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ModerationSettingsSheet(
  bot: BotEntity,
  onSave: (BotEntity) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var antiLinkEnabled by remember(bot.id) { mutableStateOf(bot.antiLinkEnabled) }
  var warnLimit by remember(bot.id) { mutableIntStateOf(bot.antiLinkWarnLimit.coerceIn(2, 5)) }
  var warnAction by remember(bot.id) { mutableStateOf(WarnAction.fromKey(bot.antiLinkAction)) }
  var allowedDomains by remember(bot.id) { mutableStateOf(bot.allowedDomains) }
  var captchaEnabled by remember(bot.id) { mutableStateOf(bot.captchaEnabled) }
  var antiFloodEnabled by remember(bot.id) { mutableStateOf(bot.antiFloodEnabled) }
  var antiFloodLimit by remember(bot.id) { mutableIntStateOf(bot.antiFloodLimit.coerceIn(4, 10)) }
  var cleanServiceMessages by remember(bot.id) { mutableStateOf(bot.cleanServiceMessages) }
  var autoDeleteSec by remember(bot.id) { mutableIntStateOf(bot.autoDeleteWarningSec) }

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
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Shield,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Seguridad y moderación",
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

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Anti-link toggle & rules
      SettingSwitchRow(
        icon = Icons.Rounded.LinkOff,
        title = "Anti-enlaces automático",
        subtitle = "Borra enlaces en mensajes o captions y aplica advertencias (admins exentos).",
        checked = antiLinkEnabled,
        onCheckedChange = { antiLinkEnabled = it },
        testTag = "switch_antilink",
      )

      AnimatedVisibility(visible = antiLinkEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = allowedDomains,
            onValueChange = { allowedDomains = it },
            label = { Text("Dominios permitidos (lista blanca)") },
            placeholder = { Text("youtube.com, miweb.com") },
            supportingText = { Text("Separados por coma. Sus subdominios también se permiten.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_allowed_domains"),
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Warn limit & action (shared for anti-link, anti-flood & /warn)
      Text(
        text = "Límite de advertencias persistentes",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf(2, 3, 4, 5).forEach { limit ->
          FilterChip(
            selected = warnLimit == limit,
            onClick = { warnLimit = limit },
            label = { Text("$limit warns") },
            modifier = Modifier.height(48.dp).testTag("chip_warn_limit_$limit"),
          )
        }
      }

      Text(
        text = "Castigo al llegar al límite",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        WarnAction.entries.forEach { action ->
          FilterChip(
            selected = warnAction == action,
            onClick = { warnAction = action },
            label = { Text(action.label) },
            modifier = Modifier.height(48.dp).testTag("chip_warn_action_${action.name.lowercase()}"),
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Captcha
      SettingSwitchRow(
        icon = Icons.Rounded.VerifiedUser,
        title = "Captcha para nuevos miembros",
        subtitle = "Silencia al entrar hasta que pulse «Verificarme».",
        checked = captchaEnabled,
        onCheckedChange = { captchaEnabled = it },
        testTag = "switch_captcha",
      )

      // Anti-flood
      SettingSwitchRow(
        icon = Icons.Rounded.Waves,
        title = "Anti-flood",
        subtitle = "Frena ráfagas de mensajes rápidos cada 5 segundos.",
        checked = antiFloodEnabled,
        onCheckedChange = { antiFloodEnabled = it },
        testTag = "switch_antiflood",
      )
      AnimatedVisibility(visible = antiFloodEnabled) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          listOf(4, 5, 7, 10).forEach { limit ->
            FilterChip(
              selected = antiFloodLimit == limit,
              onClick = { antiFloodLimit = limit },
              label = { Text("$limit msgs / 5 s") },
              modifier = Modifier.height(48.dp).testTag("chip_flood_limit_$limit"),
            )
          }
        }
      }

      // Clean service messages
      SettingSwitchRow(
        icon = Icons.Rounded.CleaningServices,
        title = "Limpiar avisos del sistema",
        subtitle = "Borra automáticamente «se unió al grupo» y «salió del grupo».",
        checked = cleanServiceMessages,
        onCheckedChange = { cleanServiceMessages = it },
        testTag = "switch_clean_service",
      )

      // Auto-delete warning notices
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Timer,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
          Text(
            text = "Auto-borrar avisos del bot",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Mantiene limpio el chat tras enviar una advertencia.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        val options = listOf(0 to "No", 15 to "15 s", 30 to "30 s", 60 to "60 s")
        options.forEach { (sec, label) ->
          FilterChip(
            selected = autoDeleteSec == sec,
            onClick = { autoDeleteSec = sec },
            label = { Text(label) },
            modifier = Modifier.height(48.dp).testTag("chip_autodelete_$sec"),
          )
        }
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
      ) {
        TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            onSave(
              bot.copy(
                antiLinkEnabled = antiLinkEnabled,
                antiLinkWarnLimit = warnLimit,
                antiLinkAction = warnAction.name,
                allowedDomains = allowedDomains.trim(),
                captchaEnabled = captchaEnabled,
                antiFloodEnabled = antiFloodEnabled,
                antiFloodLimit = antiFloodLimit,
                cleanServiceMessages = cleanServiceMessages,
                autoDeleteWarningSec = autoDeleteSec,
              )
            )
          },
          modifier = Modifier.height(48.dp).testTag("save_moderation_button"),
        ) {
          Text("Guardar cambios")
        }
      }
    }
  }
}

@Composable
private fun SettingSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
