package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BotEntity
import com.example.ui.MainUiState
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.MetricTile
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun BotsScreen(
  uiState: MainUiState,
  darkTheme: Boolean,
  onToggleTheme: () -> Unit,
  onCreateBot: () -> Unit,
  onLoadDemo: () -> Unit,
  onSelectBot: (Long) -> Unit,
  onEditBot: (BotEntity) -> Unit,
  onToggleRunning: (BotEntity) -> Unit,
  onOpenSecurity: (BotEntity) -> Unit,
  onOpenStats: (BotEntity) -> Unit,
  onOpenWarns: (BotEntity) -> Unit,
  onOpenGlobalBans: () -> Unit = {},
  onOpenScheduled: (BotEntity) -> Unit,
  onOpenBroadcast: (BotEntity) -> Unit,
  onOpenPolls: (BotEntity) -> Unit,
  onOpenNotes: (BotEntity) -> Unit,
  onOpenJson: (BotEntity) -> Unit,
  onOpenSimulator: (BotEntity) -> Unit,
  onDeleteBot: (BotEntity) -> Unit,
  contentPadding: PaddingValues,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding =
      PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = contentPadding.calculateTopPadding() + 12.dp,
        bottom = contentPadding.calculateBottomPadding() + 96.dp,
      ),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Hero banner with custom generated artwork
    item {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(24.dp))
      ) {
        Image(
          painter = painterResource(id = R.drawable.img_bots_hero),
          contentDescription = "Banner de TeleForge",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.horizontalGradient(
                  colors =
                    listOf(
                      Color(0xF00B1220),
                      Color(0xCC0B1220),
                      Color(0x400B1220),
                    )
                )
              )
        )
        Column(
          modifier = Modifier.fillMaxSize().padding(18.dp),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            StatusPill(
              label =
                if (uiState.totalActiveBots > 0) "${uiState.totalActiveBots} en vivo"
                else "TeleForge Studio",
              containerColor =
                if (uiState.totalActiveBots > 0) Color(0xFF0B3B2D)
                else Color(0xCC132238),
              contentColor =
                if (uiState.totalActiveBots > 0) Color(0xFF6EE7B7)
                else Color(0xFF7DD3FC),
              isPulsing = uiState.totalActiveBots > 0,
            )
            IconButton(
              onClick = onToggleTheme,
              modifier = Modifier.testTag("theme_toggle_button"),
            ) {
              Icon(
                imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = if (darkTheme) "Cambiar a tema claro" else "Cambiar a tema oscuro",
                tint = Color.White,
              )
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "TeleForge",
              style = MaterialTheme.typography.headlineLarge,
              color = Color.White,
            )
            Text(
              text = "Bots de Telegram, comandos y respuestas automáticas en un solo panel.",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFD1E5F5),
              maxLines = 2,
            )
          }
        }
      }
    }

    // Metrics strip
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MetricTile(
          value = uiState.bots.size.toString(),
          label = "Bots",
          accent = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          value = uiState.totalCommands.toString(),
          label = "Comandos",
          accent = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          value = uiState.totalAutoReplies.toString(),
          label = "Reglas",
          accent = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (uiState.bots.isEmpty()) {
      item {
        EmptyArtworkState(
          title = "Crea tu primer bot de Telegram",
          subtitle =
            "Conecta tu token de @BotFather para ejecutarlo en vivo, o carga una plantilla local para diseñar comandos y probar el simulador.",
          primaryActionLabel = "Crear bot",
          onPrimaryAction = onCreateBot,
          secondaryActionLabel = "Cargar plantilla de ejemplo (local)",
          onSecondaryAction = onLoadDemo,
        )
      }
    } else {
      item {
        SectionHeaderRow(
          title = "Mis bots",
          subtitle = "Toca un bot para seleccionarlo o activa el interruptor para iniciar polling.",
        )
      }

      items(uiState.bots, key = { it.id }) { bot ->
        val isSelected = bot.id == uiState.selectedBot?.id
        val isLive = uiState.activeBotIds.contains(bot.id)
        val cmdCount = uiState.allCommands.count { it.botId == bot.id }
        val ruleCount = uiState.allAutoReplies.count { it.botId == bot.id }
        val warnCount = uiState.allWarns.count { it.botId == bot.id }

        BotCard(
          bot = bot,
          isSelected = isSelected,
          isLive = isLive,
          commandCount = cmdCount,
          ruleCount = ruleCount,
          warnCount = warnCount,
          globalBanCount = uiState.allGlobalBans.size,
          onSelect = { onSelectBot(bot.id) },
          onToggleRunning = { onToggleRunning(bot) },
          onOpenSecurity = { onOpenSecurity(bot) },
          onOpenStats = { onOpenStats(bot) },
          onOpenWarns = { onOpenWarns(bot) },
          onOpenGlobalBans = onOpenGlobalBans,
          onOpenScheduled = { onOpenScheduled(bot) },
          onOpenBroadcast = { onOpenBroadcast(bot) },
          onOpenPolls = { onOpenPolls(bot) },
          onOpenNotes = { onOpenNotes(bot) },
          onEdit = { onEditBot(bot) },
          onOpenJson = { onOpenJson(bot) },
          onOpenSimulator = { onOpenSimulator(bot) },
          onDelete = { onDeleteBot(bot) },
        )
      }

      item {
        AnimatedVisibility(visible = uiState.bots.none { it.isDemoTemplate }) {
          Surface(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onLoadDemo() },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Explorar plantilla de ejemplo",
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Crea un bot local con 50 comandos en formato visual y 12 filtros anti-spam.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotCard(
  bot: BotEntity,
  isSelected: Boolean,
  isLive: Boolean,
  commandCount: Int,
  ruleCount: Int,
  warnCount: Int,
  globalBanCount: Int,
  onSelect: () -> Unit,
  onToggleRunning: () -> Unit,
  onOpenSecurity: () -> Unit,
  onOpenStats: () -> Unit,
  onOpenWarns: () -> Unit,
  onOpenGlobalBans: () -> Unit,
  onOpenScheduled: () -> Unit,
  onOpenBroadcast: () -> Unit,
  onOpenPolls: () -> Unit,
  onOpenNotes: () -> Unit,
  onEdit: () -> Unit,
  onOpenJson: () -> Unit,
  onOpenSimulator: () -> Unit,
  onDelete: () -> Unit,
) {
  var showMoreMenu by remember { mutableStateOf(false) }
  val hasToken = bot.encryptedToken.isNotBlank()
  val borderColor =
    if (isLive) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
    else if (isSelected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant

  Card(
    onClick = onSelect,
    modifier = Modifier.fillMaxWidth().testTag("bot_card_${bot.id}"),
    shape = RoundedCornerShape(20.dp),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
          else MaterialTheme.colorScheme.surfaceContainer
      ),
    border = BorderStroke(if (isSelected || isLive) 1.5.dp else 1.dp, borderColor),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color =
            if (isLive) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(46.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.SmartToy,
              contentDescription = null,
              tint =
                if (isLive) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = bot.name,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              bot.username.ifBlank {
                if (hasToken) "Token guardado · listo" else "Sin token (@BotFather)"
              },
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Switch(
          checked = isLive,
          onCheckedChange = { onToggleRunning() },
          modifier = Modifier.testTag("bot_switch_${bot.id}"),
        )
      }

      if (bot.description.isNotBlank()) {
        Text(
          text = bot.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        val (pillLabel, pillBg, pillFg) =
          when {
            isLive -> Triple(
              "En vivo",
              MaterialTheme.colorScheme.secondaryContainer,
              MaterialTheme.colorScheme.onSecondaryContainer,
            )
            bot.isDemoTemplate -> Triple(
              "Demo local",
              MaterialTheme.colorScheme.tertiaryContainer,
              MaterialTheme.colorScheme.onTertiaryContainer,
            )
            hasToken -> Triple(
              "Listo",
              MaterialTheme.colorScheme.primaryContainer,
              MaterialTheme.colorScheme.onPrimaryContainer,
            )
            else -> Triple(
              "Borrador",
              MaterialTheme.colorScheme.tertiaryContainer,
              MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        StatusPill(
          label = pillLabel,
          containerColor = pillBg,
          contentColor = pillFg,
          isPulsing = isLive,
        )
        MonoBadge(
          text = "$commandCount cmd",
          containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
          contentColor = MaterialTheme.colorScheme.onSurface,
        )
        MonoBadge(
          text = "$ruleCount reglas",
          containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
          contentColor = MaterialTheme.colorScheme.onSurface,
        )
        if (bot.antiLinkEnabled) {
          MonoBadge(
            text = "Anti-link",
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        if (bot.captchaEnabled) {
          MonoBadge(
            text = "Captcha",
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
        if (bot.antiFloodEnabled) {
          MonoBadge(
            text = "Anti-flood",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
        if (bot.blockForwards || bot.blockStickers || bot.blockGifs || bot.blockVoiceAudio || bot.bannedWords.isNotBlank() || bot.blockExcessiveCaps || bot.maxMessageLength > 0 || bot.maxMentions > 0 || bot.blockDuplicateMessages || bot.blockSuspiciousText || bot.blockUnauthorizedBots) {
          MonoBadge(
            text = "Filtros",
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        if (bot.nightModeEnabled) {
          MonoBadge(
            text = "Nocturno",
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
        if (warnCount > 0) {
          MonoBadge(
            text = "$warnCount warns",
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
          )
        }
        if (bot.adminOnlyMode) {
          MonoBadge(
            text = "Solo admins",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
        if (bot.raidModeEnabled) {
          MonoBadge(
            text = "RAID ON",
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
          TextButton(onClick = onOpenSimulator, modifier = Modifier.height(48.dp)) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Probar", fontWeight = FontWeight.SemiBold)
          }
          IconButton(
            onClick = onOpenSecurity,
            modifier = Modifier.testTag("bot_security_${bot.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = "Seguridad y anti-spam",
              tint =
                if (bot.antiLinkEnabled || bot.captchaEnabled || bot.antiFloodEnabled || bot.nightModeEnabled || bot.adminOnlyMode || bot.raidModeEnabled || bot.progressivePunishment || bot.blockExcessiveCaps || bot.maxMessageLength > 0 || bot.maxMentions > 0 || bot.blockDuplicateMessages || bot.blockSuspiciousText || bot.blockUnauthorizedBots)
                  MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = onOpenStats,
            modifier = Modifier.testTag("bot_stats_${bot.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.BarChart,
              contentDescription = "Estadísticas del bot",
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Box {
          IconButton(
            onClick = { showMoreMenu = true },
            modifier = Modifier.testTag("bot_more_${bot.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = "Más opciones",
            )
          }
          DropdownMenu(
            expanded = showMoreMenu,
            onDismissRequest = { showMoreMenu = false },
          ) {
            DropdownMenuItem(
              text = { Text(if (warnCount > 0) "Advertencias ($warnCount)" else "Advertencias") },
              leadingIcon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenWarns()
              },
            )
            DropdownMenuItem(
              text = { Text(if (globalBanCount > 0) "Bans globales ($globalBanCount)" else "Bans globales (GBan)") },
              leadingIcon = { Icon(Icons.Rounded.GppBad, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenGlobalBans()
              },
            )
            DropdownMenuItem(
              text = { Text("Mensajes programados") },
              leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenScheduled()
              },
            )
            DropdownMenuItem(
              text = { Text("Enviar anuncio") },
              leadingIcon = { Icon(Icons.Rounded.Campaign, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenBroadcast()
              },
            )
            DropdownMenuItem(
              text = { Text("Encuestas y sorteos") },
              leadingIcon = { Icon(Icons.Rounded.Poll, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenPolls()
              },
            )
            DropdownMenuItem(
              text = { Text("Notas rápidas (#nota)") },
              leadingIcon = { Icon(Icons.Rounded.StickyNote2, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenNotes()
              },
            )
            DropdownMenuItem(
              text = { Text("Respaldo JSON") },
              leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onOpenJson()
              },
            )
            DropdownMenuItem(
              text = { Text("Editar bot") },
              leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
              onClick = {
                showMoreMenu = false
                onEdit()
              },
            )
            DropdownMenuItem(
              text = { Text("Eliminar bot", color = MaterialTheme.colorScheme.error) },
              leadingIcon = {
                Icon(
                  Icons.Rounded.DeleteOutline,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                )
              },
              onClick = {
                showMoreMenu = false
                onDelete()
              },
            )
          }
        }
      }
    }
  }
}
