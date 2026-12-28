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
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ForwardToInbox
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.TagFaces
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
  onTestLogChannel: (String, (Result<String>) -> Unit) -> Unit = { _, _ -> },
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

  // Content locks & banned words
  var blockForwards by remember(bot.id) { mutableStateOf(bot.blockForwards) }
  var blockStickers by remember(bot.id) { mutableStateOf(bot.blockStickers) }
  var blockGifs by remember(bot.id) { mutableStateOf(bot.blockGifs) }
  var blockVoiceAudio by remember(bot.id) { mutableStateOf(bot.blockVoiceAudio) }
  var bannedWords by remember(bot.id) { mutableStateOf(bot.bannedWords) }

  // Night mode
  var nightModeEnabled by remember(bot.id) { mutableStateOf(bot.nightModeEnabled) }
  var nightModeStartHour by remember(bot.id) { mutableIntStateOf(bot.nightModeStartHour.coerceIn(0, 23)) }
  var nightModeEndHour by remember(bot.id) { mutableIntStateOf(bot.nightModeEndHour.coerceIn(0, 23)) }
  var nightModeChatId by remember(bot.id) { mutableStateOf(bot.nightModeChatId) }

  // Boot auto-start, log channel, anti-raid & admin-only mode
  var autoStartOnBoot by remember(bot.id) { mutableStateOf(bot.autoStartOnBoot) }
  var logChannelId by remember(bot.id) { mutableStateOf(bot.logChannelId) }
  var raidModeEnabled by remember(bot.id) { mutableStateOf(bot.raidModeEnabled) }
  var adminOnlyMode by remember(bot.id) { mutableStateOf(bot.adminOnlyMode) }

  // Progressive punishment & extra anti-spam filters
  var progressivePunishment by remember(bot.id) { mutableStateOf(bot.progressivePunishment) }
  var blockExcessiveCaps by remember(bot.id) { mutableStateOf(bot.blockExcessiveCaps) }
  var maxMessageLength by remember(bot.id) { mutableIntStateOf(bot.maxMessageLength) }
  var maxMentions by remember(bot.id) { mutableIntStateOf(bot.maxMentions) }
  var captchaTimeoutSec by remember(bot.id) { mutableIntStateOf(bot.captchaTimeoutSec) }
  var blockDuplicateMessages by remember(bot.id) { mutableStateOf(bot.blockDuplicateMessages) }
  var blockUnauthorizedBots by remember(bot.id) { mutableStateOf(bot.blockUnauthorizedBots) }
  var trustedUserIds by remember(bot.id) { mutableStateOf(bot.trustedUserIds) }
  var blockSuspiciousText by remember(bot.id) { mutableStateOf(bot.blockSuspiciousText) }

  // Log channel test status
  var isTestingLog by remember(bot.id) { mutableStateOf(false) }
  var logTestMessage by remember(bot.id) { mutableStateOf<String?>(null) }
  var logTestIsError by remember(bot.id) { mutableStateOf(false) }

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

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Content locks & banned words
      Text(
        text = "Bloqueo de contenido y palabras",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      SettingSwitchRow(
        icon = Icons.Rounded.ForwardToInbox,
        title = "Bloquear reenviados",
        subtitle = "Elimina mensajes reenviados desde otros chats o canales.",
        checked = blockForwards,
        onCheckedChange = { blockForwards = it },
        testTag = "switch_block_forwards",
      )
      SettingSwitchRow(
        icon = Icons.Rounded.TagFaces,
        title = "Bloquear stickers",
        subtitle = "Impide que los miembros envíen stickers en el grupo.",
        checked = blockStickers,
        onCheckedChange = { blockStickers = it },
        testTag = "switch_block_stickers",
      )
      SettingSwitchRow(
        icon = Icons.Rounded.Gif,
        title = "Bloquear GIFs",
        subtitle = "Elimina animaciones GIF de usuarios no administradores.",
        checked = blockGifs,
        onCheckedChange = { blockGifs = it },
        testTag = "switch_block_gifs",
      )
      SettingSwitchRow(
        icon = Icons.Rounded.GraphicEq,
        title = "Bloquear audios y notas de voz",
        subtitle = "Mantiene el grupo solo en texto/media visual.",
        checked = blockVoiceAudio,
        onCheckedChange = { blockVoiceAudio = it },
        testTag = "switch_block_audio",
      )
      OutlinedTextField(
        value = bannedWords,
        onValueChange = { bannedWords = it },
        label = { Text("Palabras prohibidas") },
        placeholder = { Text("estafa, spam, promo") },
        leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
        supportingText = { Text("Separadas por coma. Se borran y suman 1 advertencia.") },
        singleLine = false,
        maxLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("input_banned_words"),
      )

      SettingSwitchRow(
        icon = Icons.Rounded.TextIncrease,
        title = "Bloquear exceso de MAYÚSCULAS",
        subtitle = "Borra mensajes largos donde al menos el 75 % esté en mayúsculas.",
        checked = blockExcessiveCaps,
        onCheckedChange = { blockExcessiveCaps = it },
        testTag = "switch_block_caps",
      )

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.TextFields,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Largo máximo de mensaje",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf(0 to "No", 500 to "500", 1000 to "1000", 1500 to "1500").forEach { (limit, label) ->
          FilterChip(
            selected = maxMessageLength == limit,
            onClick = { maxMessageLength = limit },
            label = { Text(label) },
            modifier = Modifier.height(48.dp).testTag("chip_max_length_$limit"),
          )
        }
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.AlternateEmail,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Máximo de menciones (@usuario)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf(0 to "No", 3 to "3", 5 to "5", 8 to "8").forEach { (limit, label) ->
          FilterChip(
            selected = maxMentions == limit,
            onClick = { maxMentions = limit },
            label = { Text(label) },
            modifier = Modifier.height(48.dp).testTag("chip_max_mentions_$limit"),
          )
        }
      }

      SettingSwitchRow(
        icon = Icons.Rounded.Translate,
        title = "Bloquear texto raro / otros alfabetos",
        subtitle = "Filtra caracteres invisibles, texto invertido (RTL) y spam cirílico, árabe o hebreo.",
        checked = blockSuspiciousText,
        onCheckedChange = { blockSuspiciousText = it },
        testTag = "switch_block_suspicious_text",
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Warn limit & action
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

      SettingSwitchRow(
        icon = Icons.Rounded.TrendingUp,
        title = "Castigo progresivo",
        subtitle = "Aplica silencio automático de 10 min en la advertencia previa al límite.",
        checked = progressivePunishment,
        onCheckedChange = { progressivePunishment = it },
        testTag = "switch_progressive_punishment",
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Captcha, anti-flood, service messages
      SettingSwitchRow(
        icon = Icons.Rounded.VerifiedUser,
        title = "Captcha para nuevos miembros",
        subtitle = "Silencia al entrar hasta que pulse «Verificarme».",
        checked = captchaEnabled,
        onCheckedChange = { captchaEnabled = it },
        testTag = "switch_captcha",
      )
      AnimatedVisibility(visible = captchaEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Expulsar si no verifica en",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            listOf(0 to "No", 60 to "1 min", 120 to "2 min", 300 to "5 min").forEach { (sec, label) ->
              FilterChip(
                selected = captchaTimeoutSec == sec,
                onClick = { captchaTimeoutSec = sec },
                label = { Text(label) },
                modifier = Modifier.height(48.dp).testTag("chip_captcha_timeout_$sec"),
              )
            }
          }
        }
      }

      SettingSwitchRow(
        icon = Icons.Rounded.ContentCopy,
        title = "Anti-mensajes duplicados",
        subtitle = "Borra y advierte si alguien repite el mismo mensaje 3 veces en 60 segundos.",
        checked = blockDuplicateMessages,
        onCheckedChange = { blockDuplicateMessages = it },
        testTag = "switch_block_duplicates",
      )

      SettingSwitchRow(
        icon = Icons.Rounded.SmartToy,
        title = "Bloquear bots no autorizados",
        subtitle = "Expulsa automáticamente bots añadidos por miembros que no sean admins.",
        checked = blockUnauthorizedBots,
        onCheckedChange = { blockUnauthorizedBots = it },
        testTag = "switch_block_unauthorized_bots",
      )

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

      SettingSwitchRow(
        icon = Icons.Rounded.CleaningServices,
        title = "Limpiar avisos del sistema",
        subtitle = "Borra automáticamente «se unió al grupo» y «salió del grupo».",
        checked = cleanServiceMessages,
        onCheckedChange = { cleanServiceMessages = it },
        testTag = "switch_clean_service",
      )

      // Night mode
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      SettingSwitchRow(
        icon = Icons.Rounded.NightlightRound,
        title = "Modo nocturno automático",
        subtitle = "Cierra el chat en el horario indicado (también puedes usar /lock y /unlock).",
        checked = nightModeEnabled,
        onCheckedChange = { nightModeEnabled = it },
        testTag = "switch_night_mode",
      )
      AnimatedVisibility(visible = nightModeEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = nightModeChatId,
            onValueChange = { nightModeChatId = it },
            label = { Text("Chat ID(s) del grupo") },
            placeholder = { Text("-1001234567890") },
            supportingText = { Text("Uno o varios IDs separados por coma.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_night_chat_id"),
          )
          Text(
            text = "Hora de cierre (solo admins escriben)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(21, 22, 23, 0).forEach { h ->
              FilterChip(
                selected = nightModeStartHour == h,
                onClick = { nightModeStartHour = h },
                label = { Text("${h}:00") },
                modifier = Modifier.height(48.dp),
              )
            }
          }
          Text(
            text = "Hora de apertura",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(6, 7, 8, 9).forEach { h ->
              FilterChip(
                selected = nightModeEndHour == h,
                onClick = { nightModeEndHour = h },
                label = { Text("${h}:00") },
                modifier = Modifier.height(48.dp),
              )
            }
          }
        }
      }

      // Auto-delete warnings & boot auto-start
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
        listOf(0 to "No", 15 to "15 s", 30 to "30 s", 60 to "60 s").forEach { (sec, label) ->
          FilterChip(
            selected = autoDeleteSec == sec,
            onClick = { autoDeleteSec = sec },
            label = { Text(label) },
            modifier = Modifier.height(48.dp).testTag("chip_autodelete_$sec"),
          )
        }
      }

      SettingSwitchRow(
        icon = Icons.Rounded.RestartAlt,
        title = "Auto-iniciar al encender el teléfono",
        subtitle = "Intenta reactivar este bot si estaba en vivo antes de reiniciar.",
        checked = autoStartOnBoot,
        onCheckedChange = { autoStartOnBoot = it },
        testTag = "switch_autostart_boot",
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      SettingSwitchRow(
        icon = Icons.Rounded.AdminPanelSettings,
        title = "Solo responder a admins",
        subtitle = "En grupos, solo los administradores activan comandos, notas, botones y auto-respuestas.",
        checked = adminOnlyMode,
        onCheckedChange = { adminOnlyMode = it },
        testTag = "switch_admin_only",
      )

      SettingSwitchRow(
        icon = Icons.Rounded.Policy,
        title = "Modo anti-raid (pánico)",
        subtitle = "Expulsa automáticamente a quien entre hasta desactivarlo (o con /raid off).",
        checked = raidModeEnabled,
        onCheckedChange = { raidModeEnabled = it },
        testTag = "switch_raid_mode",
      )

      OutlinedTextField(
        value = trustedUserIds,
        onValueChange = { trustedUserIds = it },
        label = { Text("Usuarios de confianza (lista blanca IDs)") },
        placeholder = { Text("123456789, 987654321") },
        leadingIcon = { Icon(Icons.Rounded.HowToReg, contentDescription = null) },
        supportingText = { Text("Exime a estos IDs de anti-link, filtros, flood y duplicados.") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("input_trusted_users"),
      )

      OutlinedTextField(
        value = logChannelId,
        onValueChange = {
          logChannelId = it
          logTestMessage = null
        },
        label = { Text("Canal / grupo privado de logs (Chat ID)") },
        placeholder = { Text("-1009876543210") },
        leadingIcon = { Icon(Icons.Rounded.ReceiptLong, contentDescription = null) },
        supportingText = { Text("Opcional. Envía cada sanción, botones rápidos y evidencias del usuario.") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("input_log_channel_id"),
      )

      OutlinedButton(
        onClick = {
          isTestingLog = true
          logTestMessage = null
          onTestLogChannel(logChannelId.trim()) { result ->
            isTestingLog = false
            result.fold(
              onSuccess = { msg ->
                logTestIsError = false
                logTestMessage = msg
              },
              onFailure = { err ->
                logTestIsError = true
                logTestMessage = err.message ?: "No se pudo enviar el mensaje de prueba."
              },
            )
          }
        },
        enabled = !isTestingLog && logChannelId.isNotBlank(),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_log_channel_button"),
      ) {
        if (isTestingLog) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Probando conexión…")
        } else {
          Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Probar canal de logs")
        }
      }

      logTestMessage?.let { msg ->
        Text(
          text = msg,
          style = MaterialTheme.typography.bodySmall,
          color =
            if (logTestIsError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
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
                blockForwards = blockForwards,
                blockStickers = blockStickers,
                blockGifs = blockGifs,
                blockVoiceAudio = blockVoiceAudio,
                bannedWords = bannedWords.trim(),
                nightModeEnabled = nightModeEnabled,
                nightModeStartHour = nightModeStartHour,
                nightModeEndHour = nightModeEndHour,
                nightModeChatId = nightModeChatId.trim(),
                nightModeLastState =
                  if (nightModeEnabled != bot.nightModeEnabled || nightModeChatId.trim() != bot.nightModeChatId) ""
                  else bot.nightModeLastState,
                autoStartOnBoot = autoStartOnBoot,
                logChannelId = logChannelId.trim(),
                raidModeEnabled = raidModeEnabled,
                adminOnlyMode = adminOnlyMode,
                progressivePunishment = progressivePunishment,
                blockExcessiveCaps = blockExcessiveCaps,
                maxMessageLength = maxMessageLength,
                maxMentions = maxMentions,
                captchaTimeoutSec = captchaTimeoutSec,
                blockDuplicateMessages = blockDuplicateMessages,
                blockUnauthorizedBots = blockUnauthorizedBots,
                trustedUserIds = trustedUserIds.trim(),
                blockSuspiciousText = blockSuspiciousText,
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
