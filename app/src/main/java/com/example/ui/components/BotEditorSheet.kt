package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.BotEntity
import com.example.data.local.ParseMode
import com.example.data.remote.TgUser
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotEditorSheet(
  existingBot: BotEntity?,
  maskedExistingToken: String,
  isVerifying: Boolean,
  verifiedUser: TgUser?,
  verifyMessage: String?,
  verifyIsError: Boolean,
  onVerifyToken: (String) -> Unit,
  onClearVerify: () -> Unit,
  onSave: (
    name: String,
    plainToken: String,
    description: String,
    fallbackReply: String,
    fallbackEnabled: Boolean,
    defaultParseMode: ParseMode,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember(existingBot) { mutableStateOf(existingBot?.name.orEmpty()) }
  var tokenInput by remember(existingBot) { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var description by remember(existingBot) { mutableStateOf(existingBot?.description.orEmpty()) }
  var fallbackReply by remember(existingBot) {
    mutableStateOf(
      existingBot?.fallbackReply.orEmpty()
        .ifBlank { "No reconocí ese mensaje. Escribe /ayuda para ver los comandos disponibles." }
    )
  }
  var fallbackEnabled by remember(existingBot) {
    mutableStateOf(existingBot?.fallbackEnabled ?: false)
  }
  var parseMode by remember(existingBot) {
    mutableStateOf(ParseMode.fromKey(existingBot?.defaultParseMode))
  }
  var showGuide by remember { mutableStateOf(existingBot == null) }

  LaunchedEffect(verifiedUser) {
    if (verifiedUser != null && name.isBlank()) {
      name = verifiedUser.firstName
    }
  }

  ModalBottomSheet(
    onDismissRequest = {
      onClearVerify()
      onDismiss()
    },
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (existingBot == null) "Nuevo bot de Telegram" else "Configurar bot",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "El token se cifra con Android Keystore en tu dispositivo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Collapsible @BotFather guide
      Surface(
        onClick = { showGuide = !showGuide },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "¿Cómo obtener un token en @BotFather?",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            Icon(
              imageVector = if (showGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = if (showGuide) "Ocultar guía" else "Mostrar guía",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          AnimatedVisibility(visible = showGuide) {
            Column(
              modifier = Modifier.padding(top = 10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                "1. Abre Telegram y busca @BotFather (cuenta verificada).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "2. Envía /newbot, elige un nombre y un usuario terminado en bot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "3. Copia el token HTTP API y pégalo abajo. También puedes guardar sin token para diseñar primero.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Nombre del bot *") },
        placeholder = { Text("Ej. Soporte Tienda") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("bot_name_input"),
        shape = RoundedCornerShape(14.dp),
      )

      OutlinedTextField(
        value = tokenInput,
        onValueChange = {
          tokenInput = it
          if (verifyMessage != null) onClearVerify()
        },
        label = {
          Text(
            if (existingBot != null && existingBot.encryptedToken.isNotBlank())
              "Nuevo token (opcional)"
            else "Token de @BotFather (opcional)"
          )
        },
        placeholder = {
          Text(
            if (existingBot != null && existingBot.encryptedToken.isNotBlank()) maskedExistingToken
            else "123456789:ABCdefGHIjklMNO..."
          )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
        singleLine = true,
        visualTransformation =
          if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        leadingIcon = {
          Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
        },
        trailingIcon = {
          IconButton(onClick = { showToken = !showToken }) {
            Icon(
              imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = if (showToken) "Ocultar token" else "Mostrar token",
            )
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("bot_token_input"),
        shape = RoundedCornerShape(14.dp),
      )

      // Real Telegram getMe verification button
      OutlinedButton(
        onClick = { onVerifyToken(tokenInput) },
        enabled = tokenInput.isNotBlank() && !isVerifying,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("verify_token_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        if (isVerifying) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Verificando con Telegram...")
        } else {
          Icon(
            imageVector = Icons.Rounded.VerifiedUser,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Verificar token con Telegram")
        }
      }

      if (verifyMessage != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color =
            if (verifyIsError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector =
                if (verifyIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint =
                if (verifyIsError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = verifyMessage,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
              color =
                if (verifyIsError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
      }

      OutlinedTextField(
        value = description,
        onValueChange = { description = it },
        label = { Text("Descripción interna") },
        placeholder = { Text("¿Para qué sirve este bot?") },
        maxLines = 2,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
      )

      Text(
        text = "Formato de mensaje predeterminado",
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
                text = "Respuesta de respaldo (Fallback)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Responde cuando ningún comando o regla coincide.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = fallbackEnabled,
              onCheckedChange = { fallbackEnabled = it },
            )
          }
          AnimatedVisibility(visible = fallbackEnabled) {
            OutlinedTextField(
              value = fallbackReply,
              onValueChange = { fallbackReply = it },
              label = { Text("Mensaje de respaldo") },
              minLines = 2,
              maxLines = 4,
              supportingText = { Text("Variables: {nombre}, {usuario}, {mensaje}") },
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(12.dp),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TextButton(
          onClick = {
            onClearVerify()
            onDismiss()
          },
          modifier = Modifier.weight(1f).height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            onSave(name, tokenInput, description, fallbackReply, fallbackEnabled, parseMode)
          },
          enabled = name.isNotBlank(),
          modifier = Modifier.weight(1.4f).height(50.dp).testTag("save_bot_button"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Text(if (existingBot == null) "Crear bot" else "Guardar cambios")
        }
      }
    }
  }
}
