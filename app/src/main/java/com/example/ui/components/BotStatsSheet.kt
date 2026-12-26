package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.BotLogEntity
import com.example.data.local.UserWarnEntity
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotStatsSheet(
  bot: BotEntity,
  commands: List<BotCommandEntity>,
  logs: List<BotLogEntity>,
  warns: List<UserWarnEntity>,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val stats =
    remember(logs, warns, commands) {
      val antiLinkBlocks = logs.count { it.title.startsWith("Anti-link:", ignoreCase = true) }
      val antiFloodBlocks = logs.count { it.title.startsWith("Anti-flood:", ignoreCase = true) }
      val contentBlocks = logs.count { it.title.startsWith("Filtro contenido:", ignoreCase = true) }
      val captchasVerified = logs.count { it.title.equals("Captcha verificado", ignoreCase = true) }
      val kicksOrBans =
        logs.count {
          val t = it.title.lowercase()
          t.contains("expuls") || t.contains("ban") || t.contains("/kick") || t.contains("/ban")
        }
      val totalBlocks = antiLinkBlocks + antiFloodBlocks + contentBlocks
      val topCommands = commands.filter { it.usageCount > 0 }.sortedByDescending { it.usageCount }.take(6)
      StatsSummary(
        totalBlocks = totalBlocks,
        antiLinkBlocks = antiLinkBlocks,
        antiFloodBlocks = antiFloodBlocks,
        contentBlocks = contentBlocks,
        captchasVerified = captchasVerified,
        kicksOrBans = kicksOrBans,
        topCommands = topCommands,
      )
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
          .navigationBarsPadding()
          .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.BarChart,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Estadísticas del bot",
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

      // Main KPI grid
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile(
          value = bot.totalMessagesHandled.toString(),
          label = "Atendidos",
          accent = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          value = stats.totalBlocks.toString(),
          label = "Bloqueos",
          accent = MaterialTheme.colorScheme.error,
          modifier = Modifier.weight(1f),
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile(
          value = stats.kicksOrBans.toString(),
          label = "Sanciones",
          accent = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          value = warns.size.toString(),
          label = "Warns activos",
          accent = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.weight(1f),
        )
      }

      // Security breakdown
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Resumen de protección (registro reciente)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          BreakdownRow("Enlaces bloqueados", stats.antiLinkBlocks)
          BreakdownRow("Mensajes por flood", stats.antiFloodBlocks)
          BreakdownRow("Contenido / palabras", stats.contentBlocks)
          BreakdownRow("Captchas completados", stats.captchasVerified)
        }
      }

      // Top commands bar chart
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Comandos más usados",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          if (stats.topCommands.isEmpty()) {
            Text(
              text = "Aún no hay uso registrado en Telegram. Cuando los miembros usen comandos aparecerán aquí.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            val maxUse = stats.topCommands.maxOf { it.usageCount }.coerceAtLeast(1)
            stats.topCommands.forEach { cmd ->
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "/${cmd.command}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = "${cmd.usageCount}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                LinearProgressIndicator(
                  progress = { cmd.usageCount.toFloat() / maxUse.toFloat() },
                  modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)),
                )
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

@Composable
private fun BreakdownRow(label: String, value: Int) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
      text = value.toString(),
      style = MaterialTheme.typography.labelLarge.copy(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.SemiBold,
      ),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

private data class StatsSummary(
  val totalBlocks: Int,
  val antiLinkBlocks: Int,
  val antiFloodBlocks: Int,
  val contentBlocks: Int,
  val captchasVerified: Int,
  val kicksOrBans: Int,
  val topCommands: List<BotCommandEntity>,
)
