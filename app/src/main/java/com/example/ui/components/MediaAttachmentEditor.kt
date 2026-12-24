package com.example.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.MediaStorage
import com.example.data.local.MediaType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MediaPreviewBox(
  mediaType: MediaType,
  mediaSource: String,
  modifier: Modifier = Modifier,
) {
  val clean = mediaSource.trim()
  if (mediaType == MediaType.NONE || clean.isEmpty()) return

  val isLocal = remember(clean) { MediaStorage.isLocalFile(clean) }
  val isUrl = remember(clean) { MediaStorage.isRemoteUrl(clean) }
  val shape = RoundedCornerShape(12.dp)

  if ((mediaType == MediaType.PHOTO || mediaType == MediaType.ANIMATION) && (isLocal || isUrl)) {
    val model: Any = remember(clean, isLocal) { if (isLocal) File(clean) else clean }
    Box(
      modifier =
        modifier
          .fillMaxWidth()
          .height(170.dp)
          .clip(shape)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
      AsyncImage(
        model = model,
        contentDescription = "Vista previa de ${mediaType.label}",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(170.dp),
      )
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.6f),
        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
      ) {
        Text(
          text = if (mediaType == MediaType.ANIMATION) "GIF" else "Imagen",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
  } else if (mediaType == MediaType.VIDEO && isLocal) {
    val thumbnail by
      produceState<Bitmap?>(initialValue = null, key1 = clean) {
        value =
          withContext(Dispatchers.IO) {
            runCatching {
              val retriever = MediaMetadataRetriever()
              try {
                retriever.setDataSource(clean)
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
              } finally {
                retriever.release()
              }
            }.getOrNull()
          }
      }

    Box(
      modifier =
        modifier
          .fillMaxWidth()
          .height(170.dp)
          .clip(shape)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest),
      contentAlignment = Alignment.Center,
    ) {
      val bmp = thumbnail
      if (bmp != null) {
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Miniatura de video",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxWidth().height(170.dp),
        )
      }
      Box(
        modifier =
          Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.PlayArrow,
          contentDescription = "Video adjunto",
          tint = Color.White,
          modifier = Modifier.size(30.dp),
        )
      }
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.6f),
        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
      ) {
        Text(
          text = "Video · ${MediaStorage.displayLabel(clean)}",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  } else {
    Surface(
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector =
            when (mediaType) {
              MediaType.PHOTO -> Icons.Rounded.Image
              MediaType.VIDEO -> Icons.Rounded.Videocam
              MediaType.ANIMATION -> Icons.Rounded.GifBox
              MediaType.NONE -> Icons.Rounded.Image
            },
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(28.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "${mediaType.label} adjunto",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = MediaStorage.displayLabel(clean),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun MediaAttachmentEditor(
  mediaType: MediaType,
  mediaSource: String,
  onMediaChanged: (MediaType, String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var mediaError by remember { mutableStateOf<String?>(null) }

  val pickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      if (uri != null) {
        scope.launch {
          val fallback = if (mediaType == MediaType.NONE) MediaType.PHOTO else mediaType
          val result = withContext(Dispatchers.IO) { MediaStorage.copyPickerUriToInternal(context, uri, fallback) }
          result.fold(
            onSuccess = { (resolvedType, savedPath) ->
              mediaError = null
              onMediaChanged(resolvedType, savedPath)
            },
            onFailure = { err ->
              mediaError = err.message ?: "No se pudo adjuntar el archivo."
            },
          )
        }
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
            text = "Imagen / Video (opcional)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Ideal para /start, /bienvenida, /despedida o avisos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (mediaType != MediaType.NONE || mediaSource.isNotBlank()) {
          TextButton(
            onClick = {
              mediaError = null
              onMediaChanged(MediaType.NONE, "")
            },
            modifier = Modifier.height(48.dp).testTag("remove_media_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Quitar")
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MediaType.entries.forEach { type ->
          FilterChip(
            selected = mediaType == type,
            onClick = {
              mediaError = null
              if (type == MediaType.NONE) {
                onMediaChanged(MediaType.NONE, "")
              } else {
                onMediaChanged(type, mediaSource)
              }
            },
            label = { Text(type.label) },
            modifier = Modifier.height(48.dp).testTag("media_type_${type.name.lowercase()}"),
          )
        }
      }

      if (mediaType != MediaType.NONE) {
        OutlinedButton(
          onClick = {
            val request =
              when (mediaType) {
                MediaType.PHOTO ->
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                MediaType.VIDEO ->
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                MediaType.ANIMATION, MediaType.NONE ->
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
              }
            pickerLauncher.launch(request)
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_media_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.PhotoLibrary,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            when (mediaType) {
              MediaType.PHOTO -> "Elegir imagen de la galería"
              MediaType.VIDEO -> "Elegir video de la galería"
              MediaType.ANIMATION -> "Elegir GIF o video corto"
              MediaType.NONE -> "Elegir archivo"
            }
          )
        }

        OutlinedTextField(
          value = if (MediaStorage.isLocalFile(mediaSource)) "" else mediaSource,
          onValueChange = {
            mediaError = null
            onMediaChanged(mediaType, it)
          },
          label = { Text("O pega URL HTTPS o file_id de Telegram") },
          placeholder = {
            Text(
              when (mediaType) {
                MediaType.PHOTO -> "https://ejemplo.com/bienvenida.jpg"
                MediaType.VIDEO -> "https://ejemplo.com/intro.mp4"
                else -> "https://ejemplo.com/animacion.gif"
              }
            )
          },
          singleLine = true,
          supportingText = {
            Text(
              if (MediaStorage.isLocalFile(mediaSource))
                "Archivo guardado en el teléfono: ${MediaStorage.displayLabel(mediaSource)}"
              else "Máx. 45 MB si lo subes desde tu galería. En Telegram el texto irá como pie de foto (máx. 1024 caracteres)."
            )
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("media_source_input"),
        )

        if (!mediaError.isNullOrBlank()) {
          Text(
            text = mediaError.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }

        if (mediaSource.isNotBlank()) {
          MediaPreviewBox(mediaType = mediaType, mediaSource = mediaSource)
        }
      }
    }
  }
}
