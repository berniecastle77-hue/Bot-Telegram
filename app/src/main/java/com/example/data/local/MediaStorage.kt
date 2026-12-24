package com.example.data.local

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID

/**
 * Copies user-selected Photo Picker media into app-private storage so URIs survive restarts
 * and can be uploaded directly to Telegram via multipart/form-data without storage permissions.
 */
object MediaStorage {
  private const val MAX_FILE_BYTES = 45L * 1024L * 1024L // Stay safely under Telegram 50 MB Bot API limit
  private const val MEDIA_DIR_NAME = "bot_media"

  fun isLocalFile(source: String): Boolean {
    val clean = source.trim()
    return clean.startsWith("/") && File(clean).exists()
  }

  fun isRemoteUrl(source: String): Boolean {
    val clean = source.trim()
    return clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)
  }

  fun mimeTypeFor(file: File, mediaType: MediaType): String {
    val ext = file.extension.lowercase()
    val fromMap = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    if (!fromMap.isNullOrBlank()) return fromMap
    return when (mediaType) {
      MediaType.PHOTO -> "image/jpeg"
      MediaType.VIDEO -> "video/mp4"
      MediaType.ANIMATION -> if (ext == "gif") "image/gif" else "video/mp4"
      MediaType.NONE -> "application/octet-stream"
    }
  }

  fun detectMediaTypeFromMime(mime: String?): MediaType {
    val m = mime?.lowercase().orEmpty()
    return when {
      m == "image/gif" -> MediaType.ANIMATION
      m.startsWith("video/") -> MediaType.VIDEO
      m.startsWith("image/") -> MediaType.PHOTO
      else -> MediaType.PHOTO
    }
  }

  fun copyPickerUriToInternal(
    context: Context,
    uri: Uri,
    fallbackType: MediaType,
  ): Result<Pair<MediaType, String>> = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)
    val resolvedType =
      when {
        mime.isNullOrBlank() -> fallbackType
        mime.equals("image/gif", ignoreCase = true) -> MediaType.ANIMATION
        mime.startsWith("video/", ignoreCase = true) -> MediaType.VIDEO
        mime.startsWith("image/", ignoreCase = true) -> MediaType.PHOTO
        else -> fallbackType
      }
    val ext =
      MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()?.takeIf { it.isNotBlank() }
        ?: when (resolvedType) {
          MediaType.PHOTO -> "jpg"
          MediaType.VIDEO -> "mp4"
          MediaType.ANIMATION -> "gif"
          MediaType.NONE -> "bin"
        }

    val dir = File(context.filesDir, MEDIA_DIR_NAME).apply { mkdirs() }
    val destFile = File(dir, "tf_${UUID.randomUUID()}.$ext")

    val input =
      resolver.openInputStream(uri)
        ?: throw IllegalStateException("No se pudo leer el archivo seleccionado.")
    var totalBytes = 0L
    try {
      input.use { stream ->
        destFile.outputStream().use { out ->
          val buffer = ByteArray(16 * 1024)
          while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            totalBytes += read
            if (totalBytes > MAX_FILE_BYTES) {
              throw IllegalArgumentException(
                "El archivo supera el límite de 45 MB permitido para bots de Telegram."
              )
            }
            out.write(buffer, 0, read)
          }
        }
      }
    } catch (e: Exception) {
      destFile.delete()
      throw e
    }

    resolvedType to destFile.absolutePath
  }

  fun displayLabel(source: String): String {
    val clean = source.trim()
    return when {
      clean.isEmpty() -> ""
      clean.startsWith("/") -> File(clean).name
      isRemoteUrl(clean) -> clean.substringAfterLast('/').ifBlank { clean }
      else -> "file_id: ${clean.take(18)}…"
    }
  }
}
