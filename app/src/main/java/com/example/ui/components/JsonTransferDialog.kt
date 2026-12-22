package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun JsonTransferDialog(
  botName: String,
  exportJson: String,
  onImportJson: (String) -> Unit,
  onNotify: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var selectedTab by remember { mutableIntStateOf(0) }
  var importInput by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Respaldo JSON · $botName", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TabRow(selectedTabIndex = selectedTab) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Exportar") },
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("Importar") },
          )
        }
        if (selectedTab == 0) {
          Text(
            text = "El token del bot no se incluye por seguridad. Copia o comparte tus comandos y reglas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = exportJson,
            onValueChange = {},
            readOnly = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 260.dp),
            shape = RoundedCornerShape(12.dp),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("TeleForge JSON", exportJson))
                onNotify("JSON copiado al portapapeles.")
              },
              modifier = Modifier.weight(1f).height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
              Text(" Copiar")
            }
            OutlinedButton(
              onClick = {
                val sendIntent =
                  Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_SUBJECT, "TeleForge - $botName")
                    putExtra(Intent.EXTRA_TEXT, exportJson)
                  }
                context.startActivity(Intent.createChooser(sendIntent, "Compartir configuración"))
              },
              modifier = Modifier.weight(1f).height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
              Text(" Enviar")
            }
          }
        } else {
          Text(
            text = "Pega un JSON exportado por TeleForge para añadir comandos y respuestas a este bot.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = importInput,
            onValueChange = { importInput = it },
            placeholder = { Text("{\n  \"commands\": [...],\n  \"autoReplies\": [...]\n}") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 260.dp),
            shape = RoundedCornerShape(12.dp),
          )
        }
      }
    },
    confirmButton = {
      if (selectedTab == 1) {
        Button(
          onClick = { onImportJson(importInput) },
          enabled = importInput.isNotBlank(),
        ) {
          Text("Importar")
        }
      } else {
        TextButton(onClick = onDismiss) { Text("Listo") }
      }
    },
    dismissButton = {
      if (selectedTab == 1) {
        TextButton(onClick = onDismiss) { Text("Cancelar") }
      }
    },
  )
}
